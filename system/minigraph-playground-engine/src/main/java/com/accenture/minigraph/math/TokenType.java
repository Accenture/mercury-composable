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

package com.accenture.minigraph.math;

enum TokenType {
    // Single-char tokens
    LPAREN, RPAREN, COMMA, DOT,
    PLUS, MINUS, STAR, SLASH, PERCENT,
    QUESTION, COLON, BANG,
    LT, GT,

    // Multi-char tokens
    DOUBLESTAR,      // **
    LTE, GTE,        // <= >=
    EQEQ, BANGEQ,    // == !=
    AMPAMP, BARBAR,  // logical AND, logical OR

    // Literals / identifiers
    NUMBER,          // 123, 3.14, 1e-5
    STRING,          // 'abc' or "abc"
    IDENTIFIER,      // foo, Math, sin
    TRUE, FALSE,     // boolean literals

    EOF
}