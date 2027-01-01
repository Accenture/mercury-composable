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

package org.platformlambda.common;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.platformlambda.automation.http.AsyncHttpClient;
import org.platformlambda.automation.service.MockEventStreamService;
import org.platformlambda.automation.service.MockRemoteRelayService;
import org.platformlambda.automation.service.MockRemoteStreamService;
import org.platformlambda.automation.service.MockSseRelayService;
import org.platformlambda.automation.service.MockHelloWorld;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.*;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.Utility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileWriter;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class TestBase {
    private static final Logger log = LoggerFactory.getLogger(TestBase.class);
    protected static final String HELLO_WORLD = "hello.world";
    protected static final String HELLO_MOCK = "hello.mock";
    protected static final String HELLO_LIST = "hello.list";
    protected static final String HELLO_SLEEPER = "hello.sleeper";
    protected static final String HELLO_SLOW = "hello.slow";
    protected static final String CLOUD_CONNECTOR_HEALTH = "cloud.connector.health";
    protected static final String APP_ID = Utility.getInstance().getDateUuid()+"-"+System.getProperty("user.name");
    private static final String HTTPS_SERVICE_LOADED = "https.service.loaded";
    private static final int WAIT_INTERVAL = 300;
    private static final String PRIVATE_KEY_PATH = "/tmp/key.pem";
    private static final String CERTIFICATE_PATH = "/tmp/cert.pem";
    protected static int port;
    protected static String localHost;

    private static final AtomicInteger startCounter = new AtomicInteger(0);

    @BeforeAll
    static void baseSetup() throws InterruptedException {
        if (startCounter.incrementAndGet() == 1) {
            Platform.setAppId(APP_ID);
            Utility util = Utility.getInstance();
            AppConfigReader config = AppConfigReader.getInstance();
            port = util.str2int(config.getProperty("server.port", "8100"));
            localHost = "http://127.0.0.1:" + port;
            AppStarter.runAsSpringBootApp();
            AutoStart.main(new String[0]);
            AppStarter.runMainApp();
            ServerPersonality.getInstance().setType(ServerPersonality.Type.REST);
            blockingWait(AsyncHttpClient.ASYNC_HTTP_RESPONSE, 20);
            blockingWait(CLOUD_CONNECTOR_HEALTH, 20);
            // you can convert a private function to public when needed
            blockingWait(HELLO_WORLD, 5);
            log.info("Mock cloud ready");
            Platform platform = Platform.getInstance();
            platform.registerPrivate(HELLO_MOCK, new MockHelloWorld(), 10);
            // streaming-response producer (multi-shot reply route) for EventStreamResponseTest -
            // registered before endpoint rendering so the rest.yaml existence check passes
            platform.registerPrivate("hello.event.stream", new MockEventStreamService(), 10);
            platform.registerPrivate("hello.event.relay", new MockSseRelayService(), 10);
            // Event-over-HTTP peer streaming (EventOverHttpStreamTest): a PUBLIC streaming
            // target reachable through /api/event, a PUBLIC single-shot echo for the
            // fallback pins, and the edge relay of the engine-to-engine composition
            platform.registerPrivate("hello.stream.remote", new MockRemoteStreamService(), 10);
            platform.makePublic("hello.stream.remote");
            platform.registerPrivate("hello.single.remote", (headers, input, instance) ->
                    Map.of("echo", input == null? "none" : input), 5);
            platform.makePublic("hello.single.remote");
            platform.registerPrivate("hello.remote.relay", new MockRemoteRelayService(), 10);
            // test registering the same function with an alias route name
            // hello.list is a special function to test returning result set as a list
            platform.registerPrivate(HELLO_LIST, (headers, input, instance) ->
                    Collections.singletonList(input), 5);
            platform.makePublic(HELLO_MOCK);
            // a public function that can exhaust its caller's whole TTL - the regression
            // target for the Event-over-HTTP remote-timeout path (a peer that replies
            // with its own 408 AT the deadline must still be readable by the caller)
            platform.registerPrivate(HELLO_SLEEPER, (headers, input, instance) -> {
                if (input instanceof Map<?, ?> map && map.get("sleep_ms") != null) {
                    util.sleep(Math.min(10000, util.str2long(String.valueOf(map.get("sleep_ms")))));
                }
                return input;
            }, 5);
            platform.makePublic(HELLO_SLEEPER);
            // a function behind a REST endpoint that takes as long as the "ms" query parameter
            // says - the target of the endpoint timeout's tests (RestTimeoutTest)
            platform.registerPrivate(HELLO_SLOW, (headers, input, instance) -> {
                String ms = new AsyncHttpRequest(input).getQueryParameter("ms");
                util.sleep(Math.min(5000, util.str2long(ms == null ? "3000" : ms)));
                return Map.of("late", true);
            }, 10);
            if (generatePrivateKeyAndCert()) {
                System.setProperty("rest.server.ssl.cert", "file:%s".formatted(CERTIFICATE_PATH));
                System.setProperty("rest.server.ssl.key", "file:%s".formatted(PRIVATE_KEY_PATH));
                final String sslCertPath = config.getProperty("rest.server.ssl.cert");
                final String sslKeyPath = config.getProperty("rest.server.ssl.key");
                Vertx vertx = Vertx.vertx();
                HttpServer httpsServer = vertx.createHttpServer(AppStarter.getHttpServerOptions(true, sslCertPath, sslKeyPath));
                httpsServer.requestHandler(request -> request.response()
                        .putHeader("Content-Type", "text/plain")
                        .end("Hello from HTTPS server"));
                httpsServer.listen(8443)
                        .onSuccess(service -> {
                            platform.registerPrivate(HTTPS_SERVICE_LOADED, (headers, input, instance) -> true, 1);
                            log.info("HTTPS server started");
                        })
                        .onFailure(ex -> {
                            log.error("Unable to start https - {}", ex.getMessage());
                            System.exit(-1);
                        });
            }
            blockingWait(HTTPS_SERVICE_LOADED, 20);
            EventEmitter po = EventEmitter.getInstance();
            log.info("Journal ready? {}", po.isJournalEnabled());
            int n = 0;
            while (!po.isJournalEnabled()) {
                Utility.getInstance().sleep(WAIT_INTERVAL);
                n++;
                log.info("Waiting for journal engine to get ready. Elapsed {} ms", n * WAIT_INTERVAL);
            }
            log.info("Event over HTTP config ready? {}", po.isEventHttpConfigEnabled());
            n = 0;
            while (!po.isEventHttpConfigEnabled()) {
                Utility.getInstance().sleep(WAIT_INTERVAL);
                n++;
                log.info("Waiting for Event over HTTP config to get ready. Elapsed {} ms", n * WAIT_INTERVAL);
            }
            // render REST endpoint again with correct config file because the first pass is intentionally to have errors
            System.setProperty("yaml.rest.automation", "classpath:/rest.yaml, classpath:/event-api.yaml");
            AppStarter.renderRestEndpoints();
            System.setProperty("yaml.rest.automation", "classpath:/rest.yaml");
            AppStarter.renderRestEndpoints();
        }
    }

    @AfterAll
    static void cleanUp() {
        File cert = new File(CERTIFICATE_PATH);
        File key = new File(PRIVATE_KEY_PATH);
        if (cert.exists()) {
            cert.deleteOnExit();
        }
        if (key.exists()) {
            key.deleteOnExit();
        }
    }

    private static void blockingWait(String provider, int seconds) throws InterruptedException {
        BlockingQueue<Boolean> bench = new ArrayBlockingQueue<>(1);
        Future<Boolean> status = Platform.getInstance().waitForProvider(provider, seconds);
        status.onSuccess(bench::add);
        if (!Boolean.TRUE.equals(bench.poll(seconds, TimeUnit.SECONDS))) {
            log.error("{} provider not available in {} seconds", provider, seconds);
        }
    }

    protected EventEnvelope httpGet(String host, String path, Map<String, String> headers)
            throws InterruptedException {
        // BlockingQueue should only be used in unit test
        final BlockingQueue<EventEnvelope> bench = new ArrayBlockingQueue<>(1);
        EventEmitter po = EventEmitter.getInstance();
        AsyncHttpRequest req = new AsyncHttpRequest().setMethod("GET").setTargetHost(host).setUrl(path);
        if (headers != null) {
            for (Map.Entry<String, String> kv: headers.entrySet()) {
                req.setHeader(kv.getKey(), kv.getValue());
            }
        }
        EventEnvelope event = new EventEnvelope().setTo(AsyncHttpClient.ASYNC_HTTP_REQUEST).setBody(req);
        Future<EventEnvelope> res = po.asyncRequest(event, 10000);
        res.onSuccess(bench::add);
        return bench.poll(10, TimeUnit.SECONDS);
    }

    private static boolean generatePrivateKeyAndCert() {
        try {
            // Add BouncyCastle provider
            Security.addProvider(new BouncyCastleProvider());
            // Generate RSA key pair
            KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
            keyGen.initialize(2048);
            KeyPair keyPair = keyGen.generateKeyPair();
            // Certificate details
            X500Name issuer = new X500Name("CN=MySelfSigned");
            BigInteger serial = BigInteger.valueOf(System.currentTimeMillis());
            Date notBefore = new Date(System.currentTimeMillis() - 1000L * 60);
            Date notAfter = new Date(System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000); // 1 year validity
            // Build certificate
            X509v3CertificateBuilder certBuilder = new JcaX509v3CertificateBuilder(
                    issuer, serial, notBefore, notAfter, issuer, keyPair.getPublic());
            ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA").build(keyPair.getPrivate());
            X509Certificate cert = new JcaX509CertificateConverter()
                    .setProvider("BC").getCertificate(certBuilder.build(signer));
            cert.verify(keyPair.getPublic());
            // Write certificate to PEM file
            try (JcaPEMWriter certWriter = new JcaPEMWriter(new FileWriter(CERTIFICATE_PATH))) {
                certWriter.writeObject(cert);
            }
            // Write private key to PEM file
            try (JcaPEMWriter keyWriter = new JcaPEMWriter(new FileWriter(PRIVATE_KEY_PATH))) {
                keyWriter.writeObject(keyPair.getPrivate());
            }
            log.info("Private key and certificate saved as 'key.pem' and 'cert.pem'");
            return true;
        } catch (Exception e) {
            log.warn("Unable to generate private key and certificate {}", e.getMessage());
            return false;
        }
    }
}
