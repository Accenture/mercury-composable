# Architecture Decision Records — Archive

> **For humans.** The history of the ledger: every ADR whose decision is **no longer in
> force**. The ledger, `ADR.md`, holds only the decisions in force; an entry that is
> superseded or deprecated moves here, so the ledger stays short enough to scan however
> often decisions are replaced. Read **on demand** — never part of the per-session agent
> read path, and not part of the scan an agent makes before proposing an architectural
> change (that scan reads the ledger and the open proposals in `RFC.md`).

## Rules

- **Moved, never deleted.** An entry leaves the ledger only by moving here, in the same
  change that sets its `Status` — `Superseded by ADR-NNNN` (replaced by a newer ADR) or
  `Deprecated` (expired or invalidated: no longer relevant, not replaced).
- **Whole.** The entry keeps its number, title, date, Abstract and Rationale as accepted —
  the reasoning is the history. Only its `Status` line and its entry comment change; its
  Rationale may gain a closing sentence saying when and why the decision stopped holding.
- **Links that now cross the two files are repaired**, in either direction: a same-file
  link such as `#adr-NNNN` becomes `ADR.md#adr-NNNN` in an entry moved here, and
  `ARCHIVE.md#adr-NNNN` where the ledger points at a moved entry.
- **A number is never reused.** A gap in the ledger's numbering is an entry in this file.
- **Newest first**, by number, in the ledger's entry format.
- **When to read it.** To follow a `Supersedes:` link from the ledger, to learn why an
  earlier decision was dropped before proposing something like it again, or for an audit.

---

