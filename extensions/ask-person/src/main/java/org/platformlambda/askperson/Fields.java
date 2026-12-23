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

import java.util.Map;

/** The fields of a request, read with the refusals that name them. */
final class Fields {
    private static final int BAD_REQUEST = 400;

    private Fields() { }

    static AppException bad(String reason) {
        return new AppException(BAD_REQUEST, reason);
    }

    /** A text the request must carry: a blank one is as good as missing. */
    static String required(Map<String, Object> input, String name) throws AppException {
        var value = optional(input, name);
        if (value == null || value.isBlank()) {
            throw bad(name + " is required");
        }
        return value;
    }

    static String optional(Map<String, Object> input, String name) throws AppException {
        var value = input.get(name);
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return text;
        }
        throw bad(name + " must be text");
    }

    /** True for text that says something. */
    static boolean said(Object value) {
        return value instanceof String text && !text.isBlank();
    }
}
