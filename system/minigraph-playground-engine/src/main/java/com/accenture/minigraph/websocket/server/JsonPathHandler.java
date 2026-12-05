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

import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.annotations.WebSocketService;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.serializers.SimpleXmlParser;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.util.MultiLevelMap;
import org.platformlambda.core.websocket.server.WsEnvelope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@OptionalService("app.env=dev")
@WebSocketService("json")
public class JsonPathHandler implements LambdaFunction {
    private static final Logger log = LoggerFactory.getLogger(JsonPathHandler.class);
    private static final SimpleXmlParser xml = new SimpleXmlParser();
    private static final ConcurrentMap<String, Object> textMap = new ConcurrentHashMap<>();
    private static final String RESPONSE = "response";
    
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
                    // the line leaves the query string out: a browser cannot set a header on a
                    // WebSocket, so a token often travels there
                    log.info("Started {}, {}, ip={}, path={}, token={}", route, txPath, ip, path, token);
                    break;
                case WsEnvelope.CLOSE:
                    // the close event contains route and token for this websocket
                    route = headers.get(WsEnvelope.ROUTE);
                    token = headers.get(WsEnvelope.TOKEN);
                    log.info("Stopped {}, token={}", route, token);
                    textMap.remove(route);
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
                    handleTextMessage(route, txPath, message);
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

    private void handleTextMessage(String route, String txPath, String message) {
        EventEmitter po = EventEmitter.getInstance();
        switch (message) {
            case "help" -> {
                var helpMessage = """                                  
                                    - load: load XML/JSON string as JSON object,
                                    - upload: upload XML/JSON string,
                                    - unload: clear stored JSON object,
                                    - any simple data retrieval or JSON-Path command,
                                    - help: this command
                                    """;
                po.send(txPath, helpMessage);
            }
            case "load" -> textMap.put(route, true);
            case "upload" -> {
                textMap.put(route, true);
                var id = route.replace('.', '-');
                po.send(txPath, "Please upload XML/JSON text to /api/json/content/"+id+"\n");
            }
            case "unload" -> {
                textMap.remove(route);
                po.send(txPath, "JSON unloaded\n");
            }
            default -> {
                if (message.startsWith("{") && message.endsWith("}") && handleHandshake(txPath, message)) {
                    return;
                }
                var text = textMap.get(route);
                if (text instanceof Boolean) {
                    String error = renderXmlOrJson(route, txPath, message);
                    if (error != null) {
                        textMap.remove(route);
                        po.send(txPath, "Invalid JSON/XML - " + error);
                    }
                } else if (text instanceof MultiLevelMap mm) {
                    executeCommand(mm, txPath, message);
                } else {
                    po.send(txPath, "JSON/XML not loaded - you entered: "+message+"\n");
                }
            }
        }
    }

    public static boolean uploadContent(String id, String content) {
        var route = id.replace('-', '.');
        var text = textMap.get(route);
        if (text != null) {
            var dot = route.lastIndexOf('.');
            var txPath = route.substring(0, dot) + ".out";
            String error = renderXmlOrJson(route, txPath, content);
            if (error != null) {
                EventEmitter.getInstance().send(txPath, error);
            }
            return true;
        } else {
            return false;
        }
    }

    private void executeCommand(MultiLevelMap mm, String txPath, String message) {
        var mapper = SimpleMapper.getInstance().getMapper();
        var po = EventEmitter.getInstance();
        po.send(txPath, (message.startsWith("$") ? "JSON-Path " : "Simple retrieval ") + "command: " + message);
        try {
            var result = mm.getElement(message);
            po.send(txPath, mapper.writeValueAsString(result) + "\n");
        } catch (Exception ex) {
            po.send(txPath, ex.getMessage());
        }
    }

    private static String renderXmlOrJson(String route, String txPath, String message) {
        var mapper = SimpleMapper.getInstance().getMapper();
        var po = EventEmitter.getInstance();
        Map<String, Object> map = new HashMap<>();
        if (message.startsWith("<") && message.endsWith(">")) {
            try {
                map.put(RESPONSE, xml.parse(message));
            } catch (Exception e) {
                return e.getMessage();
            }
        }
        if (message.startsWith("{") && message.endsWith("}")) {
            try {
                map.put(RESPONSE, mapper.readValue(message, Map.class));
            } catch (Exception e) {
                return e.getMessage();
            }
        }
        if (message.startsWith("[") && message.endsWith("]")) {
            try {
                map.put(RESPONSE, mapper.readValue(message, List.class));
            } catch (Exception e) {
                return e.getMessage();
            }
        }
        if (map.containsKey(RESPONSE)) {
            try {
                var mm = new MultiLevelMap(map);
                textMap.put(route, mm);
                po.send(txPath, mapper.writeValueAsString(mm.getMap()) + "\n");
                po.send(txPath, "JSON rendered. Please enter simple retrieval or JSON-Path commands.");
                return null;
            } catch (Exception e) {
                return e.getMessage();
            }
        }
        return "Payload cannot be parsed as XML or JSON";
    }

    private static boolean handleHandshake(String txPath, String message) {
        var mapper = SimpleMapper.getInstance().getMapper();
        try {
            var data = mapper.readValue(message, Map.class);
            if (data.containsKey("type")) {
                var po = EventEmitter.getInstance();
                var type = data.get("type");
                if ("ping".equals(type)) {
                    po.send(new EventEnvelope().setTo(txPath).setBody(Map.of("type", "pong")));
                    return true;
                }
                if ("welcome".equals(type)) {
                    po.send(new EventEnvelope().setTo(txPath).setBody("Welcome to JSON-Path Playground"));
                    return true;
                }
            }
        } catch (Exception ignored) {
            // ignore to ignore
        }
        return false;
    }
}