## ADR-0039 — Ask a person: the engine waits and the language pack delivers and collects - one message event to the installation's channels, one reply path through a signed resume link, and the question record in the audit log {#adr-0039}
**Status:** Superseded by [ADR-0043](ADR.md#adr-0043) (2026-12-25: the wait as the graph's suspension, a tool that knows no channel, a reply that never starts a fresh run and a link whose fetch never answers stand there; the language pack that issued the link, called each channel and collected the reply is replaced by an engine that issues the link and publishes to a topic, and by gateways that deliver, collect and record) · **Date:** 2026-12-06 · **Serves:** vision-mercury-composable · **Formalizes:** ask-person-engine-waits-pack-delivers
<!-- id: adr-0039 | status: superseded | superseded-by: adr-0043 -->

**Abstract.** An agent loop's wait for a person - a marked write under the default mode, or the ask row - is carried
to that person, and the decision is brought back, by the language packs; the engines' loop changes nothing for it.
`person.ask`, a composable function of the pack extension `extensions/ask-person` (Python and Node.js in lockstep),
is called by the graph's hold path before the graph suspends. It issues a signed, opaque, stateless ticket, builds the
resume link and sends one message event - the graph, a description, the correlation id, the turn, the waiting calls,
the expiry and the link - to the routes the installation configures, and it knows nothing of what a route does with
the event. The link opens the wait on the pack's reply page, which reads it from the engine through the graph's
re-advice; only a submit, a person's or a channel app's on the person's behalf, resumes the graph, through the pack's
allowlist of graph entries. The same function carries an `advice`, a notification with no decision. The main flow
records every question, advice and answer in the `question` table of the audit database, whatever channel delivered
them. The agent-question app, a standalone application on the pack framework and the backend of a React UI, is the
first channel.

**Context.** The loop of ADR-0033 can wait: a tool row marked `write: true` waits under the default mode, the ask row
lets the model put a question to a person, the node's outcome is `status: approval`, and the graph suspends durably
on the state store and resumes at most once. What was missing was the person. Nothing carried a waiting call to
anyone, and nothing brought a decision back except a request a developer typed. The person who must decide uses a
phone or a laptop that is not always connected, and several waits may be open when it reconnects. The maintainer's
concept of 2026-11-19 - a real composable function that sends a message, buffering while the person is away, replay
on reconnect, generalized to a chat, mail and a topic - went through four review rounds in two days (the rulings R1
to R13 and the agreed questions Q2 to Q9 of the spec's sections 13 and 14) and was built in both packs and in the
Playground's reference graphs as it was reviewed. The design is `draft-design-specs/ask-a-person-channel.md`
(RFC-0014); its sections 18 to 21 hold the build notes and section 15 the defaults set without a ruling.

**Decision.**

- **The engine waits; the pack delivers and collects.** A tool call lasts seconds and a person takes minutes to
  days, so the wait is the graph's suspension and never a call the pack holds open. The ask row stays routeless and
  the approval block unchanged; `person.ask` sends the wait out and the reply endpoint forwards the decision in.
- **The tool sends an event and knows no channel.** `person.ask` sends one message of `kind` `approval`, `question`
  or `advice` to every route of `ask.channels`. A channel is a route: what it does with the event - show it in a
  browser, post it to a chat, send a mail, publish it to a topic - and how it buffers while the person is away are
  its own. A channel that fails is logged by type and never fails the hold. Which channels carry the message is the
  installation's configuration, certified with the deployment, as ADR-0036 rules for a tool's sandbox.
- **The ticket is signed, opaque and stateless.** It holds the graph, the correlation id, the turn, the kind and the
  expiry under an HMAC of the pack's key - no question text, no business data and no person - so the main flow keeps
  no store and a link carries nothing personal. A ticket is accepted as often as it is presented: single use is the
  engine's at-most-once resume, and a second presentation is answered `nothing waiting`.
- **One reply path, and the link opens while only a submit resumes.** Every channel delivers the same link, and
  every answer arrives at the same reply endpoint. A GET shows the wait and never resumes, because chat clients, mail
  scanners and link unfurlers fetch URLs. The submit maps the ticket's graph to the engine's entry through the
  allowlist `ask.graphs`, never to an address a message told it; an expired ticket is a 410 without a call to the
  engine.
- **A reply never starts a fresh run.** A resume is an ordinary request on the graph's entry, so the reference
  graphs' resume node gates on the request's shape and answers a decision that finds nothing waiting with a 410.
  Only a fresh approval notifies: a re-advice suspends again through the checkpoint alone, so a page view never posts
  to a channel a second time.
- **The main flow records; the channels only deliver.** Every question and advice passes `person.ask` and every
  answer passes the reply endpoint, so the record is written at those two points and never by a channel: it holds
  what every channel delivered, for an AI node and for a deterministic node alike. The recorder is a private function
  of the main flow's process; a write that fails or is late never fails a hold or a reply. The writes are
  order-independent, so the recorder may run several instances, and the first accepted decision stands. The store's
  contract is published with the extension - the schema and purge files, byte for byte the same in the two packs,
  and the interface a field implements on another database; PostgreSQL is the reference and a memory store is for
  tests.
- **Identity is the installation's: `none` in development, `oauth2` in production.** The packs carry no identity
  provider. Under `oauth2` a bearer access token is validated against the issuer's published keys, and a page signs
  the person in by Authorization Code with PKCE; a channel app presents its own bearer and names the person. Who
  decided, and when, is prefixed to each tool call's note and is kept with the decision in the question record. There
  is no mode that trusts a gateway's header.
- **The agent-question app is one channel among equals.** It is a standalone application on the pack framework for a
  device that is occasionally connected: its intake wakes the connected devices and writes nothing, and it reads the
  record - a replay from a device's last sequence, older pages, a stream of every change - beside the transcripts
  of ADR-0035. Its front end is one React application, maintained in the Node.js pack and deployed into both packs,
  served from the backend's own origin by the pack hosts' static content service: what waits for the person, the
  history, and the transcripts a case led to. It is useful with nobody answering through it, since a chat or a topic
  has no convenient browser of its history.
- **The hold path is the graph's, and none of it is engine code.** Notify, then the checkpoint, then the suspension;
  an acknowledgement after a decision and the outcome at the end, each as an advice with a handler of its own, so a
  pack that is down never fails a hold or a resumed run. The Playground's `order-assistant` and `plan-assistant` are
  the reference shapes.

**Alternatives.** (a) `person.ask` as a routed tool that the loop blocks on until the person answers: bounded by the
tool timeout, lost on a restart, and a second suspension beside `graph.suspend`. (b) The loop sends the event by
itself through an `llm.run` setting in both engines: deferred - the graph's checkpoint is that seam today. (c) The
link as the engine's own resume URL: fetched by link unfurlers, the engine exposed to the device, nobody recorded.
(d) An inbound path for each channel - a chat's buttons, a mailbox poller, a reply topic: the link makes them
unnecessary. (e) A store inside the main flow, so that its page renders without the engine: the main flow would
become one channel's buffer, and every channel is its own. (f) The record kept by the agent-question app, as in
review rounds 2 and 3: it held what one channel delivered and nothing of the others, so it moved to the main flow in
round 4. (g) A `proxy` identity mode that trusts a header set by a gateway: removed in round 4, since the field's
installations use three-legged SSO and OAuth 2.0 access tokens.

**Consequences.** The packs gain two extensions, `ask-person` and `agent-question`, and the Node.js pack the UI's
subproject; their hosts serve static content and gain a shutdown hook, on which the app ends its streams. The engines
gain no code in the loop: the Playground's two graphs with the hold path, a stand-in for `person.ask` in the test
scope, the page [Ask a Person](../guides/ask-a-person.md) and one Event-over-HTTP entry. An author wires the hold
path and names no channel; an installation configures its channels, its key, its allowlist and its issuer, and gets
one record of what was asked, advised and decided, by whom and with what outcome. The evidence: the live drives of
2026-11-19 through the Playground and both packs - negative controls, a pack that is down, the link in a bare
browser, a device online, a device off and reconnecting, a decision after expiry, two devices on one ticket
(`docs/test-reports/ask-a-person-live-drive.md`) - and of 2026-11-20 through both backends and an issuer
(`docs/test-reports/agent-question-ui-live-drive.md`); the release with 4.12.31; and the drive of both engines at
that release, whose record is the Rust repository's `docs/test-reports/release-4-12-31-live-drive.md`.
Declared, and no part of the decision: the chat, mail and topic channels of the spec's section 12 are not built,
a channel being a route that an installation writes; the reply page's own sign-in is built in both packs and was not
driven against an issuer; who decided reaches the transcript tables of ADR-0035 only through a refused call's note,
the loop carrying a decision into the turn's facts being not built, while the question record holds the decision in
every case; `graph.suspend` takes its `ttl` as written, so a re-advice renews the wait, and keeping the record's
first expiry across a re-suspend is an engine refinement that is not built; and the relaxation of the transcript
writer's single instance, designed in the spec's section 21.2, is not built.

Superseded on 2026-12-25 by ADR-0043, after the live drive of the protocol that replaces this design. The extensions
that this entry describes - the packs' `ask-person`, `agent-question` and `agent-question-ui` - stay in the language
packs until their retirement, which follows the drive of the protocol's Inbox page.

---

## ADR-0030 — The mini-scheduler's active environment: one site of an active-active deployment runs the jobs, decided by a data store read at every scheduled point {#adr-0030}
**Status:** Superseded by [ADR-0037](ADR.md#adr-0037) (2026-11-20: the active environment stands there unchanged; the leader election that this entry's context and decision name as a mechanism was retired) · **Date:** 2026-10-09 · **Serves:** vision-mercury-composable · **Formalizes:** scheduler-active-environment-store
<!-- id: adr-0030 | status: superseded | superseded-by: adr-0037 -->

**Abstract.** A scheduler deployed in two sites, Production and DR, active-active, fires its jobs in one of them. The application
property `scheduler.environment` names the instance's own environment (default `prod`); the **active environment** - the one whose
scheduler runs the jobs - lives in a data store the application provides through the function named by `scheduler.environment.store`
(default route `v1.environment.store`), read at every scheduled point before a job runs. An instance whose environment is the active
one is active; any other stands by: a scheduled job is skipped with one log line, and an operator's manual run is still honoured. The
operations team moves the active environment around a maintenance window through the application's REST endpoint, which writes the
store, so one call moves every instance of every site and a pod restart changes nothing. Proposed as RFC-0008 in [`RFC.md`](RFC.md)
from Eric's problem statement of 2026-10-09, delivered the same day in PR #539 (squash `74212b1e`) and accepted on 2026-10-09.

**Context.** A field installation runs the scheduler in Production and DR active-active. The DR scheduler fires the same jobs, whose
flows publish to the DR Kafka cluster, and the DR applications - which must stay idle while Production is up - consume them:
unintended side effects in an event-driven design where only the Production cluster is meant to carry traffic. The module's two
existing mechanisms are single-site: `leader.election` picks one instance inside a service mesh, and the state resolver dedupes job
runs inside one state store. Neither spans two sites with two Kafka clusters, so the decision needs a notion the sites share.

**Decision.**

- **A declared environment, one property.** `scheduler.environment` names this instance's environment, one word of letters, digits,
  hyphens and underscores (`${ENV_NAME:prod}` in a deployment), compared case-insensitively with the active environment.
  (Amended 2026-10-23: the key is `scheduler.environment.name`, so `scheduler.environment` is the parent of both settings. A
  key cannot be both a value and a parent, and the name was lost beside `scheduler.environment.store`. The old key is still
  read when it stands alone.) The property is not `app.env`, which already selects the Playground's dev mode (`@OptionalService("app.env=dev")`): a Layer 3
  application that also schedules jobs must be able to be in dev mode and count as Production at once.
- **The store is the source of truth, and there is no second origin.** The active environment is read from the store at every
  scheduled point, before a job runs; a first draft's `scheduler.active.environment` property was dropped at review (Eric,
  2026-10-09), because a startup value beside a store is a question the operator has to answer. Until an operator sets a value the
  active environment is `prod`, so an unconfigured installation runs as before; the last value read is kept only as the fallback for
  a store that fails to answer, and the failure is logged. When no store function is registered, the value lives in memory only and
  the scheduler warns at startup.
- **The store contract is two messages.** Header `type=get` answers the persisted name as text, empty when none was set yet; header
  `type=set` with `environment` and `operator` persists the name and answers `true`. The application implements it against its own
  database or distributed cache; the scheduler example's file-backed `EnvironmentStore` is the template, in the shape of its sample
  `StateResolver`. `scheduler.environment.store` names another route.
- **Standby skips at execution, not at scheduling.** Quartz keeps firing; the job executor reads the store, compares, and either
  runs the job's normal path (leader election or the state resolver, then the job) or skips it with one log line (`Standby: job
  demo-task skipped - the active environment is prod, this instance is DR`). A switch takes effect at the next trigger with no
  restart, and the trace shows the skipped firing.
- **An operator's manual run is honoured on a standby instance,** because it is explicit; the log says it ran on a standby instance.
- **The switch is the application's REST endpoint.** The module exposes `ActiveEnvironment` (status, refresh, activate); the
  application wires the endpoint through rest.yaml, as the example does with `GET`/`POST /api/scheduler/environment` and the body
  `{"active": "DR", "operator": "..."}`. Activate persists first, then updates memory, and refuses a malformed name.

**Alternatives.** (b) *Pause the Quartz scheduler on standby:* no trigger log, and a resume races the first firings. (c) *Reuse
`app.env`:* collides with dev mode. (d) *Keep the value in memory per instance:* the dashboard's one call reaches one instance behind
a load balancer, and a pod restart resets it; rejected by Eric. (e) *Extend the state resolver's contract with the environment:*
changes a contract the field has implemented for job state; a separate function keeps the two concerns apart. (f) *A startup property
beside the store:* two origins; dropped at review.

**Consequences.** The module is committed to the property, the store contract and its default route, skip-at-execution and the
honoured manual run; pinned by the claim `scheduler-active-environment-standby`. A scheduler that sets no environment runs as
before. Every scheduled point now costs one request to the store, bounded by a five-second timeout with the last value as fallback;
an application that wants the switch to survive restarts must implement the store, and one that registers none runs the module as
it always did, with a warning. The Rust port has no scheduler, and the language packs are not involved. Deferred: a built-in store
over the framework's own key-value extensions, and a per-job override of the environment rule.

---

## ADR-0025 — Exact decimal arithmetic is a `DECIMAL:` statement in `graph.math`, with canonical strings at rest {#adr-0025}
**Status:** Superseded by [ADR-0034](ADR.md#adr-0034) (2026-11-17: the "no application default" clause; the statement, the exact arithmetic, the canonical strings and the comparison rule stand there unchanged) · **Date:** 2026-09-30 · **Serves:** vision-mercury-composable · **Formalizes:** decimal-statement-exact-arithmetic
<!-- id: adr-0025 | status: superseded | superseded-by: adr-0034 -->

**Abstract.** `graph.math` gains a `DECIMAL: var -> expression` statement, the high-precision
`COMPUTE:`. It evaluates with exact decimal arithmetic (`BigDecimal` in flight) and stores the
result at `{node}.result.{var}` as a **canonical decimal string**: plain notation, the computed
scale kept, a zero of any scale written `"0"`. Rounding is always explicit —
`round(x, scale, mode)` with one of seven named modes; `/` is exact when it terminates and
otherwise uses a fixed 34-digit HALF_EVEN context; operations that cannot be exact (`sqrt`, `log`,
trigonometry, `random()`, `PI`, `E`) are refused by name at run time. `COMPUTE:` keeps its
meaning. There is no graph-level mode, no application default and no `CompileGraph` check:
exactness is declared statement by statement, the way `CONDITION:` declares a boolean. Shipped in
PR #471 (Java `graph.math`); the `f:decimal*` plugins and the Rust twin follow against the same
shared conformance vectors. Proposed and revised as RFC-0001 in [`RFC.md`](RFC.md).

**Context.** Knowledge graphs are a natural home for financial rules, where money and rate math
must be exact and reproducible across runs and engines. Every numeric path was an IEEE double or
a `long` (`0.1 + 0.2` gave `0.30000000000000004`; `f:div(7, 2)` gave `3`). The earlier ruling
(2026-09-25) was that exact-decimal money belongs in a `graph.task` function and `BigDecimal`
stays out of the dialect. That keeps the math package minimal but hides the formulas in code,
while the point of a knowledge graph is that the product owner reads and certifies the rules on
the graph. This decision reopens that ruling deliberately and **supersedes its decimal half**;
its other rulings (typed, finite `COMPUTE`; booleans never numbers) stand.

**Decision.** Three findings from reading the code fixed the shape. (1) `graph.math` renders each
`{selector}` into the statement text before parsing it, so the evaluator sees literals and never
a Java type — the read rule lives in the evaluator. (2) The state machine does not keep Java
types across `graph.suspend`, `graph.resume` or any event hop (a `BigDecimal` comes back a string,
a small `Long` an `Integer`), so a decimal is stored as its canonical string and is the same
before and after. (3) A graph-level mode would carry the result type and a place to declare
exactness, which a statement-level tag does with nothing to configure and nothing to mix.
Consequent rules:

- **Numeric strings compare as numbers** in `== != < <= > >=` everywhere (`COMPUTE:`, `IF`,
  `CONDITION`, `DECIMAL:`), exactly: `'200' == 200`; two distinct 20-digit ids never collapse into
  equal numbers. A READ item: a graph that compared numeric-looking strings as text changes.
- **A `Double` operand is accepted** through the shortest decimal text it prints as, at its
  minimal scale. This is lenient by decision and **declared in the guide, not enforced**: a double
  already computed in floating point is only as exact as that computation, so sending money as
  strings is a conscious choice, and `f:validate` asserts it.
- **Parity is enforced by shared test vectors** (151 in the first delivery) run in every
  executing engine, beside the drift-tested claims registry.
- **`BigDecimal` is never added to `COMPUTE:`'s value model**, and never travels as a JSON or
  MsgPack number.

**Alternatives.** (a) the `DECIMAL:` statement — chosen. (b) Replace double with decimal
everywhere: changes every result's type and rendering. (c) A decimal function library for
`graph.task` — the prior ruling: no engine change, but formulas become opaque code and each
adopter reinvents rounding and serialization. (d) Fixed-point integer minor units: awkward for
rates, percentages and mixed currency scales, and division still needs a rounding policy.
(e) A graph-level `numeric: decimal` mode: zero compatibility risk, but more to configure and a
mixed-mode limit between graphs that `CompileGraph` cannot see. (f) Type-directed arithmetic with
nothing declared: a graph passing numeric strings into arithmetic would flip from a number to a
string result.

**Consequences.** Every executing engine is committed to one written decimal specification
(statement, result scales, division context, rounding modes, canonical string form, strings at
rest, comparison rule) and to the shared vector file maintained in lock-step. The math package is
no longer minimal in the sense of the 2026-09-25 ruling; money that needs exact decimal
arithmetic or a stated rounding mode now belongs in a `DECIMAL:` statement, and a `graph.task`
function remains for what a statement cannot express. The dialect `round` was aligned to half up,
away from zero, the same as `f:round` (PR #472), closing the side finding. Open follow-ups: the
`f:decimal*` plugin family, the Rust twin (an arbitrary-precision crate; `bigdecimal` is the
candidate). The `mercury-python` and `mercury-nodejs` language packs need no engine change: they serve functions to a Java or Rust application over Event-over-HTTP and never evaluate a statement or a plugin.

---

## ADR-0024 — The elastic queue spills to a dependency-free file FIFO, and that choice sets the dispatch model {#adr-0024}
**Status:** Superseded by [ADR-0041](ADR.md#adr-0041) (2026-12-10: the file FIFO as the only spill store and dispatch off the event loop on a virtual thread per route stand there unchanged; the bounded mailbox, whose consumer waited on the event loop when it was full, is replaced by a hand-off that never waits) · **Date:** 2026-09-16 · **Serves:** vision-mercury-composable · **Formalizes:** elastic-queue-file-store
<!-- id: adr-0024 | status: superseded | superseded-by: adr-0041 -->

**Abstract.** Every route's back-pressure overflow buffer (`ElasticQueue`) holds the
first 20 events in memory and spills the overflow to a **per-route sequence of
append-only segment files** under the temp directory (`FileElasticStore`), with a segment
deleted as soon as it is fully read. The spill tier is transient — nothing survives a
restart — and carries no third-party dependency. The Berkeley DB JE store that preceded
it, and the `elastic.queue.store` switch that selected between them, are **retired**
(v4.12.10); so are the `deferred.commit.log` property and the `elastic.queue.cleanup`
reserved route, which existed only to serve it. `ElasticStore` remains as the interface
seam, now with a single implementation.

The second half of this decision is the consequence that makes it architectural rather
than an implementation detail: **because the file store's blocking I/O parks a virtual
thread instead of pinning its carrier, every route dispatches off the event loop on its
own virtual thread.** The Vert.x consumer enqueues to a bounded per-route mailbox and a
per-route virtual thread runs the state machine and the spill I/O. There is one dispatch
mode; the store and the dispatch model are not independently configurable.

**Rationale.** Berkeley DB worked and, on a *single isolated route*, benchmarked
competitively — faster on some scenarios. That is precisely why the decision needed
evidence beyond a microbenchmark. In a real multi-route service sharing one Vert.x event
loop, a carrier-pinning store forces spill I/O to run **inline on that shared loop**, so a
burst on one route inflates the tail latency of unrelated latency-sensitive routes. The
measured comparison (retained at `benchmark/benchmark-reporter/analysis/`) showed +56%
throughput, a ~47× better write p99.9, and stalls over 20 ms falling from 90 to 3 — but
the decisive result was the mixed-workload probe, which isolates exactly the property a
single-workload benchmark cannot reveal.

Alternatives considered. *Keep both stores permanently* — rejected: two spill
implementations, two dispatch modes, and a configuration combination
(virtual threads + a pinning store) that had to be made unreachable by construction, all
to preserve a fallback the field never needed. *Keep the switch but default to `file`* —
this was in fact the transitional state, carried deliberately through one field-canary
period so installations could flip back with one property; it ended when no installation
reported an ElasticQueue issue on the file store. *Make durability an option* — rejected
as a category error: the buffer exists to absorb a slow consumer within one process
lifetime, and a durable spill tier would imply replay semantics the event system does not
offer.

Consequences. platform-core sheds its `com.sleepycat:je` dependency, narrowing the
dependency surface that field security scanning must clear. `ServiceQueue` loses its
dual-mode branch. An application that still sets `elastic.queue.store` is unaffected in
behaviour — the property is simply no longer read — because the value it would have
selected is what now runs unconditionally. The remaining tunables are
`elastic.queue.segment.size.bytes` and `elastic.queue.dispatch.mailbox.size`; the one
measured blemish of the file store, a rare OS dirty-page-flush outlier, is removed by
pointing the temp directory at tmpfs.
