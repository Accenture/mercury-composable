---
title: Event Envelope Reference
summary: The EventEnvelope and PostOffice API — structure, headers, body, and the messaging methods
  between functions.
layer: reference
audience: [developer, reference]
keywords: [event envelope, postoffice, messaging, api, headers, body, reference]
---

# Event Envelope Reference

*Reference: Complete API reference for `EventEnvelope` and `PostOffice`.*

> **At a glance**
>
> - **What** — the `EventEnvelope` message container and the `PostOffice` API: structure, headers,
>   body, and the methods functions use to message each other.
> - **Why it matters** — every event on the bus is an `EventEnvelope`; understanding it is the
>   prerequisite for advanced function patterns, error handling, and distributed tracing.
> - **For** developers writing functions that go beyond simple request/response.

`EventEnvelope` is the universal message container in Mercury Composable. Every event that
travels through the event bus — whether triggered by an HTTP request, a flow step, or a direct
`PostOffice` call — is carried inside an `EventEnvelope`. Understanding its structure is
prerequisite for advanced function patterns, error handling, and distributed tracing.

**Package:** `org.platformlambda.core.models`

---

## Structure overview

An envelope has three distinct, independent parts:

| Part | Java type | Purpose |
|------|-----------|---------|
| **Body** | `Object` (PoJo, `Map<String,Object>`, Java primitive, `byte[]`) | The event payload. Serialized as MsgPack on the event bus; JSON at HTTP boundaries. |
| **Headers** | `Map<String, String>` | User-defined key-value parameters passed directly to `handleEvent`. Keys and values are always strings. |
| **Metadata** | Various fields | Routing address, trace ID, correlation ID, status code, execution timing, exception state. Managed by the framework; user code reads but rarely writes. |

