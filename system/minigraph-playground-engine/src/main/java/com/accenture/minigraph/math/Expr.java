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

import java.math.BigDecimal;
import java.util.List;

public sealed interface Expr
        permits Expr.NumberLiteral, Expr.DecimalLiteral, Expr.StringLiteral, Expr.BooleanLiteral,
        Expr.Variable, Expr.Unary, Expr.Binary,
        Expr.MemberAccess, Expr.Call, Expr.Conditional {

    record NumberLiteral(double value) implements Expr {}
    record DecimalLiteral(BigDecimal value) implements Expr {}
    record StringLiteral(String value) implements Expr {}
    record BooleanLiteral(boolean value) implements Expr {}
    record Variable(String name) implements Expr {}
    record Unary(String op, Expr right) implements Expr {}
    record Binary(String op, Expr left, Expr right) implements Expr {}
    record MemberAccess(Expr target, String property) implements Expr {}
    record Call(Expr callee, List<Expr> args) implements Expr {}
    record Conditional(Expr test, Expr consequent, Expr alternate) implements Expr {}
}