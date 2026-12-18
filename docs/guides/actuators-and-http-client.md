---
title: Actuators & HTTP Client
summary: Built-in actuator endpoints, the AsyncHttpRequest API, and other utility services.
layer: reference
audience: [developer, reference]
keywords: [actuators, health, async http, http client, utilities, reference]
---

# Actuators, HTTP client and More

*Reference: Built-in actuator endpoints, HTTP client API, and utility services.*

> **At a glance**
>
> - **What** — the built-in actuator endpoints (`/info`, `/health`, …), the `AsyncHttpRequest` API,
>   and other utility services.
> - **Why it matters** — these ship with every app for health checks, introspection, and outbound
>   HTTP without extra wiring.
> - **For** developers and operators monitoring and integrating applications.

## Actuator endpoints

The following are actuator endpoints:

```
GET /info
GET /info/routes
GET /info/lib
GET /env
GET /health
GET /livenessprobe
```

| Endpoint       | Purpose                                                        | 
|:---------------|:---------------------------------------------------------------|
| /info          | Describe the application                                       |
| /info/routes   | List all private and public function route names               |
| /info/lib      | List libraries packed with this executable                     |
| /env           | Show selected environment variables and application parameters |
| /health        | Application health check endpoint                              |
| /livenessprobe | Check if application is running normally                       |

For readability, `/info/routes` renders pool-style route families compactly: routes that
differ only by a trailing numeric suffix, with the same number of instances and contiguous
numbering, collapse into one display entry - e.g. the 500 streaming reply lanes appear as
`"async.http.response.stream.0 - 499": 1`. This is display-only; the routing table itself
is unchanged.

## System provided REST endpoints

When REST automation is turned on, the following essential REST endpoints will be provided if they are
not configured in rest.yaml. The "POST /api/event" is used for Event-Over-HTTP protocol and the others
are actuator endpoints.

To override the default parameters such as timeout, tracing and authentication, you can configure them
in rest.yaml.

```yaml
rest:
  - service: "event.api.service"
    methods: ['POST']
    url: "/api/event"
    timeout: 60s
    tracing: true

  - service: "info.actuator.service"
    methods: ['GET']
    url: "/info"
    timeout: 10s

  - service: "lib.actuator.service"
    methods: ['GET']
    url: "/info/lib"
    timeout: 10s

  - service: "routes.actuator.service"
    methods: ['GET']
    url: "/info/routes"
    timeout: 10s

  - service: "health.actuator.service"
    methods: ['GET']
    url: "/health"
    timeout: 10s

  - service: "liveness.actuator.service"
    methods: ['GET']
    url: "/livenessprobe"
    timeout: 10s

  - service: "env.actuator.service"
    methods: ['GET']
    url: "/env"
    timeout: 10s
```

> *Note*: When using the rest-spring-4 library, the actuator endpoints are always available from the
          Spring Boot's HTTP port and they cannot be changed.

## Custom health services

You can extend the "/health" endpoint by implementing and registering lambda functions to be added to the 
"health check" dependencies.

```properties
mandatory.health.dependencies=cloud.connector.health, demo.health
optional.health.dependencies=other.service.health
```

Your custom health service must respond to the following requests:

1. Info request (type=info) - it should return a map that includes service name and href (protocol, hostname and port)
2. Health check (type=health) - it should return a text string or a Map of the health check. e.g. read/write test result. 
   If health check fails, you can throw AppException with status code and error message.

> *Note*: The "href" entry in the health service's response should tell the operator about the target URL
          if the dependency connects to a cloud platform service such as Kafka, Redis, etc.

**What `GET /health` returns.** HTTP **200** with `"status": "UP"` when every *mandatory* check
passes, HTTP **400** with `"status": "DOWN"` when any mandatory check fails (an *optional* check
failing is reported but does not fail the endpoint). The body lists one entry per dependency, carrying
its info-response fields, its health-response status code and — on failure — the message:

```json
{
  "status": "UP",
  "name": "my-app",
  "origin": "20260921...",
  "dependency": [
    {
      "route": "redis.health",
      "required": true,
      "service": "redis",
      "href": "redis://127.0.0.1:6379",
      "status_code": 200,
      "message": "Redis connectivity OK"
    }
  ]
}
```

