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

package com.accenture.examples.websocket.server;

import org.platformlambda.core.annotations.WebSocketService;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.websocket.server.WsEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@WebSocketService("hello")
public class WsEchoDemo implements LambdaFunction {
    private static final Logger log = LoggerFactory.getLogger(WsEchoDemo.class);

    /**
     * This is an example for a websocket lambda function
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
                    // The line writes the names of the query parameters and never their values:
                    // a browser cannot set a header on a WebSocket, so a token often travels there.
                    List<String> query = queryNames(headers.get(WsEnvelope.QUERY));
                    log.info("Started {}, {}, ip={}, path={}, query={}, token={}", route, txPath, ip, path, query, token);
                    break;
                case WsEnvelope.CLOSE:
                    // the close event contains route and token for this websocket
                    route = headers.get(WsEnvelope.ROUTE);
                    token = headers.get(WsEnvelope.TOKEN);
                    log.info("Stopped {}, token={}", route, token);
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
                    String message = (String) body;
                    // just echo the message
                    po.send(txPath, message);
                    log.info("{} received: {}", route, message);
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

    /**
     * The names of a query string's parameters. A part without an equal sign is left out, since
     * it may be a value by itself.
     *
     * @param query string of the WebSocket's URL, or null
     * @return the names, in the order they were sent
     */
    private static List<String> queryNames(String query) {
        List<String> names = new ArrayList<>();
        if (query != null) {
            for (String part : query.split("&")) {
                int sign = part.indexOf('=');
                if (sign > 0) {
                    names.add(part.substring(0, sign));
                }
            }
        }
        return names;
    }
}