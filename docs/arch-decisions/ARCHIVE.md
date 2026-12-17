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