A failing check appears with its thrown status (e.g. `"status_code": 503`) and message; a
misconfigured route appears with `404` and a `Please check ...` hint. With no dependencies configured
at all, the body carries a `message` reminding you to set `mandatory.health.dependencies` or
`optional.health.dependencies`.

A sample health service is available in the `DemoHealth` class of the `composable-example` project as follows:

```java
@PreLoad(route="demo.health", instances=5)
public class DemoHealth implements LambdaFunction {

    private static final String TYPE = "type";
    private static final String INFO = "info";
    private static final String HEALTH = "health";

    @Override
    public Object handleEvent(Map<String, String> headers, Object input, int instance) {
        /*
         * The interface contract for a health check service includes both INFO and HEALTH responses.
         * The INFO response must be a Map; the HEALTH response may be a String or a Map.
         */
        if (INFO.equals(headers.get(TYPE))) {
            Map<String, Object> about = new HashMap<>();
            about.put("service", "demo.service");
            about.put("href", "http://127.0.0.1");
            return about;
        }
        if (HEALTH.equals(headers.get(TYPE))) {
            /*
             * This is a place-holder for checking a downstream service.
             *
             * Please implement your own logic to test if a downstream service is running fine.
             * If running, just return health status as a String or a Map.
             *
             * Otherwise,
             *      throw new AppException(status, message)
             */
            return Map.of("demo", "I am running fine");
        }
        throw new IllegalArgumentException("type must be info or health");
    }
}
```

### A check that reports from state it already holds — `graph.deployment.health` {#graph-deployment-health}

