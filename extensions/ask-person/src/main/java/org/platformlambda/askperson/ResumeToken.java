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

package org.platformlambda.askperson;

import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.serializers.SimpleMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The resume token of RFC-0022 section 5: {@code v1.<payload>.<mac>}, the canonical JSON of {@code {c, e, g, q}} -
 * the correlation id, the expiry in epoch seconds, the graph and the question id - and its HMAC-SHA256 under the
 * installation's signing text, each part base64url without padding. It is ADR-0039's ticket, issued by the engine.
 * <p>
 * A token has one spelling. A part with padding, a payload with a space, a field too many or a whole number written
 * with a fraction is malformed whoever signed it, so that the four runtimes accept the same tokens and no other.
 * Nothing here judges the expiry: the caller does, after it has matched the graph and the transaction.
 */
final class ResumeToken {
    static final String VERSION = "v1";
    private static final String HMAC = "HmacSHA256";
    private static final int MAC_BYTES = 32;
    private static final int UNAUTHORIZED = 401;
    private static final String MALFORMED = "the token is malformed";
    private static final String GRAPH_KEY = "g";
    private static final String CORRELATION_KEY = "c";
    private static final String QUESTION_KEY = "q";
    private static final String EXPIRY_KEY = "e";
    private static final Set<String> FIELDS = Set.of(GRAPH_KEY, CORRELATION_KEY, QUESTION_KEY, EXPIRY_KEY);

    private ResumeToken() { }

    /**
     * What a token states.
     *
     * @param graph the graph that asked
     * @param correlationId the transaction
     * @param questionId the question the token answers
     * @param expiry when the token expires, in epoch seconds
     */
    record Payload(String graph, String correlationId, String questionId, long expiry) {

        Map<String, Object> toMap() {
            var map = new LinkedHashMap<String, Object>();
            map.put(CORRELATION_KEY, correlationId);
            map.put(EXPIRY_KEY, expiry);
            map.put(GRAPH_KEY, graph);
            map.put(QUESTION_KEY, questionId);
            return map;
        }
    }

    static String issue(Payload payload, byte[] key) {
        var encoded = Json.canonical(payload.toMap()).getBytes(StandardCharsets.UTF_8);
        return VERSION + "." + encode(encoded) + "." + encode(mac(encoded, key));
    }

    /**
     * The payload of a token that one of the signing keys signed.
     *
     * @param token the token as a reply presented it
     * @param keys the signing keys, the current one first
     * @return what the token states
     * @throws AppException 401 with the reason, which never holds the token
     */
    static Payload verify(String token, List<byte[]> keys) throws AppException {
        var parts = token.split("\\.", -1);
        if (parts.length != 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            throw new AppException(UNAUTHORIZED, MALFORMED);
        }
        if (!VERSION.equals(parts[0])) {
            throw new AppException(UNAUTHORIZED, "the token's version is not supported");
        }
        var payloadBytes = decode(parts[1]);
        var signature = decode(parts[2]);
        if (payloadBytes.isEmpty() || signature.isEmpty() || signature.get().length != MAC_BYTES) {
            throw new AppException(UNAUTHORIZED, MALFORMED);
        }
        if (!signedByOne(payloadBytes.get(), signature.get(), keys)) {
            throw new AppException(UNAUTHORIZED, "the token's signature is invalid");
        }
        var payload = payloadOf(payloadBytes.get());
        if (payload == null) {
            throw new AppException(UNAUTHORIZED, MALFORMED);
        }
        return payload;
    }

    private static boolean signedByOne(byte[] payload, byte[] signature, List<byte[]> keys) {
        boolean signed = false;
        // every key is tried, so that the time taken does not say which key signed
        for (var key : keys) {
            signed |= MessageDigest.isEqual(mac(payload, key), signature);
        }
        return signed;
    }

    /** The payload that the signed bytes spell, or null when they are not the canonical JSON of the four fields. */
    private static Payload payloadOf(byte[] bytes) {
        var text = utf8(bytes);
        if (text == null) {
            return null;
        }
        Map<?, ?> map;
        try {
            map = SimpleMapper.getInstance().getMapper().readValue(text, Map.class);
        } catch (RuntimeException e) {
            return null;
        }
        if (map == null || !FIELDS.equals(map.keySet()) || !Json.canonical(map).equals(text)) {
            return null;
        }
        if (map.get(GRAPH_KEY) instanceof String graph && !graph.isEmpty()
                && map.get(CORRELATION_KEY) instanceof String cid && !cid.isEmpty()
                && map.get(QUESTION_KEY) instanceof String question && !question.isEmpty()
                && wholeNumber(map.get(EXPIRY_KEY))) {
            return new Payload(graph, cid, question, ((Number) map.get(EXPIRY_KEY)).longValue());
        }
        return null;
    }

    private static boolean wholeNumber(Object value) {
        return value instanceof Integer || value instanceof Long;
    }

    private static String utf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private static byte[] mac(byte[] payload, byte[] key) {
        try {
            var mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));
            return mac.doFinal(payload);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            // HmacSHA256 is part of every Java runtime, and a key of any length but zero is valid
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
    }

    private static String encode(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }

    /** The bytes of a part, or nothing when the part is not the one spelling the encoder gives them. */
    private static Optional<byte[]> decode(String part) {
        try {
            var data = Base64.getUrlDecoder().decode(part);
            return encode(data).equals(part) ? Optional.of(data) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
