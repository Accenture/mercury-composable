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

package com.accenture.minigraph.features;

import org.platformlambda.core.util.AppConfigReader;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The header names whose values the API fetcher's two header logs never hold.
 * <p>
 * A header log saves a provider's request or response headers into a graph's state, and any later
 * node can read the state and map it to the response. Four names are always masked: Authorization,
 * Proxy-Authorization, Cookie and Set-Cookie. The parameter {@code fetcher.mask.extra.headers} adds
 * names: a comma-separated list, each name trimmed, an empty item ignored. No parameter takes a name
 * of the base out. A name is compared as a whole name, in any case. The entry keeps the header's name
 * and holds {@code ***} in place of its value, so the log shows that the header was there.
 * <p>
 * This is a best effort for the names it knows: a credential in a header of another name is logged
 * as it is. A feature of your own may use the same rule through {@link #configured()}.
 */
public final class HeaderMask {
    /** The parameter that adds header names to the base. */
    public static final String EXTRA_HEADERS = "fetcher.mask.extra.headers";
    /** What a header log holds in place of a masked value. */
    public static final String MASKED = "***";
    private static final Set<String> BASE = Set.of("authorization", "proxy-authorization", "cookie", "set-cookie");
    // read once, with the application configuration, when the first feature that uses it is loaded
    private static final HeaderMask APPLICATION_RULE = of(AppConfigReader.getInstance().getProperty(EXTRA_HEADERS));
    private final Set<String> names = new HashSet<>(BASE);

    private HeaderMask(String extraHeaders) {
        if (extraHeaders != null) {
            for (String name : extraHeaders.split(",")) {
                String trimmed = name.trim();
                if (!trimmed.isEmpty()) {
                    names.add(trimmed.toLowerCase(Locale.ROOT));
                }
            }
        }
    }

    /**
     * The rule of this application: the base, and the names of {@code fetcher.mask.extra.headers}
     *
     * @return the configured rule
     */
    public static HeaderMask configured() {
        return APPLICATION_RULE;
    }

    /**
     * A rule with the base and the names of a list
     *
     * @param extraHeaders comma-separated header names (may be null or empty)
     * @return the rule
     */
    public static HeaderMask of(String extraHeaders) {
        return new HeaderMask(extraHeaders);
    }

    /**
     * Tell if a header's value is masked
     *
     * @param name of the header, in any case
     * @return true when a header log holds *** in place of this header's value
     */
    public boolean masks(String name) {
        return name != null && names.contains(name.toLowerCase(Locale.ROOT));
    }

    /**
     * The value that a header log holds for a header
     *
     * @param name of the header, in any case
     * @param value of the header
     * @return *** for a masked header, and the value for any other
     */
    public String logged(String name, String value) {
        return masks(name) ? MASKED : value;
    }
}