A health function is called on every `GET /health`, so one that tests its dependency with a blocking call waits out
the dependency's timeout during an outage, and so does the probe that called it. A function can instead report from
state the application already keeps. `graph.deployment.health` is written that way. The `minigraph-deploy-redis`
extension registers it for an engine whose hot-deployed graph sets are held in Redis
([the deployment store](knowledge-graph/ai-agent-guide.md#deployment-store)): the engine's subscription to the store
is kept up by a thread of its own, and the check answers from the subscription's state and makes no call to Redis.

```properties
optional.health.dependencies=graph.deployment.health
```

It is healthy while the instance is subscribed and reconciled, and 503 with the reason once the subscription is cut:

| State of the instance | Its entry in `/health` |
|---|---|
| Subscribed, and the reconcile that follows a subscription has finished | `200`, `{"status": "subscribed and reconciled", "store": "redis graphset:{<namespace>}"}` |
| Not subscribed: Redis cannot be reached, or the connection dropped | `503`, `not subscribed to redis graphset:{<namespace>} - <reason>` |
| Subscribed, the reconcile that follows not finished, or failed | `503`, `subscribed to redis graphset:{<namespace>}, and the reconcile that follows is not finished`, or `... and not reconciled - <reason>` |
| Differs from the store: a set it refused, or one it runs that the store held no record of when it last read the store | `503`, `this instance differs from redis graphset:{<namespace>} - ...; read GET /api/graph-set/deployed, then POST /api/graph-set/sync` |

Name it among the **optional** dependencies. An instance that has lost Redis still serves every graph it has, so the
outage is to be reported and is not to fail `/health`: with the function in the mandatory list an orchestrator's probe
would restart instances that are doing their work. The difference in the last row is as of the instance's last pass
over the store - a reconcile at a subscription, or a sync - while `GET /api/graph-set/deployed` reads the store at
the call.

## AsyncHttpClient service

The "async.http.request" function can be used as a non-blocking HTTP client.

To make an HTTP request to an external REST endpoint, you can create an HTTP request object using the
`AsyncHttpRequest` class and make an async RPC call to the "async.http.request" function like this:

```java
PostOffice po = new PostOffice(headers, instance);
AsyncHttpRequest req = new AsyncHttpRequest();
req.setMethod("GET");
req.setHeader("accept", "application/json");
req.setUrl("/api/hello/world?hello world=abc");
req.setQueryParameter("x1", "y");
List<String> list = new ArrayList<>();
list.add("a");
list.add("b");
req.setQueryParameter("x2", list);
req.setTargetHost("http://127.0.0.1:8083");
EventEnvelope request = new EventEnvelope().setTo("async.http.request").setBody(req);
EventEnvelope res = po.request(request, 5000).get();
// the response is a Java Future and the result is an EventEnvelope
```

> **Trace headers are managed for you.** Do not set `X-Trace-Id` or `traceparent` on the `AsyncHttpRequest`
> inside a traced flow or function — the HTTP client injects them automatically from the current trace context
> (overwriting any value you provide), so distributed traces stay connected across the HTTP boundary and the
> upstream trace is propagated for you. If the call is **not** traced (e.g. an endpoint with `tracing: false`,
> or a standalone / unit-test call), a trace header you set is forwarded as-is — which is what lets you
> propagate a trace to a third-party system, or test an external endpoint with full control over its request
> headers.

By default, your user function is running in a virtual thread.
While the RPC call looks like synchronous, the po.request API will run in non-blocking mode in the same fashion
as the "async/await" pattern.

For reactive programming, you can use the "asyncRequest" API like this:

```java
PostOffice po = new PostOffice(headers, instance);
AsyncHttpRequest req = new AsyncHttpRequest();
req.setMethod("GET");
req.setHeader("accept", "application/json");
req.setUrl("/api/hello/world?hello world=abc");
req.setQueryParameter("x1", "y");
List<String> list = new ArrayList<>();
list.add("a");
list.add("b");
req.setQueryParameter("x2", list);
req.setTargetHost("http://127.0.0.1:8083");
EventEnvelope request = new EventEnvelope().setTo("async.http.request").setBody(req);
Future<EventEnvelope> res = po.asyncRequest(request, 5000);
res.onSuccess(response -> {
   // do something with the result 
});
```

## Send HTTP request body for HTTP PUT, POST and PATCH methods

For most cases, you can just set a HashMap into the request body and specify content-type as JSON or XML.
The system will perform serialization properly.

Example code may look like this:

```java
AsyncHttpRequest req = new AsyncHttpRequest();
req.setMethod("POST");
req.setHeader("accept", "application/json");
req.setHeader("content-type", "application/json");
req.setUrl("/api/book");
req.setTargetHost("https://service_provider_host");
req.setBody(mapOfKeyValues);
// where keyValues is a HashMap
```

## Send HTTP request body as a stream

For larger payload, you may use the streaming method. See sample code below:

```java
int len;
byte[] buffer = new byte[4096];
FileInputStream in = new FileInputStream(myFile);
EventPublisher publisher = new EventPublisher(timeoutInMIlls);
while ((len = in.read(buffer, 0, buffer.length)) != -1) {
    publisher.publish(buffer, 0, len);
}
// closing the output stream would send a EOF signal to the stream
publisher.publishCompletion();
// tell the HTTP client to read the input stream by setting the streamId in the AsyncHttpRequest object
req.setStreamRoute(publisher.getStreamId());
```

## Read HTTP response body stream

If content length is not given, the response body would arrive as a stream.

Your application should check if the HTTP response header "stream" exists. Its value is the input "streamId".

You can process the input stream using the FluxConsumer class like this.
Please note that the FluxConsumer is typed. If you do not know the data type for the stream content, use
`Object` for untyped read and test the object type of the incoming messages in the content stream.

```java
String streamId = headers.get("stream");
long ttl = 10000; // anticipated time in milliseconds to stream the content
FluxConsumer<Map<String, Object>> fc = new FluxConsumer<>(streamId, ttl);
fc.consume(
    data -> {
        // handle incoming message
    },
    e -> {
        // handle exception where e is a Throwable
    },
    () -> {
        // handle stream completion
    }
);
```

By default, a user function is executed in a virtual thread which effectively is an "async" function and
the PostOffice "request" API operates in the non-blocking "await" mode.

## Rendering a small payload of streaming content

If the streaming HTTP response is certain to be a small payload (i.e. Kilobytes), you can optimize
the rendering by adding the HTTP request header (X-Small-Payload-As-Bytes=true) in the AsyncHttpRequest object.

```java
AsyncHttpRequest req = new AsyncHttpRequest();
req.setMethod("GET");
req.setUrl("/api/some/binary/content");
req.setTargetHost("https://service_provider_host");
req.setHeader("X-Small-Payload-As-Bytes", "true");
```

Note that the AsyncHttpClient will insert a custom HTTP response header "X-Content-Length" to show the size
of the payload.

> IMPORTANT: This optimization does not validate the size of the streaming content. Therefore, it is possible for
             the streaming content to trigger an "out of memory" exception. You must make sure the streaming content
             is small enough before using the "X-Small-Payload-As-Bytes" HTTP request header.

## Content length for HTTP request

If you do not set the "Content-Length" HTTP header, the AsyncHttpClient will use the "chunking" method to send
your payload for PUT, POST and PATCH methods.

If you set the "Content-Length" HTTP header, it must be a correct size of the payload when rendered as a byte array.
Setting an incorrect value would produce suboptimal outcome.

For file upload using the streaming method, please refer to the section of "Send HTTP request body as a stream" above.
Note that the "Content-Length" HTTP header will be ignored by the AsyncHttpClient so that the system can compute
the correct value.

## Multipart file upload

The "multipart/form-data" file upload protocol is supported for client side and server side.

You can upload single file or multiple files in a single HTTP request.

1. Client side is handled by the AsyncHttpClient composable function with the route name "async.http.request".
2. Server side is processed by the `handleMultiPartContent` method in the HttpRouter class.

Please refer to the `FileUploadDemo` class in the "lambda-example" for a REST endpoint reference implementation
and the `MultiPartFileUploadTest` class in the unit tests for the client side handling.

## Using AsyncHttpClient by configuration

The "async.http.request" service can be used as a task in a flow. The following flow configuration example
illustrates using it as a task.

```yaml
flow:
  id: 'http-client-by-config'
  description: 'Demonstrate use of the Async HTTP client using configuration means'
  ttl: 10s

first.task: 'http.client'

tasks:
  - name: 'http.client'
    input:
      - 'text(/api/echo/test) -> url'
      - 'text(PUT) -> method'
      - 'text(http://127.0.0.1:${server.port}) -> host'
      - 'input.body -> body'
      - 'text(world) -> parameters.query.hello'
      - 'text(application/json) -> headers.content-type'
      - 'text(application/json) -> headers.accept'
      - 'text(5000) -> headers.x-ttl'
    process: 'async.http.request'
    output:
      - 'text(application/json) -> output.header.content-type'
      - 'result -> output.body'
    description: 'Return result'
    execution: end
```

The interface contract for the AsyncHttpClient is the AsyncHttpRequest object. The following table lists
the parameters where parameters.query, body and cookies are optional.

| Parameter        | Usage                                     | Example                               |
|:-----------------|:------------------------------------------|:--------------------------------------|
| method           | HTTP method                               | GET                                   |
| host             | Protocol and domain name (or IP address)  | https://demo.platformlambda.org       |
| url              | URI path                                  | /api/hello/world                      |
| parameters.query | Query parameter key-value                 | parameters.query.hello=world          |
| headers          | HTTP request headers                      | headers.content-type=application/json |
| headers.x-ttl    | HTTP timeout in milliseconds              | headers.x-ttl=5000                    |
| body             | HTTP request body for PUT, POST and PATCH | {"hello": "world"}                    |
| cookies          | Cookie key-value                          | cookies.session-id=12345              |

### HTTP timeout (X-TTL)

The flow's `ttl` (or a task-level `ttl` override) bounds the **event call** to the
`async.http.request` function - it cannot reach inside the function to govern the HTTP
operation itself. Set the HTTP timeout explicitly with the reserved `X-TTL` request header,
expressed in **milliseconds** (`text(5000) -> headers.x-ttl`). Without it, the AsyncHttpClient
uses its own 30-second default, decoupled from your flow deadline.

The same header also rides the outgoing request on the wire, so a downstream Mercury service
adopts it as its processing deadline — the end-to-end deadline propagation described in the
[REST automation timeout grammar](rest-automation/rest-grammar.md). Give the HTTP call a budget shorter
than the calling flow or graph deadline, so an HTTP timeout surfaces as a catchable error in
the caller instead of the caller itself expiring first.

## Starting a flow programmatically

To start an "event" flow from a unit test, you may use the helper class "FlowExecutor" under the "Event Script" module.

Examples of some APIs are as follows:

```java
// launch a flow asychronously
public void launch(String originator, String flowId, Map<String, Object> dataset,
                       String correlationId);
// launch a flow asychronously with tracing
public void launch(String originator, String traceId, String tracePath, String flowId,
                       Map<String, Object> dataset, String correlationId);
// launch a flow asychronously and tracing
public void launch(PostOffice po, String flowId, Map<String, Object> dataset,
                        String correlationId);
// launch a flow with callback and tracing
public void launch(PostOffice po, String flowId, Map<String, Object> dataset,
                        String replyTo, String correlationId);
// launch a flow and expect a future response
public Future<EventEnvelope> request(PostOffice po, String flowId, Map<String, Object> dataset,
                                     String correlationId, long timeout);
```

The following unit test emulates a HTTP request to the flow named "header-test".

```java
@Test
public void internalFlowTest() throws ExecutionException, InterruptedException {
    final long TIMEOUT = 8000;
    String traceId = Utility.getInstance().getUuid();
    String cid = Utility.getInstance().getUuid();
    PostOffice po = new PostOffice("unit.test", traceId, "INTERNAL /flow/test");
    String flowId = "header-test";
    Map<String, Object> headers = new HashMap<>();
    Map<String, Object> dataset = new HashMap<>();
    dataset.put("header", headers);
    dataset.put("body", Map.of("hello", "world"));
    headers.put("user-agent", "internal-flow");
    headers.put("accept", "application/json");
    headers.put("x-flow-id", flowId);
    FlowExecutor flowExecutor = FlowExecutor.getInstance();
    EventEnvelope result = flowExecutor.request(po, flowId, dataset, cid, TIMEOUT).get();
    assertInstanceOf(Map.class, result.getBody());
    Map<String, Object> body = (Map<String, Object>) result.getBody();
    // verify that input headers are mapped to the function's input body
    assertEquals("header-test", body.get("x-flow-id"));
    assertEquals("internal-flow", body.get("user-agent"));
    assertEquals("application/json", body.get("accept"));
}
```

The dataset must contain at least the "body" key-value so that input data mapping is possible in a flow.

For the built-in HTTP flow adapter, the dataset would contain the following:

```java
// convert HTTP context to flow "input" dataset
Map<String, Object> dataset = new HashMap<>();
dataset.put("header", request.getHeaders());
dataset.put("body", request.getBody());
dataset.put("cookie", request.getCookies());
dataset.put("path_parameter", request.getPathParameters());
dataset.put("method", request.getMethod());
dataset.put("uri", request.getUrl());
dataset.put("query", request.getQueryParameters());
dataset.put("stream", request.getStreamRoute());
dataset.put("ip", request.getRemoteIp());
dataset.put("filename", request.getFileName());
dataset.put("session", request.getSessionInfo());
```

For a Kafka flow adapter, the dataset should contain headers and body mapped from the Kafka event.

For other flow adapters, you may use different set of key-values.

## Writing your own Flow Adapters

A flow adapter bridges an external source (an HTTP request, a Kafka topic, a file, a queue, …) into an
Event Script flow: it receives the input, builds the flow dataset (headers + body, as shown above), and
invokes the target flow by its id. Two adapters in this codebase are worked references that cover both the
synchronous and the asynchronous shapes:

- the **built-in HTTP flow adapter** (`http.flow.adapter`) — the synchronous request/response path; and
- the **Kafka flow adapter** in the `minimalist-kafka` library — the asynchronous, topic-driven path.
  Its `KafkaFlowAdapter` is a minimal, complete template to model your own adapter on: a source loop that
  maps each event to a dataset and dispatches it to a flow. See the
  [Minimalist Kafka](minimalist-kafka.md) guide and the runnable `examples/kafka-demo` worked example.

Use whichever is closer to your source as the starting point.

## Application log format

The system supports 3 types of log formats. You can set "log.format" parameter in application.properties to change
the log format or override it at runtime using the Java "-D" argument. e.g.

```shell
java -Dlog.format=json -jar myapp.jar
```

| Format  | Description                                                                   | 
|:--------|:------------------------------------------------------------------------------|
| text    | this is the default log format                                                |
| json    | application log will be printed in JSON format with line feed and indentation |
| compact | JSON format without line feed and indentation                                 |

text and json formats are for human readers and compact format is designed for log analytics system.

To leverge the advantage of json log format, your application may log JSON using the
parameter formatter `{}` with a single Map parameter like this:

```java
var message = new HashMap<>();
message.put("id", id);
message.put("status", "completed");
message.put("notes", "Just a demo");
log.info("{}", message);
```

## Customize log4j configuration

The log4j configuration templates are available in the main "resources" folder of the platform-core.
If you want to adjust the "loggers" section in log4j, please copy the required XML files to
the main "resources" folder in your application.

| File               | Description                                                       | 
|:-------------------|:------------------------------------------------------------------|
| log4j2.xml         | this is the default configuration file for logging in text format |
| log4j2-json.xml    | configuration file for logging in JSON format                     |
| log4j2-compact.xml | configuration file for logging in COMPACT format                  |

The default log4j2.xml configuration file looks like this:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<Configuration status="INFO">
    <Appenders>
        <Console name="Console" target="SYSTEM_OUT">
            <PatternLayout pattern="%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level %logger:%line - %msg%n" />
        </Console>
    </Appenders>
    <Loggers>
        <Root level="${env:LOG_LEVEL:-INFO}" additivity="false">
            <AppenderRef ref="Console" />
        </Root>
    </Loggers>
</Configuration>
```

The root level is the environment variable `LOG_LEVEL`, and `INFO` when it is not set.

**DEBUG is a development setting.** `LOG_LEVEL=DEBUG` turns on the DEBUG lines of the engine and of every
library. One of them is the HTTP client's: `async.http.request` then writes every outbound request in full - the
URL with its query string, every header and the body - and a response of a known length in the same way, for the
API fetcher, an Event-over-HTTP call, a REST relay and a call of your own alike. Nothing in those lines is
masked. Keep the level above DEBUG wherever real credentials or personal data are in use
([What the log holds, and what the engine masks](observability.md#log-content)).

In the "loggers" section, you can add the classes that log4j is to log at a level of their own.

Please note that the "AppenderRef" must point to the same "Appenders" in the XML file.

The trace record of a traced function needs no entry in that section: it is written whatever the level says
(see [What a trace records](observability.md#metrics)). A copy of an earlier file names the logger
`org.platformlambda.core.services.Telemetry` at `INFO`; it keeps working, and that line has no effect.

To pass every line through masking rules of your own before an appender writes it, see
[Log Masking](log-masking.md): the elective `log-masking` extension ships these three files with that step in
place.

## Handling numbers in a Map

The system assumes each key of a Map object to be a text string. If you use integer as a key,
it will be converted to a text string. The assumed Map class is `Map<String, Object>`.

Numbers in a value are handled differently in two cases.

*Serialization of an event envelope*: this is done using the MsgPack protocol for binary
JSON. The serialization process is optimized for performance and payload size. As a result,
a small number that is declared as Long will be serialized as an Integer (Long uses 8 bytes
and Integer uses 2 or 4 bytes).

*Serialization of nested Map in a PoJo*: this is done using the GSON library. It is optimized
for type matching. Integers are treated as Long numbers.

If you want to enforce Integer or Long, please design a PoJo to fit your use case.

However, floating point numbers (Float and Double) are rendered without type matching.

For untyped numbers, you may use the convenient type conversion methods in the platform-core's
Utility class (import `org.platformlambda.core.util.Utility`; obtain it with
`Utility.getInstance()`). For examples, util.str2int and util.str2long.
<br/>

## See also

- [Reserved Names & Headers](reserved-names-and-headers.md) — system-reserved routes and headers.
- [API Overview](api-overview.md) — the core APIs.
