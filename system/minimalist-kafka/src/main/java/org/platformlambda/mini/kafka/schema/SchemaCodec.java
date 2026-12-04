/*

    Copyright 2018-2026 Accenture Technology

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

        http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.

 */

package org.platformlambda.mini.kafka.schema;

import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.avro.AvroSchemaProvider;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClientConfig;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;
import io.confluent.kafka.schemaregistry.json.JsonSchemaProvider;
import io.confluent.kafka.serializers.AbstractKafkaSchemaSerDeConfig;
import org.platformlambda.mini.kafka.KafkaClientConfig;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.ManagedCache;
import org.platformlambda.core.util.Utility;
import org.platformlambda.core.util.common.ConfigBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Bridges the minimalist {@code byte[]} Kafka transport to the Confluent Schema Registry wire format
 * ({@code [magic 0x00][4-byte global id][payload]}) using Confluent's <b>own</b> serializers as a library -
 * no reinvented codec.
 *
 * <p><b>Produce</b> ({@link Encoder}) is driven by a caller-supplied global {@code schemaId} (schemas are
 * pre-registered; the producer never computes a subject or registers), so it is subject-naming-strategy
 * agnostic and a topic can carry many record types. <b>Consume</b> ({@link Decoder}) reads the embedded id,
 * looks up the registered schema's {@code schemaType}, and dispatches to the matching deserializer.</p>
 *
 * <p><b>Thread model.</b> The Confluent serializers/deserializers are <b>not thread-safe</b>, so this codec is
 * a <b>factory</b>, not a shared (de)serializer holder: the shared, thread-safe parts - the
 * {@link ManagedCacheSchemaRegistryClient} (id→schema lookups, cached in memory) and {@link #schemaTypeOf} - stay on
 * the singleton, while {@link #newEncoder()} / {@link #newDecoder()} mint <b>owner-confined</b> serde sets. A
 * producer keeps one {@link Encoder} per worker instance (an instance is single-flight); a consumer keeps one
 * {@link Decoder} for its single poll thread. So a given Confluent serializer/deserializer is only ever
 * touched by one thread at a time. JSON and Avro are wired.</p>
 *
 * <p><b>Protobuf is deliberately not wired.</b> Confluent's {@code kafka-protobuf-provider} depends on the
 * discontinued {@code com.squareup.wire:wire-runtime-jvm} coordinate, which carries an unpatched
 * denial-of-service CVE (CVE-2026-45799 / GHSA-7xpr-hc2w-34m9) with no available fix — Wire's maintainers
 * will not patch that artifact; the fix only exists under the renamed {@code wire-runtime} coordinate, which
 * Confluent has not adopted as of {@code kafka-protobuf-provider:8.3.0}. Shipping it would fail our security
 * gate, so it is out of scope until Confluent moves or a specific field installation needs it and accepts the
 * risk (see {@link SchemaType#PROTOBUF}).</p>
 */
public class SchemaCodec {
    private static final Logger log = LoggerFactory.getLogger(SchemaCodec.class);

    private static final String REGISTRY_URL = "schema.registry.url";
    /**
     * Prefix for CSFLE (and any other Confluent serde) properties to pass through verbatim - each
     * {@code schema.registry.serde.<key>} in application config becomes {@code <key>} in both the
     * serializer and deserializer config maps of every {@link SchemaSerde}. Generic and driver-agnostic:
     * this is for the KMS <i>driver's</i> own global settings only - e.g. cloud credentials such as
     * {@code access.key.id}/{@code secret.access.key}/{@code profile} (AWS), or the local Tink driver's
     * {@code secret} - which flow through without any code change here. It is <b>not</b> where a key is
     * chosen: the KEK/KMS identity ({@code encrypt.kek.name}/{@code encrypt.kms.type}/
     * {@code encrypt.kms.key.id}) is per-subject and lives on the registered schema's {@code ENCRYPT} rule,
     * which Confluent resolves via {@code RuleContext.getParameter} - never from this serde config. Absent
     * entries ⇒ the serdes build exactly as before (plaintext).
     */
    private static final String SERDE_CONFIG_PREFIX = "schema.registry.serde.";
    /** The retired {@code <prefix>.cache.ttl}; a value still set is passed on as {@code latest.cache.ttl.sec}. */
    private static final String RETIRED_CACHE_TTL = ".cache.ttl";
    // A pinned subject+numeric-version is immutable, so it can be cached effectively forever; a long TTL
    // (plus a bounded item count) keeps it fresh enough while removing any unbounded-growth risk.
    private static final String DEFAULT_VERSION_CACHE_TTL = "10d";
    private static final long VERSION_CACHE_MAX_ITEMS = 3000L;
    /** The default config-key prefix: {@code schema.registry.url}, {@code schema.registry.properties}, ... */
    public static final String DEFAULT_KEY_PREFIX = "schema.registry";
    /** ManagedCache holding {@code subject+numeric-version → (id,type)} resolutions (immutable, long TTL, bounded). */
    public static final String VERSION_CACHE_NAME = "schema.registry.version";
    private static final int IDENTITY_MAP_CAPACITY = 1000;
    private static final byte MAGIC_BYTE = 0x0;

    /**
     * The classloader that loaded the Confluent serde classes. Confluent's config validation resolves classes
     * (e.g. the default {@code context.name.strategy} → {@code NullContextNameStrategy}) via the <b>thread
     * context</b> classloader. When the producer runs on a {@code @KernelThreadRunner} pool thread - whose
     * context classloader is not the application's - that lookup fails. Therefore, a serde build/use is wrapped with
     * {@link #withSerdeClassLoader} to set this for the duration of the call and restore the previous one after.
     */
    private static final ClassLoader SERDE_CLASSLOADER = AbstractKafkaSchemaSerDeConfig.class.getClassLoader();

    private final SchemaRegistryClient client;
    private final String registryUrl;
    private final Map<String, Object> extraSerdeConfig;

    SchemaCodec(SchemaRegistryClient client, String registryUrl, Map<String, Object> extraSerdeConfig) {
        this.client = client;
        this.registryUrl = registryUrl;
        this.extraSerdeConfig = extraSerdeConfig;
    }

    /**
     * The config handed to every serde (and, through them, to Confluent's rule executors).
     * Package-private (like {@link #extractSerdeConfig(ConfigBase)}) so the composition performed by
     * {@link #fromConfig(ConfigBase, String, String)} is directly unit-testable.
     *
     * @return an unmodifiable view of the serde config
     */
    Map<String, Object> serdeConfig() {
        return Collections.unmodifiableMap(extraSerdeConfig);
    }

    /**
     * Extract the {@code schema.registry.serde.*} pass-through properties (see {@link #SERDE_CONFIG_PREFIX}).
     * Package-private (rather than private) so it is directly unit-testable.
     *
     * @param config the application configuration to scan
     * @return output key (prefix stripped) → value; empty when none are configured
     */
    static Map<String, Object> extractSerdeConfig(ConfigBase config) {
        return extractSerdeConfig(config, SERDE_CONFIG_PREFIX);
    }

    /** Prefix-parameterized variant of {@link #extractSerdeConfig(ConfigBase)} for an additional registry. */
    static Map<String, Object> extractSerdeConfig(ConfigBase config, String serdeConfigPrefix) {
        Map<String, Object> extra = new HashMap<>();
        config.getCompositeKeyValues().forEach((key, value) -> {
            if (key.startsWith(serdeConfigPrefix)) {
                extra.put(key.substring(serdeConfigPrefix.length()), value);
            }
        });
        return extra;
    }

    /** Run {@code action} with the Confluent serde classloader as the thread context classloader. */
    private static <T> T withSerdeClassLoader(Supplier<T> action) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(SERDE_CLASSLOADER);
            return action.get();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    /**
     * Build a codec from application config (schema features stay off when {@code schema.registry.url} is
     * unset - the library keeps its raw byte[] behavior).
     *
     * @param config the application configuration (read for {@code schema.registry.url} and the cache settings)
     * @return a codec, or {@code null} when {@code schema.registry.url} is unset/blank
     */
    public static SchemaCodec fromConfig(AppConfigReader config) {
        return fromConfig(config, config.getProperty(REGISTRY_URL));
    }

    /**
     * Build a codec for an explicit registry URL (used by tests).
     *
     * @param config      configuration source for the cache TTL setting
     * @param registryUrl the Schema Registry URL; a {@code null}/blank value disables schema features
     * @return a codec, or {@code null} when {@code registryUrl} is {@code null}/blank
     */
    public static SchemaCodec fromConfig(ConfigBase config, String registryUrl) {
        return fromConfig(config, registryUrl, DEFAULT_KEY_PREFIX);
    }

    /**
     * Build a codec for an additional registry, with every config key and cache name derived from a
     * caller-selected prefix - the reuse seam for a library (e.g. twin-kafka) whose second Kafka cluster
     * has its own Schema Registry. With the default prefix {@code schema.registry}, behavior is identical
     * to {@link #fromConfig(ConfigBase, String)}. Distinct cache names per prefix are a <b>correctness</b>
     * requirement, not a tuning nicety: Confluent global schema ids are only unique within one registry,
     * so two registries must never share an id-keyed cache.
     *
     * <p>Derivations from the prefix (example: {@code secondary.schema.registry}):
     * the pinned-version cache TTL key {@code <prefix>.version.cache.ttl} (the retired {@code <prefix>.cache.ttl}
     * is passed to the registry client as {@code latest.cache.ttl.sec}); serde pass-through
     * prefix {@code <prefix>.serde.}; ManagedCache name {@code <prefix>.version};
     * client template location key {@code <prefix>.properties} with the file-then-classpath default
     * {@code classpath:/<prefix-with-dashes>.properties}; set {@code <prefix>.properties} explicitly to
     * use an external file or a comma-separated fallback chain.</p>
     *
     * @param config      the application configuration
     * @param registryUrl the Schema Registry URL; a {@code null}/blank value disables schema features
     * @param keyPrefix   the config-key and cache-name prefix (default {@code schema.registry})
     * @return a codec, or {@code null} when {@code registryUrl} is {@code null}/blank
     */
    public static SchemaCodec fromConfig(ConfigBase config, String registryUrl, String keyPrefix) {
        if (registryUrl == null || registryUrl.isBlank()) {
            return null;
        }
        String templateFile = keyPrefix.replace('.', '-') + ".properties";
        String templateDefaults = "classpath:/" + templateFile;
        /*
         * Confluent's registry client caches what the codec looks up, positive results only: every schema it
         * fetched by id for the life of the client, and a subject's latest version for latest.cache.ttl.sec. The
         * one lookup it does not cache - a pinned subject+version - gets a ManagedCache of its own. The cache is
         * rebuildable from the registry, so it is cleared at startup: ManagedCache is a JVM-wide singleton by name,
         * so an earlier run in the same JVM (e.g. another test) could have left entries behind.
         *
         * subject+numeric-version → (id,type): immutable, so a long TTL (default 10d), bounded to 3000 items.
         */
        long versionTtlMillis = 1000L * Utility.getInstance()
                .getDurationInSeconds(config.getProperty(keyPrefix + ".version.cache.ttl", DEFAULT_VERSION_CACHE_TTL));
        ManagedCache versionCache = ManagedCache.createCache(keyPrefix + ".version",
                versionTtlMillis, VERSION_CACHE_MAX_ITEMS);
        versionCache.clear();
        /*
         * Start from the registry client template (verbatim pass-through), so any Confluent client
         * parameter - OAuth 2.0 bearer auth, basic auth, SSL, optional installation-specific
         * settings - reaches the registry REST client without a library change. Loading the template
         * also auto-registers any OAuth token endpoint URL on the JVM allow-list, which must happen
         * before the client below is constructed. The library's own contract keys are put after the
         * template, so they always win: the registry URL comes from application.properties (the feature
         * switch) and the negative caches stay pinned off.
         */
        Map<String, Object> srTemplate =
                KafkaClientConfig.schemaRegistryProperties(config, keyPrefix + ".properties", templateDefaults);
        Map<String, Object> srConfig = new HashMap<>(srTemplate);
        Object bearerAuthSource = srConfig.get(SchemaRegistryClientConfig.BEARER_AUTH_CREDENTIALS_SOURCE);
        srConfig.put(AbstractKafkaSchemaSerDeConfig.SCHEMA_REGISTRY_URL_CONFIG, registryUrl);
        /*
         * Cache positive results only. Pin Confluent's "missing" (negative) caches to 0 so a not-yet-created
         * schema id is never remembered as absent: a schema registered while the app is running becomes
         * visible on the next lookup, with no stale "not found" lingering until a TTL elapses or the pod is
         * restarted. (These default to 0 already; setting them makes the requirement explicit and durable.)
         */
        srConfig.put(SchemaRegistryClientConfig.MISSING_ID_CACHE_TTL_CONFIG, 0L);
        srConfig.put(SchemaRegistryClientConfig.MISSING_VERSION_CACHE_TTL_CONFIG, 0L);
        srConfig.put(SchemaRegistryClientConfig.MISSING_SCHEMA_CACHE_TTL_CONFIG, 0L);
        passRetiredCacheTtl(config, keyPrefix, srConfig);
        SchemaRegistryClient client = new ManagedCacheSchemaRegistryClient(List.of(registryUrl),
                IDENTITY_MAP_CAPACITY,
                List.of(new JsonSchemaProvider(), new AvroSchemaProvider()),
                srConfig, versionCache);
        /*
         * The serdes inherit the SAME registry client template, then apply their own
         * schema.registry.serde.* overrides on top.
         *
         * Confluent's serdes do not only use the SchemaRegistryClient handed to them: the CSFLE
         * rule executor (EncryptionExecutor.configure) builds its OWN DekRegistryClient from the
         * serde config map alone. Seeded from an empty map, that client inherits no credentials and
         * every DEK lookup reaches the registry unauthenticated, so an encrypted field fails with
         * `Unauthorized; error code: 401` even though this class's own client is fully authenticated
         * against the same registry with the same identity.
         *
         * Duplicating the bearer.auth.* block under schema.registry.serde.* is not a viable
         * workaround for the caller: those keys live in application.properties, whose placeholder
         * references AppConfigReader resolves - and destructively rewrites - at construction, before
         * any @MainApplication credential bootstrap has published its system properties. The
         * registry client template does not have that problem because it is read later, which is
         * precisely why the credentials this method already resolved are the right ones to pass on.
         *
         * Inheriting the template rather than the post-processed srConfig keeps the library's own
         * pins (registry URL, negative-cache TTLs) out of the serde config, so the serdes see only
         * what the application authored.
         */
        Map<String, Object> serdeOverrides = extractSerdeConfig(config, keyPrefix + ".serde.");
        Map<String, Object> extraSerdeConfig = new HashMap<>(srTemplate);
        extraSerdeConfig.putAll(serdeOverrides);
        // serdeOverrides counts the <prefix>.serde.* entries - KMS driver settings for CSFLE, or an identity
        // override for a consumer-side codec - so the label states what is known rather than inferring CSFLE
        // the registry URL as the line writes it: the client may take its basic credentials from the URL,
        // so a user id and password are written as *** and a query string is left out
        String registryWritten = Utility.getInstance().maskUrl(registryUrl);
        log.info("Schema codec ready (registry={}, prefix={}, latestCacheTtlSec={}, types={}, serdeOverrides={}, "
                        + "auth={})", registryWritten, keyPrefix, SchemaRegistryClientConfig.getLatestTTL(srConfig),
                List.of(SchemaType.values()), serdeOverrides.size(),
                bearerAuthSource == null ? "none" : bearerAuthSource);
        return new SchemaCodec(client, registryUrl, extraSerdeConfig);
    }

    /**
     * Pass the retired {@code <prefix>.cache.ttl} to the registry client as {@code latest.cache.ttl.sec}. It once
     * timed a {@link ManagedCache} in front of Confluent's own id and latest-version caches; what it still decides
     * is how soon a subject's new {@code latest} version is picked up, so a value an application still sets keeps
     * that say. An explicit {@code latest.cache.ttl.sec} in the registry client template wins, and a value that
     * is not a duration of zero or more is not passed on (a negative TTL would cache {@code latest} forever).
     *
     * @param config    the application configuration
     * @param keyPrefix the codec's config-key prefix
     * @param srConfig  the registry client configuration, updated in place
     */
    static void passRetiredCacheTtl(ConfigBase config, String keyPrefix, Map<String, Object> srConfig) {
        String retiredKey = keyPrefix + RETIRED_CACHE_TTL;
        String retired = config.getProperty(retiredKey);
        if (retired == null || retired.isBlank()) {
            return;
        }
        String latestKey = SchemaRegistryClientConfig.LATEST_CACHE_TTL_CONFIG;
        if (srConfig.containsKey(latestKey)) {
            log.warn("{} is retired and ignored - the registry client template sets {}", retiredKey, latestKey);
            return;
        }
        int seconds = Utility.getInstance().getDurationInSeconds(retired.trim());
        if (seconds < 0) {
            log.warn("{} is retired, and '{}' is not a duration - {} keeps the registry client's default",
                    retiredKey, retired, latestKey);
            return;
        }
        srConfig.put(latestKey, (long) seconds);
        log.warn("{} is retired - passed to the registry client as {}={}; set {} in the registry client template "
                + "instead", retiredKey, latestKey, seconds, latestKey);
    }

    /**
     * The codec a consume side decodes with: the producer's own codec unless {@code <keyPrefix>.consumer.properties}
     * names a registry client template, in which case a second codec is built by
     * {@link #fromConfig(ConfigBase, String, String)} under the {@code <keyPrefix>.consumer} prefix - the same registry
     * URL (a consumer decodes messages whose ids were minted by the registry its producers use), that template (the
     * producer's file or a second one), {@code <keyPrefix>.consumer.serde.*} overrides on top of it, and its own caches.
     * Some Confluent installations grant a service's registry access per direction - most visibly CSFLE key (KEK) access
     * through separate produce and consume identity pools - so no single identity can decrypt everything the service
     * consumes; this is the seam that lets the two directions carry different identities. Presence is the opt-in: unset
     * or blank (the {@code ${ENV_VAR:}} idiom) returns {@code producerCodec} unchanged, and the registry URL stays the
     * feature switch (a null/blank URL yields {@code null}, as for the producer).
     *
     * <p>Two consequences of the prefix seam: a {@code <keyPrefix>.consumer.serde.*} entry reaches the Confluent
     * deserializer's configuration - and through it the DEK-registry client CSFLE builds from that configuration, where
     * key access is decided - but not the codec's own schema-by-id lookups, which authenticate with the template's
     * identity (when the consume identity must cover those too, the template itself carries it); and the consumer codec
     * reads only its own prefix, so a {@code <keyPrefix>.serde.*} KMS driver credential must be repeated under
     * {@code <keyPrefix>.consumer.serde.*}. Used by minimalist-kafka's auto-start ({@code schema.registry}) and
     * twin-kafka's ({@code secondary.schema.registry}).</p>
     *
     * @param config        the application configuration
     * @param registryUrl   the shared registry URL for this prefix; null/blank means schema features are off
     * @param keyPrefix     the producer's config-key prefix (default {@code schema.registry})
     * @param producerCodec the producer's codec (null when schema features are off)
     * @return the producer's codec when the consumer location is unset or blank, otherwise the consumer's own codec -
     *         null, like the producer's, when the registry URL is not configured
     */
    public static SchemaCodec forConsumer(ConfigBase config, String registryUrl, String keyPrefix,
                                          SchemaCodec producerCodec) {
        String locationKey = keyPrefix + ".consumer.properties";
        String location = config.getProperty(locationKey);
        if (location == null || location.isBlank()) {
            return producerCodec;
        }
        String consumerPrefix = keyPrefix + ".consumer";
        SchemaCodec consumerCodec = fromConfig(config, registryUrl, consumerPrefix);
        if (consumerCodec == null) {
            log.warn("{} is set but {}.url is not - schema features stay off", locationKey, keyPrefix);
        } else {
            log.info("Consume side decodes with its own Schema Registry identity ({}={}, prefix {})",
                    locationKey, location, consumerPrefix);
        }
        return consumerCodec;
    }

    /**
     * @return a fresh, owner-confined serde set (one {@link SchemaSerde} per type) over the shared client
     */
    private Map<SchemaType, SchemaSerde> newSerdes() {
        Map<SchemaType, SchemaSerde> serdes = new EnumMap<>(SchemaType.class);
        serdes.put(SchemaType.JSON, new JsonSchemaSerde(client, registryUrl, extraSerdeConfig));
        serdes.put(SchemaType.AVRO, new AvroSchemaSerde(client, registryUrl, extraSerdeConfig));
        // SchemaType.PROTOBUF is intentionally unregistered - see the class-level Javadoc above.
        // serde(...) below fails clearly (UnsupportedOperationException) rather than silently.
        return serdes;
    }

    /**
     * @return a new {@link Encoder} for one producer owner (e.g. one {@code simple.kafka.notification} instance)
     */
    public Encoder newEncoder() {
        return withSerdeClassLoader(() -> new Encoder(newSerdes()));
    }

    /**
     * @return a new {@link Decoder} for one consumer owner (one
     *         {@link org.platformlambda.mini.kafka.KafkaFlowConsumer})
     */
    public Decoder newDecoder() {
        return withSerdeClassLoader(() -> new Decoder(this, newSerdes()));
    }

    /**
     * @param data the bytes to inspect (maybe {@code null})
     * @return {@code true} if the bytes are Confluent-framed (magic byte + 4-byte id + payload)
     */
    public static boolean isFramed(byte[] data) {
        return data != null && data.length >= 5 && data[0] == MAGIC_BYTE;
    }

    /**
     * @param data Confluent-framed bytes (see {@link #isFramed})
     * @return the global schema id embedded in the frame
     */
    public static int schemaId(byte[] data) {
        return ByteBuffer.wrap(data, 1, 4).getInt();
    }

    /**
     * Look up the registered {@code schemaType} for a global id (shared, thread-safe, cached in memory).
     *
     * @param id the global schema id
     * @return the schema's {@link SchemaType}
     * @throws IllegalStateException if the id cannot be resolved against the registry
     */
    SchemaType schemaTypeOf(int id) {
        try {
            ParsedSchema schema = client.getSchemaById(id);
            return SchemaType.from(schema.schemaType());
        } catch (IOException | RestClientException e) {
            throw new IllegalStateException("Unable to resolve schema id " + id + ": " + e.getMessage(), e);
        }
    }

    /**
     * Resolve a {@code (subject, version)} to a global schema id + type (cached two-tier; see
     * {@link ManagedCacheSchemaRegistryClient#resolve}). This is the producer-side convenience that lets a
     * caller name a subject instead of knowing the global id.
     *
     * @param subject the registered subject name
     * @param version {@code "latest"} (or null/blank) for the newest version, or a positive integer
     * @return the resolved global id and schema type
     * @throws IllegalStateException    if the subject/version cannot be resolved against the registry
     * @throws IllegalArgumentException if {@code version} is neither {@code "latest"} nor a positive integer
     */
    public ResolvedSchema resolve(String subject, String version) {
        if (!(client instanceof ManagedCacheSchemaRegistryClient resolver)) {
            throw new IllegalStateException("subject/version resolution requires ManagedCacheSchemaRegistryClient");
        }
        try {
            return resolver.resolve(subject, version);
        } catch (IOException | RestClientException e) {
            throw new IllegalStateException("Unable to resolve subject '" + subject + "' version '"
                    + version + "': " + e.getMessage(), e);
        }
    }

    private static SchemaSerde serde(Map<SchemaType, SchemaSerde> serdes, SchemaType type) {
        SchemaSerde serde = serdes.get(type);
        if (serde == null) {
            throw new UnsupportedOperationException("schema-type " + type + " is not yet supported");
        }
        return serde;
    }

    /**
     * Visible for tests.
     *
     * @return the shared registry client
     */
    public SchemaRegistryClient client() {
        return client;
    }

    /**
     * Owner-confined producer codec: serialize a value into the Confluent wire format for a known global
     * schema id. Not thread-safe by itself - hold one per single-flight owner (see {@link SchemaCodec}).
     */
    public static final class Encoder {
        private final Map<SchemaType, SchemaSerde> serdes;

        Encoder(Map<SchemaType, SchemaSerde> serdes) {
            this.serdes = serdes;
        }

        /**
         * Serialize using the serde for {@code type}. The schema is fetched by id and NOT registered
         * (auto-register off), so no subject/strategy is involved.
         *
         * @param topic    the destination topic (a serde may derive its subject from it)
         * @param type     the schema type that selects the serde
         * @param schemaId the pre-registered global schema id to frame with
         * @param value    the value to serialize (typically a {@code Map})
         * @return the Confluent-framed bytes
         * @throws UnsupportedOperationException if {@code type} has no registered serde
         */
        public byte[] serialize(String topic, SchemaType type, int schemaId, Object value) {
            return withSerdeClassLoader(() -> serde(serdes, type).serialize(topic, schemaId, value));
        }
    }

    /**
     * Owner-confined consumer codec: decode Confluent-framed bytes by their embedded id. Not thread-safe by
     * itself - hold one per single-threaded owner (see {@link SchemaCodec}).
     */
    public static final class Decoder {
        private final SchemaCodec codec;
        private final Map<SchemaType, SchemaSerde> serdes;

        Decoder(SchemaCodec codec, Map<SchemaType, SchemaSerde> serdes) {
            this.codec = codec;
            this.serdes = serdes;
        }

        /**
         * Read the embedded id, look up the registered {@code schemaType}, and dispatch to the matching serde.
         *
         * @param topic the source topic
         * @param data  the Confluent-framed bytes
         * @return the decoded value as a {@code Map}
         * @throws IllegalArgumentException      if {@code data} is not Confluent-framed
         * @throws UnsupportedOperationException if the embedded schema type has no registered serde
         */
        public Object decode(String topic, byte[] data) {
            if (!isFramed(data)) {
                throw new IllegalArgumentException("payload is not Confluent schema-framed (missing magic byte)");
            }
            return withSerdeClassLoader(() -> serde(serdes, codec.schemaTypeOf(schemaId(data))).decode(topic, data));
        }
    }
}
