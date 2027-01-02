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
- **latest_release:** v4.12.33 (2026-12-11 04:49:45Z — lock-step with Rust 4.12.33 and with the language packs'
  4.12.33, which moved from 4.12.31: credentials and personal data in the application log, ADR-0040
  ([[log-masks-best-effort-declared]]); the event loop that never waits for a route, ADR-0041
  ([[event-loop-never-waits-for-a-route]]), with the Kafka notification that answers on delivery
  ([[kafka-notification-answers-for-itself]]); the HTTP client's trace - its annotations and span, its
  `exec_time`, its answer inside a live observer's hop; ADR-0039 ([[ask-person-engine-waits-pack-delivers]]);
  the transcript audit schema page on a single call. Release PR #731 squash `33f70b6a9` = tag = the main head
  at the tag; the GitHub release published, its notes the CHANGELOG section. **ACTION:** an Event-over-HTTP
  target or a `server.url` that holds a user id and a password is refused - the credential goes into the
  entry's `headers` or `server.header[]`. **READ:** a trace path holds no query string, and a URL in a line
  holds neither a query string nor a user id; a graph that read a `Cookie`, `Set-Cookie` or
  `Proxy-Authorization` value from the fetcher's header logs gets `***`; the trace record is written whatever
  the level says; code that calls `SimpleKafkaNotification.handleEvent` itself passes an `EventEnvelope` and
  receives no `Mono`; `elastic.queue.dispatch.mailbox.size` is a warning level, and `dispatch mailbox full`
  became `dispatch mailbox holds`; the record of `async.http.request` gains `annotations.destination` and
  `span_id`, and its `exec_time` is the upstream call's. Sweep 53 build files / 121 plus the lab's three
  literals. Readiness: `mvn -o clean install` 313 suites, 3,246 tests, 0 failures. The family the same day,
  each tagged and released on GitHub: Rust 4.12.33 (mercury #457, merge `52e28edc4`; fourteen crates,
  `mercury-log-masking` new among them), mercury-python #113 (merge `2f523a240`) and mercury-nodejs #167
  (merge `64f924c13`). Published by the maintainer and read from the registries, each equal to its tag: the
  fourteen crates at 05:05Z, PyPI at 05:06Z, npm at 05:11Z. Origin 2026-12-11-042647.md.
  **REJECTED by the field's Snyk gate (2026-12-11)** on two high findings in versions this project sets:
  `netty-codec-http3` 4.2.21.Final (CVE-2026-147430) and ClassGraph 4.8.200 (CVE-2026-145564). The fix is #732
  (squash `a144df2a8`, MERGED 2026-12-11): Netty 4.2.22.Final in the 44 poms and in the templates' Gradle builds,
  ClassGraph 4.8.201; no release is prepared. Origin 2026-12-11-164930.md.
  Two Snyk Code findings of the same gate, 2026-12-11: #734 (squash `0ccf296b7`, MERGED the same day) - a test's
  sample address under no `user` key (CWE-798), the one that stops the pipeline - and #735 (squash `0af19129e`, MERGED the
  same day) - a draft's OpenAPI file name by the graph-id rule, out of the review of a CWE-79
  finding that is not exploitable as reported
  ([[finding-answered-for-every-input-of-its-line]]). Origin 2026-12-11-200620.md.
  **Prior releases, one line each (the full record is each origin log and the CHANGELOG; the version source stays the root pom.xml):**
  v4.12.32 (2026-12-02, lock-step with Rust 4.12.32, the packs staying at 4.12.31: the field's Snyk fix for
  4.12.31 - `commons-codec` 1.23.0 by `commons-codec.version` in the ten poms that resolve the library
  [[conv-library-pins-are-direct-dependencies]] - the two findings of the field's Sonar scan in new code
  [[conv-sonar-gate-heuristics]], an `Authorization` value out of two log lines, a synchronous `graph.extension`
  target under the node's deadline plus one second [[flow-timeout-above-task-timeout]], RFC-0019 in the
  register; #711 squash `a4254c0c7`; 3,139 tests; the fix had passed the field's Snyk and Sonar rescan before
  the release; READ: an application on `spring-boot-starter-parent` 4.2.0 that depends on `minimalist-kafka`
  or `twin-kafka` sets `commons-codec.version` to `1.23.0`, a graph that reads
  `{node}.header.request.authorization` gets `***`; origin 2026-12-02-223444) ·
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
- **last_review:** 2026-12-25 | through 2026-12-25-224025.md (on the maintainer's word, "Run the review", 10
  sessions after the last, which is the cadence. No fact had faded past the window, so none is archived; 2
  completed threads swept, `hot-deploy-redis-store` and `redis-clients-both-topologies`, closed 24 and 21
  sessions before; invariants not due again, 37 sessions of 40, the gate [[reverify-invariants-20261218]]
  still open and given the Vision's line of 2026-12-25; the open gate [[close-stalled-threads-20261218]]
  brought up to date - [[docs-tracks-converging]] (90), `pack-interceptor-answer-trace-context` (69) and
  [[llm-chat-attachments]] (50) wait there, and [[java25-baseline]] (48) and [[lab-poms-scanned-by-snyk]]
  (48) are added; no new contradiction. Live facts 54 -> 52; continuity 1,029 -> 1,030 lines.
  Smoke test not run. The gate was walked and closed the same day (2026-12-25-225030.md): three threads closed,
  two re-affirmed, and two facts brought back from the archive to be reworded by the ruling on a lab's poms.)
  Prior: 2026-12-24 | through 2026-12-24-042511.md (on the maintainer's word and cadence: no fact had faded;
  1 completed thread swept; [[llm-chat-attachments]] added to the stalled-thread gate and
  `bp-agent-orchestration` left it; live facts 54 -> 53; lines 966 -> 968).
  Prior: 2026-12-18 | through 2026-12-18-210824.md (on the maintainer's word: 3 faded facts archived after
  the commit and log checks found no undeclared use - `conv-template-version-sweep` and
  `conv-lab-outside-root-reactor`, rules for a release and for a new module that return when a session
  declares them, and `finding-answered-for-every-input-of-its-line`; 2 completed threads swept;
  `bp-agent-orchestration` added to the stalled-thread gate; live facts 55 -> 50; lines 953 -> 909).
  Prior: 2026-12-18 | through 2026-12-18-165459.md (cadence: 3 faded facts archived, 4 completed threads
  swept, the archive index given the ADR number of every archived fact that a ledger entry formalizes,
  `pack-interceptor-answer-trace-context` added to the open stalled-thread gate; live facts 57 -> 50; lines
  960 -> 869).
  Earlier reviews, each summarized in its own session log: 2026-12-18-012805 (3 faded facts archived, 1 kept
  after a declaration gap, 4 completed threads swept, the invariant gate and the stalled-thread gate
  raised), 2026-12-11-033207 (8 faded facts archived, 5
  completed threads swept, the stalled-thread gate raised and closed the same day - one thread closed, two
  re-affirmed), 2026-12-06-051334 (1 faded fact archived, 1 kept as
  a declaration gap, the stalled-thread gate raised and closed the same day), 2026-12-02-184959 (on command:
  five facts condensed,
  the contradiction [[lab-poms-scanned-by-snyk]] raised), 2026-12-01-023831 (1 faded fact archived on the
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
- **last_invariant_check:** 2026-12-18 | 2026-12-18-013346.md (GATE RAISED, THE WALK PENDING - the review of this day found the
  re-verify due, 52 sessions after the walk of 2026-11-25 against a cadence of 40, and raised
  [[reverify-invariants-20261218]]: the maintainer walks the 20 `core` facts and the Vision, and the review
  invalidates nothing itself. Cadence 40.)
  Prior: 2026-11-25 | 2026-11-25-054937.md (COMPLETE — Eric walked the 20 `core` facts and the Vision (the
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
  <!-- id: otel-optional-service-and-negative-control | created: 2026-09-16 | last_used: 2026-12-26 | uses: 68 | tier: active | origin: 2026-09-16-193203 -->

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
  <!-- id: log-masks-best-effort-declared | created: 2026-12-06 | last_used: 2026-12-26 | uses: 19 | tier: active | origin: 2026-12-06-171610 -->

- **Hot deployment without a shared volume: a deployment store holds the hot-deployed graph sets in Redis, a
  change is committed there before it is served, and every instance follows the store (ADR-0042, accepted
  2026-12-18 on the maintainer's word: "Please promote RFC-0021 as ADR", after the build in both engines and
  the live drive; raised as RFC-0021; the promotion is #755, squash `cc854c071`, MERGED the same day; the
  Rust twin of the recommendation's texts is mercury #467, merge `5b534fd9`).** `graph.hot.store` names the durable copy:
  `folder`, the default, is ADR-0038's hot folder; `redis` is a store that the elective extension
  `minigraph-deploy-redis` installs, the Rust crate `mercury-minigraph-deploy-redis` its twin. **The
  recommendation (the maintainer, 2026-12-18): the folder for local development and tests, the deployment
  store for production**, since it follows the cloud-native principle that a pod's local storage is ephemeral
  and needs no network file system and no shared persistent volume. The store is three hashes that never
  expire and one channel, `graphset:{<namespace>}:records`, `:packs`, `:owners` and `:events`. A deployment
  is staged and gated, then committed with its announcement by one script, then registered. An instance
  confirms an announcement against the store, reconciles at its start and at every subscription, and never
  removes a set by itself: `delete` and `sync` are the two removals. A store that cannot be reached refuses
  the call with 503 and the reason, and the instances keep serving. One switch, `graph.hot.deploy`. The record
  is `docs/test-reports/hot-deploy-store-live-drive.md`; the design is section 9 of
  `draft-design-specs/hot-deploy-undeploy-graph-sets.md`.
  **How to apply:** nothing reads the store on the request path; a change to a key, to the record, to the
  announcement or to one of the two scripts is a change of the contract that the Java and the Rust engine
  share, so it is made in both and the scripts' digests are pinned again; a limit of the design is declared
  in the guide's design rules and not engineered ([[clean-knowledge-design-over-engine-coverage]]); a page
  that describes the two modes says which one is for production; a drive of a set runs its main graph, since
  a set's other graphs are private and answer 404; the health function reports what the last reconcile found,
  and the list reads the store; what the subscription knows is one value that the health function reads once,
  and it counts the subscriptions, so that a reconcile that ends after its subscription was lost changes
  nothing - held in three fields, a 503 could come without its reason (#760, squash `352067150`; mercury
  #470, merge `f5e55398`; both MERGED 2026-12-18). Not ruled: a record removed in the store by hand leaves the set's package and
  ownership entries there, and a sync does not clear them ([[deployment-store-record-removed-by-hand]]).
  (ADR-0042)
  <!-- id: deployment-store-commit-then-follow | created: 2026-12-18 | last_used: 2026-12-23 | uses: 4 | tier: archive-candidate | origin: 2026-12-18-180029 -->

- **Every Redis client of the family supports a regular Redis with replicas for failover and a Redis Cluster
  for sharding (the maintainer, 2026-12-18: "for consistency and deployment to different cloud operators, all
  redis client in the mercury repos (Java, Rust, Python and Node) should support both regular Redis with
  replicas for failover and Redis cluster for sharding").** In this repository the shared
  `extensions/redis-connection` module is the one place that opens a Redis client: `RedisBackendFactory`
  chooses a regular or a cluster client from `redis.cluster.detect` and `redis.cluster.mode`, and the cache,
  sync-over-async, the deployment store and - since #757, squash `b9d674c59` - the graph state store connect
  through it. The shared connection follows a failover that swaps the roles under an open connection: a
  `READONLY` reply resets it and the refused command is sent once more (#758, squash `db8e76900`). The
  survey of 2026-12-18 found four modules outside the rule: the state store here and in the Rust port, and
  the transcript store of each language pack's LLM helper.
  **How to apply:** a module that needs Redis depends on `redis-connection` and builds its backend from a
  `RedisConfig`; it opens no client of its own. Every operation is one command on one key, or one script
  whose keys share a hash tag, so no command spans two slots; a `MULTI/EXEC` transaction is not available
  on the shared command interface, and a script takes its place. A module's suite can be pointed at a server
  that is already running (`-Dstate.test.redis`, `-Ddeploy.test.redis`), and a change to a Redis client is
  run on a cluster and on a primary with a replica in containers, with a standalone client forced onto the
  cluster node as the control (`-Dredis.cluster.detect=off -Dredis.cluster.mode=false`). A failover is
  probed in four forms - connections dropped, a role swap with the connection left open, a manual failover
  of a cluster shard, a cluster master stopped - since they fail differently: on 2026-12-18 only the role
  swap failed, with `READONLY` on every write. The refusal has more than one form, and a rule is built on
  what a server answers, not on what a test double does: a plain write is refused with `READONLY`; a script
  is refused at its first write, with `READONLY` from Redis 7 on and inside `ERR Error running script` on
  an older server (#759, squash `144f067cf`, MERGED 2026-12-18); a write queued in `MULTI` is refused and the block is discarded at `EXEC`. In
  each case nothing was written, which is why the refused operation may be sent once more. A test that
  swaps the roles of two embedded servers starts with the same data on both: `REPLICAOF` returns at once
  and the old primary takes over the new primary's data 4 to 105 ms later, so a read there of what was
  written to it alone holds only until that sync ends (`ReadOnlyFailoverTest` failed a build that way, as
  1 of 150 replays did; the fix is #782, squash `e19f389b2`, MERGED 2027-01-02). The rollout is
  complete: the four modules are on `main` since 2026-12-18 - #757 here, mercury #469, mercury-python #119
  and mercury-nodejs #173 - and the closed thread is [[redis-clients-both-topologies]].
  Each pack declares the client it is run with, on the maintainer's word of 2026-12-18 ("update these
  dependencies and rerun live drives"; "Keep 8 and above"): redis-py 8 in the Python pack's `redis` extra
  (mercury-python #120, run with 8.2.1) and version 6 of the `redis` package in the Node.js pack
  (mercury-nodejs #174, run with 6.4.0).
  <!-- id: redis-clients-regular-and-cluster | created: 2026-12-18 | last_used: 2026-12-22 | uses: 4 | tier: archive-candidate | origin: 2026-12-18-190740 -->

- **Ask a person, the protocol: the engine asks over a topic and is resumed through a signed link, and gateways
  deliver, collect and record (ADR-0043, accepted 2026-12-25 on the maintainer's word: "promote RFC-0022 as ADR
  since live drive is successful"; raised as RFC-0022; it supersedes ADR-0039, which moved to the ledger's
  archive; the promotion is #773, squash `527cceb91`, MERGED the same day).**
  The engine owns the wait. The elective extension `ask-person`, with the crate `mercury-ask-person` as its
  twin, holds `ask.person`, `ask.answer` and `notify.person`, each reached with `graph.task`. `ask.person`
  publishes one question in the format `ask-person/1` to a topic through a publish route and issues a signed,
  stateless token; the resume link is the graph's own endpoint; `ask.answer` verifies a reply, publishes the
  answer to the notify topic and hands it to the graph, and the first reply wins. A gateway is a trusted
  application that reads both topics under a consumer group of its own: the Inbox dashboard of the packs keeps
  the record, and the Simple inbox of the engines writes each question as a file of commands. The language
  packs know nothing of suspend and resume. One question for each suspension is enforced by
  `x-iteration-index`. Records: the ADR, `docs/test-reports/ask-person-protocol-live-drive.md`,
  `draft-design-specs/ask-a-person-protocol.md` and the guide `docs/guides/ask-a-person-protocol.md`.
  **How to apply:** the engine core learns nothing of the extension, and the extension links no Kafka client;
  the token is in the published question alone, never in a model, a log line or a refusal; a gateway marks a
  question answered on the answer message, never on a 2xx; a change to the token, to a message or to what a
  function refuses is first a case in `ask-person-vectors.json`, written by its generator, in both engines,
  and a change to what the Simple inbox writes is first a case in its vector file; a limit of the design is
  declared in the guide's design rules and not engineered ([[clean-knowledge-design-over-engine-coverage]]);
  a page says that the protocol is not released until a release carries it, and that ADR-0039's extensions
  stay in the packs until their retirement, which waits for the drive of the Inbox page
  ([[playground-ui-modules]]); a drive creates its topics before the applications start. The open work is
  the thread [[ask-person-protocol]]: the retirement. The `comment` type is on `main` in both gateways -
  the Simple inbox since #774, the Inbox dashboard since mercury-python #125 and mercury-nodejs #179, with
  its two contract pages at schema version 2 since #775. (ADR-0043)
  <!-- id: ask-person-engine-asks-gateways-deliver | created: 2026-12-25 | last_used: 2026-12-26 | uses: 6 | tier: active | supersedes: ask-person-engine-waits-pack-delivers | origin: 2026-12-25-191027 -->

- **A REST endpoint ends a request by a timer of the request itself, never by a periodic check (the
  maintainer, 2027-01-01: "it was a design limitation. Please fix with a pre-request timer so it has the same
  behavior as Rust, Python and Node").** Up to 4.12.33 a housekeeper looked at every open request once in ten
  seconds: a 408 came up to ten seconds after the timeout, and a function that replied before the next round
  was answered with its 200. `AsyncContextHolder` now owns the deadline (`watch`, `unwatch`): `HttpRouter`
  starts it when the context opens and ends the request when it passes. It is one timer, which a touch moves
  without setting it again - a timer that fires before the deadline is set again for what is left - and which
  a changed timeout moves. The 100 ms of grace that the housekeeper had stay, so that a deadline of the same
  length inside the request answers first: a flow takes the endpoint's timeout as its own (`HttpToFlow`). The
  class holds what two threads share in atomic types and has no `volatile` (the maintainer, the same day:
  "avoid the use of "volatile" keyword and replace it with "AtomicReference" in AsyncContextHolder").
  **How to apply:** what bounds one thing is a timer of that thing; a timeout is measured on a running engine
  with calls staggered over more than ten seconds, since one call cannot show a periodic check; a field of a
  request context that two threads share is an `AtomicReference`, or an `AtomicLong` or `AtomicInteger` for a
  number. Left as it is: the message is `Timeout for N seconds` here and `Timeout for N ms` in the Rust engine
  and the packs. #781, squash `ec858c1c2`, MERGED 2027-01-01.
  <!-- id: rest-edge-request-deadline-timer | created: 2027-01-01 | last_used: 2027-01-01 | uses: 1 | tier: working | origin: 2027-01-01-212102 -->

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
  <!-- id: conv-squash-title-prefill-check | created: 2026-08-19 | last_used: 2026-12-26 | uses: 195 | tier: active | origin: 2026-08-19-195244 -->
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
  <!-- id: conv-changelog-from-tag-range | created: 2026-09-17 | last_used: 2026-12-26 | uses: 140 | tier: active | origin: 2026-09-17-183008 -->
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
  the ADR ledger's own header and in `RFC.md` — and both files are packaged into the AI contract snapshot (PR #424, squash `5337ee30`), which **link-checks every relative link inside the snapshot**: that check is what turned #421's unpackaged `ADR.md → register` link into a red main. Anything under `docs/` but outside `docs/guides/**` that the snapshot must carry is enumerated in THREE places — the `ai-contract-provider` pom include set, `skill/files.list`, and `SkillSnapshotTest`'s fixed extras — so a new doc page that the ledger links to is a Java change, not a docs-only one. Superseded/Deprecated handling is the
  *post*-decision stage: **since 2026-12-17 a superseded or deprecated entry is marked and moves, whole, to
  `docs/arch-decisions/ARCHIVE.md`** — never deleted — and the ledger lists only the decisions in force
  (agent-memory v4.43.0's ledger rule; before that it stayed in `ADR.md`, marked in place). `ARCHIVE.md` is
  packaged into the snapshot as well, enumerated in the same three places, because the ledger links to it.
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
  <!-- id: conv-sonar-gate-heuristics | created: 2026-10-12 | last_used: 2026-12-26 | uses: 70 | tier: active | origin: 2026-10-13-001452 -->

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
  <!-- id: example-jar-rewritten-by-reactor-build | created: 2026-10-22 | last_used: 2026-12-26 | uses: 80 | tier: active | origin: 2026-10-22-232342 -->

- **A help-page edit is not done until the Playground bundle is rebuilt and committed (2026-10-02; PR #491 squash `f9ddf3c7`; the Rust twin is mercury #346).** The Playground's help pages
  (`system/minigraph-playground-engine/src/main/resources/help/*.md`) are compiled INTO the webapp bundle (`webapp/src/data/helpContent.ts`, `import.meta.glob`), so an edit shows in the Playground only after
  `npm ci` (once) and `npm run release` in `system/minigraph-playground-engine/webapp` have written the bundle to `src/main/resources/public/` (under `assets/`) and the result is committed; only `index.html` goes
  elsewhere, becoming `template/webapp.html` (`template/playground.html` until the shell of RFC-0024, 2026-12-25; since then the help is in the Playground's chunk, `playground-<hash>.js`, whose hash the entry chunk names, so a help edit changes both and the page). This repo tracks the source maps too, so the new `index-*.js.map` goes in the same commit (the Rust repo ignores its maps). **CI never builds the webapp**, so nothing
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
  webapp's own Markdown renderer run in Node, in place of a browser; 2026-12-18, one help page for the renamed
  throttle key (#743, deployed to Rust as mercury #463) - the lock file had moved to Vite 8.4.4 by a Dependabot merge (#740) that changed no bundle
  file, and the npm cache did not hold it, so the release was built with the installed 8.3.5 after a control
  build of the page as committed reproduced the committed bundle byte for byte; the rebuild from the lock file
  was done the same day (#746, squash `3425349d3`, and mercury #464, merge `d6252db2`, both MERGED 2026-12-18;
  [[bundle-rebuild-vite-8-4-4]]) - two bundles are compared in a
  browser by a digest of the page at each step (masked text, elements, class names, computed styles, node
  positions), each jar built from its tree and run from a copy, and `npm audit` is read after an install, since
  it names advisories that the repository's alerts do not list. A Dependabot merge of the bundler is read for bundle files before a
  help edit: `git show --stat` of the merge, and the lock's version against `node_modules/.package-lock.json`.
  <!-- id: help-edit-needs-bundle-release | created: 2026-10-01 | last_used: 2026-12-26 | uses: 65 | tier: active | origin: 2026-10-02-015208 -->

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
  ([[conv-upgrade-check-java-baseline]]) - **except `tomcat.version` and `netty.version`, which stay when they
  equal Boot's (the maintainer, 2026-12-24: "keep the redundant tomcat and netty property overrides because they
  can get out-sync very easily due to frequent security vulnerability discovery and even the spring community
  may not catch up every time"): a Boot bump moves these two forward and never removes them**; a consumer's own pin can hide an exclusion gap in the library, so before
  dropping a pin compare the verbose trees with and without it.
  **Boot's own managed version can be the one with the finding (2026-12-02, #708):** the field's Snyk gate rejected
  4.12.31 on `commons-codec` 1.22.1 (CVE-2026-124077; 1.22.0 and 1.22.1 alone are affected). No pom declares it:
  Boot 4.2.0 manages 1.22.1 where 4.1.2 managed 1.21.0, and it lowered a test dependency that asked for 1.23.0. The
  fix is `commons-codec.version` in the ten poms that resolve the library, test scope included, with an upgrade note
  for an application on that parent; the property is retired when Boot manages 1.23.0 or later. GitHub's advisory
  database and OSV did not list the CVE, so no alert that release preparation reads could show it; after a Boot
  bump, the managed versions that changed for libraries in our trees are worth a look in Snyk's database (my reading).
  **A Gradle build takes none of this (2026-12-11, #732, squash `a144df2a8`, MERGED the same day; the
  maintainer: "Yes, pin it"):** a starter template's
  `build.gradle` applies no Spring Boot dependency management and no Mercury module declares a Netty artifact, so
  Gradle resolved Netty from Vert.x and Reactor Netty, 4.2.20.Final, whatever `netty.version` said in the pom
  beside it. Each `build.gradle` now imports `io.netty:netty-bom` as a platform, and a `netty.version` sweep
  includes the three Gradle files. Measured with Gradle, the released file first as the control; the note of
  2026-10-22 that the templates take Netty from `platform-core`'s published pom was never run. A version that
  Maven decides by management is checked in the Gradle builds by a run, not by reading the pom.
  **The Spring Boot 4.2.1 round (2026-12-24, the maintainer's edits of 48 poms, reviewed on his word; #766,
  squash `14901fa3e`, MERGED the same day):** three rules came out of it. (1) The comparison with the new
  `spring-boot-dependencies` covers
  the properties AND every explicit version and BOM import, done by a script over all poms: my review compared
  the properties alone and missed the Reactor BOM, which 35 poms import themselves and which had fallen behind
  Boot (2026.0.0 against 2026.0.1); the previous round's CHANGELOG entry lists what a round moves and is the
  checklist for the next. (2) A dependency pom's profile that the JDK activates is applied by Maven and ignored
  by Gradle: Vert.x core declares Jackson 3 in such a profile, so a Gradle-built template has no Jackson 3
  where a Maven build has it. The maintainer leaves Vert.x's Jackson 3 where Vert.x declares it and controls
  its version by `jackson-bom.version` ("the property overrides address them"); a direct `jackson-databind`
  in `platform-core`, his first edit, he withdrew. The exclusion of Jackson 2's `jackson-core` on Vert.x, in
  the pom since 2024, stays: he removed it with the others and restored it on the review's measurement
  ("Restore it") - without it `jackson-core` 2.x is in every module and every application, at the version
  each consumer's Spring Boot manages, and at the version Vert.x declares in a Gradle build, which the
  properties do not reach. An exclusion keeps an artifact out for a consumer too; a property moves a version
  only in a pom that sets it. (3) A Kafka
  compression codec is pinned when a fixed version exists and excluded when none does: `zstd-jni` 1.6.0-2 is
  again a direct runtime dependency of `minimalist-kafka`, `kafka-connector` and `kafka-standalone`, the pin
  that 4.12.31 retired, with the version Kafka declares excluded on the six declarations of `kafka-clients`
  and of the embedded broker; it is retired again when `kafka.version` brings a fixed one. A pin's
  compatibility is shown by a run: the Kafka client writes and reads records with `compression.type=zstd` on
  the old version, on the new one and without the codec. An index page of Maven Central can trail the
  repository's own `maven-metadata.xml`, which is the one to read.
  **What that round missed, found the same day by the maintainer in his IDE's dependency scanner ("we missed
  the mongodb security vulnerability in the last OSS update PR"):** `mongodb.version` stayed at 5.14.0 in
  `helpers/mongodb-standalone` and `examples/scheduler-example`, since it was ahead of Boot's 5.13.0 and the
  review compared each version with Boot's alone. The driver had three advisories fixed in 5.15.0 and a
  fourth named in its own release notes for 5.16.0; it is 5.17.0 (#767, squash `dd006d8be`, MERGED
  2026-12-24). (4) A version ahead of Boot can still be behind its own fix: a review compares every version the
  poms declare with the newest release in the repository's `maven-metadata.xml`, by a script, reads the
  release notes of each library that is behind, and asks the maintainer for his scanner's reading of those
  poms. OSV and GitHub's advisories listed nothing for the driver at 5.14.0, as they had listed nothing for
  `commons-codec` 1.22.1: an empty answer from them is no evidence that a version is clean.
  Relates
  [[conv-template-version-sweep]] (the other reactor-wide sweep).
  <!-- id: conv-library-pins-are-direct-dependencies | created: 2026-10-12 | last_used: 2026-12-24 | uses: 23 | tier: archive-candidate | origin: 2026-10-12-221919 -->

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
  <!-- id: conv-artifacts-state-their-own-license | created: 2026-11-30 | last_used: 2026-12-26 | uses: 12 | tier: active | origin: 2026-11-30-195734 -->

- **A configuration key holds a value or other keys, never both - and a key the engine reads is tested from a
  configuration file, not only through a seam (the maintainer, 2026-12-17: "parameter name in configuration
  management is hierarchical. graph.hot.deploy would be parent to graph.hot.deploy.throttle"; #743, squash
  `8f600152b`, MERGED 2026-12-18).**
  `ConfigReader` builds one tree from every file: the dotted names of a `.properties` file are set into a
  `MultiLevelMap`, as the keys of a YAML file are, and `AppConfigReader` merges the files the same way. A key set
  under a key that holds a value replaces the value with a map. The released `graph.hot.deploy.throttle` lay
  under the `graph.hot.deploy` switch: set in a file beside it, the switch read as off and no line said why, in
  4.12.31 to 4.12.33. It passed five design rounds, a build in both engines and a live drive, because every test
  configured hot deployment through `configure(boolean, boolean, String, long)` and none through a file, and the
  drive left the throttle at its default. My own proposal the same day named a key `graph.hot.deploy.store`, the
  same way. The fix (#743): `graph.hot.throttle`, an ERROR at startup for a switch that reads as a map, the old
  name still read as a system property, and `HotDeploymentConfigTest`, which sets the keys in a file.
  **How to apply:** before a new key is written into a proposal, a guide or code, check it against the existing
  keys both ways - does it lie under a key that holds a value, does it hold a value and have keys under it - by a
  scan (the keys the main sources read, each resolved through its constant; every shipped configuration file as
  a hierarchy of its own, commented-out keys included) or by a probe through `AppConfigReader` with the key
  alone as the control. A switch and its options are siblings (`graph.hot.deploy`, `graph.hot.throttle`), or the
  switch has a name of its own inside the group (`rest.server.ssl-enabled` beside `rest.server.ssl.cert`). A key
  the engine reads gets one test that sets it in a configuration file. A system property is read by its whole
  name before the files and does not show the conflict. A reference `${name}` in a file is resolved once, when
  the configuration is first loaded: a test that gives the referenced value for the run gives it to the test
  JVM before any class loads (surefire's `systemPropertyVariables`), since a value set in `@BeforeAll` arrives
  only when that class is the first to load the configuration - the `ask-person` platform test failed 4 of 7 in
  reverse class order (2026-12-23). The configuration reference states the rule (*Naming a
  key*). Beside it: the Rust engine carried the same pair, shown there by a run, and its twin is mercury #463
  (merge `c61cffa2`, MERGED 2026-12-18); open, the client templates pass a client's own names through the same reader
  ([[client-template-key-pairs]]). Relates [[hot-deploy-redis-store]].
  <!-- id: conv-config-key-value-or-parent | created: 2026-12-18 | last_used: 2026-12-26 | uses: 12 | tier: active | origin: 2026-12-18-002537 -->

- **A test report is no entry of the site's navigation: it is listed on the Test Reports page (the maintainer,
  2026-12-18: "putting a "Test Reports" selection in the left navigation panel instead of all the individual
  reports. Selecting the "Test Reports" section, the "Table of contents" can see individual report names"; #756,
  squash `1163c2d6d`, MERGED the same day; the Rust twin is mercury #468, merge `813abc9d`).** `docs/test-reports.md` lists every report under a heading of its own,
  in a group, with its date, what it covers and a link, so the page's table of contents is the list.
  `mkdocs.yml` has one entry for it under Reference and names the reports under `not_in_nav`. MkDocs builds a
  page that is outside the navigation with no active tab and an empty left panel: the hook
  `scripts/site_navigation.py` marks the Test Reports entry as the active one while a report is rendered, and
  one rule in `docs/css/extra.css` colours it, so a report keeps the Reference tab and the left panel.
  **How to apply:** a new report gets its entry on the page - its group, its date, one or two sentences, the
  link - and no entry in `mkdocs.yml`; check 9 of `scripts/check-doc-canon.py` fails otherwise; the page is
  never named `index.md` inside `docs/test-reports/`, which the theme's `navigation.indexes` takes for the
  index of its section - as a direct entry of a tab it took the place of the tab's label and left the list; a
  guide names the page as a path and does not link to it, since the snapshot checks every relative link of a
  packaged page ([[conv-proposals-not-in-adr-ledger]]) and the page is not packaged; a change to the hook is
  made in both repositories, whose files are equal; a change to the site's navigation is looked at in a browser
  on the served site (`mkdocs serve` from the uv environment), on the page itself and on a page reached from it,
  and the built site is read page by page with the build without the change as the control.
  <!-- id: test-reports-on-one-page | created: 2026-12-18 | last_used: 2026-12-25 | uses: 3 | tier: active | origin: 2026-12-18-182808 -->

- **A lab or dev-machine tool stays out of the root reactor (Eric, 2026-10-23).** The field's static code analysis scans
  the modules the root `pom.xml` declares, registers each one, and keeps scanning it for good. A module listed there
  becomes a long-term field scan target, and removing it later needs a placeholder pom, the reason the Spring Boot 3
  placeholders stay ([[snyk-retired-manifest-placeholders]]). A module outside the root reactor is not scanned by an
  analysis that follows the root pom.
  **Snyk is the exception (seen 2026-12-02):** it imports every manifest that it finds in the repository, whatever
  the root pom lists. The field's Snyk project list for 4.12.31 holds `lab-edge` and `lab-worker`, two of the seven
  projects that failed, so a lab's poms take every dependency fix that the reactor's poms take (#708).
  **Ruled 2026-12-25 (the maintainer, at the stalled-thread gate: "No placeholder"):** a retired lab module gets no
  placeholder pom, and its Snyk project is removed by the field's admin. The ruling closed the contradiction
  `lab-poms-scanned-by-snyk`.
  **How to apply:** a lab gets its own aggregator in its folder, as `lab/dynatrace-oneagent/pom.xml` does. It lists by
  relative path the Mercury modules the lab uses, so Maven builds them from source instead of resolving the released
  version of the same number from `~/.m2`, and installs nothing. Its literal version joins the release version sweep.
  Before adding any module to the root reactor, ask whether it ships to the field's artifact repository.
  <!-- id: conv-lab-outside-root-reactor | created: 2026-10-23 | last_used: 2026-12-25 | uses: 21 | tier: active | origin: 2026-10-23-215957 -->

- **Retired Maven modules need placeholder manifests for Snyk (2026-09-01, Snyk team +
  Eric).** Snyk keys a project on repository+branch+manifest path and never retires it —
  deleting a module freezes its findings on the last resolved dependency tree, failing
  the security gate forever. A parentless dependency-free `packaging=pom` placeholder
  re-tests to an empty graph (zero findings). Live at `system/rest-spring-3/` +
  `examples/rest-spring-3-example/` (PR #305) with relocation metadata to the Boot-4 twins;
  **release version sweeps must include these non-reactor poms deliberately.** Relates
  [[stack-integration-spring-boot4]]. **A lab (2026-10-23, reworded 2026-12-25):** a lab stays out of the root
  reactor ([[conv-lab-outside-root-reactor]]), and Snyk imports its poms all the same. The maintainer ruled on
  2026-12-25 that a retired lab module gets no placeholder: its Snyk project is removed by the field's admin.
  <!-- id: snyk-retired-manifest-placeholders | created: 2026-09-01 | last_used: 2026-12-25 | uses: 39 | tier: active | origin: 2026-09-01-022524 -->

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
  **A design sprint opened on 2026-12-22 (the maintainer), after ask a person had been used:** it is redesigned to
  be streamlined and standardized - the engine issues the resume link and publishes to two Kafka topics, and
  gateways deliver, collect and record - as RFC-0022 ([[ask-person-protocol]]; #761, squash `1ac949126`, MERGED the same day), which
  supersedes ADR-0039 on acceptance. The sprint's two further proposals were raised the same day as #762 (squash `680441ed9`, MERGED the same day): the helper's transcript in PostgreSQL alone, RFC-0023 ([[transcript-single-store]]), and the
  Playground UI built from modules with the Inbox dashboard as the module that also runs in production, RFC-0024
  ([[playground-ui-modules]]). **Reviewed by the maintainer on 2026-12-23:** round 2 of the three specs records his
  answers (#763, squash `847702624`, MERGED the same day). One question for each suspension is enforced: `ask.person` refuses a `for_each` iteration, which it
  knows by a header that `graph.task` adds to the graph context. A PostgreSQL store for suspend and resume and for
  hot deployment is a follow-up sprint ([[engine-stores-postgres]]). **The build of RFC-0022 was ordered on 2026-12-23:** its
  first change - the contract's vector file and the Java extension `ask-person`, with `x-iteration-index` in the
  graph context of `graph.task` - is on `main` (#764, squash `c7c07615f`, MERGED 2026-12-23). The graphs of the
  new hold path are added beside the shipped ones until the live drive (the maintainer, 2026-12-23): the second
  change, `contract-review`, `order-assistant-next` and `plan-assistant-next` in the Playground example with the
  draft guide, is on `main` (#765, squash `dd7e4cb4b`, MERGED 2026-12-24). The Rust twin is on its `main`
  (mercury #471, merge `62f67928`, MERGED 2026-12-24): the same vector file, whose 105 cases passed on its
  first run, the header and the three graphs. The packs' `minimalist-kafka`: the Python extension is on its
  `main` (mercury-python #121, merge `548d01f`, MERGED 2026-12-24), and the Node.js twin, from the same vector
  file, is on its `main` (mercury-nodejs #176, merge `abad3b6`, MERGED 2026-12-24) - on a Kafka client written in
  JavaScript, the maintainer's choice of 2026-12-24, which the spec records as R18 (#768, squash `bc5fc0d7c`,
  MERGED 2026-12-24). The packs' health
  probe has the switch for the certificate's verification since mercury-python #122 (merge `e79381e`) and
  mercury-nodejs #177 (merge `e98b078`), both MERGED 2026-12-24; the Rust engine's probe of an application that
  only produces has it since mercury #472 (merge `d5391c47`, MERGED 2026-12-24). Step 5, the Inbox dashboard's
  backend: the Python half is on the pack's `main` (mercury-python #123, merge `9879145`, MERGED 2026-12-24);
  the Node.js twin is on its `main` (mercury-nodejs #178, merge `4b97c88`, MERGED 2026-12-25), and its port
  found three defects in the merged Python backend, fixed in mercury-python #124 (merge `268dc5c`, MERGED the
  same day); the two published pages, the Inbox Store Contract and the Inbox Dashboard API, are on `main` with
  the spec's build notes (#769, squash `fd2293ce4`, MERGED 2026-12-25), which completes step 5.
  Step 6, the Simple inbox: built in both engines as `extensions/simple-inbox` and, on the maintainer's word
  of 2026-12-25, a sample gateway among the extensions and not an example (the spec's R19) - the inbox that
  an auto-pilot agent and a person screen together; one vector file of 33 cases holds both engines; raised
  as #770 (squash `01784d242`) and mercury #473 (merge `88c8c062`), both MERGED 2026-12-25, which completes
  step 6.
  Step 7, the live drive: run on 2026-12-25 on the four combinations of an engine with its Simple inbox and
  a pack's Inbox dashboard, and then on the example's two assistants with a model through each pack's LLM
  helper; every scenario held, and its record is on `main` (#772, squash `1c8b82d68`, MERGED 2026-12-25),
  which completes step 7.
  **RFC-0022 was promoted to ADR-0043 on 2026-12-25** (the maintainer: "promote RFC-0022 as ADR since live drive
  is successful"; [[ask-person-engine-asks-gateways-deliver]]): ADR-0039 is superseded and in the ledger's
  archive, and its extensions stay in the packs until the retirement step. The promotion is on `main` (#773,
  squash `527cceb91`, MERGED 2026-12-25).
  Step 8, the `comment` type: its first change - the message, its contract and the Simple inbox's half in
  both engines, with the maintainer's agreement on where a comment is published (the spec's R20) - is on
  `main` in both (#774, squash `80371b7bf`, and mercury #476, merge `bc73762c`, both MERGED 2026-12-25).
  Its second change - the Inbox dashboard's half in the two packs, at schema version 2: the dashboard
  publishes its comments and keeps those of every gateway - is on `main` in the four repositories
  (mercury-python #125, merge `b0a6a17`; mercury-nodejs #179, merge `0dc234d`; the two contract pages and
  the spec here, #775, squash `c6149f71c`; three sentences of the Rust texts, mercury #477, merge
  `e40f153c`; all MERGED 2026-12-25), which completes step 8.
  Left of the build: the retirement.
  **The build of RFC-0024 was ordered on 2026-12-25** ("Start the build of RFC-0024"; [[playground-ui-modules]]):
  its first step, the shell with the Playground as its first module, is on `main` in both engines (#777, squash
  `26e669db4`, and mercury #478, merge `7ecd091b`, both MERGED 2026-12-26). Its second step, the Inbox
  module against the dashboard's API with its tests on a stand-in for the backend, is on `main` too, with its
  bundle in both engines (the pull request #778, squash `a769103ca`, and mercury #479, merge `969bcf29`, both
  MERGED 2026-12-26). Its third step, the relay and the stream relay behind `inbox.ui.enabled`, is on `main`
  in both engines (the pull request #779, squash `a851b8b79`, and mercury #480, merge `60bf3c01`, both MERGED
  2026-12-26): with the switch on, an engine offers the Inbox and relays its calls to a pack's dashboard.
  The two findings of that step's run - the Inbox page's unread count after a reload, and the Rust engine's
  second `Cache-Control` on a streamed response - are closed in a follow-up (the pull request #780, squash
  `58f3affb2`, and mercury #481, merge `9a9ff9f5`, both MERGED 2026-12-26).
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
  <!-- id: bp-agent-orchestration | created: 2026-08-25 | last_used: 2026-12-26 | uses: 71 | tier: working | origin: 2026-08-25-213703 -->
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
