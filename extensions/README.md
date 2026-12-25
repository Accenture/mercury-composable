# This folder contains optional extensions

## Reactive PostGreSQL (R2DBC) library

This optional reactive database library is a reactive version of the PostGreSQL database client
using Spring R2DBC.

It supports four ways to access PostGreSQL:

1. Reactive Repository pattern
2. Database client API
3. PostOffice RPC calls to the PgService using route "postgres.service"
4. PgRequest query and update methods that are wrappers of method-3 above

To use this library, please build it from source using `mvn clean install` or publish it
to your organization artifactory.

You may then use the pg-example as a template to use the reactive PostGreSQL library.

## OpenTelemetry trace forwarder

A drop-in `distributed.trace.forwarder` that maps Mercury's W3C-propagated trace metrics to
OpenTelemetry spans and exports them over OTLP/HTTP to a collector or backend such as Dynatrace,
Splunk, Jaeger or Tempo. Adding the jar to the classpath auto-registers the route (no code), and the
collector endpoint, service name and credentials are configured in `application.properties` with
`${ENV_VAR:default}` substitution.

See the [Observability guide](https://accenture.github.io/mercury-composable/guides/observability/) and
the module's own `README.md` for the full configuration and the metric-to-span mapping.

## Sync-over-async (Redis-assisted Kafka request/reply)

Exposes synchronous REST semantics over asynchronous Kafka processing across horizontally scaled pods.
The pod that consumes the Kafka response is usually not the pod holding the original HTTP connection, so
Redis carries the cross-pod return route: the response payload is stored in Redis (`SETEX`) and a per-pod
Pub/Sub channel wakes the originating pod, keyed by a correlation-id. Kafka remains the durable business
transport; Redis Pub/Sub is only a low-latency wake-up signal.

The Kafka transport legs (the `simple.kafka.notification` function and the Kafka Flow Adapter that routes
each topic into an Event Script flow) are provided by the reusable `system/minimalist-kafka` library, which
this module depends on; sync-over-async itself only adds the Redis cross-pod return-route engine on top.

This module is under active development (prototype). See the module's own `README.md` for the threading
model and the virtual-thread-safety evidence for the blocking Lettuce sync API.

## Agent loop (`llm.run`)

The agent loop of RFC-0011: a graph node calls `llm.run` with a tool catalog fixed on the graph, and the loop runs
model turns through a language pack's `llm.chat` and calls a composable-function route for each tool the model asks
for. The node's mode governs the use of tools: `write` (the default) holds a tool marked as a write for a person,
`auto` runs every call, `manual` holds every call and `unattended` refuses a marked write; the graph suspends and
resumes around a held call. Adding the jar registers the route; the module links no provider SDK, no MCP client and
no store client, and the transcript stays in the pack's store. See the module's own `README.md`.

## Log masking

An elective filter for the application log: a log4j2 rewrite policy, `LogMasking`, that applies the rules of an
installation's `log-masking.yaml` to a line before an appender writes it - to a line's message, to each text value
of a structured message such as the trace record, and to the text of an attached exception. A rule is a name, a
regular expression and a replacement, and it replaces its match or its first capture group. Nothing is masked until
an installation adds the dependency, the rule file and the step in its log4j2 file; a rule file that cannot be
used stops the start. It is a best effort that an installation extends or replaces, and not a detector of
credentials or of personal data.

See the [Log Masking guide](https://accenture.github.io/mercury-composable/guides/log-masking/) and the module's
own `README.md`.

## Ask a person (`ask.person`, `ask.answer`, `notify.person`)

The engine side of the ask-a-person protocol (ADR-0043): a graph that must wait for a person publishes one
question in one standard format to a Kafka topic, with a signed resume link, and suspends. `ask.person` builds the
question and issues the token, `ask.answer` verifies a reply on the graph's own endpoint and publishes the answer,
and `notify.person` publishes a notification that asks for nothing. Adding the jar registers the three routes, each
reached from a graph with `graph.task`. The module links no Kafka client: it publishes through the route that
`ask.publish.route` names, by default `simple.kafka.notification` of `system/minimalist-kafka`.

See the module's own `README.md` and the guide
[Ask a Person on a Topic](https://accenture.github.io/mercury-composable/guides/ask-a-person-protocol/).

## Simple inbox (a sample gateway of the ask-a-person protocol)

A gateway of the ask-a-person protocol (ADR-0043) that keeps no store: an application on `system/minimalist-kafka` that
reads the question topic and the notify topic and writes a folder of Markdown files. A question becomes a file
with one `curl` command for each way to answer it, the answer message marks that file, and a notification
becomes a file of its own. A comment that a person or an agent writes into a file is published for the other
gateways, and a comment of another gateway becomes a line of the file. It is the inbox that an auto-pilot AI
agent and a person screen together, and the
sample to start from for a gateway of your own. Unlike the libraries of this folder it is run, not added as a
dependency: `java -jar extensions/simple-inbox/target/simple-inbox-<version>.jar`. The engine side of the
protocol is the `ask-person` module.

See the module's own `README.md` and the guide
[Ask a Person on a Topic](https://accenture.github.io/mercury-composable/guides/ask-a-person-protocol/).

## API playground

The API playground is an example application to deploy multiple OpenAPI 3.0 yaml files to test
various REST endpoints.

## Redis deployment store (hot deployment without a shared folder)

`minigraph-deploy-redis` holds the graph sets that are hot-deployed to a running knowledge graph engine in
Redis - the sets' records and packages in two hashes, every change announced over Redis pub/sub - in place of
a hot folder that every instance of the application mounts, so an instance's local file system can be
ephemeral. It is elective: with the jar on the classpath, `graph.hot.store=redis` selects it, and without the
key the engine keeps the folder. It is the recommended mode for production, since a pod then needs no network
file system and no shared persistent volume; the folder is for local development and for tests.

See the module's own `README.md` and `graph.hot.store` in the
[configuration reference](https://accenture.github.io/mercury-composable/guides/configuration-reference/).
