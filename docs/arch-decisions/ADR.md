# Architectural Decision Records

A human-facing ledger of the **durable architecture decisions** behind Mercury
Composable — one entry per decision, capturing the *why* (context, alternatives,
consequences) rather than the *what that holds now*. The live constraints themselves are
maintained in the project's working memory (`memory/continuity.md` →
*Architectural Invariants* / *Key Decisions*); each ADR cross-links to the constraint it
formalizes via a `formalizes:` pointer, and each such constraint carries a matching
`(ADR-NNNN)` tag. This ledger is read **on demand** — it is not part of any per-session
read path.

Entries are listed **newest first**. Numbering is monotonic and entries are **never
deleted**: a decision that no longer holds is marked *Superseded* (replaced by a newer
ADR) or *Deprecated* (no longer relevant) and moves, whole, to [`ARCHIVE.md`](ARCHIVE.md).
This ledger lists only the decisions in force; a gap in its numbering is an entry in the
archive (agent-memory v4.43.0). ADR-0001 is the foundational decoupling decision; the
rest build on it.

**Only decisions are entered here.** This ledger is an immutable journey of what the
project decided, so an entry is written when a decision is *accepted* — never before. Work
still under consideration is raised in [`RFC.md`](RFC.md) as `RFC-NNNN` — the proposal
register that pairs with this ledger — and is written in here only on acceptance, which the
register records as `Promoted → ADR-NNNN`; a proposal that is withdrawn never appears here,
because it was never a decision. `RFC-NNNN` and `ADR-NNNN` are separate sequences: a
proposal does not reserve an ADR number. (Convention adopted 2026-09-18, and the same day
upstream as agent-memory protocol v4.41.2 / governance pair v4.42.0. The five entries
carrying `Accepted (2026-09-18)` predate it — they were raised as *Proposed* under the older
practice and were confirmed together when it changed.)

ADR-0001 to 0005 were seeded as a **retrospective** in 2026-06-22 from the decisions already
governing the codebase — verified against the source (`platform-core`,
`event-script-engine`, `minigraph-playground-engine`) and the published guides, which are
the source of truth in case of ambiguity. The narrative design reasoning behind each decision lives
in that ADR's own *Rationale* section.

---

