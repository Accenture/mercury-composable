# Agent Instructions — mercury-composable

## What This Project Is

Mercury Composable is a Java framework for building composable, event-driven
applications from **self-contained functions wired by YAML-configured event
flows**. Functions have no direct knowledge of each other — all coupling is
through named routes and event envelopes, so orchestration is configuration,
not code. Uses Java 21 virtual threads throughout, making sequential synchronous
RPC perform on par with reactive code. An official Rust port exists (github.com/Accenture/mercury).
The Python and Node.js repos (github.com/Accenture/mercury-python, mercury-nodejs) are **language
packs**, not engine ports: lightweight Event-over-HTTP function hosts (plus the LLM helper app) that
carry the Java release number they last caught up to (4.12.33 as of 2026-12-24, level with both engines;
the current number is `memory/continuity.md` → `latest_release` — lag is catch-up, not divergence). The Rust
port catches up closely once Java has a new release; the packs catch up when functionality
crosses from the engine to them (telemetry, AI SDLC), so they may trail further (Eric, 2026-11-03). A port takes a Java
number only when it carries that release's content: a Java release whose work the port has no counterpart for (the
mini-scheduler) leaves the port's number where it is, never raised artificially (Eric, 2026-11-05). The old full
Node.js engine port they replaced is gone; the 2026-07-20 "do not point
readers to it" note is obsolete (corrected at the 2026-10-02 review).

**Type:** Multi-module framework / SDK (Maven reactor)
**Primary language:** Java 21 (one Kotlin example module)
**Coordinates:** `com.accenture.mercury:parent-mercury` (version: root `pom.xml` is the source of truth)
**Build:** Maven 3.9.7+ — `pom.xml` source of truth for the version
**Upstream:** github.com/Accenture/mercury-composable · docs: accenture.github.io/mercury-composable

> **"The field"** (in memory and session logs) = client production installations that
> consume Mercury releases through their own governed pipelines (Snyk/Sonar security and
> quality gates). Client specifics are deliberately kept out of this repository.

> High-level only. The precise dependency list and current versions live in
> `memory/continuity.md` → `## Stack & Tools` (the live source of truth).

## Repository Structure

Maven reactor; modules declared in the root `pom.xml`:

```
system/
  platform-core            ← core engine: event bus, function registry,
                             PostOffice RPC, virtual-thread integration (no Spring)
  event-script-engine      ← compiles & executes YAML event flows
  rest-spring-4            ← Spring Boot integration (REST adapter, autoconfig; Boot 3 lane retired 2026-08-27)
  mini-scheduler           ← scheduled task support
  minigraph-playground-engine ← MiniGraph engine + the Playground webapp (webapp/: ONE source for both
                             engines, `npm run release:all`; docs in webapp/docs/; its memory is this root's)
  minimalist-msgpack       ← zero-dependency MessagePack codec (reader/writer from the spec, no extension types);
                             platform-core's serialization foundation, in place of org.msgpack:msgpack-core
  minimalist-kafka         ← opt-in Kafka library: flow adapter (inbound) + notification (outbound)
  twin-kafka               ← a SECOND Kafka cluster on top of minimalist-kafka (dual-cluster bridge)
  ai-contract-provider     ← serves the version-matched AI documentation contract
extensions/                ← optional add-ons: reactive-postgres (R2DBC), opentelemetry-forwarder,
                             dynatrace-oneagent (live invocation observers, ADR-0032), redis-connection,
                             distributed-cache, sync-over-async, minigraph-state-redis (graph suspend/resume
                             store), minigraph-deploy-redis (the hot-deployed graph sets held in Redis,
                             RFC-0021), agent-loop (`llm.run`, ADR-0033), ask-person (`ask.person`, `ask.answer`,
                             `notify.person`: the engine side of the ask-a-person protocol, ADR-0043), simple-inbox (a
                             sample gateway of that protocol, an application: a question becomes a Markdown file of
                             `curl` commands), log-masking (the elective log filter, ADR-0040); api-playground
                             is a standalone app outside the reactor
connectors/                ← Kafka pub/sub adapters + presence/service monitoring
  core/{cloud-connector, service-monitor}
  adapters/kafka/{kafka-connector, kafka-presence}
helpers/                   ← standalone dev servers, no Docker (kafka-standalone, redis-standalone,
                             mongodb-standalone, schema-registry-standalone) and the graph-packager tool
examples/                  ← reference apps; composable-example is the primary demo
  (lambda, rest-spring-4, composable, kotlin, scheduler, minigraph, kafka-demo, sync-over-async-demo,
  distributed-cache-example, twin-kafka-demo)
templates/                 ← copy-out starter projects for the three layers, Maven or Gradle
  (starter-function, starter-flow, starter-graph — reactor-built, standalone poms)
benchmark/benchmark-reporter ← self-contained perf harness (benchmark-client retired 4.6.2)
lab/                       ← dev-machine labs, each with its own aggregator pom, OUTSIDE the root reactor
                             (lab/dynatrace-oneagent; see conv-lab-outside-root-reactor)
docs/ (guides/, arch-decisions/)  ← docs (mkdocs `docs_dir: docs`);
                                  arch-decisions/ADR.md = the ADR ledger (holds durable design rationale)
draft-design-specs/        ← committed working design specs (public since 2026-08)
```

