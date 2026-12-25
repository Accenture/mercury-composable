# Vision — mercury-composable

> Confirmed by maintainer (Eric Law) on 2026-06-20; re-confirmed 2026-07-27 (invariant
> re-verification walkthrough), 2026-09-16, 2026-09-25 (the first walk of the two-track text), 2026-10-09 and
> 2026-10-22 (the Type line refreshed: ports catch up, not lock-step); the Type line refined 2026-11-03 (Eric: how
> closely each port catches up); re-confirmed 2026-11-13, Track 2's status refreshed (the agent loop shipped); Track 2's status refreshed again
> 2026-11-14 (Eric: the loop driven live end to end through both language packs and RFC-0011 promoted to ADR-0033) and
> 2026-11-17 (Eric: the MCP bindings shipped and released, sprint 4 the design sprint) and 2026-11-25 (the review: hot
> deployment of graph sets decided, ADR-0038, after its live drive on both engines). **Re-confirmed 2026-11-25 by Eric at
> the invariant walk (the 20 core facts and this text, against `main` at `4a64278fa`); Track 2's state moved from design
> phase to foundation delivered, with growth - additional tools - as the work ahead, and the next sprint revisits the
> documentation because the two tracks are converging.** Track 2's status refreshed 2026-12-06 (the maintainer: ask a
> person promoted, RFC-0014 to ADR-0039) and 2026-12-25 (the maintainer: the ask-a-person protocol promoted, RFC-0022 to
> ADR-0043, which supersedes ADR-0039). **EVOLVED 2026-09-17 (Eric): the two tracks made explicit** — the
> graph as application (deterministic) and the graph as AI SDLC (governed AI processing for
> ambiguity). North star for the VBDI loop;
> tier `core`, re-confirmed on the invariant-verification cadence. The Blueprint
> (gap from Current State to here) lives as `(blueprint)` Open Threads in continuity.md.
>
> <!-- id: vision-mercury-composable | created: 2026-06-20 | last_used: 2026-06-24 | uses: 18 | tier: core -->

## Elevator statement

Mercury Composable lets people and AI **co-design an Active Knowledge Graph** — business intent,
enterprise knowledge, and system behavior captured in one executable model — and then run it. The
graph serves two tracks from one foundation: it **is the application** for backend services, and it
**is the SDLC** for autonomous and human-in-the-loop AI processing. Changing what a system *does*
means refining the model, certifying it with product owners, and deploying the updated model to the
live environment, rather than rewriting and redeploying code.

## The two tracks

One foundation, two ends. **The tracks echo each other by design** — same co-design practice, same
certification gate, same promotion lifecycle. What separates them is the nature of the problem:
**Track 1 is deterministic** — rules, business logic, outcome. **Track 2 is governed AI processing
that tackles ambiguity a deterministic program cannot handle.** Both are co-designed by AI with
human inputs; that collaboration is the shared foundation, and it is delivered.

