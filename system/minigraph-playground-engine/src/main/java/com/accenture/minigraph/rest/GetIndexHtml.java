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

package com.accenture.minigraph.rest;

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.util.Utility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * The web application's entry page: one page in every environment.
 * <p>
 * The page is the shell of the web application. It asks the engine what the application is
 * ({@code GET /api/ui/config}, {@link GetUiConfig}) and shows the modules on offer - the Playground in
 * development mode, and the home view with the service endpoints where no module is offered. So the function
 * no longer chooses between two pages, and it writes nothing into the page.
 * <p>
 * An application binds this function in rest.yaml to "/index.html", which "/" reaches too, and to the route of
 * every view of the web application, so that a reload on a view returns the page and the web application opens
 * the view again. The page lies outside the static content folder, under a name of its own: platform-core and
 * the event script engine each carry a {@code public/index.html}, and in an application the first one on the
 * classpath is served. An application that does not route this function gets that page at "/".
 */
@PreLoad(route = "get.index.html", instances = 10)
public class GetIndexHtml implements TypedLambdaFunction<AsyncHttpRequest, EventEnvelope> {
    private static final Logger log = LoggerFactory.getLogger(GetIndexHtml.class);
    /** the entry page of the web application's bundle */
    static final String ENTRY_PAGE = "/template/webapp.html";
    private final String content;

    public GetIndexHtml() {
        var in = this.getClass().getResourceAsStream(ENTRY_PAGE);
        if (in == null) {
            log.error("Entry page {} not found - rebuild the webapp bundle (npm run release)", ENTRY_PAGE);
        }
        content = Utility.getInstance().stream2str(in);
    }

    @Override
    public EventEnvelope handleEvent(Map<String, String> headers, AsyncHttpRequest input, int instance) {
        return new EventEnvelope().setHeader("Content-Type", "text/html; charset=utf-8").setBody(content);
    }
}
