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

package com.accenture.minigraph.common;

import java.util.Collection;
import java.util.Map;

/**
 * What a line writes about the body of a failing response.
 * <p>
 * An error text is written. A structured error body is a payload - a provider's error body, for
 * one - so it is named by its kind and its size and is not written. The caller receives the body
 * as before.
 */
public final class ErrorSummary {

    private ErrorSummary() {
        // a utility class
    }

    /**
     * The text for an error body
     *
     * @param error body of the failing response (may be null)
     * @return "error=" and the text, the kind and size of a structured body, or "no error text"
     */
    public static String of(Object error) {
        return switch (error) {
            case null -> "no error text";
            case Map<?, ?> map -> "error body not written (a map of " + map.size() + " keys)";
            case Collection<?> list -> "error body not written (a list of " + list.size() + " items)";
            case byte[] bytes -> "error body not written (" + bytes.length + " bytes)";
            default -> "error=" + error;
        };
    }
}
