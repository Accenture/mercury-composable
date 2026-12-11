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
- **latest_release:** v4.12.32 (2026-12-02 23:12:49Z — lock-step with Rust 4.12.32, the language packs staying at
  4.12.31: the field's Snyk fix for 4.12.31 - `commons-codec` 1.23.0, set by `commons-codec.version` in the ten poms
  that resolve the library ([[conv-library-pins-are-direct-dependencies]]) - with what was merged after that tag:
  the two findings of the field's Sonar scan in new code ([[conv-sonar-gate-heuristics]]), an `Authorization` value
  out of the mock's log and masked in the API fetcher's request-header log ([[log-credential-hardening]] follows),
  a synchronous `graph.extension` target under the node's deadline plus one second
  ([[flow-timeout-above-task-timeout]]), RFC-0019 in the register, the tests of
  [[snyk-code-medium-findings-answered]] and the CI cache key ([[ci-maven-cache-key-per-job]]); release PR #711
  squash `a4254c0c7` = tag = the main head at the tag; the GitHub release published, its notes the CHANGELOG
  section. **READ:** an application that depends on `minimalist-kafka` or `twin-kafka` and whose parent is
  `spring-boot-starter-parent` 4.2.0 sets `commons-codec.version` to `1.23.0` in its own pom; a graph that reads
  `{node}.header.request.authorization` gets `***`; a synchronous `graph.extension` target sees a `model.ttl` one
  second above the calling node's deadline, and a handler that tested the message for `Flow timeout` tests
  `error.code` for `408`. Sweep 52 build files / 119 plus the lab's three literals. Readiness: `mvn -o clean install`
  293 suites, 3,139 tests, 0 failures. The fix had passed the field's Snyk and Sonar rescan as a patched 4.12.31
  before the release (the maintainer, 2026-12-02). Rust 4.12.32 the same day (mercury #440 merge `8ec04217` = tag,
  the GitHub release published; its thirteen crates on crates.io at 23:35Z, as tagged). Origin
  2026-12-02-223444.md.
  **Prior releases, one line each (the full record is each origin log and the CHANGELOG; the version source stays the root pom.xml):**
  v4.12.31 (2026-12-01, lock-step with Rust 4.12.31 and the packs' 4.12.31: the Playground example's agent graphs with
  the hold path (ADR-0033, ADR-0035, ADR-0036, RFC-0014), hot deployment of graph sets
  [[hot-deploy-set-record-on-demand]], `graph.math` on text values and ternaries [[math-text-value-one-value]], a
  fan-out's first failure [[fan-out-first-failure-decides]], the month and year date plugins, Spring Boot 4.2.0
  [[conv-upgrade-check-java-baseline]], the license statements [[conv-artifacts-state-their-own-license]]; #699 squash
  `c3117185a`; 3,124 tests; driven live after the tag beside the Rust engine and through both packs; READ: a `DECIMAL`
  result with more than 6 decimal places is rounded unless its node sets `precision`, text that is not one number
  fails a number expression, a failing `for_each` element fails its node, `leader.election: true` needs the state
  resolver's conditional claim before a second instance; REJECTED by the field's Snyk gate on `commons-codec`
  1.22.1, the version Boot 4.2.0 manages, fixed in 4.12.32; origin 2026-12-01-023831) ·
  v4.12.30 (2026-11-05, lock-step with Rust 4.12.30: the Playground panel name [[playground-panel-name-meta]], the AI
  companion broker with `POST /subscribe` [[conv-one-copy-of-shared-tooling]], `websocket.idle.timeout` in seconds; #620
  squash `ea06d6bc`; 3007 tests; the field's Sonar rejected it on five new-code smells, closed by #622 without a new
  release; origin 2026-11-05-234314) ·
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
- **last_review:** 2026-12-06 | through 2026-12-06-051334.md (cadence and the maintainer's word: 10 sessions since
  2026-12-02-184959, the RFC-0019 sprint. 1 faded fact archived, `hot-deploy-set-record-on-demand`, whose
  decision is ADR-0038; 1 kept as a declaration gap, [[fan-out-first-failure-decides]], which the flow-timeout fix
  of 2026-12-01 relied on; 5 completed threads swept; the stalled-thread gate raised,
  [[close-stalled-threads-20261206]], for [[agent-loop-llm-run]] (48 sessions) and [[ask-a-person-channel]]
  (41); invariants not due (26 of 40);
  no new contradiction, [[lab-poms-scanned-by-snyk]] still waits for a ruling; the extensions list of
  `memory/instructions.md` gained `agent-loop` and `log-masking`. Live facts 63 -> 58; continuity 963 -> 943
  lines. Smoke test not run.)
  Prior: 2026-12-02 | through 2026-12-02-184959.md (on command: nothing archived or swept, five facts condensed,
  the contradiction [[lab-poms-scanned-by-snyk]] raised; lines 1,000 -> 949).
  Earlier reviews, each summarized in its own session log: 2026-12-01-023831 (1 faded fact archived on the
  maintainer's ruling), 2026-11-30-203747, 2026-11-25-053648 (the invariant gate
  raised and walked the same day), 2026-11-20-104438, 2026-11-18-094338, 2026-11-17-055029, 2026-11-14-074819 (the
  stalled-thread gate raised), 2026-11-13 (through 2026-11-13-030403; `clean-knowledge-design-over-engine-coverage`
  promoted to `core` by Eric), 2026-11-10-015436, 2026-11-04-050444 (the invariant gate raised), 2026-11-03-010235,
  2026-10-29-012834, 2026-10-24-030134, 2026-10-22-180311, 2026-10-22-012004, 2026-10-14-000312, 2026-10-11-034330,
  2026-10-09-032243, 2026-10-06-012541, 2026-10-05-230033 (the first step-6 declaration-gap run), 2026-10-02-185029,
  2026-09-28-230310 (smoke test 12/12), 2026-09-25-014100 (`instant-serialization` demoted from core and archived),
  2026-09-24, 2026-09-23 (twice), 2026-09-22.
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
  2026-09-16):** the Vert.x event loop only hands each event to a per-route mailbox, and a per-route
  virtual thread runs the ServiceQueue state machine *and* the elastic-queue spill I/O. There is ONE
  dispatch mode — there used to be two, because a carrier-pinning spill store had to run inline on
  the loop. So the loop is now reserved for handing off work, and a slow consumer's spill parks its
  own virtual thread instead of blocking every route that shares that loop. **Since 2026-12-10 the
  mailbox has no limit and the loop never waits for a route (ADR-0041, which supersedes ADR-0024; the
  maintainer's direction):** the bounded mailbox of 2026-07 made the loop wait when it was full, and the
  routes registered at start-up share one loop. See [[event-loop-never-waits-for-a-route]].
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
  <!-- id: otel-optional-service-and-negative-control | created: 2026-09-16 | last_used: 2026-12-11 | uses: 55 | tier: active | origin: 2026-09-16-193203 -->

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
  **Third instance (2026-12-04, the HTTP client's answer):** `AsyncHttpClient` is an interceptor that answers after
  its worker has returned, so its answer carried neither annotations nor span; it applies the `TraceInfo` it
  captured in `handleEvent` to every answer (`HttpClientTraceRecordTest`). For the same reason the worker's
  `exec_time` was the time to start the exchange: the answer carries the elapsed time, and for a call that is no
  request-response the client writes the record itself when it has its answer (`TraceInfo.deferRecord`,
  `HttpClientExecTimeTest`).
  **Fourth instance (2026-12-10, the Kafka notification's answer on delivery):** the same capture, and with it the
  live observer's scope, which is thread-bound too: `InvocationObservers.current()` on the worker thread,
  detached and resumed for the answer ([[kafka-notification-answers-for-itself]]).
  **The HTTP client hands over its observer's scope too (2026-12-11):** its answer, or the head of a progressive
  stream, leaves inside the hop's continuation, and a request refused on the worker thread is answered inside the
  hop itself (`HttpClientAnswerHopTest`).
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
  <!-- id: fan-out-first-failure-decides | created: 2026-11-26 | last_used: 2026-12-06 | uses: 3 | tier: archive-candidate | origin: 2026-11-26-223447 -->

- **A value rendered into a `graph.math` expression is one value where it lands, never more expression (a field
  report, 2026-11-27; #683 and #686, the Rust twins mercury #429 and #431, all MERGED the same day).** A
  `{selector}` is rendered into a statement before it is parsed, and a text value used to be inserted as written,
  so the evaluator parsed it as expression: an ISO date computed as a subtraction, `max(1,2)` gave `2`, a value
  carrying `>` turned a `COMPUTE` into a boolean, each without an error, on both engines. The rule,
  `ExpressionSource` (ADR-0031's rule for a JSONPath source applied to the math dialect): in a number expression -
  a `DECIMAL`, or a `COMPUTE` or `IF` without a comparison or boolean operator - a text value is the one number
  it spells, in any form the lexer reads as a number literal, and any other text fails the statement with a 400
  naming the selector and not the value; inside quotes the author wrote, a value is that literal's text, escaped;
  next to a `.` a text value is a name or digits; `true`, `false` and `null` as text keep their reading; a
  `COMPUTE`'s kind is decided by the statement as written. Other text is REFUSED, not quoted: quoted, a ternary
  test such as `{code} == 'A4352'` would work for an alphanumeric code and fail for an all-digit one, a failure
  that depends on the data. **A statement that carries a ternary is a number statement in a `COMPUTE` as in a
  `DECIMAL`** (the maintainer's ruling the same day): the branch's value, text one number or inside quotes, a
  boolean result refused by name; quotes make a string, not a text comparison - two strings that are both
  canonical numbers still compare as numbers. On the REST path a failed evaluation is logged at ERROR by the
  flow's exception handler; INFO only is a Playground session, where the failure goes to the person.
  **How to apply:** a statement that evaluates an expression renders it through `ExpressionSource` with its kind,
  never through `substituteVarIfAny`, which stays for `RESET`, `DELAY`, jump targets and mapping sources; a new
  place where data meets a grammar gets the same question - what is this value allowed to be here - before it is
  inserted; a probe over the values a caller can send (a date, a code, an empty string, an operator) is the test,
  and before documenting what a statement does with a construct, probe both evaluators.
  <!-- id: math-text-value-one-value | created: 2026-11-27 | last_used: 2026-12-04 | uses: 4 | tier: archive-candidate | origin: 2026-11-27-204450 -->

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
  **Extended 2026-11-27 (a field report; mercury-python #89, mercury-nodejs #150, the page #684):** every ingested
  node carries the label `_Ingested` with a uniqueness constraint on `(:_Ingested {key})`, because a database index
  belongs to a label and `graph.ingest` had matched a relationship's ends by `key` alone (150 relationships: 9.6 s
  on a graph of 180,000 nodes, about 30 ms with the index); the packs' continuity holds the rule
  (`graph-ingest-label-and-constraint`). **Extended 2026-11-30 (mercury-python #92, mercury-nodejs #153, the page
  #691):** no text that a model or a site writes decides how long a tool runs - a search by regular expression ends
  at `tools.file.search.timeout.ms`, a list or a search looks at 20,000 entries at most, a URL has one form of at
  most 8192 characters, `robots.txt` is read in a time bounded by its length, and a `tools.*` setting that is no
  whole number or no switch stops the pack's start (`conv-one-rule-and-a-bound` in the packs).
  <!-- id: agent-tools-built-or-bound | created: 2026-11-18 | last_used: 2026-12-04 | uses: 8 | tier: archive-candidate | origin: 2026-11-18-094338 -->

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
  <!-- id: transcript-audit-published-contract | created: 2026-11-17 | last_used: 2026-12-01 | uses: 4 | tier: archive-candidate | origin: 2026-11-17-094416 -->

- **Ask a person: the engine waits and the language pack delivers and collects - one message event to the
  installation's channels, one reply path through a signed resume link, and the main flow records (ADR-0039,
  accepted 2026-12-06 on the maintainer's word: "You can promote ask-a-person as ADR"; raised as RFC-0014; #722,
  squash `8d6ba83a0`, MERGED the same day).** An
  agent loop's wait - a marked write, or the ask row - is the graph's suspension, and the engines' loop changed
  nothing for it. `person.ask`, a function of the packs' `extensions/ask-person`, is called by the hold path
  before the suspend: it issues a signed, opaque, stateless ticket and sends one message (`approval`, `question`
  or `advice`) to the routes of `ask.channels`, knowing no channel. The link opens the wait and a GET never
  resumes; only a submit resumes, through the allowlist `ask.graphs`; a reply never starts a fresh run, since the
  resume node's gate answers a decision that finds nothing waiting with a 410. The main flow records every
  question, advice and answer in the `question` table and the channels only deliver; identity is `none` or
  `oauth2`, with no mode that trusts a gateway's header; the agent-question app with its React UI is one channel
  among equals. Declared as no part of the decision: the chat, mail and topic examples, which are not built; the
  live drive of the reply page's own sign-in, which is built; the loop carrying a decision into the turn's
  facts; the record's first expiry across a re-suspend; `llm.transcript.audit.instances`. Records:
  `docs/guides/ask-a-person.md` and the two live-drive reports under `docs/test-reports/`.
  **How to apply:** a new channel is a route that accepts the message event and buffers in its own medium,
  never a store or a reply path of its own in the main flow; a graph that waits for a person wires notify,
  checkpoint and suspend with a handler for a pack that is down, and gates its resume node; what the record must
  know is written at `person.ask` or at the reply endpoint, never by a channel; an engine gains no code for a
  channel. (ADR-0039)
  <!-- id: ask-person-engine-waits-pack-delivers | created: 2026-12-06 | last_used: 2026-12-06 | uses: 1 | tier: archive-candidate | origin: 2026-12-06-055953 -->

- **Credentials and personal data in the application log: a runtime masks what its own lines write by one set of
  rules, as a best effort, declares what it does not mask, and ships an elective filter for its logger (ADR-0040,
  accepted 2026-12-06 on the maintainer's word: "good to promote RFC-0019 to ADR", after a live drive of the
  four runtimes; raised as RFC-0019; #723, squash `42e3f97a2`, MERGED the same day).** The rules are the same in
  the two engines and the two language packs. The trace path of an inbound request is the method and the URI
  path. A URL written to a line, a trace annotation or a refusal passes through the runtime's public function,
  `Utility.maskUrl` here: `***` for a user id and password, no query string. The API fetcher's two header logs
  save `***` for four credential headers and the names of `fetcher.mask.extra.headers`. A refusal names the key
  and not the value. The trace record is written whatever the level says. `extensions/log-masking` is elective.
  The two vector files and the sample rule file are byte for byte the same in the four repositories. The
  evidence is each work package's failing test and the live drive of 2026-12-06, the released version of each
  runtime as the control (`docs/test-reports/log-content-live-drive.md`). Declared as no part of the decision:
  what the drive did not cover; the libraries' own lines; the ways out of a run that are not the log; what the
  filter does not reach. Records: the ADR, the design spec
  `draft-design-specs/log-credentials-and-pii-masking.md`, and the thread [[log-credential-hardening]].
  **How to apply:** a new line that writes a URL passes it through the function, and a new refusal names the
  key; a value that is written as it is gets a row or an item in *What the log holds, and what the engine masks*
  of the observability guide; no page and no entry promises a log without a credential; a change to the URL rule
  or to the masking rules is first a case in the shared vector file, in the four repositories; no detector of
  credentials or personal data enters an engine; a protocol that carries no user id and password in its URL -
  OTLP and MCP, the maintainer's ruling of 2026-12-06 - gets no refusal of its own. (ADR-0040)
  <!-- id: log-masks-best-effort-declared | created: 2026-12-06 | last_used: 2026-12-07 | uses: 2 | tier: active | origin: 2026-12-06-171610 -->

- **A flow's timeout is larger than the timeout of the task that waits for it (the maintainer, 2026-12-01; #705,
  squash `3434c6be6`, and the Rust twin mercury #439, merge `575a9800`, both MERGED the same day).** `graph.extension` gave a synchronous target's flow exactly the deadline the node
  waited for the answer, so two timers of one value raced: the node's wait (`Timeout for N ms`) against the
  target's flow (`Flow timeout for N ms`), both a 408, the message decided by a few milliseconds of scheduling.
  CI on `main` failed `ForEachFailureTest` on it once, on a commit that changed memory files only. The target's
  flow now runs under the node's deadline plus `TARGET_MARGIN_MS` - one second, the size of the HTTP client's
  grace over `x-ttl` - for a single call and for each `for_each` element; the node's wait always expires first,
  and the target's run ends by its own timeout a second later. **How to apply:** when one party waits for another
  under a deadline, the waited-for party's own timeout is the larger one, by a margin that scheduling cannot
  close, never the same value; a test that asserts a timeout's message tests which timer fires, so pin the
  relation - here the target answers with the `model.ttl` its flow runs under - and not a race's usual outcome;
  a failure on a commit that cannot have caused it is a race until shown otherwise. Not changed: the asynchronous
  path, whose wait is already the target's TTL plus its own margin, and the API fetcher's `x-ttl`, which another
  Mercury application's ingress takes as its own timeout.
  <!-- id: flow-timeout-above-task-timeout | created: 2026-12-01 | last_used: 2026-12-10 | uses: 3 | tier: active | origin: 2026-12-01-023831 -->

- **The event loop never waits for a route: each service route's messaging is independent, and flow control is
  a route's choice made at the sender (ADR-0041, the maintainer, 2026-12-10, after a field report; it
  supersedes ADR-0024).** A route has a mailbox without a limit, a dispatch virtual thread and a file FIFO of its
  own (the FIFO and the single dispatch mode are ADR-0024's, unchanged); the Vert.x consumer hands the event over
  and returns. **Why:** the routes an application registers at start-up share ONE event-loop thread
  (`VertxImpl.stickyEventLoop` picks the loop by the registering thread's id) - its functions, the flow engine,
  the actuator routes and `temporary.inbox` - the event bus queues a consumer's messages as tasks of that loop
  without a limit, and a sender is not on the loop. So the bounded mailbox of 2026-07 (1,024, the loop waiting
  when it was full) held every route, moved the backlog onto the loop's queue and slowed no sender. Measured with
  300,000 events of 2 KB sent to a route of five 10 ms workers: another route's slowest answer was 2,158 ms at
  1,024, 2,445 ms at 4,096 and 21 ms without a limit. `elastic.queue.dispatch.mailbox.size` is now the number of
  waiting events above which a route logs a warning, once a minute at most. #726, squash `50aea4890`, MERGED
  2026-12-10.
  **How to apply:** nothing that runs on the event loop waits on a route's state; a bound that makes a shared
  stage wait moves the backlog and bounds nothing, so back-pressure belongs where the sender is; an isolation
  check sends an unbounded fire-and-forget burst and not only a fixed number in flight, which is why the check
  of 2026-07-06 passed; the absence of Vert.x's blocked-thread warning rules nothing out; a test holds a route's
  dispatch through the `ServiceQueue(ServiceDef, ElasticQueue)` seam and pins that another route is served.
  **The mailbox stays (the maintainer, 2026-12-10: "We will keep the per-route mailbox for non-blocking
  operation"),** after a measurement of two designs without it: deleted, the manager's step and the backlog go
  back to the shared loop (1,254 ms, no heap saved), because Vert.x has no queue per consumer; with the step on
  the sender's thread the heap falls from 1.1 GB to 160 MB and `send` waits on the disk.
  **A limit per route that parks the sender is not built (the maintainer, 2026-12-11): the acknowledgement is
  the flow control, for a sender that waits for it,** and the guides say so
  ([[kafka-notification-answers-for-itself]]). The Rust engine keeps the setting as a capacity, where a full
  mailbox suspends the sender's own task.
  <!-- id: event-loop-never-waits-for-a-route | created: 2026-12-10 | last_used: 2026-12-11 | uses: 5 | tier: active | supersedes: elastic-queue-file-store | origin: 2026-12-10-222859 -->

- **`simple.kafka.notification` answers on delivery, for itself: its worker is free once the Kafka client has the
  record (the maintainer, 2026-12-10: "Answer on delivery", and after the benchmark, "have answer-on-delivery as a
  standard feature"; #727, squash `e87189feb`, MERGED 2026-12-11).** The function returned a `Mono` that ended on
  the broker's acknowledgement, and a worker waits for a function's `Mono` only for an event with a reply address,
  which every task of a flow has. So for a flow five workers published five records for each round of
  acknowledgements, 727 records a second on an embedded broker, while a call without a reply address ran at the
  Kafka client's speed and its failed delivery left no line, the `Mono` never being subscribed. The function is now
  an event interceptor, the HTTP client's shape: it hands the record over, returns, and answers a caller that gave a
  reply address from the client's delivery callback, an empty body or the failure as an error. The records in flight
  are bounded by the client's buffer and not by the workers. Measured, records a second before and after: a burst
  with a reply address 727 and 61,209; 64 awaited requests in flight 728 and 12,835; 500 in flight 725 and 55,439.
  **A setting was built and removed the same day:** the maintainer asked for `kafka.publishing.answer.on.delivery`
  "to balance delivery safety and publishing speed", read the code and the measurement, and ruled: "Based on the
  benchmark, I suggest that we remove the ... parameter". With the answer at hand-over the three rows were 60,203,
  40,998 and 51,352: faster only for a sender with few awaited requests in flight (my reading of the numbers, not
  his words).
  **How to apply:** a function that waits for something outside the engine - a broker, a peer - hands the work
  over and answers from the callback, and never holds a worker for the wait. It captures on the worker thread
  what the answer needs and cannot look up later: the `TraceInfo`, the start, and the observer's scope
  (`InvocationObservers.current()`, detached before the hand-over, resumed for the answer, abandoned when the
  function throws); it answers once, and it defers the trace record only for a call that is no request-response.
  A throughput figure names the caller's shape - with or without a reply address, a burst or a window of awaited
  requests - since one function measured 727 and 56,000 records a second by that alone. A setting that trades
  safety for speed is measured in every caller's shape before it is kept: here the safe behaviour reached the
  fast one's rate once the sender kept enough requests in flight, so the setting went. A line that is written
  where a `Mono` fails is written only when someone subscribes: log in the callback. An annotation that decides
  who answers is `@Inherited`.
  **The HTTP client got the observer half the same way (2026-12-11, #729, squash `9dfc37523`, MERGED 2026-12-11),**
  and two rules came out of it. An interceptor builds its answer as a worker does, the request's tags first and the
  body after them: `EventEnvelope.setTags` replaces every tag, a body's own `optional` and `json` among them, and
  without the request's tags the answer of a route in `invocation.observer.unlinked` has no caller's tag to keep. A
  function that sends more than one event to its caller - a stream - passes every one through
  `InvocationObservers.resume`: the continuation resumes once, so the first event is the answer and the rest are
  sent as they were. An answer that is sent on the worker thread, while the function still runs, goes through
  `InvocationObservers.reply` after the continuation is abandoned.
  **Ruled 2026-12-11 and documented (#728, squash `ae79fe83e`, MERGED 2026-12-11):** five workers stay - 20 publish
  about a seventh more for a burst and the same where a sender waits with few requests in flight; the producer is
  tuned in its template, with the Kafka client's defaults as the recommended values and one exception, `linger.ms=0`
  for a sender of one record at a time (143 records a second against 4,130; an inbound binding is such a sender),
  while a burst is faster with the default 5; and the answer is the flow control - whoever waits for it is paced, a
  `po.send` in a loop is not, and the engine gains no setting for it. The shipped templates stay as they are ("Docs
  are enough"): an installation that tunes a setting supplies a template of its own.
  **The Rust twin is mercury #454 (merge `16ba5ff2`, MERGED 2026-12-11).** There the function is no event
  interceptor, since a Rust interceptor cannot build a worker's answer: it hands the wait for the delivery to its
  worker as a future, `PostOffice::answer_later`, the Rust ledger's ADR-0020. The Rust producer template
  differs from this repository's on the maintainer's word (mercury #456, merge `5a8c8a02`): idempotent, with a
  publisher that replaces a producer which librdkafka has stopped, and `linger.ms: 0`. An idempotent librdkafka
  producer stops for good on a sequence error, where the Java client continues, and with it `0` was the faster
  setting for every sender that waits for its answers.
  <!-- id: kafka-notification-answers-for-itself | created: 2026-12-10 | last_used: 2026-12-11 | uses: 4 | tier: active | origin: 2026-12-10-233242 -->

## Conventions

- **Glance at GitHub's pre-filled squash-dialog title before confirming a squash-merge, and hand the title over so
  that it cannot go wrong (Eric's feedback, 2026-08-19; the guards grew out of eleven failed squashes to
  2026-11-14, each in its session log).** GitHub pre-fills the dialog from the commit or the PR title plus every
  commit's message, and a stray word, a stale title or a trailer per commit survives into the immutable commit.
  **What went wrong:** a leaked word in the title (#283); the handoff's preamble pasted into the title (#328); a
  PR's stale title when `gh pr edit` was refused (#571); the same `Co-Authored-By` line once per commit plus
  GitHub's own below a `---------` line (#586, #591, #595, #599, #605, #610, #628, and #572 and #698, Dependabot
  pull requests that needed a second commit); no trailer at all when it was left off the commits (#588); a `docs`
  title on a PR that had gained a behaviour change (#598).
  **The guards:** (1) the handoff gives the title on its own line in a code block, never inline after branch or
  commit metadata; (2) when the agent cannot update a PR's title, the handoff says that the title on GitHub is
  wrong and must be replaced in the dialog; (3) every commit keeps the trailer, and for a PR of more than one
  commit the handoff says to delete every trailer above the `---------` line; (4) a commit pushed onto an open PR
  re-sends the handoff for the current commit count; (5) a change of another kind goes in a PR of its own, so its
  title is right by construction; (6) a PR the agent opens with `gh` gets the handoff in the message that
  announces it, and a side session's PR needs the same; (7) for a contributor's PR the handoff also says what
  GitHub may add - a `Co-authored-by` line with the commit author's name and address when it cannot link that
  address to the PR author's account - and whether it stays is the maintainer's call in the dialog.
  **One commit per PR is clean by construction:** the twenty-six squashes this agent handed off from 2026-11-20
  to 2026-12-01 (#659 to #705) carry the title as handed off, and all but #698 one trailer. A follow-up that builds on a PR still open
  is a draft stacked on it, rebased onto `main` and amended to one commit once the first is merged (#703). Not
  chosen by Eric, and still the only fix by construction for a PR of several commits: squash the branch to one
  commit before the handoff, or set the repository's squash default to the PR title and description.
  Relates [[thread-otlp-export-retry]].
  <!-- id: conv-squash-title-prefill-check | created: 2026-08-19 | last_used: 2026-12-11 | uses: 170 | tier: active | origin: 2026-08-19-195244 -->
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
  repository. Corrected in both places via PR #411. **Four placement errors since (2026-10-21 to 2026-12-01; #575, mercury #391,
  #684 and #701 repaired them), and the checks they left:** an entry's heading lies between `## Unreleased` and the
  first `## Version`, and is added when it is missing; after an append at the end of Unreleased the `---` still
  directly precedes the first `## Version`; every released section diffs empty against
  `git show <its tag>:CHANGELOG.md`, run against the NEWEST tag; and before a `## Version` section is edited the
  remote is asked whether its tag exists (`git ls-remote --tags origin 'v<version>'`) - a merge message is not
  evidence that a release is untagged, and a section whose tag exists takes no edit, the change being an entry
  under Unreleased. Relates [[conv-template-version-sweep]] (the sibling rule for the version sweep: re-derive,
  never carry the prior count forward).
  <!-- id: conv-changelog-from-tag-range | created: 2026-09-17 | last_used: 2026-12-11 | uses: 106 | tier: active | origin: 2026-09-17-183008 -->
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
  - **The field's scan of 4.12.31 (2026-12-02, #710):** S2093 reports a `new` of a closeable type inside a `try`
    that has a `finally`, also when the `try` only guards a lock - a resource that outlives the block is created
    by a method that returns it (`StreamProducer.newResponder`), or the method keeps the finding with its reason
    (`PubSubManager.startProducer`). S3077 exempts primitives, enums, `String` and the JDK's immutable value types
    and reports every other `volatile` reference, sound double-checked locking included (`SkillSnapshot`). The
    "sonar.java.libraries is empty" warning is a scanner setting, not a finding in this code.
  - **The local scan of the RFC-0019 code (2026-12-06):** a deprecated call is answered from the library's
    source - `Log4jLogEvent.Builder.setThrownProxy` does nothing since log4j2 2.25.0, and `Message.getFormat()` is
    deprecated on the interface only, so the pattern is read from `ParameterizedMessage` and `MutableLogEvent`,
    as `JsonLogger` reads it. "Calls to boolean method are always inverted": make one call positive (a guard
    around an extracted method), never rename a compare-and-set. A helper that returns an `AutoCloseable` it does
    not own reads as a resource that is never closed: let the helper do the work and keep the object in a local.
    S5976, look-alike tests: one `@ParameterizedTest`, which needs `junit-jupiter-params` in test scope, under the
    name that the claims registry pins (`check-doc-canon.py` fails otherwise). A third grammar fix that changed
    the meaning: "a best effort" to "the best effort". #724, squash `b4f10c7a1`, MERGED 2026-12-07.
  Relates [[conv-library-pins-are-direct-dependencies]] (the Snyk half of the same gate).
  <!-- id: conv-sonar-gate-heuristics | created: 2026-10-12 | last_used: 2026-12-11 | uses: 55 | tier: active | origin: 2026-10-13-001452 -->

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
  <!-- id: example-jar-rewritten-by-reactor-build | created: 2026-10-22 | last_used: 2026-12-10 | uses: 56 | tier: active | origin: 2026-10-22-232342 -->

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
  <!-- id: node-version-statements-and-ci-runtime | created: 2026-11-24 | last_used: 2026-11-30 | uses: 2 | tier: archive-candidate | origin: 2026-11-24-011921 -->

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
  **Applied (each in its session log):** 2026-11-26, three help pages for the fan-out failure fix; 2026-11-27,
  one page for [[math-text-value-one-value]], with `release:rust` after the merge; 2026-11-30, the third-party
  notices (#693, [[conv-artifacts-state-their-own-license]]) - `build.license` adds `THIRD-PARTY-LICENSES.md` and
  changes no chunk, and comparing `node_modules/.package-lock.json` with `package-lock.json` stands in for
  `npm ci` when nothing may be downloaded; 2026-12-01, a security update of React Router (#698, mercury #435) -
  the lock file's diff shows what an install fetches, `npm ci --offline` names what the cache lacks,
  `mvn install` without `clean` leaves the old chunks in `target/classes`, and a release preparation reads the
  open alerts when it starts and again before it opens a pull request; 2026-12-01, three help pages for the
  request-header log (#703, mercury #438) with `release:all`, twice - the pages' rendering was checked with the
  webapp's own Markdown renderer run in Node, in place of a browser.
  <!-- id: help-edit-needs-bundle-release | created: 2026-10-01 | last_used: 2026-12-06 | uses: 51 | tier: archive-candidate | origin: 2026-10-02-015208 -->

- **A library's `dependencyManagement` never reaches a consumer - a transitive version the library must control is
  a DIRECT dependency of that library, with the artifacts that declare the old one excluding it (Eric's fix,
  2026-10-12; v4.12.24).** The 4.12.23 Guava pin in `minimalist-kafka`'s `dependencyManagement` converged that
  module's own build and nothing else: Maven's nearest-wins in `twin-kafka`, the demos and every field application
  picked Confluent's Guava 32.0.1-jre, and the field's Snyk gate - one project per pom
  ([[snyk-retired-manifest-placeholders]]) - rejected the release on `twin-kafka`'s manifest. The shape: declare
  the version in the library that drags the old one in (`guava`, `failureaccess`, `tink` in `minimalist-kafka`),
  exclude it from the artifacts that declare it so ONE version appears in the tree, and keep `failureaccess`
  explicit at the version Guava itself declares (a curated field resolver once dropped that deep node, 4.6.2).
  **The verification that holds:** `mvn install` the edited modules first (a consumer's tree reads the INSTALLED
  pom), then `mvn dependency:tree -Dincludes=<groups>` over the WHOLE reactor, counting versions - one of each -
  and the consuming modules' tests. A module's own clean build proves nothing about its consumers.
  **What the later rounds added (2026-10-21 to 2026-11-29, each in its log):** a pin that WINS still leaves the
  losing version in the verbose graph, where a scanner reads it, so exclude it at its declarer and check with
  `dependency:tree -Dverbose`; every module's parent is `spring-boot-starter-parent`, whose BOM decides a
  transitive version in each consumer, so a version this project controls is a property set in every consuming pom
  (`netty.version`, `gson.version`), and a version declared in `platform-core` alone reaches no consumer; an
  override written when it was ahead of Boot falls behind the next Boot, so a Boot bump compares every property
  and pin the poms set with the new `spring-boot-dependencies`, and a property equal to Boot's is retired
  ([[conv-upgrade-check-java-baseline]]); a consumer's own pin can hide an exclusion gap in the library, so before
  dropping a pin compare the verbose trees with and without it.
  **Boot's own managed version can be the one with the finding (2026-12-02, #708):** the field's Snyk gate rejected
  4.12.31 on `commons-codec` 1.22.1 (CVE-2026-124077; 1.22.0 and 1.22.1 alone are affected). No pom declares it:
  Boot 4.2.0 manages 1.22.1 where 4.1.2 managed 1.21.0, and it lowered a test dependency that asked for 1.23.0. The
  fix is `commons-codec.version` in the ten poms that resolve the library, test scope included, with an upgrade note
  for an application on that parent; the property is retired when Boot manages 1.23.0 or later. GitHub's advisory
  database and OSV did not list the CVE, so no alert that release preparation reads could show it; after a Boot
  bump, the managed versions that changed for libraries in our trees are worth a look in Snyk's database (my reading).
  Relates
  [[conv-template-version-sweep]] (the other reactor-wide sweep).
  <!-- id: conv-library-pins-are-direct-dependencies | created: 2026-10-12 | last_used: 2026-12-06 | uses: 16 | tier: archive-candidate | origin: 2026-10-12-221919 -->

- **A dependency upgrade is checked against the Java baseline, never against the local JDK (2026-11-29).** The dev
  machine runs JDK 27 and the build targets 21, so a library compiled for a newer Java builds and tests green here and
  fails only in CI's Java 21 job or in the field. ClassGraph 6.0.2 was the case: its class files are major version
  69, `SimpleClassScanner` had been adapted to its API and the tests passed. **How to apply:** after a version bump,
  read the jar's class-file version (`javap -v -cp <jar> <class> | grep major`) or scan `BOOT-INF/lib` of the
  packaged applications: none above 65 while the baseline is Java 21, `META-INF/versions/` exempt; a library's
  major-version jump gets this check before any code is adapted to it; and a scan that reports "none" is trusted
  once it has been seen to catch one. ClassGraph stays on the 4.8 line (4.8.200) until [[java25-baseline]]: 5.x
  needs Java 17 and is the same multi-artifact line as 6.x. `pg-example`, `api-playground` and the lab are built
  separately, since they are outside the reactor.
  **A property equal to what Boot manages is retired, not kept (the maintainer's ruling on #687, squash
  `8cbb23951`: "it is now managed correctly in spring-boot-parent bom"):** `caffeine.version`,
  `junit-jupiter.version`, `log4j2.version`, `kafka.version` and `kotlin-example`'s `kotlin.version` left the poms -
  kept, such a property holds its library at today's version when a later Boot moves on; a dependency still
  declared with `${kafka.version}` reads Boot's property. The direct `zstd-jni` pin of the three Kafka modules went
  the same way (#689, squash `7678f9f39`; the maintainer: "the following pin has no effect and you can remove it").
  The check before retiring: `mvn dependency:tree -Dverbose` over the reactor and each build outside it, before
  and after, with the unchanged commit run TWICE as the baseline (two runs differ by a note on some 33 lines). What
  a pin did for a consumer on an earlier Boot moves into the upgrade note, not into a dependency. Still equal to
  Boot 4.2.0 and in place, for the maintainer's ruling: the Reactor BOM a pom imports itself (35 poms), the
  forwarder's `otel.version`, the test-scoped `commons-lang3` literal, `platform-core`'s Caffeine literal and the
  test-scoped `junit-bom` literal (41 poms).
  <!-- id: conv-upgrade-check-java-baseline | created: 2026-11-30 | last_used: 2026-12-02 | uses: 4 | tier: archive-candidate | origin: 2026-11-30-020048 -->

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
  <!-- id: conv-yaml-1-2-2 | created: 2026-11-30 | last_used: 2026-12-06 | uses: 3 | tier: archive-candidate | origin: 2026-11-30-072305 -->

- **A shipped artifact states its own license and identity, and carries the notices of what it compiles in
  (2026-11-30; #692, a contributor's, squash `9eb34b346`; #693 `b57f75c0d`; #694 `2a35b4a6c`; #695 `ae10da184`;
  #697 `b65675f4e`; the Rust twin mercury #434; the packs' mercury-nodejs #154 and mercury-python #93; all MERGED
  by 2026-12-01).** Every module's parent is `spring-boot-starter-parent`, and Maven fills a pom's missing
  `licenses`, `url`, `scm`, `developers` and `description` from the parent, so a library pom that declares none
  shows Spring Boot's as its own to a reader that resolves the parent, and no license at all to one that does not -
  a downstream license scanner reported "unknown". Each library and helper module (under `system/`, `extensions/`,
  `connectors/` and `helpers/`, and the aggregator pom) declares the five elements - Apache License, Version 2.0;
  the documentation site; this repository; Accenture Technology as developer, no person; a description of its own -
  carries a committed copy of `LICENSE` in `src/main/resources/META-INF/`, and has the header on every main source;
  the exported skill states `license: Apache-2.0`. The Playground bundle compiles in 92 npm packages under the MIT,
  ISC and BSD 3-Clause licenses: Vite's `build.license` writes their notices to
  `public/assets/THIRD-PARTY-LICENSES.md` beside the chunks, the root README's License section points to it, and
  the packs' question UI bundle carries its notices the same way. Two tests hold it, since nothing in CI builds the
  webapp: `BundleNoticesTest`, and `LicenseStatementsTest` in `system/ai-contract-provider` for each module the
  root pom lists under the four folders; `CONTRIBUTING.md` tells a contributor.
  **How to apply:** a new module under those folders takes the five elements from a sibling pom and a description
  that says what it is; a child's `<licenses>` replaces the inherited list, so one entry; an empty `<developers/>`
  or `<scm/>` does not stop the inheritance and `<scm>` merges field by field, so all three fields are declared; no
  project-level `<organization>`, which would write `Implementation-Vendor` into every manifest; judge a metadata
  change by Maven's model builder on the effective pom, never by reading the file; the notices file is generated,
  never edited, and has no second copy at the project root. The root `LICENSE` and its 27 copies change in ONE
  commit, for the holder or the year: edited alone, the root file failed the guard on every module. The starter
  templates stay as they are (the maintainer: "The spring-boot-starter-parent is used for package management. It
  is fine to keep."), and the downstream contributor re-runs the scanner for each release.
  **The copyright holder (the maintainer, 2026-12-01): "Accenture is the organization. Accenture Technology is its
  technology arm."** A copyright line names Accenture Technology, in the family's five repositories; the
  organization - a GitHub owner, a pom's `<organization>`, "published by Accenture" - stays Accenture. Publishing
  to Maven Central stays not planned. Closed: [[license-notices-loose-ends-20261130]].
  <!-- id: conv-artifacts-state-their-own-license | created: 2026-11-30 | last_used: 2026-12-06 | uses: 7 | tier: archive-candidate | origin: 2026-11-30-195734 -->

- **Release version sweeps must include the starter templates (2026-09-11).** The Java
  sweep's grep must cover `--include=build.gradle` alongside `--include=pom.xml`: each
  `templates/*` module carries a standalone pom (literal engine versions, like the Snyk
  placeholders) AND a Gradle build with a single `def mercuryVersion = '<version>'`
  literal. Mercury artifacts are NOT on Maven Central — the templates' Gradle builds
  resolve engine artifacts from mavenLocal (the reactor `mvn install`), which is also why
  ci.yml's templates-gradle job installs the engine modules first. Since v4.12.8 the sweep
  is BUILD FILES ONLY (40 at that release): template READMEs and all guide prose use the
  `x.y.z` placeholder with an explainer line (Eric's direction — prose never needs a
  version bump again).
  <!-- id: conv-template-version-sweep | created: 2026-09-11 | last_used: 2026-12-06 | uses: 44 | tier: archive-candidate | origin: 2026-09-11-005808 -->

- **Retired Maven modules need placeholder manifests for Snyk (2026-09-01, Snyk team +
  Eric).** Snyk keys a project on repository+branch+manifest path and never retires it —
  deleting a module freezes its findings on the last resolved dependency tree, failing
  the security gate forever. A parentless dependency-free `packaging=pom` placeholder
  re-tests to an empty graph (zero findings). Live at `system/rest-spring-3/` +
  `examples/rest-spring-3-example/` (PR #305) with relocation metadata to the Boot-4 twins;
  **release version sweeps must include these non-reactor poms deliberately.** Relates
  [[stack-integration-spring-boot4]]. **Reactivated 2026-10-23:** a lab stays out of the root reactor, so it never
  needs a placeholder ([[conv-lab-outside-root-reactor]]).
  <!-- id: snyk-retired-manifest-placeholders | created: 2026-09-01 | last_used: 2026-12-02 | uses: 38 | tier: archive-candidate | origin: 2026-09-01-022524 -->

- **A lab or dev-machine tool stays out of the root reactor (Eric, 2026-10-23).** The field's static code analysis scans
  the modules the root `pom.xml` declares, registers each one, and keeps scanning it for good. A module listed there
  becomes a long-term field scan target, and removing it later needs a placeholder pom, the reason the Spring Boot 3
  placeholders stay ([[snyk-retired-manifest-placeholders]], archived). A module outside the root reactor is never
  scanned and needs no placeholder.
  **Seen 2026-12-02 - for Snyk that sentence does not hold:** the field's Snyk project list for 4.12.31 holds
  `lab-edge` and `lab-worker`, two of the seven projects that failed, so Snyk imports the lab's poms and they take
  every dependency fix the reactor's poms take (#708). Whether a retired lab module needs a placeholder is not ruled.
  **How to apply:** a lab gets its own aggregator in its folder, as `lab/dynatrace-oneagent/pom.xml` does. It lists by
  relative path the Mercury modules the lab uses, so Maven builds them from source instead of resolving the released
  version of the same number from `~/.m2`, and installs nothing. Its literal version joins the release version sweep.
  Before adding any module to the root reactor, ask whether it ships to the field's artifact repository.
  <!-- id: conv-lab-outside-root-reactor | created: 2026-10-23 | last_used: 2026-12-06 | uses: 18 | tier: archive-candidate | origin: 2026-10-23-215957 -->

- **A CI job that sets up Java with a Maven cache has a cache key of its own (2026-12-01; #707, squash `03993bce0`,
  MERGED the same day).** `actions/setup-java` keys the cache on a hash of the poms alone, has no restore keys,
  saves nothing on an exact hit, and an entry cannot be overwritten. Both jobs of `ci.yml` used that key, so the
  templates job - a few engine modules, done in a minute and a half - saved its 90 MB first and the reactor
  build's save was refused: from #357 (2026-09-10) the build downloaded most dependencies on every run, and a 502
  from Maven Central failed a docs-only pull request (#706). The build job's key is now the hash of every pom and
  the workflow file (`cache-dependency-path`); the templates job keeps the default key. Seen working on #707 and
  again on `main` with the key that #708's poms brought (402 MB, and 89 MB for the templates job). The maintainer
  on the failure itself: "if it is a maven download issue, it is a GitHub infrastructure issue. It happens
  occasionally. It is unrelated to our work." **How to apply:** a new job that resolves less than the reactor gets
  a key of its own or `cache-read-only: true`; to repair a shared key, change the larger job's key, never the
  smaller job's; `gh cache list` shows each entry's size, and the key can be reproduced from the tracked poms (the
  origin log says how); two builds that start cold at once save one entry, and the other's refused save is
  expected. Seen beside it and not changed: `kotlin-example` alone declares Surefire 3.2.5 (33 poms 3.6.0, ten
  3.5.4; Spring Boot 4.2.0 manages 3.6.1).
  <!-- id: ci-maven-cache-key-per-job | created: 2026-12-01 | last_used: 2026-12-02 | uses: 2 | tier: archive-candidate | origin: 2026-12-01-023831 -->

- **The ten Medium findings of the field's Snyk Code report are false alarms, and none needs a code change (the
  review of 2026-12-02; mine - the maintainer wrote "some are false alarms" and ruled on none).** Seven are CWE-113
  on a `setHeader` - `EventConsumer` 328 to 331 in `kafka-connector`, `KafkaFlowConsumer` 260 and 436, `HttpRouter`
  1091: the setter is `EventEnvelope`'s or `AsyncHttpRequest`'s, both strip CR and LF, also when an event is
  restored from the wire; cookies pass Netty's strict check; Vert.x refuses a header value whose line break would
  start a new header. `AppConfigReader` 118 (CWE-502): SnakeYAML 2.7 refuses a class tag by default.
  `ai-companion-broker.mjs` 327 (CWE-319): a developer's script on 127.0.0.1 only. `useSchemaPanel.ts` 414 (CWE-79):
  a download link, the text saved through a `Blob`. All ten lines predate 4.12.31. **How to apply:** the first eight
  are held by `HeaderAndYamlDefenceTest` in `platform-core` (#709, squash `d8364a70e`, MERGED), each seen to fail
  with its defence removed, so a green build answers them; for a new line of that kind, ask whose `setHeader` it is.
  <!-- id: snyk-code-medium-findings-answered | created: 2026-12-02 | last_used: 2026-12-02 | uses: 1 | tier: archive-candidate | origin: 2026-12-02-184959 -->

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
  **Delivered so far (each in its ADR, its test report and its origin log).** E0, the support-triage graph on
  `llm.chat` (2026-09-01, [[ot-agent-orchestration-e0]]; re-driven with real Claude through both engines and both
  packs, [[llm-helper-certification-java]]), and Q8's transport ([[ot-streaming-return-route]]). Sprint 1
  (2026-10-13/14): the helper's `bedrock` backend over the AWS credential chain, driven live through IAM with
  negative controls first - the concept's Q2 Bedrock half is done, and the Claude API backend serves every
  current model. The agent loop (RFC-0011 → ADR-0033, 2026-10-28 to 2026-11-14): `llm.run` in the engines maps
  tool names to routes, the model turn and the MCP bindings are in the packs, agent graphs are asynchronous
  ([[agent-loop-llm-run]]); sprint 3 drove it live through `order-assistant` and, with an MCP server's tool,
  through `diagram-assistant` (`docs/test-reports/agent-loop-live-drive.md`), and its trace is continuous from the
  engine's REST edge into both packs ([[pack-trace-records-engine-parity]]). Sprint 4 (2026-11-16 to 2026-11-18):
  the transcript audit store, RFC-0012 → ADR-0035 ([[transcript-audit-published-contract]]), and the essential
  tools for agent loops, RFC-0013 → ADR-0036 ([[agent-tools-built-or-bound]]). A person in the loop (RFC-0014,
  2026-11-19/20 → ADR-0039, 2026-12-06, [[ask-person-engine-waits-pack-delivers]]). Sprint 5 (2026-11-24/25): hot deployment of graph sets, RFC-0017 →
  ADR-0038 ([[hot-deploy-set-record-on-demand]]) - the engine side of an AI graph's promotion through the
  governance lifecycle, which stays queued as a theme. All of it is released by 4.12.31 on both engines and in
  the packs, and was driven live once more at that release.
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
  <!-- id: bp-agent-orchestration | created: 2026-08-25 | last_used: 2026-12-06 | uses: 51 | tier: working | origin: 2026-08-25-213703 -->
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
