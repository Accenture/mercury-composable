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
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public final class EvalContext {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Map<String, Object> root = new HashMap<>();

    public static EvalContext withDefaults() {
        EvalContext ctx = new EvalContext();

        // Math namespace (populated as we define)
        ctx.root.put("Math", new HashMap<>());

        // Constants
        ctx.define("PI", Math.PI);
        ctx.define("E",  Math.E);

        // Functions (top-level mirrored into Math.*)
        ctx.define("sin",  a -> Math.sin(req1(a)));
        ctx.define("cos",  a -> Math.cos(req1(a)));
        ctx.define("tan",  a -> Math.tan(req1(a)));
        ctx.define("asin", a -> Math.asin(req1(a)));
        ctx.define("acos", a -> Math.acos(req1(a)));
        ctx.define("atan", a -> Math.atan(req1(a)));
        ctx.define("sqrt", a -> Math.sqrt(req1(a)));
        ctx.define("abs",  a -> Math.abs(req1(a)));
        ctx.define("floor",a -> Math.floor(req1(a)));
        ctx.define("ceil", a -> Math.ceil(req1(a)));
        ctx.define("round",a -> roundHalfUp(req1(a)));
        ctx.define("log",  a -> Math.log(req1(a)));
        ctx.define("log10",a -> Math.log10(req1(a)));
        ctx.define("exp",  a -> Math.exp(req1(a)));
        ctx.define("min",  EvalContext::min);
        ctx.define("max",  EvalContext::max);
        ctx.define("pow",  a -> Math.pow(req2(a), a[1]));
        ctx.define("random", a -> { reqN(a, 0, "random"); return RANDOM.nextDouble(); });

        return ctx;
    }

    /** Half up, away from zero (-2.5 gives -3), the same as the f:round plugin; non-finite values pass through. */
    private static double roundHalfUp(double x) {
        if (Double.isNaN(x) || Double.isInfinite(x)) return x;
        return BigDecimal.valueOf(x).setScale(0, RoundingMode.HALF_UP).doubleValue();
    }

    public EvalContext define(String name, double value) {
        root.put(name, value);
        mirrorIntoMath(name, value);
        return this;
    }

    public EvalContext define(String name, MathFunction fn) {
        root.put(name, fn);
        mirrorIntoMath(name, fn);
        return this;
    }

    /** Numbers only; for strings use defineString. */
    public EvalContext defineVariable(String name, double value) {
        root.put(name, value);
        return this;
    }

    /** Define string variable. */
    public EvalContext defineString(String name, String value) {
        root.put(name, value);
        return this;
    }

    public Object lookup(String name) {
        return root.get(name);
    }

    @SuppressWarnings("unchecked")
    public Object member(Object target, String property) {
        if (!(target instanceof Map)) return null;
        return ((Map<String, Object>) target).get(property);
    }

    public Map<String, Object> snapshot() {
        return Collections.unmodifiableMap(root);
    }

    private void mirrorIntoMath(String name, Object v) {
        Object math = root.get("Math");
        if (math instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) math;
            m.put(name, v);
        }
    }

    // Helpers
    private static double req1(double[] a) {
        if (a.length != 1) throw new IllegalArgumentException("Expected 1 argument");
        return a[0];
    }
    private static double req2(double[] a) {
        reqN(a, 2, "pow");
        return a[0];
    }
    private static void reqN(double[] a, int n, String fn) {
        if (a.length != n) throw new IllegalArgumentException("Function " + fn + " expects " + n + " args, got " + a.length);
    }
    private static double min(double... a) {
        if (a.length == 0) return Double.POSITIVE_INFINITY;
        double m = a[0];
        for (int i = 1; i < a.length; i++) m = Math.min(m, a[i]);
        return m;
    }
    private static double max(double... a) {
        if (a.length == 0) return Double.NEGATIVE_INFINITY;
        double m = a[0];
        for (int i = 1; i < a.length; i++) m = Math.max(m, a[i]);
        return m;
    }
}