## ADR-0043 — Ask a person, the protocol: the engine asks over a topic and is resumed through a signed link; gateways deliver, collect and record {#adr-0043}
**Status:** Accepted · **Date:** 2026-12-25 · **Serves:** vision-mercury-composable · **Formalizes:** ask-person-engine-asks-gateways-deliver · **Supersedes:** [ADR-0039](ARCHIVE.md#adr-0039)
<!-- id: adr-0043 | status: accepted | formalizes: ask-person-engine-asks-gateways-deliver | supersedes: adr-0039 -->

**Abstract.** A graph that must wait for a person publishes one question, in one standard format, to a Kafka topic,
with a signed link by which the answer comes back. The engine owns the wait: an elective extension, `ask-person`,
holds three functions that a graph reaches with `graph.task`. `ask.person` builds the question, issues a signed,
expiring, stateless token and publishes the question with its resume link; the graph then suspends as any graph
does. The resume link is the graph's own REST endpoint. A reply is an HTTP `POST` on it: `ask.answer` verifies the
token and the answer, publishes one answer message to a second topic and hands the answer to the graph, and the
first reply wins. `notify.person` publishes a notification that asks for nothing. A **gateway** is a trusted
application that reads both topics under a consumer group of its own, delivers a question and sends the reply. Two
ship and may run together: the Inbox dashboard of the language packs, which keeps the record, and the Simple inbox
of the engines, which writes each question as a file of commands for a person and an auto-pilot agent. The
language packs know nothing of suspend and resume. This entry supersedes ADR-0039, whose language pack issued the
link, called each channel and collected the reply. The maintainer's direction of 2026-12-22 (RFC-0022,
`draft-design-specs/ask-a-person-protocol.md`), built in both engines and both language packs from 2026-12-23 to
2026-12-25, driven live on 2026-12-25
([the live drive's report](../test-reports/ask-person-protocol-live-drive.md)), and accepted the same day.

**Context.** ADR-0039 put the person into the loop of ADR-0033: the graph's hold path called `person.ask` in a
language pack, the pack issued a signed ticket and a link to its own reply page, called each configured channel
route, took the answer at its reply endpoint and resumed the graph through an allowlist of graph entries. It was
built in both packs, released with 4.12.31 and used. The maintainer's direction after that use, on 2026-12-22, was
to streamline and standardize it, for four reasons. Suspend and resume are the engine's, so the engine issues the
resume link, and "the language packs should have no knowledge of suspend/resume" - under ADR-0039 a pack held a
ticket key, an allowlist of entries and a page that read the wait from the engine. A Kafka topic between the engine
and whatever delivers a question is store-and-forward: the engine publishes and is done, and a gateway that is
down, slow or added later reads the topic when it can. One standardized message format lets the field write a
gateway for a chat, mail or a ticketing system without reading this project's code. And one inbox serves a person
who is occasionally connected. A study of the same sitting read his design note and architecture diagram against
the code of both engines and both packs. He ruled on its eight points that day (R1 to R8 of the spec's section
18), reviewed round 1 of the spec on 2026-12-23 (R9 to R17) and amended two points at the build (R18 and R19).

**Decision.**

- **The engine owns the wait.** It issues the resume link, verifies the token that the link carries, accepts the
  first reply and publishes the answer. No other component can say that a question was answered, and the language
  packs know nothing of suspend and resume.
- **Three functions of an elective extension.** `ask-person` - a module among this repository's extensions and the
  crate `mercury-ask-person` of the Rust port - registers `ask.person`, `ask.answer` and `notify.person`, and a
  graph reaches each with `graph.task`. The extension links no Kafka client: it publishes through the route that
  `ask.publish.route` names, by default `simple.kafka.notification` of `minimalist-kafka`, and an installation
  without Kafka binds another function to the key. The engine core gains no dependency and learns nothing of the
  extension; it gains one header of the graph context, named below.
- **The engine publishes and knows no gateway.** `ask.person` hands one question message to the publisher with a
  topic - `ask-person` unless the node names another - and answers when the broker has acknowledged the record.
  A question that cannot be published fails the node, so the run stops and no wait is left that nobody could
  answer.
- **The resume link is the graph's own endpoint, and the token is a capability.** The question's `resume` object
  is the request that answers it: the method, the URL of the graph's REST endpoint and two headers, the
  correlation id and `X-Resume-Token`. The token is `v1.<payload>.<mac>`: the graph, the correlation id, the
  question id and the expiry under an HMAC-SHA256 of the installation's signing text, `ask.token.key`. It is
  stateless and holds no text of the question and no person. Whoever holds it can answer once, until it expires.
  It is published on the question topic alone, so the topic's access rules are the list of applications that may
  answer; it is not in the graph's model, in a log line or in a refusal. `ask.token.previous-key` keeps the open
  questions answerable through a rotation.
- **One reply path, and the first reply wins.** Every answer, from any gateway, is the `resume` request with a
  body of one answer for each item and the gateway's statement of who answered. The state store gives the
  suspended record to one request. `ask.answer` checks a reply in a fixed order, and the first rule that fails is
  the refusal: 401 for a token that the installation did not sign or that names another transaction, 410 for one
  past its expiry, 409 for another question's, 403 for the screening rule and 400 for an answer that does not fit
  its item. A refused reply suspends the run again with the question as it was. An accepted answer is published
  to the notify topic, `notify-person`, before it is returned. That answer message is the only confirmation that
  a question is answered: a gateway marks nothing on a 2xx.
- **A reply never starts a fresh run, and the gate is the graph's.** A resume is an ordinary request on the
  graph, and `graph.resume` decides fresh or resumed by the record alone, on purpose. So the resume node's fresh
  path tests one thing, the token header: a request that carries it found nothing waiting and is answered 409,
  `already-answered`, and a request without it is a new run. A fetch of the URL alone carries neither header and
  does nothing for the wait.
- **One format, `ask-person/1`, on two topics.** A message is one JSON object for each Kafka record, of type
  `question`, `answer` or `notification`, each with its own id, its time, the graph, the correlation id and the
  node; the record's headers repeat the type, the format and the graph. A message stands on its own, since a
  publish has no record key, the two topics have no order between them and delivery is at least once. A consumer
  ignores a field and a type that it does not know, and refuses another major version. The question topic
  carries the token and the notify topic does not, so the second may have a wider audience. A fourth type,
  `comment`, is reserved.
- **Items and screening.** A question carries one or more items of kind `yes_no`, `choice` or `text`; several
  things to ask in one wait are the items of one question. `screening` is `human`, `ai` or `both`. It is a value
  on the graph's node, proposed by the AI companion, agreed with the human collaborator and certified with the
  graph: `ai` means that an auto-pilot agent screens first, and `both` means whoever is first. The engine applies
  one rule, that an answer of kind `ai` is refused for a question screened `human`. A person is never refused.
- **One question for each suspension, enforced.** `ask.person` refuses, with status 400 and before it publishes
  anything, a request that is one iteration of a `for_each` - the node's own, or a parent's that runs the graph.
  It knows an iteration by `x-iteration-index`, a header that `graph.task` adds to the graph context in both
  engines.
- **An agent loop's stop is a question.** Given the approval block of `llm.run` (ADR-0033), `ask.person` makes
  one item for each call that waits - a yes or no for a marked write, a choice or a text for the ask row - and
  `ask.answer` returns the decisions in the shape that the loop takes. The loop itself is unchanged.
- **A gateway is a trusted application; a person's browser is not.** A gateway authenticates to Kafka, and the
  engine takes its statement of who answered as given. The engine authenticates no person. A person signs in to
  a gateway, and a browser never sees the token and never calls the engine.
- **Two gateways ship, and they may run together.** The **Inbox dashboard** (`extensions/inbox-dashboard` in the
  Python and the Node.js pack) keeps the record. It saves every message to the `inbox` table in the PostgreSQL
  store of the transcript tables, marks a question `pending` when a person submits an answer and `answered` only
  when the answer message arrives, keeps comments and follow-up requests between people, reads the transcripts,
  and serves an API that a page and a field's own dashboard call. A browser signs in through an authentication
  hook, for which the framework ships a sample, and the field integrates its identity provider. Its two
  contracts are published pages, the [Inbox Store Contract](../guides/inbox-store-contract.md) and the
  [Inbox Dashboard API](../guides/inbox-dashboard-api.md). The **Simple inbox** (`extensions/simple-inbox` in
  both engines) is a sample gateway that keeps no store: each question becomes a Markdown file with one `curl`
  command for each way to answer it. It is the inbox that an auto-pilot agent and a person screen together, and
  the two hand a question to each other by a comment in the file. The framework ships no agent.
- **Kafka in the language packs.** Each pack gains a `minimalist-kafka` extension - the flow adapter with
  function targets and the publish function, in the engines' grammar - so that a pack application subscribes by
  itself. The Python pack's client is of the librdkafka family, and the Node.js pack's is written in JavaScript.
- **One contract, held by vector files.** `ask-person-vectors.json` - 105 cases of the token, the three functions
  and what a consumer does with a message - is byte for byte the same in both engines, and the packs run its
  messages. The two Simple inboxes share `simple-inbox-vectors.json`, and the two packs share one vector file
  for the Kafka extension and one for the dashboard. Each file is written by a committed generator, which also
  checks it.

**Alternatives.** (a) *ADR-0039 as it is: the pack issues the link, delivers and collects.* It works; it keeps
knowledge of suspend and resume in the pack and a list of channel routes where a topic decouples. (b) *`ask.person`
as a skill of the engine core.* Ruled a function, so that the core stays free of the topic, the token and the
format. (c) *An engine that refuses by itself a reply that finds nothing waiting,* through a refinement of
`graph.resume` - the study suggested it. The code shows that `graph.resume` decides by the record alone, on
purpose, and that a request without a token is how a caller retries and how every other suspension is resumed; the
review kept the gate on the graph. (d) *A reply topic in place of the HTTP reply.* An answer needs a refusal that
the sender sees at once and at most one acceptance; a request gives both and a topic gives neither. (e) *One topic
for the three types.* The question carries the token and the others do not. (f) *No Kafka client in the packs,* an
engine adapter forwarding each message to a pack function. Ruled otherwise: a pack application subscribes by
itself. (g) *The record kept by the engine's flow,* as ADR-0039's recorder was in the pack's main flow. Not needed,
since both topics reach every gateway. (h) *A random token kept in the suspended record.* It needs no key, but it
cannot tell an expired wait from an answered one, and it changes the state store's contract. (i) *A CloudEvents
envelope.* A second specification for four fields; a field that standardizes on it wraps the message. (j) *The
deploy gate refuses a `for_each` on an ask node.* The engine core would name an extension's route, and the gate
sees that one literal shape and not a subgraph that a parent's `for_each` runs.

**Consequences.** ADR-0039 is superseded and moves to the archive. What it decided for the person holds here in
another place. The link is issued by the engine and is the graph's own endpoint, where the pack issued it and it
opened the pack's reply page. Delivery is one message on a topic with a consumer group for each gateway, where the
pack called each route of `ask.channels`. The reply is a request on the engine, where it passed the pack's reply
endpoint and an allowlist of graph entries. The acknowledgement is the answer message, where it was an advice that
the graph wired. The record is the dashboard's `inbox` table, written from the two topics, where it was the
`question` table of the pack's recorder. Three of its rules are carried forward: the tool sends an event and knows
no channel, a reply never starts a fresh run, and a fetch of the link never answers. A graph moves by rewiring its
hold path, and the two designs do not serve one graph together.

The engines gain the extension, one header of the graph context, the Simple inbox and three reference graphs in
the Playground example, beside the shipped ones: `contract-review`, a deterministic graph that asks, and
`order-assistant-next` and `plan-assistant-next`, the two agent-loop graphs. The packs gain `minimalist-kafka` and
`inbox-dashboard`. Asking a person needs a broker, or another publisher bound to `ask.publish.route`. Nothing of
this is released yet: it is on the main branch of the four repositories, and the release that carries it states
the action for an installation that moves from ADR-0039's flow. ADR-0039's extensions - the packs' `ask-person`,
`agent-question` and `agent-question-ui` - stay in the packs until this protocol's page, the Inbox module of
RFC-0024, has been driven too, since ADR-0039's React application is the only UI until then. They are retired
then, and ADR-0039's `question` table is left readable.
[Ask a Person on a Topic](../guides/ask-a-person-protocol.md) is the guide.

The decision is held by tests and by a drive. `AskVectorsTest` and `AskPlatformTest` in the extension,
`GraphContextIterationTest` in the engine, `ContractReviewTest`, `OrderAssistantNextTest` and
`PlanAssistantNextTest` in the Playground example on a recording publisher, `SimpleInboxVectorsTest` in the Simple
inbox, their twins in the Rust port, and the packs' suites on their shared vector files. The live drive of
2026-12-25 ran the four combinations of an engine with its Simple inbox and a pack's Inbox dashboard on one
broker, with the controls first. In each combination a question was answered through each gateway; of two replies
at the same moment one stood and the other was answered 409; a reply after the token's expiry was answered 410
while the run waited and 409 once nothing waited; a gateway that was down held what it had missed about five
seconds after its start; an agent and a person handed a question over in its file, and an answer of kind `ai` to
a question screened `human` was refused with 403; an ask node under a `for_each` and in a subgraph iteration was
answered 400 and published nothing; and no log held a token, a person's id or an answer's text. That is nine
steps and 131 checks in each combination. The example's two assistants were then driven on a model through each
pack's LLM helper, four steps and 75 checks in each combination: a Yes to the refund that `order-assistant-next`
proposes ran the call and a No refused it, and the option chosen among the plans of `plan-assistant-next` went
back as the call's result.

Declared, in the guide's design rules or in the spec's section 22, and not engineered, on the posture that clean
knowledge design beats engine coverage: messages have no order and may repeat; the record is the dashboard's, so
an installation that runs only the Simple inbox or a chat gateway keeps none beyond the topics' retention; a
refused reply consumes the suspended record before the run suspends again, so a reply that arrives in that instant
is told `already-answered` and can be sent again; a hold after a refusal suspends for a fresh time to live while
the token keeps its expiry; two ask nodes before one hold publish two questions and keep one; who answered is the
gateway's statement, which the engine does not verify; the correlation id stays a resume capability, so the
graph's endpoint is protected as the suspension guide says; the Simple inbox's file holds the token, so whoever
can read the folder can answer; personal data in a question or an answer is on the topics and in the inbox table
as written; and the topics are created before the applications that read them start, since a consumer that
subscribed before its topic existed is assigned seconds later.

Declared as no part of this decision: what the drive did not cover - the dashboard's `oauth2` sign-in, which the
packs' tests hold; more than one instance of an engine, of a Simple inbox or of a dashboard; a store or a broker
that goes away during a question; a broker with TLS or SASL, a cluster of several brokers and the classic group
protocol; a real agent with a knowledge base; and of the assistants a question that expires and a run in which
the model asks twice. Not built: the Inbox page with the engine's relay of the dashboard's API (RFC-0024), the
`comment` type and the retirement of ADR-0039's extensions. Not ruled: what the dashboard does with a message
that arrives while its store does not answer. The LLM helper's transcript in one store (RFC-0023) is a proposal
of its own, and a PostgreSQL store for the engine's suspended graphs is a follow-up sprint.

## ADR-0042 — Hot deployment without a shared volume: a deployment store holds the hot-deployed graph sets in Redis, a change is committed there before it is served, and every instance follows the store {#adr-0042}
**Status:** Accepted · **Date:** 2026-12-18 · **Serves:** vision-mercury-composable · **Formalizes:** deployment-store-commit-then-follow · **Amends:** [ADR-0038](#adr-0038), [ADR-0011](#adr-0011)
<!-- id: adr-0042 | status: accepted | formalizes: deployment-store-commit-then-follow -->

**Abstract.** Hot deployment (ADR-0038) has a second mode. With `graph.hot.store=redis` and the elective extension
`minigraph-deploy-redis` the hot-deployed graph sets are held in a **deployment store** in Redis, in place of a folder
that every instance of the application mounts, and an instance's folder is its own working copy, which may be lost.
The store is three hashes that never expire - a set's record, its package and the owner of each graph id - and one
pub/sub channel, scoped by a namespace that is the application's name unless set. A deployment is staged and gated on
the instance that takes the upload, then committed to the store with its announcement in one script, and only then
registered; an undeployment is one script too. Every instance subscribes, confirms each announcement against the
store before it acts, and reconciles at its start and whenever its subscription is established. An instance's own
reconcile loads and never removes: a set leaves an instance on a `delete` or on a `sync`, each issued by a person.
`POST /api/graph-set/sync` makes every instance equal to the store. When Redis cannot be reached a deployment call is
refused with 503 and the reason, and the instances keep serving what they have. One switch, `graph.hot.deploy`,
governs deploy and undeploy in both modes. **The recommendation: the folder for local development and tests, the
deployment store for production**, since it follows the cloud-native principle that a pod's local storage is
ephemeral and needs no network file system and no shared persistent volume. The maintainer's proposal and rulings of
2026-12-17 (RFC-0021, round 6 of `draft-design-specs/hot-deploy-undeploy-graph-sets.md`), built in both engines
(#747 to #751 and #753; the Rust twin mercury #465 and #466), driven live on 2026-12-18 on the Java engine, on a
Redis Cluster of three masters, and with a Java and a Rust instance on one store
([the live drive's report](../test-reports/hot-deploy-store-live-drive.md)), and accepted the same day.

**Context.** ADR-0038 keeps the hot-deployed sets in a folder that is "mounted as a persistent volume", and several
instances converge by reading a set's record there at their next request. A field installation with several pods
therefore mounts one network file system into all of them. The maintainer's direction of 2026-12-17: "NFS is not
quite cloud native. I would prefer the local file system for a POD to be ephemeral." His proposal was a Redis hash
that does not expire, keyed by the set, with pub/sub to announce a change; the other pods subscribe, download,
validate and hot deploy; a delete undeploys; a call is rejected with a reason when Redis is unavailable; and a pod
that starts downloads the sets. ADR-0038 had turned a broadcast down as the default path, because its transport is
opt-in; as an elective mode that ground does not apply. The engine module has no Redis dependency, and keeps none.

**Decision.**

- **Two modes, and which to use.** `graph.hot.store` names the durable copy of the hot-deployed sets: `folder`, the
  default, is ADR-0038's hot folder; `redis` is a deployment store. The folder is for local development and for
  tests - one engine and one folder, with nothing else to run. The deployment store is the recommendation for
  production: a pod's local storage stays ephemeral, and the installation needs no network file system and no
  shared persistent volume (the maintainer, 2026-12-18).
- **The seam.** The engine has an interface, `DeploymentStore`, and ships no store. An extension installs one before
  the engine compiles its graph models: `minigraph-deploy-redis`, on `redis-connection`. With `redis` and no
  installed store, or with any other value, hot deployment is off for the run, with an ERROR at start-up and the
  reason in every 503.
- **The store.** Three Redis hashes that never expire and one channel, in one hash slot of a Redis Cluster:
  `graphset:{<namespace>}:records` (set name to the set's record, ADR-0038's record text with the package's
  digest), `:packs` (set name to the package's bytes), `:owners` (graph id to the set that owns it) and `:events`.
  The namespace is the application's name unless `graph.hot.namespace` sets it; the connection is
  `graph.hot.redis.*`, each key falling back to its `redis.*` form.
- **A change is committed before it is served.** A deployment runs the checks and the gate of ADR-0038 in the
  instance's own folder, then one script writes the package, the record and the ownership and publishes the
  announcement, and only then does the instance swap its registry. An undeployment is one script that removes the
  three and publishes, and then the instance unregisters. So no change is left unannounced, and a store that cannot
  be reached refuses the call and leaves nothing behind. The store's record decides what an upload is - an `add`,
  an `update`, or the bytes already deployed - and the script refuses a set that holds a graph id another set owns
  with 409, so one hot-deployed set owns an id on every instance. The refusal reads the same wherever it is
  decided.
- **The announcement.** It names its operation - `add`, `update`, `delete` or `sync` - and the instance it came
  from, and for a change the set, with its digest for an `add` or an `update`. An instance confirms it against the
  store before anything moves, so an announcement that arrives twice, late or out of order ends in the state the
  store describes. A missing entry is never taken as a deletion.
- **An instance follows the store.** At its start it reads the store before it serves, when the store can be
  reached. It subscribes until it is subscribed, with a delay that doubles up to half a minute, and reconciles
  whenever its subscription is established. Its own reconcile loads what it lacks or runs at another version and
  never removes; it keeps a set the store holds no record of, and reports it. `delete` and `sync` are the two
  removals.
- **The sync entry.** `POST /api/graph-set/sync`, served when `graph.hot.store` names a store, is the
  administrator's command: the instance that takes the call announces it, and every instance loads as its own
  reconcile does and removes every hot-deployed set the store holds no record of. The list is read first: with a
  store, `GET /api/graph-set/deployed` answers the store's records, then the sets this instance alone still runs.
- **When Redis is not there.** A deploy, an undeploy, the list and a sync answer 503 with the reason, which names
  the configured host and port and no credential. Instances keep serving what they have registered. An instance
  that starts while Redis is down starts and serves the graphs of its manifests; until it has read the store an
  unknown graph id answers 503 and not 404, and 404 from then on.
- **Health.** `graph.deployment.health` answers from the subscription's state and makes no call to Redis. It
  reports an instance that is not subscribed, one whose reconcile has not finished, and one that differs from the
  store. It is recommended as an optional dependency, so that an outage is reported while `/health` stays 200.
- **Nothing is read on the request path.** A request for a graph makes no call to the store.
- **One switch, and the names.** `graph.hot.deploy` governs the deploy, the undeploy and the list entry in both
  modes; `graph.hot.undeploy` is retired and logs a WARN that says what the run does. A configuration key holds a
  value or other keys, never both, so the mode is `graph.hot.store` beside the switch, and the released
  `graph.hot.deploy.throttle` is `graph.hot.throttle` (#743, mercury #463).
- **The surfaces.** `scripts/deploy-graph-set.mjs --folder <dir>` seeds a store from a folder of packages, which is
  also the migration from a shared folder; `--sync` posts the sync. The Playground's Deploy view names the store
  and has a Sync action behind a confirmation that shows the list.
- **One contract for the two engines.** The keys, the record, the announcement with its four operations and the two
  scripts are the same in the Java and the Rust engine, the scripts character for character with their digests
  pinned by a test, so Java and Rust instances of one application share one store.

**Alternatives.** (a) *The shared volume alone, ADR-0038 as it is.* It stays, as the folder mode; it is not the answer
for a pod whose file system is ephemeral. (b) *Redis as the engine's only mode.* The engine module has no Redis
dependency, and ADR-0038 turned a broadcast down as the default path because its transport is opt-in. (c) *A Redis
stream with a cursor for each pod in place of pub/sub.* A pod would read what it missed, at the price of a stream to
trim and a cursor to keep; the reconcile at a subscription and the sync answer the same gap. (d) *Keyspace
notifications in place of a published event.* They need a server setting that a managed Redis may not allow, and they
cannot name an operation. (e) *A record kept as deleted after an undeploy,* so that a pod which missed the `delete`
reads an instruction when it reconnects - the review's recommendation. The maintainer chose to remove the entry; the
sync is the remedy. (f) *A sync that reports a set the store does not hold and removes nothing* - the review's
recommendation. The maintainer ruled that a sync removes, so that every pod is equal to the store after it, since the
administrator who issues it has read the list. (g) *A store lookup for an unknown graph id at the request.* It would
close the window after a deploy and put Redis on the request path.

**Consequences.** ADR-0038 is amended, not superseded. Its folder mode stays in force as written, with one switch in
place of two and the throttle key renamed. In the store mode the store's record is the allowlist and the revision
marker; instances converge by an announcement and a reconcile, not on demand; a missing record does not remove a set
by itself; and the request path reads nothing. ADR-0011 gains one narrow exception to compiled-or-404: 503 for an
unknown graph id on an instance that has not yet read its store. The doors stay the manifest and the deploy entry,
both through the gate, and an instance loads from the store only what a record names, with the digest the record
vouches for. ADR-0006 is respected: the mode is opt-in and needs no mesh. Read-your-writes across instances is lost
for the time an announcement takes: on one machine the instance that did not take the upload answered 404 for a new
set, or ran the previous version, for 10 to 13 ms. This Redis is the system of record for the deployments: it must
persist, be replicated, and never evict a key that has no expiry. Upgrade notes are in the CHANGELOG: the retired
second switch, and the list entry's 503 when hot deployment is off for the run.

The decision is held by tests and by a drive. `HotDeploymentStoreTest` and `HotDeploymentConfigTest` in the engine,
over a store double; `RedisDeploymentStoreTest` and `RedisHotDeploymentTest` in the extension, on an embedded Redis;
their twins in the Rust engine; and eleven registered claims, each pinned by its test. The live drive ran the
released 4.12.33 on a shared folder as the control, then two and three Java instances on a standalone Redis 7.4 and
on a Redis Cluster of three masters, where the instances' subscriptions were on masters that do not hold the keys
and every announcement reached them, and then a Java and a Rust instance on one store, each serving, replacing and
removing what the other deployed.

Declared in the guide and not engineered, on the posture that clean knowledge design beats engine coverage: an
instance that missed a `delete` keeps the set until a sync or its own restart; a Redis that comes back empty
instructs nothing, and a sync against it removes every hot-deployed set; the window after a deploy; what this Redis
must be; a change published in the moment an instance's connection broke reaches it at its reconnection for an `add`
or an `update` and at the next sync for a `delete`; and ADR-0038's declarations for a suspended run and an
asynchronous extension stand.

Declared as no part of this decision: what the drive did not cover - a Redis Cluster with replicas through a
failover, both engines on a Cluster, a Redis that asks for a credential or TLS, an outage long enough for the
subscriber's delay to reach its ceiling, packages of a realistic size and a store of many sets, and load. And one
follow-up of the drive that is not ruled: a record removed in the store by hand leaves the set's package and its
ownership entries there, and a sync does not clear them, since the two scripts are the only writers the design
knows.

## ADR-0041 — The event loop never waits for a route: each service route's messaging is independent, on its own mailbox, dispatch thread and file FIFO {#adr-0041}
**Status:** Accepted · **Date:** 2026-12-10 · **Serves:** vision-mercury-composable · **Formalizes:** event-loop-never-waits-for-a-route · **Supersedes:** [ADR-0024](ARCHIVE.md#adr-0024)
<!-- id: adr-0041 | status: accepted | supersedes: adr-0024 -->

**Abstract.** Every service route has a messaging path of its own: a mailbox without a limit, to which the Vert.x
event loop hands each event for the route; a virtual thread of its own, which takes the events from the mailbox and
forwards each to a free worker or spills it; and an overflow buffer of its own (`ElasticQueue`: the first 20 events
in memory, the overflow in a per-route sequence of append-only segment files, transient, with no third-party
dependency). For a route the event loop does one thing - it hands the event over and returns - and it never waits
for the route. A route that receives events faster than it can work therefore holds its own events, in its mailbox
and its files, and no other route waits for it. Nothing on this path slows a sender: flow control is a choice per
route and per use case, made where the sender is, and today that is a request that awaits its reply.
`elastic.queue.dispatch.mailbox.size` (default 1024) is the number of waiting events above which a route logs a
warning; it is no longer a limit. This entry supersedes ADR-0024. It carries two parts of that decision forward
unchanged - the file FIFO as the only spill store, and dispatch off the event loop on a virtual thread per route as
the only dispatch mode - and replaces the third: the bounded mailbox, whose consumer waited on the event loop when
the mailbox was full. The maintainer's direction of 2026-12-10, after a field report.

**Context.** ADR-0024 moved a route's state machine and its spill I/O off the event loop, onto a virtual thread per
route, so that a burst on one route would not delay another. Between the loop and that thread stands a mailbox. It
had no limit at first; the review of that change (2026-07-05) bounded it at 1,024 events, "instead of growing the
heap without bound", and let the loop wait when it was full. The check made at the time ran a workload with a fixed
number of requests in flight, and under it the mailbox did not fill. Three facts decide what a wait on the loop
does:

- Vert.x gives a consumer that is registered from a thread that is not its own an event loop chosen by that
  thread's id (`VertxImpl.stickyEventLoop`, read in 5.2.3). An application registers its routes at start-up on one
  thread, so its functions, the flow engine, the actuator endpoints and the inbox that carries every RPC reply are
  served by ONE event-loop thread.
- The event bus queues a message for a consumer as a task of that loop (`HandlerRegistration.receive`), in a queue
  without a limit.
- A sender is not on the loop: `send` returns at once.

So when one route's mailbox was full, the wait held the thread that every route shares. The events for that route
queued on the loop in place of the mailbox - on the heap, as before the bound - and the events for every other
route queued behind them. The sender was not slowed. A field report fits this: a bulk batch, sent fire-and-forget,
reached a route faster than the route could spill, the route logged `dispatch mailbox full ... applying
back-pressure`, and at about that time the instance stopped answering its health checks. The cause in that
installation was not confirmed from its logs; the mechanism is reproduced here.

Measured on 2026-12-10 on a development machine: 300,000 events of 2 KB, sent fire-and-forget by four threads to a
route of five workers that each take 10 ms, while a second route is called every 10 ms.

| Hand-off | The second route's slowest answer | Tasks queued on the event loop |
|---|---|---|
| Bounded mailbox, 1,024 | 2,158 ms | 261,687 |
| Bounded mailbox, 4,096 | 2,445 ms | 256,920 |
| Mailbox without a limit (this decision) | 21 ms | 6 |

The bound did not slow the senders, which handed all the events over in half a second, and it did not lower the heap
in use: a peak of 1.4 GB with it and 0.9 GB without it, sampled twice a second. The stall lasts as long as the spill
of the backlog takes - about 130,000 events a second on that machine's disk - so a slower volume makes it longer.
Vert.x's blocked-thread check wrote nothing during the stall, because no single wait reached its two seconds.

**Decision.**

- **The event loop hands off and returns.** The consumer of a route's address adds the event to the route's
  mailbox, which takes every event, and returns. Nothing that runs on the event loop waits for a route: the engine's
  two other consumers, a worker's and a stream route's, submit their work to an executor and return.
- **A route's backlog is its own.** An event waits in the route's mailbox, in memory, until the route's dispatch
  thread takes it; that thread forwards it to a free worker or writes it to the route's overflow buffer. The buffer
  is ADR-0024's, unchanged: the first 20 events in memory, the overflow in append-only segment files under
  `transient.data.store`, a segment deleted as soon as it is fully read, nothing kept across a restart, and
  `ElasticStore` as the interface seam with one implementation. The Berkeley DB store, the `elastic.queue.store`
  switch, the `deferred.commit.log` property and the `elastic.queue.cleanup` route stay retired.
- **One dispatch mode.** Unchanged from ADR-0024: the file store's blocking I/O parks a virtual thread and does not
  pin its carrier, so every route dispatches on a virtual thread of its own, and the store and the dispatch model
  are not configured separately.
- **Flow control is a route's choice, made at the sender.** The engine slows no sender on this path. A wait on a
  stage that routes share is not flow control: it moves the backlog and couples the routes. A sender that must not
  outrun a route asks for a reply and awaits it - `po.request`, or a flow's task - with a bounded number of requests
  in flight.
- **The warning.** A route whose mailbox holds more events than `elastic.queue.dispatch.mailbox.size` (default
  1024, at least 20) logs a warning with its name, the number waiting and the level, once a minute at most.

**Alternatives.** (a) *A larger mailbox.* Measured above: 4,096 changes nothing, because a burst fills it in
milliseconds. (b) *Keep the bound and pause the consumer.* Vert.x buffers a paused consumer's messages up to a
maximum and discards the rest, so events are lost, or the buffer has no limit and is the same queue under another
name. (c) *Keep the bound and slow the sender*, by parking the sending thread while the route's mailbox is over its
limit. This is flow control, and this entry does not take it: it changes what `send` means for every caller, it
needs a rule for a sender that runs on an event loop and for a route that sends to itself, and whether a route
wants it depends on the use case. It is a proposal of its own. (d) *An event loop per route.* Once the loop never
waits it is not the scarce resource, and a route already has a thread of its own. (e) *Amend ADR-0024's clause in
place.* The maintainer asked for a new entry, so that the dispatch model stands in one record.

**Consequences.** `ServiceQueue` no longer waits on the event loop, and the line `dispatch mailbox full ...
applying back-pressure` is gone; the warning above stands in its place. The setting keeps its name and its default,
and an installation that set it keeps running: the value is now a warning level. The events that wait for a
dispatch thread are in memory, as they were on the event loop's queue before, so the heap is bounded by the sender
and not by the engine, and a bulk sender bounds its own requests in flight.
`ServiceQueueTest.aRouteThatCannotDispatchDoesNotHoldTheEventLoop` holds the decision: with one route's dispatch
thread held and 200 events sent to it, another route is served, the events wait in the held route's mailbox, and
the route then receives all of them in the order sent. The test failed on the bounded mailbox. ADR-0024 is marked
*Superseded*, its text left in place.

Declared as no part of this decision: a limit per route that slows the sender; how long a worker of a route is held
by what its function awaits - a function that returns a `Mono` to a caller with a reply address is held until the
`Mono` completes; and the other runtimes. The Rust engine and the two language packs have event systems of their
own, read on the same day: none has a stage that routes share and that waits for one of them. In the Rust engine a
full mailbox suspends the sender's own task, and in the Python and Node.js packs a route's mailbox has no limit.
What each does under a burst is a question for its own repository.

## ADR-0040 — Credentials and personal data in the application log: the engines and the language packs mask what their own lines write by one set of rules, as a best effort, declare what they do not mask, and ship an elective filter for the logger {#adr-0040}
**Status:** Accepted · **Date:** 2026-12-06 · **Serves:** vision-mercury-composable · **Formalizes:** log-masks-best-effort-declared
<!-- id: adr-0040 | status: accepted -->

**Abstract.** The four runtimes - this engine, the Rust port and the Python and Node.js language packs - write a
URL, a header and a configured value to the application log and to a trace annotation by one small set of rules.
The trace path of an inbound request is the method and the URI path. A URL that a runtime writes holds `***` for a
user id and password and no query string. The API fetcher's two header logs hold `***` for the credential headers.
A refusal names the key and not the value. The trace record is written whatever the log level says. Each runtime
ships an elective module that filters the logger's lines by the rules of a file, and each repository has a page that
says what is written where and what is written as it is. The masks are a best effort for the shapes a runtime can
recognise, and never a promise that the log holds no credential.

**Context.** Two small fixes on 2026-12-01 - an `Authorization` value in the tutorial mock's log line (#702) and in
the API fetcher's request-header log (#703) - led the maintainer to set a principle and to give the subject a sprint
of its own: a credential in a graph's state is not the issue, since the state lives in memory for the length of a
run; a credential in the application log is. A survey of both engines the same day read 798 logger calls and trace
annotations here and 380 outside the tests in the Rust port. It found that the trace path of an inbound request
carried the caller's query string into every trace record of the request, the log context, the exported span and
the audit store; that a URL was written in more than a dozen places by three rules, none of which masked a user id
and password, so that one supported configuration - a Schema Registry URL with basic credentials - put a password
into the codec's start-up line; that no shipped logging configuration filtered a message; and that the Rust engine,
which owns the only logger of its process, gave an application no place to add a filter. The proposal was raised as
RFC-0019 (#704), and the maintainer ruled on its open questions on 2026-12-04. The design is
`draft-design-specs/log-credentials-and-pii-masking.md`; its section 2 holds the survey's tables, its section 6 the
rulings and its section 7 the eight work packages, which were built from 2026-12-04 to 2026-12-06.

**Decision.**

- **The log is the concern, and a mask is a best effort.** What a runtime masks is what it writes itself and can
  recognise by shape. The application's developer, a person or an AI assistant, handles a credential by design, and
  the guides give the facts for that decision (*Credentials - security by design* in the skills reference). No page
  and no entry promises a log without a credential.
- **The trace path of an inbound request is the method and the URI path.** The query string and a fragment are left
  out at the HTTP edge of both engines and both packs, so that the path can be searched on a dashboard. A path
  parameter is written. A function reads its query parameters from the request, as before.
- **One rule for a URL that a runtime writes** to a log line, a trace annotation or a refusal: a user id and
  password become `***`, and the query string and a fragment are left out. The request itself is never changed. One
  public function holds the rule in each runtime - `Utility.maskUrl`, `util::mask_url`, `mask_url()` and
  `maskUrl()` - and one vector file, `mask-url-vectors.json`, is byte for byte the same in the four repositories; it
  holds the rule's declared limits as cases.
- **The API fetcher's two header logs** always save `***` for `Authorization`, `Proxy-Authorization`, `Cookie` and
  `Set-Cookie`, and `fetcher.mask.extra.headers` adds names. Where presence is the point, the name stays and the
  value becomes `***`.
- **A refusal names the key and not the value.** A refused setting or request is named by its key, its position or
  its fault. A target host that is written with a user id and a password is refused before the call, and for an
  Event-over-HTTP target the text says where a credential travels: in a request header.
- **The HTTP client's dump at DEBUG stays as it is.** DEBUG is prohibited in production, and the pages say what the
  level turns on.
- **The trace record is written whatever the log level says,** with no parameter, in the four runtimes. What can
  still stop it is a deliberate step, such as a filter on an appender, and not a level.
- **An elective filter for the logger in each runtime.** The rules of a `log-masking.yaml` - each a name, a pattern
  and a replacement, with a bound on a text's length for the file - are applied to a line's message, to each text
  value of a structured message such as a trace record, and to the text of an exception where the runtime's logger
  attaches one. Here it is `extensions/log-masking`, a rewrite policy for log4j2; the Rust engine makes its
  `PlatformLogger` public and the crate `mercury-log-masking` wraps it; each pack has a hook on its logger,
  `add_log_filter()` and `setLogWriter()`, and an extension of the same name. The
  rules mean the same in the four runtimes, held by `log-masking-vectors.json` and a sample rule file that are byte
  for byte the same in the four repositories. Nothing is filtered until an installation adopts the module, which it
  may extend or replace; a rule file that cannot be used stops the start; the filter costs time on every line.
- **What is not masked is declared.** Each repository's guide has a table of what is written where and a list of
  what is written as it is, over the whole surface. No runtime gains a detector of credentials or personal data: a
  list of patterns is never complete, and it teaches that an unmasked value is a safe one.
- **The language packs follow the engines.** They carry the trace end to end with the engine, so they take the same
  rules and the same vector files, after the engines have built them.

**Alternatives.** (a) Documentation only: it does not meet the ruling that a logged URL masks a user id and
password. (b) A filter in the logger in place of masks at the source: a trace annotation and a span attribute never
pass through the logger. (c) Masked values with the names kept in a query string, the first proposal: the maintainer
chose a path without a query string, which can be searched. (d) A list of credential parameter names, masking those
values only: never complete, and it reads as a promise for the rest. (e) The matched URL template in place of the
path: an operator searches the log by the actual path. (f) A switch for each mask: declined for the request-header
log, and a developer who needs the values has the Playground's dry run and the dump. (g) A parameter for the level
of the trace record: ruled out - the record is written. (h) The HTTP client sending a target's user id and password
as `Authorization: Basic`: offered and not chosen, since the client never supported such a target.

**Consequences.** An installation sees six changes, each an upgrade note of the release that carries it: the trace
path, `my_trace_path`, the log context's `trace_path`, the exported span attribute and the audit store's column hold
no query string, so a dashboard query that matched one matches no more; a URL in a line or an annotation holds none
either; a graph that read a credential header from the fetcher's header log gets `***`; the texts of some refusals
change, and an Event-over-HTTP target with a user id and a password is refused; an installation that ran the Rust
engine or a pack at `warn` gets one record for each traced function, and here the `Telemetry` logger's level no
longer decides; and a new module exists that changes nothing until it is adopted. The evidence: every work package
began with a test that failed against the code as it was - the URL
function and its vectors (#713, mercury #442), the trace path and the rule at its sites (#714, mercury #443), the
header rule (#717, mercury #446), the refusals (#718, mercury #447), the trace record (#719, mercury #448), the
filter (#720, mercury #449), the pages, with eight claims in this repository's claims registry (#721 and
mercury #450), and the packs (mercury-python #100 and #101, mercury-nodejs #160 and #161) - and the live drive of
2026-12-06, which ran each of the four runtimes twice, the released version as the control and then the build: a
request with a query string, a provider's URL with a user id and a password, a cookie, the level `warn`, the filter
off and on, and the audit store's column. Every control showed the value where this decision says it was, and no
build wrote it (`docs/test-reports/log-content-live-drive.md`).
[What the log holds, and what the engine masks](../guides/observability.md#log-content) and
[Log Masking](../guides/log-masking.md) are the pages.
Declared, and no part of the decision: the drive used a receiver, a stub provider and a stand-in for the model in
the place of a telemetry backend, a provider and a model, wrote the `text` format alone, and drove each runtime at
its own edge - its report lists what it did not cover; the libraries' own lines were not surveyed; the ways out of
a run that are not the log - an error response's body, the `env` actuator, a state store - were not surveyed; the
filter reads a text value and not its key, and does not reach the `context`
block of a JSON line or what never passes through the logger - an exported span, the audit store, a line that a
library prints by itself; a flow's own exception handler writes a failure's error as it is; and in the packs a
reply URL and a graph entry of the `ask-person` extension are masked in a line and not refused, and the line for a
function that fails with no caller waiting writes a structured error body in full. By the maintainer's ruling of
2026-12-06 an OTLP endpoint and the URL of an MCP server are no concern of this decision, since neither protocol
carries a user id and a password in its URL: the packs refuse such an OTLP endpoint when their forwarder starts, the
engines mask their start-up line, and no refusal is built for an MCP server's URL.

---

## ADR-0038 — Hot deploy and undeploy of graph sets: a certified set uploaded to a running engine, registered through the gate on every instance on demand through its own record, and removed by name {#adr-0038}
**Status:** Accepted (amended by [ADR-0042](#adr-0042), 2026-12-18: the folder mode stays in force as written, with one switch, `graph.hot.deploy`, in place of two and the throttle key renamed `graph.hot.throttle`; a second mode, `graph.hot.store=redis`, holds the sets in a deployment store, where the store's record is the allowlist and the revision marker, instances converge by an announcement and a reconcile and not on demand, a missing record does not remove a set by itself, and the request path reads nothing; the folder is recommended for local development and tests and the store for production) · **Date:** 2026-11-25 · **Serves:** vision-mercury-composable · **Formalizes:** hot-deploy-set-record-on-demand · **Amends:** [ADR-0011](#adr-0011) · **Extends:** [ADR-0027](#adr-0027)
<!-- id: adr-0038 | status: accepted | amended-by: adr-0042 -->

**Abstract.** A graph set can be deployed to a **running** engine and removed by name, with no restart and no rebuild,
under two switches that default to off. `POST /api/graph-set/deploy` takes the canonical `.pack` (ADR-0026, ADR-0027),
checks an optional `X-Graph-Set-SHA256` header against the bytes, reads the set strictly, requires it to be named after
its one main graph, refuses an id a manifest or another hot-deployed set owns, writes the files to the hot folder under
temporary names, runs every graph through the deployment gate of ADR-0011, swaps the compiled registry once, and writes
the set's record `<id>.deployed.yaml` last. `POST /api/graph-set/undeploy/{graph-id}` removes the set in one swap, the
record first and then its files; `GET /api/graph-set/deployed` lists the records with a status per set. The record is
both the allowlist and the revision marker: a lookup for a hot-deployed or unknown graph id reads it, reconciles the set
as a unit when it changed or is gone, and a restart re-registers every recorded set from the bytes its digest vouches
for - so several instances over one folder converge on demand, with no poll, no broadcast and no mesh. The maintainer's
sprint of 2026-11-24 (RFC-0017, five design rounds the same day), built in both engines (#673, #675, #676, #677; the Rust
twin mercury #424) and driven live on 2026-11-25 with the Java and the Rust engine on one folder
(`docs/test-reports/hot-deploy-live-drive.md`); the Playground's **Graph set deployment** view in dev mode and two
starter-template scripts are clients of the same three entries.

**Context.** Since ADR-0011 a graph model reaches the engine through the manifest at startup, and since ADR-0027 a set
reaches it packed, gated and deployed all or none - at a restart. The rapid-prototyping lane of 4.12.19 removed the
rebuild and kept the restart; nothing undeployed. The Vision's governance lifecycle - dry-run, certify, stage, approve,
production - had every step but the last as a mechanism. The maintainer's draft of 2026-11-24 asked for a third folder
beside the bundled models and the dev-mode workspace, where a certified set uploaded to a deployment endpoint is
registered without a restart and removed by an undeployment endpoint, behind feature switches off for a field
installation that has not adopted the AI SDLC, and for user-defined functions to move into language-pack sidecars so the
engine's own artifact stops changing when graphs do. The review's questions were how several replicas learn of an
upload without a poll (his direction: on demand), what the unit and the handle are (his direction: a set named after its
one main graph), how a graph reaches a function the static Event-over-HTTP map, loaded once at startup, has never heard
of (`server.url`), and how a developer uses the endpoints (a Playground view in dev mode, two scripts without it).

**Decision.**

- **The unit is a graph set, named after its one main graph.** A hot-deployable set has exactly one main graph and zero
  or more subgraphs, and the set name *is* the main graph's id - the pack file, the record, the undeploy path and the
  REST path are one string; `graph_id` in the manifest, when present, must equal it (400 otherwise). The main graph is
  served at `POST /api/graph/{graph-id}`; the **subgraphs are private**: reached from the set's own graphs through
  `graph.extension`, 404 at the graph and OpenAPI entries, refused from another set's extension - enforced at both
  edges, so a whole gate. A startup-lane set keeps ADR-0027's freedom of name and its public graphs.
- **Ownership.** A graph id is unique across the engine: a configured manifest owns its ids and one hot-deployed set
  owns an id. A set that carries a bundled graph's id, or an id another hot-deployed set holds, is refused with 409 and
  the owner named - a bundled id is never shadowed. Reuse across sets is by reference to a set of its own, never by
  containment; a composable function, by contrast, is reused by every graph that names its route.
- **One swap per deployment.** The compiled registry is one immutable snapshot replaced whole; a set is registered,
  replaced or removed as a unit, so a run never sees half of it. A re-upload of the same set name replaces the set all
  or none; the same bytes again change nothing. Suspended runs and asynchronous extensions across a replace or an
  undeploy are declared, not drained.
- **The record is the allowlist and the revision marker.** The hot folder holds, per set, the package, one file per
  graph and the engine-written `<id>.deployed.yaml` (set, version, SHA-256, time, graphs, files), written last by
  rename, deleted first on undeploy. A lookup for a registered hot-deployed id reads its set's record: the same digest
  means serve, a different one or none means reconcile that set under the lock and look up again; a lookup for an
  unknown id checks whether a record of that name exists; a manifest's id reads nothing. A restart reconciles every
  record in the folder. A `.pack` or `.json` no record names is ignored with a WARN: the endpoint is the only door at
  run time, as the manifest is at startup; a record written by hand is write access to the volume, the installation's
  perimeter. `graph.hot.deploy.throttle` (ms, default 0) is the one knob, the least time between two reads of a set's
  record.
- **Integrity.** The optional `X-Graph-Set-SHA256` header is the check that the bytes are the ledger's (400 on a
  mismatch, with the body's digest); the record and the log carry the digest. The strict read refuses a malformed
  package, not an altered one - bytes changed inside a string value still read as a well-formed set and pass the gate
  (found in the live drive) - so a pipeline sends the header. A refused upload leaves no file. A verifier route for a
  signature check inside the request path is a named seam, not built.
- **Two switches, off by default; the functions optional.** `graph.hot.deploy` registers the deploy function,
  `graph.hot.undeploy` the undeploy function, either the list; `location.graph.deploy` (default `file:/tmp/deploy`) is a
  `file:/` folder the application can write, outside the Playground's temp folder and every manifest's `unpack` folder,
  mounted as a persistent volume to survive a restart. The three functions carry `@OptionalService` on their switch, so
  with a switch off the function never registers, REST automation skips its entry at startup and the URL answers **404**
  as any unknown path does - the maintainer's ruling on 2026-11-25, after the drive found the design's draft had said
  503: an engine that does not hot deploy serves no entry and discloses nothing. **503** naming the key is the answer when
  a switch is on but the engine turned hot deployment off for the run because the folder is refused (the temp folder,
  inside it or above it, or a folder it cannot write); a hot folder that meets a manifest's `unpack` folder refuses that
  manifest's sets instead, since the hot folder is configured first. The 4.12.19 rapid-prototyping lane and the bundled
  models are unchanged.
- **The deploy answer carries an advisory, never a refusal:** the `task` routes the set names (known here, unknown, or
  remote through `server.url`) and the `graph.extension` targets outside the set (known, unknown, or another set's
  private subgraph), so a dependency on a function, another set or a bundled graph is visible at deploy time.
- **A task's provider on the node.** A node that consumes a `task` route (`graph.task`, `graph.suspend`, `graph.resume`)
  may name its function's provider: `server.url`, the provider's Event-over-HTTP endpoint with `${...}` substitution
  resolved per instance at registration and `/api/event` supplied when the URL has no path, and `server.header[]`,
  `name: value` transport headers such as a gateway's token. The provider named on the node wins over a local function
  and over the static map; the reachability check is skipped and the provider's answer is the node's error - its 404
  for a route it lacks, its 403 for a function it does not publish, since the Event API serves public functions only and
  a provider's function must be public (found in the live drive: the engines publish none; a language pack's extension
  publishes its functions); `for_each` calls one element at a time; the gate refuses the property on another skill, a
  header without a URL, and a URL not absolute after resolution. The static map stays the installation-wide binding; the
  node's URL is the graph's own binding, caller-side knowledge as the map is, so `event-api-local-routes-only` stands.
  The posture this serves: user-defined functions live in sidecars, and the engine's artifact stops changing when graphs
  do.
- **Two developer surfaces, both clients of the same entries.** In dev mode the Playground's **Tools → Graph set
  deployment** opens the packaging panel's Deploy view: pack and deploy the assembled set in one step or a dropped
  `.pack`, the package's SHA-256 computed in the browser so it can go to the ledger from the same screen, an expected
  digest sent as the header, the deployed sets listed with an undeploy behind a confirmation, the switches named when
  the engine has them off. For an engine without the Playground, `templates/starter-graph/scripts/deploy-graph-set.mjs`
  and `undeploy-graph-set.mjs` (zero dependencies; `--engine`, `--file`, `--sha256`, `--header`, `--digest`, `--list`,
  `--graph`; exit 0, 1 on a refusal, 2 on a usage error), the folder's only copy, which the Rust repository carries byte
  for byte. The engine changes nothing for either.
- **Both engines, one record format.** The Rust twin (mercury #424) shares the record, the switches, the messages and
  the webapp bundle, so the two engines converge on one folder; one difference in the port is declared - its state lock
  is a plain mutex, so no registry read that runs the refresh hook may be called while it is held.

**Alternatives.** (a) *A periodic check of the folder (round 1's option B, `graph.hot.deploy.sync`):* a thread, an
interval and a window in which replicas disagree, for a question one small read per request answers; rejected by the
maintainer for on-demand registration. (b) *A broadcast over the service mesh:* ADR-0006 keeps the mesh opt-in, so it
cannot be the default path. (c) *A per-graph file check (`file.exists()` on `<graph-id>.json`):* a replacement keeps every
file in place, so other instances keep the old version until a restart, and each graph of a set would refresh alone,
losing ADR-0027's all-or-none; hence the record as the marker. (d) *One global revision file:* two administrators
deploying different sets write the same file, a last-writer race the per-set record removes. (e) *Loose JSON upload:* the
set is the certified unit (D1). (f) *Switches default on:* a write path turned on in every field installation at the next
upgrade. (g) *A configured server alias instead of `server.url` on the node:* keeps the URL out of the graph but needs an
engine configuration change per server, a reloadable map a second artifact to coordinate with each set. (h) *Registering
the deploy functions always so that a switch off answers 503:* the maintainer kept the optional-service shape; an entry
that is not served discloses nothing, and 503 keeps a meaning of its own.

**Consequences.** ADR-0011 is amended: deployment stays explicit and gated - the only doors are the manifest at startup
and the deploy entry at run time, both through the gate - but it is no longer restart-scoped for a set uploaded under the
switch, and a set may register at first use on an instance that did not receive the upload, still only through the
record and the gate; hot-dropping a file still does nothing, and compiled-or-404 stands. ADR-0027 is extended: the set is
the unit of run-time deployment too, a hot-deployable set is named after its main graph and exposes it alone, and the
loader's pieces (`load`, `gate`, `register`, the digest, the normalized path) are shared by the startup loader and the
hot-deploy functions. Three claims pin the rules (`hot-deploy-set-owns-its-ids`, `hot-deploy-one-swap-per-set`,
`task-provider-on-the-node`) on both engines. Declared, not engineered: a suspended run resumes on the set that is
registered when it resumes; the collision rules above; the public-function rule for a provider. Follow-ups from the
drive, operational polish for a later increment: an INFO line when the on-demand reconcile registers another instance's
deploy (the undeploy side logs); the list entry under off-for-this-run answers 200 with the default folder; a stray
`.json` draws no WARN where a `.pack` does; the deploy INFO line carries no caller address. Out of scope, with seams
left: the certification means (the ledger or the signature is the field's; the verifier route the seam), authentication
(the gateway's, or `rest.yaml`'s `authentication` option), the operational dashboard (the list entry its read). The
design spec is `draft-design-specs/hot-deploy-undeploy-graph-sets.md`; the live drive is the evidence. Serves the
Vision's governance lifecycle: graph models promote to production as standard endpoints, now without a restart.

---

## ADR-0037 — The mini-scheduler picks one instance by the state resolver's conditional claim and one site by the environment store; `leader.election` over a service mesh is retired {#adr-0037}
**Status:** Accepted · **Date:** 2026-11-20 · **Serves:** vision-mercury-composable · **Formalizes:** scheduler-resolver-conditional-claim · **Supersedes:** [ADR-0030](ARCHIVE.md#adr-0030)
<!-- id: adr-0037 | status: accepted | supersedes: adr-0030 -->

**Abstract.** At every scheduled point the mini-scheduler answers two questions with two functions the application provides:
which site runs the jobs - the environment store of ADR-0030, carried forward here unchanged - and which instance of that
site runs this firing - the state resolver's `expires`, one conditional write that claims the job on its name. A third
mechanism, `leader.election: true`, picked the instance with the lowest origin id among the schedulers found over a
minimalist service mesh (`cloud.connector=kafka`) and left the resolver unasked. It is retired in 4.12.31: the key is
ignored with a warning at startup, the `cron.scheduler` route is no longer registered, and the executor no longer searches
the mesh. Eric's direction of 2026-11-20, delivered in PR #659. This entry supersedes ADR-0030 so that the decision about one
site and the decision about one instance stand in one record, and because ADR-0030's context and decision name leader
election as a mechanism the module still had.

**Context.** The mesh election predates the conditional claim. When the resolver's `expires` was a read of the previous
run's time, two instances that fired in the same second both ran the job, and the mesh gave the scheduler a membership list
to pick from - at the cost of a Kafka cluster, the kafka-connector dependency and the presence monitor, which ADR-0006
reserves for cross-instance RPC and service discovery. 4.12.29 made `expires` a claim in one conditional write on a unique
key on the job's name, with the asking instance's origin id as `_origin` in the parameters, which the module README's
PostgreSQL and MongoDB examples implement; measured on 2026-11-04 with eight instances asking at the same instant, exactly
one wins. From then on the mesh answered a question the database already answered. Kept "for backward compatibility", the
switch sat beside `deferred.start` in the cron file, in the configuration reference and in the guide's section on picking one
instance, and an AI agent preparing a deployment read the two as combinable - a service mesh mixed with a state resolver -
although the resolver's `expires` was never asked when the mesh elected. Two switches for one question.

**Decision.**

- **One instance: the claim.** With more than one instance of a site, the state resolver's `expires` claims the job in ONE
  conditional write on a unique key on the job's name, succeeding only when the window has passed or `_origin` already holds
  the claim, so the database picks one winner and the loser is answered at once; `start` and `end` record the run. The
  resolver is the application's, written against its own database; the module README's worked examples are the template.
  `deferred.start` spreads the instances' questions over nine seconds and picks nothing. A slow resolver is retried with the
  same `_origin`, not given a longer timeout.
- **One site: the environment store.** ADR-0030 stands unchanged: `scheduler.environment.name` declares this instance's
  environment, the active environment lives in the store named by `scheduler.environment.store` (`type=get` / `type=set`),
  is read at every scheduled point before a job runs, and a standby instance skips the firing with one log line while an
  operator's manual run is honoured; the switch is the application's REST endpoint, and an installation that configures
  nothing runs as `prod`.
- **The order at a scheduled point.** The environment first, then the claim, then the job; ADR-0030's "the job's normal path
  (leader election or the state resolver, then the job)" now reads "the state resolver, then the job". An operator's manual
  run bypasses both and is honoured, because it is explicit.
- **`leader.election` is retired, not refused.** A cron file that carries the key, with either value, loads with a warning
  naming the key as retired and continues; the scheduler registers no `cron.scheduler` route (dropped from the reserved
  names), makes no `EventEmitter.search`, and its documentation no longer points at the service mesh. A scheduler application
  needs no mesh for any reason of its own.
- **The rule that generalizes.** When two configuration switches answer the same question and one of them is sufficient, the
  other is retired rather than documented around: a documented precedence is one more rule to learn, and the one an agent
  gets wrong first.

**Alternatives.** (a) *Keep `leader.election` and document it as mutually exclusive with the claim:* the confusion came from
a documented back-compatibility option; a precedence rule would be one more. (b) *Refuse a cron file that still carries
`leader.election: true` at startup:* the examples shipped the key as `false`, so field cron files carry it, and failing
them for a key that changed nothing is a worse upgrade than ignoring it with a warning. (c) *Keep the mesh election for
installations that run a mesh anyway:* their resolver already receives `start` and `end`, and its `expires` is one
conditional write away from the claim, so the mesh saves them nothing. (d) *Quartz's own cluster mode against a JDBC job
store:* an alternative outside the scheduler's contract, still named in the guide.

**Consequences.** An application that set `leader.election: true` needs the conditional claim before it runs more than one
instance (the CHANGELOG's upgrade note); one that left the key `false` or absent is unchanged. The module no longer
registers a route conditionally or depends on mesh membership, so its behaviour with one instance and with many is the same
code path. `scheduler-resolver-conditional-claim` is the fact this entry formalizes; ADR-0030's `scheduler-active-environment-store`
is archived, its substance carried in the "one site" clause above. The Rust port and the language packs have no scheduler.
Deferred, from ADR-0030: a built-in environment store over the framework's own data extensions, and a built-in state
resolver beside it.

---

## ADR-0036 — Essential tools for agent loops: files inside one workspace, the web inside an allowlist, a knowledge graph inside one database and a clock as language-pack functions with published catalog rows; a product's own front door bound from its MCP server, by recipe {#adr-0036}
**Status:** Accepted · **Date:** 2026-11-18 · **Serves:** vision-mercury-composable · **Formalizes:** agent-tools-built-or-bound
<!-- id: adr-0036 | status: accepted -->

**Abstract.** The tools an agent loop names beyond its use case's own routes come from two sources, both outside the
engines. Twelve *built-in* tools are composable functions of a language-pack extension, `extensions/agent-tools/`
(Python and Node.js in lockstep), each shipping the catalog row an author copies onto the graph: `file.read`,
`file.write`, `file.list`, `file.search` and `file.extract` inside one workspace root; `web.fetch` and `web.crawl`
inside an allowlist of hosts; `graph.schema`, `graph.query`, `graph.write` and `graph.ingest` inside one openCypher
database reached over the Bolt driver; and `time.now`. Every sandbox is a key of the pack's configuration certified
with the deployment, never an argument of a call; a tool whose sandbox is not configured does not register; results
are text, capped and untrusted; every refusal is a 400 naming the rule and the key. Everything else an agent needs from
a product's own front door - a repository, a code forge, a browser, the database vendor's server - is *bound* from an
existing MCP server through the pack's MCP binding (ADR-0033), by recipe: the server-file entry, the input-schema
digests the binding pins, the bind lines and a row rewritten for the graph, with a gated test that re-reads the
digests. The engines contribute no tool code: a graph names routes, `llm.run` validates and dispatches, and the
Event-over-HTTP map reaches the pack.

**Context.** ADR-0033 made a tool a route and the catalog data certified with the graph, and the diagram assistant
proved it with one tool from one MCP server. The next graphs wanted to read the file a person pointed at, write a note,
fetch a page, keep what a model extracted; without a shared set every graph would repeat the same security decisions -
which directory, which hosts, how big a result, what counts as a write - and the field's bespoke agent loops each
carry their own tool code, which is what Track 2 of the Vision exists to consolidate. Eric's topic of 2026-11-16
(design sprint 4) asked for the essential set; on 2026-11-17 he proposed the knowledge graph - documents ingested
once, rules extracted into a graph, never re-scanned - asked which reference MCP servers exist, and ruled R1-R16 (the
spec's section 11): `file.search` added, the pack extension, the in-house HTML-to-text, the gated registration, the
graph tools over Bolt with their two gates, the clock, `file.extract`, the recipes, `sql.query` out. The design is
`draft-design-specs/agent-essential-tools.md` (RFC-0013; sections 13 to 16 hold the build notes and the defaults set
without a ruling).

**Decision.**

- **A built-in tool is a composable function**, declared with `preload` in the pack extension and addressed by a route
  that names the capability. The loop, the catalog and the graph see nothing special about it, so a built-in may later
  be served by an MCP tool behind the same route, or an MCP tool by a built-in, and the graph does not change.
- **Each tool ships its catalog row** - the name the model sees, the description it reads, an input schema in the
  loop's closed vocabulary and `write: true` where it applies - as files and through a `describe` command, byte for
  byte identical across the packs and pinned by their tests; the loop's pre-flight check still certifies what the
  graph names.
- **The sandbox is deployment configuration.** `tools.file.root` (hidden entries invisible), `tools.web.allow`
  (private, loopback and link-local ranges refused, the resolved address pinned against DNS rebinding, redirects
  re-checked, `robots.txt` honoured, sizes, pages, depth and pace capped) and `tools.graph.uri` with the two gates
  `tools.graph.write` and `tools.graph.delete` (reads in read transactions, a write clause refused before it is sent)
  are reviewed with the deployment and answer "what can this agent reach?" without reading code. An unconfigured tool
  is a 404 to the pre-flight check, never an open door; limits are defaults a deployment lowers and never raises past
  the tool's caps.
- **Results are text, capped and untrusted.** No binary leaves a tool; each caps its own result; a page's or a
  document's own status and content are a result, never the tool's error or an instruction the loop obeys. A refusal
  is a 400 naming the rule and the key, returned to the model as the call's error; only the loop's own machinery fails
  the node. A tool logs the route, the status, a count and a host - never a path's content, a page's text, a query's
  parameters or a full URL.
- **Few, essential, boring - and the agent's own knowledge graph is in.** No shell, no arbitrary HTTP request, no SQL
  against a system of record: a use case with such a need writes a wrapper route and certifies it on its graph. The
  graph a deployment configures is the agent's own store: `graph.ingest` merges what a model extracts - nodes by key
  and label, relationships between keys, every value a parameter, a `source` on each - idempotently, so documents are
  read once and queried many times. The transcript store holds a turn, the audit store what was said (ADR-0035), the
  knowledge graph what was learned.
- **Build or bind, by rule.** A capability is built when its sandbox must be the pack's, when the pack's process must
  not depend on a second runtime, when the contract must be portable across backends, or when it is a few lines; it is
  bound from an existing MCP server when that server is a product's own front door, maintained by its vendor, with the
  surface that would be written anyway. A bound tool is governed like a built-in: the row on the graph carries the
  description the model reads, never the server's; its writes are `write: true`; the binding pins the input-schema
  digest and refuses to boot when the server changes it; a gated test re-reads the digests of every recipe. The
  reference servers Memory, Sequential Thinking and Everything are left off graphs.
- **Supervision is the node's, unchanged.** A built-in or bound write waits for a person under the default mode; an
  ingestion node declares `mode: auto` knowingly, on the graph. The Playground's `site-notes`, `document-ingest` and
  `document-query` are the reference shapes.

**Alternatives.** (a) The reference MCP servers (Filesystem, Fetch) through the binding as the default: zero code,
but a child process and a second runtime per server, the server's schemas and descriptions, controls that differ from
the ones a deployment certifies here and no crawl; kept as an installation's alternative behind the same routes, by
recipe. (b) Engine-side functions in `extensions/agent-loop`, Java and Rust in lockstep: no pack needed, but an agent
deployment runs a pack for `llm.chat` anyway, the web libraries are weaker there and every tool would be written twice.
(c) A generic `http.request` tool: rejected - a URL the model chooses is the server-side request forgery the web tools
exist to prevent; an API a use case needs gets a wrapper route with its own schema. (d) Neo4j's own MCP server in
place of the graph tools: zero code, but no structured ingest (a model would write the `MERGE` statements), APOC for
its schema tool, and no portability across openCypher databases; kept as a recipe. (e) `sql.query` against a system of
record: out of version 1 by ruling; a system of record gets a wrapper route. (f) Sandboxes as call arguments or as
prompt text: an argument the model chooses is not a boundary and a prompt is not a certification artifact.

**Consequences.** The packs gain one extension with twelve routes, two optional extras (`graph`, `documents`), an
in-house HTML-to-text and the catalog files, in lockstep; the engines gain no code - two documentation pages
([Built-in Agent Tools](../guides/agent-tools.md), [Tools from MCP Servers](../guides/tools-from-mcp-servers.md)),
the Playground's three graphs with a synthetic corpus and token-free tests, and Event-over-HTTP entries, one route
each. An author copies a row and sets a configuration key; a field installation gets a server-side knowledge graph fed
by agents and governed like any database, with an openCypher contract that lets it choose the database. The evidence:
the live drives of 2026-11-17 through both packs on Haiku 4.5 (`docs/test-reports/agent-tools-live-drive.md`) - four
documents into 47 nodes and 43 relationships with every node carrying its source, no fact doubled across six ingests
and two packs, questions answered with sources, notes written after a person's approval, and seven findings folded
back into the graphs, the packs and the pages; and the recipes of 2026-11-18, the digests of 95 tools of seven servers
read through both packs' `describe` with identical results, GitHub's hosted server with a maintainer's token, and
checked live by the packs' gated tests. What stays open is version 2 (the spec's section 9) and the other toolsets of
GitHub's server; a graph that must stay clean adds a uniqueness constraint on `key` per label through `graph.write`,
since idempotence is the tool's and the keys are the model's.

---

## ADR-0035 — The transcript audit store: every model turn of an agent loop recorded by the language pack, off the turn's path, in a governed store with a published schema {#adr-0035}
**Status:** Accepted · **Date:** 2026-11-17 · **Serves:** vision-mercury-composable · **Formalizes:** transcript-audit-published-contract
<!-- id: adr-0035 | status: accepted -->

**Abstract.** An agent loop's transcript lives in two stores with two jobs. The *working store* of
ADR-0033 stays as built: the language pack's helper keeps the conversation in Redis (or memory) under
a compare-and-set on the turn count, with a time to live that is the transaction's own. Beside it, an
*audit store* keeps every model turn durably, append-only, indexed for people and kept on the
installation's policy: one conversation row (the reference, the business correlation id, the graph
and the node, the model, the status, the turn count, the times, the token totals, the first turn's
system prompt and tool catalog) and one turn row per model turn (the trace id and path, the UTC
bounds, the stop reason, the status, the provider's request id, the usage, the messages the turn sent
and the assistant's content blocks as returned, the normalized calls). The pack is the only writer,
asynchronously: after the working store accepted a turn, `llm.chat` sends one local event to
`transcript.audit`, a composable function of the helper's process with one instance, which reads the
working record - version 2, carrying each turn's facts inside the same compare-and-set - and writes
what the store lacks; the closing turn sends an integrity check behind its write, and only after the
check holds every turn is the working record released. A sweep repairs what a lost event or an outage
leaves. PostgreSQL is the reference store with a published schema
([Transcript Audit Schema](../guides/transcript-audit-schema.md)); the engines contribute identity
only, two headers set by `graph.task` and copied by `llm.run` (`x-graph-id`, `x-node`), never content.

**Context.** Telemetry carries no content by rule (ADR-0033 and the loop spec's section 10), so the
only place a prompt, a completion or a tool call's arguments ever existed was the working store, under
a key nobody outside the loop knew, for as long as a time to live that `retention` set to zero by
default. A person who had to answer "what was the model told, what did it say, what did it call, for
this transaction on that day" had no store to ask, no index to ask it by and no retention policy to
rely on; the concept paper's Q4 (audit capture) was open. Eric's framing (2026-11-16): the working
store's expiry is the transaction's; at the end of a graph's processing the transcript is saved to a
persistent store, indexed by trace id, correlation id and UTC time, with a published schema so each
field installation may implement its own. His rulings of 2026-11-17 set the shape: every turn,
asynchronously, by a composable function behind a local event; a failed write logged and never
blocking; the end of a run a data-integrity check in the same function, so that it runs after the
writes with no race and the deletion of the working record is deferred until after it. The
design is `draft-design-specs/transcript-audit-store.md` (RFC-0012, rounds 1 and 2; its section 14
holds the build precisions).

**Decision.** The two lifetimes are separated and the audit never touches the turn's path. (1) The
record is the carrier: version 2 of the working record holds each turn's facts, saved inside the
compare-and-set that accepts the turn, so the audit never records a turn the conversation did not
take and the function reads nothing but the record. (2) One function, one instance: `transcript.audit`
is a private `preload` route with a single worker, so a conversation's writes and its check are
ordered by the mailbox, not by a lock, and the check can never overtake the write it verifies. (3)
Two events: `{conversation, turn}` after every accepted turn, `{conversation, check: true}` behind a
closing turn and from the sweep; the check counts the turns the record holds against the rows the
store holds, writes the missing ones and releases a closed record to its `retention`, leaving an open
record filled but never released. Until its check a closed record waits with
`llm.transcript.audit.grace` (one day) instead of `retention`; its `audited` mark - a third hash field
the compare-and-set never touches - is set by the check after the release, so `audited < turn` means
the check has not completed and the sweep (`llm.transcript.audit.sweep.ms`, sixty seconds, one replica
per interval on Redis) re-sends it. (4) Writes are idempotent (`ON CONFLICT`) and the conversation's
totals are recomputed from its turn rows, so a replayed write stays exact; a failure is logged by type
and SQLSTATE, never by message, because a constraint violation quotes the row. (5) PostgreSQL first,
psycopg 3 in Python and `pg` in Node.js as optional extras; the schema is the contract an installation
re-implements on another database (the two tables, the key semantics, the status values, the three
indexes); JSON travels as text cast to `jsonb` and stamps as text cast to `timestamptz`, so both packs
run the same statements; `request` is the array of messages a turn sent and `response` the array of
assistant blocks. (6) Retention and purge are the installation's: `expires_at` is written from
`llm.transcript.audit.retention` (365 days), the helper runs no purge, a sample purge ships for the
developer. (7) The engine stays blind: `graph.task` sets `x-graph-id` and `x-node` on every task
request after the input mapping, `llm.run` copies them onto each `llm.chat` turn, and a caller that
sends neither leaves the columns null.

**Alternatives.** (a) Write at the end of the run only (Eric's first framing): loses every run the
loop stops or that is never resumed, since the helper never learns of it. (b) Every turn with a
synchronous write on the turn's path and a `required`/`best-effort` switch (round 1): the write
could slow or fail a turn; withdrawn for the function behind a local event. (c) The engine as the
writer: rejected, the engine never holds a transcript (ADR-0033). (d) A second Redis key for the
facts: a record and its facts would be two writes; the facts live in the record. (e) A per-conversation
lock or a sharded writer: the mailbox of one instance already orders a conversation's events; sharding
is the extension if the rate ever asks for it. (f) Binding a database's MCP server for the audit:
the audit is a side effect of a turn inside the helper, not a tool of the model.

**Consequences.** Every model turn of every agent loop run is queryable by transaction (the
correlation id spans a suspend and a resume), by request (the trace id) and by time, in a store the
installation governs with roles, TLS and its own retention; the content is personal data until proven
otherwise, and the audit does not redact. The turn's latency is the model's: in the live drive of
2026-11-17 (`docs/test-reports/transcript-audit-live-drive.md`) five conversations on both packs
landed every turn, a stopped database cost a logged failure and one sweep interval, and a resume
served by the other pack from the first pack's record was indistinguishable from a single-pack run;
the drive added a server-side `statement_timeout` to both pools, since a stalled database must fail
like a stopped one. A field installation that keeps another database implements the published schema
behind the same helper interface. The knowledge a model extracts does not belong here but in the
agent's own knowledge graph (RFC-0013): the transcript store holds a turn, the audit store holds what
was said, the graph holds what was learned.

---

## ADR-0034 — A `DECIMAL` result carries at most a configured number of decimal places: an application default and a node-level `precision` {#adr-0034}
**Status:** Accepted · **Date:** 2026-11-17 · **Serves:** vision-mercury-composable · **Formalizes:** decimal-result-precision-limit · **Supersedes:** [ADR-0025](ARCHIVE.md#adr-0025)
<!-- id: adr-0034 | status: accepted | supersedes: adr-0025 -->

**Abstract.** The result of a `graph.math` `DECIMAL:` statement carries at most a configured number of
decimal places: the node's `precision=` when it has one, else the application's
`big.decimal.precision` (default 6). A result with more decimal places is rounded `HALF_UP` to the
limit; one with fewer keeps its computed scale, so the limit never pads. The limit applies to each
statement's result, never to the arithmetic inside the expression, which stays exact with the
34-digit division context of ADR-0025, and an `EXECUTE`'d module takes the calling node's limit. The
setting is a whole number from 0 to 1000, checked by `CompileGraph` at deploy. This supersedes the
"no application default" clause of ADR-0025; the statement, the exact arithmetic, the canonical
strings at rest, the comparison rule and the shared conformance vectors stand.

**Context.** ADR-0025 made exactness a statement-level declaration with nothing to configure: a
result kept whatever scale the arithmetic produced, and rounding was explicit, `round(x, scale,
mode)`, statement by statement. A field installation then computed financial rules from inputs of
several sources, each with its own number of decimal places (a rate at four places, an amount at
two, a factor at six), so a product's scale was the sum of the inputs' and a non-terminating
quotient came back with 34 significant digits. The only way to a consistent rounding policy was a
`round()` on every statement, which is verbose and, missed on one statement, silently inconsistent.
The field asked for the precision of the decimal point to be configurable (Eric, 2026-11-17), with a
default in `application.properties` and an optional parameter on the `graph.math` node.

**Decision.** The limit is a *cap*, not a fixed scale: it rounds what exceeds it and leaves what does
not, so the canonical string of a result within the limit is exactly what ADR-0025 produced and a
graph whose results stay within 6 places is unchanged by the default. Rounding is `HALF_UP`, half
away from zero, the dialect's money rounding (`f:round`, `round()` in `COMPUTE`); a statement that
needs another mode says `round(x, scale, mode)` within the limit. The limit is applied once, to the
statement's result in `graph.math`, by `DecimalEvaluator.evaluate(expression, maxScale)`; the
arithmetic inside an expression keeps ADR-0025's exactness, so `1 / 3 * 3` rounds to `1.000000`
rather than accumulating a per-operation error, and `DecimalEvaluator.evaluate(expression)` stays
unbounded for the conformance vectors. A `round()` to more places than the limit is rounded again to
the limit, which is declared in the guide: a node that needs more places raises its `precision`. Two
levels only: the application default covers the installation's policy and the node is the unit a
product owner reads and certifies; a graph-level setting would be a third level with little to say.
The node property is validated by `GraphModelValidator` so a malformed value fails at deploy, the
application property at the first `DECIMAL` statement, naming the key. The name `precision` follows
the field's request and the property name `big.decimal.precision`; the dialect's `round(x, scale,
mode)` keeps `scale` for the same quantity.

**Alternatives.** (a) A cap with `HALF_UP` at the statement's end — chosen. (b) A fixed scale that
pads (`setScale` unconditionally): every existing result's text changes (`"11.28"` would become
`"11.280000"` by default), the shared vectors and every field graph with it; a fixed scale is
formatting, and `round()` already gives it where a statement wants it. (c) Keep ADR-0025 as it was,
`round()` on every statement: what the field had; the policy lived in every statement instead of one
place. (d) A limit inside the arithmetic, as a division context or a per-operation scale: trades
the exactness within an expression for nothing the result needs. (e) A graph-level setting: a third
level between the application and the node. (f) A configurable rounding mode beside the limit: not
asked for; `HALF_UP` is the dialect's money default and `round()` states any other mode.

**Consequences.** A READ item at release: a `DECIMAL` result that had more than 6 decimal places is
rounded to 6 unless its node sets `precision` or the application raises `big.decimal.precision`.
Every executing engine applies the same limit at the same place: the Rust twin's `graph.math` reads
the same node property and application property and rounds the statement's result the same way, so a
graph deploys unchanged on both; the conformance vectors, which exercise the evaluator, are
unchanged, and the graph-level behaviour is covered by the Java fixture `unit-test-decimal-precision`
and `DecimalPrecisionTest`. The `f:decimal*` plugins of Event Script are not affected; their rounding
is `f:decimalRound`. The Playground help carries the rule, so the bundle was rebuilt. ADR-0025's
abstract is otherwise intact: the statement, the exact `+ - *`, the 34-digit non-terminating
quotient, the explicit `round()`, the refusals by name, the canonical strings at rest and the
numeric-string comparison rule all stand; only "no application default" falls.

---

## ADR-0033 — The agent loop: `llm.run` in the engines maps tool names to routes; model turns and MCP bindings in the language packs {#adr-0033}
**Status:** Accepted · **Date:** 2026-11-14 · **Serves:** vision-mercury-composable · **Formalizes:** agent-loop-tool-names-map-to-routes
<!-- id: adr-0033 | status: accepted -->

**Abstract.** A graph node whose model calls tools while it reasons is `llm.run`: engine-side function code in the opt-in
module `extensions/agent-loop` (Java; the Rust port's crate `mercury-agent-loop`). The graph certifies the tool catalog as
data, and each row maps an API-safe tool name to a composable route. The loop sends each model turn to `llm.chat` on a
language pack's LLM helper, which keeps the transcript in its own store and returns a reference; the loop calls the routes,
validates every input, holds a marked write for a person, and returns an envelope the graph routes on. MCP bindings are
routes of the packs, one per allowlisted remote tool. Proposed as RFC-0011 in [`RFC.md`](RFC.md) on 2026-10-28, reviewed in
seven rounds to 2026-11-04 and approved on 2026-11-03, built as steps 1 to 3 and 5 of its build plan (mercury-python #46 and
#47, mercury-nodejs #114 and #115, #605, #606, #609 and #611 here, mercury #403 to #407), shipped in Java 4.12.29 and Rust
4.12.30, and accepted on 2026-11-14 after the end-to-end drive through both packs, negative control first (PR #624; the
evidence is `docs/test-reports/agent-loop-live-drive.md`). The design spec is `draft-design-specs/llm-helper-agent-loop.md`.

**Context.** Track 2 of the Vision, the graph as AI SDLC, puts AI in the production execution path: a node whose model
reasons with tools, under governance, where today each such use case is a bespoke agent loop. Three constraints shaped the
seam: the engine core stays LLM- and vendor-free (ADR-0001's decoupling, the concept's attachment at the function tier);
enterprise LLM access is platform-mediated and lives in the packs; and a graph is certified by a product owner, so what an
agent can do has to be visible on the graph, not buried in code or in a server's self-description.

**Decision.**

- **Narrow loops, composed by the graph.** Each loop has one question and a few tools; a graph holds several loop nodes,
  each with its own catalog, mode and turn limit, and a use case grows by adding nodes, never by widening one.
- **`llm.run` is engine-side function code**, in `extensions/agent-loop`, not engine core. It links no provider SDK, no MCP
  client and no store client; the `llm.` prefix marks every node whose result is model output.
- **The model turn stays `llm.chat` in the packs, with a loop contract.** The pack keeps the transcript append-only, in
  the provider's format, in its own access-controlled store (memory, or Redis for more than one replica), pins the model
  at the first turn, and returns a reference with the calls normalized as `{id, name, input}`; the loop answers
  `{id, output | error}` with the expected turn count, and a stale turn is 409. The transcript never crosses an engine
  codec. Compaction, if a loop ever needs it, is the provider's server-side compaction in the pack, never the loop's.
- **A tool name maps to a route.** The catalog is a skill-less dataset node under the graph's island, certified with the
  graph: name, description written on the graph, an input schema from a closed JSON Schema subset, route, `strict`,
  `write: true` for a tool that writes, or `ask: true` for a question to a person. Before the first turn the loop checks
  the catalog and that every route is served; it validates each input before dispatch. An unknown name, an invalid input
  or a failed call goes back to the model as that call's error; only the loop's own machinery fails the node.
- **Approval comes in two kinds.** The node's mode governs the use of tools: `write` (the default) holds a marked write
  for a person, `auto` runs every call, `manual` holds every call, `unattended` refuses a marked write; a write runs
  unasked only under a declared `mode=auto`. A turn holding a waiting call runs none of its calls; the envelope carries
  every call with its arguments; the graph suspends; the resume runs the calls from the restored state, matched to the
  decisions by id, and a refusal's note goes back to the model as the call's error. Separately, a business decision rides
  the verdict for the graph's own decision node.
- **State stays small and the settings are on the node:** `max_turns` (10), `result_limit`, `transcript_ttl`, `retention`
  (0) and `timeout`, each with a global default. Telemetry is mandatory and carries no content.
- **Agent graphs are asynchronous.** Unattended: `graph.extension` with `async=true`, with `for_each` fan-out, an HTTP 202
  advice and a notification at the end. Watched: progress events, numbered per sender and carrying the correlation id,
  the graph and the node, with `llm.run`'s own run, turn, tool and approval events, to the caller's return route: a REST
  entry with `stream: true`, the WebSocket entry `/ws/graph-run/{graph_id}`, or a declared `x-return-path`.
- **MCP bindings live in the language packs**, on the official MCP SDK: servers named in the pack's configuration, one route
  per allowlisted remote tool, boot failing on a missing tool or a changed input-schema digest; the model sees the graph's
  descriptions, never the server's; no engine process spawns an MCP server.
- **No nesting and no A2A.** An agent is a graph node and the graph sequences agents; an external peer is a route and a
  catalog row.

**Alternatives.** (a) *The loop in the packs beside `llm.chat`, with the MCP client inside it:* one process and no new
contract, but orchestration leaves the graph that certifies it and Mercury routes are a second hop away; rejected in review.
(b) *A provider-hosted agent or MCP connector:* not on every platform the field uses, public URLs only, thin per-call
controls; rejected. (c) *One generic `mcp.call` route:* hides the server and the tool inside the arguments, where the catalog
cannot certify them; rejected. (e) *The transcript held by the engine and sent inline each turn:* the pack stays stateless,
but the transcript crosses the engine's codec and the wire twice per turn; rejected. (f) *A progress route owned by the
engine:* rejected, the caller already names its return route. (d), the loop in the engines with the model turn and the
bindings in the packs, was chosen.

**Consequences.** Shipped in Java 4.12.29 and Rust 4.12.30; the packs carry the loop contract on `main` and release it with
their next catch-up. The guards are the 105 shared loop vectors and 29 schema vectors, byte-identical in Java and Rust, the
packs' 66 vectors, `LlmRunPlatformTest`, and the Playground example's `order-assistant` graph with `OrderAssistantTest`.
The live drive settled three readings: a prompt is advice and a catalog mark is a rule (the hold on a write comes from
`write: true`, whatever order the model reads in); caching is the pack's job and depends on the model's minimum cacheable
prompt; and a resume is a new run, so a graph that suspends around `llm.run` needs a path from a failed resume back to its
advice, because the suspension record is consumed on retrieval. Open work under the accepted decision, not gating it: the
MCP bindings (build plan step 4), the packs' release, and the AI SDLC lab that resumes on this foundation. The bindings'
declaration shape was revised on 2026-11-16 without touching the decision: a pack declares each tool as a `preload` function
bound in code through an encapsulated client, the server file keeps servers only, and a route names the capability, never
the transport (`draft-design-specs/agent-tool-use.md`). Not built, by
ruling: compaction in the loop, and forwarding the model's own progress notes.

---

## ADR-0032 — Live invocation observers: a vendor-neutral seam in platform-core, with Dynatrace OneAgent as the shipped adapter {#adr-0032}
**Status:** Accepted · **Date:** 2026-10-24 · **Serves:** vision-mercury-composable · **Formalizes:** live-invocation-observers
<!-- id: adr-0032 | status: accepted -->

**Abstract.** An APM agent sees each composable-function hop of a request, in one connected trace. Platform-core calls a
live `InvocationObserver` inline, when a function is about to run and when an event is about to be sent, and the linkage
between hops rides as a tag on the event envelope. The optional extension `dynatrace-oneagent` implements it with the
OneAgent SDK, so one Mercury request is one Dynatrace PurePath across functions, flows, applications and Kafka, under the
same trace id. Proposed as RFC-0009 in [`RFC.md`](RFC.md) on 2026-10-21, validated against a Dynatrace sandbox
environment from a dev machine on 2026-10-22 and 2026-10-23, and accepted on 2026-10-24 after PR #583 (squash `a09a1535`)
merged with green CI. The evidence is `docs/test-reports/dynatrace-one-agent-integration.md`.

**Context.** A field installation validated the OpenTelemetry forwarder against Dynatrace, but OneAgent's code-level view
showed one span per request: Mercury hands an event to the receiving function through the event bus and a per-route queue,
where an agent's thread-bound context is lost, and the log fields did not tie to the trace the agent showed. The forwarder
cannot help, because it reports a finished span after the fact; an agent needs a tracer around the real call. And the
engine core stays free of vendor code.

**Decision.**

- **The seam, in platform-core, with no vendor dependency** (`org.platformlambda.core.spi`). `begin` runs on the thread
  that runs a function and `send` on the thread that sends an event; a scope closes on its own thread, and a `Mono`
  resumes through a continuation on its completion thread. The hooks are `WorkerHandler`, Event Script's direct dispatch
  and the five send entry points. With no observer registered, every hook returns after one emptiness check.
- **The linkage is a tag on the envelope, never thread state,** so it crosses the event bus, Event-over-HTTP and the cloud
  connector with the envelope. Across `minimalist-kafka` it travels as `x-mercury-tag-*` headers (`InvocationObservers.export`),
  and the flow adapter opens each message as one incoming hop.
- **One trace.** A REST request or a Kafka message that arrives without a `traceparent` or a trace-id header continues the
  agent's trace context (`InvocationObserver.traceparent`), as if the caller had sent it: Mercury's trace id is the agent's,
  and Mercury's first span is a child of the agent's node.
- **A negative control that breaks one link.** A route in `invocation.observer.unlinked` starts a new trace; its scope closes
  before its reply leaves, and the reply keeps the caller's tag, so the rest of the request stays connected.
- **The OneAgent adapter** (`dynatrace.oneagent.enabled`, off by default) models each hop as a message: an outgoing message
  whose Dynatrace tag rides on the envelope, consumed by the receiving hop's incoming message. Every hop is a topic named
  `<application> - <route>` in one messaging service; a `Mono` completion is linked only where OneAgent has not already
  continued the trace; the log context can carry OneAgent's ids (`dt.trace_id`, `dt.span_id`).

**Alternatives.** (b) *An OpenTelemetry API adapter,* vendor-neutral and not bound to a thread: built, run under OneAgent
and removed. OneAgent recorded its spans but never linked them across the event bus, because it links an API span only
through its own context on the thread and ignores a W3C parent set by the caller, and its PurePath is not OpenTelemetry's
current context at the REST entry. (c) *Both adapters:* the shape of the branch until (b) failed in the sandbox. (d) *An SDK
inside the engine:* rejected, because the engine core stays vendor-free. (a), the OneAgent SDK adapter over the
vendor-neutral seam, was chosen: it gives one connected trace per request with the same id, and the seam leaves room for an
adapter for an agent that honours W3C parents.

**Consequences.** The behaviour holds from the release that carries PR #583 (v4.12.26). Nothing changes unless the extension
is added and switched on. Two traits of OneAgent shape any change: it links an executor handoff from a thread with an active
PurePath by itself, so breaking a link means ending the path before the handoff; and it links API spans only through that
thread context. The guard is the observer and linkage tests in platform-core, `minimalist-kafka` and the extension, and the
lab in `lab/dynatrace-oneagent`, kept out of the root reactor so the field's static code analysis never registers it, with
`./lab.sh lineage` checking Mercury's own span tree. Not yet measured: the overhead under load. Found on the way and fixed
separately: a configuration key that was both a value and a parent (`scheduler.environment`, #584) and the application
version under an agent on the boot class path (#585).

---

## ADR-0031 — JSONPath is RFC 9535 on both engines: the zero-dependency `minimalist-jsonpath` module replaces Jayway JsonPath {#adr-0031}
**Status:** Accepted · **Date:** 2026-10-22 · **Serves:** vision-mercury-composable · **Formalizes:** minimalist-jsonpath-rfc-9535
<!-- id: adr-0031 | status: accepted -->

**Abstract.** Every `$` path of an Event Script flow or a knowledge graph is an [RFC 9535](https://www.rfc-editor.org/rfc/rfc9535)
query on both engines. The Java engine evaluates it with `system/minimalist-jsonpath` (`org.platformlambda.mini.jsonpath`), written
from the standard with no dependency beyond `java.base`, in place of Jayway JsonPath; the Rust engine keeps `serde_json_path`, which
already implements the standard. A path outside the standard is refused by name, before it runs and when it is evaluated, never
answered with a silent null; a reference in a path is substituted first and its value checked where it lands. Proposed as RFC-0010 in
[`RFC.md`](RFC.md) on 2026-10-22, delivered in five work packages the same day - PR #579 (squash `68637dd6`) and the Rust engine's
mercury #391, #392 and #393 (Increments 185 to 187) - and accepted on 2026-10-22 after review and green CI. The evidence is
`docs/test-reports/minimalist-jsonpath-differential.md`.

**Context.** The IDE's dependency scan reported `json-smart` 2.6.0 vulnerable (CVE-2026-113602) with no fixed release, and json-path
3.0.0 calls json-smart's parser directly in its filter engine, so the dependency could be neither bumped nor excluded away; its earlier
advisories were in the same parser. Jayway also predates the standard and follows the 2007 proposal, while the Rust engine evaluated `$`
paths with an RFC 9535 implementation, so the two engines had two grammars: a Jayway-only query answered on Java and answered null on
Rust, where a parse error was indistinguishable from a missing value. And a value substituted into a path was inserted as written, so a
value carrying query syntax - in a graph it can come from the request - could add a wildcard, a filter or a descendant segment.

**Decision.**

- **One grammar, the standard's.** RFC 9535 in full - name, wildcard, index, slice and filter selectors; child and descendant segments;
  `||`, `&&`, `!`, comparisons, existence tests, relative and absolute queries; the five functions with their type checking, `match`
  and `search` over I-Regexp - and type-strict comparisons (`'5' == 5` is false). No Mercury alternative to a Jayway-only form (Eric).
- **Two Mercury rules, declared and identical on both engines.** The result shape is decided by the kind of path, not the number of
  matches (a definite path yields the value or null; an indefinite one a list; a missing member name before the first indefinite step
  null). A dotted member name may hold a hyphen (`$.fetcher-ext.result`): a query the standard refuses is retried once with such names
  in bracket notation, and the error is the strict parse's.
- **Refusal by name, never a silent null.** A bad path fails with its reason and position when it is evaluated (Java's
  `JsonPathException`, an `IllegalArgumentException`; Rust's `Err`) and before it runs: the flow compiler drops the task, its unit for
  any invalid mapping entry, with an ERROR that names RFC 9535; a graph is rejected by CompileGraph, the graph-set packager and the
  Playground's `run`.
- **Where JSONPath may stand.** A data mapping's source (a `MAPPING:` statement included), a simple plugin's `$` argument - the Event
  Script guide promises it, so the argument splitter ends a `$` argument at the first comma outside its brackets and string literals -
  and a data dictionary's default value, the first use of JSONPath in the engine. Never inside a knowledge-graph `{reference}`, which
  names a key or a constant: JSONPath belongs to data mapping, where a source and its target are separated by `->`.
- **Substitution first, then parsing, each value checked where it lands** (Eric's answer 4 and his rulings). `{model.key}` and
  `[model.i]` in Event Script and `{namespace.key}` in a graph are replaced before the query is parsed, so existing flows and graphs
  keep their queries; one scanner per engine (`JsonPathSource`, `jsonpath_source.rs`) finds where each reference lands - a stand-in
  per site at compile time, the checked value at run time. In a name the value is a key path in Mercury's dot-bracket form; in an index
  an integer; inside a string literal the author wrote it is escaped (the quote, the backslash, the control characters); bare in a
  filter a number, a boolean or null is written as is and text becomes a string literal, except that Event Script keeps text that is
  already one literal as written, as it always has. A list or a map is never substituted; a value that fails fails the mapping by name.
- **Implementation constraints.** `java.base` only; a compiled query is immutable and thread-safe, cached in `MultiLevelMap` (2,000
  entries); a nesting bound of 64 and an iterative descendant walk, so no query text exhausts the stack; I-Regexp mapped onto
  `java.util.regex`. The module lives in `system/`, beside `minimalist-msgpack`, for the same reason: platform-core depends on it.
- **The evidence standard for a change.** The JSONPath Compliance Test Suite, one vendored file in both repositories (715 cases, 249
  invalid; pinned commit), answered as the standard says by both engines - `serde_json_path`'s normalized paths lack the standard's
  escapes in 16 cases the engine never reads, pinned by name; the shared `jsonpath-source-vectors.json` (sources, substitutions,
  argument splits, reference keys) byte-identical in both; the module's 90% line-and-branch gate; and the differential harness in
  `benchmark/jsonpath-differential/`, outside the reactor so Jayway never enters a scanned manifest.

**Alternatives.** (b) *Keep Jayway and record the advisory as unfixed,* as the MsgPack 0.9.12 entry once did: no work, but the finding
recurs on every scan and the engines keep two grammars. (c) *A third-party RFC 9535 library for Java:* one grammar without writing it,
but another dependency at the engine's foundation for the field's scanners to judge. (d) *Wait for a json-smart fix:* no date, and
json-path would still carry the parser. Within (a), three variants were rejected at Eric's rulings: a flow-compiler refusal of
references in a `$` path (substitution first keeps existing queries); refusing JSON-Path in a plugin argument (the guide promised it);
and quoting every text value bare in an Event Script filter (`10` as text would have compared as a string, silently). (a), the in-house
engine, was chosen: the json-smart chain is gone for good, one standard grammar serves both engines, and evaluation takes about a third
of Jayway's time on the repository's paths.

**Consequences.** The project owns a parser and an evaluator, with the compliance suite as their guard; a grammar change is a decision
here, not a refactor. The behaviour changes hold from the release that carries PR #579 (v4.12.26), with the upgrade note in the
CHANGELOG: Jayway-only syntax refused, with the standard's replacements in the Event Script guide; type-strict comparisons; a path
through a present non-array member yields an empty list; a union of names yields a list and a slice follows its step; a bad path refused
at startup; a value carrying query syntax, a `{$...}` reference and `${model.key}` refused; and an application that used Jayway or
json-smart directly declares them itself. The next version sweep covers one more pom and platform-core's literal dependency on it. The
`json-path-boot-bom-override` thread closed as moot. Deferred: a compiled-query cache on the Rust engine (it re-parses and re-converts
the state on every lookup), and aligning the two engines' brace scans outside `$` sources (a nested `{model.{model.k}}`), which predate
this decision.

---

## ADR-0029 — The graph contract: a `schema` on the root and end nodes, discovered and declared, validated at the root by an assumed step, and served as OpenAPI 3.0 on demand {#adr-0029}
**Status:** Accepted · **Date:** 2026-10-09 · **Serves:** vision-mercury-composable · **Formalizes:** graph-contract-by-declaration
<!-- id: adr-0029 | status: accepted -->

**Abstract.** A graph model carries an explicit, machine-readable **contract**: an optional `schema` property on the root node
describes the request (`schema.body` for `input.body`, `schema.header` for `input.header`) and an optional `schema` on the end node
describes the response, each in a closed subset of OpenAPI 3.0 keywords and stored through the Playground grammar's composite keys,
so the contract travels with the graph through export, import, pack and `graph.extension`. The engine **discovers** the data surface
the model reads and writes and as much typing as the model gives, and the declaration wins where both speak. A root `schema` turns
on **input validation** as a step the engine assumes at the root of every run, through the built-in function
`graph.schema.validator`, so a dry run in the Playground and a deployed run refuse the same bad request with the same message. A
dev-mode endpoint answers a minimal **OpenAPI 3.0 document** derived from the model each time it is requested and never stored, and
the Playground's **Schema panel** edits the contract as rows. Proposed as RFC-0007 in [`RFC.md`](RFC.md) from Eric's design of
2026-10-08, delivered in four work packages on both engines on 2026-10-09 (the Java engine's PRs #533, #534, #535 and #536; the
Rust engine's PRs #370 to #373, Increments 171 to 174) and accepted on 2026-10-09, the points left open in the register accepted as
implemented. The guide page is `docs/guides/knowledge-graph/graph-contract.md`.

**Context.** A graph is deployed as one endpoint, `POST /api/graph/{graph_id}`, and until now its request and response shapes
lived only in the mappings that read and write them: a viability study over the fourteen bundled tutorials found that of 57 output
mappings 15 carry a type and of 31 input references 2, and none reads a header. A consumer of the endpoint had no document to code
against, the api-playground had nothing to load, and a bad request failed wherever the first mapping met it, deep in the traversal,
with a message about a mapping rather than about the request. The Playground's Upload step gained mock request headers the same
day the design was settled (PR #531; the Rust engine's PR #369, Increment 170), so a dry run could satisfy a header requirement
before the sprint began. The shared `describe graph` scanner, byte-identical in both engines, already walked every mapping; the
graph set work (ADR-0027) had just established the pattern of one shared gate method, shared vector files and a left-slot panel.

**Decision.**

- **The declaration.** The root node may carry `schema`, describing the request, and the end node may carry `schema`, describing
  the response; the node says which side it is. Each has two optional parts that mirror the state machine's namespaces:
  `schema.body`, a schema object for `input.body` or `output.body`, and `schema.header`, an object schema whose properties are
  header names for `input.header` or `output.header`. Both are nested property maps written through the grammar's composite keys
  (`schema.body.type=object`, `schema.body.required[]=a`, `schema.body.properties.a.type=number`,
  `schema.header.properties.x-api-key.type=string`), so `edit node`, `update node` and the node editor carry them with no new
  grammar, and the root and end nodes stay skill-less in the common case. Query parameters are neither declared nor derived:
  `/api/graph/{graph_id}` is one endpoint URI for every graph, by design (Eric, 2026-10-08).
- **The vocabulary is a closed subset of OpenAPI 3.0 keywords, by their OpenAPI names:** `type` (object, array, string, number,
  integer, boolean), `properties`, `required`, `items`, `enum`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`,
  `minLength`, `maxLength`, `pattern`, `minItems`, `maxItems`, `nullable` and `additionalProperties`, with `title`, `description`,
  `example` and `format` documentary and never validated. **The gate refuses any other keyword, and a keyword that cannot apply to
  the declared type,** because a constraint the validator silently ignores teaches that unflagged means safe (the partial-gate
  lesson of 2026-09-18). Types are strict JSON types: a numeric string is not a number, an integral float counts as an integer,
  and money is `type: string` with a `pattern`, as the `DECIMAL:` guidance already says. `additionalProperties` keeps OpenAPI's
  default, so extra fields pass unless the author declares `false`. A `pattern` runs after `maxLength`, is searched with
  Unicode-aware classes in the regex subset common to Java and the Rust crate, and a textual check refuses lookaround, atomic
  groups, backreferences and possessive quantifiers on both engines; a pattern comes from the author, never the caller. The values
  the grammar stores as text (`minimum=0`, `nullable=true`) are read as the schema expects. A schema compiles once per compiled
  model, the end node's by the same rule; a malformed schema fails the gate with its location, at deploy and at pack time.
- **Discovery, and the declaration wins.** One contract class per engine, extracted from the shared `describe graph` scanner,
  derives the surface from the path scan (names, nesting, arrays from `[]`, `[*]` and `[0]`), direct evidence (typed constants and
  wrappers, known plugin results, `for_each` sources, JSONPath star steps) and one-hop propagation through the model namespace (a
  `COMPUTE` result is a number, a `CONDITION` a boolean, a `DECIMAL` a string, a pass-through from a typed input its type, a
  `graph.extension` target's declared output its result), and records which nodes reference each path. A discovered path the
  declaration lacks is appended untyped and flagged; a declared path the model never references is kept and flagged, because a
  declaration may describe what a whole-body passthrough forwards. The mismatch is a WARN in the gate at deploy and pack time and
  an issue in the contract view, never a refusal. `describe graph` prints the declaration with its types.
- **Validation is a step the engine assumes, never a property written into the node** (Eric, 2026-10-08: an assumed property
  leaves no room for a typo). When the root carries `schema`, both walkers, the executor and the Playground's traveler, send one
  synchronous request to `graph.schema.validator` with `{body, header, schema}` on the run's first visit to the root, armed when the
  run begins and never on a resumed traversal; the request and response shape, the staging of a failure under `root.*` and the
  error path are exactly a task node's, so a 400 becomes the run's abort status, the root's `exception=` handler, or the console
  line of a dry run, and a root node's own skill runs only after a successful validation. The message carries up to ten violations
  with the rest counted: `Input validation failed - input.body.a: expected number; input.body.b: required; input.header.x-api-key:
  required`. Header names match case-insensitively, the engine's rule for `input.header.*`; a header value is text, so `type:
  integer`, `number` or `boolean` validates the parsed text. The traversal log and the console record `Input validated by
  graph.schema.validator in N ms`. The application property `graph.schema.validator` names a substitute function with the same
  contract. The end node's `schema` is documentary at run time: the response is not validated.
- **The OpenAPI document is derived on demand and never stored.** The dev-mode `GET /api/openapi/{graph_id}` answers a minimal
  OpenAPI 3.0 document for a deployed graph as a YAML attachment (`?format=json` for JSON): `info` from the root node's `purpose`
  and the deployed set's version, `servers` from the request's Host header so a downloaded file points back at the engine that
  generated it, the one `POST` path with the request-body schema, the `200` response schema, every `int(N) -> output.status`
  constant as a response code, the declared or discovered `output.header.*` as response headers, the declared or discovered
  `input.header.*` as header parameters, and the standard error shape. `GET /api/openapi/session/{sessionId}` answers the same for
  a session's draft, and `?view=contract` answers the typed path list with its origins, users and issues for the panel. The file
  drops into `extensions/api-playground` unchanged.
- **The Schema panel edits the contract as rows and saves through the existing command.** A left-slot panel opened from the Tools
  menu or from the root or end node editor shows Input and Output tabs, a body section with one row per path and a header section
  with one row per header name, pre-filled from the contract view. It edits a row's path, type, requiredness, description and
  example only; the other keywords of the subset show as a read-only summary chip and travel through Save unchanged, the node
  editor being where they are edited. A chip reads `declared`, `discovered`, `from last run` or `new`; *Fill from last run* infers
  types and examples from the instance's actual `input` and `output` through the inspect endpoint, the only way to type a task's or
  a fetcher's result. Save is one `update node` with the node's other properties re-sent as the node editor sends them, because the
  engine clears a node's property set on update, so every session member sees the change and an AI agent does the same by command.
- **The evidence standard.** Two vector files, byte-identical in both repositories, pin the contract: `graph-contract-vectors.json`
  (six models with their discovered contract and document) and `graph-schema-vectors.json` (56 compile cases with their accept or
  reject message, 29 validate cases, 2 report cases); the Rust engine matched each on its first run. Five claims per engine pin the
  normative sentences of the guide page on named tests. A change to the vocabulary, the message shape or the document is a change
  to those files and to this decision, not a refactor.

**Alternatives.** (b) *Discovery only, no declaration:* the shape comes free and honestly, but it is never a real contract and
nothing validates. (c) *Validator lines written into the root node at export or by the panel:* visible in the file, but two sources
of truth (a re-imported graph carries them as draft properties, a removed schema leaves a dangling validator, a dry run validates
only after an export and an import); rejected by Eric on 2026-10-08. (d) *A dedicated validation skill:* one more built-in skill for a
step every graph with a contract wants; the assumed step through the task machinery gives the same traversal-log line and error path
without it. (e) *Sample a dry run only:* accurate types and examples, but per session and only after an execution; kept as the
panel's *Fill from last run*, not as the contract. (f) *JSON Schema 2020-12 with OpenAPI 3.1:* fuller, but the api-playground's
Swagger UI and the field's tooling target 3.0; revisit when a 3.1-only keyword is needed. (a), declaration plus discovery with
validation assumed by the engine, was chosen: the file stays as authored, the dry run and the deployed run behave identically, the
function stays the atom, and the root keeps a skill of its own.

**Consequences.** Both engines are committed to the two `schema` properties with their `body` and `header` parts, the closed
vocabulary, validation by declaration at the root as an assumed step, the derived document and the gate rules. The change is opt-in
per graph: a model without `schema` runs as before, and a model that declares one now answers a bad request with status 400 at the
root, before any node runs, on the dry run and in production alike, so a graph certified with a contract is certified against it.
`graph.schema.validator` is a reserved route name in every application that deploys graphs, and a substitute named through the
property must honour the same request and response. The vocabulary grows only by decision: a keyword the field asks for is weighed
against the partial-gate lesson, added to both engines and to the vectors together. The `mercury-python` and `mercury-nodejs`
language packs are not involved. Deferred, deliberately: response validation at the end node, OpenAPI 3.1, schema reuse across
graphs, and query parameters, which the one-endpoint design excludes rather than defers.

---

## ADR-0028 — The MessagePack codec is the engine's own: the zero-dependency `minimalist-msgpack` module replaces msgpack-core {#adr-0028}
**Status:** Accepted · **Date:** 2026-10-06 · **Serves:** vision-mercury-composable · **Formalizes:** minimalist-msgpack-codec
<!-- id: adr-0028 | status: accepted -->

**Abstract.** The Java engine's MessagePack codec is a module of this repository, `system/minimalist-msgpack`
(`org.platformlambda.mini.msgpack`), written from the published specification for the eight type families the engine uses -
nil, bool, int, float, str, bin, array and map - and for no other: there are no extension types, and no dependency beyond
`java.base`. platform-core's `MsgPack`, `CanonicalPackager` and HTTP relay write and read through it, and
`org.msgpack:msgpack-core` left the reactor in PR #517 (squash `527ac5eb`). Proposed as RFC-0006 in [`RFC.md`](RFC.md) on
2026-10-06 at Eric's investigation ask, built and verified the same day against his four criteria (at par or faster than
msgpack-core; virtual-thread friendly; no deprecated libraries; no unsafe operations), and accepted on 2026-10-06 after review
and green CI. The evidence is `docs/test-reports/minimalist-msgpack-benchmark.md`.

**Context.** The field's scanners flag msgpack-core 0.9.12 for CVE-2026-90472 (stack exhaustion in `unpackValue()`) and
CVE-2026-90473 (a `map 32` count overflow in `skipValue()`); the advisories name 0.9.13 as the fix, and it is not published.
The engine reached neither method and had bounded its own reader at 64 levels (CHANGELOG items 9 and 25 of the release after
4.12.20), but a flagged library at the serialization foundation of every event can block a field release regardless of
reachability, and the wait had no date. The engine used a small part of MessagePack: a Map or List of scalars, strings and
bytes, with the value layer (`_T`/`_D`, `serializer.null.transport`, `MsgPack.MAX_DEPTH`) already its own. The Rust engine
uses `rmp`/`rmpv`, pure Rust and not affected, and the Python and Node.js language packs use their own MessagePack libraries
over Event-over-HTTP; the shared canonical package vectors (ADR-0026) already pinned the byte-level contract across engines.

**Decision.**

- **Scope.** The module supports the nil, bool, int, float, str, bin, array and map families, every width of each, and
  nothing else: no extension types and no timestamp. The writer has no method for an extension value; the reader decodes
  none but knows the ext framing, so `skipValue()` steps over one and the value layer reads it as `null`, as it always did.
  New MessagePack features need a new decision, not a quiet addition.
- **The writer's bytes are a contract.** Every value is written in its smallest format, with the integer rule msgpack-core
  and `rmp` share: a value from -32 to 127 is one byte, a larger non-negative value takes the smallest unsigned width, a
  smaller negative value the smallest signed width; a `float` is a float32 and a `double` a float64, bit for bit; text is
  UTF-8 under the shortest str header, bytes under the shortest bin header, and array and map headers take their shortest
  form. These choices make the bytes identical to msgpack-core's and the Rust engine's, which the canonical vectors and the
  20,000-document differential prove; changing any of them breaks that identity and the signatures made over canonical
  packages (ADR-0027), so none changes without a decision here.
- **The reader is built for bytes from outside the process.** Every read is bounded by the array window; the lengths of
  str, bin and ext values and the counts of arrays and maps are 32-bit unsigned and checked against the remaining bytes
  before anything is allocated or consumed (an array of N elements needs at least N bytes, a map of N entries 2N, so a
  header that promises more than the input holds - the CVE-2026-90473 shape among them - is refused at the header);
  `0xc1`, which the specification never uses, is refused; `skipValue()` is iterative, so nesting costs no stack; a failed
  read leaves the position unchanged; and every failure is one checked `MsgPackException extends IOException` - nothing
  unchecked leaves the codec for malformed input. As the specification allows, a str may hold invalid UTF-8 and is decoded
  leniently (U+FFFD), and str and bin are accepted interchangeably on read, as msgpack-core did by default.
- **Implementation constraints.** `java.base` only; big-endian fields through `VarHandle` byte-array views, the sanctioned
  intrinsic, never `sun.misc.Unsafe`, reflection or a deprecated API; no `synchronized`, `ThreadLocal` or lock, and a reader
  or writer is created per call, so a virtual thread never pins. The module compiles for the engine's Java 21 baseline.
- **The value layer stays in platform-core, unchanged.** `MsgPack` (the event payload codec and the general purpose
  `packMapOrList` pair) and `CanonicalPackager` keep their contracts, their null rule and the 64-level depth bound; the codec
  below them is streaming only and policy-free, and the depth rule lives where the recursion is.
- **Three behaviour changes, each pinned by a test.** `org.msgpack.*` classes no longer arrive transitively; every decoding
  failure of `MsgPack.unpack` is an `IOException`, which `EventEnvelope` reports as `IllegalArgumentException` as its contract
  always said (msgpack-core also threw its own unchecked exceptions); a `uint 64` above `Long.MAX_VALUE`, which another
  encoder may send, reads as a `BigInteger` instead of failing, as `CanonicalPackager` and the Rust engine already did.
- **The module lives in `system/`,** beside `minimalist-kafka`: platform-core depends on it, and `extensions/` depend on
  platform-core, so an extension cannot be the home of a foundation (Eric, 2026-10-06).
- **The evidence standard for a change to the codec.** The module's tests pin the specification's format table byte by
  byte, every format boundary, every hostile-header shape and a random corpus whose every proper prefix is refused, under a
  90% line-and-branch coverage gate; platform-core's canonical vectors and serializer tests must pass unchanged; and the
  harness in `benchmark/msgpack-codec-harness/` (outside the reactor on purpose, so msgpack-core never enters a scanned
  manifest) is the differential and benchmark method of record.

**Alternatives.** (b) *Wait for msgpack-core 0.9.13:* no date, and the next finding against the library costs the same wait.
(c) *Another MessagePack library:* `msgpack-jackson` depends on msgpack-core, and the rest are small or unmaintained; it swaps
one supply-chain exposure for another and keeps an extension-type surface the engine never uses. (d) *Suppress the finding
in the field's scanner:* not this repository's decision, and it recurs on every scan. (a), the in-house codec, was chosen:
the dependency is gone for good, the codec is about nine hundred lines the team reads, the bytes are proven identical, and
the measured cost is negative - the event envelope packs and unpacks in about 55% of msgpack-core's time, an 8 KB payload
in 39% and 72%, and a list of 50 records at par.

**Consequences.** The project owns a wire codec. The format table and the smallest-format rule are now a contract with the
Rust engine and with every language pack's library; the canonical vectors are the guard, and a change to an encoding choice is
a decision, not a refactor. An application that imported `org.msgpack.*` through the engine's transitive dependency declares
`msgpack-core` itself or moves to the new reader and writer. The three behaviour changes above hold from the release that
carries PR #517. The next version sweep covers one more pom (the module) and one more literal version (platform-core's
dependency on it). The Rust engine, the language packs and the canonical package format are unchanged, and the
`msgpack-core-cve-upgrade` thread closed as moot. Deferred, deliberately: extension types and the timestamp, a reusable
writer pool, and a Java 21 runtime benchmark (the report's numbers come from a Java 27 runtime on one developer machine).

---

## ADR-0027 — Graph sets: one or more graphs in a canonical `.pack`, gated when packed and deployed all or none {#adr-0027}
**Status:** Accepted (extended by [ADR-0038](#adr-0038), 2026-11-25: the set is the unit of run-time deployment too; a hot-deployable set is named after its main graph and exposes it alone, its subgraphs private - two rules a startup-lane set keeps its freedom from; the loader's pieces are shared with the hot-deploy functions) · **Date:** 2026-10-06 · **Serves:** vision-mercury-composable · **Formalizes:** graph-set-pack-and-deploy
<!-- id: adr-0027 | status: accepted -->

**Abstract.** A **graph set** is one or more graph models delivered as one canonical package (ADR-0026), the file `<set>.pack`,
so that a pipeline can sign, store and deploy them as one certified unit. **A set may hold a single graph, on purpose: packing a
graph alone is how one graph is signed** (Eric, 2026-10-06). Every graph passes the deployment gate's own static checks when the
set is packed, and a packaged set deploys through the deployment manifest (`sets` and `unpack`): it is unpacked before the gate
into readable files and a generated manifest that compiles as the next manifest in sequence, and it registers all of its graphs
or none. Signing and verification stay outside the engine. Proposed as RFC-0005 in [`RFC.md`](RFC.md) from Eric's design notes
of 2026-10-03, decided the same day (D1 to D9) and accepted on 2026-10-06, after the first two work packages shipped in both
engines: the gate as one shared method and the command-line packager (the Java engine's PR #508; the Rust engine's PR #356,
Increment 158). The loader, the Playground's pack endpoints and panel, and the documentation follow under this decision; the
review and plan are in `draft-design-specs/graph-set-packaging-and-deployment.md`.

**Context.** Graph models deploy as loose files: `graph.model.automation` lists manifests, each manifest lists graph ids, and
CompileGraph registers each graph that passes the gate (ADR-0011; since 4.12.19 a list of manifests, the later one owning a
duplicate id). A certified unit of several graphs, often cross-referenced through `graph.extension`, has no single artifact:
there is nothing to sign, and half of it can deploy. ADR-0026 provided the deterministic package and deferred its first
consumer, the folder tooling and a loader. Every check of the gate is static on the graph JSON (structure, the root node's
`purpose`, an `end` node, the suspend and resume rules); none consults the target application's function registry, so the
checks can run wherever a graph is packed.

**Decision.**

- **The artifact.** One package is one set, in the file `<set>.pack` (D1); the file name without the extension is the set name.
  Each graph is one entry named `<graph-id>.json`, whose id follows the engine's file-name rule (`[A-Za-z0-9_-]+`) and equals the
  root node's `name` when the root declares one, checked when a set is packed and when it is read (D6). The manifest holds the
  packager's `format` and `format_version`, the set name in `set`, an optional `graph_id` naming the set's entry-point graph and
  verified against the entries (D5), and caller fields as text (`version`, `description`, `author`, a ticket or a certification
  reference), recorded and never interpreted.
- **A set holds one graph or more.** The only bound is the lower one: an empty set is refused (`a set needs at least one graph`).
  A graph packed alone gets bytes of its own to sign; several graphs packed together are signed as one unit.
- **The bytes depend on the graphs and the manifest fields only.** Nothing comes from the clock or the environment (a build time
  is a field the operator passes), and a `${...}` reference is packed as written, for the environment the set is deployed to,
  while the gate checks a resolved copy. A graph holds no null property: `"key": null` is filtered out when a set is packed or
  read, whatever `serializer.null.transport` says, and `"key": ""` is a value. The same graphs and fields therefore give the same
  bytes in both engines, and a signature made over one pack verifies a repack anywhere; both engines' tests pin the digest of the
  same single-graph set.
- **The gate runs when a set is packed (D2).** CompileGraph's checks are one shared method (Java `GraphModelGate.validate`, Rust
  `model_gate::validate`) that the startup gate and the packager call, and the pack endpoint will, so "passes the gate" means one
  thing everywhere; a set that breaks any rule is refused with every reason. The startup gate stays the authority, so a check at pack
  time is defense in depth.
- **The command line (D8).** Java `helpers/graph-packager` (an executable jar) and Rust `tools/graph-packager` (a binary), thin
  fronts over the engine's packager and the shared gate: `pack` (graph files, a folder, or the graphs a deployment manifest lists,
  with `--from-manifest`), `unpack` (readable JSON in canonical key order) and `inspect [--json]` (the manifest, the graphs, the
  size and the SHA-256); exit codes 0, 1 for a refused input and 2 for an I/O or format error.
- **The Playground packs on the engine (D7, D9).** A packaging panel calls the dev-mode `POST /api/graph-set/pack` and
  `POST /api/graph-set/unpack`; there is no packager in the browser. (Amended 2026-10-06, when WP4 shipped: the paths were first
  `/api/graph/pack` and `/api/graph/unpack`, which collided with the executor's `/api/graph/{graph_id}`.)
- **Deployment through the manifest.** A deployment manifest may list `sets` (each read from `<location>/<set>.pack`) beside its
  `graphs`, and then names `unpack`: a `file:/` folder the application can read and write (`classpath:` is rejected, as are the
  Playground's temporary folder and a folder another manifest uses). Before the gate each set is read strictly, its names are
  checked before any path is built, its graphs are written to `<unpack>/<id>.json`, and a generated manifest
  `<unpack>/graphs.yaml`, written in the open and logged, compiles as the next manifest in sequence, so the automation list stays
  a list of manifests (the allowlist of ADR-0011). A set registers all of its graphs or none (D3). Compile order is a manifest's
  loose graphs, then its sets in listed order, then the next manifest; a later graph owns a duplicate id, logged as an ERROR when a
  set is involved and as a WARN between loose manifests, as today (D4). A set's `version` shows in `list graphs` and in the
  deployment log.
- **Signing stays outside the engine.** The convention for a separate signing tool is a detached `<set>.pack.sig` beside the
  package; `pack` and `inspect` print the SHA-256 of the exact bytes, and the loader's first step is where a verifying hook would
  sit.

**Alternatives.** (a) A generated manifest in the unpack folder, compiled in sequence — chosen: it reuses every manifest
mechanism and leaves readable files for an operator and for `import graph from`. (b) Compile the unpacked maps from memory:
simpler, but an operator cannot read what was deployed and `import graph from` cannot find it. (c) Treat the unpack folder as a
bare deployed location: it breaks the manifest-as-allowlist rule of ADR-0011. (d) Pack in the browser: a third implementation of
the wire contract to keep byte-identical. From the decision table: registration per graph (half of a certified set deployed is
worse than none), an ERROR for every duplicate (the loose-manifest override of the prototyping loop is intended), a required
`graph_id` (a set of independent graphs has no entry point), a warning for a root name that differs from its id, and a command line
inside the engine module rather than its own (the separate modules leave the engine artifact unchanged and let the Java jar leave
GraalVM out).

**Consequences.** Both engines are committed to the `.pack` artifact and its entry convention, the `sets` and `unpack` manifest
schema, registration all or none, the generated manifest and the shared gate method. The bytes of a set are now a contract with
every signature made over them: a change that alters them for the same graphs and fields (a field the packager adds, another
null or normalization rule, a change of profile) breaks the signatures made over the old bytes, and the single-graph digest that
both engines' tests pin is the guard. The Rust command line is not published to crates.io (`publish = false`) until a release
decision says otherwise. The `mercury-python` and `mercury-nodejs` language packs are not involved. Deferred, as in ADR-0026:
verification at startup, hot reload, two versions of a set side by side, compression and per-entry hashes.

---

## ADR-0026 — A deterministic MsgPack packager: keys sorted by UTF-8 bytes, `{manifest, maps}`, integrity left to the application {#adr-0026}
**Status:** Accepted · **Date:** 2026-10-01 · **Serves:** vision-mercury-composable · **Formalizes:** canonical-packager-wire-contract
<!-- id: adr-0026 | status: accepted -->

**Abstract.** A set of related documents (knowledge graphs first, but equally flows, rules or tables) is packed into **one
byte array whose bytes depend only on its content**, in the Java and Rust engines alike. The packager sorts every map's keys
at every depth in **UTF-8 byte order**, packs a MsgPack map `{manifest, maps}` under one **canonical profile**, and reads it
back as ordered maps, rejecting by default any bytes that are not the canonical form of their content. `manifest` carries
`format` and `format_version` (written by the packager) and caller-defined string fields (by convention `graph_id`); `maps`
holds the packed maps keyed by entry name in sorted order. **Integrity is not part of a package**: no hash, signature, key id
or timestamp lives inside it, and the framework carries no hash mode, no verifier seam and no key; the user application
decides whether to protect the exact bytes and with which algorithm. Shipped as `org.platformlambda.core.serializers.CanonicalPackager`
(Java, PRs #481, #482) and `platform_core::canonical_packager` (Rust, the `mercury` repository's PR #339, Increment 147);
proposed and revised as RFC-0002 in [`RFC.md`](RFC.md).

**Context.** Loose files cannot be promoted as one artifact: each is deployed and validated alone, JSON text is not stable (key
order and whitespace vary), and there is no single thing to hash. MsgPack does not fix this by itself: a map has no guaranteed
order and one value has several valid encodings, so two packagings of the same content can differ and their hashes with them.
Both engines already use MsgPack, so the smallest useful piece is a deterministic packager. Whether a package is then hashed,
signed or neither is a deployment decision.

**Decision.**

- **The ordering is the packager's own step.** The Gson serializer has no ordered-keys option, and an ordered-keys option such as
  Jackson's sorts by `String` order (UTF-16), which differs from another engine's byte order above U+FFFF. The packager sorts
  after any JSON parsing and before anything is written, whatever map type comes in, so the input's own order never reaches the
  bytes. It writes through the MsgPack library directly, not through the platform's general `MsgPack.pack`, which drops null
  values unless a configuration switch is set, packs a `Float` as float32 and writes a `BigDecimal` zero as `"0.00"`.
- **The canonical profile is a wire contract, identical in every engine:** keys are text sorted by UTF-8 bytes (a non-text key is
  converted to text; a null key or a collision is an error); nulls are kept as nil; integers use the smallest encoding (signed
  64-bit only); floats are finite float64 (a `Float` is widened through its shortest decimal text; NaN and Infinity are rejected); str and bin carry the shortest header; exact
  numbers travel as strings (a zero of any scale is `"0"`, per RFC-0001) and dates as ISO-8601 strings; no extension types or
  timestamps; any other type is rejected naming its path. The packager is faithful to a value's type (the integer 1 and the
  float 1.0 are different content) and applies no Unicode normalization.
- **Amendment (2026-10-01, before the v4.12.20 release, Eric): a `Float` is accepted.** The first implementation rejected a `Float`; it
  now treats it like any other number and widens it to float64 through its shortest decimal text (`0.1f` is the float64 `0.1`),
  which is deterministic and identical in both engines; NaN and Infinity stay rejected and a float32 on the wire still fails the
  strict read. The vectors changed with it (a `Float` value vector replaced the rejection).
- **The package structure is `{manifest, maps}`,** `manifest` sorting before `maps` so a reader can read the metadata before
  decoding any map; entry names are ordered by UTF-8 bytes (never a file system listing or a locale); a duplicate entry name or a
  caller field named `format` or `format_version` is an error. `graph_id` stays a documented convention that the packager never
  interprets.
- **The read is strict by default:** the decoded content is re-encoded and the package rejected if the bytes differ, so an
  accepted package has exactly one byte form. The decoder also rejects a non-text or duplicate key, an extension type, trailing
  bytes and nesting beyond 64 levels.
- **Byte-for-byte compatibility is proven by one shared vector file, not by a cross-engine drive.**
  `canonical-package-vectors.json` is byte-identical in both repositories, and its expected bytes come from an **independent
  encoder written from the specification**, not from either engine: 73 values (every integer encoding boundary, `Float` widening, header
  boundaries, the UTF-8 versus UTF-16 key order, exact numbers), 6 packages with SHA-256, 25 rejection cases and a seeded
  60-document differential corpus. Each engine matching the file means the engines match each other, and all of it passed on
  the first run in both. It also pins the corners where the libraries differ: `rmpv` spends two units of its depth counter per
  nesting level, so its limit of 64 accepted only 31 nested lists where Java accepts 64; the Rust decoder enforces the bound
  itself and two vectors (sixty-four nested lists decode, sixty-five are refused) hold both engines to it.

**Alternatives.** (a) a generic canonical packager with integrity external and optional — chosen. (b) an embedded signature
envelope `[payload, signature]`: one file carries its own signature, but the format is bound to one scheme and the framework owns
algorithms, key rotation and timestamps. (c) canonical JSON (RFC 8785) plus an external hash: readable, but it needs a canonicalizer
in each engine and its number rules conflict with strings for exact numbers (RFC-0001). (d) a zip of files plus per-entry hashes:
readable without a decoder, but zip bytes vary with entry order and timestamps, so it needs a two-level hash. (e) leave it to
adopters: each adopter re-solves canonical encoding. An earlier draft of (a) had the engine implement a `none` and a `hash`
mode and call a route-addressed verifier for `signature`; that was withdrawn (Eric, 2026-10-01) so the framework owns no
algorithm, key rotation or fail-closed policy.

**Consequences.** Every engine that carries the packager is committed to the canonical profile as a wire contract, the
`{manifest, maps}` structure, the rule that integrity never lives inside the package, and the shared vector file maintained
byte-identical in lock-step; it adds one packager per engine and no dependency. The `mercury-python` and `mercury-nodejs` language
packs do not carry it: they serve functions to a Java or Rust application over Event-over-HTTP and never read a graph package.
Deferred, each its own decision when the field asks: the folder `pack` and `unpack` tooling, trusted timestamps, per-entry
records in the manifest, and a **graph-set loader** — the packager's intended first consumer, which would register all graphs or
none, define precedence against `graph.model.automation` manifests and check that `graph_id` names a packed graph — to be raised
as its own RFC.

---

## ADR-0023 — Claims-fixture gate: documentation behavior claims are drift-tested {#adr-0023}
**Status:** Accepted · **Date:** 2026-09-06 · **Serves:** vision-mercury-composable · **Formalizes:** claims-fixture-gate
<!-- id: adr-0023 | status: accepted -->

**Abstract.** High-value prose claims about engine behavior (defaults, precedence,
thresholds, failure semantics) are registered in `docs/guides/claims-registry.json`. CI
verifies both sides of every claim: the normative sentence must still appear on its page
(doc-canon check 8, whitespace-normalized case-insensitive containment) and the named
engine test must still exist as a method definition — while the tests themselves pin the
behavior in the normal build. A registered claim states exactly what its test pins.

**Context.** The AI grammar coverage study (2026-09-06) found all ten of its documentation
drift items in ungated prose, while the gated surfaces (DSL catalogs, guide fixtures,
golden vectors) held almost perfectly. The Rust edition's divergence-note mechanism had
even *observed* one drift item and documented around it instead of failing a build. Ten
registry entries would have caught every finding. Alternatives considered: line-number
pins (rot with every edit) and AST/NLP documentation parsing (over-engineering); chosen:
distinctive quoted substrings plus test-definition existence checks — deterministic and
stdlib-only. The registry is itself a grammar asset: it ships inside the version-matched
contract and is listed in `llms.txt`, so an AI agent may treat registered claims as
source-verified.

**Consequences.** "Verified" extends from catalog shape to stated behavior. New claims
enter through the same friction → fix → gate feedback circuit that grew the grammar
(ten to twenty high-value claims is the intended steady state, not hundreds). The format
is engine-neutral: the Rust engine carries its own registry when the held sibling sweep
unblocks. Seeded with eleven claims pinned by seven new `Claim*Test` classes and four
existing tests.

---

## ADR-0022 — graph.js is deprecated: backward compatibility only {#adr-0022}
**Status:** Accepted · **Date:** 2026-09-02 · **Serves:** vision-mercury-composable · **Formalizes:** graphjs-phase-out-direction
<!-- id: adr-0022 | status: accepted -->

**Abstract.** The `graph.js` skill is deprecated. It remains shipped for backward
compatibility while existing field applications refactor off it, but new graphs must not
use it and AI agents are instructed never to generate it. The sanctioned pattern is
`graph.math` for decisions plus `graph.task` for anything the safe dialect cannot express.

**Context.** graph.js evaluates JavaScript at runtime (GraalVM) — code injection by
another name, which fails enterprise security review; the field is already refactoring
it out. A 2026-09 field AI-agent exercise additionally reported a silent-correctness
defect (equality comparisons with quoted string literals evaluate to false without any
error, mis-routing IF branches) and demonstrated that the graph.math + graph.task rebuild
is more legible — rule order becomes visible nodes instead of a script. Per the standing
phase-out direction (2026-07-31), the skill is contained, not hardened: the defect is
documented, not fixed. The Rust engine never carried graph.js, so deprecation also closes
an engine-parity gap. Removal lands in a future major release.

**Consequences.** Deprecation banners in the skills reference and AI agent guide; the
CompileGraph gate continues to accept existing models; graph.js work remains excluded
from Rust lock-step scope.

---

## ADR-0021 — The companion endpoint is synchronous only: the fire-and-forget sibling is retired {#adr-0021}
**Status:** Accepted · **Date:** 2026-09-02 · **Serves:** vision-mercury-composable · **Formalizes:** (rides ADR-0008's constraint)
<!-- id: adr-0021 | status: accepted -->

**Abstract.** `POST /api/companion/{id}` (fire-and-forget, `{status:"accepted"}`) is
retired; `POST /api/companion/{id}/sync` (ADR-0008) is the only companion endpoint. The
bare URL now answers 404 through REST automation; `/sync` is unchanged, so field drivers
need no migration.

**Context.** ADR-0008 added `/sync` as an additive sibling so AI agents see command
outcomes in-band. A 2026-09 field AI-agent exercise showed the async endpoint is an
attractive trap: the guide dedicated to the companion documented only the async form, and
an agent that followed it was blind to errors, scraped a browser console for results, and
sleep-padded every command (measured: 12 s vs 0.1 s for a 25-command build). The field has
driven `/sync` exclusively for multiple sprints, so the maintainer retired the async form
outright rather than keeping a documented-legacy hazard. Re-pointing the bare URL at sync
semantics was rejected: old fire-and-forget scripts would silently receive a different
response contract; a loud 404 is the unambiguous retirement.

**Consequences.** One endpoint, one contract, no ambiguity for agents or docs; a
breaking change note rides the next release; the Rust engine retires its twin in
lock-step.

---

## ADR-0020 — Route pools: numbered singleton lanes as a first-class platform registration {#adr-0020}
**Status:** Accepted · **Date:** 2026-08-30 · **Serves:** vision-mercury-composable · **Formalizes:** route-pool-registration-design
<!-- id: adr-0020 | status: accepted -->

**Abstract.** `Platform.registerRoutePool(prefix, lambda, count)` registers a set of
private singleton routes `{prefix}.{n}` for n = 0 to count-1 and returns the member
names in order; `releaseRoutePool(prefix)` removes the set symmetrically. Each member is
a strict FIFO lane (instances=1, one shared stateless lambda), so a caller that checks
out a lane gets per-conversation event ordering while other lanes serve concurrent
traffic — the pattern the HTTP edge's SSE reply lanes (`async.http.response.stream.{n}`)
introduced, promoted from an open-coded loop in AppStarter to a platform API with
registry-level identity (a pool registry mapping prefix to lane count). Pools are always
private: lane checkout is an in-process rendezvous, so advertising members to the
service mesh would be meaningless. Registering an existing pool reloads it (the previous
member set is released first, house reload semantics); individual register/release calls
that touch a pool member are warned, never refused — range-checked, so a neighbor route
such as `{prefix}.10` beside a count-3 pool is never misclassified. Pool mutations are
atomic under a `ReentrantLock` (virtual-thread-friendly on Java 21).
`getLocalRoutingTable()` is deliberately untouched: it remains the truthful live
registry consumed by mesh route advertising and Spring autowiring; the compact pool
rendering stays display-only in the actuator (`compressRouteFamilies`).

**Rationale.** The v4.12.0 streaming milestone shipped the lane-pool pattern without an
abstraction: 500 `registerPrivate` calls, no release counterpart, and no way for the
platform to tell a pool from 500 coincidentally numbered routes; upcoming consumers
(graph-run streaming, wrapper relay pools under the AI SDLC work) would each re-open-code
it. Alternatives rejected: naming the API `registerStreams` (one character from the
existing `registerStream(String, StreamFunction)` with entirely different semantics —
and the abstraction is a pool of ordered lanes, not a stream); collapsing pool members
inside `getLocalRoutingTable()` (the collapsed display key is not a valid route name,
and the table has functional consumers — the Kafka mesh advertises from it, rest-spring-4
autowires from it); an `isPrivate` flag (no remote use case exists, and the platform
expresses privacy as method pairs, never booleans); renaming the lane family to
`http.response.stream.{n}` (the lanes are sibling instances of `async.http.response` —
renaming the child while the parent stays would split the `async.http.*` namespace
family, and the name already shipped in traces, actuator views and docs).

---

## ADR-0019 — The HTTP client consumes SSE progressively; Event-over-HTTP streams on the same call {#adr-0019}
**Status:** Accepted · **Date:** 2026-08-29 · **Serves:** vision-mercury-composable · **Formalizes:** async-http-client-sse-streaming-design
<!-- id: adr-0019 | status: accepted -->

**Abstract.** `async.http.request` consumes a `text/event-stream` response progressively
and relays it as the platform's own streaming protocol: one `x-event-stream: data`
envelope per upstream SSE event to the caller's reply route (the event's data as body,
`event:` name as `x-event-name`, head control - upstream status plus the SSE content
type - on the first envelope), `eof` on a clean end, and an in-band `exception` on idle
expiry or a mid-stream disconnect. Activation is explicit and standard: the request must
declare `Accept: text/event-stream`, the response must actually be SSE, and the request
must carry a `reply_to`; anything else keeps the buffered single-shot behavior. For a
stream, the request timeout becomes the per-read idle allowance (any upstream bytes,
keep-alive comments included, reset it). Payloads are never interpreted - provider
conventions such as `data: [DONE]` forward verbatim, keeping the client vendor-neutral.
Because the streaming producer contract is the one the HTTP edge already consumes, a
streaming endpoint's function can forward its own `reply_to` and correlation id into the
client call and the application becomes an SSE-to-SSE relay by configuration. The same
enhancement is the transport for Event-over-HTTP peer streaming (python/node wrapper
functions and engine⇄engine): the peer's `/api/event` answers the SAME call with an SSE
response using a hybrid control/data framing - control signals (the head, `eof`,
`exception`, and any segment that cannot round-trip as text) ride base64-encoded MsgPack
envelope frames under the reserved SSE event name `envelope`, while token segments ride
raw SSE frames with near-zero overhead - negotiated by the same Accept contract, so
version skew degrades explicitly, never silently.

**Rationale.** Progressive delivery had reached the HTTP edge (ADR-0018) but not the two
consumption paths AI-era workloads need: an engine function consuming an LLM provider's
token stream, and a polyglot wrapper function streaming results back to the engine. One
mechanism closes both because the Event-over-HTTP relay already flows through
AsyncHttpClient. Alternatives rejected: an on-demand WebSocket channel (breaks the
wrapper scope fence, grows four codebases, historically gateway-hostile, and drifts
toward the standing-connection mesh the framework keeps opt-in); per-segment POSTs back
to the reply lane (FIFO forces serialized posts - one round trip per token - and opens
an inbound path to reply lanes); gRPC/HTTP-2 push (a foreign dependency stack); and
long-polling (chatty and stateful). Streaming on the response of the engine's own
request adds no inbound surface, is ordered by TCP for free, and rides the wire shape
gateways already accommodate for LLM traffic.

---

## ADR-0018 — HTTP response streaming rides the multi-shot reply route; the wire stays standards-only {#adr-0018}
**Status:** Accepted · **Date:** 2026-08-28 · **Serves:** vision-mercury-composable · **Formalizes:** http-response-streaming-design
<!-- id: adr-0018 | status: accepted -->

**Abstract.** A function streams an HTTP response (LLM token segments, agent progress
events, live updates) by exercising the platform's native streaming pattern: the callee
sends a sequence of events to the caller-provided reply route until an
end-of-transmission signal. Each event carries the reserved **envelope** header
`x-event-stream: data | eof | exception` (the ObjectStream vocabulary); the marker is
internal protocol consumed by the REST automation edge — like `x-stream-id` and `x-ttl`,
it never appears on the wire. The public HTTP surface is standards-only: Server-Sent
Events framing when the content type is `text/event-stream` (typed events, a terminal
`done` event carrying trailing metadata, in-band `error` events, keep-alive comments),
chunked transfer with JSON Lines otherwise. A streaming endpoint is declared with
`stream: true` in rest.yaml, which checks out a dedicated ordered reply lane for the
request's lifetime — a single-instance route (`async.http.response.stream.{n}`) drawn
in FIFO rotation from a pool of 500 (the `async.http.response` concurrency; refined
2026-08-31 from the original LIFO stack so consecutive requests take successive lanes
and a released lane, rejoining at the tail, rests longest before reuse), returned when
the request context closes — a rotating variant of the "ready" signal pattern of the
reactive manager/worker design. All segments of one request ride its own lane (strict FIFO) while different
requests stream concurrently through their own lanes; an exhausted pool rejects further
streaming requests immediately with HTTP-503 (deterministic back-pressure, no
configuration knob). The first event commits the response head; each
arrival extends the idle timeout; stalls fail in-band; client disconnects turn late
segments into no-op drops; a bounded drain-aware buffer guards slow clients. Responses
without the marker are single-shot, exactly as before, and the legacy `x-stream-id`
relay is untouched.

**Rationale.** The prerequisite for AI-era workloads is progressive delivery over plain
HTTP — SSE is the de facto wire for chat token streams (OpenAI, Anthropic, Gemini and
every compatible server), agent progress protocols (MCP Streamable HTTP, A2A), and the
live-watch window of long-running workflows. The alternative — building on the existing
`Flux`/`x-stream-id` relay — was rejected: the producer API is Reactor-typed and
JVM-only (invisible to Event Script, knowledge graphs, and the polyglot wrappers, which
is exactly where LLM tokens will come from), structured segments buffered at the edge
instead of streaming, and the relay has no SSE framing or in-band terminal events. The
multi-shot reply route adds no new substrate — anything that can send an envelope to a
route can stream, which keeps the mechanism language-neutral by construction: flow
tasks, graph nodes, and Event-over-HTTP peers join by sending the same envelopes. A
custom HTTP header was rejected in favor of the envelope marker so the wire stays fully
standard (RFC 6648 discourages new X- wire headers; the envelope already has a reserved
x- vocabulary).

## ADR-0017 — Spring Boot integration targets Boot 4 only; the Boot 3 lane is retired {#adr-0017}
**Status:** Accepted (2026-09-18) · **Date:** 2026-08-27 · **Serves:** vision-mercury-composable · **Formalizes:** stack-integration-spring-boot4
<!-- id: adr-0017 | status: accepted -->

**Abstract.** The optional Spring Boot integration is provided by a single module,
`system/rest-spring-4` (with `examples/rest-spring-4-example` as its reference
application), targeting Spring Boot 4. The Spring Boot 3 lane — `system/rest-spring-3`
and `examples/rest-spring-3-example` — is removed from the reactor. The integration
surface carries over unchanged: the RestServer bootstrap, the `spring.boot.main`
override, `@PreLoad` autowiring, and the same configuration keys — so migrating an
application is a dependency swap plus that application's own Spring Boot 3 → 4 upgrade.
Spring remains optional and is never required by platform-core: the lightweight built-in
non-blocking HTTP server stays the default.

**Rationale.** The Spring community stopped issuing security patches for Spring Boot 3,
and field deployment pipelines enforce that directly: dependency security scanning
(Snyk) rejects Spring Boot 3 dependencies outright and requires Spring Framework 7 or
newer, so a build carrying the Boot 3 lane blocks deployment. Continuing to ship a
Boot 3 integration would hand field installations a permanently-unpatchable web
dependency lane — the opposite of the framework's security posture, where field
deployments are gated by dependency scanners (cf. the netty and lz4 remediation
rounds). Maintaining two lanes also doubled every Spring upgrade sweep
(both `spring-boot-starter-parent` versions, two example applications) while exposing
the same integration surface. The alternative — freezing `rest-spring-3` for legacy
consumers — was rejected: an EOL web stack is a liability regardless of freshness of the
rest of the build, and the migration cost is a dependency swap. Applications that must
stay on Spring Boot 3 can remain on Mercury releases up to this one.

## ADR-0016 — Polyglot functions are Event-over-HTTP peers, not subprocesses or ports {#adr-0016}
**Status:** Accepted (2026-09-18) · **Date:** 2026-08-22 · **Serves:** vision-mercury-composable · **Formalizes:** polyglot-event-over-http-design
<!-- id: adr-0016 | status: accepted -->

**Abstract.** Functions written in Python and Node.js join Event Script flows and
MiniGraph knowledge graphs as long-lived **Event API peers**: each official wrapper
([mercury-python](https://github.com/Accenture/mercury-python),
[mercury-nodejs](https://github.com/Accenture/mercury-nodejs)) hosts `POST /api/event`
with the engines' exact semantics and speaks the standard envelope wire format, verified
against the golden conformance vectors shared by the Java and Rust engines. The engine
addresses a polyglot route through the existing declarative `yaml.event.over.http` map —
non-blocking on the JVM (the relay is an interceptor; no thread is held per in-flight
call) — so a flow task or `graph.task` node calls a Python or Node.js function exactly as
if it were local, with trace context, the `my_cid` → `my_correlation_id` injection, and
the portable error contract (handler errors ride HTTP 200 with envelope status; transport
errors keep 400/403/404/408 with engine-identical messages) intact. The wrapper scope is
fenced: envelope codec, Event API host, `preload` registry, thin `PostOffice` client, a
primitive in-process event bus (per-route FIFO mailboxes with faithful `instances`; no
spill tier, no queue cap), the engines' actuator endpoints, the minimalist utilities
(configuration with the `resources/` convention and `-Dkey=value` overrides,
engine-format logging with `log.format=text|json|compact`, trace context), and a dev
runner — **no orchestration**: flows, graphs, persistence, and pub/sub stay on the
engines. The single engine change is the `graph.task` route-existence guard consulting
the Event-over-HTTP map (Java + Rust lock-step, shipped in v4.11.11). The wire
conformance vectors are the acceptance gate for every wrapper, and each wrapper release
extends the interop test report.

**Rationale.** The alternative designs were a full language port and an
engine-managed subprocess runner, and both were investigated. A full port re-implements
the composable core (event bus, flow engine, graph engine) per language — the Node.js
legacy port demonstrated the cost: it fell ~2 years behind and was retired. A
subprocess runner (functions as child processes over stdio) was prototyped and shelved:
on JDK 21 pipe I/O and `Process.waitFor` pin virtual-thread carriers, forcing
kernel-thread isolation per in-flight call, plus process-tree lifecycle management and
per-call interpreter startup — an operational stability surface the peer model does not
have, with the niche benefit (single-artifact embedded scripting) deferred until field
demand exists. The peer model reuses what already works: the function contract is
route-name + envelope (nothing in it is Java), the Event API endpoint already carries it
across instances and across the Rust engine, and the declarative map already abstracts
location. Keeping orchestration out of the wrappers preserves the architecture's one
boundary — the engine tier owns sequencing, retries, and back-pressure (a leaf host
fails fast by deadline instead of hoarding work) — and keeps each wrapper small enough
to stay in lock-step through a conformance suite rather than a porting effort.
Engine-consistent utilities and actuator endpoints are part of the decision, not
convenience: polyglot installations put every language's telemetry, logs, probes, and
dashboards in front of one DevSecOps team, so presentation parity is a field
requirement. The Node.js wrapper is also the sanctioned answer to the retired legacy
port — a fresh re-port was never going to stay current; a thin protocol wrapper can.

## ADR-0015 — AI discovery is a standalone composable app, not a runtime dependency {#adr-0015}
**Status:** Accepted (2026-09-18) · **Date:** 2026-08-21 · **Serves:** vision-mercury-composable · **Formalizes:** thread-ai-contract-provider
<!-- id: adr-0015 | status: accepted -->

**Abstract.** Mercury serves a version-matched operational contract for AI agents from a
standalone composable app, `system/ai-contract-provider`: read-only REST discovery endpoints
(port 8999) wired `rest.yaml` → Event Script flow → function, plus a local `--export` mode
that writes the offline `mercury-platform` Agent Skill with a hash manifest written last.
The dependency arrow points **into** the app — it depends on platform-core and
event-script-engine; no framework module depends on it, and no framework module changes.
Contract claims live in one `contracts.yaml` catalog whose behavior anchor classes are
resolved by `Class.forName` in the module's tests (MiniGraph anchors through a test-scope
dependency), so a renamed behavior class fails the reactor build. The served
`mercury_version` is read from the platform-core dependency's own `pom.properties`, and
startup refuses a mixed framework assembly.

**Rationale.** The motivating defect was documentation drift: the guides taught a
`rest.yaml` flow binding (`flow:` without `service:`) that the production `RoutingEntry`
parser rejects, and nothing tied the docs to the runtime. An earlier design packaged the
contract as a library that platform-core, event-script-engine, and the playground engine
all depended on, with ServiceLoader providers and playground chat commands. That inverted
the dependency graph (the lean core acquired a docs artifact), broke in Spring Boot
packaging (CodeSource-based resource reads), and leaked a Java-only command surface into
the playground webapp and command catalog that the Rust engine also ships — a cross-engine
parity break. A standalone app keeps the framework untouched, reads resources only through
the classloader (packaging-independent), keeps discovery off the shared playground surface
(no Rust lock-step obligation — the REST API itself is the portable contract), and is
itself a reference implementation of the composable pattern it documents. Since all
Mercury modules release together under one version, a build-verified static catalog gives
the same drift guarantee as runtime provider discovery with far less machinery; filesystem
export stays a local operator action rather than a remote capability.

## ADR-0014 — Generic exception context: one handler serves every `exception=` route {#adr-0014}
**Status:** Accepted (2026-09-18) · **Date:** 2026-08-10 · **Serves:** vision-mercury-composable · **Formalizes:** thread-field-graph-scoped-state-and-error-context
<!-- id: adr-0014 | status: accepted -->

**Abstract.** When a failed node routes to its `exception=` handler, the walkers
(GraphExecutor and GraphTraveler — one staging site each, covering every skill) stage a
**generic exception context** in the state machine: `error.source` (the failing node's
alias), `error.code`, `error.message`, and `error.stack` when the failing envelope
carries one. The names follow **Event Script's flow exception contract**
(`error.code/message/stack`) so both orchestration layers share one vocabulary; `source`
is the graph-side addition, since a graph handler — unlike a flow's — is a node that many
other nodes may name. The per-node error record (`{node}.status`/`{node}.error`, now plus
`{node}.stack`) is unchanged, so existing handlers keep working. `error` is a **reserved
node alias** (it always was, in the graph model's reserved-name list) — the namespace is a
first-class state-machine citizen like `model`, inspectable in a dry-run with
`inspect error`. A shared handler is island-anchored (`root → island → handler`, the
ADR-0012 anchoring idiom) because exception routing is a jump; it is entered at most once
per run unless RESET, and it may connect onward to further processing nodes.

**Rationale.** The field demo showed graphs cluttered with per-fetcher handler clones —
structurally forced, because the engine staged failures only under the failing node's own
scratch (`{node}.status`/`{node}.error`), so a handler's data mapping had to name its
failing node statically. Staging at the walkers' exception choke points (rather than in
each skill) covers `graph.api.fetcher`, `graph.task`, `graph.extension` and the
suspend/resume store failures in one move, with no per-skill drift. For an extension
node, `error.source` is the extension node in the parent graph — failures inside a
delegated subgraph route to that subgraph's own handlers, composing with ADR-0013's
self-containment. Event Script parity naming was chosen over graph-local naming
(`error.status`/`error.error`) for cross-layer consistency and because `error.error`
reads badly. The context is transient per run and never persisted across suspension.

## ADR-0013 — A business transaction spans graphs: workflow-state records are scoped by graph + cid, and delegation inherits the correlation ID {#adr-0013}
**Status:** Accepted (2026-09-18) · **Date:** 2026-08-10 · **Serves:** vision-mercury-composable · **Formalizes:** thread-field-graph-scoped-state-and-error-context · **Amends:** ADR-0010, ADR-0012
<!-- id: adr-0013 | status: accepted -->

**Abstract.** The suspend/resume state-store contract is scoped by **graph + cid**: the
persistence envelope gains a `graph` field (`{cid, graph, node, ttl, model, seen, run}`),
the retrieve body becomes `{cid, graph}`, and the Redis reference implementation keys
records `graph:{graph_id}:{cid}` (formerly `graph:state:{cid}`) — with a third `:{index}`
segment when the graph runs as one iteration of a parent's `for_each` fan-out. Key
composition remains store-internal, but every store MUST scope by graph + cid — a cid-only
key collapses all of a transaction's suspensions into one record — and MUST append the
iteration index when the caller supplies one. Complementarily, **`graph.extension` stamps
the parent's business correlation ID** (`model.cid`) on the delegated call — both
protocols (`graph://` id and `flow://`), both branches (single and `for_each`) — exactly
as an Event Script sub-flow launch already did, closing the asymmetry where a subgraph's
`model.cid` was an unusable per-call random UUID. Together these make suspension
**self-contained per graph by construction**: one business transaction may suspend
independently in each domain's graph and in each subgraph, a resume only ever sees its
own graph's records, and an orchestrator parent can delegate independently resumable
subgraph paths (the documented orchestrator pattern, pinned by the
`unit-test-orchestrator`/`unit-test-sub-suspend` reference models). **Breaking change**
(accepted, dev-phase — no legacy fallback): records persisted under the old key are
invisible after upgrade and resume behaves as fresh; custom stores must adopt the
`graph` field.

**Rationale.** The field demo drove both halves: the same business correlation ID is used
across multiple domains, so `graph:state:{cid}` collided across domains sharing a Redis —
and their orchestrator use case (a parent graph delegating suspend/resume per processing
path) was structurally impossible, for two independent reasons the code study confirmed:
the key collision, and `graph.extension` minting a random UUID per call with no
business-cid header, so a subgraph's resume could never find its record even with scoped
keys. The graph ID is unique per domain, so `graph + cid` addresses both the domain and
the subgraph requirement with one convention. Scoping is enforced in the contract (the
reference stores fail fast on a missing `graph`) rather than by engine-composed opaque
keys, keeping key layout a store concern.

The `for_each` case was first left as a documented caveat — one graph × one cid = one
record, so a suspendable subgraph was *assumed* to be invoked once per cid per run. The
field disproved the assumption while this ADR was still proposed, and it is folded in here
rather than split into a separate decision, because **the cid inheritance decided above is
exactly what makes the iterations collide**: a parent invoking a suspending subgraph through
`graph.extension` with `for_each` forks N concurrent invocations under the one inherited
cid, so the suspensions raced and only the last survived. The array **index** therefore joins
the key as a third segment — carried on the invocation's header into a reserved
`model.iteration_index`, and appended only when present, so single delegations and records
written before the change are untouched. Index alone, not index-and-size: a size guard would
have failed the ordinary case (appending an item to a list) while never catching the
corrupting one (reordering). The accompanying constraint is **declared, not enforced** — the
parent's array must hold positional consistency (appending is safe; reordering, inserting or
removing is not) — and parent → `for_each` → `flow://` → suspending graph is out of scope.
(Shipped 2026-09-18: spec PR #415, implementation PR #418, doc sweep PR #420.)

ADR-0010's cid-as-capability note extends naturally: one cid now unlocks resume in every
graph that suspended under it, scoped per graph id, with endpoint authentication
unchanged.

## ADR-0012 — Suspension is a destination: edge-mode checkpoints and jump-mode decisions replace the `suspend=true` property {#adr-0012}
**Status:** Accepted · **Date:** 2026-08-07T22:50:34.000Z · **Serves:** vision-mercury-composable · **Formalizes:** thread-suspend-resume-rationalization · **Amends:** ADR-0010
<!-- id: adr-0012 | status: accepted -->

**Abstract.** A suspension point is declared by **how a node reaches the reserved
`suspend` node**, not by a node property — the `suspend=true` property is retired
(accepted and ignored for one deprecation window, with a compiler WARN). Two modes,
discriminated **purely by graph shape**: in **edge mode**, a working node with a drawn
edge to `suspend` redirects there when its skill completes normally — the drawn edge is
the declaration; the node must keep at least one continuation edge, where a resumed run
continues **without re-executing** the node (byte-for-byte the prior suspensible
behavior). In **jump mode**, a decision (`graph.math`) returns `suspend` from its
IF-THEN-ELSE; on resume the decision is **re-executed** against the new request input, so
it re-decides on every resume — a wait-on-invalid-input loop is one jump with no
auxiliary nodes. A routing-skill node must **not** draw an edge to `suspend` (its drawn
edges are outcome alternatives; the gate rejects the shape with a teaching error), the
`suspend` node cannot be an exception handler (`exception=suspend` rejected —
checkpoint-on-failure would smuggle in retry semantics), and a jump-only `suspend` node
is anchored behind an island (`root → island → suspend`) to satisfy the no-orphan export
rule — an island's outgoing edges are never traversed. The persisted record contract
(`{cid, node, ttl, model, seen, run}`) and the store put/get contract are **unchanged**.

**Rationale.** Two independent field teams hit the same conceptual wall within days: a
suspensible node ignores IF-THEN-ELSE routing and suspends unconditionally, which reads
as an inconsistency between decision-making and suspension — documenting the
decide-before-you-suspend rule (the first team's remedy) did not stop the second report,
so the constraint itself was the defect. The code study showed the property was only a
walker-level routing trigger — persistence was already predecessor-agnostic (the record
stores whoever routed in) and resume already continued along the persisted node's forward
links — and it was papering over two latent divergences: the documentation already
claimed "a plain edge into suspend is an unconditional suspension point" while the walker
actually fanned out (checkpoint and continuation in parallel), and a jump to `suspend`
half-worked but resume then fanned out a decision's outcome alternatives as if they were
branches. Shape discrimination was chosen over skill-class discrimination (both were
designed) because it is cheaper — one forward-link probe at resume, no statement
inspection at the gate — and because the classes coincide **by construction**: working
skills always return `next` so they can only be edge mode, and only routing skills can
jump, so re-execution can never touch a working node. Back-compat is structural: every
valid pre-change model necessarily drew its checkpoint edge (the prior gate required it),
so edge-inferred redirect reproduces the old behavior exactly and pre-change store
records replay correctly under the new engine — mixed-version fleets are safe in both
directions. Alternatives rejected: keeping the property alongside edge inference (two
declarations for one behavior — the confusion this fixes); statement inspection to let a
suspend-only decision pass the gate (computationally expensive and fragile); uniform
re-execution on resume (would double-execute working checkpoints, breaking the
at-most-once actor-step guarantee).

---

## ADR-0011 — CompileGraph is the mandatory deployment gate for graph models (CompileFlows parity) {#adr-0011}
**Status:** Accepted (amended by [ADR-0038](#adr-0038), 2026-11-25: deployment stays explicit and gated but is no longer restart-scoped for a graph set uploaded under `graph.hot.deploy`, and a set may register at first use on an instance that did not receive the upload, still only through its record and the gate; hot-dropping a file still does nothing, and compiled-or-404 stands; and by [ADR-0042](#adr-0042), 2026-12-18: one narrow exception to compiled-or-404 - with a deployment store, an instance that has not yet read its store answers 503 and not 404 for an unknown graph id) · **Date:** 2026-07-29T19:03:28.000Z · **Serves:** vision-mercury-composable · **Formalizes:** compilegraph-mandatory-gate
<!-- id: adr-0011 | status: accepted | amended-by: adr-0038, adr-0042 -->

**Abstract.** A deployed graph model is executable at `POST /api/graph/{graph-id}` **only**
when it is listed in the graph manifest (`graph.model.automation`) **and** passes the
CompileGraph quality gate at startup — a graph that fails the gate, or is not listed,
answers **HTTP-404 as if the model does not exist**, and the lazy, per-request loading of
deployed models is removed. Like `flows.yaml`, the manifest carries the location of its
own models (an optional `location` entry, default `classpath:/graph`) — there is no
separate application property. Validation follows **two explicit lanes**: *production* =
models → CompileGraph → deployed graphs → GraphExecutor, which **trusts the gate** and
drops per-request re-validation of gate-guaranteed rules, keeping only data-driven runtime
guards (store-record contents, dynamic jump targets, loop detection); *dry-run* = drafts
in the temp workspace → UI CLI input validation at node create/update → GraphTraveler with
full runtime validation. The gate's whole-graph rules live in a reusable
`GraphModelValidator`, which the playground's `run` command also invokes as a **pre-run
quality check** — draft authoring deliberately allows partial models, but the moment the
author asks to run, the contract must hold.

**Rationale.** This is the `CompileFlows` precedent applied to Layer 3: an invalid flow
never becomes executable, and the graph engine now gives the same guarantee — previously a
manifest graph that *failed* validation could still be resurrected by the lazy-load
fallback and executed unvalidated, which is untenable for field production. Compiled-or-404
(identical for failed and unlisted models) leaks nothing about why a model is absent, and
turning the deploy folder into a pure data directory removes it as a direct execution
vector. Startup-time rejection converts an entire class of runtime stalls and mid-run
errors (missing `end` node, checkpoint without a continuation edge, dead-end suspend node)
into immediate, logged deployment failures — while the same rules surface to graph authors
at dry-run `run` time, so the deployment contract is learned in the playground, not
discovered in the field. The consequences are accepted deliberately: the manifest is now a
**requirement** (a one-line migration for installations that relied on lazy loading, with
the `classpath:/graph` default preserving existing layouts and an obsolete-key warning for
the retired `location.graph.deployed` property), hot-dropping a JSON file into the deploy
folder no longer works (deployment is an explicit, restart-scoped act — consistent with
the governance lifecycle the Vision calls for), and the walkers' suspend/resume guards are
now exercised end-to-end only on the dry-run lane (the static validator carries the
per-rule coverage).

---

## ADR-0010 — Graph workflow suspension: short runs + an external state store, encapsulated in skills {#adr-0010}
**Status:** Accepted (amended by ADR-0012: the `suspend=true` declaration vocabulary is retired in favor of edge/jump modes; short runs, the store contract and the record envelope stand) · **Date:** 2026-07-29T02:00:00.000Z · **Serves:** vision-mercury-composable · **Formalizes:** graph-suspend-resume-design
<!-- id: adr-0010 | status: accepted | amended-by: adr-0012 -->

**Abstract.** A long-running business process with human checkpoints (approval,
intervention, inbox notification) is expressed as a **sequence of short graph runs**: at a
suspension point the run persists its workflow state — the `model` namespace plus
traversal bookkeeping — to an **external state store** keyed by the business correlation
ID with a designer-chosen TTL, then completes normally; a later request with the same
correlation ID restores that state and continues past the checkpoint without re-executing
it. The mechanics are **encapsulated in two skills** — `graph.suspend` and `graph.resume`,
supersets of `graph.task` that invoke a pluggable store function named by the node's
`task` property with a fixed put/get contract — so suspension nodes carry **no data
mapping**. The node alias `suspend` is **reserved** (the `root`/`end` pattern): traversal
routes to it by name when a node marked with the reserved property `suspend=true`
completes; node *types* (`Suspend`/`Resume`/`Suspensible`) remain visual convention —
**the skill defines behavior**. Store retrieval **consumes the record atomically**
(at-most-once resume); reserved model keys never persist; a suspension point must be the
sole active branch.

**Rationale.** Parking a live graph instance for a multi-day approval would pin memory,
defeat the flow ttl, and not survive a restart — the short-run model keeps the engine's
in-memory instance lifecycle untouched and makes cross-instance resume free (any pod
sharing the store can continue the workflow). Skill encapsulation was chosen over
node-level data mapping because the mapping variant required special-casing the mapping
grammar per node type and left the resume jump-target with no channel; a fixed store
contract also makes the persistence seam documentable and replaceable (Redis ships as an
optional extension module — never an engine dependency; engine tests use a temp-file
store). The reserved-alias routing reuses the existing jump-by-name directive vocabulary
instead of introducing edge classification, at the accepted cost of one suspend node per
graph. Consume-on-retrieve was preferred over keep-until-TTL so a duplicate resume cannot
double-execute a continuation; workflows needing stronger crash guarantees may implement
keep-until-ack semantics in a custom store. Alternatives rejected: engine-managed timers
or parked instances (memory + restart fragility); reusing the Event Script `ext:`
fire-and-forget external-state contract (durability requires a synchronous
acknowledgement); persisting `{node}.result` scratch (the model is the workflow's single
durable memory — an explicit, teachable rule).

---

## ADR-0009 — Registration metadata is a cross-language contract; carriers are per-language idioms {#adr-0009}
**Status:** Accepted · **Date:** 2026-07-26T01:40:00.000Z · **Serves:** vision-mercury-composable · **Formalizes:** registration-metadata-contract
<!-- id: adr-0009 | status: accepted -->

**Abstract.** Declarative registration — `@PreLoad` and its family (entry points, websocket
services, Event Script plugins, graph fetch features) — is governed by **one canonical
metadata model with fixed semantics**, specified in
`docs/guides/registration-metadata-contract.md` and proven by **golden vectors shared
verbatim** between engine repositories. How each language *carries* the metadata is an
idiom — Java annotations discovered by runtime classpath scan, Rust attribute macros
collected by link-time inventory, Python/Node decorators discovered by explicit
package/module walks — but the model and its semantics are the contract: attach at
definition / resolve at boot (`envInstances`); the `OptionalService` condition grammar;
order-free marker stacking; one conflict policy (explicit wins over declarative;
duplicates WARN + last-wins); extension-point naming (an explicit positional name, or
derivation from the declaration such that idiomatic declarations in every language yield
the same registered name); plugins are Event Script capabilities (flow vocabulary) and are
never conditionally gated, while features honor gating; the boot sequence
(discover → register → override → resolve → validate → route table); explicit
loud-failure discovery; and misuse as a first-class, tested error surface.

**Rationale.** The Rust port's first annotation pass proved that porting the *mechanism*
without fixing the *semantics* produces drift invisible to any single repository: built-ins
bypassing the extension points they exemplify, conflict policies diverging (skip-first-wins
vs last-wins), gating support absent where the reference has it, and an attribute
stack-order requirement Java never had. Each was individually small; together they meant a
developer — or an AI agent — could not transfer knowledge between engines, and every future
port would re-diverge independently. The same problem was already solved once for the wire
format (ADR-referenced spec + golden vectors, v4.10.0): fixing the contract in a
language-neutral artifact with executable conformance is what made the four-way interop
matrix provable. This ADR applies that method to the declaration surface. The maintainer's
two governing directives are part of the decision: developers must see **consistent,
decoupled** registration in every language, and the Rust port is the **best-practice
template** for the Python and Node ports.

**Alternatives.** (a) *Per-port judgment calls documented in each repo* — rejected: that is
the drift this ADR eliminates; N-of-1 documentation cannot be conformance-tested.
(b) *A shared runtime registry service* (as the original external blueprint's open item
suggested for multi-process parity) — rejected: registration is process-local by design in
a self-contained composable application; cross-process discovery is the service mesh's
concern and stays opt-in. (c) *Exporting the full live registry for byte comparison* —
rejected in favor of a fixed fixture set: engines legitimately differ in framework
built-ins (no Spring in Rust, no Kafka mesh), so whole-registry comparison would pin
incidental surface, not contract.

**Consequences.** New ports implement the carrier idiomatically, then pass the three
golden-vector suites (`registration-vectors/core.json`, `plugin.json`, `feature.json`)
before their declaration surface is considered done; every capability field a port cannot
honor is documented as N/A where developers would meet it, never silently dropped. The
engines accept a small ongoing cost: vector files are maintained verbatim in every
repository, and semantic changes to registration must update the contract page, the
vectors, and all engines in lock-step — which is precisely the point.

---

## ADR-0008 — Synchronous AI-companion endpoint: in-band command outcome + live tee {#adr-0008}
**Status:** Accepted · **Date:** 2026-07-18T18:13:53.000Z · **Serves:** vision-mercury-composable
<!-- id: adr-0008 | status: accepted -->

**Abstract.** Add an **additive** synchronous companion endpoint —
`POST /api/companion/{session-id}/sync` — that returns the command's **outcome in-band** as a
structured envelope `{ ok, command, output, error, result }`, alongside the existing fire-and-forget
`POST /api/companion/{session-id}` (which returns only `{status:"accepted"}` and streams the real
outcome to the WebSocket console). The synchronous handler also **tees** each output line to the
session's WebSocket `.out`, so a human at the Playground — and, via the command service's existing
subscriber fan-out, any `session subscribe`d session — sees the same output live. The existing
endpoint and the human console are unchanged. A **reference implementation is proven in the Rust
port** (`acn-ericlaw/mercury`); this ADR proposes adopting it in the Java engine.

**Rationale.** The current companion surface is a **write-only command bus**: `PostCompanionCommand`
dispatches the command fire-and-forget and returns an acknowledgement; the actual result — success
text *and errors* — reaches only the WebSocket console. An **AI agent** driving the endpoint over HTTP
is therefore blind to what happened: to learn the effect it must poll `GET /api/graph/session/{id}`
(shape) and `GET /api/inspect/{id}/{key}` (state), and a *rejected* command leaves the model unchanged
with no error at all — so polling cannot even distinguish "no-op" from "rejected". This was not
hypothetical: in an AI-companion validation exercise a capable agent posted an invalid `graph.math`
node, received HTTP 200, and never saw the engine's `node … does not have if:, then: or else:` →
*graph traversal aborted*; it only inferred failure from empty inspect state. A true AI companion needs
**synchronous, self-describing feedback** — send a command, get back what happened — so it can
**self-correct autonomously** instead of relying on a human to relay the console. The tee makes the
same endpoint a **real-time human+AI collaboration** surface: an architect and an AI draft a graph on
one live session while a product owner (subscribed) watches; work suspends/resumes across sprints via
`export`/`import`. **Mechanism (proven in Rust, mirrorable in Java):** the synchronous handler
dispatches the command to the command service via **request/response RPC** (Java `po.request` /
`AsyncInbox`) with a **private capture route** (`platform.register`) supplied as the command's `out`;
it drains the captured lines, classifies `ok`/`error`, folds a `run`/`inspect` result into `result`,
and returns the envelope — while fire-and-forget forwarding each line to the session's real `.out` for
the live view. It reuses existing primitives; the `say()`-based command functions are untouched.
**Alternatives.** An **MCP tool server** (typed tools) was considered and deferred — heavier, and it
forks the shared human/AI text surface into an AI-only one; the in-band envelope captures most of the
value while keeping one surface. Having the command handler **return its transcript** directly (no
capture route) is cleaner but threads an output sink through every command function; deferred.
**Consequences.** Additive and backward-compatible (the fire-and-forget route and the console stream
are unchanged). The **envelope shape is a cross-vendor contract** — the Rust and Java ports should
agree on it; open points: whether a large `run` `output.body` is inlined or spilled to
`GET /api/inspect` (mirror the existing large-payload rule), and whether `inspect` results fold the
same way. Refines the companion surface introduced with the MiniGraph Playground; bounded by ADR-0001
(decoupled functions — the endpoint is just another route) and ADR-0003 (Map-or-PoJo over
EventEnvelope — the envelope is a Map). **Reference implementation** (Rust port,
`acn-ericlaw/mercury`): the endpoint (`post.companion.command.sync`, dev-gated), an integration test
(`companion_sync_returns_outcome_in_band`), a design note (`docs/design/ai-companion-sync.md`), and a
**live multi-party demo** in which a fresh AI companion built + ran a decision graph autonomously via
`/sync` — self-correcting from in-band errors (including a retired-skill dead end) while an architect
and a subscribed product owner watched in real time. **Now implemented in this Java engine**:
`PostCompanionCommandSync` (route `post.companion.command.sync`, dev-gated) with `CompanionSyncTest`,
mirroring the Rust design — a private per-call capture route (`registerPrivate`) supplied as the
command's `out`, RPC to the singleton command handler, a FIFO sentinel to mark the buffer drained, and
a best-effort tee to the session's WebSocket `.out`. **End-of-transmission refinement (both ports):**
the sentinel is correct only for *synchronous* commands, which emit all output before the handler
replies. A traversal (`run`) is *asynchronous* — the handler launches the traveler and replies
immediately, then the traveler streams its output afterwards — so a post-reply sentinel races (and
usually beats) that tail and truncates the capture. A traversal is therefore drained on the traveler's
**terminal line** (`Graph traversal completed in N ms` | `Graph traversal aborted`), which is always
emitted last. To make that signal reliable, **every `run` now ends with one terminal line**: the
early-failure paths (no instance yet, missing root/end node) emit their reason *then* the canonical
`Graph traversal aborted`, so a companion mistake such as `run` before `instantiate` returns promptly
(`ok:false`) instead of waiting out the timeout. The bounded wait is only a safety net; correctness
comes from the signal. This keeps the REST contract byte-identical across the Rust and Java engines —
the companion surface is language-neutral. *Amended 2026-09-23 (field issue #454, Eric's ruling):
every abort carries its reason in the terminal itself — `Graph traversal aborted: {reason}`, the shape
of the executor's log record — and the drain matches the prefix; the separate reason line before a
bare terminal is gone.*

---

## ADR-0007 — Event Script configuration is preferred over code for orchestration {#adr-0007}
**Status:** Accepted · **Date:** 2026-06-27T15:45:00.000Z · **Serves:** vision-mercury-composable
<!-- id: adr-0007 | status: accepted | formalizes: event-script-over-code -->

**Abstract.** When a step is **orchestration** — sequencing functions, branching on a condition,
handling a failure, or moving data between steps — express it as **Event Script YAML** (tasks,
`execution` types, input/output data mapping, exception handler), not as imperative code inside a
function. Code is reserved for the **unit of work** itself (the function body; ADR-0005). The
sync-over-async refactoring that produced this ADR converted an imperative facade — a
`PostOffice.send` publish buried in a function, with a hand-written `try/catch` mapping the failure to
an HTTP status — into a declarative flow: `prepare → simple.kafka.notification → await`, where a publish
failure is routed by the engine to the flow's exception handler (fail-fast → HTTP status) and a
`decision` task expresses the drop branch. The boundary holds in the other direction too: a genuinely
in-function concern — here, the synchronous **blocking rendezvous** that must bracket the publish —
stays in code. Not all code becomes YAML.

**Rationale.** Two properties make configuration the better home for orchestration. **(1) It
communicates intent.** The flow file is a single, legible statement of the event flow — a reviewer sees
the `begin → publish → await` sequence, the topic names (`text(topic-1)` / `text(topic-2)`), the
fail-fast path, and the no-reply branch without reading Java; the imperative version hid the topic and
the publish inside `PostOffice` calls and buried the control flow in `try/catch`. **(2) It manages
dependencies.** Event Script declares both control-flow dependencies (task order, decision branches,
exception routing) and data-flow dependencies (field-level mapping through `model`), and the engine
enforces them — so functions stay fully decoupled (ADR-0001), never importing one another, with the
only wiring in the flow. Reusable building blocks are composed **by reference, not duplicated in code**:
the one `simple.kafka.notification` function publishes the request in one flow and the reply in another.
Cross-cutting behavior (failure handling, status policy, `ttl` timeouts, trace propagation) becomes an
engine concern expressed in config rather than repeated boilerplate, and orchestration changes (add a
step, change a topic, re-route a branch) are reviewable config edits that need no recompile — the source
of the "roughly half the code" claim in ADR-0001. The accepted consequences are the cost of the
abstraction, not reasons to avoid it: the unit of work stays in code (a flat task chain cannot express a
blocking await that must wrap a publish — forcing it into config is contortion), and declarative routing
has its own vocabulary to learn — the `decision` type selects a `next` entry by value (`true` = `1` =
first entry, `false` = `2` = second; an integer is 1-based and enables a multi-way `switch`), and `byte[]`
payloads ride through `model` via the `*` whole-body passthrough (ADR-0003). This decision refines
ADR-0001 (orchestration as Event Script) and is bounded by ADR-0005 (one atom, four roles).

---

## ADR-0006 — Cloud-native by default; service mesh for sync-over-async and service discovery only {#adr-0006}
**Status:** Accepted · **Date:** 2026-06-23T18:30:00.000Z · **Serves:** vision-mercury-composable
<!-- id: adr-0006 | status: accepted | formalizes: kafka-mesh-opt-in -->

**Abstract.** The Kafka service mesh (`cloud.connector=kafka` + presence-monitor) is an **opt-in
capability** that solves two specific problems: (1) synchronous request-response between different
application instances over Kafka, and (2) service discovery between running pods. Applications that do
not need either capability must be designed **cloud-native** — each instance self-contained, stateless,
and horizontally scaled without cross-instance coupling. Enabling `cloud.connector=kafka` is a
deliberate architectural choice, not a default or a convenience. `cloud.connector=none` is the
framework default.

**Rationale.** Superimposing synchronous request-response over Kafka (an inherently asynchronous
transport) is technically feasible — the same pattern appears in IBM MQ, Redis pub/sub for RPC, and
other enterprise messaging systems — but it is architecturally expensive. Cross-instance synchronous
RPC creates latency dependencies between otherwise independent scaling units: if one pod is slow, every
caller waiting on it is slow; errors propagate across instance boundaries; horizontal scaling no longer
provides isolation between workloads. Overuse of this pattern degrades a cloud application into a
**distributed monolith** — all the operational complexity of a distributed system combined with the
tight coupling of a monolith. Cloud-native design avoids these risks: inbound load is distributed at
the infrastructure layer (load balancer / Kubernetes ingress), and each instance handles its share
independently. The service mesh should be adopted only when one of its two genuine use cases applies:
(a) cross-application synchronous RPC that cannot be decoupled further, or (b) distributed resilience
patterns that require peer awareness (leader selection, failover, pod-aware broadcast). Consequence:
documentation, tooling, and AI agent guides must treat the service mesh as an advanced, opt-in topic —
not the standard deployment model — to avoid steering users toward the distributed monolith
anti-pattern.

---

## ADR-0005 — One atom, four roles
**Status:** Accepted · **Date:** 2026-06-22T22:47:23.000Z · **Serves:** vision-mercury-composable
<!-- id: adr-0005 | status: accepted | formalizes: docs-content-canon -->

**Abstract.** The sole building block of an application is the **route-addressed
function** — a plain Java class annotated `@PreLoad` implementing `LambdaFunction` or
`TypedLambdaFunction`, with Map/PoJo I/O, private by default. There is no second
primitive; the same unit is **named by how it is wired**:

- **function** — the atom itself (registered in the `Platform` registry by route name);
- **service** — a function mapped straight to HTTP via `service:` in `rest.yaml` (a narrow
  REST role, distinct from `flow:`; see `RoutingEntry.java` `SERVICE = "service"`);
- **task** — a step in an Event Script flow carrying an `execution` type, one of
  `CompileFlows.EXECUTION_TYPES` (`decision, response, end, sequential, parallel,
  pipeline, fork, sink`);
- **skill** — a function attached to an Active Knowledge Graph node via that node's
  `skill:` property (`GraphLambdaFunction.java` `SKILL = "skill"`).

**Rationale.** One primitive means one mental model and one programming model regardless
of which paradigm layer you are working in — learning to write a function transfers to
every role, and a function can be promoted from a flow task to a graph skill without being
rewritten. The alternative — distinct primitives per layer (an HTTP-handler type, a
flow-step type, a graph-node type) — would fragment the model and break the decoupling
guarantee that the whole framework rests on (see ADR-0001). Consequence: the role-names
are kept precise in all documentation — "function" is the general atom, "service" is the
narrow REST role and is **not** a synonym for it, and a task is a role of the atom, never a
separate kind of thing.

---

## ADR-0004 — Three-paradigm-layer architecture
**Status:** Accepted · **Date:** 2026-06-22T22:47:23.000Z · **Serves:** vision-mercury-composable
<!-- id: adr-0004 | status: accepted | formalizes: docs-content-canon -->

**Abstract.** The framework is organized as **three ascending paradigm layers**, each
building on the one below:

1. **Event-driven foundation** — Platform Core: decoupled functions over the in-memory
   event bus (ADR-0001, ADR-0002).
2. **Composable orchestration** — Event Script: a YAML DSL choreographing those functions
   into transactions.
3. **Semantic — Active Knowledge Graph** — MiniGraph: graph models that *execute* behavior
   through skills embedded on nodes.

These conceptual layers are **distinct from the runtime request pipeline** — whose *stages*
run outside in: user / calling application → protocol boundary (REST automation for HTTP, a Kafka
listener, or another protocol) → flow adapter → Event Manager / flow engine → in-memory event bus
→ composable functions. (For each protocol there is a corresponding flow adapter; for HTTP, REST
automation is the boundary that invokes the built-in HTTP flow adapter.) The word "layers" is
reserved for the three paradigms; the request flow is a *pipeline* with *stages*, never a layering.

**Rationale.** A single coherent ascent gives users both a mental model and an on-ramp:
begin event-driven, compose with Event Script, model semantically with the Active
Knowledge Graph (the user-facing surface per the Vision). Naming is locked to remove a
recurring source of confusion: *Active Knowledge Graph* is the model, *Knowledge Graph as
Application* the tagline, *MiniGraph* the engine, *semantic* an adjective only. The origin
is told as part of the foundation — Scala/Akka actor model → Eclipse Vert.x event bus →
Java 21 virtual threads. Human–AI collaboration is a **cross-cutting capability** across
all three layers (agent-ready DSL specs + a companion endpoint), **not** a fourth layer.
This entry supersedes the earlier framing that described the runtime as five separate
layers, which conflated the conceptual layering with the request pipeline.

---

## ADR-0003 — Function I/O contract: Map-or-PoJo over an immutable EventEnvelope
**Status:** Accepted · **Date:** 2026-06-22T22:47:23.000Z · **Serves:** vision-mercury-composable
<!-- id: adr-0003 | status: accepted | formalizes: typed-io-map-or-pojo -->

**Abstract.** A `TypedLambdaFunction<I, O>`'s normal input and output type is a **Map or a PoJo**.
**Key-by-key data mapping** in Event Script (Layer 2) and the Knowledge Graph (Layer 3) maps fields
individually, so a List cannot serve as the mapping contract there — use a Map or a single PoJo.
However, the **`*` whole-body passthrough** (`model.list -> *`) is a special escape from key-by-key
mapping: it passes the entire state-machine value as the event body, bypassing field-level mapping.
Combined with `inputPojoClass` on `@PreLoad`, this enables a `List<PoJo>` at the function boundary
within an Event Script flow. Layer 1 (Platform Core) uses the same `inputPojoClass` mechanism to
ingest an incoming JSON-*list* payload directly from an external source (see Consequences). Functions
exchange the immutable `EventEnvelope` message container: headers are `Map<String,String>`, the body
is MsgPack-serialized on the wire, and PoJo↔Map conversion uses a customized Gson.

**Rationale.** Constraining key-by-key I/O to Map-or-PoJo keeps Event Script data mapping clean and
readable and avoids serialization edge cases. A PoJo enforces an interface contract; a Map gives
flexible structure — together they cover the spectrum without admitting ambiguous generic collections.
The `*` passthrough is the intentional escape hatch for List payloads (tested in the
event-script-engine suite). The accepted consequences are the serialization gotchas that follow from
the wire format: MsgPack downcasts a small `Long` to `Integer` on the wire (pin the type with a PoJo
when it matters); the customized Gson treats integers in a Map as `Long` (use `util.str2int` /
`util.str2long` for safe conversion); Map keys must be strings (non-string keys are auto-converted).
The `List<PoJo>` path (via `*` passthrough or Layer-1 external ingestion): declare
`inputPojoClass = X.class` on `@PreLoad` — the serializer deserializes the list of maps into the
typed list. (Outgoing list payloads need no special handling: Event Script's `AsyncHttpClient` and
the Knowledge Graph's API-fetcher skill do their own data mapping.) Functions may still return
`Mono<T>` / `Flux<T>` for reactive pipelines.

---

## ADR-0002 — Virtual-thread event engine: sequential RPC at reactive performance
**Status:** Accepted · **Date:** 2026-06-22T22:47:23.000Z · **Serves:** vision-mercury-composable
<!-- id: adr-0002 | status: accepted | formalizes: virtual-threads-rpc -->

**Abstract.** Functions execute on **Java 21 virtual threads** over an **Eclipse Vert.x**
in-memory event bus. A PostOffice RPC call (`po.request(...)`) appears synchronous and
sequential to the caller, while behind the curtain the virtual thread is *suspended* and
the carrier kernel thread is released — so blocking-style sequential code performs on par
with reactive code.

**Rationale.** The lineage is deliberate: Scala/Akka **actor model** (Mercury v1) →
Eclipse Vert.x event bus (v2) → a fully non-blocking engine with low-level execution
control (v3) → Java 21 virtual-thread integration (v3.1+). The goal is to keep the
**clarity of sequential code** — the code reads as the intent of the application, easy to
read and maintain — without paying the throughput cost of blocking a kernel thread per
in-flight request. Alternatives considered: a pure reactive API (`Mono`/`Flux`
everywhere), which is harder to read and maintain; and classic thread-per-request, which
caps concurrency. Consequences: synchronous PostOffice RPC ≈ reactive performance;
`Mono`/`Flux` remain available for genuinely reactive pipelines; the framework requires
Java 21.

---

## ADR-0001 — Decoupled functions wired by route names; orchestration as Event Script
**Status:** Accepted · **Date:** 2026-06-22T22:47:23.000Z · **Serves:** vision-mercury-composable
<!-- id: adr-0001 | status: accepted | formalizes: functions-decoupled-routes -->

**Abstract.** All application logic is packaged as **self-contained functions** —
`@PreLoad`-annotated classes implementing `LambdaFunction` or `TypedLambdaFunction`,
registered in the `Platform` registry and addressed **exclusively by a route-name
string**. Functions hold no direct reference to one another; they communicate only by
exchanging immutable `EventEnvelope` messages over the event bus. **Orchestration** — the
sequencing of functions into a transaction — is declared in **YAML Event Script**, not
written in code; the only link between a flow and a function is the route-name string.

**Rationale.** Full decoupling is the foundation the entire framework rests on: functions
can be developed, tested, deployed, relocated across a service mesh, and recomposed into
new flows without recompiling or knowing about each other. Moving orchestration out of
code and into configuration makes the sequencing reviewable and changeable on its own, and
roughly halves application code. The alternatives — direct method
calls or dependency-injection wiring between components, and imperative orchestration code
— were rejected because they reintroduce compile-time coupling and bury the transaction
flow in control logic. The accepted consequence is that the route-name string is the whole
contract between a flow and a function, so route-naming discipline matters and is enforced
by convention. This decision is elaborated by ADR-0005 (the one function atom plays four
wiring roles) and realized on the runtime of ADR-0002.
