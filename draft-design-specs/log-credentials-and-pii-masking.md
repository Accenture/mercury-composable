# Credentials and personal data in the application log - what the engines and the language packs write, what they mask as a best effort, and an elective filter for the logger

**Status:** ACCEPTED - promoted to [ADR-0040](../docs/arch-decisions/ADR.md#adr-0040) on 2026-12-06 (the
maintainer), after the build of work packages 1 to 8 in the two engines and the two language packs and the live
drive of section 7; this spec stays as the design record. Round 2 was drafted 2026-12-04 (Claude
Code). Round 1 was the survey of both engines and the proposal drawn
from it, raised as RFC-0019 on 2026-12-01 (#704). In round 2, on 2026-12-04, the maintainer answered the entry's seven
open questions and four points that the review of those answers left open (sections 5 and 6). This spec holds the
survey, the rulings and the design that follows from them, with a note under each section that a work package built.
**Concept:** the maintainer's principle of 2026-12-01 - a credential in a graph's state is not the issue, one in the
application log is; what the engine masks is a best effort; the application's developer, a person or an AI assistant,
handles a credential by design, and the guides give the facts for that decision.
**Proposal register:** RFC-0019 in `docs/arch-decisions/RFC.md`, promoted to ADR-0040; the work item is the thread
`log-credential-hardening`.
**Grounding:** the survey of section 2 read the Java engine at `35983ca70` and the Rust port at `c6e5a051`
(2026-12-01), and its file and line anchors are to those trees. The design of section 3 was checked on 2026-12-04
against the Java engine at `5962cc44a`, the Rust port at `a2a629bf`, mercury-python at `3d1f701` and mercury-nodejs
at `7ac67b4`. Between the two dates one surveyed source changed here, `GraphExtension.java` (#705), and its row
carries both line numbers.

---

## 1. Summary

The engines write a URL, a header or a configured value to the log and to the trace in a few dozen places, by
different rules, and one of them - the trace path of an inbound request - carries the caller's query string into every
trace record of that request. The design replaces those rules with a small set that is the same in the two engines
and the two language packs.

| Section | What | The rule | Ruled by |
|---|---|---|---|
| 3.1 | The trace path of an inbound request | The method and the URI path. The query string and a fragment are left out. | The maintainer |
| 3.2, 3.3 | A URL the engine writes to a log line or a trace annotation | A user id and password become `***`; the query string and a fragment are left out. One public function, one shared vector file. | The maintainer |
| 3.4 | The API fetcher's two header logs | `Authorization`, `Proxy-Authorization`, `Cookie` and `Set-Cookie` are always written as `***`; `fetcher.mask.extra.headers` adds names. | The maintainer |
| 3.5 | A refusal the engine writes | It names the key and not the value. | Accepted as proposed |
| 3.6 | Three small lines | An aborted traversal, an unknown event and three examples write names and not values. | Accepted as proposed |
| 3.7 | The HTTP client's dump at DEBUG | Unchanged. DEBUG is not a production setting, and the page says what it turns on. | The maintainer |
| 3.8 | The trace record | Written whatever the log level says, with no parameter, in the Rust engine and both packs; in the Java engine too, as a nice-to-have. | The maintainer |
| 3.9 | A filter for the logger | An elective log-masking module in each runtime, its rules in a configuration file. Here it ships as an extension in the root reactor. | The maintainer |
| 3.10 | What is not masked | Declared on one page, line by line. | Accepted as proposed |
| 3.11 | The language packs | The same treatment, the filter included, after the engines. | The maintainer |

What the design does not do: it does not promise that the log holds no credential, and it puts no detector of personal
data into an engine. The masks are a best effort for the shapes an engine can recognise, the filter is the
installation's choice, and everything else is declared.

---

## 2. What exists today - the survey of 2026-12-01

Read on 2026-12-01 from the Java engine at `35983ca70` and the Rust port at `c6e5a051`, each the head of
its `main`. Every logger call and every trace annotation of the main sources was listed by a script and read: 798 sites
in `system/`, `extensions/` and `connectors/` here, 380 outside the tests in the Rust port's `crates/`, `extensions/`,
`system/` and `tools/`. The rows below are the sites that can carry a URL, a header, a payload or a configured value;
the others - the record the Event Script engine builds for a flow among them - carry route, flow and task names, ids,
counts, file names and durations. "Probed" marks a fact seen in a run; everything else is read from the code. A Rust
file is named within `crates/platform-core/src` unless its crate or extension is given. A trace annotation is not a
line of its own: it is part of the trace record of the first table, so it reaches the log at INFO and, with forwarding
on, the telemetry backend.

### 2.1 The trace record - what every traced request writes

| Where | Level | What it carries | A credential or personal data? | Rust port |
|---|---|---|---|---|
| `Telemetry.java:81`: one record for each function a traced request runs, and the edge's own record (`HttpRouter.recordRoundTrip`) | INFO. The three shipped log4j2 files name this logger at INFO, so the record is written whatever `LOG_LEVEL` says (probed with `LOG_LEVEL=WARN`) | `path`, `service`, `from`, `status`, `exception` (the failing function's error text) and the annotations | Yes: the next rows say what `path` and the annotations hold; an error text is whatever its author wrote | The same record (`telemetry.rs:115`). It follows the one process level, so `log.level=warn` drops it |
| `HttpRouter.java:742` builds the trace path of an inbound request: the method, the URI path and the query string as received | Not a line. It is the `path` of every record above, it travels with the event to every function of the request - a peer over Event-over-HTTP or Kafka included - and it is the `trace_path` column of the transcript audit store | The path parameters and the whole query string | Yes: whatever the caller puts in the URL - an API key or a token in a query parameter, a signed URL's signature, a name or an e-mail address as a search term, an account number as a path parameter. Seen in the test output of `platform-core`: `path=GET /api/hello/world?hello%20world=abc&x1=y&x2=a&x2=b`. No guide shows it: every example path is without a query | The same, by intent (`automation/server.rs:831`, whose comment names the Java rule) |
| The log context (`LogContext.java`, `default-log-context.yaml`): `trace_path` in the `context` block | Every line a traced function writes, at that line's own level, with `log.format=json` or `compact`. On by default (`app.log.context`) | The same trace path | Yes, as above - on the application's own lines too | The same default template |
| `TraceMetricsSpanData.java:136` (`opentelemetry-forwarder`, with `otel.forwarding` on) | Leaves the process as the span attributes `path`, `exception` and `annotation.*` | The same values | Yes, at the telemetry backend | The same (`opentelemetry-forwarder`: `span.rs:154`) |
| The journal (`journal.yaml`): `Telemetry` sends a journaled route's input and output to `transaction.journal.recorder` | Not logged by the engine, and sent only where the installation provides the recorder | Whole payloads | Yes, by purpose; the code's own comment says so | The same |

### 2.2 Outbound calls

| Where | Level | What it carries | A credential or personal data? | Rust port |
|---|---|---|---|---|
| `GraphApiFetcher.java:488` and its annotation `url` (`:490`) | INFO, and the annotation | The method, the target host, the path and the query string; the parameters' names | Yes: the value of a `query.` or `path_parameter.` target, and a user id and password written into the provider's URL - `HostUri` keeps them in the host (probed: `https://user:pw@api.example.com`). A `header.` target and the body are not written | The same (`knowledge-graph`: `fetcher.rs:356`, `:364`) |
| `GraphApiFetcher.java:282` (`for_each`) and its annotation `url` (`:285`) | INFO, and the annotation | The line: the method, the path and the query string of the batch's first request, without the host. The annotation: with the host | Yes, as above | The same (`knowledge-graph`: `fetcher.rs:496`, `:505`) |
| `AsyncHttpClient.java:199`, the annotation `destination` | The annotation | The target host and the path; the query string is cut off at the last `?` | A user id and password in the target host; a path parameter | The same (`automation/http_client.rs:753`) |
| `AsyncHttpClient.logHttpRequest` (`:570`) and `logHttpResponse` (`:1179`) | DEBUG. On with the logger's own level, or with `LOG_LEVEL=DEBUG`, which is the root level of the shipped files (probed) | Each outbound request: the method, the URL with its query string, every request header, the body (JSON and text in full, bytes as a length). A fixed-length response: the status, every header, the body | Yes, all of it: `Authorization`, an API key header, `Set-Cookie`, payloads. Every caller of `async.http.request` is covered: the fetcher, Event-over-HTTP with its configured headers, a node's `server.header[]`, the REST relay, application code | None: the Rust client has no such line |
| `GraphTask.java:199` and `GraphStateSkill.java:83`, the annotation `server.url` | The annotation | The node's provider endpoint as written | Only when the URL holds a user id and password, or a key in its query | The same (`knowledge-graph`: `skills.rs:507`, `suspend.rs:398`, `:568`) |
| `EventEmitter.java:280` at start-up; `:283`, `:829`, `:834`, `:877` on a failure | INFO once, ERROR | An Event-over-HTTP target URL as configured; the count of its headers, never their values; the peer's error text | Only when the URL holds one | The same (`automation/event_api.rs:505`, `:579` to `:710`) |
| `RoutingEntry.java:622`, `:626` at start-up; `:407`, `:572`, `:580` for an invalid entry | INFO, ERROR | A REST entry's URL and services, an `http(s)://` relay target among them; an invalid entry in full | Only when a relay target's URL holds a user id and password; a query string is refused there | The Rust port has no relay; its refusal quotes the target (`automation/routing.rs:426`) |
| `PersistentWsClient.java:97`, `:128`, `:146`, `:156` | INFO, ERROR | The configured WebSocket target URLs | Only when a URL holds one | None: no such client |

### 2.3 The HTTP edge and WebSocket

| Where | Level | What it carries | A credential or personal data? | Rust port |
|---|---|---|---|---|
| `HttpRouter.java:503`, `:1029` and `AsyncHttpRequest.java:449`: a cookie the strict encoder refuses | WARN | The cookie's name and the encoder's message | The message holds the cookie's value when its wrapping quotes are not balanced (probed), and one character of it otherwise | None: no such line |
| `HttpRouter.java:582`: a refused path traversal | ERROR | The path of a static file request | No | None |
| `WsRequestHandler.java:91`: the open event hands the client's address, the path, the query string and the URL's last segment (`token`) to the WebSocket function. The engine's own functions write them: `GraphUserInterface.java:70`, `JsonPathHandler.java:76` (both `app.env=dev` only), `MonitorService.java:188`, `PresenceConnector.java:166` | INFO | The address, the path, the query string, the last segment | A browser cannot set a header on a WebSocket, so a token often travels in that query string. The Playground's own client sends none, and the two presence lines carry an instance's id and address | The same for the Playground (`knowledge-graph`: `ws_ui.rs:79`, `:173`) |
| `GraphUserInterface.java:105`, `JsonPathHandler.java:103`: an event of an unknown type | ERROR, dev mode only | The event's headers and body | Whatever the event holds | Headers only (`knowledge-graph`: `ws_ui.rs:136`, `:202`) |

### 2.4 Errors

| Where | Level | What it carries | A credential or personal data? | Rust port |
|---|---|---|---|---|
| `WorkerHandler.java:402`, `:404`: a function's exception when no caller waits for it | ERROR with the stack from status 500, WARN with the message below it | The exception's message | Whatever the function's author wrote into it | WARN with the status and the message, no stack (`platform.rs:928`) |
| `TaskExecutor.java:311`, `:339`; `SimpleExceptionHandler.java:52`, `:56`; `GraphExceptionHandler.java:79`, `:83` | ERROR | A flow's or a graph's failure: the status, the error text, the stack when there is one | As above | The same (`event-script`: `executor.rs:345`, `:353`; `knowledge-graph`: `services.rs:87`, `:96`); a flow's handler has no stack variant (`event-script`: `lib.rs:164`) |
| `GraphExecutor.java:623`: `Graph traversal aborted:` and the reason | INFO, while `graph.traversal.log` is on, its default | The failing response's body as text | A provider's error body is a payload | The same (`knowledge-graph`: `executor.rs:1119`) |
| `GraphExtension.java:509`, `:512` (`:515`, `:518` since #705): a failed run of an extension | WARN | The run's error text | As above | The same; the Rust line writes the response body (`knowledge-graph`: `extension.rs:663`) |
| Refusals that quote a configured value: `TaskServer.checkUrl` and `checkHeaders`, written by `CompileGraph.java:187` when the gate refuses a graph | ERROR | The `server.url` as written; a malformed `server.header[]` entry in full | A header entry that lacks its colon is quoted with its value | The same texts (`knowledge-graph`: `task_server.rs:168`, `:186`), and `HostUri::parse` quotes a provider URL that is not `http(s)` (`knowledge-graph`: `fetcher.rs:67`) |

### 2.5 Configuration at start-up

| Where | Level | What it carries | A credential or personal data? | Rust port |
|---|---|---|---|---|
| `AppConfigReader.java:80`, `:122`; `ConfigReader.java:210` | INFO, WARN | File names, a count, a key's name | No: the readers write no value | The same (`util/app_config_reader.rs:90`, `:182`; `util/config_reader.rs:298`) |
| The modules that write a configured URL when they start: `SchemaCodec.java:283` (the Schema Registry URL and the name of its auth source), `OAuthUrlAllowList.java:77` (a token endpoint), `OpenTelemetryForwarder.java:115` (the OTLP endpoint and the names of its credential headers, never their values), `PubSubSetup.java:67` (the Kafka broker list) | INFO | The URL as configured | Only when the URL holds a user id and password, or a key in its query. One supported configuration does: the Schema Registry client takes its basic credentials from the registry URL (`basic.auth.credentials.source=URL`), and the codec's line then writes them; the guide names `USER_INFO` for basic authentication | The same (`minimalist-kafka`: `schema/mod.rs:265`; `opentelemetry-forwarder`: `lib.rs:111`), and the registry URL's credentials are the default source there (`schema/auth.rs:530`); no mesh connector |

### 2.6 Connection code and the other extensions

| Where | Level | What it carries | A credential or personal data? | Rust port |
|---|---|---|---|---|
| Redis: `RedisConfig`, read by `redis-connection`, `distributed-cache`, `sync-over-async`; `RedisStateConnection.java:201`; `CacheRuntime.java:100`; `SyncOverAsyncAutoStart.java:63` | INFO, DEBUG | The host, the port, the database number | No. The connection is read from discrete keys (`redis.host`, `redis.port`, `redis.username`, `redis.password`); no connection URL is read. `RedisConfig` is a record that holds the password and has the generated `toString()`; no line formats it today | The same, and its `RedisConfig` derives `Debug` with the password field (`redis-connection`: `config.rs:90`); no line formats it |
| PostgreSQL: `ReactivePgConfig.java:101`; `PgService.java:63`, `:66` | INFO; WARN | The pool's size. The WARN says at start-up that the driver's `QUERY` or `PARAM` logger is at DEBUG and must not be in production | No: discrete keys (`postgres.host`, `postgres.user`, `postgres.password`), no URL, no connection value written. The driver's own DEBUG loggers write SQL and its parameters | None: no such extension |
| Kafka: `minimalist-kafka`, `twin-kafka`, `kafka-connector` (`KafkaFlowConsumer.java:336`, `:518`, `:523`, `:615` to `:642`) | INFO, WARN, ERROR | Topics, groups, broker lists; a failing record's exception with its stack. A record's content is not written | The exception's text | The same shape, on another client library |
| `LlmRun.java:73` (`agent-loop`) and its annotations | INFO, and the annotations | The outcome, the turns, the conversation id, the model, the token usage | No: no prompt and no answer | The same (`agent-loop`: `function.rs:86`) |
| `OneAgentObserver.java:153` (`dynatrace-oneagent`) | Leaves the process as request attributes | The route and the trace id | No | None |
| `JobExecutor.java:97`, `:99` (`mini-scheduler`); `PresenceConnector.java:115`, `:119` | INFO, WARN | The operator of a manual job run; the user who suspends or resumes an instance | A person's id, on purpose: these are audit lines | None |

### 2.7 Outside the engine's own lines

| Where | Level | What it carries | A credential or personal data? | Rust port |
|---|---|---|---|---|
| The shipped logging configuration: `log4j2.xml`, `log4j2-json.xml`, `log4j2-compact.xml` | - | The root level is `LOG_LEVEL`; the `Telemetry` logger is named at INFO; no file filters or rewrites a message | - | The engine's own logger (`logging.rs:256`): one level for the process, from `log.level` or `RUST_LOG` |
| The reference applications under `examples/`, which developers and AI assistants copy | INFO | Cookies (`FileDownloadDemo.java:63`), the authentication session (`HelloGeneric.java:51`), headers and input (the scheduler example's tasks), whole records (the Kafka demo's processors), a WebSocket's query string and token (`WsEchoDemo.java:63`) | Yes, if copied as they are into an application that carries real values | Its examples write whole records and a user name, no cookies |
| The libraries' own lines: the Kafka, Redis and PostgreSQL clients, the HTTP and WebSocket stacks | Their own levels; DEBUG on the root turns all of them on | Not read in this survey | Not read | Every crate that logs through the `log` facade writes through the engine's logger at the process level; not read |

### 2.8 What the survey found, by reach

1. **The inbound trace path carries the caller's query string.** One line of the HTTP edge puts it into the trace
   record of every function the request runs, into the `context` block of every line those functions write under the
   JSON formats, into the span attributes and into the audit store's `trace_path`. The trace record is written at INFO
   whatever `LOG_LEVEL` says, so in this engine a level does not stop it. This is wider than the fetcher's line the
   thread began with, and it is a caller who decides what the query string holds.
2. **One environment variable turns the full dump on.** `LOG_LEVEL=DEBUG` is the root level of the three shipped
   files, so it switches the HTTP client's dump on for every outbound call, with the DEBUG lines of every library.
3. **A URL is written in more than a dozen places by three rules.** The HTTP client's annotation drops the query
   string, the fetcher's line keeps it, the fetcher's `for_each` line drops the host; no place masks a user id and
   password.
4. **The connection code reads no URL, with one exception.** Redis and PostgreSQL are configured by discrete keys
   and their lines carry a host and a port. The exception is the Schema Registry: its URL may hold the basic
   credentials, a source both engines accept, and the codec's start-up line writes the URL at INFO - the one place
   found where a supported configuration puts a password into the log today (read, not probed). Any other database
   URL is a line of the application's own or of a client library, which is where a public function of the engine
   can serve.
5. **The engine's own lines write no payload, with four exceptions:** the HTTP client's dump, the reason of an aborted
   traversal, the unknown-event line and the tutorial mock's parameters, the last two in dev mode only.
6. **The configuration readers write no value.** A configured value reaches the log through the start-up line of the
   module that uses it, and those values are URLs.
7. **The practice to generalize is already in the code:** the count of the Event-over-HTTP headers, the names of the
   forwarder's credential headers, `***` in the request-header log, the PostgreSQL service's start-up warning for a
   risky DEBUG logger, the host and port of the Redis lines.
8. **No shipped logging configuration filters or rewrites a message.**

### 2.9 Differences between the two engines

- **The dump.** The Java HTTP client writes every request and response in full at DEBUG; the Rust client has no such
  line.
- **The logger.** Java logs through log4j2, with a level for each logger and three files an installation copies and
  adjusts. The Rust engine installs the one logger of its process (`PlatformLogger`) with one level, and an application
  has no place to add a filter to it.
- **The trace record and the level.** Java names the `Telemetry` logger at INFO in its shipped files, so the record
  survives a root level of WARN; in Rust the record follows `log.level`, so `warn` drops it.
- **A URL with a user id and password.** In both engines the fetcher writes its line and its annotation before the
  call. The Rust HTTP client then refuses such a target or reads it wrongly, since it takes the text after the last
  colon for the port; what the Java client does with it was not probed. Probed at the build of the second work
  package (2026-12-04): the Java client cannot resolve such a target, and the error text of that failure names the
  user id and password; the text is the body of the client's answer and the `exception` of the caller's trace
  record. The Rust client cannot connect to it, and its error text names them too; in the Rust port an
  Event-over-HTTP target keeps its user information in the host it hands to the client, so the text follows the
  masked target in that failure line, where the Java engine builds the host from the URL's parts and delivers the
  event (3.5 refuses such a target before the call in both engines, since the fourth work package).
- **Smaller ones.** The unknown-event line writes headers and body here and headers there; a failed extension run
  writes its error text here and the response body there; the Rust edge has no cookie warning and no path traversal
  line; an unhandled exception is logged with its stack here and without one there.
- **Surface the Rust port does not have:** the Kafka service mesh and its presence monitor, `reactive-postgres`,
  `dynatrace-oneagent`, the mini-scheduler, `twin-kafka`, the Spring Boot integration, the HTTP relay and the
  WebSocket client.

### 2.10 The language packs - a first pass, not a survey

Read on 2026-12-04 (mercury-python `3d1f701`, mercury-nodejs `7ac67b4`) to see how far the rulings reach; the packs'
own survey is the first step of their work package (3.11).

- **Each pack has a REST edge of its own** (RFC-0018), and it builds the trace path as the engines do: the method,
  the path and the query string (`rest_automation.py:437`, `rest-automation.ts:774`). The pack's helper writes that
  path into the `trace_path` column of the transcript audit store.
- **The trace record follows the level.** Both packs write it at INFO through a logger named `distributed.tracing`
  (`bus.py:160`, `:421`; `bus.ts:169`, `:487`).
- **The loggers.** Python logs through the standard library; the pack clears the root logger's handlers and installs
  one of its own (`log.py`). The Node pack's logger is its own, and its writer is private (`log.ts`).
- **Few lines write a URL:** the REST entries at start-up (a path pattern), the graph URL of `ask-person` when the
  graph does not answer, and the names - never the values - of the OTLP credential headers.

---

## 3. The design

### 3.1 The trace path

**The rule.** The trace path of an inbound HTTP request is the method, a space and the URI path. The query string
and a fragment are left out.

The maintainer's reason: the trace path is what an operator searches by on an analytics dashboard, and a path without
a query string is the one that can be searched.

One line builds the trace path in each runtime, at its HTTP edge:

| Runtime | Where | Today |
|---|---|---|
| Java engine | `HttpRouter.resolveTraceContext` (`HttpRouter.java:742`) | `METHOD uri?query` |
| Rust engine | `automation/server.rs:831` | The same, by intent: its comment names the Java rule |
| Python pack | `rest_automation.py:437` | The same |
| Node pack | `rest-automation.ts:774` | The same |

What follows from that one line, with no further change: the `path` of every trace record of the request,
`my_trace_path` in each function's headers, `trace_path` in the `context` block of the JSON log formats, the `path`
span attribute that the OpenTelemetry forwarder exports, and the `trace_path` column of the transcript audit store.

What does not change:

- **The request.** A function reads its query parameters from the request as before.
- **The path.** A path parameter is part of the path and is written (3.10).
- **The other trace paths.** The Kafka flow adapter writes `KAFKA /topic`; a trace path that an application sets
  itself is the application's own value; a path that arrives with an event from a peer was built at that peer's edge.

A fragment does not reach a server from a browser. Where a client sends one, the edge cuts the path at `#`.

No main source of the Java engine reads the content of a trace path, and no test asserts a query string in one; the
query string was seen only in the test output of `platform-core`. The test reports that show a path with a query
string are records of their runs and stay as they are.

### 3.2 One rule for a URL the engine writes

**The function.** One public function in each runtime takes a text and returns the text to write: `maskUrl` in the
Java engine's `Utility` and in the Node pack, `mask_url` in the Rust engine's `util` and in the Python pack (names
proposed here, settled in the first work package). It works on the text and not through a URI parser, so a
`redis://`, `mongodb://` or `jdbc:` URL is read as an `https://` one is. Being public, it also serves the application
that writes a connection URL in a line of its own.

**The rule.**

1. **User information.** When the text holds `://`, its authority is what follows the first `://`, up to the first
   `/`, `?` or `#`, or the end of the text. When the authority holds an `@`, the part of the authority before its
   last `@` becomes `***`.
2. **Query string and fragment.** The text is cut at its first `?` or `#`.

A text that is null or empty is returned as it is. The request itself is never changed: the rule is applied where a
URL is formatted for a line or an annotation.

| Text | Written |
|---|---|
| `https://api.example.com/v1/items?api_key=abc&page=2` | `https://api.example.com/v1/items` |
| `https://user:secret@api.example.com:8443/v1` | `https://***@api.example.com:8443/v1` |
| `https://user@api.example.com/v1` | `https://***@api.example.com/v1` |
| A `redis:`, `mongodb+srv:` or `jdbc:postgresql:` URL with user information | The user information becomes `***` and the query string is cut, as in the `https:` rows above |
| `https://user:p@ss@api.example.com/v1` | `https://***@api.example.com/v1` |
| `https://[2001:db8::1]:8443/x?y=1` | `https://[2001:db8::1]:8443/x` |
| `/api/profile/100?token=abc#top` | `/api/profile/100` |
| `https://registry.example.com/@scope/pkg` | `https://registry.example.com/@scope/pkg` |
| `host1:9092,host2:9092` | `host1:9092,host2:9092` |

The database row held three literal URLs until 2026-12-11. A repository credential scanner reports a database
URL that holds a user id and a password, whatever the password is. Those forms are written out in the shared
vector file, `mask-url-vectors.json`, as the cases `password-only`, `user-information-and-query` and
`scheme-with-a-colon`, and are named here.

**The limits, declared and held by vectors.**

- **A path is written as it is:** a path parameter, and a secret inside a path segment.
- **The rule reads the authority as RFC 3986 does.** A password that holds an unencoded `/`, `?` or `#` ends the
  authority early, for this rule as for the client that is given the URL, so the rule finds no user information
  there. A cleverer rule is not the remedy: an `@` is also legal in a path - `/@scope/pkg`, an e-mail address as a
  path parameter - and a rule that took it for user information would write a wrong host for an ordinary URL. The
  remedy is the author's: percent-encode the password, or keep it out of the URL, as the engines' own connection
  code does by reading discrete keys.
- **A text without `://` has no authority for this rule:** `user:pw@host:5432/db`, the Oracle thin form of a JDBC
  URL, a connection string of `key=value;` pairs. It is cut at its first `?` or `#` and otherwise written as it is.
- **The rule reads one URL.** In a text that holds a list of URLs, the first URL's user information is found and
  the others are written as they are. The caller splits the list and passes each URL through the rule; no site
  of either engine writes such a list (added at the build of the second work package).

**The vector file.** `mask-url-vectors.json` holds the cases above and the limits, each with a name, the text and
the text to write. The file is byte for byte the same in the four repositories, the way the language packs share
their vectors today, and each runtime's test reads it.

Two standards ask for the first half of the rule: RFC 3986, section 3.2.1, deprecates a password in a URL and asks
applications not to show what follows the first colon of the user information, and OpenTelemetry's HTTP convention
redacts the user information. For a query string that convention keeps the keys and redacts some values; this design
leaves the query string out, on the maintainer's ruling.

### 3.3 Where the rule applies

Every row is a site of the survey (section 2); its Rust twin is named there.

| Site | Today | After |
|---|---|---|
| The API fetcher's INFO line and its `url` annotation, for a single call and for `for_each` | The method, the host, the path and the query string; the `for_each` line without the host | Through the rule. The parameters' names stay: the line writes them by themselves (`with [names]`), and so does the `parameters` annotation. The `for_each` line names the host, as the single-call line does |
| The HTTP client's `destination` annotation | The host and the path, cut at the last `?` | Through the rule: the user information masked, cut at the first `?` or `#`. Read at the build, and fixed after it: the client answers its caller itself, and for a request-response call the trace record is written from that answer, which carried neither the annotation nor the client's span in the Java engine and the span without the annotation in the Rust engine. Both clients' answers carry them now. That record exists where the client is taken off `skip.rpc.tracing`, whose default lists it; called with a reply route, the client's worker writes the record itself, as before |
| The `server.url` annotation of `graph.task` and of the state skills | As written on the node | Through the rule |
| The Event-over-HTTP target of `EventEmitter`, at start-up and on a failure | As configured | Through the rule |
| A relay target of a REST entry (`RoutingEntry`) | As configured | Through the rule |
| The WebSocket client's target URLs (`PersistentWsClient`) | As configured | Through the rule |
| The start-up lines of `SchemaCodec` (the Schema Registry URL), `OAuthUrlAllowList` and `OpenTelemetryForwarder` | As configured | Through the rule |
| The lines that the engine's own WebSocket functions write when a connection opens (`GraphUserInterface`, `JsonPathHandler`, `MonitorService`, `PresenceConnector`) | The path, the query string and the last segment | `GraphUserInterface` and `JsonPathHandler`: the query string left out; the path and the last segment stay. Read again at the build: `MonitorService` writes the address and the last segment, `PresenceConnector` the address and the path, and neither the query string, so those two lines stay as they are |
| The Kafka broker list of `PubSubSetup` | A list of hosts and ports | Unchanged: it is not a URL |
| The HTTP client's dump | Everything | Unchanged (3.7) |

The Schema Registry line is the one place found where a supported configuration puts a password into the log today:
the registry client may take its basic credentials from the registry URL. It is the first site to pass through the
rule.

### 3.4 Credential headers in the API fetcher's header logs

The fetcher's two demonstration features write headers into the node's state: `log-request-headers` under
`{node}.header.request.<name>` and `log-response-headers` under `{node}.header.response.<name>`. Since #703 the first
writes `***` for `Authorization` alone; the second writes every header as it is.

**The rule.**

- **The base.** `Authorization`, `Proxy-Authorization`, `Cookie` and `Set-Cookie` are always written as `***`, by
  both features. No parameter takes one of them out: the maintainer declined a switch for the `Authorization` mask at
  #703, and a list that replaced the base would be that switch.
- **`fetcher.mask.extra.headers`** adds names: a comma-separated list, each name trimmed, compared as a whole name in
  any case, an empty item ignored. The default is empty. It is read with the application configuration when the
  engine starts, and both engines read the same key.
- **The name stays and the value becomes `***`,** as the ruling on the request-header log has it: the entry shows
  that the header was there.

What the rule is not: it does not change what the fetcher sends, and it does not reach the HTTP client's dump (3.7).

**What it takes from a graph.** The guides name `log-response-headers` as the way a graph reads a provider's
response headers, at `{node}.header.response.{name}` (the skills reference and the command reference), and they also
call the two features demonstrations that a `FeatureRunner` of the application's own may replace. After this rule a
graph still reads every response header there but `Set-Cookie` and the added names. A graph that carries a
provider's session cookie to a later call gets `***`, and uses a fetch feature of its own in place of the generic
one. No shipped graph reads the value of a logged header. The pages that state the features are part of this work
package: the two references, `minigraph-commands.json`, and the help page of tutorial 6.

### 3.5 A refusal names the key and not the value

The precedent is the `graph.math` refusal that names the selector and not the value.

- **`server.url`** (`TaskServer.checkUrl`, written when the gate refuses a graph): quoted through the rule of 3.2.
- **`server.header[]`** (`TaskServer.checkHeaders`): a malformed entry is named by its position. Today an entry that
  lacks its colon is quoted in full, value included.
- **A refused cookie** (`HttpRouter`, twice, and `AsyncHttpRequest`): the cookie's name and the kind of fault. Today
  the line carries the encoder's message, which holds the cookie's value when its wrapping quotes are not balanced.
- **An invalid REST entry** (`RoutingEntry`): named by its URL, through the rule, and its methods. Today it is
  written in full.
- **A target host with a user id and password** (`AsyncHttpClient.validateUrl`; found at the build of the second
  work package and agreed by the maintainer at the fourth): refused before the call, by a text that names the fault. Today the
  call fails at name resolution with a text that repeats the user id and password (2.9).
- **An Event-over-HTTP target with a user id and password** (`EventEmitter.getTargetFromUrl`; the maintainer,
  2026-12-04: such a target "should use access token or API key in request header if authentication is required",
  so "we can reject the request with a proper error message"): refused before the call, for a route of
  `yaml.event.over.http`, for an endpoint that a function names and for a node's `server.url`. Until then this
  engine built the host from the URL's parts and sent the call without them.
- **The Rust port's twins,** and its own two: the refusal that quotes a relay target (`automation/routing.rs:426`)
  and `HostUri::parse`, which quotes a provider URL that is not `http(s)` (`knowledge-graph`: `fetcher.rs:67`).

### 3.6 Three small lines

- **An aborted traversal** (`GraphExecutor`, `Graph traversal aborted:`): the status and the error text. A failing
  response whose body is structured is named by its kind and size and not written: a provider's error body is a
  payload. Found at the build of the fourth work package: the record is written when a skill itself answers with
  an error, when the engine refuses a step and when the input fails its schema. A node of a built-in skill that
  fails - a task or a fetcher whose provider answers with an error - writes no such record; the graph's exception
  handler writes that failure at ERROR, where the application runs with `app.env=dev`, the default.
- **The line of the graph's exception handler** (`GraphExceptionHandler`; the maintainer, 2026-12-04, on that
  finding): the same rule. An error text is written; the engine's own error, a map of `type=error` with its text,
  keeps the text and the node's target; any other structured error body is named by its kind and size, where the
  line wrote it in full.
- **An event of an unknown type** (`GraphUserInterface`, `JsonPathHandler`, dev mode only): the event's type, where
  the line writes its headers and body today.
- **The reference applications,** which developers and AI assistants copy: the cookies of `FileDownloadDemo`, the
  authentication session of `HelloGeneric` and the query string of `WsEchoDemo` are written as names.

### 3.7 The HTTP client's dump - unchanged

With its logger at DEBUG the Java HTTP client writes every outbound request and response in full. The maintainer's
ruling: DEBUG is strictly prohibited in production, so the dump is left as it is - no warning at start-up, no URL
rule and no header rule inside it. The Rust client has no such line.

What stays from the survey is the page (3.10): no guide says today that `LOG_LEVEL=DEBUG` is the root level of the
three shipped log4j2 files, so that one variable turns on the dump for every outbound call together with the DEBUG
lines of every library.

### 3.8 The trace record is written whatever the level says

**The rule.** A traced function's record is written when the function ends, whatever the log level says, and no
parameter is needed for it. Whether a request is traced at all stays where it is, the `tracing` flag of its REST
entry.

- **The Java engine today.** The three shipped log4j2 files name the `Telemetry` logger at INFO, so the record
  survives a root level of WARN; an installation's own file can still silence it.
- **The Rust engine.** The record is a `log::info!` (`telemetry.rs:115`), and the facade drops it at the process's
  maximum level before the logger sees it. `Telemetry` instead hands a record, marked as the trace record, straight to
  the installed logger, and `PlatformLogger` writes a record so marked whatever its level. The process's maximum
  level stays as configured, so the lines of every other crate cost what they cost today.
- **The Python pack.** The `distributed.tracing` logger is given the level INFO of its own when the pack sets up
  logging; in the standard library a logger's own level decides before the root's.
- **The Node pack.** The pack's writer exempts the `distributed.tracing` logger from the configured level.

**Through the logger, not around it.** In every runtime the record still passes through the installed logger and so
through the filter of 3.9. Written around the logger it would escape the filter, and it is the line that carries a
function's error text and the annotations.

**The Java engine too - the maintainer's question, a nice-to-have.** It is possible, and it was probed on 2026-12-04
against the built 4.12.32 jar. With the root level and the `Telemetry` logger both at `OFF`, a record written through
log4j2's `ExtendedLogger.logMessage`, its message built by the logger's own message factory, was printed in the text
format and in the compact format, where it stayed a structured object; the control, the same record through
`log.info`, was not printed under that file and was printed under the shipped file with `LOG_LEVEL=WARN`. So
`Telemetry` writes its record that way, and the `Telemetry` logger line leaves the three shipped files and their
copies in the examples; an installation's older copy keeps working, since the line then has no effect. One detail is
for the first test: the record's `source` must stay what it is today, and the probe, which passed a caller name of
its own, lost it.

**Built in the fifth work package.** `TraceRecordWriter`, in the package of `Telemetry`, hands the record to the
logger of `Telemetry` through `ExtendedLogger.logMessage`. It names its own class as the boundary of the call, so
the record's source stays `Telemetry.handleEvent`, and it gives a reused message back to the logger's factory as
the logger does for a line of its own. The test turns the `Telemetry` logger and the root off and reads what the
JSON formats would write: the level `INFO`, the source, and the record as a structured object. In the Rust engine
the mark is the record's target, `distributed.tracing` (`logging::TRACE_RECORD_TARGET`, public), and
`PlatformLogger::enabled` answers yes for it at any level, `off` included. Not built here: the packs' halves, which
are the eighth work package.

**What can still stop the record,** in every runtime, is a deliberate step and not a level: a filter that the
installation puts on its appender or its logger, or a configuration without an appender. No page says "guaranteed";
the pages say that the level does not decide.

### 3.9 The logger's filter - an elective module in each runtime

No detector of credentials or personal data goes into an engine: it would be a set of patterns that is never
complete, it would run on every line, and it would read as a guarantee. What the maintainer ruled is a light worked
module that a field installation adopts as it is, extends or replaces, with its patterns in a configuration file. It
costs time on every line, so it is a field elective: nothing is filtered until an installation adopts it.

**What it reads.**

- **A line's message:** a text, or each text value of a structured message. The keys of a structured message are not
  touched, so a trace record keeps its shape.
- **The message text of an attached exception** and of its causes, where the runtime's logger lets a filter reach it.

**What it does not reach,** and the page says so: the `context` block of the JSON formats, which the appender adds
after the filter; the frames of a stack trace; a line that a library prints without the logger; the trace export of
the OpenTelemetry forwarder and the transcript audit store, which do not pass through the logger.

**The rule file.** `log-masking.yaml`, in YAML 1.2.2, the same format in the four runtimes:

```yaml
masking:
  max.length: 8192
  rules:
    - name: 'bearer token'
      pattern: 'Bearer\s+([A-Za-z0-9._~+/=-]+)'
    - name: 'e-mail address'
      pattern: '[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}'
      replacement: '<e-mail>'
```

- **A rule** has a `name`, a `pattern` and an optional `replacement` (default `***`) and `ignore.case` (default
  `false`). The rules are applied in the file's order, each to the result of the one before.
- **What a rule replaces:** what its pattern matches or, when the pattern has a capture group, its first group
  only - so a rule can keep a name and mask its value. The replacement is a literal text.
- **The patterns keep to what the four regular-expression engines share:** literals, character classes, `\d`, `\w`,
  `\s`, `\b`, quantifiers, alternation, groups and anchors. Not in it: look-around, back-references, possessive
  quantifiers and atomic groups, named groups, inline flags and Unicode property classes. The subset is declared on
  the page and not enforced by a check; the shipped samples keep to it, and a shared vector file,
  `log-masking-vectors.json`, holds them to the same result in the four runtimes.
- **`max.length`** bounds the text a pattern runs against, since the Java, Python and Node engines backtrack. A text
  longer than the bound is written cut at the bound, with a mark: what the rules did not read is not written as if
  they had. The bound limits a pattern whose cost grows with the text; a pattern with nested repetition can be slow
  on a short text too, which the page says with the way to write a pattern, and the module's tests time each shipped
  sample against text made to provoke it.
- **The shipped file is a sample,** a few labelled rules to start from, and not a default set: a default set would
  read as the list of what is personal data.
- **A rule file that cannot be read, or a pattern that does not compile, stops the start** and names the rule. A
  filter that quietly filters nothing is worse than none.

**Java - `extensions/log-masking`, in the root reactor.** A log4j2 rewrite policy, `LogMasking`, for log4j2's own
`Rewrite` appender. An installation adds the dependency, puts a `log-masking.yaml` into its resources and names the
step in its copy of the shipped configuration file - the copy the guides already describe under *Customize log4j
configuration*, which the engine picks by `log.format`. A sketch:

```xml
<Appenders>
    <JsonLogger name="JsonLogger"/>
    <Rewrite name="Masked">
        <AppenderRef ref="JsonLogger"/>
        <LogMasking rules="classpath:/log-masking.yaml"/>
    </Rewrite>
</Appenders>
<Loggers>
    <Root level="${env:LOG_LEVEL:-INFO}" additivity="false">
        <AppenderRef ref="Masked"/>
    </Root>
</Loggers>
```

The module ships the three configuration files with that step in place, under names of their own, as files to copy:
two jars that both held a `log4j2-json.xml` would leave the choice to the order of the class path. The engine needs
no change for it, since its two appenders are ordinary log4j2 appenders. Two facts are for the module's first tests.
A structured message must reach the JSON appenders in the one shape they keep structured, a `{}` format with a map as
its parameter (`JsonLogger.getMessage`), which the probe of 3.8 produced through the logger's message factory. And
the plugin must be found in a packaged application without a `packages` attribute, as the engine's two appenders
are. As a module of the root reactor it ships to the field's artifact repository, takes the license statements of
every library module and joins the release version sweep.

**Rust - a public logger, and an extension crate that wraps it.** `PlatformLogger` becomes public, with a
constructor that reads `log.format` and `log.level` as `logging::init()` does. `logging::init()` already does nothing
when a logger is installed, so an application that installs its own logger first, wrapping the engine's, has it for
the whole process. The crate `extensions/log-masking` is that wrapper, with the same rule file: the application calls
its `install()` before `AppStarter` runs. It sets the process's maximum level from the wrapped logger, which
`init()` no longer does once it yields.

**The packs.** Python logs through the standard library, where a `logging.Filter` on the pack's handler is the hook;
the pack installs that handler itself, so it gains one call that adds a filter to it. The Node pack's logger is its
own, and it gains the same in its own idiom: the writer is exported, and an application may replace it with one that
wraps it. Each pack then carries a `log-masking` extension beside its other extensions. Their names are settled in
the packs' work package, in their repositories.

**The cost** is measured in each module's work package - lines per second with the sample rules and without the
module - and stated on the page.

**Built in the sixth work package,** in both engines, test first.

- **Java, `extensions/log-masking`.** `LogMasking` is the rewrite policy and `MaskingRules` the rules. The module
  reads its rule file itself, as a YAML document: a pattern is used as written, with no `${...}` substitution,
  and the policy can be built when log4j2 starts, before the engine does. A structured message leaves the policy
  as a `{}` format with a copy of the map, so the JSON appenders keep it structured; the application's own map
  and exception are never changed. An exception whose text a rule changes is written through a stand-in that
  prints under the exception's own class name, with the masked text and the same frames. The module ships the
  sample rule file and the three log4j2 files as files to copy, in a folder of their own, `log-masking/`, and
  under the names an application needs - in place of the names of their own that this section proposed above:
  a file in that folder cannot be picked up from the class path by its root name, and nothing is renamed after
  the copy.
- **Stopping the start in Java.** log4j2 catches whatever a plugin's factory throws and goes on without the
  policy, which would be the filter that quietly filters nothing. So a policy whose rules cannot be read
  withholds every line and writes the reason in its place, and `LogMaskingStartup`, a start-up check of the
  module, ends the process with the reason. The same check says once what is in force, and warns when the
  module is on the class path and the log4j2 file names no step.
- **Rust, a public `PlatformLogger` and the crate `mercury-log-masking`.** `PlatformLogger::from_config()` builds
  the logger as `logging::init()` does, and `max_level()` gives the level for the process. `MaskingLogger` wraps
  any `log::Log`; `install()` puts it around the engine's logger and returns an error for a rule file that
  cannot be used, which an application returns from `main`. A structured message there is a message that is a
  JSON object, as the engine's logger takes it.
- **The rules, in both:** a match in which the first group took no part, and a span of no characters, are left
  as they are; a key that is not one of the file's is refused; `max.length` counts Unicode code points; the
  mark is ` [log-masking: cut at N characters]`. `log-masking-vectors.json` holds them in 27 texts, 6 structured
  messages and 15 refused rule files, byte for byte the same in the two repositories, and a test in each holds
  the shipped sample to the vectors' sample set.
- **Where the two regular-expression engines differ** is declared on the page and kept out of the vectors,
  which are ASCII on one line: `\d`, `\w`, `\s` and `\b` are ASCII in Java and Unicode in Rust, and `$` differs
  at a final line feed. In Java a line feed is the only line terminator, as in Rust, and `ignore.case` folds
  case by Unicode in both.
- **A Java pattern that overflows the stack** - alternatives inside a repetition, on a long text - is caught:
  the line is written with a mark in place of the text, and the thread that logged it goes on.
- **What a structured message's rule does not see** is the key of a value: `password=sample-word` is masked in
  a text and a map's entry `password` is not. The page says so.
- **The cost,** through a logger that formats each message and writes nowhere, with an even mix of a plain
  line, a line with an address and a trace record, on a developer's laptop: Java 2,000,000 to 3,000,000 lines
  per second without the module and about 110,000 with the four sample rules; Rust, a release build, about
  26,000,000 and about 850,000.
- **Probed** in a packaged application of each engine, in the three formats: the trace records and the lines
  were masked; without the step, or without the call, nothing was; a rule file with a pattern that does not
  compile ended the start with the rule's name. The probe also shows the declared limit at work: the `context`
  block of a JSON line holds the trace path, and a key of `updateContext`, as they are.

### 3.10 What is declared and not masked

One page - a section of the observability guide, pointed to by *Credentials - security by design* in the skills
reference and by the AI agent guides' checklists - holds the table of what is written where, and this list:

- **Where a credential travels.** In a header. Leaving a query string out of the log does not make it a safe place:
  a proxy, a gateway and the provider's own access log write it too.
- **A path.** A path parameter and a secret inside a URL's path are written as they are.
- **A payload.** The engine does not know what a body holds. The dump writes it, and a journaled route's input and
  output go to the installation's recorder.
- **An error text.** An exception's message and stack are logged, and the message is exported, as written.
- **The application's own values:** `annotateTrace`, `updateContext`, a trace path it sets itself, and every line of
  its own.
- **The level.** DEBUG is a development setting. Here it reaches the dump and every library; in the Rust engine,
  every crate.
- **The trace record.** The level does not decide whether it is written; a request's `tracing` flag does.
- **The libraries' own lines,** and the telemetry backend's retention and masking.
- **Lines that name a person on purpose:** a job's operator, the user who suspends an instance.
- **The filter's reach** (3.9), for an installation that adopts it.

The three gaps that the survey found in the guides are closed on the same pages: what a trace record's `path` holds
(`observability.md`, `event-envelope-wire-format.md`, `reserved-names-and-headers.md`), what `LOG_LEVEL=DEBUG` turns
on (`actuators-and-http-client.md`), and what the schema codec writes when it starts (`minimalist-kafka.md`).

**Built in the seventh work package.**

- **The section** is *What the log holds, and what the engine masks* (`#log-content`) of the observability
  guide, before *See also*: the table (`#log-content-table`) and the list (`#log-content-declared`). The table
  is written as the engine is after work packages 1 to 6, one row for each kind of value and not for each site
  of the survey.
- **The three gaps:** `path` in *What a trace records*, the `trace_path` of the wire format, `my_trace_path` in
  the reserved names - and in the event envelope reference, a fourth page, whose row called the trace path
  "accumulated through the call chain"; `LOG_LEVEL` and DEBUG in *Customize log4j configuration*; the codec's
  start-up line beside the registry's credential sources, with `USER_INFO` named as the source that keeps a
  password out of the URL.
- **The pointers:** a closing item of *Credentials - security by design*; an item in the checklists of the
  function guide and of the REST guide, and the pointer in the graph guide's existing item. The flow guide's
  checklist gains none: a flow writes no line of its own.
- **Eight claims** in the registry: the trace path, the URL rule, the trace record at any level, the
  Event-over-HTTP target, the codec's line, and three of the log-masking page. Five pin sentences that work
  packages 2 to 6 wrote; three were written first and failed the documentation check until the pages held them.
- **The upgrade notes** of section 4 are in the CHANGELOG, each with the entry of the work package that built
  it; this package adds an entry under Documentation.
- **In the Rust engine** the section is the same, with what differs said where it is: one level for the process
  and no dump of the HTTP client, no relay, WebSocket client or OAuth allow-list line, no mini-scheduler.

### 3.11 The language packs

The maintainer's ruling: the packs carry the trace end to end with the engine, so they get the same treatment, the
logger's filter included. They follow the engines, so that they take the rule and the vector files as built. In
each pack's repository, under its own memory:

1. **The survey** of the pack's lines and annotations, as section 2 is for the engines.
2. **The trace path** at the pack's REST edge (3.1), and the shared REST automation vectors where they hold a path
   with a query string.
3. **The URL function** and the pack's lines that write a URL (3.2).
4. **The trace record** whatever the level (3.8).
5. **The logger's hook and the `log-masking` extension** (3.9).

**Built in the eighth work package,** in both packs, test first, as two changes each: the masks, mercury-python
pull request 100 and mercury-nodejs 160, and the hook with the extension, mercury-python 101 and mercury-nodejs 161.

- **The survey** read each pack's lines one by one and ran its demo application. Two findings came from a run and
  not from the code: the Node.js runtime's `fetch` refuses a URL with a user id and a password by a text that holds
  the whole URL, the twin of what section 2.9 found for the Java client; and the Python host wrote the HTTP
  library's access line for every request, query string included.
- **The trace path** at each pack's REST edge is the method and the path. The shared REST automation vectors hold no
  trace path, so each pack's own test holds it.
- **The URL function** is `mask_url()` in the Python pack and `maskUrl()` in the Node.js pack, public, on
  `mask-url-vectors.json`. The forwarder's start-up line and its refusal, two lines of the `ask-person` extension and
  a refusal of the agent tools pass through it; the Python host's access line leaves the query string out.
- **An endpoint with a user id and a password is refused** before anything is sent, by the Java engine's text, in
  each pack's Event-over-HTTP client; each pack's forwarder refuses such an OTLP endpoint when it starts.
- **The trace record** is written whatever the level says: the logger `distributed.tracing` keeps a level of its
  own in the Python pack, and the Node.js pack's writer exempts that logger's name.
- **The hook** is `add_log_filter()` in the Python pack, a filter on the handler that the pack installs, and
  `setLogWriter()` in the Node.js pack, a writer in the place of the pack's own. **The extension** is
  `extensions/log-masking` in each, on `log-masking-vectors.json` and the engines' sample rule file. `install()`
  puts the rules in force, and a rule file that cannot be used stops the start.
- **Where the packs differ, said on their pages:** a pattern is compiled as each runtime reads it, so `\d`, `\w`
  and `\b` are Unicode in the Python pack and ASCII in the Node.js pack; the Python extension writes a changed
  exception through a stand-in of the same class name, and the Node.js logger attaches no error to a line.
- **Ruled by the maintainer on 2026-12-06:** OTLP and MCP "do not use plain user id and password encoded in URL so
  it should not be a security issue", so no refusal is built for the URL of an MCP server.
- **Written as they are, and declared on the packs' pages:** the reply URL and the graph entries of `ask-person`,
  which are masked in a line and not refused; a structured error body in the line for a function that fails with no
  caller waiting.

### 3.12 Out of scope

- **A detector of credentials or personal data in an engine** (3.9).
- **The matched URL template in place of the path** (`GET /api/profile/{id}`): it would take the identifier out of a
  path parameter, and an operator searches the log by the actual path.
- **A switch for each mask:** declined for the request-header log, and a developer who needs the values has the
  Playground's dry run and the dump.
- **The libraries' own lines** in every runtime, which the survey did not read.
- **The ways out of a run that are not the log:** an error response's body, the `env` actuator, a state store. Not
  surveyed.
- **Aligning what the two engines write on a failure** beyond the lines named above (section 2.9, *Smaller ones*).

---

## 4. What changes for an installation

Each item becomes an upgrade note of the release that carries it.

1. **The trace path holds no query string.** `my_trace_path`, the `path` of a trace record, `trace_path` in the log
   context, the exported span attribute and the audit store's column show `GET /api/profile/100` where they showed
   `GET /api/profile/100?name=value`. A dashboard query or an alert that matched a query string in a path matches no
   more. A function reads its query parameters from the request, as before.
2. **A URL in a line or an annotation** holds no query string, and `***` for a user id and password: the fetcher's
   line and its `url` annotation, the client's `destination` annotation, `server.url`, the start-up lines.
3. **The fetcher's header logs** write `***` for `Proxy-Authorization`, `Cookie` and `Set-Cookie` as well, and for
   the names of `fetcher.mask.extra.headers`. A graph that read such a value from `{node}.header.request.*` or
   `{node}.header.response.*` gets `***`.
4. **Refusal texts change:** `server.url`, `server.header[]`, a refused cookie, an invalid REST entry. A test or a
   handler that matched one of those texts is to be read again.
5. **The trace record is written at every level.** An installation of the Rust engine or of a pack that ran at
   `warn` gets one record for each traced function. In the Java engine the `Telemetry` logger's level no longer
   decides.
6. **A new module,** `log-masking`, in each runtime. Nothing changes for an installation that does not adopt it.

---

## 5. Decisions

| # | Decision | By |
|---|---|---|
| D1 | The trace path is the method and the URI path; the query string and a fragment are left out, at each runtime's edge. | The maintainer, 2026-12-04 |
| D2 | A URL the engine writes: `***` for a user id and password (the principle of 2026-12-01), the query string and a fragment left out; one public function in each runtime and one shared vector file. | The maintainer |
| D3 | The rule works on the text and reads the authority as RFC 3986 does; its limits are declared and held by vectors (3.2). | Mine |
| D4 | The lines that the engine's own WebSocket functions write when a connection opens are among the URLs the engine writes. | Mine |
| D5 | Four headers are always masked in the fetcher's two header logs; `fetcher.mask.extra.headers` adds names; whole name, any case. | The maintainer |
| D6 | A refusal names the key and not the value (3.5). | Proposed in round 1, accepted; the refusal of a target host with a user id and password agreed by the maintainer on 2026-12-04, and an Event-over-HTTP target with them is rejected, the maintainer the same day |
| D7 | The three small lines (3.6); `WsEchoDemo` joins the two examples of round 1. The line of the graph's exception handler follows the rule of the aborted traversal. | Proposed in round 1, accepted; the third example mine; the handler's line the maintainer's, 2026-12-04 |
| D8 | The HTTP client's dump stays as it is, with no warning; the page says what DEBUG turns on. | The maintainer |
| D9 | The trace record is written whatever the level says, with no parameter, in the Rust engine and both packs. | The maintainer |
| D10 | The record passes through the installed logger, exempt from the level, so that a filter sees it. | Mine, accepted |
| D11 | The Java engine writes the record past the level too, and the `Telemetry` logger line leaves the shipped files. | The maintainer's question, a nice-to-have; probed, built in the fifth work package |
| D12 | The logger's filter is an elective module in each runtime: here an extension in the root reactor, in Rust a public logger that an extension crate wraps. | The maintainer |
| D13 | One rule-file format and a pattern subset the four engines share; a shared vector file; the shipped file a labelled sample and not a default set. | Mine, accepted |
| D14 | A bound on the text a pattern runs against. A longer text is cut at the bound and marked. | The bound accepted; the cut mine |
| D15 | A rule replaces its match or, with a capture group, its first group; the replacement is a literal. | Mine |
| D16 | A rule file that cannot be read, or a pattern that does not compile, stops the start. | Mine |
| D17 | No detector in an engine; what the filter does not reach is declared. | Round 1, unchanged |
| D18 | The packs get the same treatment, after the engines, their survey first. | The maintainer; the order mine, accepted |
| D19 | No switch for a mask; no URL template in place of the path. | Round 1, unchanged |
| D20 | The Java module reads its rule file itself, as a YAML document, without the engine's configuration reader and without `${...}` substitution. | Mine |
| D21 | In Java, rules that cannot be read withhold every line, and a start-up check of the module ends the process: log4j2 does not let a plugin's factory stop the start. | Mine |
| D22 | A match in which the first group took no part, and a span of no characters, are left; a key that is not one of the file's is refused; `max.length` counts Unicode code points. | Mine |
| D23 | The differences between the regular-expression engines outside ASCII and at a line break are declared and not levelled; the vectors are ASCII on one line. | Mine |
| D24 | In Java an exception whose text a rule changes is written through a stand-in with the masked text and the same frames. | Mine |
| D25 | In Rust a structured message is a message that is a JSON object; `install()` returns an error for the application's `main` to return. | Mine |
| D26 | The Java module's files to copy sit in a folder of their own, `log-masking/`, under the names an application needs, in place of names of their own at the root of the jar. | Mine |

---

## 6. The open questions, answered by the maintainer on 2026-12-04

The seven questions of round 1:

1. **Query-string values - masked with the names kept, a list of credential names, or left out?** Left out: "use
   only the URI and leave the query string and hash parameters out. It is better to leave the trace path clean so it
   is easy to search from analytics dashboard".
2. **The trace path - masked at the edge, or left and declared?** Answered by the first.
3. **Credential headers - a name rule, or the four standard names; may an installation add names?** The four
   standard names, and an optional parameter with a comma-separated list of header names.
4. **The HTTP client's dump?** "Log level of DEBUG is strictly prohibited in production so this is a non-issue.
   Leave it as is."
5. **The logger's filter?** Agreed, and further: the hook documented for Java and Rust; for Rust a public logger for
   an application to wrap; "a light weight worked module for both Java and Rust", which the field adopts or extends,
   with "a configuration file to set the regex statements for PII masking"; "it may still impact application
   performance so it is a field elective".
6. **The language packs?** They "support open-telemetry end-to-end with the engine so they need similar treatment
   including a logger's PII filter".
7. **The trace record and the level?** The Java files stay as they are. For Rust: "ensure telemetry logs are printed
   regardless of LOG_LEVEL", without a configuration parameter, and the same in the two packs.

The four points that the review of those answers left open:

1. **A URL outside the trace path.** The same rule: a user id and password masked, the query string left out, in a
   URL's annotation in a trace as in a line.
2. **The header list.** "The default headers are the base", and the parameter is renamed
   `fetcher.mask.extra.headers`.
3. **Where the Java module lives.** "Ship the Java log-masking filter as an extension in the root reactor so a field
   installation can adopt it out of the box unless they want their own."
4. **The Java engine's record and the level.** "Is it possible to remove the 'off switch' from Java logger as well
   so telemetry logs are guaranteed to print? It is a 'nice to have'." It is possible (3.8).

The rest of the review's recommendations were accepted as they stood (D6, D7, D10, D13, D14, D18).

---

## 7. Implementation plan

Each work package starts with a test that fails against the code as it is, and each pull request is one commit. A
change to a Playground help page brings the bundle's release in both engine repositories.

| # | Work package | Java engine | Rust port |
|---|---|---|---|
| WP1 | The URL function and `mask-url-vectors.json` (3.2) | `platform-core` | `platform-core` |
| WP2 | The trace path at the edge (3.1) and the rule at its sites (3.3) | `platform-core`, the graph engine, `minimalist-kafka`, the forwarder | The twins |
| WP3 | The header rule and `fetcher.mask.extra.headers` (3.4), with the help pages | The graph engine | `knowledge-graph` |
| WP4 | The refusals and the three small lines (3.5, 3.6) | The graph engine, `platform-core`, three examples | The twins |
| WP5 | The trace record whatever the level (3.8) | `Telemetry` and the shipped files (the nice-to-have) | `telemetry.rs`, `logging.rs` |
| WP6 | The logger's filter (3.9) and `log-masking-vectors.json` | `extensions/log-masking` | A public `PlatformLogger`, `extensions/log-masking` |
| WP7 | The pages (3.10): the table and the list, the checklists, the claims, the upgrade notes | `docs/guides` | Its guides |
| WP8 | The language packs (3.11) | - | - |

**Then a drive,** the control first: on the released version, a request with a query string through each of the
four edges, a provider whose URL holds a user id and password, and a response with a cookie leave their values in
the log, in the exported span and in the audit store's column; on the build, the same runs leave none of them. With
it: the trace record at the level `warn` in each runtime, and the filter module with the sample rules, on and off.

**Then the decision:** the drive's report, and promotion of RFC-0019 to an ADR.

**Driven and decided 2026-12-06:** the drive ran each of the four runtimes twice, the released version as the
control and then the build, and every scenario held: `docs/test-reports/log-content-live-drive.md`. The report says
what the drive did not cover. The maintainer promoted RFC-0019 to ADR-0040.

---

## 8. References

- ADR-0040 in `docs/arch-decisions/ADR.md`, the decision; RFC-0019 in `docs/arch-decisions/RFC.md`, the proposal;
  the thread `log-credential-hardening`.
- The two fixes before the sprint: #702 (the tutorial mock's log line) and #703 (the request-header log), and the
  section *Credentials - security by design* of the skills reference.
- RFC 3986, section 3.2.1, on user information in a URL.
- OpenTelemetry's semantic conventions for HTTP, on what a URL attribute may hold.
- Apache Log4j 2: the `Rewrite` appender and its rewrite policy; `ExtendedLogger.logMessage`.
- The Rust `log` facade: one logger for a process, and its maximum level.
