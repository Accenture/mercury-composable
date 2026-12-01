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

public final class Evaluator {

    private Evaluator() {}

    /**
     * Evaluate to a number. A boolean result is rejected rather than coerced to 0/1 - a boolean is not
     * a number in this dialect; a caller that wants a boolean evaluates with {@link #evaluateBoolean}.
     */
    public static double evaluateNumber(String expression, EvalContext ctx) {
        Value v = evaluateValue(expression, ctx);
        if (v instanceof BooleanValue) {
            throw new IllegalArgumentException("Boolean result where a number was expected: " + v);
        }
        return v.asDouble();
    }

    public static boolean evaluateBoolean(String expression, EvalContext ctx) {
        Value v = evaluateValue(expression, ctx);
        return v.asBoolean();
    }

    public static Value evaluateValue(String expression, EvalContext ctx) {
        Parser parser = new Parser(expression, true /* strict JS '**' rule */);
        Expr ast = parser.parse();
        return eval(ast, ctx);
    }

    private static Value eval(Expr e, EvalContext ctx) {
        return switch (e) {
            case Expr.NumberLiteral(double en)    -> Value.number(en);
            case Expr.DecimalLiteral ignored      ->
                    throw new IllegalStateException("A decimal literal belongs to a DECIMAL statement");
            case Expr.StringLiteral(String es)    -> Value.str(es);
            case Expr.BooleanLiteral(boolean eb)  -> Value.bool(eb);
            case Expr.Variable ev        -> evalVar(ev, ctx);
            case Expr.Unary u            -> evalUnary(u, ctx);
            case Expr.Binary b           -> evalBinary(b, ctx);
            case Expr.MemberAccess m     -> evalMemberAccess(m, ctx);
            case Expr.Call c             -> evalCall(c, ctx);
            case Expr.Conditional(Expr test, Expr consequent, Expr alternate)
                    -> eval(eval(test, ctx).asBoolean() ? consequent : alternate, ctx);
        };
    }

    private static Value evalVar(Expr.Variable ev, EvalContext ctx) {
        String name = ev.name();
        Object v = ctx.lookup(name);
        return switch (v) {
            case null -> throw new IllegalArgumentException("Unknown identifier: " + name);
            case Double vd -> Value.number(vd);
            case String vs -> Value.str(vs);
            case MathFunction ignored -> throw new IllegalArgumentException("Identifier is a function, not a value: " + name);
            default -> throw new IllegalArgumentException("Unsupported variable type for: " + name);
        };
    }

    private static Value evalUnary(Expr.Unary u, EvalContext ctx) {
        Value r = eval(u.right(), ctx);
        return switch (u.op()) {
            case "+" -> Value.number(finite(+asNumber(r, "unary '+'"), "unary '+'"));
            case "-" -> Value.number(finite(-asNumber(r, "unary '-'"), "unary '-'"));
            case "!" -> Value.bool(!r.asBoolean());
            default  -> throw new IllegalArgumentException("Unsupported unary operator: " + u.op());
        };
    }

    private static Value evalCall(Expr.Call c, EvalContext ctx) {
        String name = calleeName(c.callee());
        Object fnObj;
        if (c.callee() instanceof Expr.MemberAccess || c.callee() instanceof Expr.Variable) {
            fnObj = resolveObject(c.callee(), ctx);
        } else {
            fnObj = null;
        }
        if (fnObj == null) {
            // a misspelled or unsupported function is rejected by name, never a silent no-op
            throw new IllegalArgumentException("Unknown function: " + name);
        }
        if (!(fnObj instanceof MathFunction fn)) {
            throw new IllegalArgumentException("'" + name + "' is not a function");
        }
        double[] arr = c.args().stream()
                .mapToDouble(arg -> asNumber(eval(arg, ctx), "argument of " + name + "()")).toArray();
        return Value.number(finite(fn.apply(arr), name + "()"));
    }

    private static String calleeName(Expr e) {
        if (e instanceof Expr.Variable(String name)) {
            return name;
        }
        if (e instanceof Expr.MemberAccess(Expr target, String property)) {
            return calleeName(target) + "." + property;
        }
        return "expression";
    }

    private static Value evalBinary(Expr.Binary b, EvalContext ctx) {
        // Short-circuit boolean ops
        if ("&&".equals(b.op())) {
            Value l = eval(b.left(), ctx);
            if (!l.asBoolean()) return Value.bool(false);
            return Value.bool(eval(b.right(), ctx).asBoolean());
        }
        if ("||".equals(b.op())) {
            Value l = eval(b.left(), ctx);
            if (l.asBoolean()) return Value.bool(true);
            return Value.bool(eval(b.right(), ctx).asBoolean());
        }

        // Evaluate operands once for non-short-circuit ops
        Value lv = eval(b.left(), ctx);
        Value rv = eval(b.right(), ctx);

        // String concatenation if either side is string
        if ("+".equals(b.op()) && (lv instanceof StringValue || rv instanceof StringValue)) {
            return Value.str(asString(lv) + asString(rv));
        }

        // Numeric arithmetic
        switch (b.op()) {
            case "+"  : return Value.number(finite(asNumber(lv, "+") + asNumber(rv, "+"), "+"));
            case "-"  : return Value.number(finite(asNumber(lv, "-") - asNumber(rv, "-"), "-"));
            case "*"  : return Value.number(finite(asNumber(lv, "*") * asNumber(rv, "*"), "*"));
            case "/"  : return Value.number(finite(asNumber(lv, "/") / asNumber(rv, "/"), "/"));
            case "%"  : return Value.number(finite(asNumber(lv, "%") % asNumber(rv, "%"), "%"));
            case "**" : return Value.number(finite(Math.pow(asNumber(lv, "**"), asNumber(rv, "**")), "**"));
            default: /* next */
        }

        // Relational / equality with string and number support
        switch (b.op()) {
            case "<", "<=", ">", ">=" -> {
                return evalRelational(lv, rv, b);
            }
            case "==", "!=" -> {
                return evalBinaryEquality(lv, rv, b);
            }
            default -> throw new IllegalArgumentException("Unsupported binary operator: " + b.op());
        }
    }

