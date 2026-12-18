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

package org.platformlambda.redis;

import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisCommandTimeoutException;
import io.lettuce.core.RedisConnectionException;
import io.lettuce.core.RedisException;
import org.platformlambda.core.exception.AppException;

import java.net.ConnectException;
import java.nio.channels.ClosedChannelException;
import java.util.Locale;

/**
 * Classify a Redis client failure into the status a composable function should reply with. A caller, or a
 * flow's or graph's exception handler that passes the status through faithfully, then sees the failure for
 * what it is instead of a generic 500:
 * <ul>
 *   <li><b>408</b> - the command timed out ({@link RedisCommandTimeoutException}); the message is Lettuce's
 *       ({@code Command timed out after N second(s)}), the same 408 the platform uses for an RPC timeout.</li>
 *   <li><b>503</b> - Redis is unreachable: a connect failure ({@link RedisConnectionException},
 *       {@link ConnectException}, {@link ClosedChannelException}) or a rejected/closed connection
 *       ({@code Currently not connected}, {@code Connection is closed}), or a write that a read-only replica
 *       refused ({@code READONLY}) - the primary has moved in a failover and the connection has not followed
 *       it yet. The message is {@code Redis unavailable - <cause>} - the vocabulary of the
 *       {@code redis.health} check.</li>
 *   <li><b>unclassified (null)</b> - the server answered with a command error ({@link RedisCommandExecutionException},
 *       e.g. {@code WRONGTYPE}) or the failure is not Redis-related; the caller rethrows the original and the
 *       platform's default mapping applies.</li>
 * </ul>
 * The classification walks the cause chain, so a wrapper never hides the failure it carries, and an
 * {@link AppException} already on the chain is returned as-is.
 */
public final class RedisFailure {

    public static final int TIMEOUT = 408;
    public static final int UNAVAILABLE = 503;
    private static final String UNAVAILABLE_PREFIX = "Redis unavailable - ";
    /** How the reply of a read-only replica to a write begins. */
    private static final String READ_ONLY = "READONLY";

    private RedisFailure() {}

    /**
     * Classify a failure.
     *
     * @param failure the exception thrown by a Redis client call (possibly wrapped)
     * @return the AppException to throw (408 or 503), or null when the failure is not a timeout or an outage
     */
    public static AppException classify(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            switch (current) {
                case AppException app -> {
                    return app;
                }
                case RedisCommandTimeoutException timeout -> {
                    return new AppException(TIMEOUT, message(timeout));
                }
                case RedisCommandExecutionException refused when isReadOnlyReply(refused) -> {
                    // a read-only replica answered a write: the primary has moved and this connection has
                    // not followed it yet - the store is unavailable for the moment, and the caller may retry
                    return unavailable(refused);
                }
                case RedisCommandExecutionException ignored -> {
                    // the server answered - a genuine command error is not an outage
                    return null;
                }
                case RedisConnectionException unreachable -> {
                    return unavailable(unreachable);
                }
                case ConnectException unreachable -> {
                    return unavailable(unreachable);
                }
                case ClosedChannelException unreachable -> {
                    return unavailable(unreachable);
                }
                case RedisException disconnected when looksDisconnected(disconnected.getMessage()) -> {
                    return unavailable(disconnected);
                }
                default -> current = current.getCause() == current ? null : current.getCause();
            }
        }
        return null;
    }

    private static AppException unavailable(Throwable cause) {
        return new AppException(UNAVAILABLE, UNAVAILABLE_PREFIX + message(cause));
    }

    /**
     * @param failure the exception thrown by a Redis client call (possibly wrapped)
     * @return {@code true} when the failure, or a cause on its chain, is a Lettuce command timeout
     */
    public static boolean isTimeout(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof RedisCommandTimeoutException) {
                return true;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return false;
    }

    /**
     * @param failure the exception thrown by a Redis client call (possibly wrapped)
     * @return {@code true} when the failure, or a cause on its chain, is the server's {@code READONLY} reply:
     *         the command was a write and the server is a read-only replica, which is what a connection
     *         meets when its primary was demoted by a failover and the connection stayed open
     */
    public static boolean isReadOnly(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof RedisCommandExecutionException refused && isReadOnlyReply(refused)) {
                return true;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return false;
    }

    private static boolean isReadOnlyReply(RedisCommandExecutionException refused) {
        String text = refused.getMessage();
        return text != null && text.startsWith(READ_ONLY);
    }

    private static boolean looksDisconnected(String message) {
        String text = message == null ? "" : message.toLowerCase(Locale.ROOT);
        return text.contains("not connected") || text.contains("connection is closed")
                || text.contains("connection closed") || text.contains("connection reset")
                || text.contains("connection refused");
    }

    private static String message(Throwable failure) {
        return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
    }
}