| | **Track 1 — knowledge graph as application** | **Track 2 — knowledge graph as AI SDLC** |
|---|---|---|
| The graph **is** | the application | the SDLC |
| Nature of the work | deterministic — rules, business logic, outcome | ambiguous — judgment a deterministic program cannot express |
| Authoring | AI co-designs the graph with human inputs | AI co-designs the graph with human inputs |
| Execution | Layer 3 **leverages** Event Script (layer 2) and Platform Core (layer 1) | Layer 3 **is the foundation**; **AI is also the runtime for certain nodes** |
| AI at runtime | no — a design-time collaborator only | **yes** — AI-bearing nodes reach an agent through gateways, MCP servers or other tools |
| After promotion | authoring UI disabled; the graph runs on the Mercury stack | authoring UI disabled; the graph runs, and its AI nodes call out |
| State | **delivered** — production quality, measured in field installations | **foundation delivered (Eric, 2026-11-25, at the invariant walk) — beyond the design phase; what remains is growth: additional tools in future iterations** — the agent loop `llm.run` (ADR-0033) shipped in both engines (Java 4.12.29, Rust 4.12.30) and driven live end to end through both language packs on 2026-11-14 (`docs/test-reports/agent-loop-live-drive.md`); the MCP bindings shipped in both packs (2026-11-14) and released in their 4.12.30 (2026-11-16); the trace lineage is continuous from the engine into both packs; sprint 4 built, driven live and accepted: the transcript audit store (ADR-0035, 2026-11-17) and the essential tools for agent loops, built into the packs or bound from existing MCP servers by recipe (ADR-0036, 2026-11-18); a person in the loop - an agent loop's wait carried to a person and the decision brought back, with the question record in the audit log and the React UI - built in both packs and driven live (RFC-0014, 2026-11-19 to 2026-11-20; accepted as ADR-0039 on 2026-12-06), then redesigned as a protocol in which the engine asks over a topic and is resumed through a signed link while gateways deliver, collect and record - built in both engines and both packs, driven live and accepted as ADR-0043 on 2026-12-25, which supersedes ADR-0039; the promotion of an AI graph through the governance lifecycle is queued next; the engine side of that promotion - a certified set deployed to a running engine without a restart, registered on every instance on demand through its own record and removed by name - built in both engines, driven live on one folder and decided (RFC-0017 → ADR-0038, 2026-11-25); prerequisites proven (progressive rendering of token batches) |

The asymmetry is the whole of it: Track 1 delegates execution *down* the three layers; Track 2
stands on layer 3 and delegates *out* to an agent for the nodes that carry AI skills. Everything
else is shared, which is why Track 2 inherits a solved problem — authoring — and is left with a
governance one.

Today each AI use case (application code conversion, bug fixing, operations management) is
custom-built as a bespoke agent loop. Track 2 is how those become one governed, reusable practice
instead of many one-offs.

## Current-state context  *(inferred from memory + code — confirm or replace)*

A mature, multi-module Java framework realizing a three-layer ascent, each layer building on
the one below:

- **Event-driven — Platform Core.** Fully decoupled functions communicating only by
  route-name + `EventEnvelope` over an Eclipse Vert.x event bus; Java 21 virtual threads make
  synchronous RPC perform like reactive. Lineage: Scala / Akka actor model. (no Spring in core)
- **Composable — Event Script.** A YAML DSL (introduced in v4) choreographing immutable
  functions; orchestration is ~50% config / 50% code.
- **Semantic — Active Knowledge Graph (MiniGraph).** Graph models that *execute* behavior via
  skills embedded on nodes during traversal — zero imperative code for the common case.
  Realized today: the `graph.executor` engine, 10 built-in skills (`graph.math`,
  `graph.data.mapper`, `graph.js`, `graph.api.fetcher`, `graph.task`, `graph.extension`,
  `graph.suspend`, `graph.resume`, `graph.island`, `graph.join` — incl. workflow suspension
  with pluggable external state stores), gated REST execution at `/api/graph/{graph-id}`
  (CompileGraph manifest = the deployment quality gate), a React/Vite Playground UI, and a
  WebSocket session model.
- **Collaboration — AI companion (MATURE, 2026-09).** Human–AI collaboration for graph
  prototyping and productization is production quality, with measured success in field
  installations. It runs in **dev mode** by design: the Playground is where a human and an AI
  co-design a graph, and after promotion the authoring UI is disabled — what promotes is the
  *graph*, not the authoring surface. The live-Gemini progressive-rendering drive settled the
  pluggable-backend question. This is the foundation **both** tracks stand on.

