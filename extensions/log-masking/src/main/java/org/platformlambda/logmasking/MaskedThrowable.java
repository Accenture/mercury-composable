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

package org.platformlambda.logmasking;

import java.io.Serial;

/**
 * Stands in for an exception whose text a rule has changed: it prints as the exception does - its
 * class name and the masked text, then the frames of the exception itself - since the text of an
 * exception cannot be set. The exception that the application threw is not touched.
 */
final class MaskedThrowable extends Throwable {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * @param text       the exception as it prints, class name first, after the rules
     * @param cause      the cause, masked where a rule changed it
     * @param frames     the frames of the exception itself
     * @param suppressed the suppressed exceptions, masked where a rule changed them
     */
    MaskedThrowable(String text, Throwable cause, StackTraceElement[] frames, Throwable[] suppressed) {
        super(text, cause, true, true);
        setStackTrace(frames);
        for (Throwable one : suppressed) {
            addSuppressed(one);
        }
    }

    /** The text already begins with the class name of the exception that this one stands in for. */
    @Override
    public String toString() {
        return getMessage();
    }

    /** The frames are those of the exception that this one stands in for, set by the constructor. */
    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }
}