The framework serializes and deserializes the body automatically — user code never calls MsgPack
directly for event transport. (For an application's *own* binary serialization, such as a cached
value, `MsgPack.packMapOrList` / `unpackMapOrList` are available as a general purpose codec — see
[API Overview → Binary serialization with MsgPack](api-overview.md#binary-serialization-with-msgpack).)

A payload nested deeper than 64 maps and lists is refused as a decoding error, the envelope map being level 1, so a
body may nest 63 levels (`MsgPack.MAX_DEPTH`; the Rust engine applies the same limit). The limit keeps a crafted payload
from exhausting the decoder's stack: `MsgPack` throws `IOException: Nesting deeper than 64 levels`, `EventEnvelope`
reports it as an `IllegalArgumentException`, and the Event API answers such a request with HTTP 400.
A header that promises more than the input holds is refused at the header, before anything is allocated for its
declared length or count, and so is the format byte `0xc1`, which the specification never uses; the shared vector file
`msgpack-hostile-header-vectors.json` pins the same inputs in both engines.

Empty input decodes as an empty map, so an empty byte array is an empty envelope and never a decoding error; the
canonical package decoder refuses it, because a package is never empty. This engine is the reference implementation
and the Rust engine follows it.

Bytes after the top-level container, well-formed or not, are refused as a decoding error: a payload holds exactly one
value, in the event codec as in the canonical package decoder. `MsgPack` throws `IOException: Unexpected bytes after
the value at offset N`, `EventEnvelope` reports it as an `IllegalArgumentException`, and the Event API answers such a
request with HTTP 400; the Rust engine applies the same rule.

---

## Creating an EventEnvelope

### Constructors

```java
// Default constructor — assigns a random UUID as the envelope ID
EventEnvelope event = new EventEnvelope();

// Deserialize from a previously serialized byte array
EventEnvelope event = new EventEnvelope(byte[] bytes);

// Reconstruct from a map representation (e.g. from toMap())
EventEnvelope event = new EventEnvelope(Map<String, Object> map);
```

### Static factories

```java
// Equivalent to new EventEnvelope()
EventEnvelope event = EventEnvelope.of();

// Equivalent to new EventEnvelope(byte[])
EventEnvelope event = EventEnvelope.of(byte[] bytes);

// Equivalent to new EventEnvelope(Map)
EventEnvelope event = EventEnvelope.of(Map<String, Object> map);
```

### Builder pattern

All `set*` methods return `this`, enabling fluent construction:

```java
EventEnvelope event = new EventEnvelope()
    .setTo("v1.get.profile")
    .setHeader("profile_id", "100")
    .setHeader("tenant", "acme")
    .setBody(requestMap)
    .setCorrelationId("req-abc-123");
```

---

## Body methods

The body is the event payload. The framework maps it to the typed `input` argument of
`handleEvent` and wraps the return value into the response envelope automatically.

### `getBody()`

| Return type |
|---|
| `Object` |

Returns the deserialized body. Type depends on what the sender set. Typically `Map<String,Object>` or a PoJo.

### `getBody(Class<T> toValueType)`

| Return type |
|---|
| `T` |

Deserializes the body to the given PoJo class using the framework's registered serializer.

### `getBody(Class<T> toValueType, Class<?>... parameterClass)`

| Return type |
|---|
| `T` |

Deserializes a generic type (e.g. `List<Profile>`). Pass the container class and the element class(es).

### `getBodyAsListOfPoJo(Class<T> toValueType)`

| Return type |
|---|
| `List<T>` |

Convenience method to deserialize a body that is a JSON array into a typed list.

### `getRawBody()`

| Return type |
|---|
| `Object` |

Returns the body before any deserialization. May be a `byte[]`, `Map`, or primitive depending on transport.

### `getOriginalBody()`

| Return type |
|---|
| `Object` |

Returns the body exactly as set by the sender, without any intermediate serialization. Useful for debugging.

### `setBody(Object body)`

| Return type |
|---|
| `EventEnvelope` |

Sets the body. Accepts any PoJo, `Map<String,Object>`, Java primitive, or `byte[]`. Returns `this`.

### Declaring EventEnvelope as the input type

To access the full envelope (including metadata) inside a function, declare `EventEnvelope`
as the input type in the `TypedLambdaFunction` signature:

```java
@PreLoad(route = "v1.inspect.event")
public class InspectEvent implements TypedLambdaFunction<EventEnvelope, Map<String, Object>> {

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers,
                                           EventEnvelope input, int instance) throws Exception {
        String traceId = input.getTraceId();
        String internalCorrelationId = input.getCorrelationId();
        Object body = input.getBody();
        return Map.of("trace", traceId, "body", body);
    }
}
```

This pattern is also required when a function is annotated with
[`@EventInterceptor`](annotations-reference.md#eventinterceptor).

---

## Header methods

Headers are `String → String` parameters attached to an event. They are delivered directly
to the `headers` argument of `handleEvent` — they are not HTTP headers. A function bound to a
REST endpoint receives the HTTP headers inside its `AsyncHttpRequest` input
(`input.getHeader(name)`, case-insensitive); a flow maps them as `input.header.<name>`.

### `getHeaders()`

| Return type |
|---|
| `Map<String, String>` |

Returns all user-defined headers as an immutable map.

### `getHeader(String key)`

| Return type |
|---|
| `String` |

Returns the value for a single header key, or `null` if absent.

### `setHeader(String key, Object value)`

| Return type |
|---|
| `EventEnvelope` |

Sets a header. The value is converted to `String` via `toString()`. Returns `this`.

### `setHeaders(Map<String, String> headers)`

| Return type |
|---|
| `EventEnvelope` |

Replaces all headers with the provided map. Returns `this`.

### Reserved internal header names

The framework injects the following keys into the `headers` Map parameter of `handleEvent`.
These keys are read-only context — do not set them on outgoing envelopes:

| Key | Value |
|-----|-------|
| `my_route` | Route name of the currently executing function |
| `my_trace_id` | Distributed trace ID for this transaction |
| `my_trace_path` | Trace path of this transaction - for an HTTP request, the method and the URI path |

Access these inside a function to preserve the trace when constructing a `PostOffice`:

```java
PostOffice po = PostOffice.trackable(headers, instance);
```

---

## Routing and metadata methods

### `getId()`

| Return type |
|---|
| `String` |

The envelope's unique ID. Assigned automatically on construction (UUID).

### `setId(String id)`

| Return type |
|---|
| `EventEnvelope` |

Override the auto-assigned ID. Rarely needed. Returns `this`.

### `getTo()`

| Return type |
|---|
| `String` |

The destination route. Set by the sender or by the flow engine.

### `setTo(String to)`

| Return type |
|---|
| `EventEnvelope` |

Set the destination route for this event. Returns `this`.

### `getFrom()`

| Return type |
|---|
| `String` |

The originating route. Populated automatically by `PostOffice`.

### `setFrom(String from)`

| Return type |
|---|
| `EventEnvelope` |

Overrides the sender identity. Returns `this`.

### `getReplyTo()`

| Return type |
|---|
| `String` |

The route to which the response should be sent (used in async patterns).

### `setReplyTo(String replyTo)`

| Return type |
|---|
| `EventEnvelope` |

Sets the reply-to route. Returns `this`.

### `getTraceId()`

| Return type |
|---|
| `String` |

The distributed trace ID. Propagated across all calls in a transaction.

### `setTraceId(String traceId)`

| Return type |
|---|
| `EventEnvelope` |

Sets the trace ID. Usually set by the framework. Returns `this`.

### `getTracePath()`

| Return type |
|---|
| `String` |

The accumulated path of all routes this event has passed through.

### `setTracePath(String tracePath)`

| Return type |
|---|
| `EventEnvelope` |

Sets the trace path. Returns `this`.

### `setTrace(String traceId, String tracePath)`

| Return type |
|---|
| `EventEnvelope` |

Sets both trace ID and trace path in one call. Returns `this`.

### `getCorrelationId()`

| Return type |
|---|
| `String` |

A caller-assigned **internal correlation-id** for matching responses to requests (reply routing). This is transport plumbing, not the end-to-end business correlation-id — see [Correlation ID propagation](reserved-names-and-headers.md#correlation-id-propagation) for that, exposed via `PostOffice.getMyCorrelationId()` / the flow's `model.cid`.

### `setCorrelationId(String cid)`

| Return type |
|---|
| `EventEnvelope` |

Sets the internal correlation ID. Returns `this`.

### Fields set automatically by PostOffice

When an event is sent via `PostOffice`, the following fields are populated automatically
from the sending function's context. User code should not override them:

| Field | Source |
|-------|--------|
| `from` | Current function's route (from `my_route` header) |
| `traceId` | Current transaction's trace ID (from `my_trace_id` header) |
| `tracePath` | Current trace path (from `my_trace_path` header) |

---

## Status and error methods

Envelope status codes follow the HTTP convention: 200 means success; 400–599 means error.
The `AppException` class maps Java exceptions to HTTP-compatible status codes.

### `getStatus()`

| Return type |
|---|
| `int` |

HTTP-compatible status code. Default is `200`.

### `setStatus(int status)`

| Return type |
|---|
| `EventEnvelope` |

Override the status code. Returns `this`.

### `hasError()`

| Return type |
|---|
| `boolean` |

Returns `true` if `getStatus() >= 400`.

### `getError()`

| Return type |
|---|
| `Object` |

Returns the error payload. When set by `setException()`, this is the exception message string.

### `getException()`

| Return type |
|---|
| `Throwable` |

Returns the attached exception, or `null` if none.

### `setException(Throwable ex)`

| Return type |
|---|
| `EventEnvelope` |

Attaches an exception and sets the status code from it. Returns `this`.

### `isException()`

| Return type |
|---|
| `boolean` |

Returns `true` if a stack trace is present in the envelope.

### `getStackTrace()`

| Return type |
|---|
| `String` |

Returns the stack trace string, or `null` if none.

### `setStackTrace(String trace)`

| Return type |
|---|
| `EventEnvelope` |

Sets the stack trace string. **Reserved for test use only.** Returns `this`.

### AppException status mapping

When `setException(Throwable ex)` is called - and whenever the framework turns a function's exception
into a reply - the status is resolved from the exception's **cause chain**: walking from the exception
itself down its causes, the first one that carries a status wins (`Utility.getStatusFromException`).
The message is the root cause's message, so status and message always describe the same failure.

| First status-carrying exception in the chain | Resulting status |
|---------------------------------------------|-----------------|
| `AppException` | `appException.getStatus()` (the value you passed to the constructor) |
| `TimeoutException` | `408` |
| `IllegalArgumentException` | `400` |
| None of the above anywhere in the chain | `500` |

Wrappers therefore never hide a status: a function that awaits `po.request(...).get()` and lets the
`ExecutionException` propagate on a timeout replies `408 Timeout for N ms`, and a `CompletionException`
from `CompletableFuture.join()` around an `AppException(404, ...)` replies `404` - the same codes the
Rust engine returns for those failures.

Throw `AppException` (import `org.platformlambda.core.exception.AppException`) from user
functions to return structured error responses:

```java
throw new AppException(404, "Profile not found");
throw new AppException(422, "Invalid input: email is required");
throw new AppException(403, "Access denied", originalException);
```

### Error detection pattern

```java
EventEnvelope response = po.request(event, 5000).get();
if (response.hasError()) {
    throw new AppException(response.getStatus(),
        response.getError() != null ? response.getError().toString() : "Unknown error");
}
Profile profile = response.getBody(Profile.class);
```

---

## Tags

Tags are `String → String` metadata attached to an event for internal tracking and routing
decisions. They are distinct from user headers: tags are not delivered to `handleEvent`.

### `getTags()`

| Return type |
|---|
| `Map<String, String>` |

Returns all tags.

### `setTags(Map<String, String> tags)`

| Return type |
|---|
| `EventEnvelope` |

Replaces all tags. Returns `this`.

### `addTag(String key)`

| Return type |
|---|
| `EventEnvelope` |

Adds a tag with an empty string value. Returns `this`.

### `addTag(String key, Object value)`

| Return type |
|---|
| `EventEnvelope` |

Adds a tag. Value is converted to `String`. Returns `this`.

### `removeTag(String key)`

| Return type |
|---|
| `EventEnvelope` |

Removes a tag by key. Returns `this`.

### `getTag(String key)`

| Return type |
|---|
| `String` |

Returns the value of a single tag, or `null` if absent.

---

## Annotations

Annotations carry arbitrary `Object` values for advanced routing and framework use cases.
They are not serialized over the event bus and are not delivered to user functions.

### `getAnnotations()`

| Return type |
|---|
| `Map<String, Object>` |

Returns all annotations.

### `setAnnotations(Map<String, Object> annotations)`

| Return type |
|---|
| `EventEnvelope` |

Replaces all annotations. Returns `this`.

### `clearAnnotations()`

| Return type |
|---|
| `EventEnvelope` |

Removes all annotations. Returns `this`.

---

## Type and serialization methods

These methods expose the body's type information and support low-level serialization. User
code rarely needs them directly; they are primarily used by the framework and adapters.

### `getType()`

| Return type |
|---|
| `String` |

Fully qualified class name of the body object.

### `getSimpleType()`

| Return type |
|---|
| `String` |

Simple class name of the body object (no package).

### `setType(String type)`

| Return type |
|---|
| `EventEnvelope` |

Override the recorded type. Returns `this`.

### `isBinary()`

| Return type |
|---|
| `boolean` |

Returns `true` if the body is a raw `byte[]`.

### `setBinary(boolean binary)`

| Return type |
|---|
| `EventEnvelope` |

Sets the binary flag. Returns `this`.

### `isOptional()`

| Return type |
|---|
| `boolean` |

Returns `true` if the body is `null` and the envelope is an intentional empty response.

### `toBytes()`

| Return type |
|---|
| `byte[]` |

Serializes the entire envelope to MsgPack bytes for transport.

### `load(byte[] bytes)`

| Return type |
|---|
| `void` |

Populates this envelope from a previously serialized byte array in place.

### `toMap()`

| Return type |
|---|
| `Map<String, Object>` |

Converts the envelope to a plain Java map. Useful for logging or testing.

### `fromMap(Map<String, Object> map)`

| Return type |
|---|
| `void` |

Populates this envelope from a map representation in place.

---

## Performance metadata (read-only)

These fields are populated by the framework after an event is processed. User code should
read them for observability but must not set them.

### `getExecutionTime()`

| Return type |
|---|
| `float` |

Milliseconds spent executing the target function. Set by the framework after processing.

### `getRoundTrip()`

| Return type |
|---|
| `float` |

Total round-trip time in milliseconds from send to response. Set by the framework.

### `getBroadcastLevel()`

| Return type |
|---|
| `int` |

Broadcast depth level. Used internally for broadcast routing.

---

## Utility

### `copy()`

| Return type |
|---|
| `EventEnvelope` |

Creates a deep copy of this envelope, including all headers, body, and metadata. Useful when you need to modify an envelope without affecting the original.

---

## Relationship to Event Script data mapping

Event Script flows operate on envelopes internally, but the data mapping DSL exposes only
specific namespaces. Understanding the mapping between envelope fields and DSL namespaces
helps when debugging flows.

| DSL namespace | Envelope source |
|---------------|----------------|
| `input.body` | Incoming request envelope body |
| `input.header.<name>` | Incoming request HTTP header (HTTP flows) |
| `input.path_parameter.<name>` | URL path parameter extracted by REST automation |
| `input.query.<name>` | URL query parameter |
| `input.method` | HTTP method |
| `input.uri` | Request URI |
| `input.session` | Session key-values from the authentication function |
| `result` | The entire return value of the most recently completed task |
| `result.<key>` | A specific field from the task's return value |
| `model.<key>` | Per-transaction state machine (readable and writable across all tasks) |
| `output.body` | Sets the response envelope body |
| `output.header.<name>` | Sets a response header |
| `output.status` | Sets the HTTP response status code |
| `header.<name>` | Sets a key-value in the next function's `headers` argument |
| `error.code` | Status code when an exception handler task is invoked |
| `error.message` | Error message when an exception handler task is invoked |
| `error.task` | Route of the task that threw the exception |
| `error.stack` | Stack trace when an exception handler task is invoked |

For the complete data mapping syntax and all literal value constructors (`text()`, `int()`,
`map()`, etc.), see the [Flow Configuration Schema](flow-schema-reference.md).

---

## PostOffice quick reference

`PostOffice` is the messaging client. Always obtain it inside `handleEvent` to preserve
the distributed trace:

```java
PostOffice po = PostOffice.trackable(headers, instance);
```

### Constructors and static factories

```java
// Production constructors
PostOffice(Map<String, String> headers, int instance)
PostOffice(Map<String, String> headers, int instance, CustomSerializer serializer)

// Static factories (preferred)
PostOffice.trackable(Map<String, String> headers, int instance)
PostOffice.withSerializer(Map<String, String> headers, int instance, CustomSerializer serializer)

// Test constructors (no real function context available in unit tests)
PostOffice.trackable(String myRoute, String myTraceId, String myTracePath)
PostOffice.withSerializer(String myRoute, String myTraceId, String myTracePath, CustomSerializer serializer)
```

### Fire-and-forget

```java
// Send with headers only (no body)
po.send(String to, Kv... parameters)

// Send with body only
po.send(String to, Object body)

// Send with body and headers
po.send(String to, Object body, Kv... parameters)

// Send a pre-built envelope
po.send(EventEnvelope event)

// Schedule delivery at a future time; returns a cancellation token
String token = po.sendLater(EventEnvelope event, Date future)
```

### Broadcast

Delivers to **all instances of the target route across all pods in the Kafka service mesh**.
Broadcast is only meaningful when `cloud.connector=kafka` and presence-monitor are running.
Without a service mesh it degrades to unicast on the local instance.

```java
po.broadcast(String to, Kv... parameters)
po.broadcast(String to, Object body)
po.broadcast(String to, Object body, Kv... parameters)
po.broadcast(EventEnvelope event)
```

> **Local fan-out within the same JVM is a separate feature — multicast.** Configure it in
> `multicast.yaml` (`yaml.multicast` property): a source route is intercepted and the message
> relayed to every listed target route, entirely within the in-memory event bus.
> See [Minimalist Service Mesh](service-mesh.md) for the distributed broadcast context and
> [Configuration Reference](configuration-reference.md) for the `yaml.multicast` key.

### Request-Reply: three Future types

Choose the Future type based on your execution context:

| Method | Return type | Use when |
|--------|-------------|----------|
| `request()` | `java.util.concurrent.Future<EventEnvelope>` | Inside virtual threads — `.get()` suspends non-destructively |
| `asyncRequest()` | `io.vertx.core.Future<EventEnvelope>` | Inside reactive or Vert.x code |
| `eRequest()` | `java.util.concurrent.CompletableFuture<EventEnvelope>` | When composing with `CompletableFuture` chains |

```java
// Virtual thread — sequential, readable, non-blocking
EventEnvelope response = po.request(event, 5000).get();

// Async Vert.x future
po.asyncRequest(event, 5000).onSuccess(response -> { ... });

// CompletableFuture
po.eRequest(event, 5000).thenAccept(response -> { ... });
```

### Parallel requests (fork-n-join)

```java
List<EventEnvelope> requests = List.of(eventA, eventB, eventC);
List<EventEnvelope> responses = po.request(requests, 5000).get();
// responses[i] corresponds to requests[i]
```

### Event-over-HTTP (cross-instance)

```java
// Route to a function in a peer application instance
EventEnvelope response = po.request(event, 5000,
    Map.of("X-App-Instance", "peer-instance-id"),
    "http://peer-service/api/event",
    true  // true = RPC, false = fire-and-forget
).get();
```

### Service discovery and trace utilities

```java
// Check if a function is available (local or mesh)
boolean available = po.exists("v1.some.service");

// Add custom data to the distributed trace
po.annotateTrace("user_id", "A12345");
po.annotateTrace("request_context", Map.of("tenant", "acme"));

// Access current trace info
String traceId = po.getTraceId();
String tracePath = po.getTracePath();
```

### `Kv` helper class

`Kv` is a typed key-value pair for passing headers in PostOffice convenience methods:

```java
// Package: org.platformlambda.core.models
Kv kv = new Kv(String key, Object value);  // value is converted to String

// Usage
po.send("v1.notify.user", new Kv("user_id", "100"), new Kv("action", "welcome"));
```

---

## Common usage patterns

### Pattern 1: Simple RPC call from inside a function

```java
@PreLoad(route = "v1.create.profile")
public class CreateProfile implements TypedLambdaFunction<Map<String, Object>, Map<String, Object>> {

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers,
                                           Map<String, Object> input, int instance) throws Exception {
        PostOffice po = PostOffice.trackable(headers, instance);

        EventEnvelope request = new EventEnvelope()
            .setTo("v1.validate.input")
            .setBody(input);

        EventEnvelope response = po.request(request, 5000).get();

        if (response.hasError()) {
            throw new AppException(response.getStatus(), response.getError().toString());
        }

        return response.getBody(Map.class);
    }
}
```

### Pattern 2: Parallel requests

```java
PostOffice po = PostOffice.trackable(headers, instance);

EventEnvelope reqA = new EventEnvelope().setTo("v1.lookup.user").setHeader("id", userId);
EventEnvelope reqB = new EventEnvelope().setTo("v1.lookup.account").setHeader("id", accountId);

List<EventEnvelope> responses = po.request(List.of(reqA, reqB), 5000).get();
Map<String, Object> user = responses.get(0).getBody(Map.class);
Map<String, Object> account = responses.get(1).getBody(Map.class);
```

### Pattern 3: Authentication function returning session variables

An authentication function can attach session variables to the approved request by returning
an `EventEnvelope` with `body = true` and additional headers:

```java
@PreLoad(route = "v1.auth.validator")
public class AuthValidator implements TypedLambdaFunction<AsyncHttpRequest, EventEnvelope> {

    @Override
    public EventEnvelope handleEvent(Map<String, String> headers,
                                     AsyncHttpRequest input, int instance) throws Exception {
        String token = input.getHeader("Authorization");
        if (!validateToken(token)) {
            throw new AppException(401, "Invalid token");
        }
        String userId = extractUserId(token);
        // Approve and inject session variable accessible as input.session.user_id in flows
        return new EventEnvelope()
            .setHeader("user_id", userId)
            .setBody(true);
    }
}
```

### Pattern 4: Inspecting envelope metadata in an EventInterceptor

```java
@PreLoad(route = "v1.audit.interceptor")
@EventInterceptor
public class AuditInterceptor implements TypedLambdaFunction<EventEnvelope, Void> {

    @Override
    public Void handleEvent(Map<String, String> headers,
                            EventEnvelope input, int instance) throws Exception {
        log.info("Event from={} to={} traceId={} bodyType={}",
            input.getFrom(), input.getTo(),
            input.getTraceId(), input.getSimpleType());
        return null;  // return value is ignored for @EventInterceptor
    }
}
```

---

## Reserved HTTP headers

These header names are reserved by the framework and must not be used as custom headers
in user code when operating at the HTTP boundary:

| Header | Purpose |
|--------|---------|
| `X-Stream-Id` | Stream ID for Flux streaming responses |
| `X-TTL` | Time-to-live for Flux stream consumers |
| `X-Trace-Id` | Distributed trace identifier (default header name; configurable via `http.trace.id.header`) |
| `traceparent` | W3C Trace Context (trace ID + parent span ID); takes precedence over `X-Trace-Id` inbound (default header name; configurable via `http.traceparent.header`) |
| `X-Correlation-Id` | Business correlation-id (default header name; configurable via `http.correlation.id.header`) |
| `X-Flow-Id` | Active flow ID |
| `X-App-Instance` | Target application instance for Event-over-HTTP |
| `X-Async` | Marks an event as fire-and-forget over HTTP |
| `X-Event-Api` | Marks a request as an Event API call |
| `X-Content-Length` | Content length for streaming responses |
| `X-Small-Payload-As-Bytes` | Hint to treat small payloads as binary |
| `X-Raw-Xml` | Hint to pass XML body as-is without parsing |

---

## See also

- [Architecture Overview](architecture.md) — Event Envelope structure and role in the system
- [Annotations Reference](annotations-reference.md) — `@EventInterceptor`, `@PreLoad`, and other annotations
- [Flow Configuration Schema](flow-schema-reference.md) — Complete data mapping DSL reference
- [Event Script Syntax](event-script/syntax.md) — Flow DSL including input/output mapping and execution types
- [Function Execution Strategies](event-driven/function-execution.md) — Virtual threads, auth functions, Flux/Mono return types
- [API Overview](api-overview.md) — Full `PostOffice`, `Platform`, and configuration API
