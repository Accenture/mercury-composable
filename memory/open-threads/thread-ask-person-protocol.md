- [ ] **Ask a person, the protocol - the engine asks over a topic and is resumed through a signed link; gateways
  deliver, collect and record (RFC-0022, raised 2026-12-22 on the maintainer's word: "Please proceed to draft the
  specs in the "draft-design-specs" and a summary as RFC-0022"; the design record is
  `draft-design-specs/ask-a-person-protocol.md`, round 2; round 1 raised the same day as #761,
  squash `1ac949126`, MERGED 2026-12-22; round 2 raised on 2026-12-23 as #763, squash
  `847702624`, MERGED the same day; the build was ordered on 2026-12-23: "Please proceed with the build of
  RFC-0022").** The redesign of ADR-0039 after its use, to streamline and
  standardize it, from the maintainer's design note and architecture diagram of 2026-12-22. An elective engine
  extension `ask-person` holds three functions reached with `graph.task`: `ask.person` issues a signed token and
  publishes a question with the resume link to a topic, `ask.answer` verifies a reply on the graph's own endpoint and
  publishes the answer to a second topic, `notify.person` publishes a notification. One message format,
  `ask-person/1`. Gateways read both topics under their own consumer groups: the Inbox dashboard in the packs, with
  a new `inbox` table and an API, and the Simple inbox, a sample gateway among the extensions of Java and Rust
  (R19; the spec first had it as an example) that writes Markdown files of `curl` commands. The packs gain a `minimalist-kafka` extension. On acceptance it supersedes ADR-0039.
  - **Ruled on 2026-12-22 (the maintainer, the spec's section 18):** a signed token that the engine verifies;
    `ask.person` as a function; the inbox store as a new table in the same PostgreSQL store; a `minimalist-kafka`
    extension in the packs; the UI's modules built into one bundle, modular as the field's template; a gateway is
    trusted by the engine, the UI signs in, the framework ships a sample login and the field integrates its
    identity provider; the screening target is AI, human or both, set at design time, with hand-over by comments
    between a person and the auto-pilot agent and follow-up between people in the dashboard; three proposals for
    the sprint.
  - **A correction the study owed, made in the spec's Q1:** the study said the gate would leave the graphs once the
    engine verified a token. `graph.resume` decides fresh or resumed by the record alone, on purpose, and a request
    without a token is how a caller retries, so the proposal keeps the gate on the graph as one test of the token
    header. The review kept the gate (R9).
  - **Reviewed on 2026-12-23 (the maintainer; the spec's section 18, R9 to R17):** the gate stays; the packs'
    Kafka client is the librdkafka family; the packs' extension has the inbound and the outbound half, and the
    declared omissions stay out; a comment travels, as a reserved fourth type that is built after the first
    drive, and a consumer ignores a type it does not know; the sample sign-in is ADR-0039's code; `ai` and
    `both` mean what the spec says; the suspension's time to live is declared; ADR-0039's extensions are retired
    once the protocol is proven by its live drives, read as this spec's and the UI's.
  - **One question for each suspension is enforced, on his instruction (R17):** `ask.person` refuses a request
    that is one iteration of a `for_each`, the node's own or a parent's that runs the graph as a subgraph. A
    function cannot tell an iteration today, so `graph.task` adds `x-iteration-index` to the graph context in
    both engines, the one addition to the engine core. He chose the function at run time over the deploy gate,
    which would name an extension's route in the core and see one literal shape. Two ask nodes before one hold
    stay a declared limit.
  - **The build, its first change (2026-12-23; #764, squash `c7c07615f`, MERGED the same day):** the
    contract's vector file, 105 cases, and the Java extension `extensions/ask-person` - the three functions over
    one protocol class behind a publisher, a clock and a source of ids - with `x-iteration-index` in the graph
    context of `graph.task`, which the engine alone sets. 115 tests in the extension, 403 in the engine module.
    The vector file is written by a second implementation, kept as `scripts/generate-ask-person-vectors.py` on
    the maintainer's word, and the first run of the two found three cases that the generator had wrong. What
    the build settled beyond the spec is its section 24.
  - **The build, its second change (2026-12-23; #765, squash `dd7e4cb4b`, MERGED 2026-12-24):** three
    reference graphs in the Playground example on the new hold path -
    `contract-review`, a deterministic graph that asks, and `order-assistant-next` and `plan-assistant-next`
    beside the shipped graphs until the live drive (the maintainer, 2026-12-23: "agree") - with the draft guide
    `docs/guides/ask-a-person-protocol.md`. The hold path the build settled: `gate`, `ask`, `hold`, `suspend`,
    `answer`, `settle`, `refused`, and a report for a run that asked; a refused reply gets the refusal's status
    and the reason in `message`, and holds again. A failed loop does not ask again, as ADR-0039's graphs did:
    the loop runs an approved call before the next model turn. 12 tests on a recording publisher, 64 in the
    example, and a smoke run by hand on a local broker and Redis. It also fixes an order dependency in #764's
    platform test. The spec's section 24 holds the notes.
  - **The build, its third change (2026-12-24; mercury #471, merge `62f67928`, MERGED 2026-12-24):** the Rust
    twin, Increment 254 of the Rust repository - the crate `mercury-ask-person`, `x-iteration-index` in its
    `graph.task`, and the three graphs in its Playground example. The vector file and the graphs are this
    repository's files, byte for byte. All 105 cases passed on the first run of the third implementation of
    the contract, after the generator and the Java extension; controls showed that the file is read. A smoke
    run on a local broker and Redis behaved as the Java example's did. Decided in the port: the HMAC is
    `ring`'s, and `ask.resume.url` is read as text. This repository's example READMEs and the draft guide
    said that the Rust port does not ship the graphs; the correction is on `main` with #769 (squash
    `fd2293ce4`, MERGED 2026-12-25).
  - **The build, its fourth change, the Python half (2026-12-24; mercury-python #121, merge `548d01f`,
    MERGED 2026-12-24):** `extensions/minimalist-kafka` in the Python pack, on
    `confluent-kafka` (librdkafka) behind a `kafka` extra - the inbound adapter in the engines' grammar, where
    a binding names its function by a rule's `task://<route>` target, `simple.kafka.notification` and
    `kafka.health` - with a vector file of its own that the Node.js twin is to hold byte for byte. Its routing
    rules select the same route as this repository's `RoutingRuleSet` for the file's 69 records. Three runs
    with no working broker found defects that every test on a stand-in for the client had passed: the
    asyncio consumer awaits its error callback; a consumer with no broker reports about twenty times a
    second; a broker without the consumer protocol is reported as a fatal consumer error with the reason in
    its text. Owed here: one sentence of the spec's section 11, since the producer is the client's ordinary
    one - its asyncio producer sends no headers. Not run: SASL and TLS against a secured cluster, and a
    record between an engine and the pack, which is the live drive.
  - **The build, its fourth change, the Node.js half (2026-12-24; mercury-nodejs #176, merge `abad3b6`, MERGED
    2026-12-24, on `@platformatic/kafka`; what follows is its history from the first build on):**
    `extensions/minimalist-kafka` in the Node.js pack, first on
    `@confluentinc/kafka-javascript` (librdkafka), from the Python pack's vector file byte for byte: its 206
    cases passed on the first run with no change to the file. The differences from the Python half are three
    and come from the client: a publish before the producer has reached the cluster is refused with status
    503, the extension itself tries a first connection again and says so, and a whole number past 2^53 - 1
    in a body is a `BigInt`. Five facts about the client were read from runs that every test on a stand-in
    had passed: a consumer given a second configuration for its topics drops `auto.offset.reset`; a first
    connection is tried once; the reason of a fatal error is in a line of the client's own; under the
    classic protocol a topic created after the subscription is found at the five-minute metadata refresh;
    the delivery reports follow the flush. Driven as an application process against the helper broker:
    the round trip with its trace, the dead letter, a broker that goes away and returns without its state,
    an application that starts before its broker, and a broker with the classic protocol only. For the
    maintainer: the client's package brings one finding of high severity in `npm audit` (`tar` 7, fixed in
    version 8, which the client's installer does not work with), and the shared vector file holds no whole
    number past 2^53 - 1 in a body. Scanned with the IDE's analyzer run headless, the control first, and its
    ten findings fixed; the same scan reports two findings in the pack's shipped `ask-person` extension, which
    are no part of the change and are his to decide. Not run: SASL and TLS, and a record between an engine
    and the pack. **The maintainer's answers, 2026-12-24: "1. find an alternative for tar 2. noted 3. let the
    old code retire in step 9".** For the first, measured in scratch installs: the client's installer does not
    work with `tar` 8 and no release of either asks for it; the client built from source needs no extraction
    and builds OpenSSL for minutes; `node-rdkafka`, the same family, has no `tar` but compiles at install,
    links what the machine has (no TLS on the Mac until the OpenSSL paths were given), and with it the round
    trip on a broker read nothing; the pure JavaScript `@platformatic/kafka` has no native part, no install
    script and no finding, and a probe passed on both brokers, but its options are not librdkafka's keys. The
    last needs the spec's ruling R10 (the librdkafka family in both packs) changed for the Node.js pack, so
    the choice of client was the maintainer's. **He chose, 2026-12-24: "Pure JavaScript client".** The runtime
    half was built again the same day on `@platformatic/kafka`; the pure half and the vector file are as they
    were. What the client decided, each read from a run: the extension reads every template key and refuses
    one that it does not serve; a publish first asks for the topic's partitions (503 when the cluster does
    not answer) and every send has `delivery.timeout.ms` as its deadline; the hash of a key is handed over as
    it is, which is the Java client's choice; a binding has a new consumer for each membership; the client
    heartbeats beside the function, so `max.poll.interval.ms` is the group's rebalance timeout. Driven again
    as an application process (no broker at the start, the broker away and back without its state, a broker
    with the classic protocol only), with `npm audit` at nothing and no `tar` in the tree; the pack's suite,
    41 negative controls and the analyzer's scan passed. **On his word "Open both PRs":** the extension as
    mercury-nodejs #176, which he merged the same day, and the spec's ruling R18, which amends R10 for the
    Node.js pack, with step 4's build notes and the sentence on the Python pack's producer, as #768 (squash
    `bc5fc0d7c`, MERGED 2026-12-24).
  - **The health probe's fix (2026-12-24, on the maintainer's word: "from your notes about "a gap in the shared
    contract", please fix as per your recommendation"):** a pack's probe reads how the cluster is reached from
    the template by the names of the keys, and `enable.ssl.certificate.verification` begins with none of its
    prefixes, so a template that switched the verification off had a probe that verified and a health check
    that reported a working cluster as down. Fixed with a 207th case of the shared vector file in
    mercury-python #122 (merge `e79381e`) and mercury-nodejs #177 (merge `e98b078`), both MERGED 2026-12-24 -
    the two packs' `main` hold the same file, compared after the merges - and in the Rust engine as mercury
    #472 (merge `d5391c47`, MERGED 2026-12-24, Increment 255); its first CI run met a known intermittent
    test of another crate, and the re-run, on his word, passed. **My note to him had the Rust engine wrong:** it has the same list of names and
    applies it to the producer's template alone, for an application that only produces; with a consumer its
    probe takes the consumer's whole template. Its source was read to the end only when the fix was begun,
    and the packs' records were corrected the same hour. The Java client has no such setting. The fix was
    being added to #176's branch when #176 was merged, so the Node.js pack's is a pull request of its own.
  - **Step 5, the Inbox dashboard's backend (2026-12-24, on the maintainer's word: "Start step 5"):** the
    Python half is `extensions/inbox-dashboard` in the Python pack, on its `main` (mercury-python #123, merge
    `9879145`, MERGED 2026-12-24). It
    was built against this repository's contract file, copied byte for byte, and its own vector file of 498
    cases is what the Node.js twin is built from. Run as a process against a local broker and a PostgreSQL
    container, one instance and two. The runs changed two things it had taken over from ADR-0039's
    `agent-question`: its health check reads the store, and a stream without a cursor starts at the present,
    with `ready` and its cursor as the first event. **For a ruling:** a message that arrives while the store
    does not answer for longer than the Kafka extension's retries is a dead letter - declared, with the safe
    replay; the alternative is an intake that waits, and he opened the pull request without it.
    **The Node.js twin (2026-12-25, on his word: "Please start the twin")** is built in the Node.js pack, from
    the same vector file, `rest.yaml`, adapter file and SQL files byte for byte, and ran
    beside an instance of the Python twin on one database in one consumer group. **Its port found three
    defects in the Python backend as merged:** the Kafka consumers could start before the store was open; the
    shared settings cases showed the Python driver's names; and the feed read the rows and the comments after
    a cursor on two snapshots, so a change could be lost for a reader. Each is fixed with its control, and the
    read is one transaction with a repeatable-read snapshot in both packs. Raised on his word ("Open both
    PRs"): the fix as mercury-python #124 (merge `268dc5c`) and the twin as mercury-nodejs #178 (merge
    `4b97c88`), both MERGED 2026-12-25 with their tests passed in CI; the twin pins the digest of the fixed
    vector file, which the two packs' `main` now hold. **The published pages (2026-12-25, on his word: "Start the
    pages")** are written on the branch `docs/inbox-dashboard-contract`: `docs/guides/inbox-store-contract.md`,
    which says that the two kinds of change are read as of one instant, and
    `docs/guides/inbox-dashboard-api.md`, with section 12 of the spec as built and the build notes of the
    step. A script compared them with both merged backends. Raised as #769, one commit (squash `fd2293ce4`,
    MERGED 2026-12-25, its checks passed in CI). On
    his word ("please update RFC-0022 status and the 2 READMEs of the playground example") the same pull
    request brings the register's entry of RFC-0022 up to date and makes the two READMEs of the Playground
    example say that the Rust port ships the three graphs. **With this merge step 5 is complete.**
  - **Step 6, the Simple inbox (2026-12-25, on the maintainer's word: "Start step 6"):** built in both
    engines as `extensions/simple-inbox` - an application on `minimalist-kafka` that keeps no store, writes a
    question as a Markdown file with one `curl` command for each way to answer it, marks the file when the
    answer message arrives and when the expiry has passed, and opens no port. **He repositioned it while it
    was built (R19): "let's reposition the simple-inbox as a sample gateway and relocate it in the extension
    folder"** - a working utility for an auto-pilot agent and a person who screen an inbox together, and the
    sample for a gateway of one's own; in Java that brought the license statements and the package
    `org.platformlambda.simpleinbox`. One vector file, written by
    `scripts/generate-simple-inbox-vectors.py`, holds both: 33 cases, each a run in an empty folder. The
    Rust port passed the first 31 on its first run and still settled three points that became rules of the
    file - which text is blank (the 24 characters that the packs' dashboard takes off), when a details text
    is shown, the order of keys and headers (UTF-16 code units). The token is in the file on purpose, and
    the README says who gets the folder. Decided without a ruling, in the spec's section 19: the first
    answer to arrive stands, where the dashboard keeps the earlier by time; an application and not a
    library; the Rust crate not published. Raised on his word ("Open both PRs") as #770 (squash `01784d242`,
    MERGED 2026-12-25, its checks passed in CI) and mercury #473 (Increment 256; merge `88c8c062`, MERGED
    2026-12-25, every check passed). **With these merges step 6 is complete.** Not run: the final code on a broker - the Java run was before the move, the Rust run
    before the two added rules.
  - **The first delivery, measured (2026-12-25).** In the step's run the Rust gateway's first question and
    first answer reached it 3.2 and 3.1 seconds after they were published, the Java gateway's in under a
    tenth of a second. The maintainer first left it for the live drive, then named the experiment: "creating
    a new topic first. Then have a consumer subscribes to the topic. When a producer publishes the first
    message. Check the time between message publication and reception." With the topic created first a
    plain librdkafka client received the first message after 14 ms, and the Rust gateway wrote its first
    question after 23 ms and the later ones after about 10 ms. **It is not the gateway and not a cost of a
    first message: in the step's run the topics did not exist when the Rust gateway subscribed.** The
    Playground's first publish created each, and under the consumer group protocol a member is given the
    partition of a topic created after its subscription at its next heartbeat, every five seconds: the
    broker's log has the group's new assignment 3.05 and 3.13 seconds after each creation, and the control
    showed 1.2, 4.5 and 2.8 seconds with a plain client and 1.1 seconds with the gateway. The Java gateway
    did not show it, because the Java client's consumer has the broker create a subscribed topic at once
    (`allow.auto.create.topics`, on by default in the Java client and off in librdkafka): its topics
    existed before the first question. The maintainer: "Generally in the field installations, Kafka topics
    are created administively ahead of application startup." Nothing is changed in an engine. For the live
    drive: its topics are created before the gateways start. Under the classic protocol the wait was 4.0
    seconds in one run, from another cause: the broker holds a new group's first rebalance for three
    seconds. **Written up on his word ("Write it up"):** the spec's build note as #771 (squash `563331074`),
    and the Rust gateway's README with its CHANGELOG item as mercury #474 (Increment 257, merge `f5ed7bec`),
    both MERGED 2026-12-25.
  - **Step 7, the live drive (2026-12-25; the maintainer: "Start step 7").** Both engines, each as its
    Playground example with its Simple inbox, and the Inbox dashboard of both packs on one broker with its
    topics created first, the controls before the drive. Nine steps and 131 checks in each of the four
    combinations held: a reply through each gateway, two replies at the same moment (one stands, the other
    409), refused replies (400, 401, 403), an expired token (410 while the run waits, 409 once nothing
    waits), a gateway that is down and catches up in about five seconds, a scripted agent and a person who
    hand a question over, an ask node in an iteration (400, nothing published), and no token, id or answer
    text in any log. Then, on his word ("Drive them first"), the two assistants on a model through each
    pack's LLM helper, the model pinned by a probe: four steps and 75 checks in each combination held - a
    Yes runs the refund that `order-assistant-next` asks a supervisor for, a No refuses it, an agent's Yes
    is refused with 403, and the option that an owner or the agent picks is the result of
    `plan-assistant-next`'s call. The checks that failed were the driver's own and are in the report. The
    record is `docs/test-reports/ask-person-protocol-live-drive.md`, on `main` with the register's
    paragraph, the spec's build note and the CHANGELOG item (#772, squash `1c8b82d68`, MERGED 2026-12-25),
    which completes step 7. **For a later drive:** a check on a race names
    that one reply stands and not which; a check with a model is a fact of structure, and the model is
    pinned by a probe; an order's refund is issued once in a run of the example.
  - **Promoted to ADR-0043 on 2026-12-25 (the maintainer: "promote RFC-0022 as ADR since live drive is
    successful").** The ledger's entry, with ADR-0039 marked superseded and moved to the archive, the
    register's entry marked promoted, and the pages, READMEs and configuration comments that called the
    proposal open or the guide a draft; the live drive's report is packaged with the contract snapshot,
    since the ledger links to it. Raised on his word as #773 (squash `527cceb91`, MERGED 2026-12-25). The decision's
    fact is [[ask-person-engine-asks-gateways-deliver]]. ADR-0039's extensions stay in
    the packs until step 9, which waits for the drive of the Inbox page (R16). **The Rust twin, on his
    word ("Do the Rust twin"; then "yes please add the "ask a person on a topic guide" for Rust and open
    the PR with it"):** the Rust repository's texts name ADR-0043 with its ledger in place of an open
    proposal, 26 statements in 18 files, and its site gains this guide - the Java page's text with twelve
    differences, each for a reason of that repository's rule for its guides; mercury #475
    (Increment 258), merge `2d3531f2`, MERGED 2026-12-25. Its ledger gains no entry. A change to the guide
    here is carried there.
  - **Step 8, the `comment` type, first change (2026-12-25; the maintainer: "start step 8 please").** A
    comment is a fourth message type that a gateway, not the engine, publishes to the notify topic: its
    question, its `text`, who wrote it and optionally `refer_to`, a name; no token, and no graph is
    resumed. He stated that flow himself and it was confirmed with two precisions - a gateway publishes
    for the person or the agent, and the other gateways receive the comment, not a changed question - and
    he agreed the two points that no ruling covered ("I agree with your design"; R20): a gateway
    publishes to the notify topic that its configuration names, and the Simple inbox publishes the
    comments of its files by its sweep. Built in both engines from the same two vector files:
    `MessageCheck` knows a comment (`ask-person-vectors.json`, 109 cases); in the Simple inbox a line
    `- YYYY-MM-DD HH:MM name: text` under a file's comments heading is a comment, `@name` hands the
    question over, the id is computed from the question and the line, the sweep publishes to the topic of
    `simple.inbox.comment.topic`, and a comment of another gateway becomes one line that is never
    published (`simple-inbox-vectors.json`, 55 cases). Both modules passed the 55 on their first run, six
    planted drifts failed the same cases in both, and each ran on a local broker beside the Playground
    example. Raised on his word ("Open both PRs") as #774 (squash `80371b7bf`) and mercury #476
    (Increment 259, merge `bc73762c`), both MERGED 2026-12-25. **The
    defaults of the dashboard's half, stated and not ruled:** publish first and save then, 503 when the
    broker does not take it; a foreign comment saved under its message id as schema version 2;
    `refer_to` sets `assigned_to`, by the latest comment that refers. The Rust guide now has thirteen
    differences from this one.
  - **Step 8, second change: the Inbox dashboard's half (2026-12-25; the maintainer: "Start the packs").**
    Built in the Python pack and ported to the Node.js pack from one vector file, which is version 2 with
    536 cases; both take the engines' file of 109 cases. The dashboard publishes a comment through
    `simple.kafka.notification` to the topic of `inbox.comment.topic` and keeps it then, 503 when the
    broker does not take it within 10 seconds; it keeps a comment of another gateway once under its message
    id, also before its question; a question is assigned to whoever its latest comment with a `refer_to`
    names, by the comment's time and then its message id. Schema version 2 adds four columns and a unique
    index, the file brings version 1 up, and the store refuses an earlier schema by name. Writing the two
    pages found two gaps, fixed in both packs: the writer's role reads `inbox_schema`, and the purge has a
    third statement for a comment whose question the inbox does not hold. Run on a live PostgreSQL with
    the lock's control, beside the released store on a version 2 database - so an upgrade is the schema
    file, then the instances - and each pack's dashboard beside this engine's Playground example and
    Simple inbox, 20 of 20 checks with each; with the broker stopped, 5 of 5. Here the Inbox Store
    Contract and the Inbox Dashboard API are at schema version 2 and the spec states sections 12.2 to
    12.4 as built with the defaults (19), the limits (22) and the build notes (24). Raised on his word
    ("Please open the 4 PR") as mercury-python #125 (merge `b0a6a17`), mercury-nodejs #179 (merge
    `0dc234d`), #775 here (squash `c6149f71c`) and mercury #477 (Increment 260, three sentences of the
    Rust texts, merge `e40f153c`), all MERGED 2026-12-25, the packs' two first. **Step 8 is complete.**
    **Set in the build and open to his word:** the tie-break, the key and its default, the 10
    seconds, a comment that names no question, a dashboard without an adapter file, the store's refusal
    of an earlier schema. Not run: the `oauth2` mode, a broker with TLS or SASL, a record delivered after
    the 10 seconds, dashboards of both packs at once, the Rust Simple inbox beside a dashboard.
  - **Left:** step 9 of the spec's section 23, the retirement, on his word and after the drive of the Inbox
    page ([[playground-ui-modules]]);
    the `-next` graphs take the shipped names at the retirement step;
    the sprint's two other proposals, [[transcript-single-store]] and [[playground-ui-modules]].
  → proposal: RFC-0022
  → serves: vision-mercury-composable
  <!-- id: ask-person-protocol | created: 2026-12-22 | last_used: 2026-12-25 | uses: 16 | tier: working | origin: 2026-12-22-194741 -->
