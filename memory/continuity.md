# Continuity — mercury-composable

> Shared ground truth for project state across all agents and sessions.
> Update at the end of every session. Never delete — only archive (see `REVIEW.md`).
>
> Each fact carries a metadata footer in an HTML comment, maintained by the review
> ritual — invisible when rendered, read/written by agents:
> `<!-- id: <kebab-id> | created: YYYY-MM-DD | last_used: YYYY-MM-DD | uses: N | tier: active -->`
> (the id is a placeholder on purpose — before agent-memory v4.41.2 a literal id here was parsed as
> a live fact and inflated the review's fact count; see `conv-schema-example-not-a-fact`)
> See `.agent/schema.md` for the fields and `memory/decay-policy.md` for the windows.
> Condensed 2026-07-31 (line-bloat review advisory): shipped-item narrative compressed
> to essentials; full detail lives in each fact's `origin` session log.

---

## Project State

- **project:** mercury-composable
- **status:** active, mature framework (Maven reactor)
- **repo:** github.com/Accenture/mercury-composable (official — source of truth)
- **latest_release:** v4.12.30 (2026-11-05 23:41:17Z — lock-step with Rust 4.12.30: the Playground panel name from
  `playground.panel.name` (#617, [[playground-panel-name-meta]]), the AI companion broker - renamed from the Playground session
  broker, kept once in `templates/starter-graph`, with `POST /subscribe` - and the AI agent guide's recommended collaboration
  start (#618, [[conv-one-copy-of-shared-tooling]]), `websocket.idle.timeout` documented in seconds (#619); release PR #620
  squash `ea06d6bc` = tag; the GitHub release published, its notes the CHANGELOG section. **READ:** a note naming
  `scripts/playground-session-broker.mjs` names `scripts/ai-companion-broker.mjs`, run from `templates/starter-graph`; a
  `websocket.idle.timeout` written as minutes is multiplied by 60. Sweep 52 build files / 118 plus the lab's three literals.
  Readiness: `mvn -o clean install` 277 suites, 3007 tests, 0 failures. Rust 4.12.30 the same day (mercury #409 merge
  `852c2977` = tag, thirteen crates). The packs stay at 4.12.21. **Field result 2026-11-06: Sonar reported five new-code smells,
  one a Blocker, and the field's pipeline rejected the build; closed by #622 (squash `4b92dd2b`, [[conv-sonar-gate-heuristics]]),
  which Eric patches into the field's pipeline - no new release.** Origin 2026-11-05-234314.md.
  **Prior releases, one line each (the full record is each origin log and the CHANGELOG; the version source stays the root pom.xml):**
  v4.12.29 (2026-11-05, Java only: the scheduler's conditional claim keyed on `_origin` #612/#613/#615, the agent loop and
  RFC-0011 step 3 #605/#606/#609/#611, `TargetRoute` a record #614; #616 squash `39c90da8`; 3002 tests; origin 2026-11-05-065411) ·
  v4.12.28 (2026-11-03, Java only: the scheduler's `RetryRequest` and `_firing` #603, the LLM relay's folder #601; #604 squash
  `d28077b8`; FIELD-DEPLOYED; origin 2026-11-03-212127) · v4.12.27 (2026-10-30, the field's Snyk fix for 4.12.26 - Tomcat 11.0.27
  with Boot 4.1.2 #594 - a job's time zone #599, the `minimalist-kafka` round #597/#598; lock-step with Rust; #600 squash `2929ea31`;
  FIELD-DEPLOYED, CI, Snyk and Sonar passed; origin 2026-10-30-231959) · v4.12.26 (2026-10-26, JSONPath to RFC 9535 ADR-0031, live
  invocation observers ADR-0032, the date plugins, `reactive-postgres` batches; lock-step with Rust; #593 squash `50964467`; the
  field's Snyk FAILED on Tomcat 11.0.26, fixed in 4.12.27; origin 2026-10-26-170700) · v4.12.25 (2026-10-13, Java only: the field's
  Sonar findings on 4.12.24 closed; #562 squash `f496291e`; FIELD-DEPLOYED 2026-10-14; origin 2026-10-13-021606) · v4.12.24
  (2026-10-12, the Guava resolution the field's Snyk gate rejected in 4.12.23 - [[conv-library-pins-are-direct-dependencies]] -
  and the range plugins' bounds; lock-step with Rust; #559 squash `e1940a4d`; Snyk PASSED, Sonar FAILED, fixed in 4.12.25; origin
  2026-10-12-223627) · v4.12.23 (2026-10-11, the API playground and `f:rangeLookup`; #551 squash `79995691`; REJECTED by the
  field's Snyk gate, Guava 32.0.1 through Confluent; origin 2026-10-11-034330) · v4.12.22 (2026-10-10, the graph contract on both
  engines ADR-0029 [[graph-contract-by-declaration]] and the scheduler's active environment ADR-0030; #542 squash `67e573e8`; READ:
  a root `schema` is validated from this release on, `graph.schema.validator` is reserved; origin 2026-10-10-021202) · v4.12.21
  (2026-10-07, graph sets ADR-0027 and the engine's own MessagePack codec ADR-0028 [[minimalist-msgpack-codec]] on both engines,
  the packs caught up from 4.12.15; #528 squash `b76db298`; READ: `org.msgpack.*` no longer transitive, every decoding failure
  an `IOException`, HTTP 400 past 64 nesting levels or with extra bytes; FIELD-ACCEPTED 2026-10-08; origin 2026-10-07-013257) ·
  v4.12.20 (2026-10-01, exact decimal arithmetic ADR-0025 [[decimal-statement-exact-arithmetic]] and the deterministic package
  format ADR-0026 [[canonical-packager-wire-contract]]; #485 squash `9e515825`; READ: a numeric-looking string compares as a
  number and `round(-2.5)` is `-3`; origin 2026-09-30-221603) · v4.12.19 (2026-09-25, the rapid-prototyping deploy lane on both
  engines [[graph-manifest-list-later-wins]]; #466 squash `a261ff18`; FIELD-ACCEPTED; origin 2026-09-25-232807) · v4.12.18
  (2026-09-25, graph.math typed and finite plus CONDITION [[graph-math-typed-arithmetic]] - READ: `true` never computes as 1/0,
  `Infinity` never propagates - and the field's Snyk bumps #463; #464 squash `1e419a29`; origin 2026-09-25-194902) · v4.12.17
  (2026-09-25, the consumer-side Schema Registry identity [[kafka-consumer-registry-identity]] - READ before opting in; #461
  squash `e9cde291`; origin 2026-09-24-234713) · v4.12.16 (2026-09-24, the correctness round from two field reports #456, the
  embedded-Redis OpenSSL docs #455; #457 squash `df605533`; origin 2026-09-23-234558) · v4.12.15 (2026-09-23, the connected-trace
  release on all four runtimes [[connected-edge-spans]], [[platform-onshutdown-lifecycle]], [[minigraph-dev-mode-app-shape]];
  #451 squash `aafeff04`; origin 2026-09-23-014650) · v4.12.14 (2026-09-22, the first lock-step release with the Rust port;
  `group.protocol=${KAFKA_GROUP_PROTOCOL:auto}` [[kafka-group-protocol-auto-default]] - READ: an app that never set it joins a
  KIP-848 cluster with the consumer protocol; #437 squash `dbc26f31`; origin 2026-09-21-233928) · v4.12.13 (2026-09-21, 11
  improvements, #435, FIELD-ACCEPTED) · v4.12.12 (2026-09-17, the produce-only unblock, #410) · v4.12.11 (2026-09-16, the field
  unblock, #405, [[otel-optional-service-and-negative-control]]) · v4.12.10 (2026-09-16, Berkeley DB store retired, ADR-0024,
  #400) · v4.12.9 (2026-09-16, the distributed-Redis release, #364–#397; ACTION: the `soa.redis.health` route rename,
  `minimalist-kafka` no longer transitive).
- **last_enabled:** 2026-06-20
- **last_review:** 2026-11-25 | through 2026-11-25-053648.md (ON COMMAND + CADENCE — 12 sessions since 2026-11-20-104438:
  `refresh-metadata` refreshed 13 footers then 5 at a second pass once the review log existed, tier changes 8; archived 2 faded facts (`agent-loop-tool-names-map-to-routes`,
  `graph-failed-resume-readvises` - the window's commits and logs showed no reliance on either; their substance lives in
  ADR-0033 and in the order-assistant graph's own failure handler) and swept 1 completed thread (`agent-essential-tools`)
  → 2026-Q4; kept 1 as a declaration gap (`agent-tools-built-or-bound`: the drive of 2026-11-25-050603 relied on the pack's
  built-in tools as the `server.url` provider without declaring it - re-affirmed); `hot-deploy-graph-sets` closed with its stub
  (ADR-0038 merged); invariants DUE (49 sessions since 2026-11-13-031614
  ≥ 40) - the gate [[reverify-invariants-20261125]] raised for Eric; stalled none; contradictions none; the Vision's Track 2
  status row refreshed (hot deployment decided). Live facts 44 → 42 (one gate thread created); continuity 791 → 764
  lines. Smoke test not run.)
  Prior: 2026-11-20 | through 2026-11-20-104438.md (CADENCE — 12 sessions since 2026-11-18-094338: `refresh-metadata`
  refreshed 19 footers, tier changes 15; archived 7 faded facts (`playground-webapp-single-source`,
  `pack-trace-records-engine-parity`, `decimal-result-precision-limit`, `help-edit-needs-bundle-release`,
  `conv-config-key-not-value-and-parent`, `conv-one-copy-of-shared-tooling`, `conv-ports-adopt-java-release-number`) and swept 2
  completed threads (`d-override-substitution`, `decimal-precision-rust-twin`) → 2026-Q4; kept 1 as a declaration gap
  (`otel-optional-service-and-negative-control`: its negative-control method shaped the ask-a-person drive of 2026-11-19-085009);
  `transcript-audit-store` condensed to its close stub; invariants not due (37 of 40 — due at the next review); stalled none;
  contradictions none; the Vision's Track 2 status row refreshed (RFC-0014 built and driven). Live facts 46 → 37; continuity
  860 → 738 lines. Smoke test not run.)
  Prior: 2026-11-18 | through 2026-11-18-094338.md (CADENCE — 12 sessions since 2026-11-17-055029: `refresh-metadata`
  refreshed 17 footers; archived 3 faded facts (`playground-panel-name-meta`, `conv-test-fixed-port-outside-ephemeral`,
  `historical-releases-tags-and-pages`) and swept 3 completed threads (`ai-sdlc-document-ingestion`,
  `close-stalled-threads-20261114`, `reverify-invariants-20261104`) → 2026-Q4; kept 1 as a declaration gap
  (`graph-failed-resume-readvises`, applied by `site-notes` in 2026-11-17-113917); invariants not due (25 of 40); stalled none;
  contradictions none; the Vision's Track 2 status row refreshed (sprint 4 built and accepted). Live facts 49 → 43; continuity
  869 → 821 lines. Smoke test not run.)
  Prior: 2026-11-17 | through 2026-11-17-055029.md (ON COMMAND + CADENCE — 10 sessions since 2026-11-14-074819:
  `refresh-metadata` refreshed 20 footers; swept 3 threads closed 2026-11-05 (`release-4-12-29`, `release-4-12-30`,
  `scheduler-conditional-claim`); archived 5 faded facts (`scheduler-example-mongodb`, `conv-template-version-sweep`,
  `conv-library-pins-are-direct-dependencies`, `conv-lab-outside-root-reactor`, `snyk-retired-manifest-placeholders`); kept 4 as
  declaration gaps (`playground-webapp-single-source`, `scheduler-resolver-conditional-claim`,
  `conv-config-key-not-value-and-parent`, `conv-one-copy-of-shared-tooling`, each re-affirmed citing the session that relied
  on it); invariants not due; stalled threads none; contradictions none, one drift note for Eric (the Vision's Track 2 row
  still says "next the MCP bindings", shipped 2026-11-14); smoke test not run. Live facts 54 → 46; continuity 913 → 823 lines.)
  Prior: 2026-11-14 | through 2026-11-14-074819.md (SIZE — continuity passed 1000 lines after the ADR work; 11 footers
  refreshed, tier changes 4; `otel-optional-service-and-negative-control` KEPT as a declaration gap; `ai-sdlc-document-ingestion`
  stalled → [[close-stalled-threads-20261114]] raised for Eric.)
  Earlier reviews, each summarized in its own session log: 2026-11-13 (through 2026-11-13-030403; on command: 11 footers,
  6 tier changes, 1 superseded and 1 faded archived; `clean-knowledge-design-over-engine-coverage` promoted to `core` by
  Eric and back from the archive), 2026-11-10-015436 (on command + cadence; 23 footers, 10 tier
  changes, 1 superseded archived, 2 threads swept), 2026-11-04-050444 (cadence; the invariant gate raised), 2026-11-03-010235,
  2026-10-29-012834, 2026-10-24-030134, 2026-10-22-180311 (10 faded facts archived; lines 879 → 655), 2026-10-22-012004,
  2026-10-14-000312, 2026-10-11-034330, 2026-10-09-032243, 2026-10-06-012541, 2026-10-05-230033 (the first step-6
  declaration-gap run), 2026-10-02-185029, 2026-09-28-230310 (smoke test 12/12), 2026-09-25-014100 (`instant-serialization`
  demoted from core and archived), 2026-09-24, 2026-09-23 (×2), 2026-09-22.
- **vision_evolved:** 2026-09-17 (Eric approved) — `memory/vision.md` now states **two tracks**: Track 1 *knowledge graph as
  application* (deterministic — rules, business logic, outcome; L3 leverages L2 + L1) and Track 2 *knowledge graph as AI SDLC*
  (governed AI processing for ambiguity a deterministic program cannot handle; L3 is the foundation and **AI is also the
  runtime for certain nodes**). The tracks echo each other — shared co-design, certification and promotion — and differ only
  in the nature of the work and where execution goes; AI gains a **run-time participant** role. **The north star MOVED: the
  next invariant re-verify must check the 2026-09-17 text, not the 2026-06-20 one.** [[bp-agent-orchestration]] is Track 2's
  Blueprint gap; Track 1 and the collaboration foundation are delivered. **Track 2's foundation delivered too (Eric,
  2026-11-25, at the invariant walk): what remains is growth, and the two tracks are converging.**
- **last_invariant_check:** 2026-11-25 | 2026-11-25-054937.md (COMPLETE — Eric walked the 20 `core` facts and the Vision (the
  2026-09-17 two-track text) against live-tree evidence at `4a64278fa`, the gate [[reverify-invariants-20261125]] raised by
  the same day's review; ALL CONFIRMED as written - Java 21 stays the toolchain with the Java 25 lift still pending
  ([[java25-baseline]]); the Vision's Track 2 state REFRAMED by Eric from design phase to foundation delivered, growth the
  work ahead. Cadence 40; the next re-verify is due 40 sessions after this log.)
  Prior: 2026-11-13 | 2026-11-13-031614.md (COMPLETE — Eric walked the 20 `core` facts and the Vision (the
  2026-09-17 two-track text) against live-tree evidence at `aaac2370`, the gate [[reverify-invariants-20261104]]; ALL
  CONFIRMED. Java 21 stays the toolchain until most field installations run Java 25; `trace-thread-keyed-mono-gotcha`
  gains its second instance (#609, async fan-out); the Vision's Track 2 status refreshed (the agent loop shipped in both
  engines); core 19 → 20 with `clean-knowledge-design-over-engine-coverage`, promoted the same day. Cadence 40; the
  next re-verify is due 40 sessions after this log.)
  Prior walks: 2026-11-04-050444 (the gate raised; walked 2026-11-13) · 2026-10-22-234147 (ALL CONFIRMED against the 2026-09-17
  two-track Vision; `event-api-local-routes-only` and the Vision's Type line reworded; core 19) · 2026-10-09-045453 (ALL
  CONFIRMED; `stack-messaging-kafka` and `conv-serialization-gotchas` reworded for ADR-0028) · 2026-09-25-022841
  (`instant-serialization` demoted from core; 19 → 18) · 2026-09-16-041500 (`virtual-threads-rpc` enriched from ADR-0024;
  18 → 17) · 2026-09-11-005808.
> This agent-memory layer was seeded on 2026-06-20 from a prior prototyping
> environment, carrying forward only the confirmed Vision + Blueprint and the
> durable project facts — a clean start for the official repo (see the
> 2026-06-20 bootstrap session log).

## Stack & Tools

> Canonical live home for the current stack — language version, dependencies, tool
> versions. `instructions.md` keeps only a high-level descriptor and points here.

- Language: Java 21 (virtual threads). (Kotlin appears only as an example module, not a framework language.)
  **The build targets Java 21 deliberately — wider compatibility** (Eric, 2026-09-02); the
  documented recommended JDK/JRE is Java 25 (current LTS, fully supports the Java 21
  virtual-thread technology). **The toolchain (`.java-version`, CI setup-java) intentionally
  STAYS on 21 until the majority of field installations run Java 25** — Java version
  migration is slow across enterprise customers; do not bump it ahead of the field.
  **Re-confirmed 2026-09-16 (Eric, invariant re-verification):** Java 21 remains the **baseline**;
  Java 25 is now the LTS and therefore the **recommended runtime**; keep the toolchain on 21 until
  Java 25 is mainstream. Unchanged in substance — the trigger is still field adoption, not a date.
  **Planned 2026-11-20 (Eric): the minimum moves to Java 25, approval pending.** Once approved, JEP 491 (JDK 24+) makes
  `synchronized` non-pinning and the ReentrantLock rule is lifted ([[conv-reentrantlock-not-synchronized]] decays as it
  says); the ReentrantLock code written under the rule stays valid. Tracked in [[java25-baseline]].
  <!-- id: stack-language-java21 | created: 2026-06-20 | last_used: 2026-06-24 | uses: 2 | tier: core -->
- Build: Maven 3.9.7+ — the engine's multi-module reactor (`com.accenture.mercury:parent-mercury`)
  stays Maven by design. **Consumer applications choose Maven or Gradle**: the starter templates
  ship both build files, CI-verified (PR #357, 2026-09-11; thread-add-gradle-build closed —
  Gradle applies to templates only, never the reactor). (Reworded 2026-09-11 at invariant
  re-verify, Eric-confirmed.)
  <!-- id: stack-build-maven | created: 2026-06-20 | last_used: 2026-09-11 | uses: 3 | tier: core -->
- Integration: Spring Boot 4 only — `system/rest-spring-4` (+ its example). The Boot 3
  lane (rest-spring-3 + rest-spring-3-example) was RETIRED 2026-08-27 (Eric's directive:
  the Spring community no longer issues Boot 3 security patches, and field Snyk now
  REJECTS Boot 3 dependencies and requires Spring Framework ≥ 7 — the deployment
  pipeline was BLOCKED until removal; v4.11.12 is the unblocking release). Same
  integration surface; migration = dependency swap + the app's own Boot 3→4 upgrade.
  Spring stays optional, never required by core. (ADR-0017)
  <!-- id: stack-integration-spring-boot4 | created: 2026-08-27 | last_used: 2026-08-27 | uses: 1 | tier: core | supersedes: stack-integration-spring | origin: 2026-08-27-213034 -->
- Messaging: Kafka — the connector/presence pair (`connectors/adapters/kafka/`) plus the
  grown family: `system/twin-kafka`, `system/minimalist-kafka`, `helpers/kafka-standalone`
  (+ demos); MsgPack wire serialization through the engine's own `minimalist-msgpack` codec since ADR-0028 (2026-10-06); customized Gson.
  (Wording refreshed 2026-08-21 and 2026-10-09 at invariant re-verify — substance unchanged.)
  <!-- id: stack-messaging-kafka | created: 2026-06-20 | last_used: 2026-06-24 | uses: 2 | tier: core -->
- CI: GitHub Actions (`.github/workflows/`)
  <!-- id: stack-ci-gha | created: 2026-06-20 | last_used: 2026-06-24 | uses: 2 | tier: core -->
## Architectural Invariants

> Hard constraints that must never change. These never decay (`core`).

- Functions are fully decoupled — coupled only by route-name strings and
  `EventEnvelope`; orchestration lives in YAML event flows, not code. (ADR-0001)
  <!-- id: functions-decoupled-routes | created: 2026-06-20 | last_used: 2026-06-24 | uses: 11 | tier: core -->
- `TypedLambdaFunction` **key-by-key data mapping** (Event Script Layer 2, Knowledge Graph Layer 3)
  requires Map or PoJo — a List cannot be mapped field-by-field. The **`*` whole-body passthrough**
  (`model.list -> *`) bypasses key-by-key mapping and, with `@PreLoad(inputPojoClass=…)`, enables
  `List<PoJo>` at the function boundary in an Event Script flow. Layer 1 (Platform Core) uses the
  same `inputPojoClass` for external JSON-list ingestion. (ADR-0003)
  <!-- id: typed-io-map-or-pojo | created: 2026-06-20 | last_used: 2026-06-24 | uses: 8 | tier: core -->
- Functions execute on **Java 21 virtual threads** over the Vert.x in-memory event bus; a synchronous
  PostOffice RPC (`po.request`) suspends the virtual thread and releases its carrier, so sequential
  blocking-style code performs on par with reactive — and a function may still return `Mono`/`Flux`.
  This is why e.g. 250 instances of a blocking `sync.await` are cheap. (ADR-0002)
  **Since v4.12.10 the DISPATCH path is virtual-threaded too (ADR-0024; enrichment confirmed by Eric
  2026-09-16):** the Vert.x event loop only enqueues to a bounded per-route mailbox, and a per-route
  virtual thread runs the ServiceQueue state machine *and* the elastic-queue spill I/O. There is ONE
  dispatch mode — there used to be two, because a carrier-pinning spill store had to run inline on
  the loop. So the loop is now reserved for handing off work, and a slow consumer's spill parks its
  own virtual thread instead of blocking every route that shares that loop. See
  [[elastic-queue-file-store]].
  <!-- id: virtual-threads-rpc | created: 2026-06-20 | last_used: 2026-06-27 | uses: 4 | tier: core -->

## Key Decisions

- **A jar under a base scan package needs an `@OptionalService` master switch, and a vendor integration is not done until a
  negative control proves the happy path (2026-09-16, Eric's design → PR #404, v4.12.11).** `opentelemetry-forwarder` lives
  under `org.platformlambda`, so the jar alone auto-registered `distributed.trace.forwarder` — carrying the dependency
  silently turned trace export on. It is now `@OptionalService("otel.forwarding")`, default **off**: one artifact ships and
  DevOps decides per environment (properties or `-Dotel.forwarding=true`); that is the reusable shape for any scanned
  extension whose behaviour is an operational choice, and `composable-example` pins "dependency present, feature off". The
  legacy `otel.trace.forwarder.enabled` was RETIRED (a second switch with no reachable use; `Telemetry` already no-ops on an
  unregistered route). Credentials resolve **per export** through a `Supplier` ([[preload-before-mainapp-lazy-config]]) and
  the exporter closes via [[platform-onshutdown-lifecycle]]. **The method is the durable half.** Certified live against
  Dynatrace SaaS and confirmed queryable in its UI; getting there needed an **A-B-A credential experiment** — real token 0/6
  export failures, bogus token 6/6, real token 0/6 — because *zero failures proves nothing until a failure is shown to be
  possible*. Generalize it: **when a verification is blocked on access you do not have, ask what your evidence would look like
  if the thing were broken; if broken and working look the same, a negative control is the experiment, not a garnish.** Two
  by-products worth keeping: the app returned HTTP 201 in all three legs (a telemetry outage degrades observability and
  nothing else), and the backend-visible instrumentation scope version is a free check that the artifact under test is the
  one that shipped — Dynatrace support confirmed the v4.12.11 field-acceptance traces reading scope version **4.12.11**
  ([[ot-otel-acceptance-traces-pending]]). Report: `docs/test-reports/otel-dynatrace-certification.md`; closes
  [[ot-otel-dynatrace-certification]]. Splunk's header form is parsed and documented but NOT run live. **Extended
  2026-09-22 (v4.12.15):** the forwarder exists on all four runtimes (the Rust port's, and the zero-dependency ports of its
  OTLP encoder in mercury-python #33 and mercury-nodejs #101), certified together in Scenario 8 (four token-bearing traces,
  cross-application lineage, 0 export failures). Lesson: the LLM provider, not the pipeline, decided which calls succeeded —
  probe and pin the model per drive. Eric's Dynatrace review then found the trees broken at the root; the fix is
  [[connected-edge-spans]].
  <!-- id: otel-optional-service-and-negative-control | created: 2026-09-16 | last_used: 2026-11-24 | uses: 41 | tier: active | origin: 2026-09-16-193203 -->

- **Every edge case has edge cases — clean knowledge design beats engine coverage, and avoiding
  over-engineering is a PRODUCT-OWNER responsibility (Eric, 2026-09-18).** When a graph composition
  produces a hard case, the first question is whether the engine should absorb it at all. Chasing
  edge cases into the engine has no natural stopping point, and every guard added becomes a shape the
  engine must keep working forever. The answer is a model kept simple enough that the question does
  not arise — exercised in the **design phase** and at the **certification gate**, not at runtime.
  This is a standing design posture, not a MiniGraph fact: it decided four rulings in one sitting
  (defer the parent→for_each→flow→suspending-graph case; reject an author-nominated iteration
  discriminator; reject an index+size store key; decline CompileGraph detection of the risky shape).
  **Corollary for documentation — constraints are DECLARED, not enforced.** A partial gate is worse
  than none: it teaches that *unflagged means safe*, which is learned once and applied everywhere,
  and no gate can see every shape (CompileGraph cannot see through `flow://`). So limits belong in
  the guide's Design-rules voice, covering the whole surface. The field "designs graphs with a lot of
  imagination", so an undeclared limit is discovered by losing a suspension.
  **Method note from the same sitting, worth more than the outcome:** the rejected index+size key
  *failed safe* — a changed array size missed rather than restoring wrong state — and was still
  wrong, because the operation it made fail (appending a product to a warranty list) is the ordinary
  thing a user does, while the hazard it never caught (reordering) is the one that corrupts. **A
  guard that fails safe is still wrong if the thing it makes fail is the common legitimate case**;
  reason from what the user does, not from what the engine can detect. Serves
  [[vision-mercury-composable]] (the certification half of the governance lifecycle); applied by
  [[ot-subgraph-for-each-suspend]].
  **Applied 2026-09-23 to the toolchain (Eric):** embedded-redis's bundled macOS-arm64 `redis-server` is linked against Homebrew
  OpenSSL 3 (Linux x86-64 needs `libssl.so.3` + glibc 2.34, both on `ubuntu-latest`; the rest are self-contained), so a Mac
  without it fails `mvn clean install` in `extensions/redis-connection`. Eric REJECTED the
  fallback-chain module of the experiment branch `fix/embedded-redis-apple-silicon` (never merge it): a dev-machine prerequisite is
  DOCUMENTED (PR #455, squash `11bba2fd`), not engineered around, while CI and the field pass; the library's default provider
  ignores `EMBEDDED_REDIS_EXECUTABLE`.
  <!-- id: clean-knowledge-design-over-engine-coverage | created: 2026-09-18 | last_used: 2026-11-13 | uses: 37 | tier: core | origin: 2026-09-18-174943 | note: promoted to core 2026-11-13 (Eric): a standing design posture that does not decay in relevance -->

- **platform-core gotcha: the per-function trace context is thread-id-keyed and torn down when the worker
  returns.** `EventEmitter.traces` is keyed by `Thread.currentThread().threadId()+instance+route`, and
  `WorkerHandler` calls `stopTracing` (removing it) as soon as `processEvent` returns. So any work that
  finishes on a **different thread or after the worker returns** (notably a `Mono`/`Flux` completion on the
  reactor executor) **cannot** call `getTrace(...)` to read its own span/annotations — it must **capture the
  `TraceInfo` on the worker thread first**. This caused Mono-returning flow tasks to drop their `span_id`
  from the response, orphaning the next task's `parent_span_id` (fixed 2026-06-28 in
  `WorkerHandler.handleMonoResponse` via `applyTraceContext`; see `WorkerHandlerTest.monoResponseForwardsSpanId`).
  Watch for this in any future async/reactive code that needs trace context. The **Flux** path was checked
  and is **safe** — it returns its response (the `x-stream-id` handle) synchronously on the worker thread, and
  `FluxPublisher` streaming never reads the trace (guarded by `WorkerHandlerTest.fluxResponseForwardsSpanId`).
  **Second instance (2026-11-03, #609, the asynchronous `graph.extension`):** with `for_each`, the thread that starts each
  later run of the sliding window has no trace context, so the run events carry the node's span explicitly.
  <!-- id: trace-thread-keyed-mono-gotcha | created: 2026-06-28 | last_used: 2026-06-28 | uses: 1 | tier: core -->

- **Service mesh is opt-in, not the default.** `cloud.connector=none` is the framework default. The Kafka
  service mesh (`cloud.connector=kafka` + presence-monitor) solves exactly two problems: (1) synchronous
  request-response across application instances over Kafka (sync over async), and (2) service discovery
  between pods. Applications that do not need either must be designed cloud-native (self-contained,
  horizontally scaled, no cross-instance coupling). Superimposing sync over async is a recipe for a
  "distributed monolith" — full operational cost of distribution with monolith-level coupling. The mesh is an
  advanced opt-in for specific use cases (cross-application RPC, leader selection, pod-aware broadcast).
  This preference must be front-and-center in documentation and AI guides. (ADR-0006)
  <!-- id: kafka-mesh-opt-in | created: 2026-06-23 | last_used: 2026-06-24 | uses: 2 | tier: core -->
- **Event Script config is preferred over code for orchestration.** When a step is orchestration —
  sequencing functions, branching, failure handling, moving data — express it as Event Script YAML
  (tasks, `execution` types, I/O data mapping, exception handler), not imperative code; code is reserved
  for the unit of work (the function body). Two reasons: it **communicates intent** (the flow file is a
  legible statement of the event flow — sequence, topics, fail-fast path, branches — without reading
  Java) and it **manages dependencies** (the engine enforces control- and data-flow wiring, functions
  stay decoupled per `functions-decoupled-routes`, reusable blocks like `simple.kafka.notification` are
  composed by reference not duplicated). Bounded by `one-atom-four-roles` (the **function** is the single atom; *service* / *task* / *skill* merely name how it is wired — see `docs/guides/documentation-conventions.md`, formalized as ADR-0004/ADR-0005): not all code becomes YAML — an
  intrinsically in-function concern (e.g. a blocking rendezvous that must wrap a publish) stays in code.
  Routing vocabulary to learn: `decision` selects a `next` entry by value (`true`=`1`=first, `false`=`2`=
  second; integer is 1-based → multi-way switch — engine `TaskExecutor.handleDecisionTask`, intentional;
  several *derived* docs had it inverted and were corrected 2026-06-27), and `byte[]` rides through
  `model` via the `*` passthrough. Distilled from the sync-over-async composable refactoring (2026-06-27,
  Claude Code). (ADR-0007)
  <!-- id: event-script-over-code | created: 2026-06-27 | last_used: 2026-06-27 | uses: 1 | tier: core -->
- **EventApiService serves only the routes it reaches itself — local, or over the Kafka mesh when
  `cloud.connector` is on — and never relays through its own Event-over-HTTP map: an inbound
  `/api/event` call to any other route answers 404, even when the instance's own
  `yaml.event.over.http` map points that route at a peer (Eric ratified 2026-08-30; wording
  refreshed 2026-10-22 at invariant re-verify, substance unchanged).**
  Forwarding would make every app an Event-over-HTTP relay and open routing loops; the
  `x-event-api` wire marker is the existing loop guard (an event that crossed the wire
  once is never re-forwarded), the map is caller-side knowledge (not a promise to third
  parties), and deliberate hop-through is an explicit relay function (demo:
  `hello.remote.relay`). Recorded in the progressive-rendering interop report.
  <!-- id: event-api-local-routes-only | created: 2026-08-30 | last_used: 2026-08-30 | uses: 1 | tier: core | origin: 2026-08-30-050040 -->

- **The mini-scheduler's state resolver picks one instance with a conditional claim in `expires`, and its contract
  changes only inside the existing `parameters`, where a key that starts with `_` is the system's (Eric, 2026-11-03 and
  2026-11-04).** The field stores the resolver's requests in a database whose schema follows the contract, so a new
  header would be a schema change in every field installation. The scheduler sends the asking instance's origin id
  (`Platform.getInstance().getOrigin()`) as `_origin` in the parameters of `expires` and `start`, logged at startup;
  it replaced 4.12.28's per-firing `_firing` (Eric's proposal). A slow resolver is retried (`RetryRequest`: 3 s, 3
  retries, timeouts only, each logged) rather than given a longer timeout. **The claim:** `expires` claims the job in
  ONE conditional write on a unique key on the job's name, succeeding only when the window has passed or `_origin`
  already holds the claim, so the database picks one winner and the loser is answered at once. The README's worked
  examples (PostgreSQL `INSERT ... ON CONFLICT ... DO UPDATE ... WHERE`, MongoDB `updateOne` upsert with the duplicate
  key as the refusal) each won exactly once per round with 8 instances at the same instant. **What fails, measured
  2026-11-04:** read-then-write ran a job twice in 10 of 11 simultaneous firings and in 12 of 240 with
  `deferred.start` (the random delay picks the same second 1 time in 10); a write, a wait and a read-back (Fischer's
  timed mutual exclusion, Eric's proposal) holds only while every write lands within the wait, and a 1.5 s pause ran
  both in 20 of 20; an upsert without its condition, or a separate name field with a plain index, lets every instance
  win, so ACID alone picks no winner; a record lock held while answering makes the loser wait into the scheduler's
  timeout, the field's incident. **The window:** more than 18 s plus the database's latency (9 s of deferral, 9 s of
  retries), less than the job's period minus 9 s. `deferred.start` only spreads the questions. **How to apply:**
  before changing what the scheduler sends the state resolver or the environment store, ask whether a field
  installation would have to change a schema to accept it; an additive key in `parameters` is the shape. A resolver
  for more than one instance needs one conditional write, so a second read in it is the smell. **The claim is the ONLY
  instance picker since 4.12.31 (Eric, 2026-11-20, PR #659, squash `0c60caf7d`, MERGED):** the older `leader.election` - lowest origin id among the
  schedulers found over a service mesh - was retired because the claim answers the question with the database the
  resolver already writes to, and a second switch beside it led an AI agent to read the two as combinable; the key is now
  ignored with a startup warning. Two switches for one question: retire one, do not document the precedence. (ADR-0037,
  which supersedes ADR-0030; the active environment's decision is carried in it unchanged.)
  <!-- id: scheduler-resolver-conditional-claim | created: 2026-11-04 | last_used: 2026-11-20 | uses: 6 | tier: archive-candidate | supersedes: scheduler-resolver-contract-in-parameters | origin: 2026-11-04-234824 -->

- **Hot deployment of graph sets: a certified set uploaded to a running engine, registered through the gate on every
  instance on demand through its own record, and removed by name (ADR-0038, accepted 2026-11-25 after the live drive of
  both engines; RFC-0017, Eric's sprint of 2026-11-24).** The unit is the set, named after its one main graph; its
  subgraphs are private (404 at REST and OpenAPI, refused from another set's `graph.extension`); manifests own their ids
  and one hot set owns an id (409 with the owner named - a bundled id is never shadowed); one registry snapshot swapped
  per deployment, so a set is registered, replaced or removed as a unit and the same bytes again change nothing; the
  record `<id>.deployed.yaml` is the allowlist and the revision marker - a lookup for a hot-deployed or unknown id reads
  it, reconciles the set when it moved, answers 404 when it is gone; a restart re-registers from the records; a
  hand-copied package is ignored. Two switches off by default (`graph.hot.deploy`, `graph.hot.undeploy`), the folder
  `location.graph.deploy` (default `file:/tmp/deploy`, a persistent volume in the field); the functions are
  `@OptionalService`, so with a switch off the entry is not served and the URL answers 404 (Eric's ruling, 2026-11-25),
  while 503 names the key when a switch is on and the folder was refused. `server.url` and `server.header[]` on a
  task-consuming node name the function's provider and win over the static map; the provider's function must be public
  (the Event API serves public functions only; the engines publish none, a pack's extensions do). The Playground's
  **Tools → Graph set deployment** in dev mode and the two starter-template scripts are clients of the same three
  entries. Built #673/#675/#676/#677 and mercury #424; driven live 2026-11-25 (`docs/test-reports/hot-deploy-live-drive.md`:
  the Java and the Rust engine on one folder, each converging on the other's deployments within the request). **How to
  apply:** a new way for a graph to reach the engine goes through the record and the gate, never a file drop; a
  pipeline sends the digest header, since the strict read catches a malformed package and not an altered one; a
  provider named on a node must publish the function; the open follow-ups are operational polish - an INFO line when the
  on-demand reconcile registers another instance's deploy, the list entry under off-for-this-run, a stray `.json` WARN,
  the caller address in the deploy line. (ADR-0038)
  <!-- id: hot-deploy-set-record-on-demand | created: 2026-11-25 | last_used: 2026-11-25 | uses: 1 | tier: working | origin: 2026-11-25-052834 -->

- **A synchronous fan-out fails as one node: the first failing element in list order decides (the maintainer's
  ruling, 2026-11-26, on a field report).** The three `for_each` skills (`graph.extension`, `graph.task`,
  `graph.api.fetcher`) wrote `{node}.status` from every response while `{node}.error` stayed, and the platform's
  fork-join (`FutureMultiInbox`) returns a batch's replies in the order of a hash map keyed by random reply ids and
  leaves out one that timed out. So a success masked a failure (HTTP 200 with the error as the body, or a handler
  entered with `error.code` 200), an element without an answer vanished, and the result was in list order only between
  batches. The rule: the elements run in list order, `concurrency` at a time; an element that fails, or does not answer
  within the node's deadline (a 408), fails the node with its own status, error, stack and target; its batch runs to
  the end (the calls are parallel, none is cancelled) and no further batch starts; the output mappings are skipped;
  `{node}.result` holds the elements that succeeded, in list order. A fetcher's `dictionary[]` items, called one after
  the other, stop at the first that fails. Best effort is design, not an engine option: an element whose failure should
  not fail the list handles it in its own subgraph and answers with its outcome. **Accepted in full the same day, on the
  pull request (#682, squash `1adb6fc5a`, MERGED 2026-11-26):** the dictionary items' rule with `{node}.target` naming the item that failed, a fetcher's output
  mappings skipped on failure also for a single call (they ran before and cleared a `model.` target mapped from a
  missing result), the result keeping the elements that succeeded, and a warning that names the failing element's
  position and how many did not start. **How to apply:** a batch request in
  the engine goes through `GraphLambdaFunction.requestInOrder` (each response matched to its request by correlation id,
  a 408 for a missing one), never through `po.request(list)` read by position; a node's status is written until the
  first failure and never after; a new fan-out skill reuses `stageFanOutResponses`. `ForEachFailureTest` holds the
  contract (eight tests that failed before the fix) and four sentences of the command reference are pinned to it in the
  claims registry. The Rust twin is mercury #426 (merge `f8ac53f7`, MERGED 2026-11-27, its Increments 216 and 217).
  <!-- id: fan-out-first-failure-decides | created: 2026-11-26 | last_used: 2026-11-26 | uses: 1 | tier: working | origin: 2026-11-26-223447 -->

- **A value rendered into a `graph.math` expression is one value where it lands, never more expression (a field
  report, 2026-11-27; #683, squash `c1bfc4fc2`, and the Rust twin mercury #429, merge `bbbc6feb`, both MERGED the
  same day).** A
  `{selector}` is rendered into a statement before it is parsed (ADR-0025's first finding), and in a number
  expression - a `DECIMAL`, or a `COMPUTE` or `IF` without a comparison or boolean operator - a text value was
  inserted as written, so the evaluator parsed it as expression: an ISO date computed as a subtraction (`2025-07-15`
  gave `2003`), a later date compared as the earlier one inside a `DECIMAL` ternary test, `max(1,2)` gave `2`, a
  value carrying `>` turned a `COMPUTE` into a boolean, each without an error, on both engines. The rule,
  `ExpressionSource` (the JSONPath source's rule of ADR-0031 applied to the math dialect): in a number expression a
  text value is the one number it spells, in any form the lexer reads as a number literal, and any other text fails
  the statement with a 400 naming the selector and not the value; inside quotes the author wrote, a value is that
  literal's text, escaped; next to a `.` a text value is a name or digits; `true`, `false` and `null` as text keep
  their reading; a `COMPUTE`'s kind is decided by the statement as written. Other text is REFUSED, not quoted:
  quoted, a `DECIMAL` ternary test such as `{code} == 'A4352'` would work for an alphanumeric code and fail for an
  all-digit one, a failure that depends on the data; refused, it fails on the first run and the author writes the
  quotes. The report's third ask needed no change: on the REST path a failed evaluation is already logged at ERROR
  by the flow's exception handler; INFO only is a Playground session, where the failure goes to the person.
  **How to apply:** a statement that evaluates an expression renders it through `ExpressionSource` with its kind,
  never through `substituteVarIfAny`, which stays for `RESET`, `DELAY`, jump targets and mapping sources; a new
  place where data meets a grammar gets the same question - what is this value allowed to be here - before it is
  inserted; a number form is whatever the lexer reads, so nothing that computed changes; and a probe over the
  values a caller can send (a date, a code, an empty string, an operator) is the test, since the engine's 312
  earlier tests passed before and after.
  **Extended the same day, on the maintainer's question and ruling ("for consistency, can we update the COMPUTE
  module to handle ternary operator with the same behavior as DECIMAL?"; #686, squash `45711a07a`, and the Rust
  twin mercury #431, merge `a400233f`, both MERGED 2026-11-27):** a `COMPUTE` whose text carried a comparison was a boolean statement whatever else it
  held, so a number a ternary picked was read as its truth - `2 > 3 ? 100 : 50` stored `true`, where a `DECIMAL`
  stored `50`. Now a statement that carries a ternary (a question mark outside a string literal,
  `ExpressionSource.hasTernary`) is a number statement in a `COMPUTE` as in a `DECIMAL`: the branch's value, text
  one number or inside quotes, a boolean result refused by name. Two things the pages now also say: quotes make a
  string, not a text comparison (two strings that are both canonical numbers still compare as numbers), and the
  AI agent guide's checklist carries both rules (#685, mercury #430). **How to apply:** before documenting what a
  statement does with a construct, probe it - the ternary example written for the guide was right for `DECIMAL`
  and silently wrong for `COMPUTE`, and the probe of both evaluators is what showed it.
  <!-- id: math-text-value-one-value | created: 2026-11-27 | last_used: 2026-11-27 | uses: 1 | tier: working | origin: 2026-11-27-204450 -->

- **Essential tools for agent loops: built into the packs with published rows and sandboxes in configuration, or
  bound from a product's own MCP server by recipe (ADR-0036, accepted 2026-11-18 after the live drives and the recipes).**
  Twelve built-in tools are composable functions of `extensions/agent-tools/` in both packs - `file.read`, `file.write`,
  `file.list`, `file.search`, `file.extract` inside `tools.file.root`; `web.fetch`, `web.crawl` inside `tools.web.allow`
  (private ranges refused, the address pinned, redirects re-checked, `robots.txt`, caps); `graph.schema`, `graph.query`,
  `graph.write`, `graph.ingest` inside `tools.graph.uri` with the `write` and `delete` gates; `time.now` - each shipping
  its catalog row (files and `describe`, byte-identical across the packs); an unconfigured tool does not register;
  results are text, capped, untrusted; a refusal is a 400 naming the rule, returned to the model as the call's error;
  logs carry counts and hosts, never content. Build or bind, by rule: built when the sandbox must be the pack's, no second
  runtime may be needed, the contract must be portable or it is a few lines; bound through the MCP binding when the
  server is a product's own front door - the row rewritten on the graph, writes `write: true`, the digest pinned and
  re-read by a gated test (recipes for Git, Time, Fetch, Filesystem, Neo4j's Cypher server, GitHub's hosted server,
  Playwright; 95 digests). Built as mercury-python #63/#64/#66/#67, mercury-nodejs #130/#132/#133, here #644 to #649; the
  evidence is `docs/test-reports/agent-tools-live-drive.md` (47 nodes, 43 relationships from four documents, no fact
  doubled across six ingests and two packs) and the recipes page's live digest checks; the ADR landed as #650 (squash `0aa0e8b60`, MERGED 2026-11-18).
  **How to apply:** a new capability is first a question of the rule - a pack function with a row, or a recipe for an
  existing server - never engine code, never a generic request tool, never a call argument as a boundary; an
  ingestion node declares `mode: auto` on the graph; a system of record gets a wrapper route. (ADR-0036)
  **Extended 2026-11-27 (a field report; mercury-python #89 and mercury-nodejs #150, both MERGED, the page #684,
  squash `e9a5adc47`):** `graph.ingest` matched a relationship's ends by `key` without a label, and a database index
  belongs to a label, so each end read every node - 150 relationships took 9.6 s on a graph of 180,000 nodes and
  67 ms on 300 (Neo4j 5, measured). Every ingested node now carries the label `_Ingested`, and a uniqueness
  constraint on `(:_Ingested {key})` gives the index (about 30 ms) and makes a key name one node; the first ingest of
  a process labels the nodes of an earlier graph and creates the constraint, and a 409, a 503 and a 408 name their
  repair. The packs' continuity holds the rule (`graph-ingest-label-and-constraint`).
  **Extended 2026-11-30 (the packs' loose-ends round, mercury-python #92 and mercury-nodejs #153, and the page
  #691, squash `f190f0add`, all MERGED the same day):** no text that a model or a site writes decides how long a
  tool runs. A `file.search` by
  regular expression runs outside the pack's own loop and ends at `tools.file.search.timeout.ms` with a 408; a
  list or a search looks at 20,000 entries at most; a URL is read by the tools' own rules, the same in both packs,
  in one form of at most 8192 characters; `robots.txt` is read by the tools' own RFC 9309 reader in a time
  bounded by its length; a `tools.*` setting that is no whole number or no switch stops the pack's start by the
  key's name. The catalog rows are unchanged. The packs' continuity holds the rule (`conv-one-rule-and-a-bound`).
  <!-- id: agent-tools-built-or-bound | created: 2026-11-18 | last_used: 2026-11-25 | uses: 4 | tier: active | origin: 2026-11-18-094338 -->

- **The transcript audit store: every model turn of an agent loop recorded by the pack's helper, off the turn's path,
  in a governed store with a published schema (ADR-0035, accepted 2026-11-17 after the live drive through both packs).**
  Two stores, two jobs: the working store of ADR-0033 keeps the conversation under its compare-and-set with the
  transaction's time to live; the audit store (PostgreSQL first, the schema published as
  `docs/guides/transcript-audit-schema.md`, re-implementable on another database) keeps a conversation row and a turn row
  per model turn, the provider's format as sent and as returned, indexed by correlation id, trace id and time. The pack is
  the only writer: after the compare-and-set accepted a turn, `llm.chat` sends a local event to `transcript.audit`, a
  private function with ONE instance whose mailbox orders a conversation's writes and its end-of-run integrity check; the
  working record (version 2, each turn's facts saved inside the compare-and-set) is released only after the check, waiting
  with `llm.transcript.audit.grace` until then; the `audited` mark is set by the check after the release, so the sweep
  re-sends a check that failed. Writes are idempotent, totals recomputed from the rows, failures logged by type and
  SQLSTATE, never by message; a statement is bounded server-side, since a stalled database must fail like a stopped one.
  The engines contribute identity only: `graph.task` sets `x-graph-id` and `x-node`, `llm.run` copies them onto each turn.
  Retention and purge are the installation's. Built as mercury-python #59/#62, mercury-nodejs #126/#129, here #639, #641,
  #642, mercury #414; the record is `docs/test-reports/transcript-audit-live-drive.md`; the ADR landed as #643 (squash
  `c283313ec`, MERGED 2026-11-17). **How to apply:** anything the
  audit must know at the end of a run travels in the working record, never in a second key or a second write; a new fact is
  a field of the turn's facts and a column in both packs' schema and the published page; the engine adds identity headers,
  never content; what a model extracts belongs in the agent's knowledge graph (RFC-0013), not here. (ADR-0035)
  <!-- id: transcript-audit-published-contract | created: 2026-11-17 | last_used: 2026-11-24 | uses: 3 | tier: archive-candidate | origin: 2026-11-17-094416 -->

## Conventions

- **Use `ReentrantLock`, not `synchronized`, for locks/critical sections while the build targets Java 21
  (Eric's directive, 2026-09-14).** On Java 21 a virtual thread that blocks inside a `synchronized` block
  PINS its carrier thread; JEP 491 lifts that only in JDK 24+, and the toolchain intentionally stays on 21
  until the field runs Java 25 ([[stack-language-java21]]). So lazy-init and shared-state guards use a
  `ReentrantLock` (try/finally) — it does not pin. Precedent: `RedisHealthProbe` (carries the explicit
  comment) and the return-route coordinator; applied to the distributed cache's `CacheRuntime`. This
  decays once the toolchain moves to Java 25 (JEP 491 makes `synchronized` non-pinning). Relates
  [[virtual-threads-rpc]], [[kafka-clients-kernel-threads]]; applied in [[redis-connection-foundation]].
  
  **Re-affirmed 2026-11-20 (Eric), after the rule had faded from the live set:** new code had used `synchronized`
  again - the snapshot accessor of `ai-contract-provider` (#661), the Playground engine's `ReturnChannel`
  (2026-11-03), and older `StreamProducer` (sync-over-async demo) and `RedisStateConnection` (minigraph-state-redis);
  all refactored to `ReentrantLock` with try/finally (#661 and #662, both MERGED 2026-11-20). The rule is live again and applies to every
  Java source, examples included; test code may use `synchronized` only where pinning is the subject of the test
  (`VirtualThreadPinningTest`). **How to apply:** a lazy init or a shared-state guard takes a `ReentrantLock`
  (`lock(); try { ... } finally { unlock(); }`), a wait takes a `Condition`; `grep -rn synchronized --include='*.java'`
  over `system`, `extensions` and `examples` main sources must find only comments.
  **The lift is planned (Eric, 2026-11-20):** the minimum Java moves to 25 once approved ([[java25-baseline]]); until that
  lands the rule holds, and the four refactors of 2026-11-20 (#661, #662) stay valid either way.
  <!-- id: conv-reentrantlock-not-synchronized | created: 2026-09-14 | last_used: 2026-11-24 | uses: 9 | tier: active | origin: 2026-09-14-230259 -->

- **Glance at GitHub's pre-filled squash-dialog title before confirming a squash-merge
  (Eric's feedback, 2026-08-19).** GitHub pre-fills the dialog with title-plus-body text,
  and stray words can survive into the immutable commit title — PR #283's squash
  `1685842c` landed as "…cannot drop a span  Body (#283)" (a leaked "Body" + double
  space). Trim the pre-filled title to the intended one-liner on every squash; same
  review moment as the co-author-trailer dedup rule in AGENTS.md.
  Second instance: PR #328's squash `fd7f14f5` landed the agent's PR-handoff PREAMBLE in the
  title ("docs/deck-benchmark-study (e385eec2, 55ab58e1 + logs), title Deck slide 13 …").
  Agent-side guard adopted 2026-09-07: in PR handoff text, give the title its own line/code
  block — never inline after branch/commit metadata, so a dialog paste cannot drag it along.
  Third instance, a new cause (2026-10-21): PR #571's squash `e269a3cb` landed with the PR's STALE
  title, "…export the graph as a PNG or an SVG image". The review had dropped the SVG export, but
  `gh pr edit` is refused for the EMU account, so the PR still carried the old title and the dialog
  pre-filled it. Agent-side guard: when the agent cannot update a PR's title itself, the handoff
  says that the title on GitHub is now wrong and must be replaced in the squash dialog.
  Fourth instance, the trailer (2026-10-24): PR #586's squash `356b5190` carries the same `Co-Authored-By` line three
  times, from the contributor's commit and the agent's two commits pushed onto the PR branch. The first guard recorded for
  it, leaving the trailer off a commit on a PR branch, was WRONG: #588's squash `5b5cab91` then carried none, because
  GitHub builds the squash message from the commits' messages and does not copy the PR body's footer. Guard: every commit
  keeps the trailer, and the squash dialog trims the copies to one, the same review moment as the title.
  Fifth instance, where the extra copy comes from (2026-10-24): PR #591's squash `ca2344ae` carries three - one from each of
  its two commits and GitHub's own `Co-authored-by` below a `---------` line, which GitHub adds for a multi-commit squash. A
  clean squash keeps that last line alone (`138ae1be`), so the dialog holds one copy per commit plus one; the handoff says
  to delete everything above the `---------` line's trailer.
  Sixth instance, a handoff that went stale (2026-10-29): PR #595's squash `f950a4bd` carries three. The handoff, given when
  the PR held one commit, said to keep one `Co-Authored-By` line. A second commit was then pushed for round 5 without
  re-sending the handoff, so it no longer named the `---------` rule. Guard: a commit pushed onto an open PR re-sends the
  squash handoff, with the title on its own line and the trailer rule for the current commit count.
  Seventh instance, a PR whose kind changed after it opened (2026-10-30): PR #598 was opened as docs-only, then gained a
  `refactor` commit (the schema cache retired, a config key retired). The handoff gave a replacement title and the
  `---------` rule, but squash `d6319a3a` landed with the earlier `docs(minimalist-kafka)` title and four trailers, so
  `git log` shows a behaviour change as a docs change (the CHANGELOG states it correctly). Guard: once a PR is open, a
  change of another kind - a behaviour change on a docs PR - goes in a PR of its own, so its title is right by
  construction and the dialog has nothing to fix.
  Eighth instance, the rule was in the handoff (2026-10-30): PR #599's squash `a5bd2bf6` carries three trailers. The
  handoff, re-sent for the second commit, gave the title on its own line and said to delete everything above the
  `---------` line; the title held, the trailer step did not. So a handoff alone does not reliably fix the body. What would
  fix it by construction (not yet chosen by Eric): squash the PR branch to one commit before the merge handoff, so the dialog
  pre-fills one trailer, or set the repository's squash-message default to the PR title and description, with the trailer
  once in the PR body's footer (the fourth instance shows a commit-based default never copies it).
  Ninth instance (2026-11-04): PR #605's squash `b4e0f35d` carries five trailers - one per commit of four, plus GitHub's -
  with the `---------` rule in the handoff, after Eric chose to keep the commits rather than have the branch squashed.
  The title held; the body's trim did not. The repository default (the PR title and description) remains the open fix.
  Tenth instance (2026-11-04): PR #610's squash `89ffe5d9`, a two-commit PR that a side session opened, carries two
  `Co-Authored-By` lines, one per commit; the title held. A side session's PR needs the same handoff rule.
  Eleventh instance (2026-11-14): PR #628's squash `97c87145f`, a two-commit docs PR, carries three - one per commit plus
  GitHub's below the `---------` line; the title held; Eric noted afterwards that he forgot to trim. The handoff was never
  sent: the agent opened the PR itself with `gh pr create` and announced it without the squash handoff. Guard: a PR the
  agent opens with `gh` still gets the handoff in the message that announces it - the title on its own line and the trailer
  rule for the commit count - and a later commit on the branch re-sends it.
  Twelfth instance, clean (2026-11-20): PR #659's squash `0c60caf7d`, a two-commit PR, carries the title as handed off and
  ONE trailer (GitHub's own). The handoff was re-sent in the message that announced the second commit, with the
  `---------` rule for two commits; this is the shape that works, so keep sending it.
  Thirteenth instance, clean by construction (2026-11-24): PR #665's squash `5a08d7313`, a one-commit PR, carries the
  title as handed off and ONE trailer, the commit's own; with one commit the dialog has nothing to trim.
  Fourteenth instance, clean (2026-11-25): PR #680's squash `0d6bbecc6`, a one-commit PR, carries the title as handed
  off and ONE trailer; the handoff gave the title on its own line and said nothing needed trimming.
  Fifteenth instance, clean (2026-11-26): PR #682's squash `1adb6fc5a`, a one-commit PR, carries the title as handed
  off and ONE trailer. Its description was edited after the raise, on the maintainer's word, and the title was left
  as it was, so the dialog pre-filled the title the handoff gave.
  Sixteenth and seventeenth instances, clean (2026-11-27): #683's squash `c1bfc4fc2` and #684's `e9a5adc47`,
  one-commit PRs the agent opened with `gh` on the maintainer's authorization, each carry the title as raised and
  ONE trailer. Both were merged before the agent's message announcing them, so no handoff was sent; with one commit
  the dialog had nothing to trim. The guard stands for a PR of more than one commit.
  Eighteenth instance, clean (2026-11-27): #685's squash `6cf5a4945`, a three-commit PR, carries the title as
  handed off and ONE trailer. The handoff was in the message that announced the later commits: the title on its
  own line and the rule to delete every trailer above the `---------` line.
  Nineteenth instance, clean (2026-11-27): #686's squash `45711a07a`, a one-commit PR, carries the title as handed
  off and ONE trailer.
  Twentieth instance, clean by construction (2026-11-29): #688's squash `54f362b49`, a one-commit PR raised with
  `gh`, carries the title as raised and ONE trailer. It was one of two pull requests cut from one working tree, one
  per kind of change (#687 the dependencies), so each dialog pre-filled its own title.
  Twenty-first instance, clean (2026-11-29): #687's squash `8cbb23951`, a two-commit PR, carries the title as handed
  off and ONE trailer. The second commit followed the maintainer's review, and the handoff - the title on its own
  line, every trailer above the `---------` line deleted - was in the message that announced it.
  Twenty-second instance, clean by construction (2026-11-29): #689's squash `7678f9f39`, a one-commit PR raised with
  `gh`, carries the title as raised and ONE trailer.
  Twenty-third instance, clean by construction (2026-11-30): #690's squash `5723c1aca`, a one-commit documentation
  PR raised with `gh`, carries the title as raised and ONE trailer.
  Twenty-fourth instance, clean by construction (2026-11-30): #691's squash `f190f0add`, a one-commit documentation
  PR raised with `gh`, carries the title as raised and ONE trailer.
  Twenty-fifth instance, clean (2026-11-30): #692's squash `9eb34b346`, a contributor's one-commit PR, carries the
  commit's title as the review handed it off and ONE trailer, the commit's own. For a contributor's PR the handoff
  also says what GitHub may add: a `Co-authored-by` line with the commit author's name and address when it cannot
  link that address to the PR author's account (#570 and #571 carry one, #586 and #692 do not); whether it stays is
  the maintainer's call in the dialog.
  Twenty-sixth to twenty-eighth instances, clean by construction (2026-11-30): the squashes of #693 (`b57f75c0d`),
  #694 (`2a35b4a6c`) and #695 (`ae10da184`), one-commit PRs raised with `gh`, each carry the title as handed off
  and ONE trailer.
  Relates [[thread-otlp-export-retry]].
  <!-- id: conv-squash-title-prefill-check | created: 2026-08-19 | last_used: 2026-11-25 | uses: 141 | tier: active | origin: 2026-08-19-195244 -->
- **Derive a release's CHANGELOG from `git log <previous-tag>..HEAD`, never from what this session
  did — and re-verify any COUNT before restating it (2026-09-17, Eric caught the gap).** The v4.12.12
  CHANGELOG shipped describing one fix, because that is what the release session had worked on. PR
  #406 (`e6447ceb`) had landed between the v4.12.11 and v4.12.12 tags in an EARLIER session — the
  CompileGraph task/skill gate and the case-insensitive `input.header.*` lookup — and went out in the
  artifact undocumented. A patch release usually *is* one session's work, which is exactly what makes
  this fail quietly: the habit is right often enough to feel safe. The tag range is the only
  authority. Scope filter that held up on review: `chore(agent-memory)` tooling upgrades and
  test-fixture changes are internal and stay out; anything touching shipped behaviour goes in.
  **Consequence worth more than the omission:** the entry's upgrade note said "no action to
  configure" for the whole release, and the missing CompileGraph gate *can reject a graph model that
  deployed yesterday* — so an incomplete CHANGELOG is not merely thin, it can be actively wrong about
  the one thing a reader checks. Each item now carries its own upgrade note.
  **Same root cause, second instance, same episode:** the javadoc written during #406 claimed "67
  nodes carry one of the three skills"; re-counting before repeating it in the CHANGELOG gave **64**,
  and `e6447ceb~1` shows it was never 67 (the 65th at HEAD is a deliberate negative fixture from that
  PR). Both errors came from writing out of recollection of my own work instead of out of the
  repository. Corrected in both places via PR #411. **Third instance, a placement error (2026-10-21):** #572 and #574 each
  appended their entry to the first `### Fixed` below `## Unreleased`, which belonged to the SHIPPED 4.12.25 section, because
  Unreleased had no Fixed heading yet; #575 moved both. Before adding an entry, confirm its heading lies between `## Unreleased`
  and the first `## Version`, and add the heading when it is missing; after the edit, every released section still diffs empty
  against `git show <its tag>:CHANGELOG.md`. **Fourth instance, a separator (2026-10-22, the Rust repo):** RFC-0010 WP3's
  Changed 5, appended at the end of the Unreleased section, landed below the `---` that closes it (merged in mercury #391; WP4
  moved it back). The released sections still diffed empty, so that check does not catch it. After an append at the end of
  Unreleased, also confirm that the `---` directly precedes the first `## Version`, as it does at the tag. **Fifth instance,
  the same separator here (2026-11-27):** on `main` the `---` that closes Unreleased sat above two Documentation entries
  (4 and 5), found when a sixth was added; #684 put it back at the section's end. Relates [[conv-template-version-sweep]] (the
  sibling rule for the version sweep: re-derive, never carry the prior count forward).
  <!-- id: conv-changelog-from-tag-range | created: 2026-09-17 | last_used: 2026-11-25 | uses: 78 | tier: active | origin: 2026-09-17-183008 -->
- Add capability: function (`@PreLoad` + `TypedLambdaFunction`) → flow YAML →
  register in `flows.yaml` → `rest.yaml` mapping if HTTP-facing.
  <!-- id: conv-add-capability | created: 2026-06-20 | last_used: 2026-06-24 | uses: 2 | tier: core -->
- Watch serialization gotchas (Long↔Integer downcast — the in-house codec writes the smallest integer width, so it holds since
  ADR-0028; use `util.str2int/str2long`). (Wording refreshed 2026-10-09 at invariant re-verify — substance unchanged.)
  <!-- id: conv-serialization-gotchas | created: 2026-06-20 | last_used: 2026-06-24 | uses: 2 | tier: core -->
- **Declare a Memory Reference when a fact is CONSULTED to make a decision, not only when it is edited (Eric agreed,
  2026-09-04) — since agent-memory v4.42.1 the protocol states the rule, and this fact keeps the local history.** The rule:
  `memory/PROTOCOL.md` (*Maintain memory while working*: a fact is relied on when it shaped a decision) and `DECAY.md` §2; its
  review-time half is `REVIEW.md` step 6, *declaration gaps* (the window's commits first, v4.42.2). Raised upstream from this
  repo and the Rust port on 2026-10-04 and adopted the same day (upgraded here by #505 and #506), the path the RFC rule took
  ([[conv-proposals-not-in-adr-ledger]]). Local origin: `2026-09-04-011530.md` declared `(none)` while reasoning from
  `conv-telemetry-presentation-parity`, and the next refresh demoted that 42-use fact to `archive-candidate` (found by the
  2026-09-04 smoke test; both endangered facts are now `core`). Follow-up: [[step6-release-sweep-gaps]].
  <!-- id: conv-declare-consulted-references | created: 2026-09-04 | last_used: 2026-09-04 | uses: 1 | tier: core -->

- **A proposal is not a decision: raise it in `docs/arch-decisions/RFC.md` as `RFC-NNNN`, never
  as a `Proposed` ADR (Eric, 2026-09-18).** The ADR ledger is an **immutable journey of decisions**,
  so an entry is written when a decision is *accepted* — never before. A proposal may be reshaped,
  merged or withdrawn, and a withdrawn proposal is a non-decision that would otherwise sit in the
  ledger forever looking like one. `RFC-NNNN` and `ADR-NNNN` are separate sequences: a proposal does
  not reserve an ADR number, because proposals and decisions do not map one-to-one.
  **For a few hours this was a local override of the agent-memory protocol's wording** ("propose a
  newer ADR … and wait for human approval"); raised upstream the same day, it was adopted as protocol
  **v4.41.2** (`memory/PROTOCOL.md` now says the ledger records decisions only and work under
  consideration lives in `docs/arch-decisions/RFC.md` with `RFC-NNNN` ids) and then as the optional
  **governance pair** seed in **v4.42.0** (`ADR.md` + `RFC.md` skeletons; `.agent/schema.md` §RFC.md).
  So the rule is no longer ours alone — the tool states it; this fact records the local instance and
  its history. The register was renamed `proposed.md` → `RFC.md` and `P-NNNN` → `RFC-NNNN` on
  2026-09-18 to match (Eric: industry convention), and `RFC.md` is the upstream skeleton byte-for-byte
  — status vocabulary `Open · Parked · Promoted → ADR-NNNN · Withdrawn`, entries never deleted, newest
  first — which replaces the first register's remove-on-promotion table. The rule is also stated in
  the ADR ledger's own header and in `RFC.md` — and both files are packaged into the AI contract snapshot (PR #424, squash `5337ee30`), which **link-checks every relative link inside the snapshot**: that check is what turned #421's unpackaged `ADR.md → register` link into a red main. Anything under `docs/` but outside `docs/guides/**` that the snapshot must carry is enumerated in THREE places — the `ai-contract-provider` pom include set, `skill/files.list`, and `SkillSnapshotTest`'s fixed extras — so a new doc page that the ledger links to is a Java change, not a docs-only one. Superseded/Deprecated handling is unchanged — that is the
  *post*-decision stage and stays in `ADR.md`, marked in place, never deleted.
  Adopted in the same sitting that accepted the five ADRs left at `Proposed` (0013–0017), which is
  what exposed the gap: a status that means "not yet decided" had accumulated for a month across
  decisions that had in fact all shipped. Shipped as PR #421 (squash `92ced8cc`).
  **Raised upstream 2026-09-18 and adopted as agent-memory v4.41.2 the same day** (Eric's direction — keep the
  engine and the tool consistent) as a guidance-only change, with replacement wording for both
  clauses and the note that the sharper case is the one we did NOT hit: a *withdrawn* proposal has no
  correct status in an ADR ledger — `Superseded` implies a successor, `Deprecated` implies it was
  once in force, and both are false. Relates [[eric-code-changes-via-pr]] (the sibling rule for
  how a change reaches main).
  **Second instance, a link from a packaged test report (2026-11-14):** the rule covers a relative link added to ANY
  packaged page, not only the ledger. #628's addendum in the packaged Dynatrace certification report linked the new,
  unpackaged `test-reports/agent-loop-trace-lineage.md`, and `main` went red in `ai-contract-provider`: `SkillSnapshot`'s
  static initializer raises `Broken relative link`, which every test touching the class then reports as
  `NoClassDefFoundError`. The fix packaged the report in the three places (#629, squash `723963991`, MERGED 2026-11-14; one commit, one trailer).
  Guard: before a docs PR, check the pages the snapshot packages (the pom's include set) for new relative links, or run
  `mvn -o -q test -f system/ai-contract-provider/pom.xml`, which reproduces the failure in seconds.
  <!-- id: conv-proposals-not-in-adr-ledger | created: 2026-09-18 | last_used: 2026-09-18 | uses: 1 | tier: core | origin: 2026-09-18-221732 -->

- **Downstream secrets are compartmentalized: nothing that identifies a downstream adopter enters the open-source Mercury repos
  or their memory (Eric, standing instruction, 2026-09-30).** The family (`mercury`, `mercury-composable`, `mercury-python`,
  `mercury-nodejs`, `mercury-go`) is public, so customer or company names and brands, project and repository names, people's
  names, and other project-identifiable data (pilot lengths and dates, internal RFC or ticket ids, business-domain specifics,
  hostnames, cloud accounts) never appear in code, tests, docs, commit or PR text, or `memory/` (session logs, continuity, open
  threads, archives, ADR and RFC entries). A downstream brand name is never recorded in session memory or in any open thread.
  **Why:** an adopter's identity is confidential and `main` is append-only, so a leak cannot be quietly undone. **How to apply:**
  refer to "a downstream adopter" or "the field" (defined in `memory/instructions.md`); describe the technical need, not whose it
  was; generalize a domain-specific example (financial contracts, not the adopter's niche); read an input document from a
  downstream project as source material to scrub, citing it only as "a downstream design draft", never by path or repo name; scan
  the diff (and staged memory) for source-material identifiers before a commit or PR, and if one leaks, stop and tell Eric before
  pushing. Rule text: `memory/instructions.md` Core Rule 6. First applied the same day to two downstream drafts (RFC-0001 and
  RFC-0002 in the RFC register, PR #470); all five sibling checkouts scanned clean, tree and commit messages. **Extended
  2026-10-16 (Eric):** the field's INFRASTRUCTURE COST AND SETUP ISSUES - an API credit balance, cloud account setup, expired
  credentials, model access gating - are outside this open-source project's control, are escalated to the field admin, and are
  never logged here either, in memory or in docs; a record says what the project did and learned. The 2026-10-16 research
  record was redacted accordingly, the sprint-1 records in all four repositories generalized, and the full rule text with
  the clause copied into the Rust port's, both packs' and mercury-go's `memory/instructions.md` as their Core Rule 6 (Eric,
  2026-10-16) - the whole family carries it.
  Relates [[eric-code-changes-via-pr]] (how a change reaches main).
  <!-- id: conv-compartment-downstream-secrets | created: 2026-09-30 | last_used: 2026-09-30 | uses: 1 | tier: core | origin: 2026-09-30-164034 -->

- **The field's Sonar gate judges NEW code, and a round fixes the WHOLE report, because a pre-existing finding counts as new
  the next time its file is touched (the fifth to thirteenth rounds, 2026-10-12 to 2026-11-12; the earlier rounds are the
  archived `thread-sonar-*` threads). The rules, by finding:**
  - S1845 (Blocker): a field and a constant that differ only by case. Name a property-key constant `*_KEY` and a collection
    name `*_COLLECTION`; before renaming a field compare every field against every constant mechanically (lower-case both):
    `activeEnvironment` → `active` met `ACTIVE`, `types` met `TYPES`, `environment()` met `ENVIRONMENT`.
  - S125: a prose comment ending in `;`, or a `${...}` placeholder in javadoc, reads as code - end a comment with a period.
  - S6213: `record` is a restricted identifier even as a lambda parameter, a method or a test helper - grep new code for ` record(`.
  - S1450 / S3077: a field set in one method and read in a callback, or a `volatile` reference, is a final `AtomicReference`.
  - S6548 (Info): an intentional singleton carries `@SuppressWarnings("java:S6548")` and "Intentional singleton" in its javadoc.
  - Limits: S3776 cognitive complexity 15 per method; S5961 25 assertions per test method (a helper that asserts, such as
    `refusal()`, counts, and `assert x != null` → `assertNotNull(x)` adds to it); S103 120 columns.
  - S1168: a helper returns an empty array or an `Optional`, never null. S5778: one invocation per `assertThrows` lambda. S1192: a
    literal inside `List.of` counts against a constant. S6204: a loop that only maps is a stream, but `.toList()` is
    unmodifiable - where the list is later sorted, extended, handed to an application or changed by the data mapping use
    `new ArrayList<>(...)`, `Collectors.toCollection(ArrayList::new)`, `.sorted()` or `Stream.concat`, and a loop that reads the
    size of the list it fills stays a loop. S6035 `\\w`, S6353 `\\d`, S5998 a possessive quantifier on a repeated group.
  - S3358: a lambda in a ternary's branch that holds a ternary is nested - move the body into a method. S108: an empty
    `default -> { }` carries a comment. S5785 `assertNotNull` over `assertTrue(x != null)`. S1130: no `throws` the body cannot
    throw. S1221: a method named `equal` reads as a misspelt `equals`. A loop counting down with `i += by` for a negative `by` is
    flagged: pass the magnitude and write `i -= by`. S6885 `Math.clamp` (confirm min <= max). S3398: a private static method only
    a nested class calls moves into it. S6916 is NOT a false positive: a case body that is a lone `if` moves into a method the
    case calls, since Java 21 allows a `when` guard only on a pattern label. S6126: a `\n`-joined literal over several lines is
    a text block. S2095: a resource that lives as long as the application is a FIELD created by a method that returns it, closed
    by `onShutdown`. S2629: a method call passed as a log argument goes into a local first.
  - Kotlin: `require(...)` over if-throw, `map[key]` over `map.get(key)`, `?: throw` over `!!`, `Unit?` over `Void` for no output.
  - Java facts behind the IDE's findings: a `Boolean` is not a `Number`, so `instanceof Number && !(instanceof Boolean)` is dead
    code; an `instanceof` chain is a pattern `switch` with `when` guards; `keySet` plus `get` is `entrySet`; `setScale` takes a
    `RoundingMode`; a route name in javadoc is `{@code llm.chat}` and a package name in prose `{@code}`. A record nested in an
    interface is public, so a package-private type in its signatures (`Node` in `Expr` and `Selector`) is made public with a
    javadoc saying why - the fix that looked wrong and was right.
  - **Review the IDE's quick fixes against the sentence they replace:** its grammar fixes changed what 16 comments said ("may
    be null" to "maybe null", an instruction turned into a false statement, articles dropped, braces stripped, list items merged,
    a package name split); "boolean method is always inverted" renamed a method and left its javadoc; a class turned into a
    record renames its accessors, so ask who calls the type before writing an upgrade note (`TargetRoute` needed none). A
    refactor of an equality helper that a vector harness also compares with needs a fresh negative control.
  - False positives: "class never used" on a `@PreLoad` function; "envelop"; "resume" read as "résumé"; "never used" on a
    constant another module reads (the IDE scans one module). IntelliJ reports a `try` holding only a comment as empty (a helper
    that uses the resource keeps S2095 and S5778 satisfied) and cannot see a non-null proved in another method.
  - **The round of 2026-11-29 (the local scan before 4.12.31):** S6218, a record with an array component: hold the bytes in
    one small private record that overrides `equals`, `hashCode` and `toString` (`HotDeployment.FileContent`), so the records
    that carry it need nothing. S3415 on `assertEquals(expectedList, RECORDED)` where the actual is a `static final`
    collection a mock fills: never swap the arguments, read the actual through an accessor (`MockAgentTools.recordedCalls()`).
    S5961 on a multi-run scenario: one test per stage, each repeating the earlier runs without their assertions. The IDE's
    "value of parameter is always" is a constant; "may produce NullPointerException" on a registry accessor in a test is a
    helper that asserts non-null (`setOf`). Two more grammar fixes that changed the meaning ("its close" to "it's close", "a
    latest resolution" to "the latest resolution"), and a "dangling javadoc" that was a method's javadoc left behind when
    another method was inserted below it: move it, never delete it. The packs' half of the round is their
    `conv-kept-finding-says-why-and-rescan`: a finding kept on purpose says why on its line (`NOSONAR - <reason>`, the
    maintainer's ruling), and a round is re-scanned with the IDE's own analyzer run headless, its clean result
    trusted once the same run has reproduced the findings on the files as they were. Here the round is two pull
    requests, one per kind (#687 the dependencies, #688 the findings).
  Relates [[conv-library-pins-are-direct-dependencies]] (the Snyk half of the same gate).
  <!-- id: conv-sonar-gate-heuristics | created: 2026-10-12 | last_used: 2026-11-24 | uses: 36 | tier: archive-candidate | origin: 2026-10-13-001452 -->

- **A reactor build rewrites every example's `target/*.jar` in place, so an app running from one fails at the next class it loads
  for the first time (2026-10-22).** `mvn verify` repackages `examples/*/target/<name>-<version>.jar`. A JVM running from that jar
  keeps working on the classes it has already loaded, then throws `NoClassDefFoundError` (a `ClassNotFoundException` from Spring
  Boot's `JarUrlClassLoader`) for a class the jar does contain. Met when the Playground example ran from `target/` during an agent's
  reactor build: closing the browser tab sent the run's first WebSocket close frame (`WebSocketCloseStatus`), log4j then failed to
  print the error, and the Vert.x event loop thread died. **How to apply:** run an example from a copy of its jar outside
  `target/`. Before a reactor build, an agent checks for a running example (`pgrep -fl 'target/.*\.jar'`) and says so rather than
  rebuild under it. When a running app reports a missing class that its jar contains, compare the jar's change time
  (`stat -f %Sc`) with the error; the modification time is the reproducible-build timestamp, 1980. Normal close detection is
  sound (`Session ... closed (1000, ok)`, `SessionManagementTest`), and the idle check expires an unclosed session after 60
  seconds. Since 4.12.26 the WebSocket warning names the exception type.
  <!-- id: example-jar-rewritten-by-reactor-build | created: 2026-10-22 | last_used: 2026-11-25 | uses: 30 | tier: active | origin: 2026-10-22-232342 -->

- **A Node statement names the current Node.js LTS as the version to use and keeps the true minimum in brackets, and a CI
  action's Node runtime is moved by the action's own release (the maintainer, 2026-11-23; #665, squash `5a08d7313`, the
  twin of mercury #418 and its fact `node-version-statements-and-ci-runtime-rust`).** The six places that said "Node.js 18+" (the READMEs of
  `kafka-demo`, `lambda-example`, `sync-over-async-demo` and `api-playground`, the headers of `lambda-example`'s
  `sse-client.mjs` and of `fetch-swagger-ui.js`) say "Node.js 26 LTS (minimum 18)". A statement that names a maintained
  line stays: the AI companion broker's ">= 22" (`templates/starter-graph/scripts/`, the file the Rust repository
  carries byte for byte, so a change here is copied there) and the webapp build guide's "22.12 or newer". No script pins
  a Node version, and the test reports keep the versions they ran with. In CI a workflow does not choose an action's
  runtime: the action declares it, and `node24` is the newest GitHub offers (there is no `node26`), so a Node deprecation
  warning is cleared by the release of the action that declares the newer runtime: `actions/checkout@v7`,
  `actions/setup-python@v7`, `actions/upload-artifact@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v5`.
  **`setup-gradle` stays on v5 until the maintainer rules otherwise:** v6 moves the action's caching into a proprietary
  component, and its release notes say that upgrading accepts Gradle's Terms of Use for it. **How to apply:** when a Node
  line reaches end of life or a new LTS begins, update the stated version and keep the minimum the script's built-ins
  need; `agent-memory.yml` is installed by the agent-memory tool, so check its `actions/checkout` line after an upgrade.
  <!-- id: node-version-statements-and-ci-runtime | created: 2026-11-24 | last_used: 2026-11-24 | uses: 1 | tier: archive-candidate | origin: 2026-11-24-011921 -->

- **A help-page edit is not done until the Playground bundle is rebuilt and committed (2026-10-02; PR #491 squash `f9ddf3c7`; the Rust twin is mercury #346).** The Playground's help pages
  (`system/minigraph-playground-engine/src/main/resources/help/*.md`) are compiled INTO the webapp bundle (`webapp/src/data/helpContent.ts`, `import.meta.glob`), so an edit shows in the Playground only after
  `npm ci` (once) and `npm run release` in `system/minigraph-playground-engine/webapp` have written the bundle to `src/main/resources/public/` (under `assets/`) and the result is committed; only `index.html` goes
  elsewhere, becoming `template/playground.html`. This repo tracks the source maps too, so the new `index-*.js.map` goes in the same commit (the Rust repo ignores its maps). **CI never builds the webapp**, so nothing
  else catches drift: the bundle was last regenerated on 2026-09-23 (#456) while four `help graph-math.md` edits (#462 `CONDITION`, #467 the closed dialect, #471 `DECIMAL`, #480 the money loop) landed after it,
  and the Playground listed five statement types until #491. **The build is reproducible** (Node 22.12 with one harmless `react-router` engines warning): a rebuild of the unchanged sources reproduced every other
  committed file byte for byte, so a regenerated diff reads as the help text plus the `sourceMappingURL` comment (110 lines added, 8 removed in #491). The same PR added `DECIMAL` and `CONDITION` to the page's
  property list (the Rust help lists them) and corrected the webapp's scoped instructions (that scoped memory bank was retired on 2026-10-02; the rule's home is this fact and `webapp/docs/build-test-deploy.md`). **Any webapp source edit needs the release, a comment included:** the map embeds every source file, so it changes while the
  chunk and its hash stay put if only comments changed (#492: two comments in `helpContent.ts`, one map line). The regenerated bundle ships in the engine jar of the next release. NOT built: a CI step that
  rebuilds the bundle and compares it with the committed one, feasible because the build is reproducible; Eric has not asked for it. **Since 2026-10-02 the release has two targets**
  ([[playground-webapp-single-source]]): `npm run release:rust` or `release:all` also deploys the bundle and a mirror of the help pages into the sibling Rust repo, so a help edit is done when BOTH repos
  carry the result. **A bundler bump changes the bundle too (2026-10-21, #572):** Vite 8.1.5 → 8.3.5 moved Rolldown 1.1 → 1.2
  and changed every JavaScript chunk, its CommonJS interop helper included. A Dependabot PR cannot rebuild the bundle, so a
  maintainer pushes the rebuilt bundle onto that PR, A/B-tests the two bundles in a browser (the unit tests run against the
  source, never the bundle), and deploys the same files to Rust. **Run `npm ci` before a release when `node_modules` may be stale
  (2026-10-22):** it held Vite 8.1.5 against the lockfile's 8.3.5 after #572 was rebuilt in a worktree, and a build from it would not
  have reproduced the committed bundle; `npm ls vite` shows it. **A test-only dependency leaves the bundle alone, but its
  tests are then run by hand (2026-10-24, #589):** happy-dom 20.11.1 → 21.0.4 is the tests' environment, and no source the
  build reaches imports it, so no release was needed. No workflow runs the webapp tests, so a Dependabot merge of a test
  dependency has run none of them; after `npm ci`, `npm test` passed 490 of 490 on 21.0.4. `npm run build` alone writes only
  the ignored `dist/`, which compares with the committed bundle (`public/assets`, `template/playground.html`) and with the Rust
  copy, maps excluded, without touching a tracked file; both were byte-identical. Relates [[minigraph-dev-mode-app-shape]] (the deploy layout:
  only the entry page moved out of `public/`).
  **Applied 2026-11-26 (the fan-out failure fix, [[fan-out-first-failure-decides]]):** three help pages edited; a
  build of the sources reproduced every other committed file, and `npm run release` changed one chunk, its map and
  the entry page. The Rust mirror (`npm run release:rust`) waits for the twin.
  **Applied 2026-11-27 ([[math-text-value-one-value]]):** one help page edited; `npm run release` changed one chunk
  (`index-CHGht2_6`), its map and the entry page; `npm run release:rust` after the merge deployed the same chunk and
  the 45 help pages to the Rust repository for the twin.
  **Applied 2026-11-30 (the third-party notices, #693, [[conv-artifacts-state-their-own-license]]):** `build.license`
  adds one file to the bundle, `THIRD-PARTY-LICENSES.md`, and no chunk changes. When nothing may be downloaded,
  comparing `node_modules/.package-lock.json` with `package-lock.json` shows whether the installed packages are the
  locked ones, in place of `npm ci`; a build of the unchanged sources then reproduced the 16 files. The Rust mirror
  was deployed the same day on the maintainer's word, from the notices branch before its merge (mercury #434,
  merge `93482b0d`).
  <!-- id: help-edit-needs-bundle-release | created: 2026-10-01 | last_used: 2026-11-26 | uses: 39 | tier: active | origin: 2026-10-02-015208 -->

- **A library's `dependencyManagement` never reaches a consumer - a transitive version the library must control is a DIRECT
  dependency of that library, with the artifacts that declare the old one excluding it (Eric's fix, 2026-10-12; v4.12.24).** The
  4.12.23 Guava pin in `minimalist-kafka`'s `dependencyManagement` converged that module's own build and nothing else: Maven's
  nearest-wins in `twin-kafka`, the demos and every field application saw Confluent's Guava 32.0.1-jre two levels down and
  `platform-core`'s 33.7.2 three levels down, picked the old one, and the field's Snyk gate - one project per pom
  ([[snyk-retired-manifest-placeholders]]) - rejected the release on `twin-kafka`'s manifest. A direct dependency travels with the
  library and sits one level below it in every consumer, ahead of any transitive declarer. The shape: declare the version in the
  library that drags the old one in (`guava`, `failureaccess`, `tink` in `minimalist-kafka`), exclude it from the artifacts that
  declare it so ONE version appears in the tree, and keep `failureaccess` explicit at the version Guava itself declares - this is the
  SECOND Guava field incident; the first (4.6.2, archived `thread-guava-failureaccess-field-fix`) was a curated field resolver dropping
  the deep transitive node (`NoClassDefFoundError` on `InternalFutureFailureAccess`), so the pin stays even though plain Maven brings
  the artifact. `platform-core` declares no Guava (Caffeine is its cache; no source in the repo imports `com.google.common`). **The
  verification that holds:** `mvn install` the edited modules first (a consumer's tree reads the INSTALLED pom), then
  `mvn dependency:tree -Dincludes=<groups>` over the WHOLE reactor, counting versions - one of each - and the consuming modules' tests
  (the CSFLE round trip exercises Tink). A module's own clean build proves nothing about its consumers. **Two more cases
  (2026-10-21, the ASM/Vert.x/Netty fix):** (1) a direct pin that WINS still leaves the losing version in the verbose graph -
  `accessors-smart`'s ASM 9.7.1 stayed "omitted for conflict" under platform-core's 9.10.1 and IntelliJ's dependency scanner
  reported it - so exclude it from the artifact that declares it and check with `dependency:tree -Dverbose`; (2) every module's
  parent is `spring-boot-starter-parent`, whose BOM overrides a transitive version for each consumer, which is why
  `netty.version` is set in all 38 poms - and why `json-path` resolves 2.10.0 (Boot's) in 34 modules while platform-core
  declares 3.0.0. **Both ways round (2026-10-26, the Tomcat fix for 4.12.26):** Caffeine 3.3.1, declared in platform-core,
  reached no consumer (40 nodes stayed on Boot 4.1.2's 3.2.4) until `caffeine.version` joined `netty.version` in the 41 poms,
  and Gson had shipped that way in 4.12.26 (the nine poms without `gson.version` resolved Boot's 2.13.2, 20 nodes, under the
  2.14.0 the others set; now 2.15.0 in all 41); and an override written when it was ahead of Boot falls behind the next Boot - the Reactor BOM a pom imports itself
  (2025.0.7, which takes precedence over the parent's), `httpcore5.version` 5.4.3 and the literal `r2dbc-postgresql`
  1.1.2.RELEASE would each have held its library below Boot 4.1.2. So a Boot bump compares every property and pin the poms
  set with the new `spring-boot-dependencies` properties, and a library bump in platform-core asks whether Boot manages it.
  **A consumer's own pin hides an exclusion gap (2026-10-30):** the Guava pin five examples and lab modules kept after
  4.12.24 rewrote the Guava 32.0.1 that two Confluent encryption artifacts (`encryption-tink`, `dek-registry-client`)
  still declared to `version managed from 32.0.1`, so their verbose graphs looked clean while every application on
  `minimalist-kafka` saw it `omitted for conflict`. Removing the pins exposed it, and the exclusion went into
  `minimalist-kafka` itself. Before dropping a pin, compare `dependency:tree -Dverbose` with and without it. The same day
  `httpcore5.version`, equal to Boot 4.1.2's managed 5.4.4, was retired from its eight poms.
  **Applied 2026-11-29 (the Boot 4.2.0 round):** the comparison found the OpenTelemetry BOM and `commons-lang3` behind
  Boot and four property pins equal to it; the four were retired the same round on the maintainer's ruling, after
  the verbose trees were compared with and without them ([[conv-upgrade-check-java-baseline]]).
  Relates
  [[conv-template-version-sweep]] (the other reactor-wide sweep).
  <!-- id: conv-library-pins-are-direct-dependencies | created: 2026-10-12 | last_used: 2026-11-30 | uses: 12 | tier: active | origin: 2026-10-12-221919 -->

- **A dependency upgrade is checked against the Java baseline, never against the local JDK (2026-11-29).** The dev
  machine runs JDK 27 and the build targets 21, so a library compiled for a newer Java builds and tests green here and
  fails only in CI's Java 21 job or in the field. ClassGraph 6.0.2 was the case: the IDE offered it as the latest, its
  class files are major version 69 (its parent pom sets `maven.compiler.release` 25), `SimpleClassScanner` had been
  adapted to its API and the tests passed. **How to apply:** after a version bump, read the jar's class-file version
  (`javap -v -cp <jar> <class> | grep major`) or scan `BOOT-INF/lib` of the packaged applications: none above 65 while
  the baseline is Java 21, `META-INF/versions/` exempt; a library's major-version jump gets this check before any code
  is adapted to it; and a scan that reports "none" is trusted once it has been seen to catch one (the first run caught
  a stale `pg-example` jar). ClassGraph stays on the 4.8 line (4.8.200) until [[java25-baseline]]: 5.x needs Java 17
  and is the same multi-artifact line as 6.x. The same day's Spring Boot 4.2.0 round applied the comparison of
  [[conv-library-pins-are-direct-dependencies]]: two pins behind Boot moved to it (the OpenTelemetry BOM,
  `commons-lang3`), and `pg-example`, `api-playground` and the lab are built separately, since they are outside the
  reactor. **A property equal to what Boot manages is retired, not kept (the maintainer's ruling on #687, squash
  `8cbb23951`: "it is now managed correctly in spring-boot-parent bom"):** `caffeine.version`, `junit-jupiter.version`, `log4j2.version` and
  `kafka.version` left the poms, and `kotlin-example` dropped `kotlin.version` for Boot's 2.4.21 - kept, such a
  property holds its library at today's version when a later Boot moves on. A dependency still declared with
  `${kafka.version}` reads Boot's property, so the client and the embedded test broker stay on one version. The
  check before retiring: `mvn dependency:tree -Dverbose` over the reactor and each build outside it, before and
  after, with the unchanged commit run TWICE as the baseline (a first run differed from a second by a note on 33
  lines) - the trees were line for line the same but for `kotlin-stdlib`. Kotlin 2.4's Maven plugin compiles through
  a daemon that outlives the build (`kotlin.compiler.daemon`, default true). **The direct `zstd-jni` pin of the three
  Kafka modules went the same way the same day (#689, squash `7678f9f39`; the maintainer: "the following pin has no
  effect and you can remove it"):** kafka-clients 4.4.0 ships the fixed 1.5.7-17 itself, the verbose trees lost only the pin's own nodes, and
  no node of another version was left, resolved or omitted. What a pin did for a consumer on an earlier Boot moves
  into the upgrade note (it keeps `kafka.version` at 4.4.0), not into a dependency. Still equal to Boot 4.2.0 and
  in place, for the maintainer's ruling: the Reactor BOM a pom imports itself (35 poms), the forwarder's
  `otel.version`, the test-scoped `commons-lang3` literal, `platform-core`'s Caffeine literal and the test-scoped
  `junit-bom` literal (41 poms).
  <!-- id: conv-upgrade-check-java-baseline | created: 2026-11-30 | last_used: 2026-11-30 | uses: 1 | tier: working | origin: 2026-11-30-020048 -->

- **A YAML file is written to YAML 1.2.2, without the additional syntax of YAML 1.1; this engine's reader stays on
  SnakeYAML for the moment (the maintainer, 2026-11-29; #690, squash `5723c1aca`; mercury #432 and #433, merged).**
  Four rulings in one sitting. (1) The Rust engine follows this engine where the behaviour is the engine's own:
  `tracing: "true"` is on, as `RoutingEntry` reads a flag's text. (2) `yes`/`no` as a boolean need no support in
  Rust, Python or Node, "because yes/no as boolean is not documented as supported. It is just the Java YAML reader
  being more relaxed". (3) After reading both specifications: "In YAML 1.2, it drops some 1.1 quirks to make it
  compatible with JSON. Therefore, it makes sense to adhere to newer specs v1.2.2". (4) The recommendation is
  documented "so that developers and their AI assistants do not try to use the YAML 1.1 additional syntax. No need
  to change Java SnakeYAML library dependency for the moment." Measured through `ConfigReader` with SnakeYAML 2.7:
  `yes` and `on` are `true`, `010` is 8, `16_000` is 16000, `1:30` is 90, `0b101` is 5, `0o10` is text, an unquoted
  date is a `Date` whose text depends on the JVM's time zone. The Rust engine and the Node pack's library read
  YAML 1.2; the Python pack's PyYAML reads YAML 1.1 until its reader follows the core schema. **How to apply:** a
  guide, an example, a fixture or a template writes `true`/`false`, plain decimal numbers without a leading zero,
  and quotes around text that could be read as a boolean, a number, a date or null - never `yes`/`on`, `010`,
  `0o10`, `16_000`, `1:30`, `0b`, an unquoted date or the merge key; *Writing a YAML file: YAML 1.2.2* in the
  Configuration Reference is the page to point to, and the AI guides' checklists carry the item. "The Java engine
  does it" binds a port only where a guide or a shipped file states the behaviour: a port follows the engine's
  code, never its library's leniency. When a ruling hinges on a standard, lay out which version each runtime's
  library implements before asking: the answer to "keep the YAML 1.1 number spellings in the packs?" was "Keep
  them", reversed within the hour once that table was on the page. Moving this reader to a YAML 1.2 library would
  change how existing installations' files are read; it is a decision of its own, not taken.
  <!-- id: conv-yaml-1-2-2 | created: 2026-11-30 | last_used: 2026-11-30 | uses: 1 | tier: working | origin: 2026-11-30-072305 -->

- **A shipped artifact states its own license and identity, and carries the notices of what it compiles in
  (2026-11-30; #692, a contributor's, squash `9eb34b346`; #693, squash `b57f75c0d`; #694, squash `2a35b4a6c`; all
  MERGED the same day; the notices' Rust twin is mercury #434, merge `93482b0d`, MERGED the same day).** Every module's parent is
  `spring-boot-starter-parent`, and Maven fills a pom's missing `licenses`, `url`, `scm`, `developers` and
  `description` from the parent. So a library pom that declares none shows Spring Boot's license entry, project
  page, repository, developer and parent-pom description as its own to a reader that resolves the parent, and no
  license at all to one that does not - a downstream license scanner reported "unknown". The 22 library poms under
  `system/`, `extensions/` and `connectors/` declare a `<licenses>` block (Apache License, Version 2.0, `repo`)
  and, by the maintainer's ruling on the contributor's question ("add Mercury's own url, scm, developers and
  description"), `<url>` (the documentation site), `<scm>` (this repository), `<developers>` (Accenture Technology,
  as the language packs' package metadata says; no person) and a `<description>` of their own. The Playground
  bundle compiles in 92 npm packages under the MIT, ISC and BSD 3-Clause licenses, whose notices must accompany
  every copy: Vite's `build.license` writes them to `public/assets/THIRD-PARTY-LICENSES.md` beside the chunks, and
  `BundleNoticesTest` holds the committed bundle to it, since nothing in CI builds the webapp. **How to apply:** a
  new module under those three folders takes the five elements from a sibling pom and a description that says
  what it is; a child's `<licenses>` replaces the inherited list, so one entry; an empty `<developers/>` or
  `<scm/>` does not stop the inheritance and `<scm>` merges field by field, so all three fields are declared; no
  project-level `<organization>`, which would write `Implementation-Vendor` into every manifest; judge a metadata
  change by Maven's model builder on the effective pom, never by reading the file; the notices file is generated,
  never edited, and changes with a package compiled into the bundle; it has no second copy at the project root,
  since the notices travel with the bundle and a root file would travel with no artifact - the License section of
  the root README points to it (the maintainer, 2026-11-30: "Yes, add it"; #695, squash `ae10da184`). Publishing to Maven
  Central stays not planned (the thread on it was closed 2026-09-16 and is in the 2026-Q3 archive). Open:
  [[license-notices-loose-ends-20261130]].
  <!-- id: conv-artifacts-state-their-own-license | created: 2026-11-30 | last_used: 2026-11-30 | uses: 1 | tier: working | origin: 2026-11-30-195734 -->

## Blueprint  *(gap from Current State → Vision; `(blueprint)` threads serve `vision-mercury-composable`)*

- [ ] (blueprint) **AI agent orchestration ("graph engineering")** — the Active Knowledge Graph as the governed run-time for
  AI agents: LLM reasoning, MCP tools and inner-loop agents join graphs as wrapper-side functions (bounded-agency decision
  graphs; agent-as-node); suspend/resume is the human in the loop; CompileGraph and the promotion lifecycle are the governance
  answer ("governed nondeterminism", never a determinism claim). The engine core stays LLM- and vendor-free; adapters are
  functions ON the wrappers. Run-time complement to the design-time [[bp-ai-companion-llm-backend]]; builds on
  [[bp-polyglot-functions]]; compounds [[bp-graph-governance-lifecycle]]. Concept doc `draft-design-specs/ai-agent-orchestration.md`
  (Q1-Q8, E0-E4); direction ratified by Eric 2026-08-25. **Status framing (Eric, 2026-09-17): the graph-based AI SDLC is in its
  DESIGN phase** - the sole remaining Blueprint gap, deliberately long-horizon: an epic, not a task. **Reframed by Eric at the
  invariant walk of 2026-11-25: the Track 2 FOUNDATION IS DELIVERED - beyond the design phase (the agent loop ADR-0033, the
  audit store ADR-0035, the tools ADR-0036, a person in the loop RFC-0014, hot deployment ADR-0038, all driven live on both
  engines); the gap stays open for GROWTH - additional tools in future iterations - and the next sprint revisits the
  documentation because Track 1 and Track 2 are converging ([[docs-tracks-converging]]).**
  **Delivered so far.** E0 (2026-09-01, [[ot-agent-orchestration-e0]]): the support-triage graph on `llm.chat`, the first live
  graph.task-to-wrapper drive; re-driven 2026-10-01 with real Claude through both engines and both packs
  ([[llm-helper-certification-java]]). Q8's transport (2026-09-12, [[ot-streaming-return-route]]). **Sprint 1, AWS Bedrock
  (2026-10-13/14):** the helper's `bedrock` backend over the AWS credential chain (mercury-python #43/#44, mercury-nodejs
  #111/#112), driven live through IAM with negative controls first (the certification report, Scenario 8 and Finding 7); Bedrock
  has two surfaces (`llm.aws.api`: `mantle` or `runtime`) and per-model agreements; the concept's Q2 Bedrock half is done. The
  2026-10-14 hold for newer models was lifted 2026-10-29: the Claude API backend serves every current model. **The agent loop
  (RFC-0011, 2026-10-28 to 2026-11-05):** `llm.run` in the engines maps tool names to routes, the model turn and the MCP
  bindings in the packs, agent graphs asynchronous - shipped in Java 4.12.29 and Rust 4.12.30 ([[agent-loop-llm-run]]).
  **Sprint 3 "the live loop" (Eric, 2026-11-14):** WP1 the first live drive of `llm.run` through the new `order-assistant` graph on
  Haiku 4.5 and Opus 5.5 through both packs, negative control first (#624 merged; `docs/test-reports/agent-loop-live-drive.md`);
  RFC-0011 PROMOTED to ADR-0033 (#625, [[agent-loop-tool-names-map-to-routes]]); WP2 the MCP bindings in both packs
  (mercury-python #51, mercury-nodejs #118, merged); the engine-side drive with an MCP tool in a graph's catalog RAN the same
  day on the public Mermaid Chart MCP server (Eric's choice) through the new `diagram-assistant` graph (#626 MERGED, squash
  `f4c1c30f6`) - **sprint 3 COMPLETE**.
  **The trace lineage (2026-11-14):** the loop's trace is continuous from the engine's REST edge into both packs and back
  after the packs mirrored the engines' callee records (mercury-python #53, mercury-nodejs #120; the record
  `docs/test-reports/agent-loop-trace-lineage.md`, #628 squash `97c87145f`; [[pack-trace-records-engine-parity]]).
  **The packs' catch-up release SHIPPED 2026-11-16:** mercury-python and mercury-nodejs 4.12.30 on PyPI and npm, verified
  against their tags, carrying the loop contract, the Bedrock backend and the MCP bindings. **Sprint 4 is a design sprint
  (Eric, 2026-11-16):** the transcript audit store ([[transcript-audit-store]], RFC-0012: the working store's TTL as the
  transaction's expiry, a durable PostgreSQL-first store with a published schema, written by the pack per turn and
  queryable by trace id, correlation id and time) and the essential built-in tools ([[agent-essential-tools]],
  RFC-0013: files in a workspace and the web in an allowlist, as pack functions with published rows). Round 1 landed as #634
  (2026-11-16); Eric ruled on both 2026-11-17 (round 2): the audit is an asynchronous composable function behind a local
  event per turn, with an end-of-run integrity check in the same mailbox before the Redis record is released; the tool
  set gains `file.search`, and his knowledge-graph tools (openCypher over Bolt: schema, query, write, ingest - extract
  once, query many), a clock, `file.extract` and the reference-server recipes agreed the same day - both papers settled (#635
  merged 2026-11-17); **RFC-0012 BUILT and PROMOTED to ADR-0035 the same day** ([[transcript-audit-published-contract]]:
  mercury-python #59, mercury-nodejs #126, #639, #641, mercury #414, the drive #642); **RFC-0013 BUILT 2026-11-17/18
  (steps 1-5, all three repositories) and PROMOTED to ADR-0036 on 2026-11-18** ([[agent-tools-built-or-bound]]: the drives
  `agent-tools-live-drive.md`, the recipes `tools-from-mcp-servers.md`); the promotion of an AI graph through the governance lifecycle, his first theme of the
  day, stays queued behind them. **Sprint 5 opened 2026-11-24 (Eric): hot deploy and undeploy of graph sets (RFC-0017,
  [[hot-deploy-graph-sets]]) - the engine side of that promotion: a certified set uploaded to a running engine, gated and
  registered on every instance on demand through the set's own record, named after its main graph, removed by that name;
  design settled in five rounds the same day (the fourth: a task node
  names its function's provider with `server.url`, since the Event-over-HTTP map is static; the fifth: a deployment
  dialog in the Playground and two Node template scripts); BUILT on both engines (#673 to #677, mercury #424) and DRIVEN
  LIVE 2026-11-25 on one hot folder (`docs/test-reports/hot-deploy-live-drive.md`: every scenario held, three wording
  corrections, four follow-ups); PROMOTED to ADR-0038 on 2026-11-25 (#681) - the sprint's engine side is complete, and the
  promotion of an AI graph through the governance lifecycle has its mechanism.**
  **Research 2026-10-15/16 (Eric's direction), the rulings that hold:** a large payload travels OUT OF BAND (a reference to a
  blob in a shared store that the helper dereferences); a conversion's verdict is a LIST of per-block outcomes with their own
  confidence; not every block enters the graph and every later round reads the previous round's output; other formats need
  tools made available to the graph, and common tools and MCP are components of this epic. The first lab experiment showed
  the model's segmentation is the unstable part, so a DETERMINISTIC SEGMENTER owns block identity, and agreement across runs
  on stable ids is the determinism measure. **The document-ingestion lab itself is field research outside the repositories
  (Eric, 2026-11-14): its thread closed; its results return here only as engine or pack work.**
  **What it shares with the closed companion gap, and what it does not (Eric's clarification).** *Shared:* the authoring
  lifecycle - an AI SDLC graph is co-invented by human and AI in the Playground in dev mode, the same prototyping surface,
  reused rather than rebuilt. *Different:* what survives promotion. For the companion the AI is a **design-time** participant
  only; for AI SDLC **some nodes carry AI skills**, so after promotion those nodes reach an AI agent through gateways, MCP
  servers or other tools: the AI is in the **production execution path**. That is why this is a separate epic - the authoring
  pattern is solved and inherited; the runtime posture is the open problem - and why the engine core stays vendor-free with
  adapters as functions ON the wrappers: the gateway/MCP edge is where vendor specifics live.
  → serves: vision-mercury-composable
  <!-- id: bp-agent-orchestration | created: 2026-08-25 | last_used: 2026-11-25 | uses: 49 | tier: working | origin: 2026-08-25-213703 -->
## Open Threads

> Open Threads live **one per file** in `memory/open-threads/` (`thread-<id>.md`;
> filename = the thread's fact id) so concurrent thread work never merge-conflicts
> (v4.39.0). List that directory to see them; unchecked `- [ ]` threads are the live
> workstreams and never decay. Mark a completed thread `- [x]` in its file and leave
> it — the review sweeps it to the archive once older than `archive_window` sessions.
> Don't archive by hand. See `.agent/schema.md`.


## User Preferences

- **Release rhythm (Eric; established by 2026-07-25):** Claude Code prepares every release
  artifact — branch, version sweep, build verification, CHANGELOG, release notes — but
  never merges, tags, or publishes without Eric's explicit go-ahead for that specific
  step; PR-open and tag/publish are each individually gated. (Materialized into shared
  memory 2026-08-22: the smoke test found six session logs referencing this id while the
  fact lived only in an agent's personal store — a project-relevant working rhythm belongs
  in the shared layer.)
  <!-- id: eric-release-rhythm | created: 2026-08-22 | last_used: 2026-09-02 | uses: 29 | tier: core | origin: 2026-08-22-180334 | note: promoted to core 2026-09-04 (Eric): an operating preference that does not decay in relevance — and the sole User Preferences fact, so archiving it would fail the orientation question outright -->

- **Code changes go through a PR; memory-only commits may go straight to main (Eric, 2026-09-16).**
  Every code change gets a branch and a pull request, so CI runs and the change is reviewable — even
  a small, fully-verified one. Memory commits (`memory/`: session logs, continuity, threads) continue
  to land directly on main, which is the long-standing practice the protocol's own
  `git add memory/ && git commit` guidance assumes and which the history shows throughout.
  The ruling followed the one exception: `d351b2ab` (test fixtures reading their secret from the
  environment) was pushed straight to main because the instruction was "commit and push" and the
  branch was already main. It was locally green, but it bypassed PR CI — so the rule is now explicit
  rather than inferred from what happened to be convenient. Distinct from
  [[eric-release-rhythm]], which gates merge/tag/publish; this governs how *any* change reaches main.
  <!-- id: eric-code-changes-via-pr | created: 2026-09-16 | last_used: 2026-09-16 | uses: 1 | tier: core | origin: 2026-09-17-011049 -->

## Team / Members

(none recorded yet)