    private static Value evalRelational(Value lv, Value rv, Expr.Binary b) {
        // a string that is a canonical number compares as a number (RFC-0001)
        var numeric = NumericStrings.compare(lv, rv);
        if (numeric != null) {
            return Value.bool(NumericStrings.relation(b.op(), numeric));
        }
        if (lv instanceof StringValue(String ls) && rv instanceof StringValue(String rs)) {
            int cmp = ls.compareTo(rs);
            return switch (b.op()) {
                case "<"  -> Value.bool(cmp <  0);
                case "<=" -> Value.bool(cmp <= 0);
                case ">"  -> Value.bool(cmp >  0);
                case ">=" -> Value.bool(cmp >= 0);
                default   -> throw new IllegalStateException();
            };
        }
        double l = asNumber(lv, b.op());
        double r = asNumber(rv, b.op());
        return switch (b.op()) {
            case "<"  -> Value.bool(l <  r);
            case "<=" -> Value.bool(l <= r);
            case ">"  -> Value.bool(l >  r);
            case ">=" -> Value.bool(l >= r);
            default   -> throw new IllegalStateException();
        };
    }

    private static Value evalBinaryEquality(Value lv, Value rv, Expr.Binary b) {
        // a string that is a canonical number compares as a number: '200' == 200 is 200 == 200 (RFC-0001)
        var numeric = NumericStrings.compare(lv, rv);
        if (numeric != null) {
            return Value.bool("==".equals(b.op()) == (numeric == 0));
        }
        boolean eq;
        switch (lv) {
            case StringValue ls when rv instanceof StringValue(String rs) -> eq = ls.value().equals(rs);
            case BooleanValue lb when rv instanceof BooleanValue(boolean rb) -> eq = lb.value() == rb;
            case NumberValue ln when rv instanceof NumberValue(double rn) -> eq = ln.value() == rn; // NaN == NaN -> false
            default -> throw new IllegalArgumentException("Type mismatch for equality: " + lv + " " + b.op() + " " + rv);
        }
        return Value.bool("==".equals(b.op()) == eq);
    }

    private static Value evalMemberAccess(Expr.MemberAccess m, EvalContext ctx) {
        Object obj = resolveObject(m, ctx);
        if (obj instanceof Double d) return Value.number(d);
        if (obj instanceof MathFunction) throw new IllegalArgumentException("Member is a function; call it with '()'.");
        if (obj == null) throw new IllegalArgumentException("Unknown member access");
        throw new IllegalArgumentException("Unsupported member type in member access");
    }

    private static Object resolveObject(Expr e, EvalContext ctx) {
        if (e instanceof Expr.Variable(String name)) {
            return ctx.lookup(name);
        }
        if (e instanceof Expr.MemberAccess(Expr target1, String property)) {
            Object target = resolveObject(target1, ctx);
            return ctx.member(target, property);
        }
        return null;
    }

    /**
     * A number for arithmetic, a relational comparison or a function argument. A boolean is never a
     * number here - one uniform rejection, whichever operator met it - so a JSON boolean that reached
     * a numeric slot fails by name instead of computing as 1 or 0 (equality already type-checks).
     */
    private static double asNumber(Value v, String context) {
        if (v instanceof NumberValue(double nv))  return nv;
        if (v instanceof BooleanValue) {
            throw new IllegalArgumentException("Boolean operand in '" + context + "': " + v);
        }
        throw new IllegalArgumentException("Expected number in " + context + ", got " + v);
    }

    /**
     * Arithmetic stays finite: a double that overflowed to infinity or lost meaning (NaN) is an error
     * naming the operator, never a value that travels on to render as the identifier 'Infinity' or a
     * settled amount.
     */
    private static double finite(double d, String context) {
        if (Double.isNaN(d)) {
            throw new IllegalArgumentException("Arithmetic result is not a number (NaN) in '" + context + "'");
        }
        if (Double.isInfinite(d)) {
            var cause = "/".equals(context) || "%".equals(context)? "Division by zero or arithmetic overflow"
                    : "Arithmetic overflow";
            throw new IllegalArgumentException(cause + " in '" + context + "' (result " + d + ")");
        }
        return d;
    }

    private static String asString(Value v) {
        if (v instanceof StringValue(String sv))  return sv;
        if (v instanceof NumberValue(double nv))  return numberToString(nv);
        if (v instanceof BooleanValue(boolean bv)) return Boolean.toString(bv);
        return v.toString();
    }

    private static String numberToString(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) return Double.toString(d);
        // Render like JS: integral doubles as integer text, otherwise minimal decimal text.
        return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
    }
}
