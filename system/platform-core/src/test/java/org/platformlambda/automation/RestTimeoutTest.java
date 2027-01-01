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

package org.platformlambda.automation;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.common.TestBase;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.Utility;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The timeout of a REST endpoint is the deadline of each request: a timer of the request
 * itself ends it with a 408 at the timeout. Before, a periodic check of every open request
 * ended it at its next round, up to ten seconds late, and a function that replied before
 * that round was answered with a 200 however far past the timeout it was.
 */
class RestTimeoutTest extends TestBase {
    private static final HttpClient client = HttpClient.newHttpClient();
    private static final String SLOW = "/api/hello/slow";
    private static final String SLOW_TWO = "/api/hello/slow/two";
    private static String base;

    @BeforeAll
    static void resolveBaseUrl() {
        var config = AppConfigReader.getInstance();
        var port = config.getProperty("rest.server.port", config.getProperty("server.port", "8100"));
        base = "http://127.0.0.1:" + port;
    }

    private record Answer(int status, Map<?, ?> body, long elapsedMs) { }

    private CompletableFuture<Answer> call(String pathAndQuery) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + pathAndQuery))
                .timeout(Duration.ofSeconds(20)).header("Accept", "application/json").build();
        long started = System.nanoTime();
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            long elapsed = (System.nanoTime() - started) / 1_000_000;
            return new Answer(response.statusCode(),
                    SimpleMapper.getInstance().getMapper().readValue(response.body(), Map.class), elapsed);
        });
    }

    @Test
    void aSlowFunctionIsAnswered408AtTheTimeoutEveryTime() {
        // five requests, 400 ms apart, to an endpoint of one second in front of a function
        // that takes three. A periodic check would end those that it met at its round and
        // let the others reply: every one of them must get the 408, about a second after
        // it was sent, whenever it was sent
        List<CompletableFuture<Answer>> calls = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            calls.add(call(SLOW + "?ms=3000"));
            Utility.getInstance().sleep(400);
        }
        for (CompletableFuture<Answer> pending : calls) {
            Answer answer = pending.join();
            assertEquals(408, answer.status(), answer.toString());
            assertEquals("Timeout for 1 seconds", answer.body().get("message"));
            assertEquals("error", answer.body().get("type"));
            assertTrue(answer.elapsedMs() >= 1000, "never before the timeout: " + answer);
            assertTrue(answer.elapsedMs() < 2500, "at the timeout, not at a later round: " + answer);
        }
    }

    @Test
    void theDeadlineIsTheEndpointsOwnTimeout() {
        Answer answer = call(SLOW_TWO + "?ms=3500").join();
        assertEquals(408, answer.status(), answer.toString());
        assertEquals("Timeout for 2 seconds", answer.body().get("message"));
        assertTrue(answer.elapsedMs() >= 2000, "never before the timeout: " + answer);
        assertTrue(answer.elapsedMs() < 3400, "before the function would have replied: " + answer);
    }

    @Test
    void aReplyWithinTheTimeoutIsDelivered() throws IOException, InterruptedException {
        Answer answer = call(SLOW_TWO + "?ms=300").join();
        assertEquals(200, answer.status(), answer.toString());
        assertEquals(true, answer.body().get("late"));
        assertTrue(answer.elapsedMs() < 2000, answer.toString());
        // the deadline ended with the request: nothing is written to the connection after
        // the timeout has passed, and the next request on it is answered
        Utility.getInstance().sleep(2300);
        HttpRequest next = HttpRequest.newBuilder(URI.create(base + SLOW_TWO + "?ms=1"))
                .timeout(Duration.ofSeconds(20)).header("Accept", "application/json").build();
        assertEquals(200, client.send(next, HttpResponse.BodyHandlers.ofString()).statusCode());
    }
}