> `system/rest-spring-3/` and `examples/rest-spring-3-example/` hold retired placeholder
> poms only (Snyk project continuity after the Boot 3 retirement — ADR-0017, PR #305);
> they are intentionally absent from the reactor.

## Core Abstractions

- **Functions** — plain Java classes annotated `@PreLoad(route="...", instances=N)`
  implementing either `LambdaFunction` (untyped, takes `EventEnvelope`) or
  `TypedLambdaFunction<I, O>` (typed; key-by-key data mapping requires Map or PoJo — a List cannot be
  the key-by-key mapping contract; the `*` whole-body passthrough in Event Script bypasses key-by-key
  mapping and, with `@PreLoad(inputPojoClass=…)`, enables `List<PoJo>` at the function boundary;
  Layer 1 also uses `inputPojoClass` to ingest external JSON-list payloads directly). Registered by route name in the `Platform` registry
  and addressed exclusively by that string.
- **EventEnvelope** — immutable message container between functions. Headers are
  `Map<String,String>`; body is MsgPack-serialized.
- **PostOffice** — inter-function async RPC API. Virtual threads make calls appear
  synchronous without blocking a kernel thread.
- **Event Flows (Event Script)** — YAML files defining task sequences declaratively;
  they replace orchestration code. The *only* link between a flow and a function is
  the route-name string.
- **flows.yaml** — manifest of active flow files. **rest.yaml** — maps HTTP endpoints
  to flows (method, path, flow id, CORS, timeouts).
- **State Machine** (`model` in flows) — per-transaction key-value store holding
  intermediate results across stateless functions.

## Conventions Observed

- **Adding a capability** (the standard pattern): (1) write a function implementing
  `TypedLambdaFunction<I,O>` with `@PreLoad`; (2) create a flow YAML in
  `src/main/resources/flows/`; (3) register it in `flows.yaml`; (4) add a `rest.yaml`
  mapping if HTTP-facing. See `examples/composable-example` for a complete reference
  (profile CRUD with encryption, exception flows, end-to-end tests in `FlowTest.java`).
- **Apps** implement `EntryPoint`, annotated `@MainApplication`; launcher calls
  `AutoStart.main(args)`. Config via `application.properties`, `rest.yaml`,
  `flows.yaml` in `src/main/resources/`.
- **Serialization gotchas:**
  - MsgPack downcasts small `Long` → `Integer` on the wire; use a PoJo to enforce a
    specific numeric type.
  - Customized Gson treats Integers in Maps as `Long`; use `util.str2int` /
    `util.str2long` (`Utility` class) for safe numeric conversion.
  - Map keys must be strings; integer keys are auto-converted.
- Functions can also return `Mono<T>` / `Flux<T>` for reactive pipelines.

## Build & Test Commands

```bash
mvn clean install                                   # full build (all modules)
mvn clean install -f system/platform-core/pom.xml   # build/install a single module
mvn test                                            # all tests
mvn test -f examples/composable-example/pom.xml     # tests in one module
mvn test -Dtest=FlowTest -f examples/composable-example/pom.xml          # single class
mvn test -Dtest=FlowTest#endToEndFlowTest -f examples/composable-example/pom.xml  # single method
mvn clean install -DskipTests                       # skip tests
# Run the example app (use the built artifact's actual version):
cd examples/composable-example && java -jar target/composable-example-<version>.jar
# Run the MiniGraph playground (port 8085; graphs deploy at POST /api/graph/{graph-id}):
cd examples/minigraph-playground && java -jar target/minigraph-playground-<version>.jar
```

**Requirements:** Java 21+ (the build targets 21 *deliberately, for wider compatibility* —
Eric, 2026-09-02; **recommended JDK/JRE: Java 25, current LTS**, which fully supports the
Java 21 virtual-thread technology), Maven 3.9.7+ (`.java-version` pins the local JDK).

## Core Rules

1. Never modify files outside the project scope without asking; don't reformat
   files unnecessarily.
2. Functions stay decoupled — no direct references between them. Couple only via
   route names and `EventEnvelope`.
3. When adding HTTP-facing behavior, wire it through `rest.yaml` → flow → function,
   not ad-hoc controllers.
4. Respect the serialization gotchas above when choosing types.
5. Record significant decisions in the session log and `continuity.md`.
6. **Compartmentalize downstream secrets (standing instruction, Eric, 2026-09-30).** This
   repository and its siblings — `mercury`, `mercury-composable`, `mercury-python`,
   `mercury-nodejs`, `mercury-go` — are open source. Nothing that identifies a downstream
   adopter may enter them: **customer or company names and brands, project and repository
   names, people's names, and other project-identifiable data** (pilot lengths and dates,
   internal RFC/ticket ids, business-domain specifics, hostnames, cloud accounts). This
   covers code, tests, docs, commit messages, PR text, and above all `memory/` — session
   logs, `continuity.md`, `open-threads/`, archives, and ADR/RFC entries. A downstream
   brand name is never recorded in session memory or in any open thread.
   - **Refer to it generically:** "a downstream adopter", "the field" (already defined in
     `## What This Project Is`), "a field installation". Describe the *technical* need, not
     whose need it was or what business it serves; generalize a domain-specific example
     (e.g. "financial contracts", not the adopter's industry niche).
   - **Input documents from a downstream project** (feature requests, design drafts) may name
     their origin. Read them, but scrub before anything is copied into this repo: names,
     "prepared in <their repo>", their internal RFC numbers, adopter-specific use cases.
     Cite them in memory only as "a downstream design draft" — never by path or repo name.
   - **Scan before committing or opening a PR:** `git diff` (and staged memory) for any
     identifier from the source material. If something leaks, stop and tell Eric before
     pushing; history on `main` is append-only, so a leak cannot be quietly undone.
   - **The field's infrastructure cost and setup issues are out of scope too (Eric, 2026-10-16):** an API credit balance,
     cloud account setup, expired credentials, model access gating and similar matters are outside this open-source
     project's control and are escalated to the field admin. They are never logged here, in memory or in docs; a record
     says what the project did and learned, not what the field's infrastructure did.
   - Applies to every agent and every session, including lightweight logs.

## Session Working Conventions

*(Adopted 2026-08-21 from the fresh-agent onboarding assessment — ratified by Eric.)*

- **Terse close records.** When marking a continuity Open Thread `[x]`, keep the record to
  3–6 lines: outcome, PR/commit refs, one durable lesson, and the `origin:` log pointer.
  The full ship narrative belongs in the origin session log — never duplicate it into
  `continuity.md` (that duplication is what bloated continuity to 972 lines / 64%
  closed-thread narrative).
- **Ready-to-work checkpoint.** When starting substantive implementation work (not trivial
  Q&A), emit a compact readiness summary before changing code so the human can confirm the
  task was understood:

  ```text
  Task: <module> — <intended change>
  Governing invariant/ADR: <id or none>
  Validation: <smallest targeted test command>
  Human decision needed: none | <description>
  ```

- **Guide-first lookup rule.** For "how do I configure X" or "how does Y work" questions,
  start with the AI contract provider guide (`minimalist-kafka.md`, `event-script/ai-agent-guide.md`,
  etc.) reachable from `llms.txt` or the `mercury-platform` skill. Fall back to source code only when
  the guide is silent on the specific behavior or you need to verify a subtle invariant (exact constant
  name, thread-safety contract, test-proven edge case). Guide-first saves 3–5× the tokens vs. discovery
  + source reads. When source *was* needed to fill a genuine gap, note it in the session log under
  `## Doc Gaps` (format: question, guide page, missing detail) so it can be closed in a follow-up PR.

## Testing

- JUnit via Maven Surefire. The richest end-to-end reference is
  `examples/composable-example` (`FlowTest`).
- Run a single method with `-Dtest=Class#method -f <module>/pom.xml`.

## CI / CD

- GitHub Actions under `.github/workflows/`. Additional automation dirs present:
  `.github/java-upgrade/`, `.github/modernize/`.
- Docs site built with mkdocs (`mkdocs.yml`).