**Type:** Multi-module Java 21 framework / SDK (Maven reactor, `com.accenture.mercury`,
version per `continuity.md` → `latest_release`; Java is the reference implementation: the official Rust port
catches up closely once Java has a new release, and the python/node.js language packs catch up when functionality
crosses from the engine to the packs (telemetry, AI SDLC), carrying the Java release number they last caught up to,
which may trail Java further than Rust's).

## What it should become  *(TARGET)*

**AI-assisted Semantic Application Development** — a software-engineering paradigm where
business intent, enterprise knowledge, and system behavior are captured as an Active Knowledge
Graph and continuously refined through collaboration between business users, architects,
developers, and AI companions.

*Scope: the **whole framework** serves this paradigm; the **Active Knowledge Graph is the
user-facing surface** — what business users and architects work in — with Event Script and
Platform Core as the foundation beneath it.* Concretely:

- **Track 1 — the Active Knowledge Graph is the application.** The zero-code default for common
  backend services, APIs and decision logic, where the work is deterministic; Event Script and
  (rarely) custom skills handle the demanding cases without breaking decoupling.
- **Track 2 — the Active Knowledge Graph is the SDLC.** Each AI use case is expressed as a graph
  co-designed by human and AI, rather than custom-built as a bespoke agent loop. Some nodes carry
  AI skills, so in production those nodes reach an AI agent through gateways, MCP servers or other
  tools — governed processing for the ambiguity a deterministic program cannot handle. Authoring is
  inherited from Track 1; **governance of AI-bearing execution is the open problem.**
- **Human–AI collaboration is first-class — and is the foundation both tracks stand on.**
  Delivered for graph prototyping and productization; the open work is extending the same
  co-design practice to AI-SDLC graphs.
- **One model unifies intent + knowledge + execution** — business rules, data contracts, and
  behavior live together, inspectable and explainable, not scattered across code, config, and
  tribal knowledge.
- **Enterprise lifecycle & governance** — graph models move through dry-run → certify → stage →
  approve → production and deploy as standard API endpoints / event listeners.

## For whom

- **Business users** — express intent and validate behavior without writing code.
- **Architects** — model knowledge, data contracts, and decision flows; certify and govern.
- **Developers** — build skills, Event Script flows, and platform-core functions for the
  demanding edges; own extensibility.
- **AI companions** — two roles, one per track. At **design time** (both tracks) they collaborate
  as drafting / refinement partners across all three human roles. At **run time** (Track 2 only)
  an AI is a **participant in execution**: the agent behind an AI-bearing node, reached through a
  gateway or MCP server.
- *(plus the existing audience: Java teams building decoupled, event-driven backends.)*

## Success criteria  *(how we'd know it's realized)*

- A common backend service (fetch → decide → transform → respond) is built and run
  **end-to-end with zero imperative code** — graph + config only — and dry-run-validated.
- A **non-developer**, working with an AI companion, can turn stated intent into a running,
  governed graph model.
- Execution is **inspectable and explainable** — any run's traversal path and intermediate
  state can be examined.
- The three layers **compose cleanly**: graph → Event Script → platform-core function, with no
  direct coupling.
- Graph models **promote through the governance lifecycle** to production as standard endpoints.
- **(Track 2)** An AI use case that would today be a bespoke agent loop — a code conversion, a
  bug-fix triage, an operational runbook — is expressed as a graph, co-designed with an AI,
  certified by a product owner, and promoted; its AI-bearing nodes reach their agent through a
  gateway or MCP server rather than through code written for that one use case.

## Non-goals  *(what it must never become)*

- **Not** a general-purpose graph database / OLAP analytics engine — the graph drives
  *execution and decisioning*, not storage-scale querying.
- **Never** couples functions directly — coupling stays route-name + `EventEnvelope` only
  (architectural invariant).
- **Not** locked to one LLM vendor — the AI companion is pluggable.
- **Not** a "no code ever" dogma — zero-code is the default, not a hard limit; Event Script +
  custom skills remain the escape hatch.
- **Not** a heavyweight runtime — stays lightweight; Spring is optional, never required by core.
- **Not** a claim of determinism for AI-bearing graphs (Track 2) — an AI node's output is not
  static. The graph governs *where* that variation is allowed, bounds it, and keeps the traversal
  inspectable. "Governed nondeterminism", never "deterministic AI".

## Mental model

> Humans and AI co-design one executable model, and what that model *is* depends on which track it
> serves: for deterministic work the **graph is the application**, executing down through Event
> Script and Platform Core; for ambiguous work the **graph is the SDLC**, with AI itself the runtime
> for the nodes that carry AI skills. Either way the runtime executes knowledge, and changing
> behavior means refining the model — not shipping code.
