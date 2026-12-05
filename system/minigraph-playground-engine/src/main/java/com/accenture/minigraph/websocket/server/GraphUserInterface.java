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

package com.accenture.minigraph.websocket.server;

import com.accenture.minigraph.services.GraphCommandService;
import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.annotations.WebSocketService;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.websocket.server.WsEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

@OptionalService("app.env=dev")
@WebSocketService("graph")
public class GraphUserInterface implements LambdaFunction {
    private static final Logger log = LoggerFactory.getLogger(GraphUserInterface.class);
    private static final String GRAPH_COMMAND_SERVICE = GraphCommandService.ROUTE;
    private static final String IN_SUFFIX = ".in";
    
    /**
     * This function will be rendered as a web-socket listener
     * <p>
     * If you want to close the websocket connection for whatever reason, you may issue:
     * Utility.getInstance().closeConnection(txPath, reasonCode, message);
     *
     * @param headers contains routing information of a websocket connection
     * @param body can be string or byte array as per websocket specification
     * @param instance is always 1 because the service is a singleton for each websocket connection
     * @return null because there is nothing to return
     */
    @Override
    public Object handleEvent(Map<String, String> headers, Object body, int instance) {
        // EventEmitter can be used instead of PostOffice when tracing is not required
        EventEmitter po = EventEmitter.getInstance();
        String route;
        String token;
        String txPath;
        if (headers.containsKey(WsEnvelope.TYPE)) {
            String type = headers.get(WsEnvelope.TYPE);
            switch (type) {
                case WsEnvelope.OPEN:
                    // the open event contains route, txPath, ip, path, query and token
                    route = headers.get(WsEnvelope.ROUTE);
                    txPath = headers.get(WsEnvelope.TX_PATH);
                    token = headers.get(WsEnvelope.TOKEN);
                    String ip = headers.get(WsEnvelope.IP);
                    String path = headers.get(WsEnvelope.PATH);
                    po.send(new EventEnvelope().setTo(GRAPH_COMMAND_SERVICE)
                                .setBody(Map.of("in", route, "type", "open")));
                    // the line leaves the query string out: a browser cannot set a header on a
                    // WebSocket, so a token often travels there
                    log.info("Started {}, {}, ip={}, path={}, token={}", route, txPath, ip, path, token);
                    // Surface session id to the client; inverse of id.replace('-','.')+".in" used by REST companion.
                    // The session id is all a human needs to share with an AI agent; the
                    // companion REST endpoints live in the AI docs, not the UI.
                    String publicId = route.substring(0, route.length() - IN_SUFFIX.length()).replace('.', '-');
                    po.send(txPath, "session " + publicId + " started");
                    break;
                case WsEnvelope.CLOSE:
                    // the close event contains route and token for this websocket
                    route = headers.get(WsEnvelope.ROUTE);
                    token = headers.get(WsEnvelope.TOKEN);
                    log.info("Stopped {}, token={}", route, token);
                    po.send(new EventEnvelope().setTo(GRAPH_COMMAND_SERVICE)
                            .setBody(Map.of("in", route, "type", "close")));
                    break;
                case WsEnvelope.BYTES:
                    // the data event for byteArray payload contains route and txPath
                    route = headers.get(WsEnvelope.ROUTE);
                    txPath = headers.get(WsEnvelope.TX_PATH);
                    byte[] payload = (byte[]) body;
                    // just tell the browser that I have received the bytes
                    po.send(txPath, "received " + payload.length + " bytes");
                    log.info("{} got {} bytes", route, payload.length);
                    break;
                case WsEnvelope.STRING:
                    // the data event for string payload contains route and txPath
                    route = headers.get(WsEnvelope.ROUTE);
                    txPath = headers.get(WsEnvelope.TX_PATH);
                    String message = String.valueOf(body).trim();
                    po.send(new EventEnvelope().setTo(GRAPH_COMMAND_SERVICE)
                            .setBody(Map.of("type", "command", "in", route,
                                    "message", message, "out", txPath)));
                    break;
                default:
                    // this should not happen - the line names the event's type and never writes its
                    // headers or its body
                    log.error("Invalid event - unknown type {}", type);
                    break;
            }
        }
        // nothing to return because this is asynchronous
        return null;
    }
}