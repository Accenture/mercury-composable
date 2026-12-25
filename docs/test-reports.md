---
title: Test Reports
summary: The index of the project's test reports - the interoperability runs between the Java and Rust engines and
  the language packs, the live drives of a feature before its decision, the certifications against outside systems,
  and the differential tests and benchmarks behind a replaced dependency. One entry per report, with its date, what
  it covers and a link.
layer: reference
audience: [developer, architect]
keywords: [test report, interop, live drive, certification, benchmark, differential test, evidence, index]
---

# Test Reports

A test report is the permanent record of one run: what was tested, how it was set up, the evidence, what the run
found and what was fixed. A report is written when the run is made and describes the system at that date, so read
its date with it. Most were the evidence for a decision in the [ledger](arch-decisions/ADR.md) or for a release.

The reports are grouped by subject, oldest first within a group. The table of contents of this page lists every
report by name.

A run that drove both engines is recorded once, in the repository that led it. The Rust engine's repository keeps
its reports - the Kafka module's run against the Java module and the release drive of the agent graphs from
both engines among them - on
[its own Test Reports page](https://accenture.github.io/mercury/test-reports/).

## Interoperability between the runtimes

The Java engine, the Rust engine and the Python and Node.js language packs implement one set of contracts. These
reports are the runs in which two or more of them were driven against each other.

### Event over HTTP, Java ⇄ Rust

*2026-07-22.* The live, two-way validation of the Java and the Rust engine calling each other: the wire format, the
calling patterns and the same presentation of telemetry. It is kept as the playbook for a later language port.
[Read the report](test-reports/event-over-http-interop.md).

### Workflow suspend and resume, Java ⇄ Rust

*2026-07-30.* A mixed fleet of Java and Rust engines on one Redis state store, where every resume reads a record
that the other engine wrote. [Read the report](test-reports/suspend-resume-interop.md).

### Progressive rendering, all four runtimes

*2026-08-30.* The streaming contract - a reply in several events, and the server-sent events dialect of Event over
HTTP - across the two engines and the two function hosts.
[Read the report](test-reports/progressive-rendering-interop.md).

### Streaming return route, cross-pod

*2026-09-12.* Two JVMs on one Redis, the user's request on one pod and the producers on another, with checks for a
lost notification, a producer killed in mid-stream and a killed pod.
[Read the report](test-reports/streaming-return-route-cross-pod.md).

### Distributed cache, Java ⇄ Rust

*2026-09-20.* The two engines' cache examples on one Redis: each engine reads, deletes and misses what the other
wrote, through a Redis outage and back. [Read the report](test-reports/distributed-cache-interop.md).

### Canonical package, Java ⇄ Rust

*2026-10-01.* The graph-set package written by each engine and compared byte for byte, for the tutorial graphs, the
test fixtures and the two command-line packagers.
[Read the report](test-reports/canonical-package-java-rust-interop.md).

## Hot deployment of graph sets

### Hot deployment, live on both engines

*2026-11-25.* The first live drive of hot deploy and undeploy: the Java and the Rust Playground engine on one hot
folder, the Deploy view, the starter scripts, a replace, an undeploy and a restart.
[Read the report](test-reports/hot-deploy-live-drive.md).

### Hot deployment with a deployment store

*2026-12-18.* The deployed sets held in Redis in place of a folder that every instance mounts: Java instances on a
standalone Redis and on a Redis Cluster, a missed delete and a sync, Redis stopped and lost, and then a Java and a
Rust instance on one store. [Read the report](test-reports/hot-deploy-store-live-drive.md).

## AI agents

### The LLM helper, certified through both engines

*2026-10-01.* The LLM helper application of the Python and the Node.js function host, driven by the Java and the
Rust engine with real model calls: progressive rendering that is never buffered, and the error contract.
[Read the report](test-reports/llm-helper-certification.md).

### The agent loop, live through both language packs

*2026-11-14.* The first live drive of `llm.run`: the order-assistant graph through both LLM helpers, with a
supervised write through suspend and resume. [Read the report](test-reports/agent-loop-live-drive.md).

### The agent loop's trace lineage

*2026-11-14.* One trace from the engine's REST edge through the agent loop into both language packs and an MCP
server's tool, and what was changed in the packs to make it continuous.
[Read the report](test-reports/agent-loop-trace-lineage.md).

### Agent tool use on the MCP binding

*2026-11-16.* The diagram-assistant graph driven again after the MCP binding of each language pack was reshaped: a
tool of an MCP server as a function of the pack. [Read the report](test-reports/agent-tool-use-live-drive.md).

### The built-in agent tools

*2026-11-17.* The Playground's three graphs on the built-in agent tools, each driven end to end through the Python
and then the Node.js pack. [Read the report](test-reports/agent-tools-live-drive.md).

### The transcript audit store

*2026-11-17.* Every model turn of an agent loop recorded in PostgreSQL through both language packs, with one
correlation id across a suspend and a resume, and a database outage.
[Read the report](test-reports/transcript-audit-live-drive.md).

### Ask a person

*2026-11-19.* An agent loop's question carried to a person and the decision brought back, through the Playground
and both language packs, with a pack that is down and a device that is off.
[Read the report](test-reports/ask-a-person-live-drive.md).

### The agent-question React UI

*2026-11-20.* The question app's user interface served by the Python and the Node.js backend and driven in a real
browser, with sign-in through Keycloak. [Read the report](test-reports/agent-question-ui-live-drive.md).

### Ask a person on a topic, the protocol

*2026-12-25.* The live drive of RFC-0022: both engines, each with its Simple inbox, and the Inbox dashboard of both
language packs on one broker - a question answered through each gateway, two replies at the same moment, an
expired token, a gateway that is down and catches up, an agent and a person who hand a question over, and an ask
node in an iteration; then the example's two assistants on a model through each pack's LLM helper, an agent
loop's approval and its question asked on the topic. [Read the report](test-reports/ask-person-protocol-live-drive.md).

## Observability and the application log

### OpenTelemetry forwarder against Dynatrace

*2026-09-16.* The forwarder exporting real spans to a Dynatrace OTLP endpoint, with a credential experiment that
shows what a clean run proves. [Read the report](test-reports/otel-dynatrace-certification.md).

### Dynatrace OneAgent integration

*2026-10-22.* Code-level tracing with the OneAgent SDK around every function hop, with REST and Kafka entry points
and negative controls. [Read the report](test-reports/dynatrace-one-agent-integration.md).

### Credentials and personal data in the application log

*2026-12-06.* What the four runtimes write to the application log for a query string, a URL with a user id and a
password, and a cookie - the released version of each as the control, then the build.
[Read the report](test-reports/log-content-live-drive.md).

## Codecs and parsers

The checks behind an in-house replacement of a third-party library: a differential test against the library, and a
benchmark.

### MsgPack codec, minimalist-msgpack vs msgpack-core

*2026-10-06.* The in-house codec writes the same bytes as msgpack-core and decodes them the same way on a random
corpus, and a benchmark of both. [Read the report](test-reports/minimalist-msgpack-benchmark.md).

### JSONPath, minimalist-jsonpath vs Jayway

*2026-10-22.* The JSONPath compliance suite on the in-house RFC 9535 engine, a differential of every path the
repository uses against Jayway JsonPath, and a benchmark.
[Read the report](test-reports/minimalist-jsonpath-differential.md).
