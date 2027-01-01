# Changelog

## Release notes

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---
## Unreleased

Each change merged to `main` after v4.12.33 is listed here; it moves under its release heading when the version is cut.

### Added

1. **The engine's hot deployment has a seam for a deployment store - the first work package of RFC-0021; no
   behaviour change without a store.** RFC-0021 proposes to hold the hot-deployed graph sets in a store, Redis,
   in place of a folder that every instance mounts, as an elective extension. This is the engine's side of it,
   with no Redis: the interface `DeploymentStore` - the sets' records and packages, a commit, a removal and an
   announcement - and `HotDeployment.setStore`. With a store installed the hot folder is an instance's own
   working copy, and:
   - a deployment is staged and gated, committed to the store, and only then swapped in; a store that cannot be
     reached answers 503 and nothing changed, on this instance or on another;
   - an undeployment removes the store's entry, and the list entry answers the store's records, each with its
     status on the instance, and after them the sets the instance alone runs;
   - an instance's own reconcile (`reconcileWithStore`) loads what it lacks or runs at another digest and never
     removes; `sync` removes what the store does not hold;
   - an announcement (`onEvent`) is confirmed against the store before anything moves;
   - an unknown graph id answers 503 until the instance has read the store, and 404 from then on; a graph of a
     manifest is served throughout.

   A set is loaded from the store by writing its package and record into the working copy and running the
   folder mode's reconcile, so the gate, the ownership rule and the one swap are the same code. The engine ships
   no store and reads no new configuration key: the folder mode of ADR-0038 is unchanged, and its 22 tests pass
   as they were. `HotDeploymentStoreTest` holds ten tests over a store double in memory; four of the rules were
   broken in turn - the swap before the commit, a reconcile that removes, a deletion that is not confirmed, no
   503 - and each failed its test. Not in this change: the one switch for deploy and undeploy, the
   `graph.hot.store` key, the Redis extension with the sync entry and the health function, and the
   documentation. **Upgrade note:** none.
2. **`graph.hot.store` names the durable copy of the hot-deployed graph sets - `folder`, the default, or
   `redis`; the second part of RFC-0021's first work package.** The key is read when `graph.hot.deploy` is on.
   `folder` is the hot folder of ADR-0038, as before. `redis` selects the deployment store that an extension
   installs through the seam of item 1 - `minigraph-deploy-redis`, item 3 - and the
   hot folder then is the instance's own working copy. With `redis` and no store installed, or with any other
   value, the engine turns hot deployment off for the run with an ERROR that names the key and the module, and a
   deploy or an undeploy answers 503 with the same reason. A store that is installed while the key says
   `folder` is not used, with a WARN. The key is a sibling of the switch and not a key under it (*Naming a key*
   in the configuration reference), and `HotDeploymentConfigTest` sets the keys of the group together in one
   file. **Upgrade note:** none; an installation that does not set the key keeps the folder.
3. **`minigraph-deploy-redis`: the hot-deployed graph sets held in Redis, in place of a folder that every
   instance mounts - the second work package of RFC-0021.** An elective extension
   (`extensions/minigraph-deploy-redis`, on `redis-connection`): with the jar on the classpath of a graph
   application `graph.hot.store=redis` selects it, and without the key the jar changes nothing. The sets are in
   two Redis hashes that never expire, `graphset:{<namespace>}:records` and `graphset:{<namespace>}:packs`, and
   every change is published on `graphset:{<namespace>}:events` with its operation - `add`, `update`, `delete`
   or `sync`. The namespace is the application's name unless `graph.hot.namespace` sets it, and the connection
   is `graph.hot.redis.*`, each key falling back to `redis.*` and read when a connection is opened.
   - A deployment and an undeployment are each one script, which writes or removes the package and the record
     and publishes the event. The script reads the store's record first, so the store decides whether an upload
     is an `add`, an `update` or the bytes already deployed.
   - One hot-deployed set owns a graph id on every instance: a third hash, `graphset:{<namespace>}:owners`,
     holds the owner of each id, and the script refuses a set that holds an id another set owns - 409 with the
     owner named, also on an instance whose own registry has not heard of the owner yet. For this the seam's
     `commit` takes the set's graph ids and can refuse with a `Conflict`. The refusal reads the same wherever
     it is decided, `graph id <id> is owned by set <owner> in redis graphset:{<namespace>}`: an instance that
     runs the owner refuses from its own registry in those words, where it named its own folder - a working
     copy that an operator does not know by name. The live drive found the two wordings. A set that an
     instance's last reconcile found without a record in the store is named as `deployed on this instance
     only`, not as the store's; a manifest's graph, and every owner while the folder is the durable copy,
     are named as before.
   - An instance subscribes until it is subscribed - a Redis that is not there at the start is tried again with
     a delay that doubles up to half a minute - and reconciles whenever its subscription is established, by its
     own retry or by the Redis client's reconnection: it loads what it lacks or runs at another version, and it
     never removes.
   - `POST /api/graph-set/sync` (`sync.graph.sets`, a function of the engine that is served when
     `graph.hot.store` names a store) is the administrator's command: every instance makes itself equal to the
     store and removes every hot-deployed set the store holds no record of. The answer is the receiving
     instance's own result - what it loaded, replaced, removed and refused.
   - `graph.deployment.health`, for `optional.health.dependencies`, answers from the subscription's state and
     makes no call to Redis: it reports an instance that is not subscribed, one whose reconcile after the
     subscription has not finished, and one that differs from the store. The engine tells what differs
     (`HotDeployment.refusals` and `onlyHere`). The subscription's state is one value that the function reads
     once, so a 503 always carries its reason: with the state in three fields, 3,214 of 1.18 million 503
     answers read while a subscription was lost and found 400 times had none (`null`), and none of 1.23
     million with the one value. A reconcile that ends after its subscription was lost, or after a later one
     was established, changes nothing: it had marked the instance reconciled before the reconcile of the
     live subscription had finished.
   - With Redis down an instance starts and serves its bundled graphs, an unknown graph id answers 503 until
     the store is read, the four entries answer 503 with the reason - which names the configured host and port
     and no credential - and an instance that runs keeps serving what it has.

   Eighteen tests in the module: the two scripts, the keys and the subscriber in a namespace of each test's
   own, and the engine booted with the store beside a second store and subscriber that stand for another
   instance - a deployment, a replacement and an undeployment seen by the other, a subscription cut across a
   `delete` and then a `sync`, a store that lost its sets, Redis stopped while the instance runs, and a start
   with Redis down followed by its return. Nine of the rules were broken in turn and each failed its tests. The
   tests run on an embedded Redis 6.2 and, with `-Ddeploy.test.redis=host:port`, on a server that is already
   running: the first seventeen passed on Redis 7.4 in a container, standalone and as a Redis Cluster node
   that holds every slot, the stops and starts included; the eighteenth, for a reconcile that ends after its
   subscription was lost, ran on the embedded server. A cluster of several nodes has not been run. Two engine
   tests are new, for the ownership conflict and for what an instance tells of its differences.
   **Upgrade note:** none; the store is elective. An installation that selects it gives the store a Redis that
   persists and that does not evict a key without an expiry: it is the system of record for the deployments.

4. **The starter scripts seed a deployment store and post the sync, and the Playground's Deploy view has a
   Sync action - the third work package of RFC-0021.** The clients of the deployment entries, for an engine
   whose hot-deployed sets are held in a store (`graph.hot.store=redis`, item 3).
   - `deploy-graph-set.mjs --folder <dir>` deploys every `.pack` of a folder, in name order. It prints one
     answer per set, tries every package and exits 1 when any was refused; the line for a refused package names
     its file (`refused (409) pricing.pack: ...`) and the last line counts (`3 of 4 deployed from ./certified,
     1 refused`). It is how a store is seeded from the certified packages: one upload through the gateway
     writes the store, and the store announces it to every instance. Run over the hot folder of an engine in
     the folder mode, it moves that engine's sets into the store.
   - `deploy-graph-set.mjs --sync` posts `POST /api/graph-set/sync` and prints what the instance that took the
     call did. On an engine whose sets are held in a folder the entry is not served, and the script says so.
   - Both scripts read a 503 by the engine's words. `hot deployment is off on this engine` keeps its hint; a
     deployment store that cannot be reached gets one of its own - nothing changed, and the call can be
     repeated. A flag a script does not know is a usage error, exit 2, where it was a failure, exit 1.
   - The Deploy view names the store in place of the folder, and beside "Refresh" it has "Sync…", which asks
     first over a list read again, because the list is what a sync enforces: the sets the store holds, the
     sets this instance removes, and a warning when the store holds none - a sync then removes every
     hot-deployed set from every instance. A sync cannot be confirmed over a list that was not read. The
     answer is shown as the engine gives it: loaded, replaced, removed, refused. A set that only this instance
     runs has no record to undeploy, so its row says that a sync removes it.
   - The view read every 503, and every 404, as hot deployment being off. It now reads the engine's words:
     with the switch on and hot deployment off for the run it shows the reason; a store that cannot be reached
     is an error in place and the view stays as it is; and so is the 404 of an undeploy for a set that has
     left since the list was read, after which the list is read again.

   The help page `help deploy` describes the store, the Sync action and the two flags, so the Playground
   bundle is regenerated for the Java engine: the application chunk, its source map, the stylesheet and the
   entry page change, and every other file is byte for byte the previous build. The Rust engine's copy follows
   with its twin. Fifteen webapp tests are new, 523 in all; eleven of the view's rules were broken in turn and
   each failed a test. Driven live with the built bundle and the scripts on two instances over a Redis 7.4 in
   a container, beside an engine in the folder mode: a folder seeded through one instance and served by the
   other, a set removed from the store behind the instances and then a sync from the view and one from the
   script, Redis stopped and started, and the folder engine's own hot folder uploaded into the store.
   **Upgrade note:** none for an installation. A pipeline that tested for exit 1 after a mistyped flag gets 2.

5. **`ask-person`, a new opt-in module: the engine side of the ask-a-person protocol - the contract and the Java
   extension of RFC-0022's build plan.** RFC-0022 proposes that a graph which waits for a person publishes a
   question in one standard format to a Kafka topic, with a signed link by which the answer comes back, and that
   gateways deliver it and send the reply to the graph's own endpoint. The proposal is open and is decided after
   its live drive; the released hold path stays ADR-0039's. This is the engine's part, in
   `extensions/ask-person`, reached from a graph with `graph.task`:
   - `ask.person` checks the node's input, issues the resume token and publishes one `question` message. It
     returns the question without its resume link, so the token is not in what a graph keeps in its model. It
     fails with 503 when the question could not be published, since a wait that nobody can answer must not begin.
   - `ask.answer` verifies a reply - the token's signature, its graph and transaction, its expiry, its question,
     who answered, the screening rule, every item answered once with a value that fits its kind - and publishes
     the `answer` message before it returns. For the agent loop it also returns the decisions in the shape
     `llm.run` takes. A request without a token is not a reply and publishes nothing.
   - `notify.person` publishes one `notification` message.
   - The token is `v1.<payload>.<mac>`, an HMAC-SHA256 under `ask.token.key` over the canonical JSON of the
     graph, the transaction, the question and the expiry. `ask.token.previous-key` verifies during a rotation.
   - The module links no Kafka client: it publishes through the route that `ask.publish.route` names, by default
     `simple.kafka.notification` of `minimalist-kafka`. The other keys are `ask.resume.url`,
     `ask.topic.question` and `ask.topic.notify`; the configuration reference lists the six.
   - One question for each suspension: `ask.person` refuses a request that is one iteration of a `for_each`,
     with 400 and before anything is published (item 6).
   - No log line and no refusal holds the token, a text of the question, an answer or a person's id (ADR-0040).

   The contract is the vector file `ask-person-vectors.json`, 105 cases: the token issued and verified, the
   three functions with what each publishes and returns or the status and reason of its refusal, and what a
   consumer does with a message. It is written by a second implementation,
   `scripts/generate-ask-person-vectors.py`, which is kept for new cases, and the first run of the two against
   each other found three cases that the generator had wrong - short-lived questions answered after their
   expiry, which the Java check refused. The Rust crate will run the same file byte for byte, and the
   language packs its messages. 115 tests: 108 over the vector file with a recorder as the publisher, and 7
   through the platform, where every key is read from a configuration file and a token signed with the
   previous text is accepted. The module's README is its reference. Not in this change: the Playground's graphs on
   the new hold path, the guide, the Rust twin, the packs' Kafka extension and the gateways. **Upgrade note:**
   none - an application that does not add the module is unchanged.

6. **A task request that is one iteration of a `for_each` carries `x-iteration-index`.** The graph context that
   `graph.task` sets on every request - `x-graph-id` and `x-node` - gains a third header for a request that is
   one of several: the position of the element, from zero, on a node with its own `for_each`, and the position
   of the run on a node of a subgraph that a parent's `graph.extension` node runs for each element (the value
   of `model.iteration_index`). When both apply, the node's own element is the value. Any other request carries
   no such header, and the engine removes a value that the node's input mapping gave it, so the header's
   presence says that the request is an iteration. A function could not tell before; `ask.person` needs to
   (item 5). `GraphContextIterationTest` holds four tests through the REST endpoint; without the header the two
   iteration tests failed, and without the removal the test of an author's own mapping did. The headers guide
   and the skills reference describe it. **Upgrade note:** none for a function that reads no such header. READ:
   a function behind a `for_each` receives one more header, and a function that forwards all its headers
   forwards it; a node whose input mapping set a header of this name no longer sends that value.

7. **Three reference graphs on the hold path of RFC-0022 in the Playground example, and the draft guide.** The
   second half of the build plan's step 2. RFC-0022 stays open, and the graphs stand beside `order-assistant` and
   `plan-assistant` until the protocol is proven by its live drive:
   - `contract-review` is a deterministic graph that asks: a contract clause goes to its owner as one question
     with two items, a choice and a text, mapped from a dataset node.
   - `order-assistant-next` and `plan-assistant-next` are the two agent-loop graphs on the new hold path. The
     refund, a marked write, becomes a yes-or-no item screened `human`; the model's question for the owner becomes
     a choice screened `both`.
   - The hold path is the same in the three: `ask` (`ask.person`), the `hold` checkpoint and `suspend`; a
     resumed run continues at `answer` (`ask.answer`) and `settle` routes on its result; the `gate` answers 409
     `already-answered` to a reply that finds nothing waiting; a refused reply gets the refusal's status with the
     reason in `message` and the run holds again; the outcome is a notification, for a run that asked.
   - A loop that fails after an accepted answer ends the run and is reported. These graphs do not ask again, as
     ADR-0039's did: the loop runs an approved call before the next model turn, so asking again could run a
     write twice.
   - The example adds the `ask-person` and `minimalist-kafka` dependencies. Its Kafka producer is off
     (`kafka.producer.enabled=false`), so the application starts without a broker and writes no reconnect
     lines; until it is on, `ask.person` answers 503 and the three graphs stop with that error.
   - `docs/guides/ask-a-person-protocol.md` is the draft guide: the flow, the question and the reply, the hold
     path node by node and its design rules. It says what is not built: no gateway reads the topics yet.

   Twelve tests are new, 64 in the example, with a recorder bound to `ask.publish.route`; four rules of the
   graphs were broken in turn - an open gate, a refusal without its status, `settle` without its reset, a report
   for a run that asked nobody - and each failed its test. A smoke run on a local broker and Redis, by hand: a
   question on the topic with its record headers, a poll, a refused reply, the accepted reply, a repeated reply
   answered 409, the answer and the notification on the notify topic, and no token in the application's log.
   The live drive is a later step. Beside it, the platform test of `extensions/ask-person` no longer depends on
   the order of the test classes: it gave the signing text as a configuration reference and set the value in
   `@BeforeAll`, and a reference is resolved once, when the configuration is first loaded. **Upgrade note:**
   none. READ, for an application copied from the example: it carries two more dependencies, and
   `commons-codec.version` beside them.

8. **`simple-inbox`, a new module of the extensions folder: the Simple inbox, a sample gateway of the
   ask-a-person protocol - the sixth step of RFC-0022's build.** An application on `minimalist-kafka` that keeps
   no store: its flow adapter binds the question topic and the notify topic, under the consumer group
   `simple-inbox`, to the function `simple.inbox.intake`, which writes a folder of Markdown files
   (`simple.inbox.folder`, by default `/tmp/questions/inbox`). A question becomes a file named by the message's
   local time and the graph, with one `curl` command for each way to answer it - yes and no, each option, a text
   to fill in, or one command with a placeholder for each item of a question of several. The answer message
   marks the file's state line and adds who answered and when, whichever gateway collected the answer; a
   notification becomes a file of its own; a timer marks an open question whose expiry has passed. It is the
   inbox that an auto-pilot AI agent and a person screen together, and the sample to start from for a gateway
   of one's own; on the maintainer's word it is a module of the extensions folder and not an example, which the
   design spec records as R19. A message cannot write a command that runs anything but the reply: every word is
   quoted for the shell, and a resume link that would not fit on a line of the command is refused. It refuses
   what the Inbox dashboard refuses, with status 400, and the flow adapter retries a refusal and writes it to
   the dead-letter topic `simple-inbox-dlq`. Its log names a message's type, outcome and file and never holds
   the message. `simple-inbox-vectors.json` states what the folder holds after a run of messages, sweeps,
   restarts and a person's own changes - 33 cases, written by `scripts/generate-simple-inbox-vectors.py`, an
   implementation of its own, and held byte for byte by the Rust port's twin; the module passed the 31 cases
   of the file as first written on its first run, four planted drifts each failed their case, and two cases
   that the Rust port's build added failed in both engines until each took the rule. Run on a local broker
   with the Playground
   example: a question's file, the file's own command answered 200, the file marked from the answer message,
   the notification's file, the same command again answered 409, no token in a log, a question asked while the
   gateway was down written after its start, and two refused messages on the dead-letter topic. The draft guide
   gains *The Simple inbox*, with the rules of an agent that screens; the configuration reference gains
   `simple.inbox.folder`. **Upgrade note:** none - a new module that nothing depends on. READ: a question's
   file holds its resume token, so whoever can read the folder can answer; the folder is given to the person
   and the agent who screen it.

9. **A comment travels: the protocol's `comment` type, its contract and the Simple inbox's half - the first
   change of the eighth step of ADR-0043's build.** A comment is the fourth message type of the format
   `ask-person/1`. A gateway, not the engine, publishes it to the notify topic, so that a comment or a hand-over
   that is written in one gateway shows in the others. It names its question, its `text`, who wrote it (`by`,
   in the shape of an answer's `answered_by`) and optionally `refer_to`, the name of whoever is asked to follow
   up. It answers nothing: it carries no token, the engine does not read it, and the graph stays suspended.
   `ask-person-vectors.json` states what a consumer does with a comment - 109 cases - and the engine's
   `MessageCheck` says what a comment needs; `ask.person`, `ask.answer` and `notify.person` are unchanged. In
   the Simple inbox a person or an agent writes a comment as a line of its own under a file's comments heading,
   `- YYYY-MM-DD HH:MM name: text`, and an agent signs as `name (ai)`; a text that begins with `@` and a name
   asks that one to follow up, so `@ai` and `@human` hand the question over. The sweep reads the comments of
   the open questions every 30 seconds and publishes the ones it has not published through
   `simple.kafka.notification` to the topic of the new key `simple.inbox.comment.topic`, the notify topic by
   default. A comment's id is computed from the question and the line, so the file is all that the gateway
   needs: after a restart the same line is the same comment. A comment of another gateway becomes one line of
   its question's file, `- YYYY-MM-DD HH:MM [gateway] name (kind): text`, and a line whose name begins with a
   bracket is never published. The maintainer confirmed the event flow and agreed the two points that no
   ruling covered - where a comment goes, and that the sweep publishes - which the design spec records as R20.
   `simple-inbox-vectors.json` holds 55 cases, 22 of them new, and the Rust port's twin holds it byte for byte;
   each engine's gateway passed them on its first run, and six planted drifts failed the same cases in both.
   Run on a local broker with the Playground example, each engine's gateway in turn: a hand-over written
   into a file was on the notify topic at the next sweep, a comment of another gateway sent twice became one
   line, nothing was published twice, a comment written just before the reply was published after the answer,
   and the log held neither a token nor a comment's text. The guide, the configuration reference and the
   module's README state it. **Not built in this change:** the Inbox dashboard's half in the two language
   packs. **Upgrade note:** none for a released version - the protocol is not released.
   READ: the hint under a file's comments heading has changed; a sweep now reads the file of every open
   question; the Simple inbox publishes to the notify topic, so its Kafka principal needs the right to write
   there.
10. **The Inbox page, a module of the web application - the second step of RFC-0024's build. It is in the
   bundle, and no engine offers it yet.** The page of the ask-a-person protocol's Inbox dashboard, written
   against the [Inbox Dashboard API](docs/guides/inbox-dashboard-api.md). An engine shows it once it relays the
   page's calls to the dashboard, which is the next step of the build; until then the engine names no inbox
   among its modules, the page registers none, and nothing that a user sees changes.
   - **The inbox** lists the questions that wait, newest first by when they were asked, a page at a time: a
     text search and "assigned to me", which the dashboard answers, and filters for the graph and the
     screening, which narrow what the page has read. A question that an AI agent screens first is shown as
     such until a comment hands it over.
   - **A question** shows what is asked, the details and the facts, and each item with the control for its
     kind: a yes and a no, the options, or a text field, each with a note. After a submit the question is
     pending; it is answered once the engine's answer message arrives, with who answered and through which
     gateway. A refusal is shown with the engine's reason, and the question is open again with what the person
     filled in. Below it: the comments of every gateway, a field to add one and to ask somebody to follow up,
     the notifications that followed, and the way to the transcript.
   - **The history** lists every question, answer and notification, and **the transcripts** the conversations
     of a case with their turns.
   - **The page follows the dashboard's stream.** It reads a list only once the stream is ready, and after a
     break it comes back with its cursor and is told what changed meanwhile.
   - **Unread is the device's own state,** kept in the browser. Nothing of it is sent.
   - **Who is at the page.** Where the dashboard asks nobody to sign in, the page sends the name that the
     person types. Where it asks for a sign-in, the page says that its sign-in is not built and shows nothing.
   - **The shell hands a module a request helper and a stream helper** - server-sent events read with `fetch`,
     opened again after a break - and the page's views. Each module shows the way to the others: the
     Playground at the foot of its Tools menu, the Inbox in its header.
   - **The bundle.** The Inbox is a chunk of its own of about 35 kB, which needs React and the router and
     nothing of the Playground.
   - **Checked.** The web application's suite, 672 tests, on a stand-in for the dashboard in which a test plays
     the engine, the notify topic and another gateway; eleven planted defects were each caught. In a browser
     on the stand-in, at a desktop's and at a phone's width. In a browser against the Node.js pack's dashboard
     beside the Java engine's Playground example, with the development server's proxy in place of the relay:
     a question answered through the page, the engine's refusal of a value that is no option, a comment
     written in the page and one of another gateway. **Not built in this change:** the relay, the sign-in and
     the live drive. **Upgrade note:** none.

11. **An engine offers the Inbox page: the relay and the stream relay, behind `inbox.ui.enabled` - the third
    step of RFC-0024's build.** The Inbox dashboard runs in a language pack, and an entry of `rest.yaml` cannot
    name a function of another process. With
    [`inbox.ui.enabled=true`](docs/guides/configuration-reference.md#inbox-ui-enabled) the engine module relays
    the page's calls to the dashboard, names `inbox` among the modules of `GET /api/ui/config` - in development
    mode and outside it - and the web application shows the page at `/inbox`. The switch is off by default.
    - **The relay** (`relay.inbox.config`, `.messages`, `.message`, `.answer`, `.comment`, `.transcripts` and
      `.transcript`) is one function under seven routes, each the dashboard's route behind `relay.`. It sends the
      request as REST automation built it to that route, which the Event-over-HTTP map leads to the dashboard,
      and returns the reply's status, headers and body as they came. It reads no header and holds no data: the
      dashboard resolves who is at the page from each request.
    - **The stream relay** (`relay.inbox.events`) is an interceptor behind the `stream: true` entry of
      `GET /api/inbox/events`. It sends the request on with the caller's reply address, so the dashboard's events
      reach the browser as Server-Sent Events through the engine.
    - **A route that the map does not name answers 503** with the route to configure, and the engine writes one
      warning at start-up that lists such routes, the stream's among them. With the switch off the functions do
      not register, their entries are skipped at start-up, and the calls answer 404.
    - **The Playground example carries all of it:** eight entries under `/api/inbox/` and the response headers
      of the stream (`header_stream`) in `rest.yaml`, two entries that return the page for `/inbox` and below,
      the dashboard's eight routes in `event-over-http.yaml` (`inbox.peer.host`, `inbox.peer.port`), and the
      switch, off, in `application.properties`. The starter template is unchanged.
    - **Checked.** The engine module's suite, 424 tests, of which 15 are new; eleven planted defects were each
      caught. With the dashboard of each language pack behind the engine - its inbox in memory, nobody signing
      in - fifteen calls of the API answered the same on the direct path and through the relay, and the stream
      replayed the record. In a browser, the page served by the engine listed the questions, received one by the
      stream, sent an answer and a comment, and opened a question again after a reload; outside development the
      page fetched no file of the Playground.
    - **Declared.** The page has no sign-in of its own until a later step, so it works with a dashboard that
      asks nobody to sign in. A refusal's JSON has the engine's key order, since the engine's REST automation
      writes it. A dashboard that is down answers a relayed call with 500 and the message of the engine's HTTP
      client, which holds the dashboard's address, as every Event-over-HTTP call does for a peer that is down.
    - **Upgrade note:** none for an application that does not want the page. One that does copies the entries,
      the map and the switch from the Playground example, and runs the Inbox dashboard of a language pack.

### Changed

1. **One switch, `graph.hot.deploy`, governs hot deploy and undeploy - `graph.hot.undeploy` is retired
   (RFC-0021).** Hot deployment had two switches: `graph.hot.deploy` registered the deploy entry,
   `graph.hot.undeploy` the undeploy entry, and either of them registered the list entry and made the engine
   read the hot folder. `graph.hot.deploy` now registers the three entries - `POST /api/graph-set/deploy`,
   `POST /api/graph-set/undeploy/{graph-id}` and `GET /api/graph-set/deployed` - and makes the engine read the
   folder at startup and on demand, in the folder mode and with a deployment store alike. `graph.hot.undeploy`
   decides nothing: a configuration that sets it gets a WARN at startup that names the one switch and says what
   the run does. With the switch on and hot deployment turned off for the run - a folder that is refused, a
   durable copy that is not there - a deploy and an undeploy answer 503 as before, and the message now gives
   the reason after the key: `hot deployment is off on this engine (graph.hot.deploy) - <reason>`, where it read
   `hot deploy is off on this engine (graph.hot.deploy)` and `hot undeploy is off on this engine
   (graph.hot.undeploy)`. The shipped `application.properties` of the engine, of the Playground example and of
   the graph starter template no longer carry the retired key. The Playground's Deploy view and its help page
   name one key, so the bundle is regenerated: the application chunk, its source map and the entry page change,
   and every other file is byte for byte the previous build. The starter template's two scripts name one key in
   their hint for a 404, and add their hint for a 503 only to an answer that says hot deployment is off.
   `HotDeploymentConfigTest` sets each combination of the keys in a configuration file, in sixteen tests; eight
   of the rules were broken in turn - the undeploy and the list function behind the retired switch, either
   switch turning the folder on, the retired switch refusing an undeploy, the store's name not checked, the
   installed store used whatever the key says, the answer without its reason, the retired switch not reported -
   and each failed a test.
   **Upgrade note - ACTION:** remove `graph.hot.undeploy` from the configuration. Two settings change what the
   engine does. With `graph.hot.deploy=true` and `graph.hot.undeploy=false` the undeploy entry is now served:
   an installation that wants deployments and no removals refuses the undeploy path at its gateway. With
   `graph.hot.deploy=false` and `graph.hot.undeploy=true` hot deployment is now off: the hot folder is not read,
   so the sets it holds are not served (404) and none can be removed. An installation that kept this setting as
   a frozen release with a way to remove a set turns `graph.hot.deploy` on and refuses the deploy path at its
   gateway. With both `true` or both `false` nothing changes. A caller that matched the text of the 503 reads
   the new text.

2. **`GET /api/graph-set/deployed` answers 503 with the reason when the switch is on and hot deployment is off
   for the run.** With a hot folder that is refused, or with `graph.hot.store` naming a store that is not
   installed, a deploy and an undeploy answered 503 with the reason while the list answered 200 with no sets
   and the default folder as its location - an answer that read as an engine with nothing deployed. The list
   now answers as the other entries do: `hot deployment is off on this engine (graph.hot.deploy) - <reason>`.
   The Deploy view and the scripts' `--list` therefore say why at once, where the view opened as if hot
   deployment worked. Seen live against the previous build as the control; `HotDeploymentTest` pins it, and
   the test fails with the empty list restored.
   **Upgrade note - READ:** a caller that reads the list of an engine in that state gets 503 where it got an
   empty list. An engine whose hot deployment works, and one whose switch is off (404), answer as before.

3. **The graph state store runs on a Redis Cluster - `minigraph-state-redis` connects through
   `redis-connection`.** The suspend and resume state store was the one Redis client of this repository with a
   client of its own, for a regular Redis only: pointed at a node of a Redis Cluster it answered 500 for every
   record whose key belongs to another node (9 of the module's 17 tests, with a standalone client forced onto
   a cluster node). It now connects through the shared `redis-connection` module, as the distributed cache,
   sync-over-async and the deployment store do: `redis.cluster.detect=auto`, the default, asks the server
   which one it is, and otherwise `redis.cluster.mode` decides. Every operation of the store is one command on
   one key, so on a cluster the client sends it to the node that owns the key's slot and the records of a graph
   are spread over the shards. The record's key and its bytes are unchanged, so a mixed fleet and the records
   written before the upgrade are unaffected. The consume-once fallback for a server older than Redis 6.2 is
   one script that pairs `GET` with `DEL`, in place of a `MULTI/EXEC` transaction, which is tied to one
   connection to one node and which a cluster client does not offer; the guarantee is the same. Run on Redis
   7.4.12 in containers: the module's suite on the embedded server, on the primary of a pair with a replica
   and on a cluster of three masters with a replica each; a failover of the pair with the open connections
   dropped (no failed command, and a record suspended before it resumed after it); a manual failover of a
   cluster shard (no failed command); a cluster master stopped (two commands timed out, every write accepted
   after two command timeouts, and all forty records suspended before it resumed). **Upgrade note:** the store
   now reads `redis.username` and the three `redis.cluster.*` keys, which it ignored: an application whose
   `redis.*` keys name a cluster for its cache now has its state store on that cluster too, which is the
   purpose. With `redis.cluster.detect=auto` the store sends one `INFO cluster` at its first connection. A
   Redis ACL user of the store on a server older than 6.2 must be allowed `EVAL`, where it needed `MULTI` and
   `EXEC`. An application that depends on `minigraph-state-redis` gets `redis-connection` with it.
4. **The Playground UI is a shell and modules: one entry page in every environment, the Playground loaded on
   demand, a home view outside development, and the two legacy WebSocket consoles retired - the first step of
   RFC-0024's build.** Until now the engine chose between two pages on the server: the Playground's when
   `app.env=dev`, and a plain service page otherwise. The web application was one piece, so a page that showed
   it fetched all of it.
   - **The shell asks the engine what the application is.** A new function, `get.ui.config`, bound to
     `GET /api/ui/config`, exists in every environment and answers with `dev` (true when `app.env=dev`), the
     application's `name`, the `panel_name` (`playground.panel.name`, in development mode alone) and the
     `modules` on offer (`playground`, in development mode alone). The page calls it once at its start and
     registers its modules from the answer. An answer that does not come - no such entry, an error status, no
     network - is read as no development mode and no module. The answer is a courtesy to the page and no
     gate: every Playground service stays absent outside development, as before.
   - **The Playground is the first module, in development mode alone.** Its two playgrounds keep their
     addresses, `/` and `/json-path`, and nothing that a developer sees there changes. Its code is a chunk of
     its own that the shell loads when one of its routes is first opened, and the connection manager is
     inside the module, so a page outside development opens no WebSocket.
   - **Outside development the page shows a home view:** the application's name and the links to `/info`,
     `/info/lib`, `/info/routes`, `/health` and `/env`. It takes the plain service page's place.
   - **One entry page.** `get.index.html` serves `template/webapp.html` in every environment and writes
     nothing into it. `template/playground.html`, `template/index.html` and the engine module's
     `public/index.html` are gone. The page keeps a name of its own outside the static folder because
     `platform-core` and the event script engine each carry a `public/index.html`, and in an application the
     first one on the classpath is served.
   - **A reload on a view returns the page.** The shipped `rest.yaml` files bind `get.index.html` to
     `/json-path` as well. Before, a request for `/json-path` answered 404, so a reload on the JSON-Path
     playground failed.
   - **The two legacy WebSocket consoles are retired** (the maintainer's ruling on RFC-0024): the pages
     `ws-graph.html` and `ws-json.html`, the function `get.ws.html`, its `/api/ws/{id}` entry and the two
     links in the Quick Links menu. The Playground's own WebSocket paths are unchanged.
   - **The bundle.** A page outside development loads five files of about 239 kB together - the entry, the
     runtime, React, the router and one stylesheet - where every page loaded about 1,265 kB. The Playground
     and the four libraries that only it uses load with it. `vite.config.ts` names the libraries' chunks as
     `codeSplitting` groups, React first: the `manualChunks` function it replaces is deprecated in the
     bundler, and it had split React among the libraries' chunks, which made the entry import them all. A
     module imports from the shell's interface and from `src/kits/` alone, and a test reads the imports of
     every source file to hold that.
   - **Checked.** The web application's suite, 67 files and 567 tests, of which 6 files are new; the engine
     module's suite from a clean build. In a browser on both engines, in development mode and with
     `app.env=prod`: the files a page fetches, the config call, the home view, a reload on `/json-path`, a
     renamed panel whose name holds markup, shown as text. The page of a jar built from `main` and the new
     page were compared by a digest of every element - its text, class names, styles and position - at eight
     steps through the menus, the help panel, a console command, the workspace, the JSON-Path view and back:
     equal at seven, and different at the Quick Links menu by the two retired links alone.

   **Upgrade notes.**
   - **ACTION - add the config entry.** An application with a `rest.yaml` of its own adds the entry for
     `get.ui.config` at `/api/ui/config`. Without it the page shows the home view in development mode too,
     and the Playground does not appear.
   - **ACTION - `GET /api/ws/graph` and `GET /api/ws/json` are gone** and answer 404. Remove the
     `get.ws.html` entry from a `rest.yaml`; one left in place is skipped at start-up with a warning.
   - Add the entry that binds `get.index.html` to `/json-path` to have a reload there return the page.
   - Outside development `get.index.html` serves the web application's entry page where it served the plain
     page. The page fetches its files from `/assets/` and calls `/api/ui/config`; the Playground's chunks are
     files of the bundle, as its assets were, and are not fetched.
   - The engine jar carries no `public/index.html`. An application that does not route `get.index.html` gets
     the placeholder page of `platform-core` or of the event script engine at `/`, whichever comes first on
     its classpath.
   - `GetIndexHtml.PANEL_NAME` is `GetUiConfig.PANEL_NAME`, and the entry page has no
     `playground-panel-name` tag: code that read the tag reads `panel_name` from the config call.
   - An unknown path inside the page leads to `/`, where it led to `/json-path`.

### Fixed

1. **A key set under `graph.hot.deploy` in a configuration file turned hot deploy off - the throttle is renamed
   `graph.hot.throttle`.** Configuration names are hierarchical: the reader builds one tree from every file, so a
   key holds a value or other keys, never both. The throttle of the hot folder was named
   `graph.hot.deploy.throttle`, under the deploy switch. Set in `application.properties` or `application.yml`
   beside `graph.hot.deploy=true`, it replaced the switch's value with a group: the switch read as off, the deploy
   entry was not served, and no line said why. The shipped `application.properties` of the engine and of the
   Playground example carried the key under the switch, commented out, and the configuration reference recommended
   it for a network volume. In 4.12.31 to 4.12.33. The key is now `graph.hot.throttle`, beside the switch. A key
   set under the switch is reported at startup with an ERROR that names the switch
   and the key, and the old name is still read where it never had the effect, as a system property, with a WARN.
   No test had set the key from a file; `HotDeploymentConfigTest` does, and with the old name back under the
   switch two of its tests failed. The configuration reference states the rule for every key (*Naming a key*),
   and the Playground's help page names the new key.
   **Upgrade note - ACTION:** an installation that sets `graph.hot.deploy.throttle` renames it
   `graph.hot.throttle`. In a configuration file the old name turns hot deploy off, as before, and now with an
   ERROR in the log; as a system property it keeps working, with a WARN. An installation that never set the
   throttle changes nothing.
2. **The Playground bundle is built with Vite 8.4.4, the version its lock file names.** A security update of the
   bundler (#740) moved the webapp's `package.json` and lock file from Vite 8.3.5 to 8.4.4 - for
   GHSA-p4f5-76q4-ffq7, critical, in Vite's development server when it is exposed to a network - and rebuilt no
   bundle file, so the bundle in the engine's jar stayed a Vite 8.3.5 build. The advisory is in a development
   tool: the development server is no part of the bundle, and nothing of it is compiled into the files the
   engine serves. The bundle is now rebuilt from the lock file for both engines, with Rolldown 1.5.1 in place of
   1.2.15: the seven JavaScript chunks, the application's stylesheet and the entry page change; the two vendor
   stylesheets and the notices file are byte for byte the previous build, and the notices stay at 92 packages.
   The stylesheet differs in six generated animation names and in nothing else. A second build reproduces the
   files byte for byte. In a Chromium browser the rebuilt and the previous bundle give the same page at every
   step - the same text, elements, class names, computed styles and node positions: the home page and its
   session, a graph imported and drawn, the raw JSON view expanded, a node selected and described, the help
   panel with a rendered page, the node list and a graph instance. No behaviour change. **Upgrade note:** none;
   an installation that copies the bundle's files out of the jar copies the new file names.

3. **A regular Redis that fails over by a role swap is followed - the shared connection resets on a
   `READONLY` reply and sends the refused command once more.** A regular Redis with replicas fails over by
   promoting a replica, and a managed service then moves its primary endpoint. Where the old primary stays up
   as a replica and the connection to it stays open - a planned failover - every write on that connection was
   refused with `READONLY You can't write against a read only replica`, for as long as the application ran:
   nothing times out, so the reset after a command timeout never applied. Found by a live probe on a primary
   with a replica behind a relay that plays the endpoint: 30 of 30 writes refused over 15 seconds, and a
   suspended workflow could not resume. `redis-connection` now resets the connection on that reply, and the
   blocking command interface sends the refused command once more on a new connection, which the endpoint
   leads to the new primary. The server refused the command before running it, so it is never applied twice.
   A connection younger than one second is kept, so a server that stays read-only costs one reconnect a
   second and not one per command. A refused pipelined command resets the connection and its caller sees the
   refusal. `RedisFailure` classifies the refusal as 503 `Redis unavailable - READONLY ...`, so the cache
   answers a `PUT` and an `MPUT` that way until the endpoint has moved. The rule is in the module that the
   cache, sync-over-async and the deployment store connect through, and the graph state store with them once
   it connects there. With it, the same
   probe: 30 of 30 writes accepted, the first after 20 ms, one reset, and the key written before the failover
   read back. A failover that drops the connection was followed before and is unchanged (no reset, no failed
   command). `ReadOnlyFailoverTest` pins the rule on two embedded servers, and three of its four tests fail
   with the rule off; `RedisCacheTest` pins the 503. **Upgrade note - READ:** a write that a read-only
   replica refuses replies 503 where it replied 500 with the server's text, and is sent again once: an
   application that pointed a writing client at a replica on purpose gets the 503 and one reconnect a second.
4. **A script that a read-only replica refuses is followed on a server older than Redis 7 too.** The
   `READONLY` rule of item 3 read the refusal from the start of the server's reply. A server from Redis 7 on
   answers a script that way. An older one refuses the script at its first write and wraps the refusal in the
   script's error - `ERR Error running script (...): ... -READONLY You can't write against a read only
   replica.` - so on such a server a script was not followed across a role swap: the connection was not
   reset, and the script was refused for as long as no plain write on that connection reset it. The scripts
   on the shared connection are the cache's `LIST_PUSH`, the append of sync-over-async, the commit and the
   removal of the deployment store, and the state store's consume-once fallback. `RedisFailure` now reads the
   refusal in both forms: the connection is reset and the script is sent once more - it was refused at its
   first write, so it wrote nothing - and until the endpoint has moved the reply is 503 `Redis unavailable -
   READONLY You can't write against a read only replica.`, the text of a refused plain command. Found while
   the Rust twin of item 3 was built, by asking a Redis 6.2.11 and a Redis 7.4.12 what a read-only replica
   answers to a script. `ReadOnlyFailoverTest` pins the rule for a script on the embedded server, which is
   6.2, and `RedisCacheTest` pins the 503 of a list push; both fail with the wrapped form not read.
   **Upgrade note:** none beyond item 3's. On a server from Redis 7 on nothing changes.

5. **The Inbox page counts what is unread the same after a reload, on every view.** The page of `Added` item 10
   counted the unread messages among the rows it held, and a view reads the list it shows and no more: after a
   reload on a question's page the count was empty until the inbox or the history had been opened, and on the
   inbox it left out the notifications. A device that was here before now reads the Inbox Dashboard API's
   replay, `GET /api/inbox/messages?since=<baseline>`, once the stream is ready, a page at a time to its end,
   so the count is over what the inbox holds after the device's baseline. A first visit reads no replay, nor
   does a reload after which nothing changed, and a replay that fails is read again when the stream is ready
   the next time. A view still shows no row below what its own list has read. Found in a browser on the page
   served by an engine, with step 3 of RFC-0024's build. The bundle is rebuilt: the Inbox's chunk changed, and
   the entry and the Playground's chunk are the earlier ones under new names. The web application's suite is
   676 tests, of which 4 are new; five planted defects were each caught. **Declared:** a device reads at each
   load what changed since its baseline, which moves with *Mark everything as read* alone. **Upgrade note:**
   none.

6. **A REST endpoint ends a request at its timeout.** The edge kept no timer for a request. A housekeeper
   looked at every open request once in ten seconds and ended those that were past their timeout, so the 408
   of an endpoint with `timeout: 1s` came between 1.1 and 11.1 seconds after the request, and a function that
   took longer than the timeout was answered with its 200 whenever it replied before the housekeeper's next
   round: behind `timeout: 1s`, 13 of 16 calls to a function of three seconds and 3 of 16 to one of nine,
   measured on a running engine. It was a limitation of the design, and the Rust engine and the two language
   packs do not have it. Each request now has a timer of its own and is ended with the 408 one tenth of a
   second after its timeout. That tenth is the grace the housekeeper had: a request is never ended early, and
   a deadline of the same length inside the request - a flow takes the endpoint's timeout as its own -
   answers first, in its own words. A stream's timeout is an idle allowance as before: a segment moves the
   deadline, and the 408 is sent in-band. The housekeeper is gone, and with it the start-up line
   `AsyncHttpContext housekeeper started`. In every release up to 4.12.33. `RestTimeoutTest` holds the
   timing over HTTP: five requests sent 400 ms apart to an endpoint of one second are each answered 408 about
   a second later, where the earlier code answered 200 after three. `AsyncContextDeadlineTest` holds the
   deadline of a request context - a touch and a changed timeout move it, the close stops it - and the test
   of a stalled stream now expects the 408 within five seconds, where the earlier code took six in the run.
   **Upgrade note - READ:** a request that took longer than its endpoint's `timeout` and was answered all
   the same is now answered with a 408. Where that happens the `timeout` was shorter than the work behind
   the endpoint: set it to what the function or the flow needs.

### Security

1. **Netty 4.2.22.Final and ClassGraph 4.8.201, for the field's Snyk gate on 4.12.33.** Snyk reported two high
   findings and the field's pipeline stopped on them: `io.netty:netty-codec-http3` 4.2.21.Final (CVE-2026-147430,
   an interpretation conflict) and `io.github.classgraph:classgraph` 4.8.200 (CVE-2026-145564, improper handling
   of highly compressed data). Both versions are ones this project sets. `netty.version` is now `4.2.22.Final` in
   the 44 poms that set it, the lab's two and the starter templates among them, and `platform-core` declares
   ClassGraph 4.8.201. ClassGraph stays on the 4.8 line: its 6.x releases are compiled for Java 25, and the build
   targets Java 21. `netty-codec-http3` reaches an application through `platform-core`, where Reactor Netty's
   HTTP client and Vert.x core both declare it. `dependency:tree -Dverbose` over the reactor, the lab,
   `pg-example` and `api-playground` shows Netty 4.2.22.Final and ClassGraph 4.8.201 alone.
   **The starter templates' Gradle builds pin Netty too.** A template's `build.gradle` does not apply Spring
   Boot's dependency management, and no Mercury module declares a Netty artifact, so Gradle took Netty's version
   from the libraries that do: Vert.x 5.2.3 and Reactor Netty 1.4.0 declare 4.2.20.Final, whatever `netty.version`
   said in the `pom.xml` beside it. Each `build.gradle` now imports `io.netty:netty-bom:4.2.22.Final` as a
   platform. Built with Gradle 9.9.4, a template without the line resolves every Netty artifact at 4.2.20.Final;
   with it every one is at 4.2.22.Final, and the packaged application holds no other Netty version.
   **Upgrade note:** an application whose parent is `spring-boot-starter-parent` sets `netty.version` to
   `4.2.22.Final` in its own pom, as the starter templates do: Spring Boot 4.2.0 manages 4.2.20.Final, and the
   parent's version takes precedence over the versions Mercury's modules resolve. An application built with
   Gradle that does not apply Spring Boot's dependency management adds
   `implementation platform('io.netty:netty-bom:4.2.22.Final')`, as the templates' `build.gradle` does. ClassGraph
   needs no action: it arrives with `platform-core` at the version that module declares.
2. **The log-masking policy test stores its sample address under no `user` key; no behaviour change.** The
   field's Snyk Code scan reported `LogMaskingPolicyTest` under "Use of Hardcoded Credentials" (CWE-798), on the
   constant that holds the test's sample e-mail address. The test wrote that address into a trace annotation and
   into structured messages under the key `user`; the key is now `contact`. The sample rules mask by the value's
   pattern and not by its key, so the test asserts what it asserted, and nothing in the shipped module changed.
3. **A draft's OpenAPI document is saved under a file name that follows the rule for a graph id.** For a
   session's draft, `GET /api/openapi/session/{sessionId}` wrote the root node's `name` into the
   `Content-Disposition` header as it was typed, and the Playground's Schema panel saved the document under
   whatever the header held up to a `"` or `;`. A member of a session could therefore choose the name and the
   extension of the file that another member saved: a draft named `notes.html";` was offered as `notes.html`.
   The engine now writes the name by the rule for a graph id - letters, digits, `-` and `_` are kept and every
   other run of characters becomes one hyphen - and the panel applies the same rule to the header's name and
   writes the `.yaml` extension itself. A deployed graph's document is unchanged: its id already follows the
   rule. This is a dev-mode route, and it came out of a review of a static-analysis finding on the panel's
   download (CWE-79), which is not exploitable as reported: the document's text goes into a file and is never
   read as HTML. **Upgrade note:** a draft whose name holds a space or another character outside the rule
   is saved under a different file name than before - `My Draft` as `My-Draft.yaml` - and the document's
   title keeps the name as it was typed.
4. **The log-masking design spec names its database URL examples; no behaviour change.** The field's gate
   reported three credential findings in `draft-design-specs/log-credentials-and-pii-masking.md`, in the table
   that shows a URL before and after `Utility.maskUrl`: on the rows for a `mongodb+srv:` and a
   `jdbc:postgresql:` URL. No credential was in the file - the password in each example was the word `secret` -
   but the scanner's rules match the form, a database URL that holds a user id and a password, and one of them
   reads on across a line break, which is how one row was reported twice. The two rows, and the `redis:` row of
   the same form, are now one row that names the schemes. The literal forms stay where the rule is tested, in
   the shared vector file `mask-url-vectors.json`, which is unchanged. Nothing in a shipped module changed.
5. **Spring Boot 4.2.1 with the libraries the poms pin beside it, and `zstd-jni` 1.6.0-2 for four advisories.** A
   dependency round for security fixes. The parent of every pom that has one moves from Spring Boot 4.2.0 to 4.2.1
   (48, the lab's two, `api-playground` and `pg-example` among them), and the starter templates' Gradle builds
   apply the Spring Boot plugin 4.2.1. Boot 4.2.1 brings Spring Framework 7.1.1. The versions the poms set
   themselves move with it, each at or above what Boot 4.2.1 manages: `tomcat.version` 11.0.29 → 11.0.30 (31
   poms), `jackson-bom.version` 3.3.0 → 3.3.1 and `jackson-2-bom.version` 2.23.0 → 2.23.1 (45), and the Reactor
   BOM a pom imports itself 2026.0.0 → 2026.0.1 (35; Reactor Core 3.9.1 and Reactor Netty 1.4.1). `platform-core`
   declares Vert.x 5.2.5 (from 5.2.3), and `minimalist-kafka` declares Guava 33.8.0-jre (from 33.7.2-jre), whose
   `failureaccess` is still 1.0.3.
   **`tomcat.version` and `netty.version` stay in the poms, although Boot 4.2.1 manages the same versions,**
   11.0.30 and 4.2.22.Final. Fixes for these two libraries come often and a Spring Boot release does not always
   carry the newest one, so the property stays as the place where the next fix goes.
   **`zstd-jni` is 1.6.0-2 in the Kafka modules.** CVE-2026-150713 to CVE-2026-150716 are races on a shared
   compression context or buffer in the library's native code, fixed in 1.6.0-2. `kafka-clients` 4.4.0, the newest
   release and the one Boot manages, declares 1.5.7-17. `minimalist-kafka`, `kafka-connector` and
   `kafka-standalone` declare 1.6.0-2 themselves, in runtime scope, and the version Kafka declares is excluded on
   the six declarations of `kafka-clients` and of the embedded broker: the direct pin that 4.12.31 retired is back
   for a newer finding. The codec is pinned, where lz4 and snappy are excluded, because a fixed version exists: an
   application that produces or consumes zstd-compressed records needs no change. The Kafka 4.4.0 client wrote 300
   records with `compression.type=zstd` and read them back intact on 1.5.7-17, on 1.6.0-2 and on 1.6.0-3; without
   the codec on the class path its producer is not constructed.
   Every module of the reactor, the lab, `api-playground` and `pg-example` builds and passes its tests, and
   `dependency:tree -Dverbose` over them shows one version of each: Tomcat 11.0.30, Jackson 3.3.1 and 2.23.1,
   Reactor Core 3.9.1, Reactor Netty 1.4.1, Netty 4.2.22.Final, Vert.x 5.2.5, Guava 33.8.0-jre, commons-codec
   1.23.0, kafka-clients 4.4.0 and `zstd-jni` 1.6.0-2, and 1.5.7-17 nowhere.
   **Upgrade note:** an application whose parent is `spring-boot-starter-parent` moves it to 4.2.1 and sets
   `jackson-bom.version` to `3.3.1`, `jackson-2-bom.version` to `2.23.1` and `tomcat.version` to `11.0.30` where
   it set them before; one that imports the Reactor BOM itself moves it to 2026.0.1. `zstd-jni` needs no action
   for an application that takes the Kafka client from `minimalist-kafka` or `kafka-connector`. READ: an
   application that also declares `kafka-clients` itself excludes `zstd-jni` there or declares 1.6.0-2, since its
   own declaration can bring the 1.5.7-17 that Kafka declares. Spring Boot 4.2.1 is a patch release of Spring
   Boot: nothing changes in Mercury's API or behaviour.

6. **The MongoDB Java driver is 5.17.0, for four advisories.** `mongodb.version` moves from 5.14.0 to 5.17.0 in the
   two poms that set it, `helpers/mongodb-standalone` and `examples/scheduler-example`. The item above left it
   where it was, since it compared each version with what Spring Boot manages, and the property was ahead of
   Boot's. A vulnerability database lists CVE-2026-129931 (database or proxy credentials in the text of the
   driver's errors), CVE-2026-129932 (the host check of a DNS seed list) and CVE-2026-129933 (the SASL PLAIN
   message) for every release before 5.15.0, and the driver's release notes for 5.16.0 name CVE-2026-141347, a
   class named by a stored document and loaded when a POJO is decoded. 5.17.0 is the newest release. The
   property also sets the version of the driver's core, `bson` and `bson-record-codec`, which Spring Boot 4.2.1
   manages at 5.13.0: `dependency:tree -Dverbose` shows 5.17.0 for the four artifacts in both modules and no
   version that lost a conflict. Both modules pass their tests on it against the embedded server,
   `mongo-java-server` 1.47.0, which is its newest release: 5 tests in the helper and 15 in the example. No
   Mercury library depends on the driver.
   **Upgrade note:** none for an application that uses Mercury's libraries. READ: an application that keeps its
   scheduler state in MongoDB as the scheduler example does sets `mongodb.version` to `5.17.0` in its own pom,
   since Spring Boot 4.2.1 manages 5.13.0.

### Documentation

1. **The ADR ledger lists only the decisions in force; superseded entries move to `docs/arch-decisions/ARCHIVE.md`.**
   ADR-0030, ADR-0025 and ADR-0024, each superseded by a later ADR, moved from `ADR.md` to a new `ARCHIVE.md`
   beside it, whole. The ledger now holds 38 entries, all in force. The links between the two files are repaired
   in both directions: each moved entry's `Superseded by` link points into the ledger, and the `Supersedes:`
   links of ADR-0041, ADR-0037 and ADR-0034 point into the archive. ADR-0027, ADR-0011 and ADR-0010 stay: each
   is accepted, and a later ADR only amends or extends it. This is the ledger rule of agent-memory v4.43.0, which
   that upgrade left open here. **The AI contract snapshot carries the archive.** The ledger is packaged into the
   snapshot, whose build fails on a relative link to a page it does not carry, so `ARCHIVE.md` is added in the
   three places that enumerate the snapshot's files outside `docs/guides/**`: the `ai-contract-provider` pom
   include set, `skill/files.list` and `SkillSnapshotTest`'s fixed extras. It is also in the site navigation and
   in `llms.txt`. The snapshot holds one more file. No decision text changed, and no behaviour changed.
2. **The guides describe hot deployment with a deployment store - the fourth work package of RFC-0021; no
   behaviour change.** The AI agent guide gains *Hot deployment without a shared volume — the deployment
   store*: the folder and the store side by side, the order of a change (committed to the store, then served),
   how an instance follows the store, the sync entry and the list it enforces, what happens when Redis is not
   there, the health function, and the move from the folder to a store. It ends with the six design rules that
   are declared rather than enforced: an instance that missed a `delete`, a lost store, the window after a
   deploy, what this Redis must be, a change published as a connection broke, and the earlier rules for a
   suspended run and an asynchronous extension. The guide's hot deployment section says what the three entries
   answer with the switch off (404) and with hot deployment off for the run (503 with the reason). The actuator
   guide gains `graph.deployment.health` as a check that reports from state it already holds, with each of its
   answers and the reason it is named among the optional dependencies. The configuration reference, the
   first-graph tutorial and the extension's README point to the two sections. Ten claims are registered, each
   pinned by its test: the one switch; the three entries' 503 with one reason; the commit before the set is
   served; a store that cannot be reached; a reconcile that never removes; a sync; an event confirmed against
   the store; the 503 until the store is read; one owner of a graph id on every instance; and the health
   function. For the second of them `HotDeploymentConfigTest` now asserts the deploy and the list beside the
   undeploy.
3. **The live drive of the deployment store on the Java engine is on record - the Java rows of RFC-0021's
   sixth work package; no behaviour change.** `docs/test-reports/hot-deploy-store-live-drive.md`: the released
   4.12.33 on a shared folder as the control, then two and three instances with folders of their own on a
   standalone Redis 7.4 and on a Redis Cluster of three masters. Every scenario held in 38 steps: a store
   seeded from a folder; the window after a deploy, 10 to 13 ms on one machine, where the control's instance
   was right at its next request; an instance started with an empty folder, its sets loaded before its HTTP
   server opened; a delete missed across a cut link and a sync; Redis stopped, replaced by an empty one, and
   absent at a start; and on the Cluster the two instances subscribed on masters that do not hold the keys,
   every event reaching them. Two of the drive's own checks were wrong and are reported as such. One follow-up
   is declared and not changed: the instance's own ownership refusal names its working folder where the
   store's names the store. Not on record yet: both engines on one store, which follows the Rust twin.
4. **The live drive's row with both engines on one store is on record - RFC-0021's sixth work package is
   complete; no behaviour change.** The section *Both engines on one store* of
   `docs/test-reports/hot-deploy-store-live-drive.md`: one Java instance and one Rust instance, built from the
   two repositories' `main`, a folder each, on one standalone Redis 7.4, with a Rust instance on another
   namespace as the control. Twenty-five steps: each engine served, replaced and removed what the other
   deployed, 1 to 24 ms after the answer; each started from an empty folder with the sets the other had
   committed; the two pack entries produced the same bytes; a record, an announcement, an ownership refusal and
   the health function's report of a difference read the same from both; with Redis stopped both kept serving
   and answered 503 with the address and their client's cause. The follow-up of the Java rows is closed by the
   one wording of an ownership refusal. Six of the drive's own checks were wrong and are reported as such. One
   follow-up is declared and not changed: a record removed in the store by hand leaves the set's package and
   its ownership entries there, and a sync does not clear them. The report's title no longer names one engine.
5. **RFC-0021 promoted to ADR-0042 - hot deployment without a shared volume.** The ledger's entry records the
   decision after the build in both engines and the live drive: with `graph.hot.store=redis` and the
   `minigraph-deploy-redis` extension the hot-deployed graph sets are held in a deployment store in Redis; a
   change is committed there with its announcement before it is served; every instance confirms an announcement
   against the store, reconciles at its start and at every subscription, and never removes a set by itself; a
   sync makes every instance equal to the store; a store that cannot be reached refuses the call with 503 and
   the reason while the instances keep serving; and one switch governs deploy and undeploy. ADR-0038 is marked
   amended - its folder mode stays in force - and ADR-0011 is marked with its one exception, 503 for an unknown
   graph id on an instance that has not yet read its store. The register entry is marked promoted and gains the
   record of the build and the drive. The entry declares what is no part of the decision: what the drive did
   not cover, and a record removed in the store by hand. The live drive's report is packaged with the AI
   contract snapshot, since the ledger links to it. **Upgrade note:** none - a ledger entry; the upgrade notes
   of the behaviour are those of Changed 1 and 2 above.
6. **The guides recommend the deployment store for production and the folder for local development and tests.**
   The folder mode, the default, needs one engine and one folder and nothing else. The deployment store follows
   the cloud-native principle that a pod's local storage is ephemeral: an instance's folder is a working copy
   that it may lose, and the installation needs no network file system and no shared persistent volume. The
   recommendation is in the AI agent guide's sections on hot deployment and on the deployment store, with a row
   in the comparison of the two modes; in the configuration reference under `graph.hot.store` and
   `location.graph.deploy`; in the first-graph guide; in the extension's README and the extensions' index; and
   in the starter scripts' README. The default stays `folder`, and no behaviour changes.
 7. **One Test Reports page in place of the reports' navigation entries.** The left panel of the site's
    Reference tab listed the test reports one by one, nineteen entries, and grew with every drive. It now has
    one entry, Test Reports: a page that lists the 21 reports in five groups - interoperability between the
    runtimes, hot deployment of graph sets, AI agents, observability and the application log, codecs and
    parsers - each under a heading of its own with its date, what it covers and a link, so the page's table of
    contents is the list of reports. Two reports that the navigation never listed are on it. A report's own
    page keeps the Reference tab and the left panel, with Test Reports highlighted and a link back to the
    list, through a build hook (`scripts/site_navigation.py`) and one rule in the site's stylesheet.
    `scripts/check-doc-canon.py` fails when a report has no entry on the page, and the documentation
    conventions say where a new report is listed. No report's address changes.
 8. **The Inbox dashboard's two contracts are published - the fifth step of RFC-0022's build; no behaviour
    change.** The Inbox dashboard is the first gateway of the ask-a-person protocol: an application of the
    language packs (`extensions/inbox-dashboard`, Python and Node.js, on their `main` and not released) that
    keeps every question, answer and notification, sends a signed-in person's answer to the question's resume
    link and keeps the comments. RFC-0022 stays open. Two pages are new under *Operate & integrate*:
    - *Inbox Dashboard API* (`inbox-dashboard-api.md`): the eight calls under `/api/inbox/`, the row they
      carry, the list and its cursor, the replay of every change after a cursor, the stream of changes with
      its `ready` event, how an answer is sent and what its outcome says, comments and follow-up, the
      transcripts, and `inbox.identity`, the function an installation replaces to integrate its identity
      provider. It is what the field builds on for a dashboard of its own, since no UI module is published as
      a template.
    - *Inbox Store Contract* (`inbox-store-contract.md`): the two tables and the reference schema for
      PostgreSQL as shipped, a question's states and the write that makes each move, the change sequence with
      the lock and the snapshot that keep a reader from missing a change, the operations a store answers, the
      purge and the roles, and what an implementation on another database keeps.

    The examples on the API page are the output of the Python pack's functions for cases of the packs' shared
    vector file, and the schema on the store page is the shipped file's statements, compared by a script. The
    design spec states section 12 as it was built and gains the build notes of step 5. The draft guide *Ask a
    Person on a Topic* says what is built now. Both pages are in the site's navigation, in `llms.txt` and in
    the AI contract's inventory (`skill/files.list`). The register's entry of RFC-0022 gains a paragraph on
    the state of the build and no longer says that nothing is built, and the two READMEs of the Playground
    example say that the Rust port's example ships the three graphs of RFC-0022 unchanged.
 9. **The live drive of the ask-a-person protocol is on record - step 7 of RFC-0022's build; no behaviour change.**
    `docs/test-reports/ask-person-protocol-live-drive.md`: both engines, each as its Playground example with its
    Simple inbox, and the Inbox dashboard of both language packs, on one broker, a Redis and a PostgreSQL, with
    the controls first - the engine without its producer (503) and without its signing text (500). In each of
    the four combinations, nine steps and 131 checks: a question answered through the file's command and
    through the dashboard's API; two replies at the same moment, of which one stands and the other is answered
    409; a choice that is no option (400), a changed token (401) and an answer of kind `ai` for a question
    screened `human` (403); a reply after the token's expiry, answered 410 while the run waits and 409 once
    nothing waits, with both gateways marking the question expired; each gateway stopped across a question and
    its answer, and caught up about five seconds after its start; a scripted agent and a person who hand a
    question over in its file with `@human` and `@ai`; and an ask node under a `for_each` and in a subgraph
    iteration, each answered 400 with nothing published. No log held a token, a person's id, an answer's text
    or a comment's text. With the topics created before the applications, the first question reached both
    gateways within 69 ms. Two checks that failed were the drive's own and are reported. A second part drove
    the example's two assistants on a model through each pack's LLM helper, four steps and 75 checks in each
    combination: `order-assistant-next` asks a supervisor for the refund that its model proposes, one yes/no
    item screened `human`, and a Yes runs the call while a No refuses it; `plan-assistant-next` asks its owner
    to pick one of the plans that its model drafted, one choice item screened `both`, and the chosen option is
    the call's result; with the helper stopped an assistant answers 500 and publishes nothing. Not driven: the
    dashboard's `oauth2` sign-in, more than one instance of a piece, an assistant's question that expires. The
    report has an entry on the Test Reports page, the register's entry of RFC-0022 a paragraph on the drive,
    and the design spec the build notes of the step. RFC-0022 stays open until it is decided.
10. **RFC-0022 promoted to ADR-0043 - ask a person, the protocol; ADR-0039 is superseded and moves to the
    archive; no behaviour change.** The ledger's entry records the decision after the build in both engines and
    both language packs and the live drive: a graph that waits for a person publishes one question in the
    format `ask-person/1` to a Kafka topic with a signed resume link and suspends; the engine owns the wait
    through the three functions of the opt-in `ask-person` extension, verifies a reply on the graph's own
    endpoint, accepts the first and publishes the answer; a gateway is a trusted application that reads both
    topics, delivers a question and sends the reply; the Inbox dashboard of the language packs keeps the
    record, and the Simple inbox of the engines writes each question as a file of commands; one question for
    each suspension is enforced; and the language packs know nothing of suspend and resume. ADR-0039 is marked
    superseded and moves, whole, to `docs/arch-decisions/ARCHIVE.md`. Its guide, *Ask a Person*, says so and
    stays, since its extensions stay in the language packs until they are retired. The register entry is
    marked promoted. The guide *Ask a Person on a Topic* is no longer a draft, and the two contract pages, the
    configuration reference, the reserved names, the AI index, the modules' READMEs, two module descriptions
    and the comments of the Playground example's configuration name the decision in place of an open
    proposal; the extensions' index gains a section for `ask-person`. The entry declares what is no part of
    the decision: what the drive did not cover, and what is not built - the Inbox page (RFC-0024), the
    `comment` type and the retirement of ADR-0039's extensions. The live drive's report is packaged with the
    AI contract snapshot, since the ledger links to it. **Upgrade note:** none - a ledger entry and the pages
    that name it. An installation that runs ADR-0039's flow keeps running, and the change that retires its
    extensions will carry the upgrade note.
11. **The Inbox dashboard's two contracts are at schema version 2: the dashboard publishes its comments and keeps those
    of every gateway - its half of step 8 of ADR-0043's build; no behaviour change here.** The Inbox dashboard of the
    language packs (`extensions/inbox-dashboard`, Python and Node.js, not released; mercury-python #125 and
    mercury-nodejs #179) takes the protocol's `comment` type, whose contract and Simple inbox half are item 9 of
    *Added*. A comment that a person writes in the dashboard is published to the notify topic and then kept. A comment
    of another gateway - a hand-over that an agent wrote into a file of the Simple inbox - is kept once under its
    message id, with who wrote it, of which kind and through which gateway. A question is assigned to whoever its latest
    comment with a `refer_to` names, in every order of arrival. The two pages say so:
    - *Inbox Store Contract*: the four new columns of a comment and the unique index on its message id, the
      schema as shipped at version 2, how a database of version 1 is brought up and in which order an
      installation upgrades, the write of a comment and why it runs under the lock, the purge's third
      statement for a comment whose question the inbox does not hold, and the writer's right to read the
      schema's version.
    - *Inbox Dashboard API*: a comment's fields, the comment call step by step with its two 503s, follow-up
      and `assigned_to`, the key `inbox.comment.topic`, and the dashboard's right to write to the notify
      topic.

    The schema and the purge on the store page are the shipped files' statements, compared by a script. The
    design spec states sections 12.2 to 12.4 as built, the defaults set in the build (section 19), the
    declared limits of a comment in the dashboard (section 22) and the build notes of the second change with
    its runs: on a live PostgreSQL, and each pack's dashboard beside the Java engine's Playground example and
    its Simple inbox, the two gateways exchanging comments. The guide *Ask a Person on a Topic* and the Simple
    inbox's README no longer say that the dashboard's half is not built. **Upgrade note:** none in this
    repository. The packs carry theirs: apply the schema file, then replace the instances.

---
## Version 4.12.33, 12/10/2026

Three themes. **Credentials and personal data in the application log (ADR-0040, raised as RFC-0019):** the engine
masks what its own lines write, as a best effort, by one set of rules that the Rust engine and the two language packs
share. The trace path of an inbound request holds no query string (Security 1); a URL written to a log line or a
trace annotation passes through `Utility.maskUrl` (Added 1, Security 2); the API fetcher's header logs mask four
credential headers (Security 3); a refusal names the key and not the value, and four lines write no payload
(Security 4 and 5); the trace record is written whatever the log level says (Changed 1); `extensions/log-masking` is
an elective filter for an installation's own lines (Added 2); and the observability guide says what the log holds,
what the engine masks and what it leaves as it is (Documentation 1 and 3). The register's entry for RFC-0019 holds
the maintainer's rulings of its second round (#712) and is marked promoted. **Bulk work and the event loop
(ADR-0041):** a route that receives events faster than it dispatches them no longer holds the event loop that the
routes registered at start-up share (Fixed 4, Documentation 4); `simple.kafka.notification` answers on delivery and
holds no worker for a broker's acknowledgement (Changed 2, Added 3, Fixed 5); and the `minimalist-kafka` guide says
how a bulk sender is paced and how the producer is tuned (Documentation 5). **The HTTP client's trace:** the answer
of `async.http.request` carries the client's annotations and its span (Fixed 1), its `exec_time` is the time of the
HTTP exchange (Fixed 2), and it leaves inside a live invocation observer's hop with the request's tags (Fixed 6).
Also: ask a person is ADR-0039 (Documentation 2), the transcript audit schema page says what the store holds for a
single call (Documentation 6), and a local SonarQube and IDE round on this release's code is closed (Fixed 3). In
lock-step with Rust 4.12.33, which carries the twins of the log rules (Added 1 and 2, Changed 1, Security 1 to 5,
Documentation 1), of the HTTP client's annotations and `exec_time` (Fixed 1 and 2), of the answer on delivery
(Changed 2) and of the guide's two sections (Documentation 5); the mailbox (Fixed 4), the live invocation observers
(Added 3, Fixed 6) and the SonarQube round have no counterpart there. The Python and Node.js language packs release
4.12.33 too, from 4.12.31, with their half of ADR-0040.

**Upgrade notes - ACTION:** an Event-over-HTTP target, or a `server.url`, that holds a user id and a password is
refused where its call was delivered without them: take them out of the URL, and send an access token or an API key
in the entry's `headers` or in `server.header[]` (Security 4). **READ:** a trace path holds no query string, and a
URL in a line or an annotation holds neither a query string nor a user id, so a dashboard query, an alert or a test
that matched one is to be read again (Security 1 and 2), as is a log search that matched the reason of
`Graph traversal aborted:` (Security 5); a graph that read the value of a `Cookie`, `Set-Cookie` or
`Proxy-Authorization` header from the fetcher's header logs gets `***` (Security 3); an installation that kept the
trace record out of its log by a level for the logger gets the record again (Changed 1); code that calls
`SimpleKafkaNotification.handleEvent` itself passes an `EventEnvelope` and receives no `Mono`, a sender that relied
on five records in flight bounds its own requests, and a subclass of an event interceptor is an event interceptor
(Changed 2); the record of `async.http.request` gains `annotations.destination` and `span_id`, its `exec_time` is
the duration of the upstream call, and its answer holds the request's tags (Fixed 1, 2 and 6);
`elastic.queue.dispatch.mailbox.size` sets a warning level and not a capacity, and a log search for
`dispatch mailbox full` is changed to `dispatch mailbox holds` (Fixed 4); `-Djava.io.tmpdir` never moved the
elastic queue's spill directory, which `transient.data.store` sets (Documentation 5). Each entry carries its own
note.

### Added

1. **`Utility.maskUrl` prepares a URL for a log line or a trace annotation (RFC-0019, the first step of its
   build).** A user id and password are written as `***` (`https://***@host/path`), and the query string and a
   fragment are left out. The function works on the text and not through a URI parser, so a `redis://`,
   `mongodb://` or `jdbc:` URL is read as an `https://` one is, and it is public, for the application that writes a
   connection URL in a line of its own. It is a best effort for the shapes the rule recognises: a path is written
   as it is, a password with an unencoded `/`, `?` or `#` ends the authority early, as RFC 3986 reads it, and a
   text without `://` has no authority for the rule, and a text that holds a list of URLs is split by its caller.
   `mask-url-vectors.json` holds the rule and those limits in 36 vectors, byte for byte the same in the Rust engine.
   The engine's own lines pass through the function (Security 2). **Upgrade note:** none.
2. **`extensions/log-masking`, an elective filter for the application log (RFC-0019).** A log4j2 rewrite policy,
   `LogMasking`, applies the rules of an installation's `log-masking.yaml` to a line before an appender writes it:
   to a line's message, to each text value of a structured message - the trace record among them, which keeps its
   shape and its keys - and to the text of an attached exception and of its causes. A rule is a name, a regular
   expression and a replacement (`***` by default), and it replaces what its pattern matches or, with a capture
   group, its first group only, so `password=sample-word` is written `password=***`. A text longer than
   `masking.max.length` (8192 characters by default) is cut at that length and marked. An installation adds the
   dependency, the rule file, and the step in its copy of the log4j2 file; the module ships a sample rule file and
   the three log4j2 files with the step in place, in its `log-masking/` folder. A rule file that is not there, or a
   pattern that does not compile, stops the start and names the key at fault. It is a best effort that an
   installation extends or replaces, and not a detector of credentials or of personal data: it masks what its rules
   match and does not reach the `context` block of the JSON formats, the frames of a stack trace, or a line that
   does not pass through the logger. `log-masking-vectors.json` holds the rules in 27 texts, 6 structured messages
   and 15 refused rule files, byte for byte the same in the Rust engine's crate `mercury-log-masking`. See
   [Log Masking](docs/guides/log-masking.md). **Upgrade note:** none - nothing is masked until an installation
   adopts the module.
3. **`InvocationObservers.current()` is the scope of the function that runs on the calling thread.** A function that
   answers its caller itself (an event interceptor) has no answer sent by its worker, so a live invocation observer -
   an APM agent's SDK - saw that answer leave outside the function's hop. Such a function now reads its scope, sends
   its answer inside it with `InvocationObservers.reply`, or detaches it and resumes it for an answer that it sends
   later, as the worker does for a function that returns a `Mono`. `simple.kafka.notification` uses it for its answer
   on delivery (Changed 2). The value is null when the function is not observed. **Upgrade note:** none.

### Changed

1. **The trace record is written whatever the log level says (RFC-0019).** `distributed.tracing` writes one record
   to the log for each function of a traced request. It asked the log level first: a root level of `WARN` kept the
   record only because the three shipped log4j2 files named its logger at `INFO`, and an installation's own file
   could turn it off. The record is now handed to its logger past the level check, so `LOG_LEVEL`, and a level set
   for the logger `org.platformlambda.core.services.Telemetry`, no longer decide whether it is written. The
   `tracing` flag of a REST entry decides whether a request is traced. The record is the line it was - the same
   logger, the level `INFO`, the same source, a structured object in the `json` and `compact` formats - and it
   still passes through the logger's appenders, so a filter or a rewrite step on an appender sees it. What can
   still stop it is such a deliberate step, or a configuration without an appender, and not a level. The three
   shipped log4j2 files, and the copies in three examples, a helper and a test, no longer name that logger.
   **Upgrade note:** read - a log4j2 file of your own that names the logger keeps working, and that line has no
   effect; an installation that kept the record out of its log by a level for that logger gets the record again,
   and turns tracing off in the REST entry, or puts a filter on its appender, in its place.
2. **`simple.kafka.notification` no longer holds a worker for a broker's acknowledgement: it answers on delivery.**
   The function returned a `Mono` that completed on the acknowledgement, and for an event with a reply address the
   worker waited for it. Every task of a flow carries a reply address, so the function's five workers published five
   records for each round of acknowledgements, whatever the Kafka client could batch. A caller without a reply
   address was not affected. The function is now an event interceptor: it hands the record to the Kafka client, its
   worker takes the next event, and it answers a caller that gave a reply address itself, from the client's delivery
   callback. What that caller receives is not changed: an empty body with status 200 when the broker has acknowledged
   the record, or the failure with its status, which a flow's exception handler receives; the answer carries the
   function's annotations and its span, and the time until the delivery was known as the execution time. The records
   in flight are bounded by the Kafka client's buffer (`buffer.memory`, and `max.block.ms` for a worker that waits
   for room) and no longer by the number of workers. Measured on a development machine against one embedded broker,
   records of 1 KB, six partitions, `acks=all`, the client's default `linger.ms`, five workers, in records a second
   before and after: a burst of events that each carry a reply address, as a flow sends them, 727 and 61,209, with 5
   and 65 records in a request; a sender that keeps 64 requests in flight and waits for each answer, 728 and 12,835;
   one that keeps 500 in flight, 725 and 55,439. Every caller was answered. A record that the client refuses by
   throwing, an input error and a producer that is switched off are answered by the worker, as before. For an APM
   agent the hop ends when the function returns and the answer leaves inside the hop's continuation, as before (Added
   3). `@EventInterceptor` is now inherited, so a function that extends `SimpleKafkaNotification` for another cluster
   answers for itself too; `SecondaryKafkaNotification` does. `KafkaRequestPublisher.publish` gains an overload that
   takes a delivery callback; the one that returns a `Mono` stays. See *When the caller is answered* in the
   `minimalist-kafka` guide. **Upgrade note:** read - (1) a flow or a function that publishes through the route needs
   no change; code that calls `SimpleKafkaNotification.handleEvent` itself, a test for one, passes an `EventEnvelope`
   and receives no `Mono`. (2) The trace record of the function is written when the delivery is known, and its
   `exec_time` is the time until then, where it was the worker's time. (3) A sender that relied on five records in
   flight at a time is no longer paced by the workers: it bounds its own requests in flight, and the client's buffer
   bounds the rest. (4) A subclass of any event interceptor is an event interceptor: an application class that
   extends an interceptor and relied on the worker to send its return value as the answer declares a function of its
   own in place of the subclass.

### Fixed

1. **The answer of the HTTP client carries the client's annotations and its span.** `async.http.request` answers its
   caller after its worker has returned, so no worker stamped that answer as it stamps the answer that a function
   returns. Two things followed. The trace record of a request-response call to the client, which is written from the
   answer, held no `destination` annotation and no `span_id`; that record exists where an application has taken the
   client off `skip.rpc.tracing`, whose default lists it. And a function that received the client's answer through a
   reply route had no `parent_span_id` in its own record, so it stood beside the tree of its trace and not under the
   client's span. The client now applies the trace context that it captured on the worker thread to every answer it
   sends, for a response and for a failure. With the default configuration no record is added: a request-response
   call to the client still folds into the calling function's span. **Upgrade note:** read - where `skip.rpc.tracing`
   does not list `async.http.request`, the client's record gains `annotations.destination` and `span_id`; the record
   of a function that the client answers through a reply route gains `parent_span_id`.
2. **The `exec_time` of the HTTP client is the time of the HTTP exchange.** `async.http.request` answers after its
   worker has returned, so the time its worker measured was the time to start the exchange, a fraction of a
   millisecond. Against a peer that answers after 300 ms, a call with a reply route - a REST entry relayed to another
   host, an Event-over-HTTP call with a callback, a flow's task - recorded `exec_time=0.139`, and a request-response
   call recorded `0.0`, the value its answer's `getExecutionTime()` returned too. The client now measures from the
   request it received to the answer it has. The answer of a request-response call carries that time, so the caller's
   record and `getExecutionTime()` hold it. For any other call the client writes its trace record itself at that
   moment, in place of the record its worker wrote when it returned (`TraceInfo.deferRecord` and
   `WorkerHandler.recordDeferredTrace`, both reserved for system use). For a progressive stream the moment is the
   head of the stream; the stream's own length is on the records of its consumer. The record is otherwise what it
   was: one per span, the same fields, `status` 200 and `success` true for an execution that ran, whatever the peer
   answered. The worker still writes the record of a journaled route, as before. The number of concurrent calls is
   not changed: the client's worker still returns as soon as the exchange is started. **Upgrade note:** read - a
   dashboard or a report that reads `exec_time` of `async.http.request` sees the duration of the upstream call where
   it saw a fraction of a millisecond, and the record is written when the client has its answer, so it arrives later
   than it did.

3. **A local SonarQube and IDE inspection round on this release's code (2026-12-06): code smells closed; no behaviour
   change for the lines that the engine's loggers write.** In `extensions/log-masking` the rewrite policy no longer
   calls two methods that log4j2 deprecates. `Log4jLogEvent.Builder.setThrownProxy` does nothing since log4j2 2.25.0 -
   the engine builds on 2.26.1 - so its two calls are gone. The pattern of a message is read from the two kinds of
   message that the engine's JSON appenders read one from, a parameterized message and the event that log4j2 reuses,
   and no longer through `Message.getFormat()`, which log4j2 deprecates because its meaning differs between
   implementations; a message of another class whose own format is `{}` is masked as the text that an appender writes
   for it. In `MaskingRules` the constant of the `rules` key no longer differs from the field of that name by case
   alone. `WorkerHandler.recordDeferredTrace` reads the claim of a record as the claim it is and sends the record from
   a method of its own. In the test scope: a test that polls waits through `Utility.sleep`; helper parameters that
   always held one value are constants; the two tests of `LogMaskingStartupTest` for rules that could not be read are
   one parameterized test; `assertNull` and `assertFalse` stand where a comparison with null and a negation stood; and
   `LogMaskingPolicyTest` gains three tests of an event that is built by hand - the shape of a line in an application
   that runs without log4j2's thread locals, a web application for one - which the tests that log through a logger do
   not reach. The IDE's grammar check asked for "the best effort" in four comments: they keep "a best effort", which
   says something else, and a fifth comment keeps the configured value that it quotes. **Upgrade note:** none.
4. **A route that receives events faster than it can dispatch them no longer holds the event loop (ADR-0041).**
   Each route has a dispatch mailbox between the Vert.x event loop and the route's own dispatch thread. The mailbox
   was bounded at `elastic.queue.dispatch.mailbox.size` (1,024), and when it was full the event loop waited for
   room. The routes that an application registers at start-up are served by one event-loop thread, so the wait held
   all of them - the health endpoints and the inbox of every RPC reply among them. The sender is not on the loop
   and was not slowed, and the events queued on the loop in place of the mailbox. The mailbox now takes every event
   and the loop returns at once. Measured with 300,000 events of 2 KB sent fire-and-forget to a route of five
   workers: another route's slowest answer was 2,158 ms before the change and 21 ms after it, and a mailbox of
   4,096 did not help (2,445 ms). `elastic.queue.dispatch.mailbox.size` keeps its name and its default and is now
   the number of waiting events above which a route logs `<route> dispatch mailbox holds <n> events (warning level
   <size>)`, once a minute at most; the line `dispatch mailbox full ... applying back-pressure` is gone.
   `ServiceQueueTest.aRouteThatCannotDispatchDoesNotHoldTheEventLoop` holds the behaviour and failed before the
   change. **Upgrade note:** no action. An installation that set `elastic.queue.dispatch.mailbox.size` keeps
   running; the value now sets a warning level and not a capacity, so raising it changes when the warning is
   written and nothing else. The events that wait for a route are in memory until the route forwards or spills
   them, as they were before on the event loop's queue, and nothing in the engine slows a sender: a sender of bulk
   work asks for a reply (`po.request`, or a flow's task) and bounds its requests in flight. A log search or an
   alert on `dispatch mailbox full` is changed to `dispatch mailbox holds`.
5. **A failed delivery of a record that was published without a reply address is logged.**
   `simple.kafka.notification` logged a failed delivery where its `Mono` failed, and the worker subscribes to a
   function's `Mono` only for an event with a reply address. A record that was sent with `po.send` and failed - a
   record larger than the broker accepts, a broker that could not be reached within `delivery.timeout.ms` - therefore
   left no line, although the guide said that a failed delivery is logged. The publisher now writes `Failed to
   publish to topic <topic>: <reason>` in the Kafka client's delivery callback, once for each record, whoever the
   caller is. **Upgrade note:** none - a line appears where there was none.
6. **The answer of the HTTP client leaves inside a live invocation observer's hop, and it carries the request's
   tags.** `async.http.request` answers its caller after its worker has returned, from the thread that completes the
   HTTP exchange. A live invocation observer - an APM agent's SDK - has the client's hop open on the worker thread
   only, so the answer of a call with a reply route, such as a flow's task, left where the agent had no trace to link
   it to: the OneAgent extension removes its tag from an event that is sent there, and the caller's next step is then
   no part of the request's trace in the agent's view. The client now hands its hop over when the call starts
   (`InvocationObservers.current()`, Added 3) and resumes it for its answer, as a worker does for a function that
   returns a `Mono`: the hop ends when the client's worker returns, and the answer leaves inside the hop's
   continuation, on the thread that has the answer, with the failure of a failed call as the continuation's error. For
   a progressive stream the answer is the head of the stream, the first event that the client sends to its caller; the
   events after it are sent as before, outside the hop. A request that the client refuses before the exchange starts
   is answered on the worker thread inside the hop itself, as before, and its continuation is closed. A call without a
   reply route hands nothing over. The answer also carries the request's tags, as the answer of any other function
   does - a worker copies them, and the client's answer held none. So the answer of a client that is named in
   `invocation.observer.unlinked` keeps the caller's tag, and the negative control breaks one link, as it does for any
   other route. Mercury's own trace records are not changed. Tested with a recording observer and with the OneAgent
   extension's stand-in for the SDK, not against an agent. **Upgrade note:** read - the answer of `async.http.request`
   holds the request's tags (`EventEnvelope.getTags()`), where it held none; with a live observer, the step after a
   call to the client through a reply route is linked to the request's trace.

### Security

1. **The trace path of an inbound HTTP request holds no query string (RFC-0019).** The REST edge built the trace
   path from the method, the URI path and the query string as the caller sent it. Whatever a caller put into a
   query parameter - an API key, a token, a signed URL's signature, a name or an e-mail address as a search term -
   was therefore written as the `path` of every trace record of the request, travelled as `my_trace_path` to every
   function, stood in the `context` block of each line under the JSON log formats, left the process as the `path`
   span attribute when forwarding is on, and reached the `trace_path` column of the transcript audit store. The
   trace path is now the method and the URI path, `GET /api/profile/100`, which is also the text an operator
   searches by on a dashboard. A fragment is left out too, where a client sends one. The request is not changed:
   a function reads its query parameters as before. A path parameter is part of the path and is written, and a
   trace path that an application sets itself stays the application's own value. **Upgrade note:** `my_trace_path`,
   the `path` of a trace record, `trace_path` in the log context, the exported span attribute and the audit
   store's column show `GET /api/profile/100` where they showed `GET /api/profile/100?name=value`. A dashboard
   query or an alert that matched a query string in a trace path matches no more.
2. **A URL that the engine writes to a log line or a trace annotation passes through `Utility.maskUrl` (RFC-0019).** A
   user id and password are written as `***`, and the query string and a fragment are left out. The sites: the API
   fetcher's INFO line and its `url` annotation, for a single call and for `for_each`, where the names of the parameters
   stay because the line writes them by themselves; the HTTP client's `destination` annotation, which was cut at the
   last `?` and kept a fragment; the `server.url` annotation of `graph.task` and of the state skills; an Event-over-HTTP
   target, in the line at start-up and in the lines on a failure; a relay target, in the lines that list a REST entry
   and that warn about `trust_all_cert`; the targets of the WebSocket client (`PersistentWsClient`); the Schema Registry
   URL in the schema codec's line, the OAuth token endpoint in the allow-list line and the OTLP endpoint in the
   forwarder's line; and the lines that the Playground's two WebSocket functions write when a session opens, which leave
   the query string out. The schema codec's line was the one place found where a supported configuration - the
   registry's basic credentials taken from its URL - put a password into the log. Every call goes to its URL as
   configured; only the written text changes. This is a best effort for the shapes the rule recognises, with the limits
   of Added 1, and not a promise that a line holds no credential: a path is written as it is, and an error text is its
   author's own. The HTTP client cannot resolve a host that is written with a user id and a password, and the error text
   of that failure names them; the caller's error and the lines that write a failure carry that text. **Upgrade note:**
   a log search, an alert or a test that matched a query string or a user id in one of these lines or annotations is to
   be read again. The fetcher's `for each` line now names the host, as its single-call line does:
   `GET http://host/path, for each [names], parallel=2, ttl=30000`.
3. **The API fetcher's two header logs mask four credential headers, and `fetcher.mask.extra.headers` adds names
   (RFC-0019).** `log-request-headers` saved `***` for an `Authorization` header alone, and `log-response-headers` saved
   every response header as it was, a cookie that a provider sets among them. Both save a provider's headers into the
   fetcher node's `header` section, which any later node can read and map to the response. Both now write `***` in
   place of the value of `Authorization`, `Proxy-Authorization`, `Cookie` and `Set-Cookie`, in any case, and the entry
   keeps the header's name, so the log shows that the header was there. The new parameter
   `fetcher.mask.extra.headers` adds names to those four: a comma-separated list, each name trimmed, an empty item
   ignored, a name compared as a whole name. No parameter takes one of the four out. The rule is `HeaderMask` in the
   graph engine, which a `FeatureRunner` of an application's own may use. What the fetcher sends and what it reads
   are not changed. This is a best effort for the names the rule knows: a credential in a header of another name is
   logged as it is. **Upgrade note:** read - a graph that read the value of a `Cookie`, `Set-Cookie` or
   `Proxy-Authorization` header from `{node}.header.request.*` or `{node}.header.response.*` gets `***`; a graph that
   carries a provider's session cookie to a later call uses a fetch feature of its own in place of the generic one.
4. **A refusal names the key and not the value (RFC-0019).** A text that refused a configured value or a request
   repeated that value, with whatever it held. Six refusals changed. A refused `server.url` of a task-consuming
   node, written when the gate refuses a graph, is quoted through `Utility.maskUrl`, and a text that the parser
   cannot read is named by the parser's reason. A malformed `server.header[]` entry is named by its position,
   `'server.header[1]' is not 'name: value'`; an entry that lacked its colon was quoted with its value. A refused
   cookie, at the HTTP edge and in `AsyncHttpRequest.setCookie`, is named with `invalid name` or `invalid value`;
   the line carried the encoder's message, which holds the cookie's value when its wrapping quotes are not balanced,
   and `AsyncHttpRequest.cookieFault` is public. An invalid entry of `rest.yaml` is named by its methods and its
   URL, `[GET] /api/profile/{id}`; the entry was written in full, a relay target among its fields, and a relay
   target in a refusal passes through `Utility.maskUrl`. A target host with a user id and a password is refused by
   the HTTP client before the call, with status 400 and `Target host must not contain a user id or a password`; the
   client could not reach such a host before either - the call failed at name resolution with status 500 and a text
   that repeated the user id and the password, in the answer's body and in the `exception` of the caller's trace
   record. A target that is no URL is named by the parser's reason, by the client (status 400, where it was 500) and
   by `AsyncHttpRequest.setTargetHost`. An Event-over-HTTP target with a user id and a password is refused before
   the call, for a route of `yaml.event.over.http`, for an endpoint that a function names and for a node's
   `server.url`: the call throws an `IllegalArgumentException`,
   `Event-over-HTTP target must not contain a user id or a password - send an access token or an API key in a request header`.
   The engine built the host from the URL's parts before, so such a call went out without the user id and the
   password. **Upgrade note:** ACTION - an Event-over-HTTP target, or a `server.url`, that holds a user id and a
   password is refused where its call was delivered without them: take them out of the URL, and send an access token
   or an API key in the entry's `headers` or in `server.header[]`. Read - a test, an alert or a handler that matched
   one of these texts is to be read again, and a call of the HTTP client to a target host with a user id and a
   password answers 400 where it answered 500.
5. **Four lines write what an operator needs and not a payload (RFC-0019).** `Graph traversal aborted:` in the
   record of `graph.traversal.log` holds the status and the error text, `status=409, error=the order is closed`. A
   structured error body, a provider's for one, is named by its kind and size,
   `status=422, error body not written (a map of 2 keys)`, where the record wrote the body; the caller receives the
   body as before, and the Playground's console is not changed. The line that the graph's exception handler writes
   for a failing node, where the application runs with `app.env=dev`, the default, follows the same rule: an error
   text is written, the engine's own error keeps its text and its target,
   `rc=409, error=the order is closed, target=v1.get.profile`, and any other structured error body is named,
   `rc=422, error body not written (a map of 3 keys)`, where the line wrote it in full. An event of an unknown type
   in the Playground's two WebSocket functions, which run in dev mode, is written as
   `Invalid event - unknown type {type}`, where the line wrote the event's headers and its body. The reference
   applications, which developers and AI assistants copy, write names and no values: `FileDownloadDemo` the names of
   the query parameters and of the cookies, `HelloGeneric` the names of the session's entries, and `WsEchoDemo` the
   names of the query parameters and the type of an unknown event. **Upgrade note:** read - a log search that
   matched the reason of `Graph traversal aborted:` or the `error=` of the exception handler's line in the
   application log is to be read again.

### Documentation

1. **The observability guide says what the log holds, what the engine masks, and what it leaves as it is
   (RFC-0019).** A new section, *What the log holds, and what the engine masks*, has one table of what is
   written where - the trace path, a URL, the fetcher's header logs, a refusal, a failing graph, the trace
   record, an error, the HTTP client's DEBUG lines, a journaled route - and the list of what is declared and not
   masked: where a credential travels, a path, a payload, an error text, the application's own values, the
   DEBUG level, the libraries' own lines and the lines that name a person on purpose. Three gaps are closed on
   their pages: what the `path` of a trace record holds (the observability guide, the event envelope's wire
   format and reference, the reserved names), what `LOG_LEVEL=DEBUG` turns on (*Customize log4j configuration*),
   and what the schema codec writes when it starts (the `minimalist-kafka` guide). *Credentials - security by
   design* in the skills reference and the checklists of the function, REST and graph agent guides point to the
   section, and eight claims of the claims registry pin its statements to the tests of this release's work.
   **Upgrade note:** none - documentation only; the upgrade notes of the behaviour are those of Security 1 to 5,
   Changed 1 and Added 2 above.
2. **RFC-0014 promoted to ADR-0039 - ask a person.** The ledger's entry records the decision after the two live
   drives and the release with 4.12.31: the engine waits and the language pack delivers and collects; `person.ask`
   sends one message event to the installation's channels and knows none of them; the ticket is signed, opaque and
   stateless; there is one reply path, the resume link, where a GET shows and only a submit resumes; a reply never
   starts a fresh run; the main flow records every question, advice and answer, and the channels only deliver;
   identity is `none` or `oauth2`; the agent-question app is one channel among equals. The entry declares what is no
   part of the decision: the chat, mail and topic examples, which were not built, and four refinements. The *Ask a
   Person* guide points to the ADR and is corrected in three places: `ask.reply.auth` has no `proxy` mode, the
   question record's contract is the `ask-person` extension's, and the chat, mail and topic channels are designed and
   not built. **Upgrade note:** none - a ledger entry and a page.
3. **RFC-0019 promoted to ADR-0040 - credentials and personal data in the application log.** The ledger's entry
   records the decision after the build in the two engines and the two language packs: the trace path of an inbound
   request is the method and the URI path; a URL that a runtime writes holds `***` for a user id and password and no
   query string, by one public function and one shared vector file; the API fetcher's header logs mask the
   credential headers; a refusal names the key and not the value; the trace record is written whatever the level
   says; each runtime ships an elective filter for its logger; and each repository's guide declares what is not
   masked. The masks are a best effort. The decision follows a live drive of the four runtimes, the released version
   of each as the control and then the build, whose record is the new test report *Credentials and personal data in
   the application log, live on both engines and both packs*. The entry declares what is no part of the decision:
   what the drive did not cover; the libraries' own lines; and what the filter does not reach. The observability
   guide's section *What the log holds, and what the engine masks* points to the ADR, and the design spec gains its
   note for the language packs. **Upgrade note:** none - a ledger entry and a report; the upgrade notes of the
   behaviour are those of Security 1 to 5, Changed 1 and Added 1 and 2 above.
4. **ADR-0041 - the event loop never waits for a route; it supersedes ADR-0024.** The ledger's entry states the
   dispatch model in one record: each service route has a mailbox, a dispatch thread and a file FIFO of its own,
   the event loop hands an event over and returns, and flow control is a route's choice made at the sender. It
   carries ADR-0024's file FIFO and its single dispatch mode forward unchanged and replaces the bounded mailbox;
   ADR-0024 is marked superseded, its text left in place. The configuration reference's entry for
   `elastic.queue.dispatch.mailbox.size` and the architecture guide say the same, and the claims registry pins the
   sentence to the test of Fixed 4. **Upgrade note:** none - the behaviour's note is that of Fixed 4.
5. **The `minimalist-kafka` guide says how a bulk sender is paced and how the producer is tuned, and the tmpfs tip
   names the right directory.** Two new sections follow the answer on delivery of Changed 2. *Bulk publishing and
   flow control*: the answer is the flow control, so whoever waits for it is paced by the broker - a task of a flow,
   an inbound binding, which runs one flow at a time, a function that calls `po.request` - and a function that calls
   `po.send` or `FlowExecutor.launch` in a loop is paced by nothing; a sender of a batch asks for the answers and
   bounds what it has in flight, with a sample. No engine setting is involved. *Tuning the producer*: `acks`,
   `linger.ms`, `batch.size`, `buffer.memory`, `max.block.ms` and `delivery.timeout.ms` are lines of the producer
   template, the Kafka client's defaults are the recommended values and `acks=all` stays, with one exception that a
   measurement shows: a sender of one record at a time pays the client's 5 ms `linger.ms` for every record - 143
   records a second against 4,130 with `linger.ms=0` on a development machine - while a burst is faster with the
   default (61,992 against 54,446). The note on the worker pool gains its measurement: 20 workers publish about a
   seventh more than 5 for a burst and the same where the sender waits with few requests in flight, so the default
   stays 5. In the configuration reference, the tip under `elastic.queue.segment.size.bytes` said to point the JVM
   temp directory at a tmpfs mount with `-Djava.io.tmpdir`; the queue spills under `transient.data.store`, which that
   option does not move. The tip names the property, and says that a tmpfs is memory, counted against a container's
   limit, so a large backlog belongs on disk. **Upgrade note:** none - documentation only. An installation that set
   `-Djava.io.tmpdir` to move the spill directory has not moved it: set `transient.data.store`.
6. **The transcript audit schema page says what the store holds for a single call.** With
   `llm.transcript.audit.single` switched on, the language packs' LLM helper records a call without `tools` - a
   graph's bounded AI node, on `llm.chat` or `llm.stream` - as a conversation of one turn. The packs do so since
   their 4.12.31, and the published page had no line on it. *A single call* gives the two rows' values - `turns` 1,
   `tools` null, which tells a single call from a loop, the model that answered, the status as the model's outcome -
   what is recorded and what leaves no row, the reference that stands for an attachment in the turn's `request`,
   what the switch needs and why it is off by default, and where the work stands: RFC-0015 and RFC-0016 are open in
   the register, and their defaults are built as proposed and not yet ruled. The page gains a query for a graph's
   single calls and the switch in its configuration table, and its *Versions* line names ADR-0035 and both packs.
   **Upgrade note:** none - documentation only. The tables do not change, and nothing is recorded for a single call
   unless the installation sets the switch.
---
## Version 4.12.32, 12/2/2026

The field's Snyk gate rejected 4.12.31 on one high finding: `commons-codec` 1.22.1, the version that Spring Boot 4.2.0
manages. This release sets `commons-codec.version` to 1.23.0 in the ten poms that resolve the library (Security 3),
and a field rescan of that change passed Snyk and Sonar. That Sonar scan listed two findings in new code, neither of
them a defect, and both are closed (Fixed 2). The same Snyk report's Medium findings on a header's value and on the
YAML reader are answered by behaviour the engine already has - its header setters remove line breaks, and its YAML
reader refuses a tag that names a class - and tests in `platform-core` now hold that behaviour (#709). **A credential
and the log:** the tutorial mock `mock.account.details` writes whether an `Authorization` header arrived and never its
value (Security 1); the API fetcher's `log-request-headers` feature saves `***` in place of that value, and the guides
say how a credential is handled by design (Security 2); and RFC-0019 in the register surveys what both engines write
to the application log and proposes the next steps (Documentation 2). **The knowledge graph:** a synchronous
`graph.extension` target runs under the node's deadline plus one second, so the node's own timeout always reports
first (Fixed 1). In lock-step with Rust 4.12.32, which carries the twins of Fixed 1 and of Security 1 and 2;
`commons-codec` and the two Sonar findings have no counterpart there. The Python and Node.js language packs have
nothing to catch up and stay at 4.12.31.

**Upgrade notes - READ:** an application that depends on `minimalist-kafka` or `twin-kafka` and whose parent is
`spring-boot-starter-parent` 4.2.0 sets `commons-codec.version` to `1.23.0` in its own pom, since its parent's managed
version takes precedence over the versions Mercury's modules resolve (Security 3); a graph that reads
`{node}.header.request.authorization` gets `***` (Security 2); a synchronous `graph.extension` target sees a
`model.ttl` one second above the calling node's deadline, and a handler that tested the message for `Flow timeout`
tests `error.code` for `408` (Fixed 1). Each entry carries its own note.

### Fixed

1. **A synchronous `graph.extension` target runs under the node's deadline plus one second, so the node's own
   timeout always reports first.** The skill gave the target's flow - a sub-graph or a `flow://` target, for a
   single call and for each element of a `for_each` - exactly the deadline it waited for the answer itself. Two
   timers of one value raced: usually the node's wait ended first with `Timeout for N ms`, but the target's flow
   could end first and answer `Flow timeout for N ms`. Both were a `408`, and which message a run carried depended
   on scheduling; a CI run of 2026-12-01 failed a test on it. A flow's timeout has to be larger than the timeout of
   the task that waits for it, so the target's flow now gets the node's deadline plus a margin of one second: the
   node's wait always expires first, and a call or an element that does not answer in time is the node's `408`
   with `Timeout for N ms`. The target's run ends by its own timeout one second later, and its late answer is
   dropped. **Upgrade note:** a synchronous target sees a `model.ttl` one second above the calling node's
   deadline. A handler that tested the message for `Flow timeout` tests `error.code` for `408` instead. An
   asynchronous node (`async=true`) is unchanged.
2. **The field's Sonar scan of 4.12.31: two findings in new code closed; no behaviour change.** In the
   sync-over-async demo, `StreamProducer` created the pod's shared responder with `new` inside the `try` block that
   guards its lock, and Sonar asked for a try-with-resources (S2093), which would close the responder as soon as it
   was created. The responder now comes from a method of its own, so the lock's block holds no resource, and the
   comment on the shared fields names the lock where it still spoke of `synchronized`. In `ai-contract-provider`,
   `SkillSnapshot` kept its lazily built instance in a `volatile` field (S3077); it is a final `AtomicReference`
   now, as elsewhere in the engine. Neither was a defect: the responder is closed by `closeSharedClients`, and the
   snapshot is built once under a lock and does not change afterwards. **Upgrade note:** none.

### Security

1. **The tutorial mock `mock.account.details` no longer writes the `Authorization` header's value to the log.** The
   mock behind tutorial 6's data provider (`POST /api/account/details`, registered with `app.env=dev` only) logged
   the request's parameters and the header's value at INFO. The shipped tutorial sends no such header, but its help
   page tells an installation to insert one in a pre-processing step, and a developer who tried that against the
   mock wrote the token into the application log. The line now says whether the header is `present` or `absent`.
   **Upgrade note:** none - the mock answers as before, and only the text of its log line changed.
2. **The API fetcher's `log-request-headers` feature saves `***` in place of an `Authorization` header's value, and
   the guides say how a credential is handled by design.** The feature copies the headers of a provider's request
   into the fetcher node's `header.request` section, to show what a pre-processing feature inserted. Declared after
   an auth feature - tutorial 6 lists it after the `oauth2-bearer` placeholder - it copied the bearer token too, and
   in a test a mapper node returned that section, token included, in the graph's response. The section now lists the
   header under the name the auth feature gave it, whatever its case, with `***` as its value; the request is sent
   unchanged and every other header is logged as before. This is a best effort for one header, not a guarantee: a
   credential in a graph's state is not the issue, a credential in the application log is, and handling it is a
   design decision of the application. *Credentials - security by design* in the skills reference gives the facts
   for that decision: what the fetcher logs for a call (the URL with its path and query string, never a header or a
   body), what the platform's HTTP client logs at DEBUG (every request and response in full), what an `output.`
   mapping and a suspended graph's `model.` namespace do with a value, and that a fetch feature is optional and may
   be replaced by one of your own. The AI agent guide's checklist, the command reference, the `@FetchFeature` notes
   and three help pages carry the rule, and the Playground bundle is rebuilt. **Upgrade note:** a graph that reads
   `{node}.header.request.authorization` gets `***`. A call that needs the token declares the installation's auth
   feature on its own provider; the log is not a source of it.
3. **`commons-codec` 1.23.0, for the field's Snyk gate on 4.12.31.** Snyk reported one high finding in
   `commons-codec` 1.22.1 (CVE-2026-124077, CWE-158), once for each of the seven modules that resolve the library
   at compile scope, and the field's pipeline stopped on it. No pom declares `commons-codec`. It reaches an
   application through `minimalist-kafka`, whose Confluent Avro serializer brings `commons-compress`, and the AWS
   KMS driver - optional in the library, added by an application that uses it for CSFLE - asks for it too. Spring
   Boot's dependency management decides its version: Spring Boot 4.2.0 manages 1.22.1 where 4.1.2 managed 1.21.0,
   so the finding arrived with the Spring Boot upgrade of 4.12.31. The flaw is in `GitIdentifiers`, a class of
   1.22.0 and 1.22.1 that accepts a NUL byte in the name of a Git tree entry; 1.23.0 refuses such a name. Nothing
   on the runtime classpath of those seven modules refers to the class, but a scanner judges the version.
   `commons-codec.version` is now `1.23.0` in the ten poms whose dependency tree holds the library:
   `minimalist-kafka`, `twin-kafka`, `kafka-demo`, `sync-over-async-demo`, `twin-kafka-demo` and the lab's
   `lab-edge` and `lab-worker`, and, for their tests, `reactive-postgres`, `sync-over-async` and `pg-example`.
   `dependency:tree -Dverbose` over the reactor, the lab and `pg-example` shows 1.23.0 alone, and no other entry
   changed. **Upgrade note:** an application that depends on `minimalist-kafka` or `twin-kafka` and whose parent is
   `spring-boot-starter-parent` 4.2.0 sets `commons-codec.version` to `1.23.0` in its own pom, as
   `examples/kafka-demo/pom.xml` does: its parent's managed version takes precedence over the versions Mercury's
   modules resolve. Drop the property when the Spring Boot parent manages 1.23.0 or later. Spring Boot 4.1.1 and
   4.1.2 manage 1.21.0, which the finding does not cover.

### Documentation

1. **The Playground example's pages say that the Rust port's example carries the hold path and `plan-assistant`.**
   The example's `README.md` and its graph `README.md` said that the hold path's call to a person and
   `plan-assistant` would reach the Rust port's Playground example in its next increment. They are in the Rust
   port's 4.12.31, so the two examples ship the same seven JSON models; both pages say so and name the record of
   the live drive of 2026-12-01 - this engine at its 4.12.31 release and the Rust engine, each through the Python
   pack and through the Node.js pack - which is the Rust repository's
   `docs/test-reports/release-4-12-31-live-drive.md`. **Upgrade note:** none.
2. **RFC-0019 joins the register: credentials and personal data in the application log.** After Security 1 and 2 the
   maintainer set the principle - a credential in a graph's state is not the issue, a credential in the application
   log is - and gave the subject a sprint of its own. RFC-0019 is that sprint's first step and changes no engine code.
   It surveys every place where this engine and the Rust port write a URL, a header, a payload or a configured value
   to the application log or to a trace annotation - the level, the value, and whether a credential or personal data
   can reach it - names the differences between the two engines, and proposes what an engine masks by itself as a best
   effort, what stays the application's design decision, and how an installation's filter reaches the logger. The
   entry is open: its questions wait for a ruling. In the same file, the lists of five earlier entries gain the empty
   lines and the indentation that the documentation site's Markdown reader needs, so the site shows the list structure
   that GitHub shows, and two lines that the site read as headings are rewrapped; no word changes. **Upgrade note:**
   none - a register entry.

---
## Version 4.12.31, 11/30/2026

Lock-step with the Rust port, which releases 4.12.31 the same day; the Python and Node.js language packs take the same
number for the pack half of the agent work. **Agents on the knowledge graph:** the Playground example ships its first
graphs on the agent loop, each driven live through both language packs - `order-assistant` (Added 1),
`diagram-assistant` on an MCP server's tool (Added 2), three graphs on the packs' built-in tools (Added 4) and the hold
path that tells a person about a wait and takes the decision back (Added 5 and 6); `graph.task` carries the graph's id
and the node's name to the function it calls, for the packs' transcript audit store (Added 3); and the agent loop, the
transcript audit store and the essential tools are decisions of the ledger (Documentation 11). **Hot deployment:** a
certified graph set is deployed to a running engine and removed by name, behind two switches that are off by default
(Added 8, Documentation 5 and 6). **`graph.math` and the fan-out:** a `DECIMAL` result has a precision limit
(Changed 1), a text value in a number expression is one number (Fixed 8), a `COMPUTE` with a ternary computes its
branch's value (Fixed 9), four date plugins count in calendar months and years (Added 7), and a failing element of a
`for_each` fan-out always fails its node (Fixed 7). **The platform:** Spring Boot 4.2.0 (Changed 3), a system property
resolved as a file value is (Changed 2), the mini-scheduler's `leader.election` retired (Removed 1), and every library
states its license in its pom, its jar and its sources, with the Playground bundle carrying the notices of the packages
compiled into it (Changed 4 and 5, Fixed 11). The Playground bundle is rebuilt with React Router 8.5.1, which closes
three advisories published while this release was prepared (Fixed 12). The guides recommend YAML 1.2.2 for every YAML
file (Documentation 9).

**Upgrade notes - READ:** a `DECIMAL` result with more than 6 decimal places is rounded to 6 unless its node sets
`precision` (Changed 1); a graph that computed with text that is not one number fails at that statement (Fixed 8), and
one that read the result of a `COMPUTE` ternary as a boolean reads a number (Fixed 9); a `for_each` node reports a
failing element that a later success could mask before (Fixed 7); an application with `leader.election: true` needs the
state resolver's conditional claim before it runs more than one instance (Removed 1); an application on
`spring-boot-starter-parent` moves to 4.2.0 with the properties Changed 3 lists, and one that stays on an earlier
Spring Boot keeps `kafka.version` at 4.4.0; a `-D` value that held a literal `${...}` is resolved (Changed 2). Each
entry carries its own note.

### Added

1. **The Playground example ships `order-assistant`, the first graph on the agent loop, driven live on both language
   packs.** A customer-support assistant: an `llm.run` node with a three-row tool catalog held on the graph (two lookups
   and a refund marked `write: true`), the three tool functions in `com.accenture.minigraph.demo` over an in-memory order
   book, the approval advice staged at a checkpoint and the run suspended on the Redis state store, and a resume that
   runs the call the supervisor saw. A resume without decisions or for another turn re-advises; a decision the loop
   refuses, such as one for an unknown call id, re-advises too, so the transaction is never lost to a bad request. The
   example's REST map gains `/api/stream/graph/{graph_id}`, the executor flow on a streaming entry, so any deployed
   graph can be watched over server-sent events, and `/api/graph/{graph_id}` now allows 60 seconds, the executor flow's
   own TTL, where it allowed 30. `OrderAssistantTest` drives the graph token-free on a scripted `llm.chat` that serves
   the loop contract, through the plain entry, the streaming entry and the WebSocket entry, on an embedded Redis shared
   with the tutorial-14 test. The live drive (`docs/test-reports/agent-loop-live-drive.md`) ran the unchanged graph on
   Claude Haiku 4.5 and Opus 5.5 through the Python and the Node.js helper, negative control first. **Upgrade note:**
   none - the example adds the `agent-loop` dependency; an application copied from it that wants the loop adds the same.

2. **The Playground example ships `diagram-assistant`, an agent loop whose one tool reaches an MCP server, driven live.** The
   catalog row `render_diagram` maps to `diagram.render`, a function of the example (`DiagramRender`) that calls the MCP-bound
   function `mermaid.render` of the MCP binding of a language pack (mercury-python #51, mercury-nodejs #118; its declaration
   shape revised 2026-11-16, `draft-design-specs/agent-tool-use.md`: a `preload` function per tool, bound in code), which
   calls a Mermaid MCP server over streamable HTTP - and keeps the rendered image out of band: the SVG the server returns is
   stored as `/tmp/rendered_diagrams/<reference>.svg` (`diagram.store.folder`), beside `<reference>.html`, a page that inlines
   the SVG for a browser, and the model gets the verdict, the code and the reference, never the image. `mcp/mermaid-servers.yml` in the example's resources is a copy of the server entry the
   binding's default file carries (the digest is pinned in the binding's code); `event-over-http.yaml` maps `mermaid.render`
   to the binding (`mcp.peer.host`,
   `mcp.peer.port`, default 8088). `DiagramAssistantTest` drives the graph and the storing function token-free on a mock of the
   MCP-bound route and the scripted `llm.chat`. Driven live on 2026-11-14 through the Python binding and the Python helper on
   Haiku 4.5, from the REST entry and as a dry run in a shared Playground session through the AI companion broker: the
   Mermaid server's call in 3 to 4 s, one trace id across the engine, the helper and the binding; before the storing function,
   the image rode back as a 36,000 to 43,000-token tool result (`docs/test-reports/agent-loop-live-drive.md`, Scenario 9). The
   example's README walks through the demo. **Upgrade note:** none.

3. **`graph.task` sets `x-graph-id` and `x-node` on every request, and `llm.run` copies both onto each `llm.chat`
   turn (RFC-0012 section 8, ruling R5).** The graph's id and the node's alias, set after the node's input mapping so
   they always carry the engine's values. A function that does not read them is unaffected; one that records what it
   did for a transaction gets the graph and the node without the author mapping anything - the language packs' LLM
   helper writes both onto the conversation row of its transcript audit store (mercury-python #59, mercury-nodejs
   #126), where a person queries by transaction, request or time. The Rust port makes the same change the same day.
   `LlmRunPlatformTest` pins the copy onto the turns, `OrderAssistantTest` reads the two headers back through the
   scripted `llm.chat`. **Upgrade note:** none.

4. **The Playground ships three graphs on the built-in agent tools (RFC-0013 step 4, the token-free half):** `site-notes`
   (an `llm.run` node crawls a documentation section the person names with `web_crawl` and writes the notes into the
   pack's workspace with `file_write`, a marked write that waits for a person at the `advise` checkpoint and runs when
   approved - the same suspend and resume as `order-assistant`), `document-ingest` (a document of the new synthetic
   corpus in `examples/minigraph-playground/corpus` read with `file_extract`, its parties, obligations, rules and
   deadlines merged into the agent's knowledge graph with `graph_ingest` by a node that declares `mode: auto`, so the
   write runs unasked by the product owner's decision written on the graph) and `document-query` (the schema, one
   read-only `graph_query`, an answer citing every fact's source - no file is read). Each catalog row is a copy of the
   row the packs publish in `extensions/agent-tools/catalog`; the routes reach a pack's `extensions/agent-tools`
   through the example's Event-over-HTTP map (`tools.peer.host`, `tools.peer.port`, default 8089). `AgentToolsGraphsTest`
   drives the three graphs token-free on `MockLlmChat`, which gains the three scripts, and `MockAgentTools`, a
   stand-in for the pack's routes with the tools' result shapes and refusals (a fake site of two pages, the corpus,
   an in-memory graph). Driven live through both packs on Haiku 4.5 the same day - the four documents ingested, the
   facts merged across runs and packs, the questions answered with sources, the notes written after approval - and recorded
   in `docs/test-reports/agent-tools-live-drive.md`, whose findings shaped the prompts (a spelled-out key rule, a three-step
   research plan) and the packs' crawl (a relative `include`).

5. **The Playground's agent graphs tell a person about a wait and take the decision back through a resume link (RFC-0014,
   build plan step 2).** `order-assistant` gains the hold path of the ask-a-person design: when the loop waits, a `notify`
   node calls `person.ask` - a function of a language pack's `extensions/ask-person` (mercury-python #68), reached like
   any route over the Event-over-HTTP map (port 8091) - with the graph's name and description, the correlation id, the
   turn, the waiting calls as the loop returned them and the suspend node's own `ttl`; the function issues a signed
   ticket, builds the resume link and sends one message event to the installation's channels, and the graph knows no
   channel. The advice to the caller carries the `link`, `expires_at` and what was `delivered`; a pack that is down never
   fails the hold (`notify-failed`: the waiting calls are shown without a link, `notify_error` says why). Only a fresh
   approval notifies - a re-advice re-stages the advice and never re-delivers, so a page view or a poll cannot flood a
   channel. The resume node's fresh path has a `gate`: a request with decisions and nothing waiting is `nothing-waiting`,
   HTTP 410, and never starts a conversation. After a decision, `acknowledge` sends an advice (`kind: advice`, no ticket,
   no link) before the loop reruns, and `report-answer` or `report-stop` sends the outcome, each with a handler so a
   channel that is down never stops a resumed run or changes the staged response. The new `plan-assistant` graph is the
   question shape: one catalog row, `ask_owner`, marked `ask: true` with no route (the loop spec's section 7.3, built in
   both engines); the model drafts the plans and asks the owner which to follow, the owner's answer comes back as the
   call's result, and the model writes the plan for the option picked. `MockAskPerson` serves `person.ask` in the test
   scope; `OrderAssistantTest` (the link in the advice, the channel told once, the 410 gate, the acknowledgement and the
   outcome, a channel that is down) and `PlanAssistantTest` (the question asked and told, the answer written, a re-advice
   without re-delivery, the gate) run both shapes without a pack or a token. The page `docs/guides/ask-a-person.md` is
   the contract; the loop spec's ask row is now in the published guides. **What the build found:** `graph.suspend` takes
   its `ttl` as written on the node, so a re-advice suspends again for a fresh period while the ticket keeps the expiry of
   the message that issued it - documented on the page; keeping the record's original expiry across a re-suspend is an
   engine refinement listed for a later increment. **Upgrade note:** none - the graphs are the example's; a graph of your
   own adopts the hold path by adding the nodes the page shows.

6. **Ask a person driven live through the Playground and both language packs (RFC-0014 build plan step 5), and the
   reference graphs' gate meets a re-advice of a dead wait.** `docs/test-reports/ask-a-person-live-drive.md` records the
   whole chain on Claude Haiku 4.5 - `order-assistant` and `plan-assistant` behind the Python pack's `person.ask` and
   agent-question app on PostgreSQL, then the Node.js twins - through negative controls, a pack that is down, the link in a
   bare browser with no channel app, a device online, a device off and reconnecting, a decision after the suspension expired
   and two devices on one ticket, with a manual regression test at its end. The drive found that the gate of both graphs
   recognized only `decisions`: the pack's reply page re-advises a dead wait with the ticket's turn and no decisions, which
   ran the fresh path and showed the engine's input check instead of *This wait has expired*. The gate now probes `turn`
   too and answers `nothing-waiting` (410) to either; `OrderAssistantTest` and `PlanAssistantTest` gain the case, and the
   guide and the graph README say so. The second defect, the packs' inbox taking whichever outcome of two devices landed
   last, is fixed in mercury-python #71 and mercury-nodejs #136. The RFC's section 20 records the findings: who decided
   reaches the audit store only through a refused call's note, and a wait decided elsewhere stays open on another device's
   card until tried or expired. The AI contract provider's skill bundle carries the report, since the guide links it.
   Extended the same day with section H: the page's waiting section and history panel (the packs' #72 and #137)
   checked on the Node.js backend through an all-Node chain, and the regression test's step 6 says what to expect.
   **Upgrade note:** a graph copied from the reference adds the `turn` probe to its gate.

7. **`f:addMonths`, `f:monthsBetween`, `f:addYears` and `f:yearsBetween` - calendar-month and calendar-year arithmetic
   beside `f:addDays` (issue #664).** A month is not a fixed number of days, so a rule stated in months or years (a
   renewal date 12 months after a start date, the whole months a payment is overdue, an age in whole years) had to be
   a calendar algorithm written out in `graph.math` statements. `f:addMonths(date, months)` and
   `f:addYears(date, years)` return the date that many calendar months or years later (earlier for a negative number):
   `f:addMonths(text(2027-03-15), int(12))` is `2028-03-15`. `f:monthsBetween(from, to)` and `f:yearsBetween(from, to)`
   return the whole months or years completed between two dates as an integer; the order of the arguments does not
   matter and the answer is never negative. They follow `java.time`, and three rules decide a date or a count at the
   end of a month. A day the resulting month lacks becomes that month's last day (`2027-01-31` and one month give
   `2027-02-28`, `2028-02-29` and one year give `2029-02-28`) and no other date moves (`2027-02-28` and one month give
   `2027-03-28`), so a monthly schedule adds 1, 2, 3 and so on months to its start date. A month is complete when the
   day of the month is reached, and a year when the month and day are (`2026-06-01` to `2027-05-31` is 11 whole
   months). After an addition that ended on a shorter month the count is therefore one short of the number added
   (`2028-02-29` and 12 months give `2029-02-28`, 11 whole months and no whole year later). Dates, the whole-number
   count and the refusals are those of `f:addDays`; a count is bounded by the widest writable span, 119,999 months or
   9,999 years. Pinned by the engine-neutral `date-plugin-vectors.json` (175 vectors, 110 of them new), the plugin and
   gate tests and the graph fixture `unit-test-date-arithmetic-2`; the graph contract types the results (`string`,
   `integer`). The Rust engine carries the same four plugins, pinned by the same vectors. **Upgrade note:** none -
   four new plugins.

8. **Hot deploy and undeploy of graph sets (RFC-0017, the engine side and the REST surface).** A certified graph set
   is deployed to a running engine without a restart: `POST /api/graph-set/deploy` takes the `.pack` as
   `application/octet-stream` (an optional `X-Graph-Set-SHA256` header is the digest the caller expects, checked against
   the bytes), reads it strictly, requires the set to be named after its one main graph (`graph_id`, when present, must
   agree), refuses a graph id a manifest or another set owns (409), stages the files in the hot folder and runs the
   deployment gate on each graph, then registers the set all or none in one swap of the registry and writes the set's
   record `<id>.deployed.yaml` last; the same bytes again change nothing. `POST /api/graph-set/undeploy/{graph-id}`
   removes the set named by its main graph (404 for one the folder lacks; the record deleted first, then its files).
   `GET /api/graph-set/deployed` lists the folder's records with a status per set. The deploy answer carries an advisory,
   never a refusal: the `task` routes the set names (known here, unknown, or remote through `server.url`) and the
   `graph.extension` targets outside the set (known, unknown, or another set's private subgraph). A hot-deployed set's
   subgraphs are private: `/api/graph/{graph-id}` and `/api/openapi/{graph-id}` answer 404 for one, and a
   `graph.extension` from another set is refused; the set's own graphs reach them. Every instance over the same
   folder converges on demand: a registry lookup for a hot-deployed id reads the set's record and reconciles the set
   when the record changed or is gone, a lookup for an unknown id checks whether a record of that name exists, and a
   restart re-registers every recorded set from the bytes its digest vouches for - no poll, no broadcast; a package
   copied into the folder by hand is ignored with a warning. Three keys: `graph.hot.deploy` and `graph.hot.undeploy`
   (both default `false`; either on reads the folder and registers the list entry) and `location.graph.deploy`
   (default `file:/tmp/deploy`, a `file:/` folder the application can write, outside the Playground's temp folder and
   every manifest's `unpack` folder; mount it as a persistent volume to survive a restart); `graph.hot.deploy.throttle`
   (ms, default `0`) is the least time between two record reads for one set. With it, a node that consumes `task` -
   `graph.task`, `graph.suspend`, `graph.resume` - may name its function's provider: `server.url`, the provider's
   Event-over-HTTP endpoint with `${...}` substitution and `/api/event` supplied when the URL has no path, and
   `server.header[]`, `name: value` transport headers such as a gateway's token; the property wins over a local function
   and the static map, the skill's reachability check is skipped and the provider's 404 is the node's error, `for_each`
   calls one element at a time under its concurrency window, and the gate refuses the graph unless the URL is absolute
   after resolution or the property sits on another skill. The three entries are in the engine's, the example's and the
   starter-graph template's `rest.yaml`. Two surfaces, both clients of the same entries: in dev mode the Playground's
   packaging panel gains a **Deploy** view (`help deploy`) - pack and deploy the assembled set in one step or a dropped
   `.pack`, the package's SHA-256 computed in the browser so it can go to the ledger, an expected digest sent as the
   header, the deployed sets listed with an undeploy behind a confirmation, the two switches named when the engine has
   them off - and for an engine without the Playground the starter template's `scripts/deploy-graph-set.mjs` and
   `scripts/undeploy-graph-set.mjs` (zero dependencies; `--engine`, `--file`, `--sha256`, `--header`, `--digest`,
   `--list`, `--graph`; the answer as the engine gives it; exit 0, 1 on a refusal, 2 on a usage error). Guides: the
   configuration reference's four keys, the AI agent guide's *Hot deployment* section, `server.url` in the skills and
   command references, the first-graph tutorial, the reserved headers, three claims. Design:
   `draft-design-specs/hot-deploy-undeploy-graph-sets.md`; the Rust engine carries the same (mercury #424).
   **Upgrade note:** none - both switches are off,
   so an engine behaves exactly as before until an installation turns one on; a manifest whose `unpack` folder is the
   hot folder, inside it or above it has its sets skipped with an ERROR once a switch is on; a graph with `server.url`
   on a skill that consumes no `task`, or with a URL that does not resolve to an absolute `http`/`https` URL, is now
   rejected by the gate - no graph in this repository carried the property before this release.

### Changed

1. **A `DECIMAL` result carries at most a configured number of decimal places: `big.decimal.precision` (default 6) for
   the application and `precision=` on a `graph.math` node for that node (ADR-0034, which supersedes ADR-0025's "no
   application default").** A field installation computes with inputs from several sources, each with its own number of
   decimal places, and needed one rounding policy; before, a result kept whatever scale the arithmetic produced, 34
   significant digits for a non-terminating quotient, unless every statement said `round()`. A result with more decimal
   places than the limit is rounded `HALF_UP` to it; one with fewer keeps its computed scale, so the limit never pads. The
   limit applies to each statement's result, never to the arithmetic inside the expression, and an `EXECUTE`'d module
   takes the calling node's limit, as its results land on the caller. `precision` is a whole number from 0 to 1000,
   checked by `CompileGraph` at deploy (a malformed value rejects the graph); a malformed `big.decimal.precision` fails
   the first `DECIMAL` statement naming the key. `DecimalEvaluator.evaluate(expression)` stays unbounded and the shared
   conformance vectors are unchanged; the limit is `evaluate(expression, maxScale)`, and `GraphModelValidator` checks the
   node property. Documented in the skills reference, the command reference, the Playground help (bundle rebuilt) and the
   configuration reference. **Upgrade note - READ:** a `DECIMAL` result that had more than 6 decimal places - a
   non-terminating quotient, a product of long-scale operands, or an explicit `round()` to more than 6 places - is now
   rounded `HALF_UP` to 6 unless its node sets `precision`. A graph that relied on those digits sets `precision` on the
   node, or the application raises `big.decimal.precision` (up to 1000). Results within 6 places, and the `f:decimal*`
   plugins of Event Script, are unchanged.

2. **A system property's value is resolved with the same `${ENV_VAR:default}` substitution as a file value.**
   `ConfigReader.get` returned a `-Dkey=value` as written, so a key moved from `application.properties` to a `-D` flag
   silently lost its substitution and a credential had to travel on the command line in clear. Now the value of a system
   property - an environment variable with a default, or a reference to another configuration key - is resolved the way
   a file value is, at read time, so `-Dkey='${ENV_VAR}'` keeps the secret out of the process list and container `args`
   arrays, which do no shell expansion. The Rust port and the two language packs make the same change the same day.
   **Upgrade note:** a `-D` value that relied on a literal `${...}` is now resolved, as a file value always was; an
   unresolved reference without a default is no value, as in a file.

3. **Spring Boot 4.2.0, and the libraries the poms pin beside it.** The parent of every pom that has one moves from
   4.1.2 to 4.2.0 (45), and the starter templates' Gradle builds apply the Spring Boot plugin 4.2.0. Boot 4.2.0 brings
   Spring Framework 7.1.0 and Reactor 2026.0.0 (Reactor Core 3.9.0, Reactor Netty 1.4.0). The versions the poms set
   themselves move with it, each at or above what Boot 4.2.0 manages: `netty.version` 4.2.19.Final → 4.2.21.Final (43
   poms), `jackson-bom.version` 3.2.4 → 3.3.0 and `jackson-2-bom.version` 2.22.4 → 2.23.0 (42), `tomcat.version`
   11.0.27 → 11.0.29 (31) and the Reactor BOM a pom imports itself 2025.0.8 → 2026.0.0 (35). Two pins had fallen
   behind Boot 4.2.0 and move to its version: the OpenTelemetry BOM of `opentelemetry-forwarder` 1.63.0 → 1.68.0 (an
   application on the forwarder already resolved 1.68.0, so the module is now built and tested with what its
   consumers run) and the test-scoped `commons-lang3` of `reactive-postgres` and `pg-example` 3.20.0 → 3.21.0.
   **Four properties are retired, since Boot 4.2.0 manages the version each of them set:** `caffeine.version` 3.3.1
   (43 poms), `junit-jupiter.version` 6.1.3 (44), `log4j2.version` 2.26.1 (43) and `kafka.version` 4.4.0 (28). The
   Kafka client and the embedded test broker are still declared with `kafka.version`, which is now Spring Boot's.
   `kotlin-example` no longer sets `kotlin.version` either, and moves from Kotlin 2.1.21 to Boot 4.2.0's 2.4.21.
   `platform-core` declares Vert.x 5.2.3 (from 5.2.2) and ClassGraph 4.8.200 (from 4.8.199), and its tests use Bouncy
   Castle 1.87; `reactive-postgres` and `pg-example` test against embedded PostgreSQL 19.0.0 binaries with
   `embedded-postgres` 2.2.3. **ClassGraph stays on the 4.8 line on purpose:** 5.x is compiled for Java 17 and 6.x for
   Java 25 (class file version 69), which a Java 21 runtime cannot load, so the newer lines wait for the Java baseline.
   **The direct `zstd-jni` pin of the three Kafka modules is retired** (`minimalist-kafka`, `kafka-connector`,
   `kafka-standalone`): Boot 4.2.0 manages kafka-clients 4.4.0, which ships the fixed `zstd-jni` 1.5.7-17 itself, so
   the pin had no effect - every module resolves 1.5.7-17 as before, now through kafka-clients.
   Every module of the reactor, the lab, `api-playground` and `pg-example` builds and passes its tests; across
   their 24 packaged applications each library resolves to one version (Netty 4.2.21.Final, Jackson 3.3.0 and 2.23.0,
   Reactor Core 3.9.0, Vert.x 5.2.3, ClassGraph 4.8.200, Caffeine 3.3.1, Gson 2.15.0, kafka-clients 4.4.0, Log4j
   2.26.1) and none of the 239 bundled dependency jars holds a class file above version 65, the Java 21 level.
   Retiring the four properties changes no resolved version: the verbose dependency trees of all of them are line
   for line what they were, but for `kotlin-stdlib` in `kotlin-example`.
   **Upgrade note:** an application whose parent is `spring-boot-starter-parent` moves it to 4.2.0 and sets
   `netty.version` to `4.2.21.Final`, `jackson-bom.version` to `3.3.0`, `jackson-2-bom.version` to `2.23.0` and
   `tomcat.version` to `11.0.29` where it set them before; one that imports the Reactor BOM itself moves it to
   2026.0.0. With its parent at 4.2.0 it may drop its own `caffeine.version`, `junit-jupiter.version`,
   `log4j2.version` and `kafka.version`: Boot 4.2.0 manages 3.3.1, 6.1.3, 2.26.1 and 4.4.0, the versions Mercury is
   built with, and a property kept at today's version holds its library there when a later Spring Boot moves on.
   An application that stays on an earlier Spring Boot parent keeps `kafka.version` at `4.4.0`, as since 4.12.27:
   without it Spring Boot 4.1 gives it kafka-clients 4.2.2 and the `zstd-jni` 1.5.6-10 of CVE-2026-87823, which
   Mercury's Kafka modules no longer override.
   Spring Boot 4.2.0 is a minor release of Spring Boot with Spring Framework 7.1: an application that uses
   Spring's own APIs reads their release notes for its own code. Nothing changes in Mercury's API or behaviour.

4. **Every library module's `pom.xml` declares its license, Apache 2.0, and Mercury's own project metadata.** The
   library poms named no license of their own, so a published artifact's license came only through inheritance from
   Spring Boot's parent, together with Spring Boot's project address, developers and source repository; a license
   scanner that reads a pom without resolving its parent reported the license as unknown, and a reader that
   resolves it was shown Spring Boot's project page, repository and developers as Mercury's. Each module under
   `system/`, `extensions/` and `connectors/` now carries a `<licenses>` block naming the Apache License, Version
   2.0, the license in `LICENSE`, and declares its own `<url>` (the documentation site), `<scm>` (this repository)
   and `<developers>` (Accenture Technology). The nine modules that had no `<description>` - `platform-core`,
   `event-script-engine`, `mini-scheduler`, `minigraph-playground-engine`, `reactive-postgres`, `cloud-connector`,
   `service-monitor`, `kafka-connector` and `kafka-presence` - inherited the description of Spring Boot's parent
   pom and now say what they are. The five modules under `helpers/` and the reactor's aggregator pom, which had no
   parent and so no license from any source, declare the same five elements. The retired `rest-spring-3`
   placeholder and the standalone `api-playground` application are left as they are, and so are the examples and
   the starter templates. Nothing changes in Mercury's API or behaviour, and a rebuilt jar differs only in the copy
   of the pom it carries. **Upgrade note:** none - pom metadata only; an artifact already in a registry keeps the
   pom it was published with.

5. **Every library and helper jar carries the license text, every main source its header, and the exported skill
   its license.** A jar held no copy of the license: each module under `system/`, `extensions/`, `connectors/` and
   `helpers/` now has `src/main/resources/META-INF/LICENSE`, a copy of the root `LICENSE`, so its jar and its sources
   jar carry `META-INF/LICENSE`. Sixteen main sources had no license header - fourteen in
   `minigraph-playground-engine` (the `math` package and `GraphSession`) and two in `platform-core`
   (`ActuatorServices`, `TemporaryInbox`) - and carry it now, as the other 452 did. The exported `mercury-platform`
   skill states `license: Apache-2.0` in its front matter. `LicenseStatementsTest` in `system/ai-contract-provider`
   holds every module that the root pom lists under those four folders, and the root pom, to these statements and
   to the pom elements of the entry above, so a new module cannot arrive without them; `CONTRIBUTING.md` says what
   a new module needs. The copyright line of `LICENSE`, and so of each copy, names Accenture Technology, the holder
   every source header names; it said Accenture. No code changed. **Upgrade note:** none - an application that
   shades Mercury's jars meets a `META-INF/LICENSE` in each, as in most libraries it already shades.

### Removed

1. **The mini-scheduler's `leader.election` over a service mesh is retired: the state resolver's conditional claim picks
   the instance that runs a job, and the environment store the site.** The key chose the instance with the lowest
   origin id among the schedulers found over `cloud.connector=kafka`, a second mechanism beside the claim that needed a
   mesh the claim never needed, and its presence in the cron file and the reference read as if the two could be mixed.
   The scheduler no longer registers the `cron.scheduler` route (dropped from the reserved names) and no longer searches
   the mesh for peers; a cron file that still carries `leader.election` loads with a warning naming the key as retired,
   and every firing goes through the resolver's `expires`. The module README, the example and the guide describe the one
   mechanism and the retirement; the configuration reference drops the key; the decision is ADR-0037, which supersedes
   ADR-0030. **Upgrade note:** an application that set
   `leader.election: true` needs the state resolver's conditional claim (the README's PostgreSQL and MongoDB examples)
   before it runs more than one instance, since the mesh no longer picks one; remove the key from the cron file to
   silence the warning. An application that left it `false` is unchanged.

### Fixed

1. **The field's Sonar scan of 4.12.30: five code smells closed; no behaviour change.** `SchedulerDatabase`'s
   collection-name constants are `JOB_STATE_COLLECTION` and `ENVIRONMENT_COLLECTION`, so the constant no longer differs
   from the `environment()` accessor only by case (S1845, the Blocker); `StateResolverTest`'s `record` helper is
   `storedState` (S6213); `ReturnChannel` moves the stream's terminal write into `endStream`, because Java 21 allows a
   `when` guard only on a pattern label, never on the enum constant the case names (S6916); `CompanionSyncTest` writes
   a multi-line command as a text block (S6126); and a comment in `KafkaFlowConsumer` ends its sentence with a period
   rather than a semicolon, which read as commented-out code (S125). The IDE's S2095 on the same class is closed too:
   the long-lived MongoDB client is a field of its holder rather than a local variable, so it reads as the
   application's resource that `onShutdown` closes, not one a try-with-resources should. **Upgrade note:** none - an application that read
   `SchedulerDatabase.JOB_STATE` or `ENVIRONMENT` from the example reads the `_COLLECTION` names.
2. **A local IDE scan of the reactor: code smells closed; no behaviour change apart from one log line.** Each
   `Collections.sort(list)` is `list.sort(Comparator.naturalOrder())`, the same order. The tests use `assertNotNull`
   instead of the `assert` statement, which runs only when the JVM enables assertions, so `WorkerHandlerTest` no longer
   depends on `-ea`. `AgentLoop` takes its two refusals first and then builds one waiting-or-running result, and says
   why a waiting call always has its catalog row. `RedisBackendFactoryTest` no longer leaves a `try` block empty. The
   distributed-cache example drops `throws IOException` clauses its code cannot reach, and comments and javadoc are
   reworded, with American spellings. `PubSub.resumeSubscription` now logs "Unable to resume topic" where it said
   "suspend". The Playground example and the starter-graph template document `playground.panel.name` as a commented-out
   line. **Upgrade note:** none.

3. **Code quality in the Playground example: the findings of a local SonarQube and IDE inspection round (2026-11-16),
   with no behaviour change.** `DiagramRender` names its repeated literals and keeps the image's storage in a method of
   its own, so the tool function reads below the cognitive-complexity limit; `OrderBook` names its repeated literals;
   in the test scope, `MockLlmChat` synchronizes on a lock of the conversation's own and checks for the render tool
   without a parameter that always held the same value, and `OrderAssistantTest` groups the assertions of its
   five-run scenario by run, one method per run, with a method reference where a lambda tested for null.
4. **Two CI nuisances closed: a timing-dependent assertion in `ServiceRegistryEdgeTest`, and the R2DBC query log at
   DEBUG in the sample configurations.** The edge test's `memberLifeCycleNotifications` waited for the next `join`
   and the next `leave` of any origin; the registry runs on several instances and the connectivity test before it
   leaves with a fire-and-forget `leave` for its own peer, so on one run (2026-11-17) that peer's `leave`
   notification reached the watcher first and the assertion read the wrong origin. The test now waits for the event of
   its own peer and skips the others. The `reactive-postgres` test configuration and the `pg-example` configurations
   (main and test) shipped `logging.level.io.r2dbc.postgresql.QUERY` and `.PARAM` at `DEBUG`, which the comment above
   them says never to set in production and which logged every statement and parameter value of a build (about 12 700
   lines of a CI log); both keys are now commented-out options, so the log stays at INFO, and the READMEs and the
   configuration reference still document how to switch them on while debugging. **Upgrade note:** an application that
   copied the example's configuration and relied on the DEBUG query log turns it back on with the two keys.

5. **`system/ai-contract-provider` fails with a meaningful message when the snapshot cannot be built.** `SkillSnapshot`
   was built in a static initializer, so a packaged page that linked an unpackaged file showed its cause once and every
   later use - at startup, and in every test touching the class - reported a bare `NoClassDefFoundError`. The singleton
   is now built on first use and remembers its failure, so every call throws `The AI contract snapshot cannot be built:
   <cause>`, and the link check names the page, the target and the remedy - package the file in the pom's include set,
   `skill/files.list` and the snapshot test's inventory, or drop the link (Eric, 2026-11-20, on the red build of #661,
   the third instance of the failure after #629). **Upgrade note:** none.

6. **No `synchronized` in the Java sources: the last four users take a `ReentrantLock` (Eric's Java 21 rule, re-affirmed
   2026-11-20).** A virtual thread that blocks inside a `synchronized` section pins its carrier on Java 21 (JEP 491 lifts
   that in JDK 24, and the build stays on 21), so the Playground engine's `ReturnChannel` (its delivery, drain, relay
   registration and close), the sync-over-async demo's `StreamProducer` (its shared clients) and the Redis state store's
   `RedisStateConnection` (connect, the transactional consume, shutdown) now hold a `ReentrantLock` with try/finally,
   as the AI contract provider's snapshot accessor does since #661. Test code keeps `synchronized` only where pinning
   is the subject of the test. **Upgrade note:** none.

7. **A failing element of a `for_each` fan-out fails the node with its own status: a later success no longer masks
   it (a field report, 2026-11-26).** `graph.extension`, `graph.task` and `graph.api.fetcher` wrote the node's status
   from every response of a batch, and the platform's fork-join returns a batch's responses in no particular order, so
   the node kept the status of whichever response came last while its error stayed. When that was a success, a run
   without `exception=` stopped at the node but answered HTTP 200 with the error as its body, and a handler was
   entered with `error.code` 200. The node now carries the status and error of the first failing element in list
   order, whenever the elements ended. Beside it, in the same loops: an element that did not answer within the node's
   deadline was left out without a status or an error, and is now a 408 as for a single call; the aggregated result
   was in list order only between batches, and now follows the source list as the pages say; the `output[]` mappings
   ran on a failed fan-out, and are skipped as the pages say; a failed element of a fetcher mapped the previous
   element's response again, and now maps nothing; and a fetcher's after-features receive each response with its own
   request. The batch that holds a failing element runs to its end and no further batch starts; a warning names the
   element and how many did not start. A fetcher with several `dictionary[]` items, called one after the other, had
   the same masking: it now stops at the first item that fails, and `{node}.target` names that item. Covered by
   `ForEachFailureTest`, eight tests that each failed before the change, with four sentences of the command reference
   pinned to them in the claims registry; the command reference, the skills reference and the three skills' help
   pages state the rule, and the Playground bundle is regenerated for the help pages. **Upgrade note:** a graph
   whose `for_each` node meets a failing element may answer differently, because the failure is now always reported:
   without a handler the run aborts with the element's status where it sometimes answered 200, a handler reads the
   element's status in `error.code`, and the elements of later batches are not called. A graph that needs the
   remaining elements to run after a failure lets each element handle its own: run it in a sub-graph whose
   `exception=` handler answers with the element's outcome, and inspect the results after the node.

8. **A text value in a `graph.math` number expression is one number, never more expression (a field report).** A
   `{selector}` is rendered into the statement before it is parsed, and in a number expression - a `DECIMAL`, or a
   `COMPUTE` or `IF` without a comparison or boolean operator - a text value was inserted as written, so the
   evaluator read it as part of the expression. A date written as ISO text computed as a subtraction (`2025-07-15`
   gave `2003`), a later date compared as the earlier one inside a `DECIMAL` ternary test, `2*3` gave `6`,
   `max(1,2)` gave `2`, `PI` gave 3.14159 in a `COMPUTE`, a value carrying `>` turned a `COMPUTE` into a boolean, and a
   value with a comma changed the number of a function's arguments - each without an error; a value that did not
   parse failed with HTTP 500. A boolean expression (`CONDITION`, or an `IF` or `COMPUTE` with a comparison) quoted
   text and was correct. Now each value is checked where it lands, as a JSONPath source already does (ADR-0031): in a
   number expression a text value is the one number it spells, in any form the dialect reads as a number literal
   (`100.25`, `-5`, `.5`, `1e3`, `007`), and any other text fails the statement with HTTP 400 naming the selector
   and not the value (`Not a number: input.body.date in '...'`); inside quotes the author wrote
   (`'{input.body.date}' >= '{policy.start}'`) a value is the text of that literal, with its quotes and backslashes
   escaped, in every statement; next to a `.` a text value must be a name or digits; and whether a `COMPUTE` yields a
   number or a boolean is decided by the statement as written. `true`, `false` and `null` as text keep their meaning.
   The rendering is `ExpressionSource`, used by `COMPUTE`, `DECIMAL`, `CONDITION` and `IF`; `RESET`, `DELAY`, jump
   targets and `MAPPING` sources are unchanged. Covered by `ExpressionSourceTest` (11) and `TextValueStatementTest`
   (8, five of which failed before the change), with three sentences of the skills reference pinned to them in the
   claims registry; the skills reference, the command catalog and the `graph-math` help page state the rule, and the
   Playground bundle is regenerated for the help page. The engine's 312 earlier tests pass unchanged. **Upgrade
   note - READ:** a graph that computed with a text value that is not one number now fails at that statement instead
   of answering a number: a date, a code or an identifier in arithmetic, an empty string (it read as nothing, so
   `{a} - {b}` gave `-b`), or text holding an expression such as `1/3`. Send a number, or text that spells one; compare
   text inside quotes or in a `CONDITION`; and assert a caller's types with `f:validate`. Text that spells a number
   computes as before.

9. **A `COMPUTE` with a ternary computes its branch's value, as a `DECIMAL` does (the maintainer's ruling,
   2026-11-27).** A `COMPUTE` whose text carried a comparison or boolean operator was a boolean statement whatever
   else it held, and a number it computed was read as its truth: `COMPUTE: fee -> {a} > {b} ? 100 : 50` stored `true`
   for either branch, and `... ? 100 : 0` stored `true` or `false`, without an error, while the same expression in a
   `DECIMAL` stored `100` or `50`. Now a statement that carries a ternary - a question mark outside a string literal
   - is a number statement in a `COMPUTE` as it is in a `DECIMAL`: it stores the branch's value; the comparison
   belongs in the ternary's test; a text value must spell one number or be written inside quotes (Fixed 8); and a
   boolean result fails by name (`Boolean result where a number was expected`), a boolean being stored with
   `CONDITION`. A `COMPUTE` with a comparison and no ternary stays a boolean statement, and a ternary whose test is a
   bare boolean already computed its branch's value. The test is `ExpressionSource.hasTernary`. No graph, fixture,
   tutorial or guide of this repository held a ternary in a `COMPUTE`. Covered by `ComputeTernaryTest` (5 tests over
   three fixtures `unit-test-compute-ternary*`, four of which failed before the change) and a unit test of the
   ternary test, with one sentence of the skills reference pinned in the claims registry; the skills reference, the
   command reference, the command catalog, the AI agent guide's checklist and the `graph-math` help page state the
   rule, and the Playground bundle is regenerated for the help page. **Upgrade note - READ:** a graph that read the
   result of a `COMPUTE` with a comparison inside a ternary as a boolean now reads a number. An `IF` over that result
   alone takes the same branch as before for a zero and a non-zero value; a response carries the number where it
   carried `true` or `false`; a comparison of the result with `true` fails by name. A ternary whose branches are
   booleans moves to a `CONDITION`. A text value in such a ternary's test that is not a number is written inside
   quotes.

10. **A local SonarQube and IDE inspection round before the release (2026-11-29): code smells closed; no behaviour
    change.** In `HotDeployment` the two private records that held byte arrays hold a `FileContent`, a value that
    compares by content, so a record's equality no longer depends on array identity; reading a file that is absent
    answers an empty `Optional` instead of a null array; a log statement's arguments are computed before the call; the
    record of a deployment is built once; and the two scans of the hot folder share one listing and one message.
    `GraphModelValidator`'s description of the `ttl` node parameter is back on `validateNodeTtl`, the method it
    documents, and names `graph.js` as the code does. In the test scope: a registry lookup that may answer null is
    checked before it is used; unchecked casts sit behind one helper each and `HotDeployEndpointTest.graphs` is
    `@SafeVarargs`; helper parameters that always held one value are constants; `PlanAssistantTest` and
    `AgentToolsGraphsTest` split their two longest scenarios by stage, each stage a test of its own under the limit
    of 25 assertions, with every assertion kept; an `assertEquals` on the calls a mock recorded reads expected first
    through `MockAgentTools.recordedCalls()`; and `ResettableRedisBackendTest` waits until the client has seen the
    closed connection before it sends the command that must time out - sent earlier, the command could fail with the
    socket's own exception, a race that showed once under load. Javadoc and comments are reworded where the IDE's
    grammar check asked, and two of its suggestions that changed the meaning are not taken. **Upgrade note:** none.

11. **The Playground's web bundle ships the license notices of the open-source packages compiled into it.** The
    bundle in `system/minigraph-playground-engine` (`public/assets/`) compiles in 92 npm packages of other parties -
    React, React Flow, react-markdown, react-router and what they bring in - under the MIT, ISC and BSD 3-Clause
    licenses, each of which asks for its copyright and permission notice to accompany every copy. The minified
    chunks carried none, and neither did the engine's jar. The webapp build now writes them to
    `public/assets/THIRD-PARTY-LICENSES.md` (Vite's `build.license`), one entry per package with its version, its
    license and the license text, and the file is packaged in the jar beside the chunks. The module's README credits
    the packages and the browser-tab icon, the License section of the root README points to the notices, and
    `BundleNoticesTest` fails when a package that the bundle's source maps name has no entry, since nothing in CI
    builds the webapp. No chunk and no page changed: the Playground is byte for byte the one of the previous build.
    **Upgrade note:** none - an application that repackages the engine's jar carries the notices with it; one that
    copies the bundle's files out of the jar copies `THIRD-PARTY-LICENSES.md` with them.

12. **The Playground webapp builds with React Router 8.5.1 - three advisories closed (#698).** React Router 8.3.0 was
    affected by GHSA-2rq8-3rm6-2w8f (high: a denial of service through unbounded route-manifest path expansion while
    a server renders a document), GHSA-qhgm-jj2j-75wj (high: prototype pollution through the vendored turbo-stream
    deserializer) and GHSA-mjj8-rxh9-q8f5 (medium: cross-site scripting through the attributes of a meta refresh);
    8.5.1 fixes all three. The first and the third are in the router's server rendering, the second in its decoding
    of framework data. The Playground uses the client-side router alone - `BrowserRouter`, `Routes`, `Route`,
    `Navigate`, `NavLink` and `useNavigate` - defines no loader, fetches no route data and renders nothing on a
    server. A dependency scanner reads the lock file all the same, which named the affected version, and the bundle
    in the engine's jar was built from it. The bundle is rebuilt for both engines: the router chunk, the index chunk
    that imports it and the entry page change, every other file is byte for byte the previous build, and the notices
    file names React Router 8.5.1. The router's new dependency, `@remix-run/route-pattern`, is not compiled into the
    bundle, so the notices stay at 92 packages. In a Chromium browser the rebuilt and the previous bundle behave the
    same at every step: the two routes, the Tools menu's links and their active state, back and forward, the
    fallback for an unknown route, and *Send to JSON-Path*, the one call of `navigate`. Both engines.
    **Upgrade note:** none.

### Documentation

1. **The mini-scheduler's MongoDB worked example says where the job's `_id` comes from.** An upsert builds the
   document it inserts from the filter's equality conditions, so `Filters.eq("_id", name)` names a new record after
   the job, which is how the first firing creates it and why a peer's second insert is refused; a filter without that
   equality would insert under a new `ObjectId` every time and let every instance win. In the mini-scheduler README
   and the user guide.

2. **`oversize.http.response.header` is documented under HTTP Client, where it belongs.** The configuration reference
   listed it under Server, but the key governs the built-in async HTTP client's reading of a downstream API's response
   headers (8 KB by default, 16 KB with the switch), not the headers the application serves. The entry now says what
   fails without it, that it applies to every downstream call, and that it was added in v4.3.61 for a third-party
   service with large headers. **Upgrade note:** none - a documentation move.

3. **The example and extension scripts name Node.js 26 LTS, and the workflows' actions leave Node 20 (the twin of
   mercury #418).** The READMEs and script headers that said "Node.js 18+" (`kafka-demo`, `lambda-example`,
   `sync-over-async-demo` and `api-playground`) name Node.js 26 LTS as the version to use and keep 18 as the minimum;
   Node 18 and 20 have reached end of life. The AI companion broker keeps "Node.js >= 22" and the webapp's build guide
   "22.12 or newer", since both name a maintained line. In CI, `actions/checkout`, `actions/setup-python` and
   `actions/upload-artifact` move to v7, `actions/setup-java` to v6 and `gradle/actions/setup-gradle` to v5, the releases
   that declare the Node 24 runtime: GitHub's runners have retired Node 20 for actions, and Node 24 is the newest runtime
   an action can declare. `setup-gradle` stops at v5 because v6 places the action's caching under Gradle's Terms of Use.
   **Upgrade note:** none - documentation and CI only; no script changes behaviour.

4. **The guides document REST automation in the language packs (RFC-0018).** The polyglot guide gains the
   application-server half - with `rest.automation: true` a Python or Node.js pack serves the engines' `rest.yaml` in
   front of its functions: what a pack serves (the Rust engine's subset with Java parity, the bounded upload, streaming
   entries, the authentication function and the `session` map, the default entries), what it refuses by name (a flow
   binding, the HTTP relay, the A/B dual service) and what it defers, with the packs' own extensions as the worked
   examples. The REST Automation guide, the grammar and the REST AI agent guide say the same from the engines' side -
   a section on the language packs, a note under the binding modes and a pre-write checklist for a pack's `rest.yaml`;
   `llms.txt` and `system/AGENTS.md` point at them. Each pack's documentation site gains its own REST Automation guide
   in the same change set (mercury-python and mercury-nodejs). RFC-0018's resolution records step 2 (mercury-nodejs
   #146), the first adopters (mercury-python #87, mercury-nodejs #148) and the one departure from the proposal (the
   engines' catalog is not loaded as a fixture in the packs; the shared vector file is the drift guard).
   **Upgrade note:** none.

5. **Hot deployment driven live on both engines, and the guides corrected from the drive (RFC-0017, WP5 and WP6).**
   `docs/test-reports/hot-deploy-live-drive.md` records the Java and the Rust Playground engines on one hot folder:
   negative controls first, the Deploy view, the two scripts, a replace, an undeploy, a restart, a set reaching a
   language-pack sidecar through `server.url`, and each engine converging on the other's deployments with no poll.
   Three corrections: a switch that is off leaves the function unregistered and REST automation skips its entry, so the
   URL answers 404 (the 503 the guides promised is a switch on with the folder refused - the configuration reference,
   the AI agent guide, `help deploy`, the scripts' README and the scripts' hints now say so); bytes altered inside a
   well-formed package pass the strict read, so the digest header is the check (the AI agent guide); the provider
   named by `server.url` must publish the function, since the Event API serves public functions only and a private one
   answers 403 (the skills reference and the AI agent guide). The Playground's **Tools** menu gains **Graph set
   deployment**, which opens the packaging panel straight in its Deploy view, so deploy and undeploy are one click from
   the menu like the other tools. **Upgrade note:** none - documentation, the scripts' messages and a menu entry.

6. **RFC-0017 promoted to ADR-0038 - hot deploy and undeploy of graph sets.** The ledger's entry records the decision after
   the live drive: the set as the unit, named after its one main graph with private subgraphs; manifests own their ids
   and one hot set owns an id; one swap per deployment; the record as the allowlist and revision marker, converging
   several instances on demand; the digest header as the integrity check; two switches off by default with the
   functions optional, so a switch off leaves the entry unserved (404) and 503 means the folder was refused; `server.url`
   on a task-consuming node, the provider's function public; the Deploy view and the scripts as clients of the same
   entries. ADR-0011 is marked amended (deployment is explicit and gated, no longer restart-scoped) and ADR-0027 extended
   (the set as the run-time unit). **Upgrade note:** none - a ledger entry.

7. **The agent tools page documents the ingest label and its index (mercury-python #89, mercury-nodejs #150).**
   `graph.ingest` in both packs finds a node by an index on its key: every node it writes carries the label
   `_Ingested`, and one uniqueness constraint on `(:_Ingested {key})` gives the index, where a match on `key` without
   a label read every node of the database (150 relationships on a graph of 180,000 nodes: 9.6 s before, about 30 ms
   now). The page states the label, the constraint, how the first ingest prepares a graph written before the label,
   the three refusals that name their repair (409, 503, 408) and what a database other than Neo4j is left to do. The
   separator that closes this section had two entries below it and is back at its end. **Upgrade note:** none here -
   the packs' CHANGELOG entries carry the READ note.

8. **The AI agent guide's checklist carries the rule for text in a number expression.** The skills reference and the
   `graph-math` help page state it since #683; the checklist, the page an AI author reads first, did not. Its new
   item: in a `DECIMAL`, or a `COMPUTE` or `IF` without a comparison, a text value must spell one number, and a
   date, a code or an identifier is compared by writing its selector inside quotes or in a `CONDITION`. It also says
   what quotes do: they make a string, so two strings that are both canonical numbers still compare as numbers,
   while a zero-padded code compares as text. Pinned in the claims registry to `TextValueStatementTest`, which
   gains the two cases. **Upgrade note:** none - documentation and a test.

9. **The guides recommend YAML 1.2.2 for every YAML file, without the additional syntax of YAML 1.1 (the
   maintainer's ruling of 2026-11-29).** The Java engine's reader (SnakeYAML 2.7, measured through `ConfigReader`) is
   a YAML 1.1 reader: it takes `yes`, `no`, `on` and `off` as booleans, `010` as octal 8, `16_000` as 16000, `1:30`
   as 90, `0b101` as 5, an unquoted date as a moment written in the JVM's time zone, and the merge key. The Rust
   engine reads YAML 1.2, and the Python and Node.js language packs do from their 4.12.31, so a file that uses
   those forms reads one way in a Java application and another way in the other runtimes. The Configuration
   Reference gains *Writing a YAML file: YAML 1.2.2*, with what to write and what not to write; the AI developer
   guide's invariants, the pre-write checklists of the REST and the Event Script AI agent guides, the two
   machine-readable catalogs' invariants and `llms.txt` carry the rule, so that an AI assistant meets it before it
   writes a file. The Java reader and its library are unchanged. In this list, the second entry numbered 6 is now 7
   and the one after it 8. **Upgrade note:** none - documentation. A file that uses a YAML 1.1 form reads as
   before in a Java application; rewrite it by the table when the Rust engine or a language pack must read it too.

10. **The agent tools page says what bounds a tool and how a URL and a setting are read (the twin of mercury-python
    #92 and mercury-nodejs #153).** The packs' loose-ends round changes three things a reader of the page meets. A
    `file.search` by regular expression runs outside the pack's own loop and is ended at the new
    `tools.file.search.timeout.ms` (10 s) with a 408, and a list or a search looks at 20,000 entries of the workspace
    at most. A URL is read by the tools' own rules, the same in both packs, written back in one form and refused by
    name otherwise, with `robots.txt` read by the tools' own RFC 9309 reader. And a `tools.*` setting that is no whole
    number or no switch stops the pack's start by the key's name. The configuration table gains the key. **Upgrade
    note:** none here - the packs' CHANGELOG entries carry it. The page describes the packs as of their 4.12.31.

11. **Three more proposals are decisions: ADR-0033 the agent loop, ADR-0035 the transcript audit store and ADR-0036
    the essential tools for agent loops.** Each was promoted from its RFC after a live drive through both language
    packs: RFC-0011 on 2026-11-14 (`llm.run` in the engines maps tool names to routes; the model turns and the MCP
    bindings are the packs'), RFC-0012 on 2026-11-17 (every model turn recorded by the pack's helper, off the turn's
    path, in a store with a published schema) and RFC-0013 on 2026-11-18 (a tool is built into the packs with a
    published catalog row, or bound from a product's own MCP server by recipe). With ADR-0034 (Changed 1), ADR-0037
    (Removed 1) and ADR-0038 (Documentation 6) the ledger gains six entries in this release. The register gains
    RFC-0012 to RFC-0018; four stay open, each built in the language packs under its proposed defaults: RFC-0014
    (ask a person), RFC-0015 (a single `llm.chat` call in the audit store), RFC-0016 (attachments on a single call)
    and RFC-0018 (REST automation in the packs). **Upgrade note:** none - ledger and register entries.

12. **Three guide pages for the agent work the language packs carry.** *Built-in Agent Tools* (`agent-tools.md`):
    the twelve tools of a pack's `extensions/agent-tools` - files inside one workspace, the web inside an allowlist
    of sites, a knowledge graph inside one database and a clock - each with its configuration, its catalog row, its
    refusals and its limits (Documentation 7 and 10 are later changes to this page). *Tools from MCP Servers*
    (`tools-from-mcp-servers.md`): recipes that give an agent loop a tool an existing MCP server already provides -
    Git, Time, Fetch, Filesystem, Neo4j's Cypher server, GitHub's hosted server and Playwright - each with the
    server entry for a pack's MCP binding, the input-schema digests the binding pins and a catalog row rewritten
    for the graph. *Transcript Audit Schema* (`transcript-audit-schema.md`): the published contract of the
    transcript audit store, so an installation can query it by transaction, by request and by time, and implement
    the same contract on its own database. **Upgrade note:** none.

13. **Four more records of live drives, and the agent-graph pages point at the Rust twin.**
    `agent-loop-trace-lineage.md`: the loop's trace is continuous from the engine into both packs' LLM helper and
    MCP binding, after the packs left the records a callee leaves. `agent-tool-use-live-drive.md`:
    `diagram-assistant` on the MCP binding as reshaped on 2026-11-16, a `preload` function per tool.
    `transcript-audit-live-drive.md`: every model turn of `order-assistant` recorded in PostgreSQL through both
    packs, an outage repaired by the sweep, and a resume served by the other pack. `agent-question-ui-live-drive.md`:
    the React UI of the agent-question app through both packs' backends and sign-in against a Keycloak development
    issuer. The Playground example's README and its graph README name the Rust Playground example as the twin that
    runs the same agent graphs. **Upgrade note:** none.

---
## Version 4.12.30, 11/5/2026

Lock-step with the Rust port, which catches up from 4.12.27 to this release with every common feature since: the agent
loop `llm.run`, the asynchronous `graph.extension`, progress events, the aborted-flow record, the panel name and the AI
companion broker (the mini-scheduler excepted, which Rust does not have). The Minigraph Playground panel takes its name
from `playground.panel.name`, a field installation's request (Added 1). The Playground session broker is now the AI
companion broker, kept once, in the starter template, and it can subscribe to a session a human opened first (Added 2,
Changed 1); the AI agent guide leads with the recommended way to start a human-AI collaboration (Documentation 1), and
`websocket.idle.timeout` is documented in seconds, as the engine reads it (Documentation 2). **Upgrade notes:** a command
or a note that names `scripts/playground-session-broker.mjs` names `scripts/ai-companion-broker.mjs`, run from
`templates/starter-graph` (Changed 1); a `websocket.idle.timeout` written as minutes is multiplied by 60
(Documentation 2).

### Added

1. **The Minigraph Playground panel takes its name from `playground.panel.name`.** A field installation asked to name
   its panel: `-Dplayground.panel.name='My Awesome Dev Dashboard'`, or the same key in `application.properties`, renames
   the heading in the Playground's top-left corner. Without it, or with a blank value, the panel reads `Minigraph
   Playground` as before; the browser tab's title and the JSON-Path playground keep theirs. The engine's home page
   function (`get.index.html`) writes the name, escaped for HTML, into a `playground-panel-name` meta tag of the page it
   serves in dev mode, and the web app shows it in place of its built-in title; the Playground bundle is rebuilt for it.
   **Upgrade note:** none. A page served with the tag empty keeps the default name; the Rust engine adopts the property
   in the same release (mercury #407).
2. **The AI companion broker can subscribe to a session a human opened first.** `POST /subscribe` with
   `{"sessionId": "ws-..."}` makes the broker's own session a subscriber of that primary session, as `session subscribe`
   typed in a browser would; the companion endpoint still refuses topology commands. The broker's session then holds a
   copy of the shared draft, and when the human's session closes, the engine frees it as a primary that keeps the
   work-in-progress, so the agent hands its id over and the human recovers the work by subscribing to it. `GET /session`
   now also reports `subscribedTo` (the primary the broker's session mirrors) and `subscribers` (the sessions that mirror
   it), read from the engine's own topology lines. **Upgrade note:** none; the other calls are unchanged.

### Changed

1. **The Playground session broker is the AI companion broker, and only the starter template carries it.**
   `scripts/playground-session-broker.mjs` is now `scripts/ai-companion-broker.mjs`, named for what it is rather than
   for a word that also means a Kafka or message broker. The `minigraph-playground` and `distributed-cache-example`
   examples no longer carry copies: their `scripts/README.md` runs the template's
   (`node ../../templates/starter-graph/scripts/ai-companion-broker.mjs --target ...`). **Upgrade note:** a command or a
   note that names the old file names the new one; a project copied from the template earlier keeps its own copy, which
   works as before.

### Documentation

1. **How to start a human–AI collaboration (the AI agent guide's new *Start a collaboration*).** The recommended way,
   from demos with team members and field engineers: the human starts the application in a terminal to see its log, the
   agent starts a persistent WebSocket connection with the AI companion broker and hands over `session subscribe {id}`,
   and the two collaborate with the agent holding the primary session, which never times out. A browser tab that the
   browser throttles in the background is closed at the idle timeout (`websocket.idle.timeout`, 60 seconds by default);
   the human reloads, subscribes again and recovers the work-in-progress in full. A second path covers a session the
   human opened first. The session grammar (`command-reference.md`, `minigraph-commands.json`) and *Playground and
   companion* now state what the topology does to the draft: joining copies it, a closed primary leaves each subscriber
   a primary that keeps it, and recovery is subscribing again.
2. **`websocket.idle.timeout` is in seconds, as the engine has always read it.** The configuration reference said
   minutes; `WsRequestHandler` expires a connection after that many seconds (floor 10) and closes it with "Idle for N
   seconds". **Upgrade note:** none; the engine's behaviour is unchanged, and a value written as minutes should be
   multiplied by 60.

---
## Version 4.12.29, 11/4/2026

Java only. The agent loop, `llm.run`, arrives in the new opt-in module `extensions/agent-loop`, with a question for a
person in its tool catalog (Added 1 and 2), and a graph run gains an asynchronous `graph.extension` and progress events
for the caller that watches it (Added 3 and 4, RFC-0011). The mini-scheduler's state resolver picks one instance with a
conditional claim keyed on the asking instance's origin id, `_origin`, which replaces 4.12.28's `_firing` (Changed 2,
Documentation 1). The scheduler has a user guide (Documentation 2), and its example keeps its records in MongoDB, with
`helpers/mongodb-standalone` for a test drive without Docker (Added 5). An aborted flow whose caller cannot be told is
now closed (Fixed 1), and a code-quality round from an IDE scan of the whole reactor makes `TargetRoute` a record
(Changed 3). The Rust port stays at 4.12.27: it has no mini-scheduler, so this round has nothing for it to catch up, and
the RFC-0011 work reaches it when the AI SDLC epic is complete. **Upgrade notes:** a state resolver that stores or
compares `_firing` reads `_origin` instead (Changed 2). A resolver for more than one instance claims the job in one
conditional write in `expires`: one that only reads its record runs a job twice when two instances ask within moments of
each other, and one that holds a record lock while it answers makes the other instance wait into the scheduler's timeout
(Documentation 1). An application that calls `getManager()` or `isCloud()` on a `TargetRoute` calls `manager()` or
`cloud()` (Changed 3). CompileGraph refuses a blank `progress` and an input mapping to `header.x-return-path`, and
`graph.progress.*`, `graph.run.socket.reply` and, once the module is added, `llm.run` are reserved route names (Added 1
and 4).

### Added

1. **The agent loop, `llm.run`, in the new opt-in module `extensions/agent-loop` (RFC-0011, build plan step 2).** A
   graph node calls `llm.run` with `graph.task`, giving it a tool catalog held on the graph, a prompt and its
   settings. The loop sends each model turn to `llm.chat`, served by the LLM helper of mercury-python or
   mercury-nodejs (`extensions/llm-helper`, with a transcript store configured), and calls the route each tool's name
   maps to. Before the first turn it checks the whole catalog and that every route is served, so a bad catalog fails
   before a token is spent. It validates each input against the row's schema (a closed JSON Schema subset), applies
   the node's mode to each tool call (`write`, the default, holds a tool marked `write: true` for a person; `auto`
   runs every call; `manual` holds every call; `unattended` refuses a marked write), resumes from the approval block
   with one decision per waiting call, and stops at `max_turns`, at its `timeout`, at a refusal or at a cut-off turn.
   It answers with an envelope a decision node routes on. Settings and their global defaults: `llm.run.max.turns`
   (10), `llm.run.result.limit` (65536), `llm.run.transcript.ttl` (7d), `llm.run.transcript.retention` (0) and
   `llm.run.timeout` (25s, below the graph's default `model.ttl`). The shared vector file `llm-run-vectors.json` (98
   loop cases, 29 schema cases) carries the behaviour to the Rust port. **Upgrade note:** none; nothing changes until
   an application adds the module, and `llm.run` is a reserved route name once it does.
2. **A question for a person in the agent loop's catalog (RFC-0011, section 7.3).** A row with `ask: true` and no route
   lets the model recommend options and carry on with the one a person picks, in the same conversation: the call waits
   in every mode except `unattended` (where it goes back as "nobody to ask"), and the resume's decision `{id, answer}`
   is the call's result. Options that map to the graph's own branches stay a business decision node's.
3. **An asynchronous `graph.extension` (RFC-0011, section 8.1, build plan step 3).** `async=true` starts the target, a
   deployed graph or a flow, and continues to the next node at once, so a graph whose work runs longer than a caller
   waits can answer with an advice (an HTTP 202) while the target runs. The target inherits the business correlation
   ID and runs under its own TTL, or the node's `ttl` when it declares one; nothing comes back, so the deployment gate
   refuses an `output[]` on the node, and refuses `async` on any other skill. `exception=` covers only a failure to
   start: a target that does not exist, or an input the target graph's root `schema` refuses, checked before the run
   starts. With `for_each` the node starts one run per element, `concurrency` bounding how many are active, and checks
   every element's input before any run starts. The end of each run is logged with its status. **Upgrade note:** none;
   a node without `async` runs as before.
4. **Progress events from a graph run (RFC-0011, section 8.4, build plan step 3).** A caller that watches a run gets
   progress events while it goes on, then one terminal event, `result` or `error`: on a REST endpoint with
   `stream: true` as server-sent events (a run that sends none still answers single-shot), on the new WebSocket entry
   `/ws/graph-run/{graph_id}` as text frames (off by default, `graph.websocket.enabled`; `graph.websocket.ttl`, 30m),
   or, for any other entry, to the route its `x-return-path` header names when `return.path.routes` declares it (a
   prefix entry ends with `*`; a bare `*` is refused at startup). A node opts in with `progress=<text>`: the engine
   sends `node.start`, a `graph.task` function gets the node's relay route as `x-return-path`, and a synchronous
   subgraph returns its events through it. `llm.run` sends `run.start`, `turn.start`, `turn.end`, `tool.start`,
   `tool.end`, `approval.wait` and `run.end` to the route its caller names (seven new loop vectors pin them for the
   Rust port). Events carry names, routes, counts and statuses only, and are not traced. A plain REST request is
   unchanged, and an inbound HTTP `x-return-path` header has no effect. `examples/kafka-demo` adds
   `kafka.progress.publisher`, a return route that publishes each event to a Kafka topic, one run per partition.
   **Upgrade note:** CompileGraph refuses a blank `progress` and an input mapping to `header.x-return-path`;
   `graph.progress.*` and `graph.run.socket.reply` are reserved route names.
5. **The scheduler example on MongoDB, and `helpers/mongodb-standalone` to test-drive it without Docker.** The
   example's state resolver, environment store and job dashboard used local files under `/tmp`, so the example
   served one instance. They now keep their records in MongoDB (`mongodb.uri`, default `mongodb://127.0.0.1:27017`,
   overridable with `MONGODB_URI`; `mongodb.database`, default `scheduler`): one document per job in `job_state`,
   with the job's name as its `_id`, and the active environment in `environment`. `expires` claims the job with the
   MongoDB worked example of the mini-scheduler README (Documentation 1) as the application runs it, so the example
   serves any number of instances. Its demo jobs run once a minute, at seconds 0 and 30, because the 30-second
   window needs a period above 39 seconds. The tests start an embedded MongoDB-compatible server written in Java
   (`mongo-java-server`, test scope), so the build needs no MongoDB, Docker or download, and `StateResolverTest` has
   eight instances ask at the same instant, expecting one winner, 100 times; `-Dtest.mongodb.uri` runs the same
   tests against a real MongoDB. The new helper runs that server on `127.0.0.1:27017` (`mongodb.port`), for
   development and testing in an environment without container support only: it emulates a subset of MongoDB,
   in memory. The MongoDB driver is 5.14.0, set by the `mongodb.version` property ahead of the 5.8.1 that Spring
   Boot 4.1.2 manages, which a dependency scan flags (CVE-2026-88033 in `mongodb-driver-sync`, CVE-2026-18710 in
   `mongodb-driver-core`); the property moves the driver's core and `bson` with it, which a version on the
   dependency alone does not. **Upgrade note:** the mini-scheduler module is unchanged. To run the example, start
   MongoDB or the helper first.

### Changed

1. **A single-shot reply that reaches a streaming HTTP response whose head is already sent is dropped with one
   warning** (`async.http.response`), so the stream's own terminal event ends it. It used to throw an
   `IllegalStateException` (`Response head already sent`) and log its stack trace, which a graph run whose flow timed
   out after it had streamed progress did on every such timeout. What the client receives is unchanged.
2. **The state resolver's parameters name the asking instance as `_origin`, in place of `_firing`.** Every request
   the mini-scheduler sends the state resolver with `expires` and `start` carries the instance's origin id
   (`Platform.getInstance().getOrigin()`), the same for as long as the instance runs and logged at startup
   (`Scheduler instance <origin> - the state resolver receives it as _origin`), so a state record names the instance
   that wrote it. A resolver that claims the job in `expires` keys its claim on it: an instance whose question timed
   out asks again with the same `_origin` and gets `true` again for its own claim (Documentation 1). The per-firing
   `_firing` of 4.12.28 is retired. The warning logged when "not expired" follows a timed-out attempt now says that a
   peer may hold the claim. `ResolverRetryTest` asserts the origin on each retried question and on `start`.
   **Upgrade note:** a resolver that stores or compares `_firing` reads `_origin` instead; a dashboard that filters
   the `_` keys needs no change.
3. **A code-quality round from a local IDE scan of the whole reactor, the old findings included, with one API change.**
   The scan's findings in platform-core, event-script-engine, minigraph-playground-engine, the Kafka modules, the
   connectors, the extensions and the examples are fixed: loops written as streams, a lambda in a test that made more
   than one throwing call, a method above Sonar's cognitive-complexity limit (`AgentLoop.dispatch`), misplaced javadoc,
   nested ternaries, log arguments computed when the level is off, and spellings. Behaviour is unchanged; a list that a
   caller may change, sort or extend stays mutable. **`TargetRoute`, which `EventEmitter.discover(route)` and
   `EventEmitter.getCloudRoute()` return, is now a record:** its accessors are `manager()` and `cloud()`, in place of
   `getManager()` and `isCloud()`. The class was documented as reserved for system use, and nothing in the repository
   called them. `FutureEvent`, used only inside `EventEmitter`, is a record too. **Upgrade note:** an application that
   calls `getManager()` or `isCloud()` on the result of `discover` or `getCloudRoute` calls `manager()` or `cloud()`
   instead.

### Fixed

1. **An aborted flow is closed when its caller cannot be told.** A flow started by `FlowExecutor.launch` with no
   callback, or by an event to `event.script.manager` with no reply-to address, has nobody to tell when it aborts,
   yet `TaskExecutor.abortFlow` sent its error to that missing address. A callback route that is no longer served,
   as when the caller's instance has gone, failed the same way. The send threw before `endFlow` ran, so a flow that
   timed out, or that a missing task route aborted, stayed in the flow registry with its task references. A
   timed-out flow then ran on when its slow task answered, and stayed open for good if the task never answered; a
   flow aborted by a missing route stayed open until its ttl. A flow aborted by a task failure was closed only by a
   second abort, which logged a misleading "Missing routing path" or "Route ... not found" error. The abort now
   sends its error only when there is a reply-to address, as the normal response already did, and logs the abort,
   with its status and reason, when there is none or when the send fails; it then always ends the flow.
   `FlowAbortWithoutCallbackTest` fails without the fix on the timeout and the missing route, for both causes.
   **Upgrade note:** none; an aborted flow whose caller cannot be told logs one error, `Flow <id>:<instance> aborted
   with status <status> - <reason>`, followed by `. Unable to tell <route> - <cause>` when the callback route is gone.

### Documentation

1. **More than one scheduler instance: the state resolver claims the job in one conditional write, with worked
   examples for PostgreSQL and MongoDB.** The mini-scheduler README's *Running more than one instance* replaces
   *Simple clustering*: `expires` claims the job in one write that succeeds only when the window has passed or the
   asking instance holds the claim, on a unique key on the job's name. A read-then-write, a write followed by a
   read-back and a record lock held while the resolver answers each fail, and the README says how. It gives the
   window's bounds - more than 18 seconds plus the database's latency, less than the job's period minus 9 seconds -
   and says that `deferred.start` spreads the instances' questions but does not pick one. Each worked example was run
   with eight instances claiming the same job at the same instant: one instance won every round, on PostgreSQL 18.4
   and MongoDB 8.0. The configuration reference's `deferred.start`, the example's README, both cron files and both
   sample `StateResolver` contracts follow. **Upgrade note:** a resolver for more than one instance whose `expires`
   only reads its record runs a job twice when two instances ask within moments of each other - in a lab, 12 of 240
   firings with `deferred.start` on; move its write into `expires` as the examples do.
2. **A user guide for the mini-scheduler under Operate & integrate.** The scheduler, live in field installations, was
   described only by its module README and the configuration reference's Scheduler section. The new
   [Mini-Scheduler](docs/guides/mini-scheduler.md) guide covers adding the module; how a job runs at each scheduled
   point; the cron file's keys, the rules that reject an entry and the Quartz statement; what a job's function or flow
   receives; time zones; the state resolver's contract, the conditional claim and both worked examples; retries;
   leader election; the active environment and its store; manual runs; the log lines an operator sees; and a
   troubleshooting table. The guide is listed in `llms.txt` and packaged in the AI contract; the configuration
   reference and both READMEs link to it. **Upgrade note:** none.

---
## Version 4.12.28, 11/3/2026

Java only. The mini-scheduler asks a slow state resolver or environment store again after a timeout and records each
timed-out attempt in the application log (Changed 2), every question one firing asks the state resolver carries the same
`_firing` id in its parameters (Added 1), and an environment store that answers an error keeps the active environment
(Fixed 1). The Playground's LLM relay names the helpers' new folder (Changed 1). The Rust port has no scheduler and catches
up in its next round. **Upgrade notes:** before deploying, give a state resolver that claims the job while it answers
`expires` the `_firing` check - it stores `_firing` with its claim and answers `true` again for the same `_firing` -
or a retry after a cold start skips the job, with a warning. A resolver that stores the parameters stores `_firing` with
them, so a dashboard that shows them filters the `_` keys out, and a job's own parameter key that starts with `_` is
dropped, with a warning (Added 1). A function the scheduler waits on answers within 3 seconds once it is warm; a question
now takes up to 12 seconds before the job is skipped (Changed 2).

### Added

1. **The firing id in the state resolver's parameters.** Every question one firing of a scheduled job asks the state
   resolver carries the same id: the parameters the resolver receives with `expires` (which had no body before) and with
   `start` hold it under `_firing`, so a resolver that claims the job while it answers `expires` can tell its own
   retried question (Changed 2) from a peer's. A parameter key that starts with `_` is reserved for the system: the
   scheduler ignores one in a job's own `parameters`, with a warning at startup, and a job's service or flow never
   receives `_firing`. The example's `GET /api/schedule/{name}` filters `_` keys out of the stored record when it reads
   it. **Upgrade note:** a resolver that stores the parameters stores `_firing` with them, so a dashboard that shows them
   filters the `_` keys out. A resolver that claims the job in `expires` stores `_firing` with its claim and answers
   `true` again for the same `_firing`; without it, a retry finds the timed-out attempt's claim and the job is skipped,
   with a warning. A job whose own parameter key starts with `_` loses it, with a warning, until it is renamed.

### Changed

1. **The Playground's LLM relay names the helpers' new folder.** Both language packs moved their LLM helper from
   `examples/llm-helper/` to `extensions/llm-helper/` (mercury-python #46, mercury-nodejs #114), so the `llm.stream.relay`
   503 that the Playground answers when no helper is mapped now reads "start the LLM helper (extensions/llm-helper of
   mercury-python or mercury-nodejs)". The relay's javadoc and the commented start commands in its `event-over-http.yaml`
   follow. **Upgrade note:** none - the route, its status and the rest of the message are unchanged.
2. **The scheduler asks a slow state resolver or environment store again.** At every scheduled point the scheduler
   waits for two answers: the environment store's active environment and the state resolver's `expires`. Each question
   waited 5 seconds once, and a resolver slow at a cold start failed the job with an unhandled timeout. Each question
   now waits 3 seconds and is asked again, up to 3 times (`RetryRequest`); each timed-out attempt is a warning in the
   application log, an answer after a retry is logged too, and only a timeout is retried, never an error answer. When
   no attempt is answered the job is skipped for that firing, with an error and a warning naming it, and the store's
   read keeps the last value, as before; the operator's call that sets the active environment retries the same way.
   `ResolverRetryTest`, `RetryRequestTest` and `ActiveEnvironmentTest.aLateStoreReadIsRetried` fail without the retry.
   **Upgrade note:** a function the scheduler waits on answers within 3 seconds once it is warm; a question can now take
   up to 12 seconds before the job is skipped, against 5 before. A resolver that claims the job in `expires` reads
   Added 1.

### Fixed

1. **An environment store that answers an error keeps the active environment.** `ActiveEnvironment.refresh()` took the
   body of any answer as the environment's name, so a store that threw set the active environment to the error's
   text, and every instance stood by until the next good read. A read now counts only when the store answers 200;
   any other answer is logged and keeps the current value, as a timeout already did.
   `ActiveEnvironmentTest.aStoreErrorKeepsTheCurrentValue` fails without the fix. **Upgrade note:** none.

### Documentation

1. **The LLM helper certification report's reproduce commands start the helpers from `extensions/llm-helper/`.** The
   report's environment rows, which record the drive of 2026-10-01, keep the folder the helpers lived in then.

---
## Version 4.12.27, 10/30/2026

The field's Snyk gate on 4.12.26 is closed: Tomcat 11.0.27 replaces 11.0.26 and its two critical findings (Fixed 1), with Spring
Boot 4.1.2 and a library round - Vert.x 5.2.2, Caffeine 3.3.1, Gson 2.15.0, Jackson 2.22.4 and 3.2.4, ClassGraph 4.8.199 and
Kafka 4.4.0 (Changed 1 to 7). A mini-scheduler job takes an optional time zone, so its cron statement keeps its local hour when
daylight saving moves the UTC offset (Added 1). In `minimalist-kafka`, a dead-letter copy keeps its record's key (Fixed 3), the
schema codec keeps only the cache Confluent's client lacks (Changed 9), and Guava 32.0.1 leaves the verbose dependency graph
(Fixed 2). In lock-step with Rust 4.12.27, which carries the dead-letter key and the schema caches. **Upgrade notes:** an application whose parent is `spring-boot-starter-parent` moves it to 4.1.2, or sets
`tomcat.version` to `11.0.27` on 4.1.1 (Fixed 1), and sets `caffeine.version` to `3.3.1`, `gson.version` to `2.15.0`, the two
Jackson BOM properties and `kafka.version` to `4.4.0` (Changed 3, 4, 5 and 7); its own `httpcore5.version` may go (Changed 8).
With `schema.registry.cache.ttl` unset, a newly registered `latest` schema version is picked up within 60 seconds instead of 30
minutes; a value still set is passed on as `latest.cache.ttl.sec`, with a warning (Changed 9). A dead-letter reprocessor reads
the original key from the record (Fixed 3). Before giving a scheduled job a `timezone`, check that the state resolver's schedule
column has room for up to 34 more characters and that its expiry window is more than an hour shorter than the job's period
(Added 1).

### Added

1. **A scheduled job's time zone.** A job in the mini-scheduler's cron file takes an optional `timezone`, a region id such as
   `America/New_York`, and Quartz reads its `cron` statement in that zone. A job set to `0 0 9 * * ?` in New York runs at
   09:00 local time all year, 13:00 UTC under daylight saving time and 14:00 UTC under standard time, so the cron file no
   longer needs editing at each changeover when the JVM runs on UTC. An id the JVM does not know rejects the job with an error
   at startup: `java.util.TimeZone` would have read a misspelt region as GMT. The startup log names each job's time zone.
   The state resolver's `schedule` header, which it records for information, carries the zone after the cron statement,
   `0 0 9 * * ? @America/New_York`, so an existing schedule column holds both. `TimeZoneTest` checks the trigger's zone,
   its UTC fire times on both sides of a changeover and the resolver's `schedule`, and fails without the change.
   **Upgrade note:** none for a job without `timezone`: it keeps the JVM's default time zone and sends the cron statement
   alone, as before. Before adding `timezone` to a job, check that the resolver's schedule column has room for up to 34
   more characters, and that its expiry window is more than an hour shorter than the job's period: on the day the clocks
   go forward, a daily job's runs are 23 hours apart.

### Changed

1. **Spring Boot 4.1.2.** The parent of every pom that has one moves from 4.1.1 to 4.1.2 (43), and the starter templates'
   Gradle builds apply the Spring Boot plugin 4.1.2. Boot 4.1.2 brings Spring Framework 7.0.10 and manages Tomcat 11.0.27
   (Fixed 1). Three versions the poms pin explicitly would have held their library below Boot 4.1.2, so they move to Boot's:
   the Reactor BOM 2025.0.7 → 2025.0.8 (34 poms; a BOM a pom imports itself takes precedence over the parent's),
   `httpcore5.version` 5.4.3 → 5.4.4 (8) and `r2dbc-postgresql` 1.1.2.RELEASE → 1.1.3.RELEASE (`reactive-postgres` and
   `pg-example`). `dependency:tree -Dverbose` over the reactor, the lab, `api-playground` and `pg-example` resolves one version
   of each: Tomcat 11.0.27, Spring Boot 4.1.2, Spring Framework 7.0.10, Reactor Core 3.8.8, `httpcore5` 5.4.4,
   `r2dbc-postgresql` 1.1.3.RELEASE and Netty 4.2.19.Final. **Upgrade note:** an application whose parent is
   `spring-boot-starter-parent` moves it to 4.1.2; one that imports the Reactor BOM itself moves it to 2025.0.8.
2. **Vert.x 5.2.2.** `platform-core` declares `vertx-core` 5.2.2, the latest patch release, in place of 5.2.1. Vert.x 5.2.2 is
   built against Netty 4.2.19.Final, as 5.2.1 was, so `netty.version` stays. Every module of the reactor and the lab resolves
   5.2.2. **Upgrade note:** none - an application takes Vert.x from `platform-core`.
3. **Caffeine 3.3.1.** `platform-core` declares Caffeine 3.3.1 in place of 3.2.4. Spring Boot 4.1.2 manages 3.2.4, and its
   dependency management overrides a version that arrives transitively, so with the declaration alone `platform-core` would
   have been the only module on 3.3.1 (40 dependency nodes stayed on 3.2.4). Every pom that sets `netty.version` now also sets
   `caffeine.version` to `3.3.1` (41), and every module of the reactor, the lab, `api-playground` and `pg-example` resolves
   3.3.1. **Upgrade note:** an application whose parent is `spring-boot-starter-parent` sets `caffeine.version` to `3.3.1`,
   as it sets `netty.version`; without it, Spring Boot gives it Caffeine 3.2.4.
4. **Gson 2.15.0.** `gson.version` moves from 2.14.0 to 2.15.0 in the 32 poms that set it and is added to the nine that set
   `netty.version` without it, among them `minimalist-kafka`, `twin-kafka`, `dynatrace-oneagent`, the Redis extensions and
   `sync-over-async`. In 4.12.26 those nine resolved Spring Boot's managed Gson 2.13.2 (20 dependency nodes), not the
   2.14.0 the rest of the reactor declared; every module of the reactor, the lab, `api-playground` and `pg-example` now
   resolves 2.15.0. Gson 2.15.0 deserializes a JSON object into a `LinkedHashMap` instead of its own `LinkedTreeMap`, both in
   insertion order; Mercury's mapper reads numbers with `ToNumberPolicy.LONG_OR_DOUBLE` and tests no map class, so its output
   is unchanged. **Upgrade note:** an application whose parent is `spring-boot-starter-parent` sets `gson.version` to
   `2.15.0`; without it, Spring Boot gives it Gson 2.13.2.
5. **Jackson 2.22.4 and 3.2.4.** `jackson-2-bom.version` moves from 2.22.3 to 2.22.4 and `jackson-bom.version` from 3.2.3 to
   3.2.4, patch releases, in the 40 poms that set them. Every module of the reactor, the lab, `api-playground` and
   `pg-example` resolves one version of each Jackson artifact. **Upgrade note:** an application whose parent is
   `spring-boot-starter-parent` sets both properties, as it did for 2.22.3 and 3.2.3; Spring Boot 4.1.2 manages 2.21.7 and
   3.1.7.
6. **ClassGraph 4.8.199.** `platform-core` declares ClassGraph 4.8.199, the last 4.x release, in place of 4.8.184. Its public API
   is unchanged and it still runs on Java 8 and later. The releases between carry the fixes of a file-by-file audit, among
   them the scan of a Spring Boot 3.2+ or 4.x executable jar through Boot's `nested:` URLs, a scan that never returned when
   started from a thread holding a classloader lock, and a closed `ScanResult` that could unmap a file another thread was
   reading. Behaviour that changed: a scan that stops making progress fails after one minute instead of hanging, the scanner
   runs on the calling thread, and the classpath order follows each classloader's delegation. ClassGraph 5 and 6 are a new
   API; 6 needs Java 25 and 5 covers Java 17 to 24, so the move waits for the Java 25 baseline. Confluent's JSON Schema
   serializer brought ClassGraph 4.8.138, which lost to platform-core's version but stayed in the dependency graph a scanner
   reads; `minimalist-kafka` excludes it, so the reactor holds 4.8.199 alone. **Upgrade note:** none - an application takes
   ClassGraph from `platform-core`, and Spring Boot does not manage it.
7. **Kafka 4.4.0.** `kafka.version` moves from 4.3.1 to 4.4.0 in the 28 poms that set it, the client and the embedded broker of
   `kafka-standalone` alike; Kafka 4.4 adds the optional `bootstrap.resolve.timeout.ms`, whose default keeps the earlier
   behaviour. Kafka 4.4's storage formatter writes the bootstrap snapshot, which carries the feature levels, only into the
   directory it is told holds the metadata log. The embedded brokers did not name one, so a broker formatted by 4.4 started
   with no feature finalized, `group.version` among them, and `group.protocol=auto` resolved to `classic`
   (`GroupProtocolResolverTest` caught it). `kafka-standalone` and the three test brokers now name their log directory as the
   metadata log directory, and `EmbeddedKafkaTest` checks that the snapshot is written; it fails without the fix.
   kafka-clients 4.4.0 ships zstd-jni 1.5.7-17, past the fix for CVE-2026-87823, but Spring Boot 4.1.2 manages kafka-clients
   4.2.2, so the direct `zstd-jni` pin stays, at 1.5.7-17, in `minimalist-kafka`, `kafka-connector` and
   `kafka-standalone`. Every module of the reactor, the lab, `api-playground` and `pg-example` resolves Kafka 4.4.0 and
   zstd-jni 1.5.7-17, and neither lz4 nor snappy, which stay excluded. **Upgrade note:** an application whose parent is
   `spring-boot-starter-parent` sets `kafka.version` to `4.4.0`; without it, Spring Boot gives it kafka-clients 4.2.2.
8. **The `httpcore5.version` override retired.** Eight poms set it because Spring Boot once managed `httpcore5` 5.4.2, which
   carries a Snyk High finding (CWE-770) and reaches every module that resolves Confluent's registry client. Spring Boot 4.1.1
   manages 5.4.3 and 4.1.2 manages 5.4.4, the version the override set (Changed 1), so the override no longer did anything,
   and at the next Spring Boot release it would have held `httpcore5` below Boot's version. It is removed, with its comment,
   from `minimalist-kafka`, `twin-kafka`, `sync-over-async`, the three Kafka examples and the two lab modules; every module
   still resolves `httpcore5` and `httpcore5-h2` 5.4.4. **Upgrade note:** an application whose parent is
   `spring-boot-starter-parent` 4.1.2 may drop its own `httpcore5.version`.
9. **`schema.registry.cache.ttl` retired; the schema codec caches only what Confluent's client does not.** The codec
   fronted Confluent's registry client with a platform `ManagedCache` for lookups by id and for a subject's `latest`
   version, timed by `schema.registry.cache.ttl` (30 minutes). Measured against a counting registry, it saved no request:
   Confluent's client keeps every schema fetched by id for the life of the process, its serializers and deserializers
   never read the `ManagedCache`, and it caches `latest` itself for `latest.cache.ttl.sec` (60 seconds) - so the
   `ManagedCache` only delayed a newly registered `latest` version from a minute to half an hour. Both are gone. The
   cache of a pinned `subject` + `version`, which Confluent's client lacks, stays (`schema.registry.version.cache.ttl`).
   `SchemaCodec.CACHE_NAME` is replaced by `DEFAULT_KEY_PREFIX`, and `ManagedCacheSchemaRegistryClient`'s constructor no
   longer takes the id cache. **Upgrade note:** with neither key set, a newly registered `latest` version is now picked
   up within 60 seconds instead of 30 minutes, at one registry request per subject per minute. An application that sets
   `schema.registry.cache.ttl` (or a prefixed twin: `schema.registry.consumer.cache.ttl`,
   `secondary.schema.registry.cache.ttl`) keeps its value: it is passed to the registry client as
   `latest.cache.ttl.sec`, with a warning at startup, unless the registry client template sets that key; move it to
   `schema-registry.properties` as `latest.cache.ttl.sec` (seconds).

### Fixed

1. **Tomcat 11.0.27 - the field's Snyk gate on 4.12.26 closed.** Snyk reported two critical findings in `tomcat-embed-core`
   11.0.26, an access-control bypass (CWE-284) and a missing step in authentication (CWE-304), and the field's pipeline
   stopped on them. Apache lists seven fixes in 11.0.27 for 11.0.26, three of them Important: an AJP response mix-up
   (CVE-2026-103119), an HTTP/2 request and response mix-up after an error in async processing (CVE-2026-101356), and a
   `JNDIRealm` bind credential check that fails open for SASL mechanisms other than GSSAPI (CVE-2026-101296). `tomcat.version`
   moves to `11.0.27` in every pom that sets it (30, the starter templates and the lab among them), and Spring Boot 4.1.2
   manages the same version (Changed 1). **Upgrade note:** an application whose parent is `spring-boot-starter-parent` takes
   Tomcat's version from Spring Boot unless its own pom sets `tomcat.version`: Boot 4.1.2 brings 11.0.27, and Boot 4.1.1 brought
   11.0.24, so on 4.1.1 set `tomcat.version` to `11.0.27`, as the starter templates do.
2. **Guava 32.0.1 out of the verbose dependency graph.** Confluent's `kafka-schema-registry-client-encryption-tink` and
   `dek-registry-client`, which `minimalist-kafka` brings for CSFLE, declare Guava 32.0.1-jre. It lost to the 33.7.2-jre that
   `minimalist-kafka` declares, so no application ran it, but it stayed in the verbose dependency graph of every application
   that depends on the library, where a scanner reads it. `minimalist-kafka` now excludes Guava from the encryption artifact and
   from its test-scope Tink driver, as it already did from the two serializers. The Guava pin in `kafka-demo`,
   `sync-over-async-demo`, `twin-kafka-demo` and the two lab modules is removed: since 4.12.24 it only rewrote that entry in
   those five builds. `dependency:tree -Dverbose` over the reactor and the lab shows Guava 33.7.2-jre alone. **Upgrade note:**
   none - the resolved classpath is unchanged; an application that pinned Guava to pass 4.12.23 may drop the pin, as 4.12.24
   said.
3. **The dead-letter copy keeps the record key.** The Kafka flow adapter wrote a failed record to its `dlq-topic` without the
   key, so a reprocessor lost it and a keyed record landed on a random DLQ partition. `KafkaRequestPublisher.publishSync` gains
   an overload that takes the key, and the dead-letter write passes the original record's key; a keyless record stays keyless.
   The copy now lands on the partition its key hashes to (murmur2), as on its source topic. `KafkaFlowConsumerTest` checks the
   key and failed without the fix. Both clusters of `twin-kafka` share the path. **Upgrade note:** a DLQ reprocessor reads the
   original key from the record; DLQ copies of one key now share a partition.

### Documentation

1. **The Minimalist Kafka guide, for an application builder.** *Enabling the library* says that Mercury artifacts are not on
   Maven Central, and the new *An application on a Spring Boot parent* says how such an application keeps the versions
   Mercury is built and tested with. *Partitioning strategies* now says that `simple.kafka.notification` publishes every record
   without a key, so per-entity ordering takes an explicit `partition` header; only a dead-letter copy of a keyed record is
   hashed (Fixed 3). The Schema Registry section documents that JSON Schema validation is off by default and that
   `schema.registry.serde.json.fail.invalid.schema=true` turns it on for publishing and consuming, and what a registry outage
   does: Confluent's client retries a lookup that failed on the network or with HTTP 408, 429, 500, 502, 503 or 504 three
   times with exponential backoff and jitter (`max.retries`, `retries.wait.ms` and `retries.max.wait.ms` in
   `schema-registry.properties`), and a decode that still fails, for a schema
   id the instance has not looked up since it started, dead-letters the record as it does a poison message. **Upgrade note:**
   none - a `schema.enabled` binding without a `dlq-topic` drops such a record, so give it one.
2. **The schema notes say which cache answers which lookup.** The Minimalist Kafka guide, the configuration reference and
   the javadoc of `ManagedCacheSchemaRegistryClient`, `JsonSchemaSerde` and `SchemaCodec` credited a `ManagedCache` with
   saving the serializers and deserializers their registry round trips by id, and said its TTL let schema changes be
   picked up. Confluent's client keeps every schema it fetched by id for the life of the process and its serdes read
   that cache (Changed 9 retires the `ManagedCache`). `schema.registry.version.cache.ttl`, the pinned-version cache,
   is now in the configuration reference, and the guide's publish sentence holds only for a flow the Kafka adapter
   started: a publish whose registry lookup fails fails its flow, which the adapter retries and dead-letters only when
   the adapter started it. **Upgrade note:** none - documentation only.
3. **The scheduler's cron-file keys.** The configuration reference said that `yaml.cron` merges the files it lists and that
   `deferred.start` defers the scheduler's startup until it is triggered manually. The scheduler reads the first file that
   exists, so a file in `/tmp/config` replaces the classpath one and lists every job, and `deferred.start` delays each
   scheduled run by a random 0 to 9 seconds. The reference now also says that `deferred.start`, `leader.election` and a
   job's `timezone` (Added 1) are keys of the cron file, not application properties. **Upgrade note:** none -
   documentation only.

---
## Version 4.12.26, 10/26/2026

JSONPath follows RFC 9535 on both engines: an in-house engine, `minimalist-jsonpath`, replaces Jayway JsonPath and takes
`json-smart`, reported vulnerable with no fixed release, out of every dependency tree (Changed 4). An APM agent such as
Dynatrace OneAgent gains a code-level view of every composable-function hop through live invocation observers (Added 7,
ADR-0032). Flows and graphs gain the date plugins `f:addDays` and `f:daysBetween` (Added 8), `reactive-postgres` gains
multi-row inserts and multi-table transactions (Added 1 and 3), and the MiniGraph Playground gains mock model variables, a PNG
export and the graph-set worked example. The ASM, Vert.x and Netty advisories are closed (Fixed 3), and a failed function is
traced as a failure (Fixed 2). In lock-step with Rust 4.12.26, which catches up from 4.12.24 (4.12.25 was Java only).
**Upgrade notes:** read Changed 4 before upgrading - a `$` path outside RFC 9535 now fails when a flow or a graph is compiled,
at startup, and an application that used Jayway or json-smart directly declares them itself. An application whose parent is
`spring-boot-starter-parent` sets `netty.version` to `4.2.19.Final` (Fixed 3). Rename `scheduler.environment` to
`scheduler.environment.name` (Fixed 6; the old key keeps working until then). A dashboard or alert on a trace's success now
sees failed tasks as failures (Fixed 2). Changed 1 and Fixed 8 concern the dev-mode Playground and its companion driver only.

### Added

1. **`PgRequest.insertRows` - many rows in one multi-row INSERT statement (`reactive-postgres`).** A field installation found a
   loop of single-row inserts slow: PostgreSQL executes one statement at a time per connection, so each row paid a round trip and
   a commit. `insertRows(po, table, columns, rows)` writes every row with one `INSERT ... VALUES ($1, ...), ($6, ...)` statement
   and an optional clause makes it an upsert (`ON CONFLICT (id) DO UPDATE SET ...`). A statement carries at most 1000 bind
   parameters - PostgreSQL accepts 65535, but Spring's `DatabaseClient` copies its bindings on every `bind()` call, so a
   statement's cost grows with the square of its parameter count (13108 rows: 22 s at the PostgreSQL limit, 4.1 s at 1000) -
   and a larger set of rows is split into such statements inside one transaction, so the insert stays all or none. Table and
   column names are validated as plain identifiers, and a list or map value is refused. Measured on the module's embedded
   PostgreSQL, 500 rows: one multi-row statement 94 ms, one transaction of 500 statements 249 ms, 500 autocommitted statements
   650 ms. **Upgrade note:** none - a new method.
2. **`examples/pg-example` gains the orders demo - every `PgRequest` method and the `postgres.service` event form.** The example
   showed only the repository pattern and the direct database client. `DemoOrderEndpoint` now drives `insertRows` (one multi-row
   INSERT), `query` with a positional parameter and with named parameters including a list expanded into the `IN` clause, `batch`
   (one statement for many ids in one transaction) and `transaction` (two statements, all or none); `DemoOrderEvents` sends a
   `PgQueryStatement` and a `PgTransactionStatement` to `postgres.service` with the PostOffice. Two demo tables in `pg-schema.sql`,
   seven REST routes, a README section with the patterns side by side, and an end-to-end unit test on the embedded PostgreSQL.
   **Upgrade note:** none - an example.
3. **`PgTransactionBuilder` - several tables in one transaction, all or none (`reactive-postgres`).** The field asked for the
   multi-row insert across tables: rows for table 1, table 2 and table 3 land together or not at all. The builder collects steps -
   `insertRows(table, columns, rows[, onConflict])` per table (the same rules and per-statement cap as `PgRequest.insertRows`),
   `update(sql, values...)` for any single statement and `batch(sql, parameterList)` - and `PgRequest.transaction(po, builder)` runs
   them on one connection in one transaction, answering one row count per step; a failing statement rolls back every earlier one
   and the call throws with the database's reason. `examples/pg-example` shows it as `POST /api/demo/orders/{profile_id}/with-history`
   (orders and their history rows). **Upgrade note:** none - a new class and an overload.
4. **The MiniGraph Playground's dry run mocks model variables (`POST /api/mock/{id}?namespace=model`).** A deployed graph's model
   is partly set before the first node - `model.cid` from the request's correlation-ID header - and a dry run has no request, so
   the console's `instantiate graph` lines were the only way to set a model variable. The mock upload gains a third namespace: a
   JSON object whose keys are model paths (`tier`, `limits.daily`, `items[0]`) sets each as `model.{key}` and leaves the others in
   place; the console confirms with "Mock data loaded into 'model' namespace", in every member's instance of a collaborative
   session. A key with an empty path segment, a bad index or a null value is refused (HTTP 400). The Upload form gains **Model
   variables** rows - a name, a type (text, number, boolean or JSON) and the value - posted after the headers, so a variable the
   author names wins over one a header derives; its labels now read **JSON payload (input body)** and **Input header
   (optional)**. Both engines; the bundle is regenerated for both. **Upgrade note:** none - a new namespace.
5. **The MiniGraph Playground exports the graph as a PNG image.** The Graph tab's toolbar gains an **Export PNG** button. It
   saves the whole graph, not only the part the viewport shows, at zoom 1 with a solid background and 2 image pixels per graph
   pixel, as `<graph-id>.png`. The edges, their labels and the node text are in the image; the minimap, the zoom controls and the
   selection outline are not, and the node cards are drawn without their shadow (Safari paints it as a solid grey block in the
   image). In a Chromium browser the "save as" dialog opens first and the image is rendered after it, and a
   save that fails after the dialog removes the empty file the dialog created. There is no SVG export: the SVG the renderer
   builds keeps the node cards as HTML inside `foreignObject`, which vector editors and office suites show as a blank image. The
   webapp gains one npm dependency, `html-to-image` 1.11.11 (MIT license, no dependencies of its own), pinned exactly because
   1.11.12 and 1.11.13 draw styles wrongly; it is bundled into the Playground's assets in the engine jar. Both engines; the
   bundle is regenerated for both. **Upgrade note:** none - a new toolbar action; a dependency scan of the webapp sees one more
   package.
6. **The MiniGraph Playground engine has a favicon - the Mercury atom.** `public/favicon.ico` holds 16, 32 and 48 px images of
   the white atom that the documentation site and the API playground use, on the API playground's deep purple. It answers the
   `/favicon.ico` request that every Playground page load answered with 404. Both engines. **Upgrade note:** none.
7. **Code-level tracing for an APM agent: live invocation observers (RFC-0009).** An agent such as Dynatrace OneAgent loses a
   request at each hop between composable functions, because Mercury hands the event through its event bus and a per-route queue.
   Platform-core gains a vendor-neutral seam, `org.platformlambda.core.spi`. A live observer is called inline when a function is
   about to run, on the thread that runs it, and when an event is about to be sent; the linkage between hops rides as a tag on
   the event envelope, so it also crosses Event-over-HTTP, and `minimalist-kafka` carries it as `x-mercury-tag-*` Kafka headers
   from `simple.kafka.notification` to the flow adapter. An optional extension uses it, off by default: `dynatrace-oneagent`
   (`dynatrace.oneagent.enabled=true`) brackets each hop with the OneAgent SDK as a linked message, for one connected PurePath
   per request, with each hop named `Topic: <application> - <route>` (`dynatrace.oneagent.destination`). A REST request or Kafka
   message without a trace continues the agent's trace context (`InvocationObserver.traceparent`), so Mercury's trace id is the
   Dynatrace trace id and the span lineage is unbroken. A traced request is observed on every route but the telemetry routes and
   the RPC inbox (`invocation.observer.include`/`exclude`); `invocation.observer.unlinked` is the negative control of a tracing
   check: the route alone becomes a separate fragment, because its reply keeps the caller's tag. Event Script's kick-off event to
   `task.executor` now carries the flow's trace id, so a flow's first task stays linked. **Upgrade note:** none - nothing is
   observed unless an extension is added and switched on.
8. **`f:addDays` and `f:daysBetween` - calendar-date arithmetic in a flow or a knowledge graph.** The field asked for due dates
   and day counts without a composable function. `f:addDays(date, days)` returns the date a whole number of days later (earlier
   for a negative number): `f:addDays(text(2027-01-15), int(15))` is `2027-01-30`. `f:daysBetween(from, to)` returns the whole
   days between two dates as an integer, counting the earlier date out and the later one in, so the same date twice gives 0,
   2027-03-01 to 2027-03-02 gives 1 and 2027-04-10 to 2027-05-11 gives 31; the order of the arguments does not matter and the
   answer is never negative. A date is an ISO-8601 calendar date written exactly as `YYYY-MM-DD`, with no time and no time zone
   (not UTC, not a Unix timestamp), so the answer never depends on where the application runs. A date of another shape, a day the
   calendar lacks (`2027-02-29`), a fractional number of days, a null argument and a result outside the years 0000 to 9999 are
   refused by name. Pinned by the engine-neutral `date-plugin-vectors.json` (65 vectors), the plugin and gate tests and the graph
   fixture `unit-test-date-arithmetic-1`; the graph contract types the results (`string`, `integer`). Both engines: the Rust
   port's twin is its Increment 189, on the same vectors. **Upgrade note:** none - two new plugins.

### Changed

1. **The MiniGraph Playground processes mock headers as a request's headers.** A header uploaded through
   `POST /api/mock/{id}?namespace=header` (or the Upload form's header rows) was stored as written. It is now processed as the
   REST edge and the deployed walker process a request's: every name in lower case (two names that differ only by case are
   refused), CR and LF removed from a value, the business correlation-ID header (`http.correlation.id.header`, X-Correlation-Id by
   default) setting `model.cid` - and, when the upload has none, the header carrying the instance's `model.cid`, as a request
   always does - and `x-iteration-index` setting `model.iteration_index`. The console names each derived value ("model.cid =
   order-1001 (from input.header.x-correlation-id)"). Both engines. **Upgrade note:** a dry run that read a mock header back
   under its written case (`inspect input.header`, or a mapping of the whole `input.header`) now sees the lower-case name; a
   graph reading one header by name is unaffected, since header lookups are case-insensitive.
2. **The MiniGraph Playground's graph view widens a node whose text would wrap heavily.** Every node was 240 px wide, so a node
   with long mapping lines or a long description wrapped each value onto several lines and grew into a tall, narrow column - one
   such node could be taller than the screen. A node now starts at 240 px and widens in 40 px steps, up to 480 px, while its
   property values would wrap onto more than 1.5 lines per row on average; a node of short values stays at 240 px. Every node in
   a layout column takes the width of the column's widest node, so the column stays aligned and the next column starts 120 px
   after it. Example: a node with a skill and six 35-character mapping lines (seven rows) takes an estimated 13 lines at 240 px
   and 7 at 360 px, so it is drawn 360 px wide and 229 px tall instead of 337 px. Thumbnail mode keeps every card at 240 px.
   Both engines; the bundle is regenerated for both. **Upgrade note:** none - a layout change in the dev-mode Playground only.
3. **The Playground's command input states its keys once.** The input box's placeholder repeated the hint printed below it and
   was clipped at the box's edge. It now reads "Enter command", and the hint below uses symbols: "⏎ to send · ⇧⏎ for new line ·
   ↑↓ for history". Both engines; the bundle is regenerated for both. **Upgrade note:** none.
4. **JSONPath follows RFC 9535: an in-house engine, `minimalist-jsonpath`, replaces Jayway JsonPath (RFC-0010).** Every `$`
   path of an Event Script flow or a knowledge graph is now evaluated by `system/minimalist-jsonpath`, written from RFC 9535,
   the IETF JSONPath standard, with no dependency beyond `java.base`.
   - **Conformance and parity.** It passes the standard's compliance suite, all 715 cases. The Rust engine already evaluates
     `$` paths with an RFC 9535 implementation, so both engines now accept the same queries and give the same answers.
     Mercury's result shape and a hyphen in a dotted name (`$.fetcher-ext.result`) are kept, pinned by the Rust engine's own
     cases.
   - **Dependencies.** `com.jayway.jsonpath:json-path`, `net.minidev:json-smart` (reported vulnerable, CVE-2026-113602, with
     no fixed release) and `accessors-smart` leave every module's dependency tree.
   - **Speed.** Evaluation takes about a third of Jayway's time on the repository's paths. Compiled queries are cached.
   - **Evidence.** The differential and the benchmark are in `docs/test-reports/minimalist-jsonpath-differential.md`.
   - **Refused before it runs.** A `$` path outside RFC 9535 is refused when a flow or a graph is compiled. The flow compiler
     drops the task, as it does for any invalid mapping entry, with an ERROR that names RFC 9535 and the position. A graph is
     rejected by CompileGraph, the graph-set packager and the Playground's `run`. The check covers a data mapping's source, a
     simple plugin's `$` argument and a data dictionary's default value. A reference in the path (`{model.key}`, `[model.i]`,
     `{namespace.key}`) is checked by where it lands, and its value is still substituted before the query is parsed. Both
     engines: the Rust engine, which answered such a path with a silent null, refuses it the same way when it is evaluated and
     when it is deployed, and runs the same compliance suite against its RFC 9535 implementation.
   - **A simple plugin's `$` argument reaches the plugin whole.** The argument splitter cut it at a comma inside its brackets
     or a string literal, so `f:length($['a','b'])` or a filter on `'a,b'` failed. It now ends a `$` argument at the first
     comma outside them; every other argument splits as before.
   - **A substituted value cannot change a query's structure.** A reference in a `$` path is still replaced before the query
     is parsed, and its value is now checked where it lands. In a name it must be a key path, names joined by dots, each
     optionally with `[n]` indexes (`items[0].name`). In an index it must be an integer. Inside a string literal the author
     wrote, it is escaped for that literal: its quote, its backslash and its control characters. Bare in a filter, a number,
     a boolean or null is inserted as written, and text becomes a string literal; Event Script keeps text that is already one
     literal (`10`, `true`, `'abc'`) as written, as it always has. A list or a map is never substituted. A value that fails
     its check fails the mapping by name: `Cannot substitute {model.key} into '$.input.body.{model.key}' - '*' is not a key
     path`. The same checks apply to a simple plugin's `$` argument. Both engines, pinned by 39 shared substitution vectors.
   - **Documentation.** The Event Script syntax guide's JSON Path section states the grammar, the result shape, the refusal
     before a flow or a graph runs, a replacement for each Jayway-only form and the checks on a substituted value. The flow
     schema reference, the flow grammar, the knowledge graph's command reference, the Playground's help (`help
     graph-data-mapper`, `help tutorial 8`) and the AI agent guide's pre-send checklist follow it. Seven claims pin the
     behaviour: `json-path-result-shape` and `mapping-source-dynamic-variables` are updated, and five are new. The flow schema
     reference no longer says that a wildcard search yields a map of lists keyed by the last path segment: it yields a list.
     The Playground bundle is rebuilt for both engines to carry the help (`index-CrqpNrFx.js` became `index-D5Sx-GL2.js`; the
     vendor chunks and the stylesheet are unchanged).
   - **Code quality.** The findings of a local Sonar scan are closed in the new code and in the methods it touched in the flow
     compiler, the data mapper, the knowledge graph's validator and skills, and `MultiLevelMap`; none is a behaviour change.

   **Upgrade note (READ):**
   - **Jayway-only syntax is refused,** with an error that names the position. This covers the filter operators `in`,
     `nin`, `subsetof`, `anyof`, `noneof`, `size`, `empty` and `=~`, trailing functions such as `.length()` or `.sum()`, and
     array literals in a filter. The standard's forms replace them: `@.code == 'a' || @.code == 'b'`,
     `match(@.code, 'a|b')`, `length(@.tags) == 1`, `count(@.tags[*]) == 0`. The Rust engine answered these queries with a
     silent null.
   - **Filter comparisons are type-strict:** `'5' == 5` is false.
   - **A path through a present member that is not an array** yields an empty list when it indexes, slices or filters that
     member. Jayway answered not found or failed the mapping.
   - **A union of names** (`$['a','b']`) yields a list, as the guides said; Jayway returned an object.
   - **A slice follows its step and its sign.**
   - **Direct use.** An application that used Jayway or json-smart directly now declares them itself.
   - **Error text.** The error for a bad path now names a reason and a position.
   - **Refused at startup.** A flow or a graph with a `$` path outside RFC 9535 now fails when it is compiled, not at the
     first request that reaches the path. The flow loses that task (`Skip invalid task ... that has a JSONPath not compliant
     with RFC 9535`), and the graph answers 404 (`Rejected graph ... has a JSONPath not compliant with RFC 9535`).
   - **A `{reference}` never holds a JSONPath query.** In a knowledge graph, `{$.input.body.amount}` in a `graph.math`
     expression or a mapping source is refused. Map the value to a model variable first (`$.input.body.amount ->
     model.amount`), then use `{model.amount}`.
   - **A reference directly after the root,** as in `${model.key}`, is refused, because no value can make a query there.
   - **A value that carried query syntax** into a `$` path - a wildcard, a filter, `..` or a quote - now fails the mapping
     instead of changing the query. In a knowledge graph, a text value inside a literal the author quoted
     (`'{model.team}'`) is no longer quoted a second time, so that form now works.
5. **The MiniGraph Playground example deploys tutorials 2 to 14 as a graph set, and an import from a deployed model prints one
   line less (#567).** The example is now the worked example of graph sets (ADR-0027): `tutorial-1` and `support-triage` stay
   loose graphs, and tutorials 2 to 14 deploy as the set `tutorials` (`resources/graph/tutorials.pack`, version 1.0 - the graph
   packager's output for the engine's tutorial files, byte for byte), unpacked into `file:/tmp/unpack`. When `import graph` falls
   back to a deployed graph model, the Playground no longer adds "Please export an updated version and re-import to instantiate
   an instance model" after "Found deployed graph model in {location}": the next line, "Graph model imported as draft", already
   says what happened, and the five tutorial help pages that quote the output follow. The unpack examples in `help package`, the
   starter-graph template's commented manifest and the AI agent guide used a folder under `/tmp/graph`, which the graph-set
   loader refuses because it is the Playground's temporary folder (`location.graph.temp`); they now use `file:/tmp/unpack` and
   state the rule, and the configuration reference's refusal sentence names a folder inside the temporary folder too. The
   Playground bundle is rebuilt. **Upgrade note:** none - an example's deploy layout, one line of dev-mode output and the docs.

### Fixed

1. **The Playground webapp builds with Vite 8.3.5 (Rolldown 1.2.15) - five Vite dev-server advisories closed (#572).** Vite 8.1.5 was
   affected by GHSA-587h-7wmj-h5pm (high: a Windows existence-check bypass in `launch-editor`), GHSA-r825-w8mm-5pxw,
   GHSA-698v-4r3x-3vcv and GHSA-rq7h-c2jc-7f22 (medium) and GHSA-9jrq-w75r-8gcw (low), all in the development server, none in the
   bundle the engine jar ships. The new Rolldown emits a different bundle - every JavaScript chunk changes, the CommonJS interop
   helper among them - so the bundle is rebuilt for both engines; in Chrome and Firefox the rebuilt and the previous bundle behave
   the same (routing, the graph view, the Raw view, the help panel, the command palette, the PNG export pixel for pixel). Both
   engines. **Upgrade note:** none.
2. **A failed function is traced as a failure.** `ProcessStatus.setExecutionTime` reset the success flag, and the worker
   records the execution time after an exception, so the trace record of a failed invocation read `success: true` with no
   `exception` (its `status`, 400 or 500, was right). It affected every record the worker sends itself: a fire-and-forget event, a
   reply-to callback - every Event Script task, which the task executor dispatches with a callback - and a journaled route; an RPC
   was unaffected, because the caller's inbox derives the outcome from the status. The OpenTelemetry forwarder maps `success` to
   the span status, so those failures were exported as OK spans. Since 2024 (the virtual-thread integration). Also, a function
   that handles its own exceptions (`MappingExceptionHandler`) now records its execution time, which was zero. The Rust port was
   not affected. **Upgrade note:** a dashboard, alert or query on the trace log's `success` or on span status now sees failed
   flow tasks and async functions as failures, with their exception message.
3. **Dependency advisories closed - ASM 9.11.1, Vert.x 5.2.1 and Netty 4.2.19.Final.** OW2 ASM before 9.11 allocates memory
   quadratically in `MethodWriter` when a crafted class file carries thousands of overlapping exception handlers, enough to exhaust
   the heap (CVE-2026-110260, 5.5). Event Script's simple-plugin loader reads class files with it. `platform-core` declared ASM
   9.10.1, and `json-smart` 2.6.0 still brought 9.7.1 through `accessors-smart` 2.6.0: Maven built with the direct version, but
   the 9.7.1 node stayed in the dependency graph a scanner reads. ASM is now 9.11.1 and excluded from `json-smart`, and
   `json-path` no longer brings a `json-smart` of its own, so the tree holds one of each. Vert.x core moves from 5.2.0, which is
   reported vulnerable, to 5.2.1. Netty moves to 4.2.19.Final, the version Vert.x 5.2.1 is built against, in every pom that sets
   `netty.version` (38, the starter templates among them). `dependency:tree` over the whole reactor resolves one version of each
   artifact, and none of them carries ASM 9.7.1. **Upgrade note:** an application whose parent is `spring-boot-starter-parent`
   takes Netty's version from Spring Boot unless its own pom sets `netty.version`; set it to `4.2.19.Final`, as the starter
   templates do. An application that pins its own versions of these libraries should move to at least these.
4. **A text value with a backslash keeps it in a knowledge graph's quoted expression.** In a `graph.math` expression (`IF`,
   `CONDITION`, `COMPUTE`), a `{reference}` to a text value is quoted as a string literal, and the quoting escaped the quote
   but not the backslash. The expression lexer reads a backslash as an escape, so `C:\temp` became a tab and a value that
   ended with `\` escaped the closing quote and failed the statement. The backslash is now escaped first. Both engines.
   **Upgrade note:** none - an expression that compared such a value read the wrong text or failed.
5. **A WebSocket session's exception warning names the exception type.** The server's warning logged the exception's message
   only, which for a `NoClassDefFoundError` is a bare class path: `Session ws.766870.1 exception -
   io/netty/handler/codec/http/websocketx/WebSocketCloseStatus`. The server and the persistent client now log the type before
   the message (`exception - NoClassDefFoundError: io/netty/...`), as the serializer loader already does. The Rust engine's
   warning already names the error kind. **Upgrade note:** none - a log line only.
6. **The mini-scheduler's environment name is `scheduler.environment.name`, so it can sit beside `scheduler.environment.store`.**
   A configuration key holds a value or child keys, never both. With both `scheduler.environment` and
   `scheduler.environment.store` set, the reader answered the child map's text (`{store=...}`) for the name, and the application
   failed to start with "scheduler.environment must be one word...". `scheduler.environment` is now a parent only. Its plain value
   is still read, with a deprecation warning. Next to the store, the application refuses to start and asks for
   `scheduler.environment.name`, rather than taking `prod` and running every job on a DR site as well. The scheduler example uses
   the new key. **Upgrade note:** rename `scheduler.environment` to `scheduler.environment.name`; an application that sets only the
   old key keeps working until then.
7. **The application's version comes from its own jar, also under an agent such as Dynatrace OneAgent.** The version came
   from the class loader's first `META-INF/MANIFEST.MF`, and the boot class path is searched first. Under OneAgent, which
   puts its jar there, the startup log said "Application name: oneagentjava.17" and `/info` reported OneAgent's version
   (`1.347.64.20261021-162634`). The manifest is now read from the jar that `java.class.path` names first, the
   application's jar for `java -jar`; a class path that starts with a folder (an IDE, a test run) reads it as before.
   **Upgrade note:** none - `/info` reports the application's own version.
8. **The companion endpoint reports every refusal as a failure, by the engine's own flag.** The synchronous companion
   endpoint (`POST /api/companion/{id}/sync`) decided `ok` by matching each console line against a list of error words, so
   a refusal worded otherwise came back `ok: true` and a driver that trusted `ok` believed the command had worked: `create
   node` on a node the model already holds (`node {name} already exists`), an `import graph` that the importer refused
   after resetting the draft, `import node` of a node the file does not hold, an `export` refused for its root's name, a
   `delete connection` between nodes that are not connected, and `list` or `session` with an unknown argument. The word
   list also failed commands that had worked: `help run`, `help schema` and seven tutorials answered `ok: false` for prose
   that mentions an abort or a "not found". The command service now sends each refusal with an error status, as a traversal's
   abort already was, and the endpoint reports the first such line as its `error`, or the command's own failure when it
   throws past the command service (a malformed JSON command). `import node` from a file that does not exist, and
   `session` with an unknown argument, now say so instead of printing nothing. The WebSocket console shows the same lines.
   Both engines (the Rust port is mercury #394). **Upgrade note:** a driver that sent `create node` to replace a node now
   sees the failure it always was; `update node` replaces a node.

---
## Version 4.12.25, 10/12/2026

The field's quality gate on 4.12.24 passed Snyk and failed Sonar; this release closes every finding of that report - forty code
smells and one bug, none of them a behaviour change - and the field's pipeline has passed on this content (CI, Snyk and Sonar). The
Rust port has no change and stays at 4.12.24. **Upgrade note:** none.

### Fixed

1. **The field's Sonar gate on 4.12.24: forty findings closed, one of them a bug; no behaviour change.** Snyk passed 4.12.24, and
   Sonar's new-code gate failed on eight findings in the graph contract, the scheduler's active environment and the range notation,
   with thirty-one more across the code base in the full report. All are closed. The one bug was in the Kotlin example: a `!!` on a
   header lookup that could throw, followed by a null assertion that could never fire; an Elvis throw replaces both. The rest:
   a constant renamed so a field no longer differs from it by case only (`GraphContract.PURPOSE_KEY`); `mappingSides` returns an
   empty array instead of null; `checkBounds` split into a lower and an upper check; the `active` field of `ActiveEnvironment`;
   three intentional singletons annotated `@SuppressWarnings("java:S6548")`; `FluxPublisher` holds its subscription and custom
   serializer in `AtomicReference`s, which also gives the expiry timer's callback a memory-visibility guarantee it lacked;
   `GraphSet.pack` no longer declares an `IOException` it never threw; `TopicManager.listTopics` loses a dead assignment; the
   concurrent example builds its event list with a stream; the Kotlin example uses `require`, indexed access, a lifted `return`
   and `Unit?` in place of `Void`; lambda parameters named `record` are renamed; and seven prose comments are reworded, because a
   comment line that ends in a semicolon reads as commented-out code to Sonar. The field's rescan found one Blocker left, of this
   round's own making: the renamed `ActiveEnvironment` field `active` differed from the constant `ACTIVE` only by case; it is `current`
   now (#561). Reactor: 249 suites, 1830 tests, 0 failures. **Upgrade note:** none.

---
## Version 4.12.24, 10/12/2026

The field's Snyk gate rejected 4.12.23: Google Guava still resolved to 32.0.1-jre through Confluent's Schema Registry serializers in
every module and application that carries `minimalist-kafka`, because the 4.12.23 pin sat in a `dependencyManagement` section, which
governs one module's own build and never reaches a consumer. This release makes the versions that matter direct dependencies of
`minimalist-kafka` - Guava 33.7.2-jre with its `failureaccess` companion and Tink 1.23.0 - moves to Confluent 8.3.2, and removes Guava
from `platform-core`, which does not use it (item 2). It also carries the range plugins' bounds and refinements that landed after the
4.12.23 tag (item 1), in lock-step with Rust 4.12.24 (Increments 177 to 179). **Upgrade note:** no action for the dependency change
unless an application pinned Guava itself to pass its own gate (the pin may go) or used Guava through `platform-core`'s transitive
dependency (declare it); an application with a range table reads item 1's upgrade note.

### Added

1. **`f:minRange` and `f:maxRange` - the bounds of a range, typed by the notation; quoted text bounds; `f:rangeLookup` checks every
   band when it reads a table and refuses a value that is not a number or text.** A band of a range table is one range written as
   text (`min..max`, the upper bound excluded; `min..` or `..max` leaves an end open), and until now a flow or a graph could place a
   value in a band but not read the band's bounds back. `f:minRange(range, default)` and `f:maxRange(range, default)` return the
   lower or upper bound, typed by the notation: a number written without a decimal point, within the 64-bit range, is a long, any
   other number is its exact decimal as text (`2500.50` - the high-precision rule of `DECIMAL`, where a double would round it;
   `f:double` converts it when a floating-point output value is wanted), a text bound is text as written, and an open end answers
   the optional default, or null when there is none, so the null-source rule leaves a mapping target unset. A null range - the band
   a lookup did not choose, read back through a dynamic key - answers null, never the default: the default belongs to an open end,
   a bound the author placed, while a missing band has no bounds, so the read-back pattern below survives a miss with its targets
   unset. A bound is now one of three kinds: a canonical number, quoted text in single or double quotes (`'0020'`, `"2026-11-15"` -
   compared as written and case-sensitively, the quotes keeping a zero-padded code or a case-sensitive band as text; a quoted bound
   may hold the separator and the other quote character, `"O'Brien"`, never its own) or unquoted text, compared without case as
   before. The three plugins read the notation through one class (`RangeNotation`), so a range is refused by one of them exactly
   when the others refuse it: malformed (a second `..` outside quotes, or a quoted bound holding its own quote character, included),
   given as a list, mixing kinds, or empty - `3..3` holds nothing, because the upper bound is excluded. `f:rangeLookup` checks every
   band when it reads the table, whatever the value (a null value included), where it used to check a band only when the walk
   reached it; the value placed must be a number or text - a boolean, a list or a map is refused by name on every table, where a
   list used to compare as its text and differ by engine; and text orders by Unicode code point on both engines, where this engine
   ordered UTF-16 units, which disagree above U+FFFF. Text compares as written, so a value must be shaped like the bounds - dates
   and times in ISO-8601 order and zero-padded, one UTC offset and one precision throughout - which the guides now state. In a
   knowledge graph a dynamic key reads the band the lookup chose - `f:maxRange(loyalty-tiers.{model.tier}) -> model.tier_to` - and
   a `graph.math` node computes with it (`DECIMAL: to_next_tier -> {model.tier_to} - {input.body.annual_spend}`). Pinned by the
   shared `range-bounds-vectors.json` (62 vectors, byte-identical with the Rust repository, whose twins are Increments 177 to 179)
   and `range-lookup-vectors.json` (55), the fixture `unit-test-range-bounds-1` (a miss included) and the plugin and gate tests.
   Docs: the syntax guide's plugin table, *Range table lookup* and *The bounds of a band*, the flow schema reference, the skills
   reference's *Range tables*, the command reference, the AI agent guide and `help graph-data-mapper` (bundle rebuilt). Shaped by
   two independent reviews: of the first cut (a list band read as text, zero-padded codes, decimal precision) and of the merged
   result (the read-back pattern aborting on a miss, text order above U+FFFF, the quoted upper bound read to the last character, a
   list value compared as text). **Upgrade note:** four things a v4.12.23 table could hold are refused now - an empty, mixed or
   list band anywhere in the table (it used to be checked only when a run reached it), a text band with a second `..` (`a..b..c`
   was read as `a` up to `b..c`), a list band in a text table (it matched silently as its text) and a list, map or boolean value
   (likewise); a text bound that begins with a quote character is now a quoted bound, compared with case. Fix the band or the
   value; no other action.

### Build

2. **Guava 33.7.2-jre, `failureaccess` 1.0.3 and Tink 1.23.0 as direct dependencies of `minimalist-kafka`; Confluent 8.3.2; Guava
   removed from `platform-core`.** Confluent's serializers declare Guava 32.0.1-jre and Tink 1.20.0. In `minimalist-kafka`'s own build
   the managed version won, but Maven's nearest-wins mediation in a consumer - `twin-kafka`, the demos, an application - saw Confluent's
   Guava two levels down and `platform-core`'s three levels down, and picked the old one; the field's Snyk gate reported the High
   finding on it and rejected the release. A direct dependency travels with the library and sits one level below it in every consumer,
   ahead of Confluent's. Guava is also excluded from the two serializer artifacts that declare it and Tink from the three encryption
   artifacts, so one version of each appears in the tree, and `failureaccess` stays explicit at the version Guava itself declares,
   because a curated resolver in the field once dropped the transitive node (4.6.2, `NoClassDefFoundError`). `platform-core` no longer
   declares Guava: nothing in the engine imports it (Caffeine is its cache). The whole reactor resolves one Guava, one `failureaccess`
   and one Tink; `minimalist-kafka` and `twin-kafka` tests pass on Confluent 8.3.2, the CSFLE round trip included. **Upgrade note:** an
   application that pinned Guava itself to pass 4.12.23 through its gate may drop the pin; an application that used Guava only through
   `platform-core`'s transitive dependency declares it itself from this release; no other action.

---
## Version 4.12.23, 10/11/2026

The API playground, in lock-step with Rust 4.12.23 (Increment 175). The graph contract of 4.12.22 gave every graph an OpenAPI 3.0
document on demand; this release adds the tool that makes it useful. `extensions/api-playground` is now a Mercury-branded Swagger UI
page on the Reactive HTTP server alone - no Spring Boot - that loads a graph's document from a MiniGraph application in one dialog
(host, port, graph ID or session ID), from a URL, from a dropped YAML or JSON file or from its own specs folder, and deploys the
loaded document into that folder, asking before an existing file is replaced. The Swagger UI assets are fetched by a script instead
of being carried in the repository, and the page and the sample document are mirrored into the Rust port. The guide page that
documents the contract renders its front matter correctly again, and a test now guards every documentation page's front matter.
A field request closes the round: `f:rangeLookup`, the band-matching twin of `f:lookup`, for eligibility thresholds, tiers and time
windows on both engines (item 4). **No upgrade action** for applications. A developer of the playground reads item 3: the page and its endpoints are on port 8200,
`spring.web.resources.static-locations` is no longer read, the specs folder is `api.playground.specs`, and the Swagger UI assets are
fetched once with the script in the module's README (`mvn clean package` fails at its first step with that instruction until then).

### Added

1. **The API playground fetches Swagger UI instead of carrying a copy.** `extensions/api-playground` used to ask the developer to
   clone swagger-ui and copy its `dist` folder into `src/main/resources/public` by hand. Two equivalent scripts now do it -
   `scripts/fetch-swagger-ui.py` (Python 3.8+) and `scripts/fetch-swagger-ui.js` (Node.js 18+), standard library only: they
   resolve the latest release of github.com/swagger-api/swagger-ui (`--version vX.Y.Z` pins one), download the tag's source
   tarball, extract the `dist` files and nothing else, point `swagger-initializer.js` at the sample `demo.yaml` instead of the
   Petstore demo, and record the fetch in `swagger-ui-version.txt`. The `public` folder is in the module's `.gitignore`, so the
   third-party code cannot be committed and never goes stale in this repository, and `mvn clean package` fails at its first
   step with the fetch instruction when the folder is empty (maven-enforcer `requireFilesExist`). No upgrade action for
   applications; a developer building the playground runs the script once before the first build.

2. **The API playground is a Mercury-branded page around Swagger UI, with four ways to load a document.** Upstream's page asked the user
   to type a URL into its explore bar. The application's own `index.html`, stylesheet and script (tracked; the fetched Swagger UI assets
   live in the ignored `public/swagger-ui` subfolder, so the fetch scripts take upstream's `dist` assets and skip its page) offer: a
   **URL** field (and `?url=` on the page's address); a **MiniGraph** dialog with host, port (default 8085) and a graph ID or a session
   ID, which loads `GET /api/openapi/{graph-id}` or `/api/openapi/session/{session-id}` from a MiniGraph application in dev mode and
   remembers the last values in the browser; a **Specs** list of the specs documents the application serves itself; **Browse** or
   drag-and-drop of a `.yaml`, `.yml` or `.json` file anywhere on the page, parsed by Swagger UI itself; and **Deploy**, which saves the
   loaded document into the specs folder through the new `PUT /api/specs/{filename}` under a name suggested from its source, asking
   before an existing file is replaced (the server answers 409 unless `?overwrite=true`). A status line names the loaded source. The sample document `demo.yaml` now points at the application's own port, so **Try it out** works on it as is. The graph contract
   guide's round trip describes the dialog instead of the explore bar. No upgrade action for applications.

3. **The API playground runs on the Reactive HTTP server alone - the Spring Boot dependency is gone.** The module depends on `platform-core`
   instead of `rest-spring-4`: REST automation serves the page as static content (`static.html.folder=classpath:/public`) and the
   `/api/specs` endpoints on the one port 8200 (Spring's port 8200 and the former REST port 8222 collapse into it). The specs folder
   `api.playground.specs` (the previously unused `api.playground.apps`, renamed) holds a developer's own documents: `GET /api/specs` lists
   its yaml, yml and json files (the specs documents) and the sample document `demo.yaml` (no classpath scanning - the sample is a known
   file), a folder file wins over the sample document of the same name, `GET /api/specs/{filename}` serves either as `application/yaml` or `application/json`, and a
   name must be a plain file name. **Action for a developer who ran the playground before:** the page and the endpoints are now on port
   8200; `spring.web.resources.static-locations` is no longer read - put your own documents in the `api.playground.specs` folder, or
   press Deploy. The same change retires a defect of 4.12.22's module: `GET /api/specs` read the classpath folder as a stream and
   answered `total: 0` from the executable jar; the sample document is a known file and the folder is listed from disk, so nothing
   is scanned.

4. **`f:rangeLookup` - a decision table of bands, for eligibility rules, tiers and time windows (both engines).** `f:lookup` answers which
   rule lists a value; `f:rangeLookup(table, value, default)` answers which band contains it. The table has the decision-table shape, but
   each band field is ONE range written as text: `min..max` runs from `min` inclusive up to but excluding `max`, and an omitted end is
   open, so adjacent bands tile a scale with no gap and no overlap (`gold=10000..25000`, `silver=2500..10000`; the top band
   `platinum=25000..`). The table decides how values compare: when every bound is a number the value must be a number or a numeric
   string and is compared exactly as a decimal (money written as text works; `true` or `abc` fails by name, as `graph.math` does); when
   the bounds are text, values compare as text without case, which is how ISO-8601 dates and times (`same_day=00:00..16:00`) and
   alphabetic bands work; a table mixing the two is refused. A null value, or a miss, takes the optional default. The contract knows the
   plugin's result as a string. Pinned by 37 shared vectors (`range-lookup-vectors.json`, byte-identical in the Rust repository), a
   unit test, and the graph fixture `unit-test-range-lookup-1` on both engines; documented in the Event Script syntax guide, the flow
   schema reference, the skills reference (*Range tables*), the AI agent guide and `help graph-data-mapper` (bundle rebuilt). No
   upgrade action.

### Fixed

5. **The graph contract guide page's front matter renders again, and a test guards every page's.** The published page
   `guides/knowledge-graph/graph-contract/` showed its title, summary, audience and keywords as body text: one colon-space inside the
   unquoted YAML `summary` scalar made the front matter unparseable, and MkDocs keeps unparseable front matter in the document while
   `mkdocs build --strict` says nothing. The summary is rephrased, and `SkillSnapshotTest` gains
   `everyDocumentationPageFrontMatterParses`: every page under `docs/` that opens with `---` must close the block and the block must
   parse as a YAML map with a title, and every page under `docs/guides` must carry one; the Rust port carries the same guard. No
   upgrade action.

---
## Version 4.12.22, 10/9/2026

The graph contract on both engines, and the mini-scheduler's active environment, in lock-step (Rust 4.12.22, Increments 170 to
174). A graph model may now carry its contract as a `schema` property on the root node (the request: `schema.body` and
`schema.header`) and on the end node (the response), in a closed OpenAPI 3.0 vocabulary the gate enforces (ADR-0029): the engine
discovers the data surface the model reads and writes, the declaration wins, a dev-mode `GET /api/openapi/{graph_id}` answers the
OpenAPI 3.0 document on demand, a root `schema` turns on input validation at the root as a step the engine assumes
(`graph.schema.validator`, HTTP 400 with every violation), the Playground's new **Schema panel** edits the contract as rows and its
Upload step takes mock request headers, and the lane is documented with five pinned claims. The mini-scheduler runs its jobs in one
environment of an active-active deployment (ADR-0030): `scheduler.environment` names the instance's environment, the active
environment lives in a data store the application provides and is read at every scheduled point, a standby instance skips a
scheduled job and honours an operator's run. The Kafka service registry ignores its own broadcast echoes. **Upgrade action: read
item 3.** A deployed graph whose root already carries a `schema` property is validated from this release on and refused at the
gate when the property is not the contract's shape; everything else is opt-in - a graph without `schema` and a scheduler without
`scheduler.environment` run as before, and a Layer 3 application that wants the OpenAPI endpoint adds its two `rest.yaml` entries.

### Added

1. **The Playground's mock upload takes request headers.** A graph may read `input.header.*` as it reads `input.body.*` - the
   executor copies the whole `input` of the invoking flow into the state machine - and the console's `instantiate graph` lines
   could seed a header, but the toolbar's Instantiate-Upload-Run step could not. `POST /api/mock/{id}?namespace=header` now loads
   a JSON object of text values as the instance's `input.header` (the names kept as given; the graph reads headers
   case-insensitively, as a real request's), travelling like a command to every member of a collaborative session with the
   console line `Mock data loaded into 'input.header' namespace`; the default `namespace=body` is the existing endpoint; another
   namespace, or a header payload that is not an object of text values, answers HTTP 400. The Upload panel gains an optional
   **Headers** row editor below the JSON editor and posts the rows after the body (headers alone are a valid upload), its hints
   list the input header names the graph references beside the `input.body` paths, the Upload tooltip counts both, and the
   `upload mock data` reply names both endpoints. `help upload` and the Playground guide describe it. Pinned by
   `SessionManagementTest.mockHeaderUploadLoadsEveryMemberInstanceTest` and the Rust twin. No upgrade action: the body endpoint
   and its reply are unchanged apart from a `namespace` field in the JSON answer.

2. **A graph's OpenAPI 3.0 document on demand, and the contract behind it (RFC-0007, WP1).** `GET /api/openapi/{graph_id}`
   answers a minimal OpenAPI 3.0 document of a deployed graph as a YAML attachment named after the graph (`?format=json` for JSON
   inline; `?view=contract` for the derived contract with its evidence, as JSON), and `GET /api/openapi/session/{sessionId}` the
   same for a session's draft, named after its root node; both dev-mode, in the five `rest.yaml` copies. The document holds the
   graph's one endpoint `POST /api/graph/{graph-id}`, its request body and header parameters, the `200` response with its body
   and headers, every status the model stages with `int(N) -> output.status`, the engine's error shape, `info` from the root
   node's `purpose` and the deployed set's version (else the application's), and `servers` from the request's Host header.
   The contract is derived by the new `GraphContract` class in three tiers - the `describe graph` path scan (nesting, the `[]`,
   `[*]` and `[0]` array markers, now reading a JSONPath `$.input.body...` reference too), direct evidence (typed constants and
   wrappers, plugins with a known result, `for_each` sources, `graph.math` results, arithmetic and ordered-comparison operands)
   and one hop through a typed variable or a `graph.extension` target's declared output - and merged with the optional
   `schema` property of the root node (`schema.body` for `input.body`, `schema.header` for `input.header`) and of the end node
   (`output.body`, `output.header`), each part an OpenAPI 3.0 schema object: the declaration wins, a discovered path it lacks is
   kept untyped and flagged, a declared path the model never references is kept and flagged, header names are
   case-insensitive. `describe graph {id}` now prints each path's type, marks a declared-only path, lists the staged status
   codes, says what is declared and points at the document. Query parameters are not part of the graph API (one endpoint for
   every graph), so they are neither declared nor derived. Pinned by the shared vector file `graph-contract-vectors.json` (six
   cases, byte-identical in the Rust repository: the contract view, the document and the describe lines of each) and
   `GraphOpenApiEndpointTest`. No upgrade action: a Layer 3 application that wants the endpoint adds the two `rest.yaml`
   entries.

3. **Input validation by declaration at the root of a graph (RFC-0007, WP2).** When a root node carries a `schema` property, the
   engine validates the request before anything runs - `input.body` against `schema.body` and `input.header` against
   `schema.header`, header names case-insensitively - as the first step at the root of every run, a step the engine assumes with
   nothing written into the node. It invokes the new built-in function `graph.schema.validator` with `{body, header, schema}` the
   way a task node invokes a function: a bad request answers HTTP 400 with every violation in one message (`Input validation failed
   - input.body.amount: expected number, got string; input.header.X-Api-Key: required`, ten violations and the rest counted), a root
   `exception=` handler takes over a failed validation with the generic exception context (`error.source=root`, `error.code`,
   `error.message`), the root's own skill runs only after a successful validation, the traversal log and the dry run's console say
   `Input validated by graph.schema.validator in N ms`, and the application property `graph.schema.validator` names a substitute
   function with the same contract. The vocabulary is a closed OpenAPI 3.0 subset - `type`, `properties`, `required`, `items`,
   `enum`, `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `minLength`, `maxLength`, `pattern`, `minItems`,
   `maxItems`, `nullable`, `additionalProperties`; `title`, `description`, `example` and `format` documentary - and the gate
   (CompileGraph, the packager, the Playground's pre-run check) refuses any other keyword, a keyword that cannot apply to the
   declared type and a malformed schema, naming the location (`node root - schema.body.properties.amount: unknown keyword 'min'
   - ...`), on the end node too, and warns at deploy and pack time about a declared path the model never reads or a read path the
   declaration lacks. Types are strict JSON types (a numeric string is not a number; an integral float is an integer), a number or
   boolean header validates the parsed text, a `pattern` is searched with Unicode-aware classes and must stay in the subset common
   to both engines (no lookaround, atomic group, backreference or possessive quantifier), and the values the Playground grammar
   stores as text (`minimum=0`, `nullable=true`) are read as the schema expects. Pinned by the shared vector file
   `graph-schema-vectors.json` (56 compile, 29 validate and 2 report cases, byte-identical with the Rust repository),
   `GraphSchemaValidationTest`, `SessionManagementTest.dryRunValidatesTheInputAtTheRootTest` and the Rust twins. **Upgrade note:** a
   deployed graph whose root already carries a `schema` property - none ships in this repository - is validated from this release
   on, and refused at the gate when the property is not the contract's shape.

4. **The Playground's Schema panel: the graph contract as rows (RFC-0007, WP3).** The Tools menu gains **Graph schema**, and the
   root and end node editors a link to it: a panel in the console's slot with an **Input** tab (the root node's `schema`, the
   request) and an **Output** tab (the end node's, the response), each a body section with one row per path and a header section
   with one row per header name - path or name, type, required, description, example, and a chip saying where the row came from
   (`declared`, `discovered`, `from last run`, `new`; the tooltip names the referencing nodes). The rows are pre-filled from the
   engine's contract view of the draft (`GET /api/openapi/session/{sessionId}?view=contract`, discovery merged with the
   declaration), **Fill from last run** types them from the instance's actual `input.body`, `input.header`, `output.body` and
   `output.header` through the inspect endpoint (the only way to type a task's or a fetcher's result), **Save** writes the
   declaration through one `update node` command - the node's other properties re-sent as the node editor sends them, the
   `schema.*` rows replaced - so every member of a collaborative session sees it and an agent does the same by command, and
   **Download YAML** saves the draft's OpenAPI document. What the gate or the node grammar would refuse is flagged in place (a
   blank or malformed path, a duplicate, a `[]` path that is not an array, a scalar with nested paths, a header with an object
   type); the engine's declaration-versus-model issues are listed above the rows. The panel edits a row's path, type,
   requiredness, description and example; the other keywords of the subset (`enum`, `minimum`, `pattern`, …) are shown as a
   summary chip and carried through Save unchanged - the node editor edits them. Webapp only, deployed to both engines from the
   one source (the bundle in `public/assets/` and `template/playground.html`); the webapp's vitest suite grows to 57 files and
   453 tests. No upgrade action: no engine change, no new route.

5. **The graph contract is documented (RFC-0007, WP4).** A new guide page, *The graph contract*
   (`docs/guides/knowledge-graph/graph-contract.md`): the `schema` declaration on the root and end nodes and its two parts, the
   closed vocabulary with the gate's messages, discovery and `describe graph`, the OpenAPI document on demand and its routes,
   input validation at the root (the assumed step, the 400 shape, the handler path, the `graph.schema.validator` property), the
   Schema panel, the round trip through the API playground's Swagger UI, and the design rules. `help schema` in the Playground
   (compiled into the bundle, mirrored to the Rust engine); the command grammar's `describe graph` section and a seventh
   invariant; the AI agent guide's recipe *Declare the contract*; the Playground guide's command table; the overview's
   maturity list; `graph.schema.validator` in the configuration reference; the page in the docs nav and `llms.txt`. Five
   claims pin the prose on both engines: `graph-schema-closed-vocabulary`, `graph-input-validation-at-root`,
   `graph-openapi-on-demand`, `graph-contract-declaration-wins` and `graph-schema-dry-run-parity`. No upgrade action.

6. **RFC-0007, the graph contract, is promoted to ADR-0029.** The decision record states what both engines are now committed to -
   the two `schema` properties with their `body` and `header` parts, the closed OpenAPI 3.0 keyword subset the gate enforces,
   validation by declaration at the root as a step the engine assumes, the OpenAPI document derived on demand and the Schema panel's
   editing rules - and why: a graph deployed as one endpoint had no document to code against and failed a bad request wherever the
   first mapping met it. The points the register left open are accepted as implemented. The RFC register keeps the proposal with
   its resolution.

7. **The mini-scheduler runs its jobs in one environment of an active-active deployment (RFC-0008).** `scheduler.environment`
   names this instance's environment (e.g. `${ENV_NAME:prod}`, default `prod`); the scheduler is active when it is the active
   environment and on standby otherwise: a scheduled job is skipped with one log line, an operator's manual run is still
   honoured. The active environment's source of truth is a data store, not a property: the function named by
   `scheduler.environment.store` (default `v1.environment.store`), which the application implements against its own database -
   the example's `EnvironmentStore` is the file-backed template - read at every scheduled point, so one call from the operations
   team's dashboard (the example's `GET`/`POST /api/scheduler/environment`) moves every instance of every site and a pod restart
   does not reset it; until an operator sets a value it is `prod`. Without a registered store the value is in memory only and the
   scheduler says so at startup. Claim `scheduler-active-environment-standby`. No upgrade action: a scheduler that sets no
   environment runs as before.

8. **RFC-0008, the mini-scheduler's active environment, is promoted to ADR-0030.** The decision record states what the module is
   now committed to - the `scheduler.environment` property, the store as the active environment's source of truth read at every
   scheduled point and its two-message contract, standby that skips at execution, the honoured manual run - and why: a scheduler
   deployed active-active in two sites fired every job in both, and the module's single-site mechanisms could not decide between
   them. The RFC register keeps the proposal with its resolution.

### Fixed

9. **The service registry ignores its own broadcast echoes.** A local `add` or `unregister` of a route is broadcast to the peers
   of the Kafka service mesh and comes back to its sender as the same event carrying `final`. The registry applied that echo to
   its own routing table, and because the two echoes of an add followed by an unregister travel the same ten-instance route, they
   can complete out of order on a loaded host: the unregister's echo found nothing to remove and the add's echo re-added the route
   for good (`ServiceRegistryEdgeTest` failed this way on CI on 2026-10-08; the poll added by PR #164 cannot settle a reordered
   pair). `ServiceRegistry.onAdd` and `onUnregister` now ignore an event whose origin is this instance and which carries `final`,
   as the route-list form already did: the local event applied the change before it was broadcast, and the echo exists for the
   peers. A peer's events are unchanged. Pinned by `ownBroadcastEchoesAreIgnored`, which delivers the two echoes in the reversed
   order and fails on the previous code. No upgrade action.

---
## Version 4.12.21, 10/7/2026

Graph sets on both engines, and the engine's own MessagePack codec, in lock-step (Rust 4.12.21, Increments 148 to 169). A
graph set is one or more graph models packed as one deterministic `<set>.pack` (ADR-0027): the graph packager packs, unpacks
and inspects it from the command line, the deployment manifest deploys it all or none through `sets` and an `unpack` folder,
the Playground packs and reads one on the engine from its new **Graph set packaging** panel, and the lane is documented with
five pinned claims. `system/minimalist-msgpack`, a zero-dependency codec written from the specification, replaces
`org.msgpack:msgpack-core` under platform-core (ADR-0028), and the decoders of both engines are hardened and pinned by shared
vectors: at most 64 nested levels, hostile headers refused, exactly one value per payload, empty input as an empty map. The
Playground also imports and downloads graph files, runs in three explicit steps, has one webapp source for both engines, and
points its AI nodes at the LLM helper app. **Upgrade action: read items 1, 6, 12, 13, 14 and 32.** `org.msgpack.*` is no
longer transitive and every decoding failure is an `IOException` (an `IllegalArgumentException` at `EventEnvelope`); a payload
nested deeper than 64 levels, or followed by extra bytes, is refused with HTTP 400 at the Event API; Tomcat, Vert.x, ASM,
Guava and JUnit move; and a Layer 3 application that wants the new Playground features adds the `import.graph.content`,
`pack.graph.set` and `unpack.graph.set` routes to its `rest.yaml`.

### Added

1. **The MiniGraph Playground imports a graph model from a file on your computer.** The Graph view gains an **Import Graph**
   button (in the toolbar and on the empty canvas), and a `.json` graph file dragged from the desktop or Finder onto the canvas
   imports the same way: the model becomes the session's draft for review and editing. Both go through the new dev-mode endpoint
   `POST /api/graph/import/{id}` (service `import.graph.content`), which the starter template and the examples now list in
   `rest.yaml` beside `upload.mock.content`. The file is validated by the UI and again by the engine: a JSON object whose only
   top-level sections are `nodes` (mandatory) and `connections` (optional, a work in progress may have none); any other section is
   refused by name, and the engine's own importer refuses a node without alias or types. CompileGraph remains the quality gate at
   deployment. In a shared session the import travels like a command - every member's draft is replaced and every console prints
   `Graph model imported as draft` - and the UI asks before replacing a loaded graph, because an import cannot be undone.
   Upgrade note: a Layer 3 application that wants the Playground's Import Graph button adds the `import.graph.content` route to its
   `rest.yaml` (see the guide's rest.yaml excerpt); nothing else changes.

2. **The MiniGraph Playground downloads the graph as `<graph-id>.json`.** A **Download** button beside Copy (Graph and Raw views)
   asks for the graph id and saves the model to your computer; the extension is always `.json`, and the root node's name in the
   file becomes the graph id, as `export graph as` does, so the file and the model inside it agree. Chromium browsers open their
   "save as" dialog for the folder; other browsers save to the download folder. The downloaded file imports again through Import
   Graph or a drop on the canvas.

3. **The graph packager packs, unpacks and inspects graph sets from the command line (RFC-0005, ADR-0027).** The new
   `helpers/graph-packager` module builds an executable jar for build pipelines (`java -jar graph-packager-<version>.jar`), a thin
   front over the engine's canonical package (ADR-0026). `pack --set <name>` packs graph JSON files, a folder, or exactly the graphs
   a deployment manifest lists (`--from-manifest graphs.yaml`) into `<name>.pack`, with caller manifest fields such as
   `--manifest version=1.0.0`, and prints the SHA-256 for a signer; `unpack` writes the graphs back as readable JSON in canonical key
   order; `inspect [--json]` reports the manifest, the graphs and the digest. Before anything is written, every graph passes the
   deployment gate's own checks - CompileGraph's checks are now one shared method, `GraphModelGate`, with no change in behavior - and
   its id follows the file-name rule and agrees with the root node's name; a set that breaks a rule is refused with every reason
   (exit code 1, and 2 for an I/O or format error). The same graphs and fields always give the same bytes: nothing comes from the
   clock or the environment, and a `${...}` reference stays unresolved for the environment the set is deployed to. A set holds one
   graph or more: packing a graph alone is how one graph is signed, and both engines' tests pin such a set to the same bytes. A
   graph holds no null property: `"key": null` is filtered out when a set is packed, as the engine's serializer does by default but
   whatever `serializer.null.transport` says, while `"key": ""` is a value and is kept. Deploying a `.pack` file through
   `graphs.yaml` is the next step of ADR-0027. Upgrade note: none.

4. **A deployment manifest deploys packaged graph sets (ADR-0027).** Beside its `graphs`, a manifest in `graph.model.automation`
   may list `sets`, packages read from its `location` as `<set>.pack`, and name an `unpack` folder: a `file:/` folder the
   application can write (`classpath:` is refused, as are the Playground's temporary folder and a folder another manifest uses).
   At startup each set is read strictly, its names are checked, and its graphs are unpacked into `<unpack>/<graph-id>.json`, where
   they pass the deployment gate like any deployed graph; a set registers all of its graphs or none. A manifest's sets compile
   right after its own graphs, a later graph still owns a duplicate id, and a duplicate that involves a set is logged as an
   ERROR. A generated manifest, `<unpack>/graphs.yaml`, records what deployed and which files the loader wrote, so the next
   start removes a graph that a new version of a set no longer holds; the loader deletes no other file. `list graphs` shows a
   set graph's set and version, and `import graph from` finds an unpacked graph. Upgrade note: none; a manifest without
   `sets` deploys as before.

5. **Shared hostile-header vectors pin both engines' MsgPack decoders.** `msgpack-hostile-header-vectors.json`, byte-identical
   in this repository and the Rust engine's, holds 22 inputs a decoder must refuse - a str, bin or ext length or an array or
   map count beyond the bytes that remain (the `map 32` shape of CVE-2026-90473 among them), fixed-width values cut short, the
   never-used byte `0xc1`, nesting beyond the shared 64-level bound - and 9 controls that must decode to exactly their value,
   so a decoder that refuses everything fails too. `MsgPackHostileHeaderVectorsTest` runs them through `MsgPack.unpack` (the
   path the Event API feeds), `EventEnvelope` and `CanonicalPackager.decode`; the Rust engine runs the same file through its
   three decoders. The claim `msgpack-hostile-header` states the rule in the wire format (rule 9) and the envelope reference.
   Upgrade note: none - a test and a documented rule the decoders already met.

6. **The MiniGraph Playground engine packs and reads graph sets over REST (ADR-0027).** Two dev-mode endpoints,
   `POST /api/graph-set/pack` (service `pack.graph.set`) and `POST /api/graph-set/unpack` (`unpack.graph.set`), listed in the starter
   template's and the examples' `rest.yaml` beside `import.graph.content`, so the Playground's "Graph set packaging" panel
   packs on the engine and never carries a packager of its own. `pack` takes `{"manifest": {"set": "<name>", ...}, "graphs":
   {"<graph-id>": <model>, ...}}` - `manifest.set` names the set and its file, every other manifest field is caller text, and
   `format` and `format_version` are the packager's - runs the import validation and then the deployment gate's checks on every
   model, as the graph packager's `pack` command does, and answers the package as a download named `<set>.pack`: the same bytes
   the command line writes for the same graphs and fields. A set that breaks a rule is refused with every reason (HTTP 400,
   `Set not packed - <graph-id>: <reason>; ...`). `unpack` takes the package bytes (`application/octet-stream`, with or without
   a content length) and answers `{"manifest": {...}, "graphs": {"<graph-id>": <model>, ...}}`, the manifest as the package
   holds it; bytes that are not a canonical package, or a set that breaks a rule, are refused (`Not a graph set - <reason>`).
   Upgrade note: a Layer 3 application that wants the panel adds the two routes to its `rest.yaml` (see the guide's rest.yaml
   excerpt); nothing else changes.

7. **The MiniGraph Playground packs graph sets and reads them back (ADR-0027).** The Tools menu gains **Graph set packaging**, a
   panel in the console's slot: drop several `<graph-id>.json` files at once (or browse for them), add the current graph, and
   name the set; optional manifest fields such as `version` and `description` travel as text, and `graph_id` names the set's
   entry-point graph. **Pack and download** has the engine pack the set through `POST /api/graph-set/pack`, where the deployment
   gate checks every graph before anything is written, and saves `<set>.pack` through the browser's "save as" dialog (Chromium)
   or into the download folder. A duplicate id or a root node named differently from its graph id is flagged in place before
   packing, and a graph the gate refuses is reported as the engine states it. A `.pack` dropped on the panel is read back
   through `POST /api/graph-set/unpack` and shown - its manifest and its graphs - and each graph can be imported as the session's
   draft (the UI asks before replacing a loaded graph) or the whole set loaded into the editor to pack it again. The bundle is
   deployed to both engines from the one webapp source. Upgrade note: a Layer 3 application that wants the panel adds the
   `pack.graph.set` and `unpack.graph.set` routes to its `rest.yaml` (the guide's rest.yaml excerpt has them); nothing else
   changes.

### Changed

8. **The MiniGraph Playground's AI nodes point at the LLM helper app.** `llm.chat` (the `support-triage` graph) and `llm.stream`
   (the `/api/llm/stream` relay) are functions in the new LLM helper of the Python and Node.js packs (`examples/llm-helper`,
   on the Anthropic SDK), not in their demo apps; the ports and the route map are unchanged, so nothing to reconfigure. The
   relay's "not configured" 503 now names the helper and its credential. The engine is unchanged and holds no credential:
   only the helper does. The `support-triage` graph now asks for 2000 tokens where it asked for 512: the helper's default
   model, Opus 5.5, thinks before it answers and its thinking tokens count against `max_tokens`, so a tight budget can end
   with no text.

9. **The MiniGraph Playground webapp is single-sourced for both engines, and its help pages are consolidated.** The Rust repo's
   verbatim copy of the webapp is retired: `npm run release:rust` in `system/minigraph-playground-engine/webapp` (or
   `release:all`, both engines from one build) deploys the bundle and the help pages into the `mercury` repo checked out beside
   this one (`MERCURY_RUST_REPO` overrides the location). The help pages are one set now, merged from both repos' versions: the
   Rust rewrite's structure (Syntax, Example, Notes), the Java-only content kept, engine-neutral wording, and the two engine
   differences stated in place (`graph.js` is deprecated here and not registered in the Rust engine; the resources folder per
   engine). Two stale Java statements went with it: `help graph-math` said `round()` follows `Math.round` while its own `DECIMAL`
   section said half up away from zero (the engine rounds half up away from zero since 4.12.20), and `help run` said an instance
   runs once (`run` repeats on one instance, model values persist across runs, `instantiate` is the reset). Tutorial 12's title
   read "Tutorial 10". The bundle is regenerated with the merged help.

10. **The MiniGraph Playground's run controls are three explicit steps: Instantiate, Upload (optional) and Run.** Instantiate used
   to request the mock-input form as soon as the instance existed, and in a shared session the engine replays that request to
   every member, so one member's click opened the "Upload Mock Data" form on everyone's screen. Now Instantiate only creates the
   instance (and, while an instance exists, creates a fresh one), the new Upload button opens the JSON form for your own session
   only (no console command is sent, and a replayed invitation line never opens a form), and Run runs the instance with whatever
   input it holds, so a graph that reads no input (tutorial 1) runs right after Instantiate. The Upload tooltip says how many
   `input.body` paths the graph reads. The multi-select hint on the canvas is gone: Shift/Ctrl/Cmd-click and Shift-drag are the
   common convention and need no reminder, and the console's connection rows show the local time as `HH:MM:SS` (the `session`
   command still shows the full start time). The bundle is regenerated for both engines.

11. **The MiniGraph Playground's "Graph Data (Raw)" tab is named "Raw", and a corrupt graph model reports why it was not
   imported.** The shorter label leaves room on the tab strip. `import graph from` (and the new file import) used to fail silently on
   a model the importer rejects, leaving an empty draft; the console now prints `Graph model not imported - <reason>`, on both
   engines.

12. **Dependencies updated: Tomcat 11.0.26, Vert.x 5.2.0, ASM 9.10.1 and Guava 33.7.2-jre.** Tests use JUnit 6.1.3: `junit-bom`, the
   starter templates' Gradle builds, and `junit-jupiter.version` in every module whose Spring Boot parent would otherwise keep JUnit
   at 6.0.3. The build uses maven-compiler-plugin 3.16.0, maven-source-plugin 3.4.0,
   maven-resources-plugin 3.5.0, maven-jar-plugin 3.5.1, maven-install-plugin 3.2.0 and maven-surefire-plugin 3.6.0, with
   maven-artifact and maven-repository-metadata 3.10.0. MsgPack stays at 0.9.12, still its latest release: CVE-2026-90472 (deeply
   nested input exhausts the stack in `MessageUnpacker.unpackValue()`) and CVE-2026-90473 (an integer overflow in
   `MessageUnpacker.skipValue()` on a MAP32 header) are fixed upstream in 0.9.13, which is not yet published. Neither method is
   reached from the engine: platform-core's `MsgPack` walks maps and lists itself and calls `skipValue()` only on an extension
   value, where no map header is read, and the canonical packager calls neither. Upgrade note: Vert.x moves to a new minor
   version; nothing to change in an application.

13. **The MessagePack codec is the engine's own: `system/minimalist-msgpack` replaces `org.msgpack:msgpack-core`.** A new
    zero-dependency module (`org.platformlambda.mini.msgpack`: `MsgPackWriter`, `MsgPackReader`, `MsgPackFormat`, `MsgPackType`,
    `MsgPackException`), written from the published specification, carries the nil, bool, int, float, str, bin, array and map
    families - no extension types - and platform-core's `MsgPack`, `CanonicalPackager` and HTTP relay now read and write through
    it. The field's scanners flag msgpack-core 0.9.12 for CVE-2026-90472 and CVE-2026-90473 with no fixed release published (the
    dependency update above), and a serialization library under every event is the kind of dependency a release is blocked on;
    the engine used a small part of it, so that part is written here and the dependency is gone. The bytes are identical - the
    same smallest-format rule as msgpack-core and the Rust engine's `rmp`, proven by the canonical package vectors shared with
    the Rust engine and by a 20,000-document random corpus that packs to byte-identical output and decodes identically in both
    directions - and the codec is at par or faster (`docs/test-reports/minimalist-msgpack-benchmark.md` has the method and
    the measurements; RFC-0006 in `docs/arch-decisions/RFC.md` the proposal). The reader
    is built for bytes from outside the process: every length and count is checked against the remaining input before anything
    is allocated, `0xc1` is refused, skipping is iterative, a failed read leaves the position unchanged, and every failure is one
    checked `MsgPackException extends IOException`; there is no `sun.misc.Unsafe`, no shared or thread-local state and no lock,
    so a reader or writer per call runs on a virtual thread without pinning. The 64-level nesting limit is unchanged. Upgrade
    note: `org.msgpack.*` classes no longer arrive transitively - an application that used them directly declares
    `msgpack-core` itself or moves to the new reader and writer; every decoding failure of `MsgPack.unpack` is now an
    `IOException` (`EventEnvelope` reports it as `IllegalArgumentException`, as documented) where msgpack-core also threw its
    own unchecked exceptions; and a `uint 64` above `Long.MAX_VALUE`, which another encoder may send, reads as a `BigInteger`
    instead of failing.

14. **A MsgPack payload holds exactly one value: bytes after the top-level container are refused.** `MsgPack.unpack` and
    `unpackMapOrList` read one map or list and stopped there, so `80 c1` - an empty map, then the format byte the specification
    never uses - decoded as an empty map, while `CanonicalPackager.decode` refused the same bytes as `Unexpected bytes after the
    value`; msgpack-core had behaved the same way, so this was a standing gap, found by an independent correctness review of the
    new codec. Now every decoder of the engine applies the canonical decoder's rule: bytes after the value, well-formed or not,
    are a decoding error (`IOException: Unexpected bytes after the value at offset N`; `IllegalArgumentException` at
    `EventEnvelope`; HTTP 400 at the Event API), so two different byte strings never decode to the same value. The shared vector
    file `msgpack-hostile-header-vectors.json` gains the two inputs (`80 c1`, and `80 c0` to show the rule is about what follows
    the value, not about an invalid byte; 24 rejects now), byte-identical with the Rust engine's copy, and the claim
    `msgpack-exactly-one-value` states the rule in the wire format (rule 11) and the envelope reference. The Rust engine changes
    the same way (Increment 165). Upgrade note: a producer that appends bytes after a serialized envelope - none is known; every
    transport of the engine delivers exact byte arrays - now gets a decoding error instead of a silent decode of the value alone.

### Documentation

15. **The LLM helper certification report** (`docs/test-reports/llm-helper-certification.md`): Java and Rust, each in front of the
   Python and the Node.js helper, driven through a streaming service, an Event Script flow and two graphs with real Claude
   calls. It shows that every token batch the helper forwards reaches the engine edge as its own frame, that the cadence of
   progressive rendering is the API's and differs by model (Haiku streams continuously, Opus in bursts about every 600 ms),
   and that the error contract holds on the real SDKs.
16. The AI agent guide's boilerplate manifest no longer calls `flows/flow-11.yml` a support-triage flow: it is Tutorial 11's echo
   flow, the `graph.extension` target (`flow://flow-11`), and a flow's `flows.yaml` entry goes with its file.

17. **The Playground webapp's technical documentation is regenerated from the code** in
   `system/minigraph-playground-engine/webapp/docs/`: architecture, the backend protocol, components, hooks and state,
   build/test/deploy and extension recipes, replacing the pre-graduation specs. The webapp's scoped memory bank is retired; its
   session memory and open threads live at the repository root.

18. **The JSONPath result shape is documented and pinned on both engines.** The Event Script syntax page states Jayway's rule:
   a definite path (child member names and single indexes only) yields the value, or null when it is absent, and an indefinite
   path (a filter, a wildcard, a deep scan `..`, a slice or a union) always yields a list - one match is a one-element list and
   none an empty list - unless a member name before its first indefinite step is missing, which yields null. The knowledge-graph
   grammar's `$.…` entry points at it; the claim `json-path-result-shape` and the shared fixture `unit-test-jsonpath-1` pin it.
   Nothing changes in this engine. The Rust engine had shaped a result by the number of matches and now follows the same rule.

19. **The graph-set decisions are recorded.** RFC-0005 (graph sets: the command-line packager, the Playground's packaging panel
   and packaged sets in the deployment manifest) is promoted to ADR-0027, with Eric's rule that a set holds one graph or more so
   that one graph can be signed on its own. The canonical package guide points to it.

20. **RFC-0006, the in-house MessagePack codec, is promoted to ADR-0028.** The decision record states what the project now
    owns - the format table, the smallest-format rule shared with the Rust engine, the reader's robustness rules, the module's
    home in `system/` and the three behaviour changes of the codec entry above - and why: a flagged dependency with no fixed
    release at the serialization foundation of every event. The RFC register keeps the proposal with its resolution.

21. **The empty-input rule of the MsgPack decoders is stated and pinned.** An empty payload decodes as an empty map at
    `MsgPack.unpack`, so an empty byte array is an empty envelope and never a decoding error, while `CanonicalPackager.decode`
    refuses it, because a package is never empty - the behaviour this engine always had, now wire-format rule 10, a sentence in
    the envelope reference, the claim `msgpack-empty-input`, and a control in the shared vector file that the event codec accepts
    and the canonical decoder rejects. The Rust engine, which refused empty input, now follows this engine as the reference
    implementation (mercury Increment 164). Upgrade note: none.

22. **The graph-set lane is documented (ADR-0027 WP6).** The configuration reference describes `sets`, `unpack` and the
   loader's generated manifest under `graph.model.automation`; the canonical package format gains a *Graph sets* section (the
   file, the entries, the manifest fields, the command line, the Playground panel, the deployment, the detached signature) and
   its deferred-items paragraph shrinks to what is still deferred; the AI agent guide's rapid-prototyping recipe gains the packaged
   path and the first-graph walkthrough points to it; the Playground guide's command table gains the panel; the starter template's
   manifest shows the keys in comments; the Playground's new `help package` topic explains the panel, the command line and the
   deployment; and five claims pin the loader's rules on both engines - all or none, the ERROR for a duplicate that involves a set,
   the writable `unpack` folder of its own, a crafted entry name refused before any file is written, and the next start's cleanup.
   The design spec records the sprint as complete.

### Fixed

23. **The MiniGraph Playground example deploys tutorial 13.** The example's manifest (`graphs.yaml`) listed tutorials 1 to 12 and 14.
   Tutorial 13 was left out while it needed a test fixture function, and stayed out after it became an `async.http.request` client
   of the app's own dev mock endpoint (Java PR #267). All fourteen tutorials and `support-triage` now compile (15 graphs) and answer
   at `POST /api/graph/{graph_id}`; `GraphTests` runs tutorial 13 and its unknown-profile error. The README's "model answers for
   tutorials 1 to 11" now says 1 to 14.
24. **The MiniGraph Playground's help describes `CONDITION` and `DECIMAL`.** The help pages are compiled into the committed webapp
   bundle, which was last regenerated on 2026-09-23, so `help graph-math` still listed five statement types and said nothing of
   `CONDITION` (#462), the closed expression dialect (#467), `DECIMAL` (#471) or the money guidance (#480). The bundle is regenerated
   with `npm run release` in the webapp: the help now lists seven statement types, shows `DECIMAL` and `CONDITION` in its property
   list and gives the syntax of both. Nothing else in the bundle changed: a rebuild of the unchanged sources reproduces every other
   asset, source maps included, byte for byte.
25. **The MiniGraph Playground opens with the console at one third of the width.** The graph view and help take the other two
   thirds; the console opened at 40%. The split is no longer restored from an earlier session: a drag saved in the browser won at
   the next page load, so an old drag looked like a wrong default, while toggling the console reset it. A drag still holds while
   you work, until the console is toggled or a form takes its place. The node editor and the mock-input panel keep their 30%.
26. **`describe skill` for a built-in skill opens the skill's page in the Playground's help panel.** The engine answers
   `describe skill graph.math` with the `graph-math` help page, and the console cannot render its markdown. The Playground now shows
   that page in the help panel, as it does for `help graph-math`, and the console keeps only the command. `describe graph`,
   `describe node` and `describe connection` still answer in the console, and so does a skill without a bundled page. The engine
   and the companion API are unchanged: `describe skill` still returns the page as text.
27. **A subscribed MiniGraph Playground session can instantiate and run the graph.** Subscribed sessions are equal partners, and the
   engine already runs a subscriber's command through the primary in every member's session, but the Playground disabled
   **Instantiate** and **Run** in a subscribed session ("Run the graph from the host session"), so a subscriber could not start a
   graph instance or upload its mock input. Both buttons now work in every session. Subscribing or unsubscribing still resets the run controls. (The per-member
   mock input and the prompt every member received were reworked the same day: the run controls became three steps and an upload now
   loads every member's instance; see the items below.)
28. **Pasting a workspace-clipboard node into the MiniGraph Playground keeps scalar properties scalar.** The paste rebuilt the
   node with `key[]=value` for every property, and the engine appends on the `[]` signature, so a pasted node's `skill`,
   `description` and every other scalar arrived as a one-element list (`"skill": ["graph.math"]`), which the graph traveler
   reads as the route `[graph.math]`. The paste now writes the node the way the engine's own `edit node` prints it: `key=value`
   for a scalar, one `key[]=element` line per list element, `path.key=value` for a nested map and `'''` around a multiline
   value, through the same conversion and command builder as the node editor and undo. A node the grammar cannot carry (an
   empty list or map, a value containing `'''`, more than one type) is reported as "Paste failed" instead of being sent. The
   webapp bundle is regenerated for both engines.
29. **A mock-data upload reaches every member of a collaborative MiniGraph Playground session.** `POST /api/mock/{id}` loaded the
   payload into the uploader's instance only, so another member's replayed `run` executed without it and aborted. The upload now
   travels like a command: the primary loads it and replays it into every subscriber's instance, a subscriber's upload goes through
   the primary, and every member's console prints `Mock data loaded into 'input.body' namespace`. A session without a graph
   instance is still refused (HTTP 400). The Rust engine carries the same change.
30. **A knowledge-graph mapping source inserts its `{namespace.key}` values verbatim.** A mapping source may embed a reference
   that resolves before the source is read: a key segment (`census-2020.{model.state}`, the read of a keyed table), a list index
   (`input.body.items[{model.i}]`), or text in a constant or a plugin argument. When the source text contained `!`, `<`, `>`, `==`,
   `&&` or `||`, every text value was quoted as if the source were a boolean expression: `text(Hello {input.body.name}!)` gave
   `Hello 'Peter'!`. Now nothing is quoted, in `mapping[]` entries, `MAPPING:` statements, `for_each[]` entries, the `input[]` and
   `output[]` entries of `graph.task`, `graph.extension` and `graph.api.fetcher`, and a Dictionary's `output[]`. A JSONPath filter
   still quotes a text value, because it must read as a string literal in the query. The guides now document the dynamic key
   (the grammar's new "Dynamic keys and values in a source" section, the skills reference's keyed table, the data-mapper help),
   and the Event Script plugin table states that the numeric conversions `int`, `long`, `float` and `double` give `-1` for a
   null or non-numeric value. The Rust engine carries the same change. READ: a mapping that relied on the quotes, a text
   constant with one of those characters around a reference, now gets the bare value.

31. **A graph imported into the MiniGraph Playground drops its null properties.** The draft import - the Import Graph button and
    file drop (`POST /api/graph/import/{id}`), its replay to a shared session, and `import graph from` a file or a deployed model -
    filters a `"key": null` out before it imports the model, as an application does when it loads a deployed graph, instead of
    refusing it with `value cannot be null`. It no longer depends on `serializer.null.transport`, which decides only whether the
    event transport keeps a null. An empty string is a value and is kept. The Rust engine carries the same change, and now reads a
    deployed graph exactly as this engine's configuration reader does (nulls, empty maps and lists, and a null at the end of a list
    are dropped), pinned by the shared vector file `graph-read-normalization-vectors.json`. Upgrade note: none.

32. **A MsgPack payload nested deeper than 64 maps and lists is refused.** platform-core's `MsgPack` reader recursed once
   per level with no bound, so a crafted payload of about 100 KB, such as an Event API request, ended in `StackOverflowError`,
   which no caller catches. It now refuses nesting deeper than 64 levels (`MsgPack.MAX_DEPTH`, the outermost container being
   level 1, the canonical packager's bound too) with `IOException: Nesting deeper than 64 levels`, a decoding error:
   `EventEnvelope` reports it as an `IllegalArgumentException`, and the Event API answers HTTP 400. The Rust engine applies the
   same limit. Upgrade note: an event body may nest at most 63 levels inside its envelope; real payloads are far shallower.

33. **The elastic queue's holding folder is removed at shutdown.** The shutdown hook purged the overflow segment files and the
    `RUNNING` marker but left the per-instance folder `<app>-<origin>` under `transient.data.store`, so every run of an application,
    a test JVM included, added an empty folder. The hook now removes the folder once it is empty. With `running.in.cloud=true` the
    folder is the configured store itself, so it stays, as does a folder that holds files of another kind. The Rust engine's
    `shutdown_cleanup` does the same. Upgrade note: none; the empty folders that earlier runs left can be deleted.

34. **The standalone Kafka and Redis helpers remove their data folder after stopping.** `kafka-standalone` (`/tmp/kafka-logs`, and
    `/tmp/kafka2-logs` with `dual.servers`) and `redis-standalone` (`/tmp/soa-redis`) wipe their data folder at every start, so
    nothing in it survived a restart; they now also remove it once the server has stopped, and a test suite that embeds them no
    longer leaves the broker's partitions or the Redis dump behind. Upgrade note: none (development helpers).

35. **An HTTP upload's temporary file is deleted when its exchange ends.** `AsyncHttpClient` buffers a streamed request body (a PUT
    or POST from a stream, and multipart file uploads) in `async.http.temp` (default `/tmp/async-http-temp`), and only its 30-minute
    housekeeper removed those files, although the code said they were removed after relay: an uploaded file's content stayed on
    disk for up to 30 minutes, and a short-lived process, such as a test JVM, left it behind. The client now deletes them when the
    exchange ends, whatever the outcome, and when the stream fails before the upload starts; the housekeeper stays as the
    catch-all. The Rust client does not buffer uploads in files. Upgrade note: none.

---
## Version 4.12.20, 10/1/2026

Exact decimal arithmetic for money and rates, and a deterministic package format for related documents, both on both engines
in lock-step (Rust 4.12.20, Increments 144, 145 and 147). `graph.math` gains a `DECIMAL` statement and Event Script gains seven
`f:decimal*` plugins, one specification and one set of shared vectors; a new `CanonicalPackager` turns a set of maps into one
byte array whose bytes depend only on its content, proven byte for byte against the Rust engine by a shared vector file.
**Upgrade action: read items 4 and 5.** A numeric-looking string now compares as a number, and `round` of a negative exact
half moves away from zero; a graph that never says `DECIMAL` is affected by both.

### Added

1. **`DECIMAL` statement for `graph.math` — the high-precision `COMPUTE` (RFC-0001).** `DECIMAL: var -> expression`
   computes in exact decimal arithmetic and stores a canonical decimal string at `{node}.result.{var}` (plain notation,
   the computed scale kept, a zero of any scale written `"0"`), so the value survives `graph.suspend`/`graph.resume` and
   every event hop unchanged. `+ - *` are exact, `/` is the exact quotient when it terminates and otherwise 34 significant
   digits half-even, `%` and `**`/`pow` with a whole-number exponent (-999 to 999), and `round(x, scale, mode)` always names
   its mode (`HALF_UP`, `HALF_EVEN`, `HALF_DOWN`, `UP`, `DOWN`, `CEILING`, `FLOOR`). What cannot be exact (`sqrt`, `log`,
   trigonometry, `random()`, `PI`, `E`) and a boolean result fail by name. An operand may be a string or a JSON number; a
   number is taken through the shortest decimal text it prints as, so send money as strings. `COMPUTE` is untouched.

   **Upgrade action:** none for the statement itself — `COMPUTE` is unchanged; read item 2 for the comparison change.

2. **`f:decimalAdd`, `f:decimalSubtract`, `f:decimalMultiply`, `f:decimalDiv`, `f:decimalMod`, `f:decimalRound` and `f:decimalCompare` simple plugins (RFC-0001 item 8, ADR-0025).**
   Exact decimal arithmetic for Event Script flows and mapper nodes, with the same rules as the `DECIMAL` statement: a
   canonical decimal string result, scales propagated (`+ -` the larger, `*` the sum), `/` exact when it terminates and
   otherwise 34 digits half-even, and `decimalRound(x, scale, mode)` with an explicit mode only. An operand is a whole
   number, a canonical-number string or a double (through its shortest decimal text); a boolean, a `null` and a
   non-canonical string are errors. The `f:add` family is unchanged. The shared plugin vectors
   (`decimal-plugin-vectors.json`) run in the engine tests and cross-check the statement, so the two cannot drift.

   **Upgrade action:** none — new plugin names only.

3. **`CanonicalPackager` — a deterministic MsgPack packager (RFC-0002, ADR-0026; #481, #482).** `org.platformlambda.core.serializers`,
   beside `MsgPack`: the same content always gives the same bytes. Every map is written with its keys sorted at every depth in
   UTF-8 byte order (the ordering is done by the packager, since Gson has no ordered-keys option and a `String`-order sort
   differs from another engine's bytes above U+FFFF); a package is `{manifest, maps}` with `format` and `format_version`
   written by the packager, caller-defined string manifest fields (by convention `graph_id`) and the maps keyed by entry
   name in sorted order. The canonical profile: nulls kept, smallest integers, finite float64 only (a `Float` is widened
   through its shortest decimal text; NaN and Infinity are rejected), shortest str and bin headers, exact numbers as strings (a `BigDecimal` in plain notation, a zero
   of any scale `"0"`), dates as ISO-8601 strings, nothing else. `unpack` returns ordered maps and, by default, re-encodes
   the content and rejects bytes that are not canonical. Integrity is not part of it: a hash or a signature, and the algorithm,
   are the user application's decision. 21 tests and a shared vector file, `canonical-package-vectors.json`, whose expected
   bytes come from an independent encoder written from the specification (73 values, 6 packages with SHA-256, 25 rejection
   cases, a seeded 60-document differential corpus, and the nesting bound of 64 levels): the Rust twin (Increment 147) passes
   the same byte-identical file, so the two engines agree byte for byte. **Upgrade action:** none — a new class.

### Changed

4. **A canonical numeric string compares as a number in `== != < <= > >=` (RFC-0001).** Every value is rendered into
   the statement text before it is parsed, so a substituted string was indistinguishable from one the author typed; a
   string in plain numeric notation now compares as a number (`'200' == 200`, `{price.result.rounded} > 100`), exactly:
   two distinct 20-digit ids never collapse into equal numbers.

   **Upgrade action:** read if a graph compares numeric-looking strings and relied on the string comparison.

5. **`graph.math` `round` is half up, away from zero, the same as `f:round` (#472).** The dialect used `Math.round`
   (half toward positive infinity), so `round(-2.5)` was `-2` while the `f:round` plugin gave `-3`. It now rounds through
   `BigDecimal` HALF_UP: `round(-2.5)` is `-3`; positive halves and non-halves are unchanged. NaN and Infinity still reach
   the finite check.

   **Upgrade action:** read if a graph rounds a negative value that is exactly x.5 — the result moves away from zero.

### Documentation

6. **The DECIMAL guide gains the money loop, the transaction patterns and the compatibility correction.** The command reference
   adds an engine-verified `DECIMAL` twin of the line-totals example (the `COMPUTE` version accumulates in double; money uses the
   twin), the skills reference adds *Transaction patterns* (what stays on the graph, what is a `graph.task`, the zero rule, the
   remainder's sign, the decimal plugins in a mapping, the input rules), and the DECIMAL intro no longer says a graph that never
   says `DECIMAL` behaves exactly as before: the numeric-string comparison and `round` half-up reach it, as items 4 and 5 say. The
   in-Playground help and `minigraph-commands.json` carry the same. RFC-0003 (the `for_each` index, Parked) and RFC-0004 (a bracket
   lookup plugin, Withdrawn) record two suggestions from an external review.

7. **The `graph.math` expression dialect is documented as a closed set and pinned (#467).** The skills reference lists every
   operator, the eighteen functions and the two constants, the command grammar no longer says "no function calls", and the
   in-Playground help and `minigraph-commands.json` (`expression_dialect`) carry the same catalog; a claim and a test
   (`ClaimMathExpressionDialectTest`) fail the build if the evaluator and the documentation drift apart in either direction.

8. **The decisions are recorded.** RFC-0001 (exact decimal arithmetic) and RFC-0002 (the canonical packager) were raised in the
   RFC register (#470) and promoted to ADR-0025 (#473) and ADR-0026 (#484); RFC-0003 (expose the `for_each` index, Parked) and
   RFC-0004 (a bracket-lookup plugin, Withdrawn) record two review suggestions.

9. **The packager is documented: a language-neutral spec and the Java API.** The new guide page *Canonical Package Format* is
   self-contained (the package structure, the canonical profile, key ordering by UTF-8 bytes, the strict read and its
   rejections, a worked example whose bytes a test pins, and the shared vector file that proves Java and Rust write identical
   bytes), and the API overview gains *Deterministic packaging with `CanonicalPackager`* (builder, `unpack`, why it writes
   through msgpack-core and not `MsgPack.pack`, and that integrity is the application's decision). Both are in `llms.txt`.

### Build

10. **Internal, no behavior change.** `SimpleMapper` takes explicit imports, pins its pretty-print style (two-space indent, LF)
   and suppresses Sonar `java:S2143` on the class, with byte-identical output (#469); test-only changes: the dialect claim
   test split into cohesive methods (#468), the `f:round` agreement test (#477), the Sonar cleanups on the new code (#474,
   #478, #483).

---
## Version 4.12.19, 9/25/2026

The rapid-prototyping deploy lane, completed on both engines. `graph.model.automation` now accepts a comma-separated list
of graph manifests, each with its own `location`, so an exported graph deploys beside the bundled ones without a rebuild —
and when two manifests list the same graph id, the later manifest wins. Born at a live demo the same day: a single external
manifest replaced the bundled set, so a prototype that delegates through `graph.extension` to a bundled graph could not run.
Both engines in lock-step (Rust 4.12.19, Increment 142). Upgrade action: none unless a graph id is listed in two manifests —
read item 1.

### Added

1. **`graph.model.automation` accepts a comma-separated list of manifests; the later manifest wins (#465).** The
   `yaml.flow.automation` convention: each manifest carries its own `location`, they compile in the order listed, and a
   manifest that cannot be loaded is skipped with a warning so the others still compile (`Loading graph manifest …` and
   `Deployed graph model folder - …` per manifest in the startup log). When two manifests list the same graph id, the
   later manifest owns it: its copy replaces the earlier one (`Graph {id} from {B} replaces the copy from {A}`), and if
   that copy is rejected by the CompileGraph gate the id answers 404 rather than silently serving the copy the operator
   meant to replace. `CompiledGraphs` records each graph's source location; `list graphs` enumerates every location, and
   the `import graph from` fallback searches the compiled-from location first, then all, naming the location it found.
   Entries are manifests, never bare folders — a manifest is the gate's allowlist (ADR-0011 unchanged).

   **Upgrade action:** none for a single manifest — it behaves exactly as before. Read if you list a graph id in two
   manifests: the later one now wins, and its rejection makes the id 404.

### Documentation

2. **Rapid prototyping — deploy without a rebuild (#465).** The AI agent guide gains `#deploy-without-rebuild`: export,
   stage `/tmp/graph/deploy/` with its own `graphs.yaml`, restart with
   `-Dgraph.model.automation='classpath:/graphs.yaml, file:/tmp/graph/deploy/graphs.yaml'`, verify the gate in the log,
   then `curl` — with the two rules to read (later manifest wins; a deployment is still a restart, `CompileGraph` runs once
   at startup), the broker's new-session-id choreography after a restart, and the loop for iterating on a graph that is
   already deployed: `import graph from` the deployed copy, correct, dry-run, export, stage, restart with both manifests,
   `curl`, then bundle. The same recipe in the first-graph walkthrough (Step 4), the Playground guide's restart callout,
   the configuration reference (`graph.model.automation`: comma-sep manifest paths, the per-run JVM override) and
   `llms.txt`; claim `graph-manifest-list-later-wins` pins the rule to `CompileGraphTest`. Production keeps the manifest
   inside the artifact.

   **Upgrade action:** none.

---
## Version 4.12.18, 9/25/2026

Two field reports answered. A field installation's page of nine graph.math "behaviours that return a wrong answer"
(measured on 4.12.7) is ruled and closed — four engine changes, the rest documentation or already fixed in 4.12.16 — and
the field's Snyk scan of the 4.12.17 artifacts is answered with four dependency bumps. Both engines in lock-step (Rust
4.12.18, Increment 141). Upgrade action: read item 1 — a graph that relied on a boolean computing as 1/0 or on an
overflowed `Infinity` propagating now fails at that statement with a named message; the dependency bumps need nothing.

### Changed

1. **graph.math: a boolean is never a number; an unknown function, an overflow and a division by zero fail by name
   (#462).** The evaluator coerced a boolean to 1/0 in arithmetic, in `<`/`>` comparisons and as a function argument
   while equality type-checked — three outcomes for the same JSON `true`, and in the field a boolean threshold negated
   into a number produced a large overcharge with no error. Now one uniform rejection, mapped back to the selector that
   supplied it: `Boolean operand: model.flag (true) in '{model.flag} + 1' - a boolean is not a number; store a boolean
   with CONDITION or assert the type with f:validate`; a `COMPUTE` whose whole result is a boolean variable is rejected
   the same way instead of storing 1.0. A misspelled or unsupported function reports its name (`Unknown function: mn`;
   a callee that is a value, `'PI' is not a function`) instead of the generic "Attempting to call a non-function". Every
   arithmetic result is checked finite — `Arithmetic overflow in '*' (result Infinity)`, `Division by zero or arithmetic
   overflow in '/'`, a NaN by name — instead of `Infinity` traveling on to fail a later node as `Unknown identifier:
   Infinity`. Arithmetic stays IEEE double by design: exact-decimal money (a rounding mode, integer cents) belongs in a
   small composable function on `graph.task` with `BigDecimal`; the math package does not grow.

   **Upgrade action:** a graph that relied on `true`/`false` computing as 1/0 in a `COMPUTE`, on a boolean `COMPUTE`
   result storing 1.0, or on an overflowed `Infinity` propagating now fails at that statement with a named message; a
   graph whose numbers are numbers is unaffected. Assert an untrusted slot's type with `f:validate` at the input, and
   store decisions with `CONDITION` (item 2).

### Added

2. **`CONDITION: var -> expr` — the declared boolean statement in graph.math (#462).** Evaluated as a boolean whatever
   operators it carries (`CONDITION: ok -> {model.a} < {model.b}`, `CONDITION: same -> {model.flag}`) and stored as a
   boolean in the node's `result` namespace; an `IF` may test it directly (`IF: {node.result.ok}`). `COMPUTE` keeps its
   documented behaviour — an expression with a comparison or boolean operator yields a boolean — now stated in the
   guide, the command reference, the command JSON and the in-Playground `help graph-math`.

   **Upgrade action:** none; a new statement type, counted by the compile gate like `COMPUTE`.

### Documentation

3. **The rulings that were documentation, not engine (#462).** A `run` on the same Playground instance keeps `model.*` —
   a `MAPPING` onto `model.x[]` appends to the list the previous run built — and `instantiate graph` (alias `start`) is
   the reset; a deployed graph gets a fresh instance per request. A taken `IF` inside a `for_each` body ends the whole
   walk (an `IF` is a traversal jump, not a per-row branch), so per-row rules are arithmetic gates and the `IF` follows
   the loop. The end node is the terminus: its mappings run last, so the last writer to an `output.*` key wins. The
   `for_each` rules gain the append/reseed bullet, and the guide's new *Numbers and booleans* paragraph states the
   numeric model (IEEE double, 2^53, `round` = `Math.round`).

### Build

4. **Dependency bumps for the field's Snyk gate — Jackson 2 BOM 2.22.3, Jackson 3 BOM 3.2.3, Netty 4.2.18.Final,
   MsgPack 0.9.12 (#463).** The field's scan of the 4.12.17 artifacts reported transitive findings with no upstream
   remediation path (reactor-netty-http 1.3.7, vertx-core 5.1.6, Confluent 8.3.0 and Avro 1.12.1 have not moved), so the
   pins are ours. Netty 4.2.18.Final clears two CWE-770 findings on `netty-codec-http` (CVSS 8.7, CVE-2026-93491, and
   8.2); Jackson 2.22.3 clears CWE-770 CVE-2026-89425 on `jackson-core`, reached through minimalist-kafka's
   Confluent/Avro path; Jackson 3.2.3 is the current line's patch. MsgPack 0.9.12 is best effort: CWE-674 CVE-2026-90472
   (medium) has no released fix — OSV lists msgpack-java through 0.9.12 as affected — and Mercury's serializer never
   calls the library's `unpackValue()`, the vulnerable method. Versions only, 37 poms; the resolved trees verified with
   `dependency:tree`.

   **Upgrade action:** none — patch releases of the four libraries; an application that pins its own versions of them
   should move to at least these.

---
## Version 4.12.17, 9/24/2026

A field-reported gap in the Kafka building blocks, closed on both engines in lock-step (Rust 4.12.17, Increment 139):
the Kafka flow adapter can carry its own Schema Registry identity, so an installation whose Confluent registry grants
access per direction — a produce identity pool and a consume identity pool — serves both directions from one service.
Opt-in by the presence of one key on each cluster; nothing changes for an application that never sets it. Upgrade
action: none unless you opt in; read item 1 before you do.

### Added

1. **A separate Schema Registry identity for the consumer side — `schema.registry.consumer.properties` (#458).**
   `KafkaFlowAutoStart` built one `SchemaCodec` per JVM, shared by `simple.kafka.notification` (produce) and every
   flow-adapter binding (consume), so both directions carried one registry identity — and where CSFLE key (KEK) access
   is granted per identity pool, no single identity could decrypt everything a service consumes. When the new key
   names a registry client template, the flow adapter decodes with its own codec, built under the
   `schema.registry.consumer` prefix through the existing multi-registry seam: the same `schema.registry.url` (a
   consumer decodes messages whose ids were minted by the registry its producers use), that template (the producer's
   file or a second one), `schema.registry.consumer.serde.*` overrides on top of it, and its own caches
   (`schema.registry.consumer.cache.ttl`). Presence is the opt-in and a blank value counts as unset, so the
   `${ENV_VAR:}` idiom switches it per environment; `schema.registry.url` stays the feature switch. Unset, the adapter
   shares the producer's codec exactly as before. The codec-ready log line reports `serdeOverrides=<n>` instead of
   `csfle=<boolean>`, which read `csfle=true` for a bare identity override.

   **Upgrade action:** none unless you opt in. Read before you do: a `schema.registry.consumer.serde.*` override
   reaches the Confluent deserializer's configuration — and through it the DEK-registry client CSFLE builds from that
   configuration, where key access is decided — but not the codec's own schema-by-id lookups, which keep the
   template's identity; when the consume identity must cover those too, point the key at a second template that
   carries it. And the consumer codec reads only its own prefix: a `schema.registry.serde.*` KMS driver credential the
   producer needs is repeated under `schema.registry.consumer.serde.*`.

2. **The same opt-in on twin-kafka's secondary cluster — `secondary.schema.registry.consumer.properties` (#460).**
   The policy is one public, prefix-parameterized method, `SchemaCodec.forConsumer(config, registryUrl, keyPrefix,
   producerCodec)`: minimalist-kafka's auto-start delegates to it under `schema.registry`, and
   `SecondaryKafkaAutoStart` hands the secondary flow adapter the codec it resolves under `secondary.schema.registry`,
   so the secondary key (with `secondary.schema.registry.consumer.serde.*` and `.consumer.cache.ttl`) is the exact
   twin of the primary one and the secondary producer keeps `secondary.schema.registry.*`.

   **Upgrade action:** none unless you opt in; the rules of item 1 apply unchanged.

### Documentation

3. **The opt-in as a sample, and in the guides (#458, #459, #460).** The sync-over-async demo ships a commented sample:
   its `application.properties` shows both variants — the producer's template plus an identity-pool override, and a
   second template — and `schema-registry-consumer.properties` next to it is the second-template form (in the
   application, never the library jar, where a same-named resource would collide by classpath order). The
   minimalist-kafka guide gained *A separate registry identity for the consumer side*, the twin-kafka guide its
   secondary-cluster paragraph, the configuration reference both entries, and the two registry templates carry a
   note.

---
## Version 4.12.16, 9/23/2026

A correctness round from two field reports on the knowledge-graph engine, shipped in lock-step with the Rust port
(4.12.16, Increment 136): the null-source mapping rule is now the same in Layer 2 and Layer 3, a graph.math failure
names the variable it could not resolve, and every dry-run abort carries its reason. Upgrade action: read items 1
and 3; nothing to configure.

### Changed

1. **A null mapping source clears a `model.*` target and leaves any other target untouched — the same rule as
   Event Script (#456; field issue #453).** Until 4.12.15 the graph engine removed any target whose source resolved
   to null, which deleted a default written just before an absent overlay and failed a later node with
   `Unknown identifier: null`. One helper now applies Event Script's rule to `mapping[]` entries
   (graph.data.mapper, and the MAPPING statements of graph.math and graph.js), `for_each` entries, the `model.*`
   half of fetcher and extension `input[]` parameters (a parameter mapped from a null source is not supplied, as
   before) and the output mapping of graph.task, graph.extension and graph.api.fetcher, which used to skip a null
   result even for a `model.*` target: a `model.*` target is removed (set to null when the source key exists with a
   null value, or when the target is indexed, so list positions stay stable); an `output.*` or node-alias target is
   left as it was. The command reference (*Namespaces*), the command JSON, the in-Playground data-mapper help and
   the claim `null-source-removes-target` state the rule; the Event Script guide now states its own rule in
   *Input/Output data mapping*.

   **Upgrade action:** read — a null source no longer removes an `output.*` or node-alias target, so a graph that
   relied on that removal must clear the target explicitly; an output mapping to `model.*` with a null result now
   clears the variable (it was left untouched); a default for a model variable still comes from the source side —
   `f:defaultValue(...)`, or a plugin's own default such as `f:lookup(table, value, text(unknown))` —
   default-then-overlay is unsupported in both layers.

2. **A graph.math COMPUTE or IF over an unresolved variable names it (#456; field issue #453).** A `{selector}` is
   rendered into the expression as the text `null` before the math package evaluates it, so the failure could only
   read `Unknown identifier: null` — one node away from the node that failed to set the variable. The expression is
   now checked before substitution and every unresolved selector is named,
   `Unknown identifier: model.threshold or model.factor (unresolved variable in '{model.threshold} * {model.factor}')`;
   when the evaluator itself meets `null` (a variable holding the text "null"), the selectors are re-rendered and the
   culprits named. RESET, DELAY, jump targets and MAPPING keep the documented `null` rendering.

   **Upgrade action:** none — a failing expression fails as before, with a message that names the variable.

3. **Every dry-run abort carries its reason: `Graph traversal aborted: <reason>` (#456; field issue #454).** The
   Playground's traveler printed a node's error and then a bare `Graph traversal aborted` — and for an arithmetic
   plugin given a null argument it printed nothing at all, because the plugin threw a message-less exception. The
   traveler now follows the executor's log record on every failure path — a node's thrown error naming the node, a
   node's staged error, the run deadline (`timed out after N ms`), a failure before the walk starts, the pre-run gate
   (`Unable to run - …`) — and the arithmetic plugins report `Cannot convert null to a number`. The synchronous
   companion endpoint drains on the prefix and the Playground web app classifies the terminal by prefix (bundle
   rebuilt). What a plugin does with a null argument is plugin-specific by design and is now documented in the Event
   Script guide's plugin section: `f:defaultValue` and `f:isNull` accept null, the arithmetic family throws, and an
   optional source is guarded in a preceding entry because plugin calls do not nest.

   **Upgrade action:** read — a script or companion that matched the bare `Graph traversal aborted` line by equality
   must match the prefix; the line now ends with the reason.

### Documentation

4. **The embedded Redis prerequisite per platform (#455).** The `redis-server` binaries bundled by `embedded-redis`
   1.4.3 (and 1.4.4) differ per platform: the macOS arm64 binary is linked against Homebrew's OpenSSL 3
   (`brew install openssl@3`), the Linux x86-64 binary needs the OpenSSL 3 shared libraries and glibc 2.34 (present
   on current distributions and on the CI runners), and the Intel macOS, Linux arm64 and Windows binaries are
   self-contained; without it a reactor build fails in `extensions/redis-connection` with "Failed to start Redis
   service". The `redis-standalone` README carries the platform table and the symptom; Getting Started and
   Build/Test/Deploy point to it. No upgrade action.

### Build

5. **JaCoCo 0.8.15 (#452).** The coverage plugin understands JDK 27 class files, for contributors whose local JDK
   has moved ahead of the Java 21 toolchain — under JDK 27 the previous version left JDK and library classes
   uninstrumented without failing the build. No upgrade action; the toolchain stays on Java 21.

---
## Version 4.12.15, 9/22/2026

The connected-trace release, and a lock-step round on all four runtimes: the Rust port ships 4.12.15 in the
same round (its Layer 3 starter gains dev mode, the restart-aware Redis retry, the Kafka shutdown twin, the
Playground E0 twin and the connected edge spans twin), and the python and node language packs move from
4.12.1 to 4.12.15 with the OpenTelemetry forwarder, the span-kind rule and, on node, the `llm.chat` /
`llm.stream` AI nodes — one number on all four. Upgrade action: read items 1 and 3; nothing to configure.

### Changed

1. **A traced HTTP request is one connected span tree whose root is the edge's round-trip span (#444; #447 is
   the Sonar sweep of the same round).** REST automation mints a span when a request arrives and records
   `service=http.request` when the response completes — buffered, streamed, error page or housekeeper timeout —
   with `exec_time` the round trip and `parent_span_id` the inbound `traceparent` span; the first function and
   the authentication service parent onto it. The Event-over-HTTP stream relay's client leg
   (`async.http.request`) now parents onto its sender, and a streamed response is traced at its head and its
   tail, never per token: the writer stamps the producer's trace and span on the first segment and the terminal,
   the reply lane annotates the terminal's record with `frames` (the number of data segments it rendered), and
   raw token frames carry no trace. The OpenTelemetry forwarder maps SERVER iff `service == http.request`; every
   function execution is INTERNAL. `skip.rpc.tracing` is documented for what it always did — suppress the
   caller-side RPC `round_trip` record only. Found by the maintainer's Dynatrace review of the four-runtime
   certification traces; the report (`docs/test-reports/otel-dynatrace-certification.md`) gained Scenarios 7–9
   — two engines one trace, four runtimes one trace, and the connected trees confirmed in the backend UI on
   error traces and on token-bearing streams.

   **Upgrade action:** read — one more span per traced request; a backend's response time for a service is now
   the request's round trip, not the first function's few milliseconds; the first function is INTERNAL, so a
   dashboard keyed on `kind=SERVER` moves to the `http.request` record; an Event-over-HTTP callee edge records
   its own round trip between the caller's span and `event.api.service`. Guides: observability (*The edge's
   round-trip span*), HTTP streaming (*Tracing a stream*), Event-over-HTTP.

2. **minimalist-kafka joins the graceful shutdown (#440, #441).** `KafkaRuntime.shutdown()` runs on
   `Platform.onShutdown`: the flow adapter's consumers close first — an explicit LeaveGroup the broker observes,
   so a rolling restart rebalances at once instead of waiting out the session timeout — then the producer
   flushes and closes. Both halves are bounded by the 10 s `KafkaRuntime.SHUTDOWN_GRACE`, and a producer close
   the grace could not drain reports what it left undelivered instead of waiting without bound. Pinned by
   `KafkaShutdownTest`. No upgrade action.

3. **The home page outside dev mode is a plain page (#449).** The Playground web app's `index.html` was the
   engine jar's static `public/index.html`, so a Layer 3 application served the Playground UI at `/` in every
   environment — with the dev-only services absent outside dev, a production home page that reads as a broken
   workbench. The entry page is now `template/playground.html`, served by `get.index.html` only when
   `app.env=dev` (the same gate as every Playground service); the plain "MiniGraph Service" page is both the
   static `public/index.html` and the routed page for any other `app.env`, an absent one included (the function
   used to default to dev). The starter template gains the `get.index.html` route (its dev mode showed the UI
   only through the static fallback) and a `/` test, and the classpath-order collision with platform-core's
   placeholder page no longer decides what a browser shows.

   **Upgrade action:** read — a Layer 3 application that never routed `get.index.html` now gets the plain page
   at `/` in dev mode too: add the route (the AI guide's `playground-enabled` profile always listed it). An
   application with no `app.env` gets the plain page where it used to get the Playground. The webapp's
   `npm run release` now writes the assets to `public/assets/` and the entry page to
   `template/playground.html`.

**Lock-step.** The Rust port's 4.12.15 (mercury #312–#321) carries the twins of items 1–3 plus its own: the
Layer 3 starter's dev mode (its P10, Increment 134), the restart-aware Redis retry in the shared foundation — a
heartbeat monitor (`redis.heartbeat.ms`, Rust engine only) and one retry per lost connection for idempotent
commands (Increment 135; Lettuce needs no twin because it requeues unwritten commands), the Playground E0 twin
(the support-triage graph and the `llm.stream` relay, Increment 132) and the *Tracing a stream* guide section.
The python (#33–#36) and node (#101–#104) packs adopt 4.12.15 with the OpenTelemetry forwarder twin (opt-in,
dependency-free), the SERVER-iff-`http.request` span-kind rule and, on node, the `llm.chat` / `llm.stream` AI
nodes; their per-release interop evidence is the four-runtime certification drive of 2026-09-22 recorded in each
repository's `docs/test-reports/otel-dynatrace-certification.md`.

---
## Version 4.12.14, 9/21/2026

The lock-step release — one number on both engines. On the Java side it carries one change (below); it is
also the number the Rust port adopts on catching up: the completed minimalist-kafka port (the Confluent
Schema Registry wire format for JSON Schema and Avro, the sync-over-async facade tasks over Kafka, the
`sync-over-async-demo` mirrored with its raw, JSON Schema and Avro legs, the AI-contract guide twin), its
lock-step round with 4.12.12/4.12.13 (the CompileGraph task↔skill gate, the case-insensitive
`input.header.*` fallback, the snake_case log-context keys with the automatic UTC timestamp), the
OpenTelemetry trace forwarder port (mercury #307 — the `opentelemetry-forwarder` twin, certified against
Dynatrace), and the first crates.io publication of five crates — `mercury-minimalist-kafka`,
`mercury-sync-over-async`, `mercury-opentelemetry-forwarder`, `mercury-redis-connection` and
`mercury-distributed-cache`; all twelve mercury crates are on the registry at 4.12.14 (2026-09-22). No
upgrade action for Java applications beyond the note under item 1.

### Changed

1. **`group.protocol=auto` is the bundled Kafka consumer template's default (#436).** The template now
   ships `group.protocol=${KAFKA_GROUP_PROTOCOL:auto}` uncommented, so an application that never set the
   key joins a KIP-848 cluster (Apache Kafka 4.0+ with `group.version` finalized) with the consumer
   rebalance protocol — incremental reassignment, only the interrupted member's partitions move — and an
   older cluster keeps `classic`. Java resolves `auto` with one `group.version` feature probe per cluster;
   the Rust port resolves it optimistically (start with `consumer`, rebuild the binding once as `classic`
   when the broker refuses the join) — same outcome, stated in the guide. The conflict guard stands:
   `session.timeout.ms`, `heartbeat.interval.ms` or `partition.assignment.strategy` in the template
   resolve `auto` to `classic` with a `WARN` naming the keys. Found by the Rust K4 interop drive, which ran
   both engines classic on a Kafka 4.3.1 broker that already finalized `group.version=1` — automatic
   switching had been opt-in and nobody had opted in.

   **Upgrade action:** read, not configure — an application that never set `group.protocol` now uses the
   consumer rebalance protocol on a KIP-848 cluster; set `KAFKA_GROUP_PROTOCOL=classic` (or the key in your
   own template) to keep the classic protocol regardless of cluster support.

**Lock-step.** The Rust port catches up to 4.12.14 at this release (mercury: the K5 branches, the docs
twin, the lock-step round and the OpenTelemetry forwarder port — `docs/test-reports/otel-dynatrace-certification.md`
in the Rust repository, the twin of this repository's report); the two engines' Kafka building blocks were driven against each other on
one broker, one Redis and one Schema Registry — the Confluent frames decoded in both directions by both
engines, a mixed Java+Rust consumer group, and a Java facade delivering replies to a waiting Rust facade
through the Redis return route (`docs/test-reports/minimalist-kafka-interop.md` in the Rust repository).

---
## Version 4.12.13, 9/20/2026

### Added

1. **`f:lookup(table, value[, default])` — a static decision table resolved with no function (#431).**
   A simple plugin for Event Script and MiniGraph data mapping. The table is a map (or JSON text) whose
   `keys` lists the rule names in priority order and whose rule fields list the values that select them —
   lists, or JSON arrays written as text (`community-property=[ "CA", "TX" ]` on a graph node); values
   compare as text, case-insensitively; a miss returns the optional third argument, or null. The common
   case of a decision table is therefore one `graph.data.mapper` entry —
   `f:lookup(state-rules, input.body.state, text(unknown)) -> output.body.rule` — and a composable
   function is kept for a ruling that needs more than a lookup. Errors: `Expected two or three input
   values - actual=N`, `Missing keys in input`, `Missing key in input: X`, `Input is not a list of
   values`, `First argument must be a decision table as a map or JSON text`. The `graph.task` recipe
   (#430) shows both paths over one skill-less `DecisionTable` node whose properties are graph data,
   handed whole to a function by one input entry (`state-rules -> table`) — the product owner certifies
   the rules on the graph and a new table is a new graph version, never a code change. Pinned by
   `unit-test-task-9` and `unit-test-lookup-1`; catalogued for Event Script with a Layer 2 example.

   **Upgrade action:** none — a new plugin; existing plugins and mappings are unchanged. Plugin authors:
   a plugin class may not reference `SimpleMapper` directly (the loader's bytecode gate skips such a
   class silently); reach the serializer through `SimplePluginUtils`.

2. **Per-iteration suspend/resume under `for_each` (#418, #420; design `draft-design-specs/
   subgraph-suspend-resume-for-each.md`, #415).** A parent that invoked a suspending subgraph through
   `graph.extension` + `for_each[]` wrote one store record for all iterations — every child inherits
   the business correlation id by design — so N concurrent suspensions collided and which one survived
   was a race. The array index now rides the invocation header, is lifted to the reserved
   `model.iteration_index` (never persisted, never mappable), and joins the store key as a third
   segment — `graph:{graph_id}:{cid}:{index}` — appended **only when an index is present**, so a single
   delegation keeps its two-segment key and pre-upgrade records stay reachable. The design rules are
   declared in the workflow-suspension guide, not enforced by the engine: positional consistency
   (appending to the array is supported); parent → `for_each` → flow → suspending graph is unsupported
   (let the subgraph call the flow instead); nested `for_each` with suspension is a non-goal.

   **Upgrade action:** none for the bundled Redis store (`minigraph-state-redis`). A **third-party state
   store** must honour the optional `index` field now present in the persist body (`type=put`) and the
   retrieve body (`type=get`) by appending it to its key, as the state-store contract in
   `workflow-suspension.md` states; a store that ignores it keeps the pre-4.12.13 collision under
   `for_each`.

3. **Application log context: an automatic UTC timestamp and snake_case keys (#414).** The context
   block on every log line written inside a traced worker now always carries a machine-parseable UTC
   time: when `app-log-context.yaml` maps `$utc` to no key, the engine inserts it as `timestamp`
   (falling back to `utc` if `timestamp` is taken, and leaving the template alone with a warning if
   both are) — the record's top-level `time` is a local timestamp with no offset, and log-to-trace
   correlation resolves on a time window, so a line parsed in the wrong zone can be correctly
   correlated and still invisible on its trace. The default template's output keys are now `cid`,
   `trace_id`, `trace_path`, `span_id`, `parent_span_id`, `service`, `timestamp` — snake_case, matching
   the distributed-trace block on the same record. `PostOffice.updateContext` refuses the reserved
   names in **both** spellings with an `IllegalArgumentException`, and a developer key can no longer
   shadow a template key (developer keys render first; the template wins).

   **Upgrade action:** the emitted key names changed. A saved query or dashboard keyed on
   `context.traceId` / `spanId` / `parentSpanId` / `tracePath` moves to the snake_case names — or keeps
   the old names by writing them on the left side of your own `app-log-context.yaml`, which remains
   your choice. Delete any hand-written `timestamp: $utc` line; the engine supplies it. Code that
   called `updateContext("trace_id", …)` or `updateContext("traceId", …)` now fails fast instead of
   silently overwriting the real trace id.

4. **`hello.rpc` in `examples/lambda-example` (#434)** — the request-response idiom as a runnable
   demo: build the event, `po.request(request, timeoutMs).get()`, **check the reply's status before
   reading its body** (a callee that throws replies with its error status and message), return the
   result; `POST /api/hello/rpc?timeout=300` with `{"sleep_ms": 1500}` shows the 408 a timeout
   produces. No upgrade action.

### Changed

5. **A function's error status comes from its cause chain, not the outermost wrapper (#427).**
   `EventEnvelope.setException` and `WorkerHandler` mapped the outermost exception class while the
   message came from the root cause — so an in-function `po.request(..).get()` timeout
   (`ExecutionException` wrapping `TimeoutException`) replied 500 "Timeout for N ms", and a
   `CompletionException` around an `AppException(404)` lost its 404. One rule now
   (`Utility.getStatusFromException`, shared with `EventStreamWriter.fail`): walking the cause chain,
   the first `AppException` (its status), `TimeoutException` (408) or `IllegalArgumentException` (400)
   wins; 500 only when none is present. The event-envelope reference's status table states the rule.

   **Upgrade action:** read, not configure — an application that relied on a 500 for a wrapped carrier
   now sees the inner status: an in-function RPC timeout is 408, a joined `CompletableFuture` failure
   keeps its `AppException` status. Accepted edge: an `IllegalArgumentException` deliberately wrapped in
   an `IOException` now reports 400.

6. **`v1.cache.redis` classifies its Redis failures — 408 for a command timeout, 503 for an unreachable
   Redis (#429).** Layers 2 and 3 answered 500 for a Redis outage: the flow and graph engines pass a
   task's status through faithfully, and Lettuce's exceptions carry none. `RedisFailure.classify`
   (`redis-connection`) walks the cause chain — `RedisCommandTimeoutException` → 408 with Lettuce's
   message; `RedisConnectionException`, `ConnectException`, `ClosedChannelException` or a closed/rejected
   connection → 503 `Redis unavailable - …`; a server answer such as WRONGTYPE stays 500 — and
   `RedisCache` applies it around the store call. Proven by the Java ⇄ Rust distributed-cache interop
   drive (`docs/test-reports/distributed-cache-interop.md`, #426/#428: 122 of 122 checks; no outage
   probe on any layer of either engine answers 500).

   **Upgrade action:** read, not configure — a caller that keyed on 500 for a Redis outage now sees 408
   or 503.

7. **The ADR ledger records decisions only; proposals live in `docs/arch-decisions/RFC.md` (#421,
   #424).** ADR-0013 to ADR-0017 accepted; the proposal register uses `RFC-NNNN` ids and the status
   vocabulary `Open · Parked · Promoted → ADR-NNNN · Withdrawn`, and is packaged into the AI-contract
   skill snapshot next to `ADR.md`, so an agent reading the ledger can follow the pointer. No upgrade
   action.

8. **Documentation.** MiniGraph: a static decision table is graph data (#430); a null mapping source
   removes the target — in Event Script a null source applies only to `model.*` targets, where it
   removes the key, and any other entry is ignored (#432, claim `null-source-removes-target`); the
   `for_each` store key stated on every page that quotes it (#420, #425); the log-shipping boundary —
   application log forwarding is the platform's job, not the engine's (#416). Guides corrected by a
   source-blind fresh-agent probe (#434): a function bound directly to a REST endpoint receives the
   whole `AsyncHttpRequest` (the tutorials had shown a `Map` input), a typed function sets status and
   headers by returning an `EventEnvelope`, the `/health` response shape and the info/health contract
   (info must be a Map; health may be a String or a Map), the `List<PoJo>` rule (`inputPojoClass`), and
   the `graph.task` output-mapping source rule. The OTel certification's Scenario 6 confirmed in the
   Dynatrace UI at scope version 4.12.11 (#412); the 4.12.12 CHANGELOG entry completed (#411).

### Fixed

9. **The shared Redis connection resets after a command timeout (#433).** After a long outage the
   shared Lettuce connection recovered on its reconnect backoff — capped at 30 s — while
   `redis.health`, a fresh probe connection, was already green: a pod kept timing out against a healthy
   Redis behind a green health check. Both backends now extend `ResettableRedisBackend`: `commands()`
   and `async()` are stable facades that resolve the live connection per call; a timeout on a connection
   that is not open resets it at once, the second consecutive timeout on an open connection does (a
   reply clears the count); the next command reconnects; a connect that fails is a fast 503 and is not
   retried for 250 ms, so a burst of callers is not a connect storm. `MPUT` reports its awaited pipeline
   timeout through `RedisBackend.onCommandTimeout()` and is now the same 408 as a blocking timeout (was
   an `IllegalStateException` mapped to 500). Proven live on the cache example: a live reply 30 ms after
   Redis returned, against up to the whole backoff window before (recorded in the interop report).

   **Upgrade action:** none to configure — recovery is now bounded by `redis.timeout.ms`. A caller keyed
   on 500 for an `MPUT` timeout now sees 408.

10. **Layer 1 of the distributed-cache example surfaces a cache failure, never a miss (#426).**
    `ProfileCacheL1` tested only the reply body, so with Redis down a GET read "Profile not found" and a
    POST would have acknowledged a store. A `checked()` guard rethrows any reply of status 400 or above —
    the rule for any `PostOffice` caller: check the reply's status before reading its body (Layers 2 and
    3 never had the gap; the flow and graph engines check for the author). Example only; no engine
    change.

11. **BouncyCastle aligned at 1.86 (#417, #420).** Dependabot bumped `bcprov` alone and `bcpkix` stayed
    at 1.84, so the test classpath resolved a mixed pair; both are now 1.86 with `bcutil` following.
    Test scope only — no published artifact and no consumer classpath changes.

**Lock-step.** Every port adopts the Java release number at its next catch-up. The Rust port caught up
at 4.12.12 on 2026-09-21 and already carries the per-iteration suspend keys, the cache guard, the
failure classification, the decision-table recipe, the `lookup` plugin, the null-source rule and the
guide parity round (mercury #298); the remaining items here are assessed at its next catch-up, which
adopts 4.12.13.

---
## Version 4.12.12, 9/17/2026

### Fixed

1. **`kafka.health` answers correctly on a produce-only leg — 4.12.11 covered only half the path.**
   With `kafka.consumer.enabled=false` (the produce-only leg of a bridge, where the cluster grants no
   consumer credentials) a field deployment still failed, now reporting
   `Class org.apache.kafka.common.security.oauthbearer.DefaultJwtRetriever could not be found`, and
   `/health` returned a raw HTTP 500 instead of a status a DevOps reader could act on.

   4.12.11 scoped the module-classloader override to client *construction*. Kafka consults the
   context classloader earlier than that — inside the **static initializer of its own configuration
   classes**. `ConfigDef.define` resolves a `Type.CLASS` setting's *default* the moment the key is
   defined, and `sasl.oauthbearer.jwt.retriever.class` defaults to a class **name**; so merely
   initializing `ConsumerConfig` is a classloading event, with no broker, no SASL, no credentials and
   no network involved. The produce-only path reaches that initializer while resolving its template,
   through `ConsumerConfig.configNames()`, before any client is built. The consumer path was spared
   only because its references to the same class are compile-time `String` constants that the
   compiler inlines — leaving client construction as its first touch, already inside the override.
   Same jar, same thread, same configuration: the difference was one inlined constant.

   Two properties made this worse than an ordinary lookup failure, and both shaped the fix. The
   failure arrives as an `ExceptionInInitializerError` — an `Error`, not an `Exception` — so it was
   not caught and escaped the function as a 500. And a class whose initializer threw stays erroneous
   for the life of the JVM: every later access fails on *every* thread, however correct its loader.
   One probe on one pooled kernel thread therefore poisons the class permanently, which is why the
   "waiting for a late credential" leniency cannot apply here — there is nothing to wait for, and
   only a restart clears it.

   The probe now runs **entirely** under the module's classloader — template resolution, client
   construction, the metadata round trip and close — as does the `type=info` path, which resolves the
   same template. A `LinkageError` renders as a 503 naming the *configuration* rather than escaping as
   an `Error`. `secondary.kafka.health` extends the same class and inherits the fix.

   **Upgrade action:** none to configure. An application on a produce-only leg whose `/health`
   currently returns 500 will report a correct status after upgrading; no wire, API or configuration
   key changed. Consumer-enabled applications were unaffected by the original defect and are
   unaffected by this fix.

2. **A MiniGraph node that names a composable function must now name the skill that runs it.**
   CompileGraph accepted a node carrying a `task` route with no `skill` and treated it as a
   structural node: the graph traversed it, the function was never called, and nothing was reported.
   The model looked correct and did nothing — a failure mode that cost a debugging round during the
   agent-orchestration E0 work.

   The deployment gate now rejects that node by name, as a **hard error** rather than a warning: a
   `task` route is a composable function the author means to call, so the node is *incomplete*, and a
   warning on a silently inert node is easy to scroll past — which is how the original case survived.
   The rule is **bidirectional**. Only `graph.task`, `graph.suspend` and `graph.resume` consume a
   task route (the latter two are documented supersets whose `task` names the pluggable state-store
   function), so a task under any other skill is equally unreachable, and one of those three skills
   *without* a task is the same inert node arrived at from the other side.

   Deliberately keyed on `task` alone, not on `input`/`output`: those are descriptor fields on
   non-executing node types — a `Provider` node uses `input` for its request shape, a `Dictionary`
   node uses `output` for its projection — and neither carries a skill by design. Keying on them
   rejects valid models; that was tried, and the tutorial graphs caught it.

   **Upgrade action:** this one can change a deployment outcome. A graph model containing such a node
   deployed successfully before and will now be **rejected at deployment**, with an error naming the
   node and its unreachable route. That node was already doing nothing, so the rejection reports a
   defect that was previously silent rather than removing working behavior — but a model that relied
   on the node being inert must have it removed or completed. Both directions of the rule hold
   without exception across every model in this repository: 64 nodes carry one of the three skills
   and all 64 carry a task, and no node carries a task under any other skill.

3. **Event Script resolves `input.header.*` against Kafka headers in their original casing.** Event
   Script lowercases a header reference, which matches the HTTP adapter because that adapter ingests
   headers lowercased — the two agree, and the lookup always succeeded. The **Kafka** flow adapter
   delivers record headers in original wire casing, so a producer-sent `Content-Type` could not be
   addressed by *any* `input.header.*` mapping: the reference silently resolved to null and the flow
   saw nothing.

   The lookup now falls back to a case-insensitive scan, and only when the direct lookup missed — so
   the HTTP path is untouched and pays nothing. The fix is deliberately in the *lookup* rather than
   normalizing at the Kafka adapter: lowercasing on ingest would change what the `*` whole-body
   passthrough hands a function and break flows that match exact casing today.

   **Upgrade action:** none. A mixed-case Kafka header that previously resolved to null now resolves
   to its value, which is the defect being fixed; nothing that resolved before resolves differently.

---
## Version 4.12.11, 9/16/2026

### Added

1. **OpenTelemetry trace forwarding is now an opt-in feature with a master switch — and it is
   certified against a real vendor backend.** `otel.forwarding` (default **false**) gates the
   forwarder through `@OptionalService`, so carrying the `opentelemetry-forwarder` dependency
   registers nothing: an application ships one artifact and DevOps decides per environment whether
   traces leave the process, either in `application.properties` or at launch with
   `-Dotel.forwarding=true` and no rebuild. `composable-example` demonstrates exactly that shape —
   dependency present, feature off — and doubles as the regression harness for it.

   Two hardening changes travel with it. **Credentials resolve per export**, through a `Supplier`
   rather than once in the constructor: a `@PreLoad` function is built before any
   `@MainApplication` credential bootstrap runs, so a token published later by a vault loader would
   otherwise be frozen out for the life of the process. And **export failures diagnose themselves** —
   the SDK's HTTP failure renders as a bare class name, so the forwarder now names the span, the
   trace, the HTTP status, the backend's own message, and the configuration key to look at. The two
   rejections that actually happen get explicit hints: a 404 is nearly always the signal path
   missing from the endpoint (the exporter wants the full `.../v1/traces` URL, not the vendor's base
   URL), and a 401/403 is the credential.

   **Certified end to end against Dynatrace SaaS**, exporting side *and* backend: six spans in one
   trace, queryable in the Dynatrace UI under the configured service name, with the span tree
   reconstructed from `parent_span_id`, span kinds mapped (`server` at the HTTP edge, `internal`
   downstream), and the instrumentation scope reporting the running release's version. An **A-B-A
   credential experiment** (real token → 0 of 6 export failures, bogus token → 6 of 6, real token →
   0 of 6) establishes that a clean run means the backend accepted the spans rather than the
   forwarder silently skipping them; the application returned HTTP 201 in all three legs, so a
   telemetry backend outage degrades observability and nothing else. Full record:
   [Test Report — OpenTelemetry forwarder against Dynatrace](docs/test-reports/otel-dynatrace-certification.md).
   Splunk Observability Cloud's header form is documented and parsed but has not been run live.

### Fixed

1. **`kafka.health` builds its probe client regardless of the thread context classloader.** A field
   deployment logged `Class org.apache.kafka.common.serialization.StringDeserializer could not be
   found` every five seconds, for hours, while the same JVM's real producers and consumers used the
   same `kafka-clients` jar without trouble. Kafka resolves a class-*name* configuration value
   through `Utils.getContextOrKafkaClassLoader()`, which prefers the thread context classloader and
   falls back to Kafka's own loader **only when the TCCL is `null`** — so a non-null but *wrong*
   context loader fails a lookup that a null one would have completed. `kafka.health` is a
   `@KernelThreadRunner` and warms up on the platform's kernel-thread executor, where a pooled thread
   need not have inherited the application's loader; `KafkaFlowAdapter` builds a consumer from the
   identical configuration on an ordinary thread and was unaffected — that difference was the
   diagnosis.

   Client construction now runs with the module's own loader as the context loader, scoped and
   restored in a `finally` so nothing leaks back to the pooled thread's next task.
   `secondary.kafka.health` extends the same class and inherits the fix.

   Passing deserializer *instances* instead — the first remedy proposed — is provably incomplete:
   with a blind-classloader test in place it removes the two deserializer lookups and the very next
   class-name setting fails instead (`metric.reporters` → `JmxReporter`, from the same jar). Kafka
   resolves metric reporters, the partition assignor, interceptors and SASL callback handlers the
   same way, so the classloader is the thing to fix rather than one setting at a time. The
   regression test needs no broker and no container: `KafkaHealthCheckClassLoaderTest` builds the
   probe on a thread whose context loader is a parentless, empty `URLClassLoader`, which reproduces
   the field's message verbatim against the pre-fix code.

### Changed

1. **A Kafka template that can never work now fails `/health` instead of reporting healthy forever.**
   The passing `Waiting for Kafka connection` status exists for exactly one situation — a credential
   a later `@MainApplication` bootstrap will publish, where failing the check would invite the
   orchestrator to restart a pod that cannot possibly produce the value. Everything else reported as
   passing is how a real defect hides, which is precisely what happened above: an unresolvable class
   logged every five seconds while `/health` stayed green throughout. A class that is absent from the
   classpath will not appear because we waited, so that case now answers **503** with
   `Kafka client configuration is unusable - <reason>`, deliberately naming the *configuration*
   rather than the network so the reader looks at the classpath instead of the cluster.

   **Worth a glance after upgrading**, in one narrow case: an application whose Kafka template
   genuinely cannot build a client has been reporting healthy and will now report 503. That is the
   correction, not a regression — but it is the one behaviour change in this release that a
   deployment can notice. Detection is by message text, because Kafka discards the
   `ClassNotFoundException` when it wraps it, and the default is *waiting* — so a reworded Kafka
   message degrades to the previous, lenient semantics rather than to spurious outages.

2. **Class-valued Kafka client settings are supplied as class objects, not names.**
   `KafkaClientConfig` wrote the serializers, deserializers and default partitioner as class names,
   so every client built from those templates depended on the building thread's context loader
   resolving them — the failure mode above. A `Class` object short-circuits `ConfigDef.parseType`
   (`if (value instanceof Class) return value`), so no classloader is consulted at all. The
   `kafka-connector` module has always done it this way; this converges `minimalist-kafka` with it.
   Nothing to configure, and a template that names its own `partitioner.class` still wins.

3. **The health probe's client construction was tidied to hold no resource it does not own.** Two
   changes, neither altering behaviour. The probe no longer hands deserializer *instances* to its
   consumer — once the properties carry `Class` objects those are redundant, since Kafka constructs
   the deserializers itself without consulting a loader, and handing them in left the method holding
   two `Closeable`s it must *not* close (the returned consumer owns them). And the classloader
   scoping moved into its own `withModuleClassLoader` helper, so the method that *creates* the
   consumer no longer wraps it in a `try`/`finally`: that shape reads as a missing
   try-with-resources, which cannot apply to a factory — closing the consumer before returning it is
   precisely the bug. Each half is now honest about what it does, which clears SonarQube
   `java:S2095` and `java:S2093` by construction rather than by suppression.

   The classloader override — the actual fix — is unchanged and still load-bearing: with it
   disabled, all six tests in `KafkaHealthCheckClassLoaderTest` fail.

4. **The `opentelemetry-forwarder` now releases its exporter through the platform's shutdown
   lifecycle** — `Platform.onShutdown(...)` instead of a hand-rolled
   `Runtime.getRuntime().addShutdownHook(new Thread(...))`. The extension had been missed when the
   in-tree cases were migrated in v4.12.9, so its final flush raced every other component's teardown
   on its own thread; it is now ordered and error-isolated with the rest. No configuration change.

5. Internal only: cleared IDE and SonarQube findings in `platform-core` **test** code — two unused
   imports, a redundant `@SuppressWarnings`, and javadoc corrections (unformatted blocks, a stale
   cross-reference). No runtime code, no test logic and no coverage was changed.

### Removed

1. **`otel.trace.forwarder.enabled` is retired**, superseded by `otel.forwarding`. It was a
   second-level in-process disable that made an already-registered forwarder a no-op; with the
   `@OptionalService` gate in front of it, the only way to *use* it became the contradictory pair
   `otel.forwarding=true` + `otel.trace.forwarder.enabled=false`. The gate does the same job more
   cheaply — no exporter, no thread pool, no shutdown hook — and `Telemetry` already skips a
   forwarder route that is not registered, so nothing logs or warns.

   **No action required, and no way to be surprised into exporting:** an application that sets it to
   `false` today lands on `otel.forwarding`'s default of *off* after upgrading. An application that
   wants forwarding off simply leaves the master switch alone.

---
## Version 4.12.10, 9/15/2026

### Added

1. **A release-over-release benchmark log** — `benchmark/benchmark-reporter/BENCHMARK-LOG.md`, with
   the first milestone entry recorded against this release. `benchmark-reporter` was built as a
   one-off A/B harness for the two elastic-queue stores; it is now a single-store benchmark of the
   in-memory event system, and the log makes performance a tracked property of each milestone rather
   than something measured once. Each run saves a timestamped report and finding under `analysis/`.

   The v4.12.10 entry is also the regression check on this release's riskiest change — collapsing
   `ServiceQueue` to one dispatch mode. **No regression:** the latency probe measured *while* a
   different route's spill runs improved at every percentile against the July baseline (p99.9
   1.54 → 1.141 ms), which is the isolation property ADR-0024 commits to. The log keeps the original
   Berkeley-DB-vs-file comparison too, because its result is counter-intuitive and no longer
   reproducible: Berkeley DB won most of the *isolated* benchmarks — 64% faster on one, 2.7× on
   overload throughput — and was still the wrong choice, because a latency-sensitive route's tail was
   8× worse at p99.9 while another route spilled.

### Changed

1. **Separate Redis clients for sync-over-async and the distributed cache — documented as the
   intended design.** The guides presented shared-vs-separate as an even choice; it is not. Each
   module should own its Redis client (`soa.redis.*` and `redis.*` respectively), and the
   `soa.redis.*` → `redis.*` fallback exists for **backward compatibility** — sync-over-async
   predates the cache and was configured under plain `redis.*`, and applications running it alone
   still may be. No code change: `RedisBackendFactory` already builds a client per call and every
   endpoint-defining key resolves per namespace, so two instances differing in server, credentials,
   TLS, and even topology already work. New *Separate Redis clients, by design* section in the
   distributed-cache guide names the decisive operational reason — a cache with an eviction policy
   can evict a `request:{cid}` rendezvous key **mid-request** — plus the partial-override trap (the
   fallback is per key) and the need to list both health probes.

### Removed

1. **The Berkeley DB elastic-queue store is retired** (`BdbElasticStore`), completing the migration
   begun in v4.11. Every route's back-pressure overflow buffer now spills to the dependency-free
   per-route segmented file FIFO unconditionally, and **platform-core no longer depends on
   `com.sleepycat:je`**. Retired with it: the `elastic.queue.store` switch, the
   `deferred.commit.log` property, and the `elastic.queue.cleanup` reserved route — all of which
   existed only to serve the Berkeley DB store.

   **No action required.** `file` has been the default since the store became selectable, and the
   field canary reported no ElasticQueue issues, which is what gated this removal. An application
   that still sets `elastic.queue.store` is unaffected: the property is no longer read, and the
   value it would have selected is what runs unconditionally. Nothing in the buffer was ever
   durable across a restart, so there is no data migration.

   **`ServiceQueue` now has one dispatch mode.** The store determined it — a carrier-pinning store
   had to run inline on the event loop, a virtual-thread-safe one could run off it — so retiring
   the pinning store collapses the branch: every route dispatches on its own virtual thread via a
   bounded mailbox, always. Tunables are unchanged (`elastic.queue.dispatch.mailbox.size`,
   `elastic.queue.segment.size.bytes`, both now documented in the Configuration Reference).
   See **ADR-0024**, and the measured comparison that justified the switch, retained at
   `benchmark/benchmark-reporter/analysis/`.

2. `benchmark-reporter` is now a **single-store benchmark of the in-memory event system** rather
   than an A/B harness — a documented performance baseline for validating milestone releases. The
   original Berkeley-DB-vs-file analysis and both report snapshots are kept in `analysis/` as the
   historical record of why the store changed.

---
## Version 4.12.9, 9/15/2026

### Added

1. **Streaming return route — cross-pod progressive rendering** (sync-over-async;
   design decisions D1–D8 and experiments E1–E4, PRs #365–#374). In a horizontally
   scaled deployment the pod that produces progressive events is generally not the pod
   holding the user's HTTP connection; this closes that gap with Redis alone — no broker
   on the path. A UI pod opens a streaming *rendezvous* keyed by a business
   correlation-id; any pod (or any engine — the wire contract is shared with the Rust
   port) posts ordered segments through `StreamResponder`, and the UI pod renders them
   progressively out its SSE edge. One Redis List mechanism serves both patterns — a
   one-shot response is the degenerate stream — with store-first appends, atomic
   append+TTL, destructive drains, best-effort wake-ups healed by final drains, and
   TTL-bounded crash recovery. `StreamBridge` + `EventStreamSink` wire a rendezvous to a
   `stream: true` endpoint in one call (SSE head, idle watchdog with the single final
   drain, 503 back-pressure before the head commits). The demo ships permanent
   `stream-ui` / `stream-producer` profiles with a chaos runbook, and the cross-pod test
   report records the live validation — including a real LLM token stream produced on
   one pod through the platform's SSE consumer and rendered by another.

2. Developer guide: *Pausing in a unit test* — `Utility.getInstance().sleep(ms)` replaces
   `Thread.sleep(ms)` in test code (SonarQube `java:S2925`), part of the PR #376 quality
   round.

3. **Clustered Redis for sync-over-async** — the return route now runs against a single-node
   Redis or a Redis Cluster (e.g. AWS ElastiCache cluster-mode-enabled) with no code change.
   Two keys select the client: `soa.redis.cluster.detect=auto` (default) probes the seed at
   start-up (`INFO` → `cluster_enabled:1`); anything else defers to the boolean
   `soa.redis.cluster.mode` (`true` = cluster, `false` = standalone), which is also the
   fallback when an `auto` probe is inconclusive. The boolean form matches a common
   cache-config convention, so it can be shared with a co-resident `redis.cluster.mode`.
   `soa.redis.cluster.nodes` lists cluster seeds (`host:port,…`), or a single seed /
   configuration endpoint suffices — the client discovers the shard topology. The route is
   cluster-safe by construction: every key operation is
   single-key, and the one two-key delete is split so no command spans two hash slots; classic
   Pub/Sub wake-ups still cross the cluster bus. Authentication is identical for both
   topologies — a new optional `soa.redis.username` supports an ACL/RBAC user (AWS applies one
   credential set to the whole replication group), sourced like `soa.redis.password` from the
   environment (a lower-`sequence` credential bootstrap publishes the vault secrets first). The
   producer-side `StreamResponder` and the `soa.redis.health` check are cluster-aware through
   the same seam. Standalone deployments are unchanged. (Config keys use the `soa.redis.*`
   namespace — see Changed.)

4. **Distributed cache module** (`extensions/distributed-cache`) — a generic Redis-backed L2
   cache exposed as one composable action function, route `v1.cache.redis`. Opt in with
   `redis.cache.enabled=true`; the same function then serves Layer 1 (PostOffice), Layer 2 (an
   Event Script task with output data mapping) and Layer 3 (a `graph.task` node). Operations:
   `PUT`/`GET`/`MGET`/`MPUT`/`DELETE`/`PUT_IF_NOT_PRESENT` plus FIFO `LIST_PUSH`/`LIST_POP`/
   `LIST_LEN`, over opaque `byte[]` values (the caller owns serialisation, for cross-layer and
   cross-language interop). Every stored key carries a TTL from birth — `SETEX`, atomic
   `SET NX EX`, atomic `RPUSH`+`EXPIRE` — and `MPUT` is a pipelined per-entry `SETEX`
   (TTL-preserving, unlike a raw `MSET`). Cluster-safe by construction: single-key ops route to
   their slot, a cross-slot `MGET` is scatter-gathered by the Lettuce cluster client, and `MPUT`
   pipelines independent single-key writes. Tunables: `redis.cache.instances` (worker
   concurrency, all sharing one multiplexed connection — no pool), `redis.cache.default.ttl`
   (default `1h`), `redis.cache.key.prefix` (an app namespace). The reserved `redis.health`
   check ships with it. Reuses the shared `redis-connection` foundation under the plain
   `redis.*` namespace, so it coexists with sync-over-async's `soa.redis.*` or shares one Redis
   via the fallback. Design: `draft-design-specs/distributed-cache.md`. Rust port in lockstep.

5. **Platform shutdown lifecycle** — `Platform.getInstance().onShutdown(Runnable)` (PR #390). The
   platform owns a single JVM shutdown hook, installed lazily on the first registration; callbacks
   run in reverse registration order (last opened, first released) and each is isolated, so one
   failing callback cannot block the rest. It replaces hand-rolled
   `Runtime.getRuntime().addShutdownHook(new Thread(...))` calls — uncoordinated threads with no
   ordering and no error isolation — and the three in-tree cases (`PersistentWsClient`,
   `BdbElasticStore`, `FileElasticStore`) are migrated onto it. The distributed cache registers its
   Redis-connection close the same way, so the connection is released only when one was actually
   opened.

6. **General purpose MsgPack serialization** — `MsgPack.packMapOrList(Object)` /
   `MsgPack.unpackMapOrList(byte[])` (PR #396). `MsgPack.pack`/`unpack` are the *event payload*
   codec: they wrap a PoJo or primitive with its type under the reserved `_T`/`_D` keys and strip
   them on the way back, so a user Map that happens to carry a `_T` key comes back changed. The new
   pair never applies that encoding — a Map or List round-trips verbatim — making `MsgPack` usable
   as an application's own portable binary serializer. Map or List only; encode a PoJo yourself
   first (for example with `SimpleMapper`). The two roles are now layered rather than tangled: the
   new methods are the primitives and `pack`/`unpack` delegate to them, so `pack`/`unpack`
   behaviour is unchanged. Prefer this pair over `EventEnvelope.toBytes()` for a value another
   language pack must read. See *API Overview → Binary serialization with MsgPack*.

7. **Worked example: one distributed cache across all three layers**
   (`examples/distributed-cache-example`, PRs #392, #395, #397). The same profile GET/POST/DELETE
   CRUD exposed three times over one shared `cache-demo:` cache — Layer 1 as a single PostOffice
   function, Layer 2 as one Event Script flow (an `input.method` → action mapper plus a decision),
   Layer 3 as one graph with a decision node — so a profile written through one layer reads back
   unchanged through the other two. The cache value is a plain MsgPack-packed Map (item 6), which
   is both compact and the form every language pack reads, so the example doubles as the interop
   harness for the Rust port. End-to-end tests run on an embedded Redis; the runnable app uses
   `helpers/redis-standalone`.

8. **The Layer 3 starter template ships dev mode** (`templates/starter-graph`, PR #397). The
   template now carries the MiniGraph Playground UI, the session WebSocket, the AI companion
   endpoint, and the `scripts/playground-session-broker.mjs` broker, gated by a single
   `app.env=dev` line — so a new knowledge-graph project can be co-authored with an AI agent from
   its first run, and removing that one line closes the whole surface for production. The
   distributed-cache example enables the same surface alongside its ordinary Layer 1 and Layer 2
   routes, showing that dev mode is additive rather than a separate application.

### Changed

1. **sync-over-async adopts a `soa.redis.*` config namespace (backward-compatible).** The
   module's Redis keys now have preferred `soa.`-prefixed forms — `soa.redis.host`,
   `soa.redis.port`, `soa.redis.username`, `soa.redis.password`, `soa.redis.ssl`,
   `soa.redis.database`, `soa.redis.timeout.ms`, `soa.redis.cluster.detect`,
   `soa.redis.cluster.mode`, `soa.redis.cluster.nodes`, `soa.redis.health.timeout`,
   `soa.redis.health.startup.grace` —
   so sync-over-async owns its own Redis configuration and does not collide with another
   `redis.*` consumer in the same application (a distributed-cache library, or
   `minigraph-state-redis`) that may point at a different server, auth, or topology. **No
   migration required:** each key falls back to the un-prefixed `redis.*` form when the `soa.`
   one is absent, so existing deployments keep working; set `soa.redis.*` only to override the
   fallback or to decouple from a co-resident `redis.*` consumer. The health **route** rename
   from PR #377 (`redis.health` → `soa.redis.health`, freeing the plain name for the planned
   generic Redis distributed-cache module) still stands — update
   `mandatory.health.dependencies` / `optional.health.dependencies` to `soa.redis.health`
   (route names have no fallback). `soa.redis.health` probes the sync-over-async Redis; a
   `minigraph-state-redis` deployment needs its own check for its `redis.*` server.

2. **sync-over-async is transport-neutral, and minimalist-kafka moves to test scope
   there** (PR #364). The facade tasks speak the module's own flow-level `cid` key; the
   Kafka wire header belongs to the transport and is configurable there
   (`kafka.correlation.id.header`, with per-binding overrides). **Consumer note:** an
   application that relied on sync-over-async's transitive `minimalist-kafka` dependency
   must now declare `minimalist-kafka` itself.

3. **Redis client layer extracted to a shared `redis-connection` foundation.** The
   standalone/cluster seam (`RedisBackend`), connection config (`RedisConfig`), factory, auth,
   TLS, and the PING health-probe now live in `extensions/redis-connection`, which both
   sync-over-async and the new distributed cache depend on — no module re-implements Redis
   wiring. `RedisBackend` is generic in its value type (`RedisBackend<String>` for
   sync-over-async's text payloads, `RedisBackend<byte[]>` for the cache's opaque values), and
   `RedisConfig.from(config, prefix)` reads a module's namespace (`soa.redis.*` or `redis.*`)
   with the same `redis.*` fallback. Each module binds the shared health-probe with a thin
   `@PreLoad` subclass fixing its own route (`soa.redis.health` / `redis.health`). Pure
   refactor — no wire-format or behaviour change, and no config change for existing
   sync-over-async deployments.

4. **A Layer 3 application needs one graph endpoint, not one per graph** (PR #397). The graph id in
   `POST /api/graph/{graph_id}` is a URL path parameter, so a single `rest.yaml` entry and the stock
   `graph-executor` flow serve every model an application deploys — adding a graph means adding its
   id to `graphs.yaml`, never a bespoke route. The distributed-cache example's hand-written
   `/api/l3/profile` endpoint and its per-graph flow were removed in favour of the standard pair,
   and the AI agent guide now scaffolds from `templates/starter-graph` (which ships the complete
   surface) rather than trimming a fuller example down.

   A related packaging note for graph applications: depend on **`minigraph-playground-engine`
   alone**. It brings `event-script-engine` and `platform-core` transitively, and declaring all
   three creates a resource collision — the Playground UI is `classpath:/public/index.html` inside
   the engine while `platform-core` ships a placeholder page at the same path, so whichever jar
   comes first on the classpath wins. Tests, `curl`, and the companion endpoint all stay green when
   this goes wrong; only a browser reveals it.

### Fixed

1. platform-core HTTP client: `:` stays raw in URI path segments (RFC 3986 allows it as
   `pchar`), so Google-style custom methods (`.../models/<model>:streamGenerateContent` —
   every Google Cloud `:verb` API) no longer 404 (PR #372, with a regression pin).

2. Test suites no longer assert liveness on a racy **closing** post (PRs #378, #379): a
   drain already in flight can pop the terminal segment, deliver it, and close the
   rendezvous before the producer's own route check runs, so `post` may answer `false`
   although the segment WAS delivered. The producer contract holds ("false = stop
   producing") — the assertions, not the engine, were wrong. Surfaced by the Rust port
   running the same scenarios under a different scheduler.

3. Sonar/IDE quality round across the sync-over-async extension and demo (PR #376) —
   cognitive-complexity and duplicate-literal cleanups, `synchronized` lazy-init for
   plain fields, and the `SyncRuntime.activeStreams()` observer accessor so diagnostics
   never obtain the closeable coordinator. A follow-up round after the clustered-Redis work
   (PR #386) cleared three more: an unused return from `PendingRequests.remove()`,
   try-with-resources for the cluster-detection probe client, and coverage for the explicit
   `cluster.mode` branch.

4. **A failure inside a MiniGraph async skill callback now surfaces as the node's error instead of
   hanging silently** (PRs #393, #394). `graph.task`, `graph.extension` and `graph.api.fetcher`
   completed through `Mono.create(sink -> pending.thenAccept(...))`, so an exception thrown inside
   that callback was swallowed by the unobserved `CompletableFuture` stage: the sink never
   completed and the caller timed out with **zero diagnostics** — the graph appeared to traverse
   fully and downstream calls logged success, so it read as a transport fault. Both async skills
   now complete through a guarded path that unwraps a failed future and routes a throwing handler
   to `sink.error`, rendering the failure exactly like a synchronous skill throw with trace context
   intact. The two output-mapping errors were reworded to name the offending node, quote the
   `lhs -> rhs`, and state the rule directly: an output-mapping left side must be a constant or a
   `result.` / `model.` / `<node>.` element — `input.*` is valid only on the input side. To echo an
   input value, stage it at a mapper or decision node and map it out from `model.`.

5. The `mini-scheduler` job-list endpoint tolerates a state file caught mid-write (PR #384).
   `ScheduleAdmin.getJobList()` answered 500 when a scheduled job was concurrently rewriting a
   state file: the sample writer truncates before writing, so a concurrent read sees 0 bytes, Gson
   returns a null map, and the timing lookup threw an NPE. The single-job GET path already
   tolerated the same transient read; the list path now does too, contributing an entry with no
   timing rather than failing the whole list.

### Security

1. **CVE-2026-87823 / SNYK-JAVA-COMGITHUBLUBEN-19659584** (CWE-190 integer overflow,
   CVSS 8.8, no known exploit): `kafka-clients` 4.3.1 — the newest release — ships the
   vulnerable transitive `com.github.luben:zstd-jni` 1.5.6-10 and no kafka-clients
   upgrade carries the fix, so the fixed **zstd-jni 1.5.7-16** is pinned directly
   (runtime scope, like the transitive it replaces) in `minimalist-kafka`,
   `kafka-connector` and `kafka-standalone`. Maven nearest-wins resolution makes the pin
   effective for every downstream consumer — all ten Snyk-flagged projects re-resolve
   1.5.7-16. Remove the pins when kafka-clients ships zstd-jni ≥ 1.5.7-14. (The Rust
   port is not exposed: its Kafka client builds without the zstd codec.)

2. **CVE-2026-90559 / SNYK-JAVA-ORGXERIALSNAPPY-19778376** (CWE-787 out-of-bounds write
   in `Snappy.uncompress(ByteBuffer, ByteBuffer)` — destination buffer capacity is never
   validated against the decompressed size; CVSS 8.7, no known exploit): `kafka-clients`
   pulls `org.xerial.snappy:snappy-java` 1.1.10.7 transitively, and NVD records every
   version **through 1.1.10.8 — the newest release (2025-07-19)** as affected, so unlike
   the zstd-jni finding there is nothing to pin to. The snappy codec is **excluded**
   instead at all six Kafka artifact declaration sites (kafka-connector,
   minimalist-kafka's client and embedded test broker, twin-kafka, sync-over-async,
   kafka-standalone) — extending the same opt-in codec contract as lz4: no framework
   module enables Kafka compression, codecs load lazily and the producer default is
   `none`. An application that produces or consumes snappy-compressed records must
   declare `org.xerial.snappy:snappy-java` itself, as it already must for lz4. Drop the
   exclusions once a fixed snappy-java is released. (Upstreamed from a field-authored
   patch. The Rust port does not use snappy-java — librdkafka's snappy support is its
   own C implementation, a different codebase not covered by this CVE.)

3. **No credential literals in test fixtures** (CWE-798, PR #381). The field's Snyk Code policy
   escalates hard-coded-credential findings to High, and two test literals in the Redis
   health-check auth suite tripped it. Rather than suppress the findings, the literals are gone:
   the fixture credential is generated per test run and the embedded server is started with that
   value (authoritative by construction), and the deliberately-wrong credential for the WRONGPASS
   scenario is derived from it by suffix — guaranteed unequal, still not a literal. A repo-wide
   sweep confirms no credential literal remains.

---
## Version 4.12.8, 9/12/2026

### Added

1. `redis.health` — a ready-made health check for the Redis used by the sync-over-async
   extension (route auto-registers when the jar is on the classpath; opt in via
   `mandatory.health.dependencies` / `optional.health.dependencies`). One PING on a
   dedicated connection proves connectivity, TLS and authentication; the
   `minigraph-state-redis` extension reads the same `redis.*` parameters, so one probe
   covers a deployment using either or both. Tunables: `redis.health.timeout` (5s) and
   `redis.health.startup.grace` (30s). Every critical infrastructure component needs a
   health check service.

### Fixed

1. `kafka.health` and `secondary.kafka.health` resolve their probe client configuration
   **lazily** — at client build time, re-resolved on every rebuild — never in the
   constructor (upstreamed from a field merge request). A `@PreLoad` function is
   constructed before any `@MainApplication` credential bootstrap publishes its system
   properties (the vault pattern), so a constructor-resolved `sasl.jaas.config` template
   froze the credential as missing for the life of the instance and every probe failed
   forever with Kafka's `ConfigException: The OAuth configuration option clientId value
   is required`; deployments had to demote `kafka.health` out of
   `mandatory.health.dependencies`. The check now heals on the first probe after the
   credential lands — no restart.

2. While a health probe's configuration is still **unusable** — the client cannot be
   built from it, or the server rejects the credentials (Redis `NOAUTH`/`WRONGPASS`, the
   signature of a password that has not landed yet) — `type=health` reports a **passing**
   `Waiting for ... connection` status instead of failing `/health`: an orchestrator
   restart cannot produce a missing credential. Only a genuine connectivity failure
   (client built, server unreachable) fails the check with status 503.

### Changed

1. The Kafka health checks run on **kernel threads** (`@KernelThreadRunner`), joining
   `SimpleKafkaNotification` and `SchemaCodec`: the Kafka consumer performs network I/O
   on the calling thread inside `synchronized` sections, which pins a virtual-thread
   carrier on Java 21 (JEP 491 lifts that only in JDK 24+). `redis.health` deliberately
   stays on virtual threads — Lettuce does its I/O on its own event-loop threads and the
   caller merely awaits a future, which unmounts cleanly.

2. A failed health probe returns a 503 response carrying a key-value message —
   `{"text": "<reason>", "code": 503}` — instead of a bare exception string: the status
   code is what the health aggregation (and Kubernetes) detects; the map is for the
   DevOps reader.

3. Health-check hardening from the review round: `AtomicReference` instead of volatile
   reference fields, fail-fast `Objects.requireNonNull` on the probe-config suppliers
   (with the non-null result contract documented), the background warm-up on the
   platform's managed executors, and the twin's fallback tunable helper relocated to its
   only user (`SecondaryKafkaHealthCheck`).

---
## Version 4.12.7, 9/11/2026

### Added

1. Three-layer starter templates under `templates/` — `starter-function` (Layer 1),
   `starter-flow` (Layer 2) and `starter-graph` (Layer 3, a zero-code knowledge-graph
   service behind the CompileGraph gate): copy-out projects with standalone build files
   that ship BOTH Maven and Gradle (keep one, delete the other — the Gradle option
   applies to templates only; the engine reactor stays Maven). Each template carries a
   README and an AGENTS.md that routes a fresh AI agent to the entry-point playbook.
   Reactor-listed so every build proves them, with a new `templates-gradle` CI job
   verifying the Gradle side. Lock-step with the Rust engine's template crates — the
   Layer 2 flow YAML and the Layer 3 graph model are byte-identical across engines.

2. Fresh-agent entry-point playbook in the AI developer guide ("Starting a
   collaboration — two typical entry points"): the greenfield conversation (confirm
   intent, offer AI-enablement, recommend the knowledge-graph path as a question,
   scaffold from a starter template) and the existing-repository case (offer
   AI-enablement first, fold hand-written per-tool context into the shared memory
   layer, then orient). Packaged in the AI contract, so fresh agents receive it
   version-matched.

3. The Mercury Family page (`docs/mercury-family.md`) — the five-member family
   (agent-memory, mercury-composable, mercury, mercury-python, mercury-nodejs) with a
   home-page hero button and an Orientation nav entry, following agent-memory's
   promotion into the family at github.com/Accenture/mercury-go.

### Fixed

1. The simple-plugin allowlist gate now scans method bodies, not just class shape:
   `RecursiveClassTypeExaminer` walks call and field owners, `new`/cast/`instanceof`
   types, lambda and method-reference handles (invokedynamic, including
   `ConstantDynamic`), class literals and try/catch types, and the loader keeps the
   code attribute (`SKIP_CODE` dropped). A plugin whose signature is clean can no
   longer reach `java.io`, `java.net` or threads from inside `calculate()` — the
   sub-millisecond, no-side-effects containment the allowlist declares is now
   enforced. `TypeConversionUtils` and `KeyNormalizationUtils` are formally
   allowlisted; nested classes are analyzed as part of the plugin. Proven through the
   real loader by `SimplePluginGateTest`, with the ~50 built-ins as the regression net.

### Changed

1. The Methodology guide is synthesized around Intent-Driven Development — IDD leads
   (the three developer steps and the grammar-composition recursion from the story
   deck), followed by the knowledge-graph path, the composable design principles and
   the event-driven core. The flow-schema-reference plugin-allowlist note now states
   the enforced behavior.

2. Documentation site polish: two-column home page with default-size hero buttons and
   a relaxed layered-ascent table; story-deck slide 7 states its essence in plain
   language ("Change what AI generates: artifacts a human can read."); the Orientation
   nav label simplified to "White Paper".

---
## Version 4.12.6, 9/10/2026

### Added

1. `f:camelCase` and `f:snakeCase` key-normalization simple plugins: legacy systems —
   often XML-to-JSON transformations — deliver the same logical key as `MyExampleKey`,
   `My_Example_key`, or `my_example_Key`. The plugins segmentize each key (underscore,
   hyphen and dot separators; case transitions with the acronym rule — `myXMLKey`
   becomes `myXmlKey` / `my_xml_key`) and re-case recursively through nested maps and
   lists; values are never touched, and normalization is idempotent. Beyond legacy
   cleanup they do impedance matching between key conventions (e.g. a camelCase request
   payload transformed to snake_case for a downstream system). Lock-step with the Rust
   engine — identical algorithm, error messages, and shared flow fixture.

2. Stepwise traversal logging for deployed graph execution (field request): the
   production `graph.executor` emits the same trail the Playground dry-run narrates —
   `Walk to {node}`, `Executed {node} with skill {skill} in {time} ms`,
   `Graph traversal completed in {time} ms`, `Graph traversal aborted: {reason}` — as
   INFO structured records (`{id, text, graph}`, where `id` is the run's trace id,
   falling back to the flow instance id) so OpenTelemetry dashboards can join app logs
   with exported spans, and log-analytics platforms index the keys directly in the
   json/compact formats. Gated by `graph.traversal.log` (default `true`;
   `-Dgraph.traversal.log=false` to reduce log volume). The executor runs zero-traced,
   so the app-log-context block never accompanies these lines — the record's `id` key
   is the correlation surface. Lock-step with the Rust engine.

3. MiniGraph Playground UX modernization (community contribution, PR #341, refined
   through maintainer-guided rounds): the Help panel, minimap, and graph run controls
   forward-ported to the modernized webapp — node create/edit and mock graph input as
   in-place left-slot panels (no modals) with per-mode default widths, the minimap as a
   draggable floating island with a `Ctrl+M` toggle, JSON-Path simplified to a
   payload-only tool, and frontend-only undo via compensating commands.

### Fixed

1. The temp graph-model endpoint (`GET /api/graph/model/{graph_id}/{sequence}`)
   answered 400 for a nonexistent or housekeeping-expired draft — a missing resource
   now answers **404** as if it is not there, matching the deployed-graph
   "compiled or 404" precedent. The `{sequence}` path parameter is documented as what
   it is: an artificial cache-buster minted per describe/export reply, deliberately not
   part of the resource identity.

2. Playground webapp build: the vendor-router chunk had silently vanished from the
   bundle chunking after the react-router v8 package consolidation — the matcher is
   fixed and the chunk restored; nanoid is bumped past a high-severity npm audit
   finding (dev tooling and bundle hygiene, no runtime behavior change).

### Changed

1. The Playground UI reads the **live session graph** (`GET /api/graph/session/{id}`)
   as its single graph source — initial load, navigation restore, and mutation
   auto-refresh fetch it directly, with no `describe graph` round-trip and no temp-file
   link for the view. `describe graph` / `export graph` stay human-operator (and
   companion-agent) console commands with their snapshot + link unchanged; clicking a
   console link row brings the current graph forward. The packaged webapp bundle
   carries the change.

---
## Version 4.12.5, 9/9/2026

### Fixed

1. `Utility.str2date` parsed two legitimate `java.time` string shapes to the epoch,
   silently corrupting timestamps. A minute-boundary value (second and nanosecond both
   zero) serializes without the `":ss"` component — `OffsetDateTime.toString()` emits
   `"2026-09-09T01:26+08:00"` — and the ISO branch rejected it, returning
   `new Date(0)`; this also surfaced as a rare flaky `EventEnvelope` round-trip test in
   CI. A second, older hole: the no-fractional path never stripped the colon from a
   `"+HH:MM"` zone offset, so any second-precision non-UTC ISO string (nanosecond zero —
   the other shape `java.time` emits) also parsed to the epoch. The parser now inserts
   the missing seconds component and strips the zone colon on both paths. Contributed
   from the field.

2. The `f:concat` and `f:text` simple plugins threw NPE on a null operand — the text
   conversion is a pattern switch, which is null-hostile without an explicit
   `case null` — where the pre-plugin built-ins appended `"null"`. A null operand now
   renders as `"null"` text (`String.valueOf` semantics, matching the Rust engine's
   existing behavior), and the binary conversion relaxes null to an empty byte array.
   Contributed from the field.

### Changed

1. Registering a route pool prints **one INFO line per pool lifecycle** — "Route pool
   {prefix} with {n} instances started as {kernel|virtual} thread" and "Route pool
   {prefix} stopped" — instead of one line per member (500 lines for the SSE reply-lane
   pool); per-member start/stop lines demote to DEBUG. A pool now requires at least 2
   lanes, and direct updates to a member are tolerated silently (the per-touch warnings
   are removed). Lock-step with the Rust engine.

2. MiniGraph Playground graph view tuning (community contribution, PR #339): a freshly
   loaded graph fills more of the panel (fit padding 0.25 → 0.1 at every fit path), the
   zoom ceiling rises from 2.5 to 4 so dense property lists are readable, and the
   zoom/pinch behaviors are pinned explicitly so a library upgrade cannot change them
   silently. The packaged webapp bundle is rebuilt with the change.

3. Playground webapp dev-dependency refresh (Dependabot): js-yaml 4.3.2,
   vitest/@vitest/mocker 4.1.11 — test tooling only, not part of the shipped bundle.

---
## Version 4.12.4, 9/8/2026

### Added

1. The `eq` and `ne` simple plugins accept **optional `ignoreCase` / `ignoreType`
   modifiers** in argument positions 3 and 4: `text(ignoreCase)` compares two strings
   case-insensitively; `text(ignoreType)` compares the text forms of the two values,
   allowing the relaxed comparison of numbers and booleans — `"123" == 123`,
   `"123.456" == 123.456` and `"true" == true`; both together compare the text forms
   case-insensitively. This removes the need for `:text` cast workarounds when
   serialization type drift makes strict cross-type equality brittle. Lock-step with
   the Rust engine, including error messages.

2. **MiniGraph Playground UI overhaul (part 1 — editing).** A console hide/restore
   toggle; an overlap-free, content-sized graph layout with measured relayout (nodes
   never overlap regardless of content); thumbnail/expanded node detail modes with a
   view-control toggle; and an in-place "magnified node" editor for both **Edit Node
   and Create Node** — a side panel that renders like a node with sorted keys,
   `[]` array-append signatures and drag-to-reorder — replacing the old pop-up
   dialogs. The Playground now has zero modal dialogs.

3. **MiniGraph Playground UI overhaul (part 2 — connections).** Neo4j-style connection
   authoring: the node body moves the node while a halo ring around it starts a
   connection drag (with a context-menu "Connect to…" click-to-connect alternative),
   ending in a relation popover anchored at the drop point with one-click relation
   chips. Connections are selectable and deletable — Delete/Backspace removes selected
   edges, and a right-click edge menu offers **per-relation deletion**
   (`Delete 'fetch'` / `Delete 'test'` / `Delete all (n)`), planned as
   direction-correct compounds so removing one direction never disturbs the reverse
   connection. Every UI edit is undoable — Ctrl/Cmd+Z and per-toast Undo buttons replay
   compensating console commands, keeping the backend a lightweight command executor.
   The graph auto-fits when panel toggles reshape its pane.

4. **Claims-fixture gate (ADR-0023).** `docs/guides/claims-registry.json` registers
   high-value documentation behavior claims; each claim names the engine test that pins
   it, the `Claim*Test` pins run in the normal build, and the doc-canon check verifies
   the normative sentence still appears on its page and the pin still exists. Born from
   the AI-grammar coverage study's finding that doc drift lives in ungated prose.
   Engine-neutral format shared with the Rust repo.

### Changed

1. **`eq` and `ne` compare exactly two values**, consistent with `gt`/`lt`. The
   previous open-ended chained form (three or more plain values, all equal to the
   first) is removed — a 3rd/4th argument must now be a modifier. Breaking only for
   flows that used the chained form; none exist in the repository, and the two-value
   form is unchanged.

2. Dependency updates for the field security gate (merged 2026-09-04, deliberately
   riding main until this regular release): vertx-core 5.1.6 and Jackson 2 BOM 2.22.2
   clear the reported CVEs; proactive Jackson 3 BOM 3.2.2 and Tomcat 11.0.25 pins stay
   ahead of the next scan wave.

3. Documentation: the white paper and deck are finalized as **the Mercury Story**
   (`docs/mercury-story.md` + `docs/mercury-story.html`, retitled Intent-Driven
   Development with agent-memory attribution and a cross-engine benchmark study); the
   Event Script syntax guide presents the simple-plugin catalog as a single 3-column
   table matching the Rust documentation site; and the flow-schema reference gains the
   previously missing `f:ne` row.

---
## Version 4.12.3, 9/4/2026

### Added

1. Per-client opt-out for both Kafka libraries: `kafka.producer.enabled` /
   `kafka.consumer.enabled` (minimalist-kafka) and `secondary.kafka.producer.enabled` /
   `secondary.kafka.consumer.enabled` (twin-kafka), all defaulting to `true`. The
   producer was previously built unconditionally at startup, so the one-way leg of a
   bridge failed to deploy where the managed cluster issues credentials per client and
   had none for the unused one. Each cluster reads only its own keys and names its own
   key in any resulting error. Three deliberate behaviors: `simple.kafka.notification`
   stays registered when the producer is off and fails naming the setting (rather than
   a "route not found"); a binding that declares `dlq-topic` while its cluster's
   producer is off **fails startup**, since dead letters ride that producer and would
   otherwise be dropped with a DATA LOSS log; and `kafka.health` builds its Metadata
   probe from the producer template when the consumer is off, so both legs of a one-way
   bridge stay health-checkable. Disabling both clients is allowed and logs a startup
   WARN. The flag is a veto, not a trigger — the default starts nothing that is not
   otherwise configured, and only the literal `false` disables. Java-only: the Rust port
   carries no Kafka module.

2. **The Mercury Story** — a white paper (`docs/ai-grammar-methodology.md`) and a
   presentation deck (`docs/presentations/ai-grammar-story.html`, self-contained HTML
   served by the docs site), featured front and center on the documentation home page.
   The story of the framework — origin, the three-layer ascent, governed nondeterminism —
   and the **AI grammar methodology**: documentation engineered as a machine-consumable,
   CI-verified, token-budgeted contract, including the three-step developer journey where
   building blocks built on Mercury compile AI grammars of their own. Grounded in 19
   verified industry and academic references.

3. `llms.txt` is now **complete and CI-enforced**: every guide page and DSL catalog is
   listed (nine were missing, including the whole REST automation spec kit — grammar,
   AI agent guide, and `rest-automation.json` — leaving `rest.yaml` authoring
   undiscoverable to AI agents), and `check-doc-canon.py` gains a coverage check so a
   new guide cannot ship unlisted.

### Fixed

1. [Kafka] Schema Registry credentials now reach the serdes, so client-side field level
   encryption works against an authenticated registry. `SchemaCodec` passed its serdes a
   config map built only from `schema.registry.serde.*`, which is empty for almost every
   application. Confluent's serdes do not only use the `SchemaRegistryClient` they are
   given: the CSFLE rule executor (`EncryptionExecutor.configure`) builds its **own**
   `DekRegistryClient` from that map alone, so every DEK lookup went out unauthenticated
   and any encrypted field failed with `Unauthorized; error code: 401` — even though the
   codec's own client was fully authenticated against the same registry with the same
   identity. The serdes now inherit the registry client template and apply their own
   `schema.registry.serde.*` entries on top, so a serde-only setting (a KMS driver
   credential, a serde-specific identity) still wins. Duplicating `bearer.auth.*` under
   `schema.registry.serde.*` was not a usable workaround: those keys live in
   `application.properties`, whose `${...}` references `AppConfigReader` resolves — and
   destructively rewrites — at construction, before any `@MainApplication` credential
   bootstrap has published its system properties. Contributed from the field.

2. The Playground `export graph` overwrite guard no longer rejects a graph whose root
   node has no `name` property (it compared "null" against the target filename). The
   root name is validated only when declared - a declared, mismatching name still
   rejects the overwrite; a missing or blank name is accepted and the export assigns
   the target id as the root name, exactly like the no-root path. Found by the
   ai-enabled-repo-demo rehearsal loop: the first export of an unnamed draft worked,
   re-exporting the same draft failed. Lock-step with the Rust engine.

---
## Version 4.12.2, 9/2/2026

The AI-grammar feedback round: a field AI agent's three-layer build (Event Script,
Playground, companion driving) filed findings that drove most of this release - the
companion endpoint retirement, the `graph.js` deprecation, the Playground export fix,
and the documentation updates below. The `json` simple plugin closes a separate,
unrelated field-feedback gap.

### Added

1. New `json` simple plugin for Event Script and graph data mapping —
   `f:json(text([])) -> my_empty_list` parses JSON text (a constant or a model variable)
   into a live map or list in one statement:
   `f:json(text({"hello": [1, 2, {"nested": "demo"}]})) -> my_nested_dataset`. Closes
   the field feedback gap where creating a simple dataset (e.g. an empty list) required
   a composable function. Whole numbers parse as long, decimals as double; malformed
   JSON aborts the task as a 400-class user error ("Unable to parse JSON: (reason)").

### Removed

1. Two unused `TypeConversionUtils` methods (`isBoolean`, `deepCopy(List)`) — internal
   plugin-support utilities with no remaining callers.

### Breaking

1. The fire-and-forget AI companion endpoint `POST /api/companion/{id}` is RETIRED
   (ADR-0021) - the bare URL now answers 404. Use the synchronous
   `POST /api/companion/{id}/sync` (ADR-0008), unchanged, which returns the command
   outcome in-band and tees output to the session console. Driven by a field AI-agent
   exercise: the async form hid errors and forced sleep-padded drivers.

### Deprecated

1. The `graph.js` skill (ADR-0022) - kept for backward compatibility only; new graphs
   and AI agents must use `graph.math` for decisions plus `graph.task` for anything the
   safe dialect cannot express. Runtime script evaluation fails enterprise security
   review, and a silent equality defect with quoted string literals was reported from
   the field.

### Fixed

1. The Playground `export graph` command now reports an in-band ERROR when the file
   write fails (the write result was previously unchecked); its idempotent-write
   behavior (identical content skips the physical write, preserving the mtime) is now
   documented.

### Documentation

1. From the AI-grammar feedback round above: the companion guide now documents /sync
   as the only endpoint; "restart ends the session - export first" and "404 means the
   session is gone" warnings; inspect's leaf-vs-subtree behavior; array element and
   append mapping syntax (`hello[0]`, `hello[]`) in the flow schema reference; graph.js
   deprecation banners; example gotcha notes (snake.case.serialization, example
   groupIds).
2. The recommended JDK/JRE is documented as Java 25 (the current LTS release; fully
   supports the Java 21 virtual-thread technology). The build's Java 21 target is
   documented as deliberate - wider compatibility.

---
## Version 4.12.1, 9/1/2026

The lock-step companion to the first public-registry releases (the Rust engine's
crates.io debut and the python/node wrappers' PyPI/npm debuts all carry 4.12.1):
the route pool platform API, the agent-orchestration E0 demos, and the streaming
reply-lane rotation.

### Added

1. Route pool registration API `registerRoutePool` / `releaseRoutePool` - a set of
   private singleton routes `{prefix}.{n}` (strict FIFO lanes sharing one stateless
   function) with registry-level identity, symmetric release, reload semantics and
   range-checked integrity warnings for individual member updates. The HTTP edge's
   SSE reply-lane pool now registers through it (ADR-0020; lock-step with the Rust
   engine).
2. `support-triage` demo graph in examples/minigraph-playground - the bounded-agency
   AI-node pattern (agent-orchestration experiment E0): the LLM node is `llm.chat`, a
   python wrapper-side function reached through declarative Event-over-HTTP; the graph
   classifies a user request with a schema-constrained verdict and routes among
   enumerated branches. Zero engine change - the engine stays LLM-free.
3. `POST /api/llm/stream` demo endpoint in examples/minigraph-playground - the AI-token
   streaming composition (E0 follow-up): a relay function forwards its reply lane into
   the event-over-http mapped `llm.stream` AI node (python demo app pulling the
   provider's REAL token stream), and the token batches re-render progressively out the
   engine's HTTP edge as SSE. Live-proven with Gemini: 25+ timestamped token batches
   over a ~2s generation, one distributed trace across both processes. Zero engine
   change.
4. Placeholder manifests for the retired Spring Boot 3 modules (system/rest-spring-3,
   examples/rest-spring-3-example) - parentless, dependency-free poms outside the
   reactor so the dependency scanner's per-manifest projects re-test to an empty
   graph instead of freezing on the retired lane's last dependency tree; relocation
   metadata points local source builds at the rest-spring-4 equivalents.

### Changed

1. `registerStream` is now private-only and `registerPrivateStream` is removed - a
   stream function's use case is always a private route (it is the ObjectStreamIO
   publishing mechanism). Minor breaking for any application that registered a
   public stream function.
2. The unused constant `AsyncHttpClient.ASYNC_HTTP_RESPONSE_STREAM_PREFIX` is
   removed; `ASYNC_HTTP_RESPONSE_STREAM_POOL` (the un-dotted pool base) replaces it.
   Lane route names on the wire and in telemetry are unchanged.
3. Streaming reply-lane checkout now rotates through the pool (FIFO round-robin)
   instead of re-picking the most recently released lane (LIFO): the first stream
   takes `async.http.response.stream.0`, the next `.1`, and so on, with a released
   lane rejoining at the tail - predictable lane selection in telemetry and maximal
   rest before a lane is reused (lock-step with the Rust engine).

---
## Version 4.12.0, 8/30/2026

The progressive-rendering milestone: token/event streaming end to end - HTTP edge,
HTTP client, and Event-over-HTTP peers - with full OpenTelemetry lineage and
business-correlation continuity across all four runtimes (Java, Rust, Python,
Node.js language packs at the same version). Useful on its own, and the
foundation for the AI SDLC (agent, MCP and tool adapters as wrapper-side
functions with complete observability).

### Added

1. **HTTP response streaming** - a function can stream an HTTP response progressively
   (token segments, progress events) by sending a sequence of events to the caller's
   reply route until an end-of-transmission signal, using the reserved envelope header
   `x-event-stream: data | eof | exception` (internal protocol - the wire carries only
   standard HTTP). Server-Sent Events framing for `text/event-stream` (typed events via
   `x-event-name`, terminal `done` event with trailing metadata, in-band `error` events,
   configurable keep-alive pings via `event.stream.keep.alive`); chunked transfer with
   JSON Lines for other content types. Declare a streaming endpoint with `stream: true`
   in rest.yaml - the request checks out a dedicated ordered reply lane
   (`async.http.response.stream.{n}`) from a pool of 500 for its lifetime: per-request
   strict FIFO with cross-request concurrency, and HTTP-503 back-pressure when the pool
   is exhausted. New
   `EventStreamWriter` producer helper; idle timeouts fail streams in-band; client
   disconnects drop late segments as no-ops; a 1 MB drain-aware buffer guards against
   slow clients. A runnable demo ships in examples/lambda-example (`GET /api/hello/sse`
   plus the `scripts/sse-client.mjs` progressive-rendering client). See the
   HTTP Response Streaming guide (ADR-0018).

2. **Progressive SSE consumption in the HTTP client** - `async.http.request` can
   consume a `text/event-stream` response progressively (an LLM provider's token
   stream, another engine's streaming endpoint, any SSE API), relaying one
   `x-event-stream: data` envelope per upstream event to the caller's reply route,
   then `eof` - the same streaming protocol the HTTP edge consumes, which makes an
   SSE-to-SSE relay a pure configuration exercise. Activation is explicit: the
   request must declare `Accept: text/event-stream`, the response must be SSE, and
   the request must carry a reply route; anything else keeps the buffered single-shot
   behavior. For streams, the request timeout acts as the idle allowance between
   reads (keep-alive comments reset it); idle expiry and mid-stream disconnects fail
   the stream in-band. (ADR-0019)

3. **Event-over-HTTP peer streaming (envelope mode)** - a remote streaming function
   reached through `/api/event` can stream its segments back to the caller's reply
   route on the same HTTP call. The caller opts in per event: a send with a
   `reply_to` and the `accept: text/event-stream` event header; the `x-ttl` event
   header (ms, default 60s) is the idle allowance between stream events on both
   hops. On the wire, the peer answers with SSE in a hybrid dialect - control
   signals (the head, the eof/exception terminals, and any segment that cannot
   round-trip as plain text) ride base64-encoded serialized envelopes under the
   reserved SSE event name `envelope`, while text segments ride raw frames - so
   segment types and terminal metadata survive the hop exactly, and token relays
   stay near-zero overhead. Compatibility is explicit: a non-streaming target
   answers byte-identical to the classic callback reply; a streaming function
   invoked without the opt-in (RPC, or no accept header) receives
   `406 Streaming function requires a caller that accepts text/event-stream`;
   server-side lane exhaustion answers the same 503 back-pressure as a local
   streaming endpoint (plain RPC traffic never consumes a lane). The consuming
   client guards the dialect (a missing envelope head or a transport end without a
   terminal fail in-band). See the HTTP Response Streaming guide. (ADR-0019)

4. **Engine-to-wrapper streaming demo and interop test report.** The lambda-example
   gains `GET /api/hello/remote` (`hello.remote.relay`): a streaming endpoint whose
   function forwards its caller's reply lane into an event-over-http mapped remote
   streaming function (the Python/Node.js demo apps' `hello.tokens`), rendering a
   remote peer's tokens progressively out this application's HTTP edge with zero
   imperative streaming code. `hello.sse` is now public, so wrapper clients can
   consume it over `/api/event`. A permanent interop test report
   (`docs/test-reports/progressive-rendering-interop.md`, packaged with the AI
   contract provider) records the live ten-combination cross-runtime matrix, the
   OpenTelemetry span-lineage and business-correlation-id verification, and a
   captured end-to-end telemetry + application-log-context example.

### Changed

1. The `/info/routes` actuator endpoint renders pool-style route families compactly:
   routes differing only by a trailing numeric suffix, with uniform instances and
   contiguous numbering, collapse into one display entry (e.g. the 500 streaming reply
   lanes appear as `"async.http.response.stream.0 - 499": 1`). Display-only - the
   routing table is unchanged.

---
## Version 4.11.12, 8/27/2026

### Removed

1. **BREAKING**: The Spring Boot 3 integration lane is retired — `system/rest-spring-3`
   and `examples/rest-spring-3-example` are removed. The Spring community no longer
   issues security patches for Spring Boot 3, and dependency security scanning in
   deployment pipelines now rejects Spring Boot 3 and requires Spring Framework 7+,
   blocking deployment while the lane is present. Migrate to `rest-spring-4`: the
   integration surface is the same (RestServer bootstrap, `spring.boot.main` override,
   `@PreLoad` autowiring, configuration keys), so the change is a dependency swap plus
   your application's own Spring Boot 3 → 4 upgrade. See the Spring Boot Integration
   guide (ADR-0017).

### Added

1. Polyglot Functions documentation chapter (`guides/polyglot-functions.md`) - writing
   composable functions in Python and Node.js with the official Event-over-HTTP wrappers
   (docs: accenture.github.io/mercury-python and accenture.github.io/mercury-nodejs),
   with the zero-code demo extended to the wrapper demo apps. ADR-0016 (Proposed) records
   the peers-not-subprocesses design; the interop test report gains the polyglot wrapper
   round (2026-08-22 acceptance drives); the home page now links the wrapper family.

### Changed

1. Netty upgraded from 4.2.16.Final to 4.2.17.Final across all modules (field security
   scan remediation).
2. Spring Boot upgraded from 4.1.0 to 4.1.1 (`spring-boot-starter-parent` across the
   Boot-4 lane; brings Spring Framework 7.0.9, Micrometer 1.17.1, Jackson 3.1.5 — the
   rest-spring-3 lane stays on its own Boot 3.5.x parent; explicit netty 4.2.17.Final
   override unaffected).
3. Project Reactor BOM upgraded from 2025.0.6 to 2025.0.7 across all declaring modules
   (reactor-core 3.8.7, reactor-netty 1.3.7 — both Spring lanes included).

### Fixed

1. Fourth field Sonar round: the offline skill export in `system/ai-contract-provider`
   rethrows with context (target path and cause) instead of log-and-rethrow
   (java:S2139); single-invocation `assertThrows` lambda and unused-import cleanups in
   tests (java:S5778, java:S1128).

---
## Version 4.11.11, 8/23/2026

### Added

1. `graph.task` accepts a task route declared as a declarative Event-over-HTTP target
   (`yaml.event.over.http`) - a knowledge graph can invoke remote engine instances and
   polyglot (python/node.js) function hosts as graph tasks. New
   `PostOffice.getEventHttpTarget(route)` API exposes the declarative map lookup.

---
## Version 4.11.10, 8/21/2026

### Added

1. **`system/ai-contract-provider` — a standalone composable app serving Mercury's
   version-matched operational contract for AI discovery.** Read-only REST endpoints on
   port 8999 (`/api/discovery`, `/api/contracts`, `/api/contracts/{id}`, `/api/skill`,
   `/api/references?path=...`, `/api/manifest`), each wired `rest.yaml` →
   `http.flow.adapter` → Event Script flow → function — the app is itself a reference
   implementation of the composable pattern. `--export <directory>` writes the offline
   `mercury-platform` Agent Skill (SKILL.md, the linked guide closure, the installed
   contract inventory, per-file SHA-256 manifest written last as the completion marker);
   two exports of the same build are byte-identical, and the exporter never overwrites an
   existing snapshot. The served `mercury_version` comes from the platform-core
   dependency itself (no release-time constant), contract behavior anchors are resolved
   with `Class.forName` in tests so the catalog cannot drift from the code, and a
   packaged-inventory test pins `files.list` to the real `docs/guides` tree. No framework
   module changes: the app depends on the runtime, never the reverse. (ADR-0015 proposed)

2. **Event Script `f:setConfig` plugin — set or override a configuration parameter at
   run-time.** The new built-in simple plugin stores a key-value pair as a system property,
   which takes precedence over the base configuration on every subsequent read. Typical use:
   a start-up flow hydrates secrets from a cloud secret manager before dependent components
   consume them. The key must be a non-empty string; the value can be any object and is
   converted to text. Invalid input returns false without side effect.

### Fixed

1. **The OpenTelemetry forwarder no longer drops a span when a pooled connection dies
   mid-export.** The OTLP exporter's default retry covers only a whitelist of transport errors
   (connect/socket timeouts, unknown host, `SocketException`); a keep-alive connection that the
   collector closed at the moment of reuse surfaces as a plain
   `IOException: unexpected end of stream`, which failed on the first attempt and silently
   dropped the span (observed as an occasional CI failure of the flow-summary assertion — and
   the same drop loses production spans in the field). The exporter now retries **every**
   `IOException` under the SDK's default bounded backoff (5 attempts, 1s→5s); HTTP status
   handling is unchanged (retry on 429/502/503/504 only). Telemetry delivery is at-least-once
   by design: a rare duplicate span is tolerated by every backend, a dropped span is data loss.
   The export-failure warning now includes the cause, so any future drop is self-diagnosing.
   Pinned by a raw-socket test that kills the first connection after reading the request —
   the fixed exporter recovers on the second connection; without the widened retry policy the
   span is provably lost.

2. **The OpenTelemetry forwarder no longer drops a span when the export executor rejects the
   call.** The very first CI run carrying the new cause-bearing warning exposed a second failure
   class: `InterruptedIOException: executor rejected` — the sender's managed dispatcher runs a
   zero-queue thread pool (`core=0`, `SynchronousQueue`) whose `execute()` rejects during
   transient full-occupancy races, and a rejected call never reaches the retry interceptor, so
   no retry policy can save it (retrying calls sleeping through backoff also widen that race
   window). The exporter now runs on its own small fixed pool with an **unbounded queue** —
   saturation means "later", never "lost" — and the pool's lifecycle is tied to the exporter so
   a closed exporter leaks no threads. Pinned by a saturation-burst test (a burst far wider than
   the pool queues and delivers every span) and a thread-lifecycle test (provably no export
   threads without the owned pool, none leaked after close).

3. **Documentation taught a broken rest.yaml flow binding.** Two guides showed a flow-backed
   endpoint bound with `flow:` alone (one even advised using `flow:` *instead of* `service:`),
   but the REST automation engine skips any entry without `service:` as invalid — a flow
   binding requires **both** `service: 'http.flow.adapter'` and `flow: '<flow-id>'`. The guides
   are corrected, and the worked example is now a single canonical fixture
   (`guide-fixtures/rest-bindings.yaml`) embedded into the documentation by mkdocs **and**
   loaded through the production `RoutingEntry` parser in a platform-core test, so the
   documented example can no longer drift from what the router accepts.

---
## Version 4.11.9, 8/11/2026

### Changed

1. **A dry-run graph whose root node has no `name` is scoped as `untitled` instead of being
   rejected.** v4.11.8 required a suspend/resume model to carry a root `name` before the playground
   would instantiate it, because the fallback identity was a per-instantiation handle that no later
   run could read. What the state store actually needs is an identity that is *stable across
   instantiations*, not one derived from the model name — so an unnamed draft now falls back to the
   stable constant `untitled` and simply works: it suspends and resumes like any named model,
   sharing the `graph:untitled:{cid}` scope. Naming the root node (which the export path does
   automatically, keeping it in sync with the graph's file/deployment id) still gives a draft its
   own scope and remains the recommendation for anything you intend to deploy.

---
## Version 4.11.8, 8/10/2026

### Fixed

1. **Dry-run suspend/resume: a suspended workflow now resumes across `instantiate graph`
   commands.** The graph-scoped store contract introduced in v4.11.6 keys records by
   `graph:{graph_id}:{cid}`, but the playground dry-run lane stamped each instantiation with an
   ephemeral `playground-{uuid}` handle — so a suspension was persisted under a key no later
   instantiation could ever read, and every resume silently restarted fresh (surfaced by a
   tutorial-14 regression drive: the manager-approval step rejected with "Transaction not
   found"). The dry-run instance now carries the model's stable identity — the root node's
   `name` property, which the export path keeps in sync with the graph's file/deployment id —
   matching the production executor's scope, so a dry-run suspension is resumable in a later
   instantiation. A suspend/resume model whose root has no name is REJECTED at instantiation
   with a teaching message (a silent ephemeral fallback would break the resume mechanism
   invisibly); a nameless draft without suspension keeps a unique playground handle. The
   production executor lane (`POST /api/graph/{graph-id}`) was never affected.

---
## Version 4.11.7, 8/10/2026

### Added

1. **`group.protocol=auto`: the Kafka flow adapter can adopt the KIP-848 consumer rebalance
   protocol automatically.** Kafka's classic rebalance protocol is client-driven with a group-wide
   synchronization barrier — an infrastructure interruption makes every member of a consumer group
   stop, rejoin, and re-sync, and a flapping member repeats that storm (reported from the field as
   high CPU during unscheduled rebalances). The KIP-848 protocol (GA since Apache Kafka 4.0) is
   broker-driven and fully incremental: only the interrupted member's partitions move. Setting
   `group.protocol=auto` in `kafka-consumer.properties` now probes the cluster's finalized
   `group.version` feature flag once at startup — via the `ApiVersions` handshake, which brokers
   answer pre-authentication and never ACL-gate, so no grant is needed beyond the connection
   credentials already in the template — and resolves to `consumer` when the cluster supports the
   new protocol, `classic` otherwise (older brokers, probe failures, and Kafka-compatible endpoints
   that do not report features all resolve to `classic`, the safe default). If the template also
   sets client tuning that the consumer protocol forbids (`session.timeout.ms`,
   `heartbeat.interval.ms`, `partition.assignment.strategy`), `auto` keeps `classic` and warns
   instead of failing. One probe per cluster (twin-kafka's secondary cluster resolves
   independently); the decision is stated in the startup log. Explicit `consumer`/`classic`
   template values pass through verbatim as before.

---
## Version 4.11.6, 8/10/2026

### Changed

1. **BREAKING: the suspend/resume state-store contract is scoped by graph + cid.** The
   persistence envelope gains a `graph` field (`{cid, graph, node, ttl, model, seen,
   run}`), the retrieve body becomes `{cid, graph}`, and the Redis store keys records
   `graph:{graph_id}:{cid}` (formerly `graph:state:{cid}`) — so the same business
   correlation ID suspends independently in each domain's graph and in each subgraph, and
   a resume only ever sees records written by its own graph. **Upgrade note:** records
   persisted under the old key are not visible after the upgrade — a resume behaves as a
   fresh transaction (the same observable behavior as an expired record). Let suspended
   workflows complete before upgrading, or accept the fresh start; custom store
   implementations must adopt the `graph` field (the shipped stores reject a request
   without it). (ADR-0013)

### Added

1. **Generic exception context for `exception=` handlers — one handler can serve every
   node.** When a failed node routes to its exception handler, the engine now stages
   `error.source` (the failing node's alias), `error.code`, `error.message`, and
   `error.stack` (when the failure carries one) in the state machine — the same
   `error.code/message/stack` vocabulary as Event Script's flow exception handlers, plus
   `source` — so one island-anchored handler node serves the whole graph without naming
   any failing node in its data mapping. `graph.api.fetcher`, `graph.task` (including
   `task=async.http.request`), `graph.extension` and the suspend/resume store calls all
   route through the same staging. The per-node record (`{node}.status`/`{node}.error`,
   now plus `{node}.stack`) is unchanged, so existing handlers keep working. The `error`
   namespace is inspectable in a dry-run session via `inspect error` — the node alias
   `error` has always been reserved by the graph model. The context also **reports
   recovery**: when the failing `error.source` is later retried successfully,
   `error.code` becomes 200 with the source kept and the failure details removed (the
   source match keeps parallel branches safe) — empty means nothing failed,
   `{source, code: 200}` means recovered, a full context means an outstanding failure.
   (ADR-0014)

2. **The orchestrator pattern: a parent graph delegates independently resumable subgraph
   paths.** `graph.extension` now stamps the caller's business correlation ID
   (`model.cid`) on the delegated call — both `graph://` and `flow://` targets — exactly
   as an Event Script sub-flow launch already did. A delegated subgraph that suspends
   persists its record under the shared business correlation ID scoped by its own graph
   ID, so re-invoking the parent (or the subgraph directly) with the same correlation ID
   resumes it. Documented in the workflow-suspension guide with the reference model pair
   `unit-test-orchestrator` / `unit-test-sub-suspend`. (ADR-0013)

3. **Dynamic variables now resolve in every statement command — completing the generic
   error handler.** `NEXT:` and `THEN:`/`ELSE:` jump targets, `RESET:` list entries and
   `DELAY:` values in `graph.math` / `graph.js` statements resolve `{namespace.key}`
   references at execution time, so a generic handler can retry *whichever node routed to
   it*: `RESET: {error.source}, error-handler` + `NEXT: {error.source}` (and pace with a
   computed `DELAY: {model.backoff}`). Previously only `MAPPING`/`COMPUTE` expressions and
   `IF` conditions substituted. An unresolved variable renders `null`: a `RESET:` entry is
   a safe no-op, a `DELAY:` is skipped, and a jump target fails the run loudly.
   tutorial-12's error-handler and clear-exception nodes now teach the generic idiom.

---
## Version 4.11.5, 8/9/2026

### Fixed

1. **`graph.task` input mapping now supports `model.{key}` staging targets, restoring Event
   Script parity for dynamic variables.** An `input[]` entry whose RHS starts with `model.`
   stages a variable in the graph's state machine — instead of silently landing in the request
   body under a literal `model` key — so a later entry can reference it as a dynamic variable,
   e.g. `input.body.person_id -> model.person_id` followed by
   `text(/api/mdm/profile/{model.person_id}) -> url` (the same idiom as Event Script's
   `text(Bearer {model.token}) -> headers.Authorization`). This matches the `graph.api.fetcher`
   and `graph.extension` input mappings, which already supported it. Engine-managed model
   metadata remains immutable: the CompileGraph gate and the playground pre-run check reject a
   reserved target at validation time, and the new runtime path calls the same shared guard,
   covering single-node execution of drafts.

### Changed

1. **The suspend/resume documentation now teaches two suspension patterns — the checkpoint
   node and the decision node — named after the node that pauses.** The workflow-suspension
   guide opens with the two situations the feature serves — waiting for another system (a
   long batch job that calls back on completion, fully automatic) and waiting for a person
   (an approval, missing information requested by email) — and describes each pattern in
   plain language with a small diagram: a checkpoint does its work and pauses (never
   re-executed on resume; a decision may sit in front of it when the pause is conditional),
   while a decision chooses — continue, branch, or pause — and re-decides against the new
   input on every resume. The former *edge mode* / *jump mode* names remain in the ADRs and
   are noted once as engineering aliases. tutorial-14 help, the `graph.suspend` skill help
   and the AI grammar (`minigraph-commands.json`) tell the same story; behavior is
   unchanged.

2. **tutorial-13 now invokes the platform's AsyncHttpClient (`async.http.request`) instead of a
   throwaway demo function.** The `graph.task` tutorial becomes a worked example of an HTTP
   client by configuration: the input mapping stages `model.person_id` from the request body,
   resolves it as a dynamic variable inside the `url`, uses `${rest.server.port:8080}`
   environment/config substitution in the `host` — resolved when the model is loaded (at
   deployment compile and at `instantiate graph` for a dry-run) while the authored and exported
   model keeps the placeholder — and sets the HTTP timeout explicitly with
   `text(5000) -> headers.x-ttl` (milliseconds): the graph's ttl bounds only the event call to
   the function, so the `X-TTL` request header is the sanctioned way to give the HTTP operation
   its own budget, and it propagates the deadline on the wire. The tutorial also declares
   `headers.accept` explicitly, so JSON decoding never depends on an HTTP library's implicit
   default Accept header. The `v1.hello.task` demo function
   (`HelloTask`) is removed; the tutorial help, `graph.task` skill help, skills reference, the
   AI grammar (`minigraph-commands.json`) and the "Using AsyncHttpClient by configuration" guide
   section are updated to teach the staging, substitution and X-TTL idioms.

---
## Version 4.11.4, 8/7/2026

### Changed

1. **Suspension is a destination: edge-mode checkpoints and jump-mode decisions replace the
   `suspend=true` property (ADR-0012).** A suspension point is now declared by **how a node
   reaches the reserved `suspend` node**, discriminated purely by graph shape. **Edge mode** —
   a working node with a drawn edge to `suspend` redirects there when its skill completes; the
   edge is the declaration, a continuation edge is mandatory (compiler-enforced, shape-only —
   no statement inspection), and a resumed run continues along it without re-executing the
   node: byte-for-byte the prior suspensible behavior, so **every valid earlier model deploys
   and behaves identically unmodified** (the prior gate already required the checkpoint edge).
   **Jump mode** — a `graph.math` decision returns `suspend` from its IF-THEN-ELSE and is
   **re-executed against the new request input on every resume**, so it re-decides each time:
   "keep waiting on an invalid decision" is now one jump with no auxiliary wait nodes and no
   `RESET` bookkeeping (this replaces the wait-loop mechanics described in the entry below;
   tutorial-14 is remodeled accordingly and its `await-decision` node is gone). The retired
   `suspend=true` property is accepted and **ignored** for one deprecation window with a
   compiler WARN. New compiler rules teach the grammar: a routing-skill node must not draw an
   edge to `suspend` (a decision jumps instead), and the `suspend` node cannot be an exception
   handler (`exception=suspend` rejected). A jump-only `suspend` node is anchored behind an
   island (`root → island → suspend`) to satisfy the no-orphan rule — an island's outgoing
   edges are never traversed. Also fixes a latent divergence: the documentation always said a
   plain edge into `suspend` is a suspension point, but the walker previously fanned out
   (checkpoint and continuation in parallel); the walker now honors the documented contract.
   The persisted record contract and the store put/get contract are unchanged — records
   written by earlier releases resume correctly. The workflow-suspension guide, tutorial-14
   help, `graph.suspend` skill help and the AI grammar (`minigraph-commands.json`) are
   rewritten as one story; covered by engine tests for both modes, the deprecation-compat
   shapes, the new gate rules and a jump-mode wait loop across consecutive suspensions.

2. **tutorial-14's manager approval step is now a real decision with three outcomes.** The
   purchase workflow's store manager can approve — the graph suspends for the delivery
   department as before — or **reject with a reason**: a `graph.math` decision at the manager's
   resumption point routes an explicit rejection to a terminal node that reports the reason
   together with the original order, and the workflow ends (the record was consumed on resume,
   so a later request under the same correlation ID is a fresh 404). **Anything else — a missing
   or unrecognized decision — re-suspends** through a wait node whose continuation loops back to
   the decision, so an invalid request (or a replay against a leftover record) can never end a
   long-running workflow by accident; the loop uses `RESET` to clear both loop nodes' seen marks
   on every pass, since seen marks survive suspension and a seen node never re-executes. Covered
   by embedded-Redis end-to-end tests for all three outcomes including loop stability across two
   suspensions; the tutorial help and the workflow-suspension guide walk every path. The
   decide-before-you-suspend rule, the suspensible node's capability envelope, and the wait-loop
   RESET pattern are stated everywhere an author learns the grammar — the guide's design rules,
   the tutorial help, the AI grammar (`minigraph-commands.json` and the `graph.suspend` skill
   help) — and the validator/runtime error for `suspend=true` on a routing skill now explains
   the why and the fix instead of only the restriction.

---
## Version 4.11.3, 8/6/2026

Field support roll-up: consumer robustness from a field code review, the third field
Sonar remediation round, and a partition-metadata API for application-side partition
routing. Java-only — none of the changes touch a Rust-ported surface, so the Rust
engine stays at v4.11.1.

### Added

1. **`KafkaRequestPublisher.partitions(topic)` — partition metadata for application-side
   partition routing.** Field requirement: an application deriving an explicit partition from
   an encoded record header needs the topic's partition count to validate the encoded value
   (partition ids are contiguous, so `0..size-1` is the valid range). The method exposes the
   producer's own metadata view — no AdminClient — and is reachable through the shared
   `KafkaRuntime.publisher()` singleton, complementing the content-based partitioning pattern
   (selector function → explicit `partition` header). Validating up front matters: an
   out-of-range explicit partition does not fail fast on send — the producer blocks up to
   `max.block.ms` before erroring.

### Fixed

1. **The Kafka flow adapter's consumer thread no longer dies permanently on a transient rebalance
   or commit failure.** From a field code review: the poll loop had no per-iteration guard, so a
   routine post-rebalance `CommitFailedException`/`RebalanceInProgressException` escaped the loop,
   was logged once, and the consumer closed — the binding was dead until the pod restarted. The
   loop now logs known transients (including Kafka's retriable errors) at `WARN` and continues;
   the uncommitted records redeliver after the group rejoin, preserving at-least-once delivery.
   Any other unexpected exception keeps the binding alive with an escalating pause (1s doubling
   to 30s) and an `ERROR` per occurrence — loud but alive. (A same-day polish round extracted
   the guarded iteration into `pollOnce` and moved the pause/backoff helpers to
   `Utility.sleep` with the shutdown-interrupt semantics preserved.)

2. **`max.poll.interval.ms` is derived from each binding's worst-case processing envelope.** Also
   from the field review: message processing happens on the poll thread (the flow's `ttl` is the
   deadline) but nothing aligned that with Kafka's `max.poll.interval.ms` (default 5 minutes,
   never set by the library) — a slow or slow-failing message could exceed the interval through
   the retry envelope alone, getting the consumer evicted mid-processing and (before fix 1)
   permanently killing the binding. The adapter now computes
   `(kafka.flow.max.retries + 1) × slowest reachable flow/task ttl + retries × backoff`, times
   `max.poll.records` plus headroom, and raises the interval to cover it (never below the Kafka
   default). An explicit `max.poll.interval.ms` in the consumer template is respected as-is, with
   a `WARN` when the envelope exceeds it. Documented in the Minimalist Kafka guide's new
   "Consumer liveness" section.

3. **Negative tests pin `json.fail.invalid.schema`.** The `schema.registry.serde.*` pass-through
   delivers Confluent's validation flag to both serializer and deserializer, but no test asserted
   that an invalid payload is actually rejected; now pinned on both sides (with a control proving
   the default codec stays non-validating).

4. **Field Sonar rescan findings resolved (13 issues, third field remediation round), all
   behavior-preserving.** Three methods refactored below the cognitive-complexity threshold via
   helper extraction (the graph traveler's skill-response handler, the playground feature loader,
   and platform-core's worker log-context registration — extracted synchronously on the same
   worker thread, so the thread-keyed trace/log-context semantics are unchanged); the kafka-demo
   catch-all task's duplicated literals extracted to constants; five prose comments whose
   trailing semicolons pattern-match as commented-out code reworded; and test hygiene — one
   assertThrows lambda reduced to a single invocation, a `record` variable renamed off the
   restricted identifier, a fixed ttl-expiry sleep replaced by a deterministic expiry rewrite on
   the stored record, and a 27-assertion companion test split into two focused tests.

5. **The kafka-demo publish helpers work correctly under piped input.** `publish-inbound.js`
   could drop a piped message (its async line handler raced the close handler's producer
   disconnect on EOF); it now chains sends on an inflight promise awaited at close, the same
   pattern `publish-orders.js` already used. Both publishers show the readline prompt only when
   stdin is a TTY, so piped output stays clean for scripted regression runs.

---
## Version 4.11.2, 8/3/2026

Security patch for field deployment quality gates. Java-only — the Maven dependency
surface has no Rust counterpart, so the Rust engine stays at v4.11.1.

### Security

1. **The unused lz4 codec library is excluded again — the old exclusion had silently
   expired.** Field Snyk scans reject deployments over CVE-2026-59949 (NULL pointer
   dereference, CWE-125; Snyk CVSS 8.3 High) in `at.yawk.lz4:lz4-java` 1.10.x, which
   `kafka-clients` pulls transitively with no upstream remediation path. This project has
   always excluded the lz4 codec — no framework module enables Kafka compression; codecs
   load lazily and the producer default is `none` — but the exclusion was pinned to the
   library's former coordinate `org.lz4:lz4-java` and became a silent no-op when Apache
   Kafka moved to the maintained `at.yawk.lz4` fork. All six declaration sites
   (kafka-connector, minimalist-kafka's client and embedded test broker, twin-kafka,
   sync-over-async, kafka-standalone) now exclude the current coordinate, so no module's
   resolved dependency tree carries lz4-java. An application that deliberately enables
   `compression.type=lz4` must declare `at.yawk.lz4:lz4-java` itself — the same contract
   as before the fork switch.

### Changed

1. **`kafka.version` 4.2.0 → 4.3.1 across the reactor.** Executes the previously deferred
   client upgrade and lands on Confluent Platform 8.3.x's own tested pairing (Apache
   Kafka 4.3.x). The embedded KRaft broker used by kafka-standalone and the integration
   tests moves in lock-step — kafka-standalone's `kafka_2.13` now references
   `${kafka.version}` instead of a hardcoded literal — and kotlin-example's inert
   `kafka.version` property was aligned. Validated by the full reactor build and test
   suite against the 4.3.1 client and broker.

---
## Version 4.11.1, 8/1/2026

### Fixed

1. **The `delay` task parameter now defers a sub-flow launch (previously a silent no-op).**
   `delay` was accepted with full validation on a `flow://` task but discarded at dispatch —
   the sub-flow always launched immediately. It now defers the launch exactly as it defers a
   function task; the child's TTL timer starts on delivery. Because the delay consumes the
   parent's budget before the child starts, the engine warns when `delay + ttl` is not less
   than the effective flow TTL (the sub-flow timeout may no longer be catchable). Combined
   with the new task-level `ttl` override, a retry loop gains spacing between attempts.
   *Migration note: a flow that carried a (hitherto ignored) `delay` on a sub-flow task will
   now actually delay.*

2. **`graph.api.fetcher` aligns the HTTP wire timeout with its graph-side deadline.** The
   fetcher never stamped `x-ttl` on its outbound requests, so the HTTP client ran with the
   wire-level read timeout disabled: when the effective deadline (node `ttl`, else
   `model.ttl`) expired, the graph moved on with a 408 but a hung upstream held its socket
   indefinitely — visible under short-deadline retry loops, which could stack abandoned
   connections. The fetcher now sets the request timeout from the effective deadline, so the
   socket self-cancels with the client's one-second grace after the RPC wait gives up. Note
   that the timeout travels as the `x-ttl` request header: when the target is another Mercury
   application, its HTTP ingress honors an inbound `x-ttl` over the endpoint's configured
   timeout, so the caller's deadline propagates to the callee's flow — end-to-end deadline
   propagation on mercury-to-mercury calls.

3. **The synchronous companion endpoint classifies a drain timeout as a failure.** When a
   `run` produced no terminal line within the safety window, the endpoint returned
   `ok: true` with silently truncated output — a hang read as success. It now returns
   `ok: false` with an explicit "Output truncated" error. (With the new dry-run watcher
   below, a traversal always produces a terminal line, so this net is now truly last-resort.)

4. **Graph state store works on Redis servers older than 6.2 (field report).** The
   suspend/resume Redis store consumed records with `GETDEL`, a Redis 6.2+ command —
   unavailable on older managed enterprise servers and on the community Windows binary
   (5.0.14) bundled by `redis-standalone`, where a resume failed with
   `ERR unknown command GETDEL`. The consume strategy is now **version-aware**: the store
   reads the server version from `INFO server` once per connection (stated in the startup
   log) and uses native `GETDEL` on 6.2+ or an equally atomic `MULTI/EXEC` `GET`+`DEL`
   transaction on older servers — the at-most-once resume guarantee holds on both paths,
   and an undetectable version selects the transactional fallback, which works everywhere.

### Added

1. **Second-level routing for the Kafka Flow Adapter.** A binding may replace its single
   `flow` with a `flows` rule list that inspects a key-value of each inbound record and picks
   the target per message — the common Kafka pattern of one topic carrying mixed event types.
   Rules are `<selector>(<matcher>) -> <target>`: selectors `input.header.<name>`
   (case-insensitive header-name lookup) and `input.body` dot-bracket composite paths
   (Map and List bodies — a top-level JSON array is addressable via `input.body[0].type`);
   three matcher modes — exact, wildcard (the presence of `*`), and explicit
   `regex: <expression>`; **first match wins in declaration order**, a non-match never errors,
   and a mandatory `default` catches the rest. Targets are `flow://<flow-id>` (identical to
   direct routing) and `task://<route>` — direct invocation of a registered function with all
   record headers and the whole payload copied, full trace/correlation-id continuity, and a
   per-binding `ttl` deadline (default 30s). Both targets keep the unchanged
   commit-after-success, retry and dead-letter envelope. All rules and targets are validated
   fail-fast at startup.
2. **Registry-less JSON serialization for Kafka, symmetric in both directions.** Inbound
   (`serializer: 'json'`, an optional per-binding parameter for non-schema topics): the
   adapter tries deserializing each record value with the default SimpleMapper before
   routing — a JSON object becomes a `Map` (enabling `input.body.<key>` routing rules and
   Map delivery to the flow or task), a JSON array becomes a `List` (addressable by
   bracket rules such as `input.body[0].type`), and anything else keeps the raw `byte[]`,
   which simply passes to the selected target (best-effort by design; no special poison
   handling — a target that cannot digest the bytes fails normally into the retry/DLQ
   path). Mutually exclusive with `schema.enabled`; also useful on plain `flow` bindings;
   open-ended for later extension. Outbound (the symmetric half):
   `simple.kafka.notification` and `secondary.kafka.notification` now accept a **Map or
   List body** and automatically serialize it to JSON bytes — the producing application
   writes a Map, the wire carries JSON, and a consuming `serializer: 'json'` binding hands
   its flow a Map again. Non-schema-registry topics only: with a `subject` header the body
   contract stays a byte[] JSON document, unchanged.
3. **Worked example: second-level routing in `examples/kafka-demo`.** A new `demo.orders`
   topic sits beside the direct-routing `demo.inbound`, so one `kafka-flow-adapter.yaml`
   shows both routing styles side by side. The rule list exercises every grammar element —
   exact and wildcard header rules to a specific flow (whose Map response demonstrates the
   outbound auto-serialization), a body-path rule to a `task://` function, and the
   mandatory default flow handling both Map and raw-byte[] bodies — driven from a new
   `publish-orders.js` console program with one keyword per routing rule.
4. **Task-level TTL override for catchable child timeouts, on both orchestration surfaces
   (field report).** With default TTL propagation a child inherits the parent's full TTL and
   its timer restarts at child launch, so the parent's deadline always fires first and a
   sub-flow, sub-graph or API-call timeout could never be caught — the whole run aborted with
   an uncatchable 408. An Event Script task may now declare `ttl` (duration syntax, sub-flow
   `flow://` tasks only, compile-validated to be less than `flow.ttl`, with a runtime warning
   when it is not below the parent's effective TTL), and a graph node with skill
   `graph.extension`, `graph.api.fetcher` or `graph.task` may declare a `ttl` node parameter
   (the suspend-node duration grammar, `s`/`m`/`h`/`d`) — each overrides the propagated
   deadline for that child call only, so the child times out first and the existing
   task-level/flow-level `exception` handler (or the node's `exception=` route) catches the
   408 and can retry within the parent's remaining budget. Propagation stays the default;
   the override is a per-invocation opt-in at the calling site.
5. **Model metadata is immutable in the graph engine.** The nine engine-managed model keys
   (`model.cid`/`instance`/`flow`/`ttl`/`trace`/`parent`/`root`/`none`/`run`) can no longer
   be overwritten by a data mapping: `GraphModelValidator` rejects such a mapping at the
   CompileGraph deployment gate and the playground pre-run check, and the shared runtime
   mapping guard rejects it in both walker lanes (executor and traveler), so dry-run drafts
   are covered by construction. This closes an undocumented loophole — Event Script already
   compile-blocks the same write — and the per-node `ttl` parameter is the sanctioned
   deadline mechanism in its place.

6. **Dry-run traversals now enforce a run-level deadline (`model.ttl`).** The playground
   `run` command mirrors the deployed lane's flow timer: a one-shot watcher aborts a hung or
   overlong traversal at the `model.ttl` deadline (default 30s, seedable at the instantiate
   edge, e.g. `long(60000) -> model.ttl`) with a `Graph traversal timed out after N ms` line
   followed by the canonical `Graph traversal aborted` terminal. Previously a dry-run had no
   run-level timer at all — a hung node meant silence forever, and a merely long graph ran
   unbounded where its deployed twin would answer 408. Child calls were already
   deadline-bounded in both lanes; the watcher covers what they cannot: total run duration
   and a skill that never replies.

7. **`graph.js` scripts are cancelled at a deadline (GraalVM context cancellation).** An
   endless or overlong script can no longer pin a kernel thread forever: the skill arms a
   one-shot deadline that cancels the script's polyglot context and surfaces a 408
   `script exceeded the N ms execution deadline` — a run-level error (not `exception=`-routable):
   a dry-run aborts with the canonical terminal and a deployed run fails the request with
   HTTP 408. The default deadline is a tight **5 seconds** — `graph.js` (like `graph.math`)
   is meant for very simple computation or IF-THEN-ELSE, so it deliberately does not inherit
   the typically longer `model.ttl`; a node `ttl` (duration syntax, now accepted on
   `graph.js`) overrides it.

---
## Version 4.11.0, 7/30/2026

### Added

1. **Workflow suspension for the Active Knowledge Graph (suspend/resume).** A graph run
   can suspend at a human checkpoint — approval, intervention, inbox notification — and
   resume later with the same business correlation ID, without re-executing completed
   steps. A long-running business process becomes a sequence of short runs; nothing stays
   in memory between them.
   - New skills **`graph.suspend`** / **`graph.resume`** (supersets of `graph.task`: the
     `task` property names a pluggable state-store function; envelope assembly and
     restoration are fully encapsulated — no node data mapping). The node alias
     **`suspend`** is reserved (the `root`/`end` pattern — traversal jumps to it by
     name); a skilled node marked with the new reserved property **`suspend=true`**
     routes there after executing. `graph.resume` records the run condition in
     **`model.run`** (`resume` | `fresh`) so the graph's own logic decides how a
     fresh-or-expired request is handled — the engine deliberately does not distinguish
     absent from expired. `model.run` joins the read-only flow-metadata family
     (`model.cid`/`instance`/`flow`/`ttl`/`trace`): the flow compiler and the runtime
     dynamic-target guard reject any data mapping that overwrites it. The suspend node's **`ttl`** is mandatory with no default
     (duration syntax, e.g. `2d`).
   - Traversal bookkeeping is persisted and restored, so a `graph.join` after resume
     still sees branches completed before suspension. Reserved model keys never persist.
     CompileGraph validates the static contract for manifest graphs (alias⇔skill binding,
     no suspension on routing skills, the drawn checkpoint edge, a continuation edge on
     every suspension point, mandatory `ttl` with an overflow-guarded parser, an outgoing
     connection from the suspend node, a mandatory `end` node, and rejection of
     data-mapping entries missing `->` — an `input` entry without `->` remains valid
     skill vocabulary, e.g. the fetcher's dictionary parameter names); the runtime guards
     remain the enforcement floor for the playground dry-run surface.
   - New optional extension **`extensions/minigraph-state-redis`**: `v1.redis.persist.model`
     (SETEX, native expiry) and `v1.redis.retrieve.model` (atomic GETDEL consume,
     Redis 6.2+) register automatically when the jar is included (the
     minigraph-playground example app now does); lazy connection, `redis.*` config keys
     shared with sync-over-async. Any composable function honoring the documented store
     contract can replace it.
   - New tutorial **`tutorial-14`** (a purchase workflow with THREE human checkpoints —
     order, approval, delivery release — as four short runs, shipped with the engine)
     with end-to-end tests against embedded Redis — including input validation: a
     later-stage request without a suspended record is rejected with HTTP 404 (a null-safe presence check via
     `{var}` substitution inside a `text()` constant) — and every stage reply carries the
     `run` flag. The **Workflow Suspension** guide
     chapter (incl. the state-store contract), skills-reference entries, `help.md` +
     `help tutorial 14.md` Playground pages, and Playground node types
     `Suspend`/`Resume`/`Suspensible` (visual convention — the skill defines behavior).
   - **Business correlation-id fidelity in graph telemetry and logs**: the graph walkers
     stamp the engine's business-cid tag from the graph's `model.cid` on every skill
     invocation (walkers are event interceptors, so PostOffice does not auto-propagate it),
     so every skill and store function sees the business ID — not internal routing IDs —
     in `my_correlation_id`; the suspend/resume skills also annotate their trace spans
     with `cid`. In the same spirit, the application log context's `$cid` token
     (platform-core) now resolves to the **business** correlation-id only — when the
     delivered event carries no business context the key is omitted; internal
     correlation-ids (RPC inbox references, skill-callback composites) are routing
     metadata and never appear under the `cid` label. Since every edge guarantees a
     business correlation-id, a missing `cid` on a traced log line signals a propagation
     defect. The Playground's `instantiate graph` command is the dry-run's edge and now
     auto-creates `model.cid` (with a reminder) when the initial data mapping does not
     supply one. The business correlation-id is **trimmed at the graph boundary** on both
     engines — an operator-entered order number may carry accidental padding, which would
     otherwise split the store key space.
   - **Cross-engine validation**: workflow suspension is proven across a mixed Java/Rust
     fleet sharing one Redis — two interleavings of the tutorial-14 runs alternating
     between engines, with every record restore decoding a record the other engine
     persisted. Permanent record: `docs/test-reports/suspend-resume-interop.md`.
   - **Declarative response status**: a graph can stage its HTTP status
     (e.g. `int(404) -> output.status`); `graph.executor` applies it to the graph's reply
     at completion.
   - **Span lineage for skill-delegated calls**: `graph.suspend`, `graph.resume`,
     `graph.task` and `graph.extension` now issue their outbound request on the worker
     thread, so the called function's span chains onto the skill span instead of floating
     parentless in the trace (the per-function trace context is thread-keyed and is gone
     inside a `Mono` callback).

2. **Registration Metadata Contract (annotation-macro consistency arc, P2).** A new
   reference page — `docs/guides/registration-metadata-contract.md` — fixes the
   cross-language contract behind `@PreLoad` and its family: one canonical metadata model
   with fixed semantics (boot-time resolution, optional-service grammar, order-free marker
   stacking, one conflict policy, extension-point naming rules, the boot sequence and
   loud-failure discovery), carried by per-language idioms. Conformance is proven by
   **golden vectors shared verbatim** between engine repositories
   (`registration-vectors/core.json`, `plugin.json`, `feature.json`) with a conformance
   test per kind — the same golden-vector method that guards the event envelope wire
   format. Formalized as ADR-0009.

### Changed

1. **CompileGraph is now the deployment gate for graph models (CompileFlows parity).**
   A deployed graph model is executable at `POST /api/graph/{graph-id}` only when it is
   listed in the graph manifest (`graph.model.automation`, e.g. `classpath:/graphs.yaml`)
   AND passes the CompileGraph quality gate at startup. A graph that fails the gate, or
   is not listed, answers **HTTP-404** as if the model does not exist — the lazy,
   per-request loading of deployed models is removed, so an unvalidated JSON file in
   `location.graph.deployed` can no longer be executed. This mirrors CompileFlows, where
   an invalid flow never becomes executable. The playground dry-run workspace
   (`location.graph.temp`) is a separate surface and is unaffected. Completing the
   CompileFlows symmetry, the manifest now carries the location of its own models:
   the optional **`location`** entry in `graphs.yaml` (default `classpath:/graph`)
   replaces the `location.graph.deployed` application property, exactly like the
   `location` entry in `flows.yaml` — the default preserves existing deployed-folder
   layouts, and a leftover `location.graph.deployed` property logs an obsolete-key
   warning at startup.
   With the gate mandatory, `GraphExecutor` no longer re-validates gate-guaranteed
   rules per request (root/end existence, the suspend-node contract) — a mild
   per-request gain on top of the compiled-registry reuse; data-driven runtime guards
   (store-record contents, dynamic jump targets, loop detection) remain. The two
   lanes are now explicit: production = models → CompileGraph → deployed graphs →
   GraphExecutor; dry-run = drafts in the temp workspace → UI CLI validation at node
   create/update → GraphTraveler with full runtime validation. The gate's whole-graph
   rules are modularized (`GraphModelValidator`) and reused by the playground's `run`
   command as a pre-run quality check: draft authoring still allows partial models,
   but the moment the author asks to run, the suspend/resume contract must hold —
   a violation reports `Unable to run - <reason>` before traversal starts.
   **Migration:** applications that relied on lazy loading must set
   `graph.model.automation` and list their deployed graph IDs in the manifest — the
   shipped examples already do; set the manifest's `location` only if your deployed
   folder is not `classpath:/graph`.

2. **Actuator worker instances: rule-of-thumb default + operations knob.** The actuator
   family (`actuator.services` and its aliases serving `/info`, `/info/routes`,
   `/info/lib`, `/env`, `/health`, `/livenessprobe`) now defaults to **5** worker
   instances (was 30) and is tunable at deployment time via the new
   `worker.instances.actuator.services` parameter — one knob for the whole family,
   following the same `envInstances` convention as `no.op` and the Event Script
   built-ins. Declared instance counts are rules of thumb; the knob is what lets an
   operations team tune concurrency in QA and Perf environments before promoting to
   Production. The lambda-example `event.api.auth` demo likewise moves to 30 instances
   (a real deployment verifies bearer tokens against an OAuth 2.0 security authority —
   an I/O-bound call) with `worker.instances.event.api.auth`, modeling the same
   practice.

### Fixed

1. **`mvn -DskipTests` works again — the hardcoded surefire override is removed.** Every
   module's pom carried `<skipTests>false</skipTests>` in its surefire configuration,
   which silently overrides the command-line property — a developer's
   `mvn clean install -DskipTests` still ran the full test suite. The hardcoded element
   is removed from all 26 poms (the surefire 3.5.3 version pin stays), restoring the
   standard `${skipTests}` binding: a full quick build of the 29-module reactor now
   takes ~34 seconds instead of several minutes. CI is unaffected (it runs `mvn verify`
   without the flag), and no module used the element to disable its tests.

2. **Registration conflict policy documented truthfully (annotation-macro consistency
   round, in lock-step with the Rust engine).** `Platform.register` / `registerPrivate`
   javadoc claimed an `IllegalArgumentException` on duplicated registration; the actual
   (and long-standing) behavior is a warn-and-reload — the existing function is released
   and the new one takes its place. The javadoc now states the reload semantics. The
   minigraph `PlaygroundLoader` also gains the same duplicate-name warning that
   `SimplePluginLoader` already emits, so every registry reports duplicates consistently:
   WARN + last-wins.

3. **`ManagedCache` eviction behavior documented truthfully.** Under `maxItems` capacity
   pressure, eviction is approximate and non-deterministic (Caffeine W-TinyLFU admission
   with randomized anti-HashDoS jitter) — callers must not rely on which entry survives.
   Entry expiry remains exact. The javadoc now states this, and notes the deliberate
   cross-engine asymmetry: the Rust port's `ManagedCache` uses strict, deterministic LRU
   (moka). No behavior change; no in-repo consumer runs near its capacity bound.

4. **`worker.instances.<route>` documented truthfully.** The configuration reference
   claimed the pattern overrides the instance count of *any* registered route; it
   actually applies only to functions whose `@PreLoad` declares the key via
   `envInstances` (overriding an arbitrary function's count is `yaml.preload.override`'s
   job). The page now states the real mechanism and adds the previously undocumented
   `worker.instances.http.flow.adapter` key.

---
## Version 4.10.6, 7/24/2026

Code-quality patch release: resolves all 5 SonarQube findings reported by an enterprise
quality-gate scan of v4.10.4 (2 MEDIUM, 3 HIGH). Every change is behavior-preserving; no
functional changes.

### Changed

1. **Prose comments reworded so they no longer pattern-match as commented-out code (#231).**
   `HttpRouter.java` and `KafkaFlowConsumer.java` each carried a comment ending in a stray
   trailing semicolon — a copy-edit leftover that Sonar's heuristic (java:S125) mistakes
   for a disabled line of code. Both reworded as plain sentences; no code changed.
2. **Cognitive complexity reduced by extracting focused helpers (#231).**
   `InboxBase.recordTrace` (17→15, split into `getTraceMetrics` + `setTraceStatus` with an
   early-return guard clause), `AsyncHttpResponse.handleEvent` (17→15, guard-clause early
   returns replacing nested `if` blocks, plus an extracted `setBusinessCorrelationIdHeader`),
   and `AsyncHttpClient.updateHttpHeaders` (16→15, split into five single-purpose helpers:
   `setContentLengthHeader`, `applyRequestAndSessionHeaders`, `applyTraceHeaders`,
   `applyBusinessCorrelationId`, `setCookies`). Regression-verified: full reactor build
   green, plus a live Java-to-Java Event-over-HTTP interop drive (both the declarative and
   programmatic calling patterns) confirming distributed-trace span propagation and
   business correlation-id echo are unchanged — zero duplicate spans, zero dangling
   `parent_span_id`s across 17 span records.

---
## Version 4.10.5, 7/24/2026

Security patch in lock-step with the Rust engine's v4.10.5.

### Security

1. **Playground webapp migrated to react-router 8.3.0.** Dependabot flagged the transitive
   `react-router` 7.18.1 (RSC Mode CSRF Bypass, a follow-up to CVE-2026-22030; affected
   `>= 7.12.0, < 8.3.0`). `react-router-dom` was retired by upstream at 7.18.1 — it pins
   the vulnerable version exactly — so the remediation is React Router's v8 package
   consolidation: the webapp now depends on `react-router` directly, with the import
   specifier updated in four source files (the named exports are the stable declarative
   core, unchanged). Validation: `npm audit` reports 0 vulnerabilities; all lockfile
   entries resolve to registry.npmjs.org with integrity hashes; all 124 webapp tests pass;
   the production bundle was rebuilt and redeployed.

---
## Version 4.10.4, 7/24/2026

Patch release in lock-step with the Rust engine's v4.10.4. Two themes, both validated by a
live cross-language interop drive whose four-combination echo matrix ended in an exact
replica (all eight runs identical after normalizing volatile fields — see
`docs/test-reports/event-over-http-interop.md`):

- **Configurable traceparent carrier (field request), standards-first.** The optional
  `traceparent.header` family bridges legacy intermediaries that strip the standard W3C
  header; the standard `traceparent` remains the project's position, wins inbound, and
  needs no configuration.
- **Interop header hygiene.** The delivered envelope view is scrubbed of engine metadata on
  both engines, the demos transport business headers only, and the engines' wire and
  flow-input header surfaces are now byte-for-byte aligned.

### Fixed

1. **The delivered envelope view is scrubbed of engine metadata (interop hygiene round).**
   The pre-release `ce_traceparent` interop drive's four-combination matrix (see
   `docs/test-reports/event-over-http-interop.md`) found that a peer-transported or
   edge-merged `my_*` / `x-event-api` header could surface in a function's input
   **envelope** header view (the injected input copy was already clean). The worker now
   scrubs the five engine keys from the delivered envelope for non-interceptor functions —
   whatever a peer transported can never masquerade as application data — while the legacy
   `my_correlation_id` compat carrier remains honored into the injected view before the
   scrub, and event interceptors keep raw transport fidelity. Two regressions added
   (entry-side twins of the exit sanitization).
2. **The programmatic Event-over-HTTP demo no longer copies its injected metadata onto the
   outgoing event.** `EventOverHttpRpc` forwards business headers only — the injected
   `my_*` view describes the local function's own context and is never transported.

### Added

1. **Configurable traceparent header name (field request).** A new header-name family completes
   the observability impedance-matching surface: `http.traceparent.header`,
   `kafka.traceparent.header` and `secondary.kafka.traceparent.header` (secondary falls back to
   primary, then to the standard `traceparent`), plus per-entry overrides — `traceparent.header`
   in a rest.yaml endpoint and in a kafka-flow-adapter.yaml consumer binding. An escape hatch for
   an intermediary (e.g. an API-gateway header allow-list) that strips the standard W3C header:
   outbound calls (async HTTP client, Event-over-HTTP, `simple.kafka.notification` and its
   secondary twin) stamp the same W3C value under **both** names, and inbound resolution (REST
   automation, Kafka Flow Adapter) honors the **standard `traceparent` first** — the custom
   name is read only when the standard header is absent, because a well-formed standard
   traceparent means the caller already speaks W3C/OTel and a residual proprietary header is
   safely ignored. Unlike the trace-id
   conflation workaround, the full W3C context (trace-id, parent span-id, flags) crosses the
   intermediary, so cross-application **span parenting** survives. Default behavior unchanged
   (`traceparent`). **The standard W3C/OpenTelemetry `traceparent` remains the project's
   position** — the optional family is for backward compatibility with legacy systems only,
   and departure from the standard is discouraged (a renamed carrier is invisible to
   OTel-compliant tooling); treat a custom name as a temporary bridge and plan the migration
   back to the standard header.

---
## Version 4.10.3, 7/23/2026

Patch release for field deployment, in lock-step with the Rust engine's v4.10.3. No engine
behavior changes: demo hygiene and refreshed web assets on top of v4.10.2, consolidating
the 4.10 line - the language-neutral wire format, telemetry presentation parity, the
boundary-demarcation metadata contract, and the collection plugins - for the field's
quality-gate pipeline.

### Changed

1. **The demo echo displays the clean envelope-header view (#225).** The lambda-example
   echo consumes the EventEnvelope and echoes `input.getHeaders()` - a live proof that the
   engine never transports its read-only `my_*` metadata in the event - while the injected
   view remains available for PostOffice bootstrapping. The `sleep_ms` option is repaired
   with a regression test asserting the delay, and the guide's sample responses reflect
   the clean-echo shape.
2. **Playground webapp dependencies refreshed from npm (#224).** Fresh registry resolution
   within the existing semver ranges (69 minor/patch updates; react 19.2.8, vite 8.1.5,
   vitest 4.1.10); npm audit clean, all 280 lockfile entries resolve to registry.npmjs.org
   with integrity hashes; bundle rebuilt and redeployed.

---
## Version 4.10.2, 7/23/2026

Patch release in lock-step with the Rust engine's v4.10.2: the metadata contract and the
RPC reply path. A composable function's three inputs are headers, body and instance - the
headers are a copy of the envelope headers with read-only metadata injected by the worker
at entry and sanitized at exit; metadata is never transported in the event itself. The
`inbox.*` route namespace is confirmed to belong to applications (the Rust port aligned to
the single reserved `temporary.inbox` route). Cross-language interop re-verified in all
four direction combinations with the trace signature at empty diff - see the updated
[Interop Test Report](https://accenture.github.io/mercury-composable/test-reports/event-over-http-interop/).
Also ships three community-contributed collection plugins for Event Script.

### Added

1. **Three collection plugins for Event Script data mapping (#220).** `isEmpty`
   (Collection, Map, String or array), `getFirst` and `getLast` (non-empty List) join the
   built-in simple plugins as the new `collection` category - documented in the syntax
   guide's Built-in Plugins section.
2. **The HTTP response echoes the business correlation-id (#221).** REST automation returns the
   request's correlation-id (inbound or edge-generated) on the response under the
   configured header name (default `X-Correlation-Id`), so an edge caller can correlate
   without parsing the body. A response header of the same name set by the function takes
   precedence.

### Fixed

1. **Protected metadata is never transported in the event (#221).** The business correlation-id
   now rides an engine-managed envelope tag instead of a `my_correlation_id` envelope
   header, and the worker injects the `my_*` read-only keys into the function's input
   header copy at delivery - so reserved metadata can no longer leak across the
   Event-over-HTTP wire, into relayed events, or through flow header mappings. The
   engine-internal `x-event-api` relay guard is likewise removed from the function's view.
   A callee still honors the legacy header from a pre-4.10.2 peer (injected, then
   stripped), but no longer sends it - business-cid continuity in mixed fleets requires
   both sides on this version, the same upgrade-together posture as the wire format.

---
## Version 4.10.1, 7/23/2026

Patch release in lock-step with the Rust engine's v4.10.1: telemetry presentation parity.
Polyglot installations aggregate both engines' telemetry and logs in front of the same
DevSecOps team, so the two engines' output must be structurally identical. The Java engine
is the reference implementation - this release makes its trace complete (the "/api/event"
edge is now a visible span), and the two engines' logs are verified as exact structural
replicas in all four direction combinations - see the updated
[Interop Test Report](https://accenture.github.io/mercury-composable/test-reports/event-over-http-interop/),
which now also serves as the playbook for future language ports.

### Added

1. **Event-over-HTTP authentication demo (#217).** The lambda-example overrides the default
   `/api/event` endpoint with a demo authentication service (`event.api.auth`) that
   validates the caller's `authorization` header against a shared secret resolved from the
   environment (`demo.peer.token=${DEMO_PEER_TOKEN:demo}` on both peers - no hard-coded
   credential). The composable-example presents the token declaratively (a `headers` block
   in `event-over-http.yaml`) and programmatically (the request API's security headers),
   and session info injected by the auth service rides to the target function.

### Changed

1. **The declarative demo endpoint is renamed for symmetry with its programmatic twin (#217):**
   `/api/event/http/demo` → `/api/event/http/declarative` and flow id
   `event-over-http-demo` → `event-over-http-declarative` in the composable-example.

### Fixed

1. **The "/api/event" edge is now a visible span in the trace (#217).** `event.api.service` was
   zero-tracing, so the target function of a remote call parented onto a span from another
   application with nothing in between, and the HTTP response leg floated with no parent.
   The service is now traced: its span parents onto the remote caller's span, the target
   function parents onto it, and the response leg chains onto it as well. This is the
   reference behavior for other language implementations.

---
## Version 4.10.0, 7/22/2026

Feature release: cross-language Event-over-HTTP interoperability with the official
[Rust implementation](https://github.com/Accenture/mercury) — language-neutral wire format,
a ready-to-run demo pair covering both calling patterns, application log context on by
default, and RPC span-lineage telemetry. Validated by live bidirectional Java ⇄ Rust
interop drives — see the
[Interop Test Report](https://accenture.github.io/mercury-composable/test-reports/event-over-http-interop/).

### Added

1. **Language-neutral event envelope wire format for Event over HTTP interoperability
   (#212, #213).**
   The serialized envelope is now, by default, a MsgPack map with descriptive string keys
   (`id`, `to`, `headers`, `body`, …) that any MsgPack-capable language can encode and
   decode — documented as a self-contained spec in the new
   [Event Envelope Wire Format](https://accenture.github.io/mercury-composable/guides/event-envelope-wire-format/)
   reference, with golden conformance vectors shared with the official Rust implementation.
   New API: `EventEnvelope.Format {COMPACT, STANDARD}`, `toMap(Format)`, `toBytes(Format)`;
   the no-argument forms preserve their existing behavior (`toMap()` = standard map,
   `toBytes()` = classic compact wire), so in-process callers and the Kafka service mesh
   are untouched. Inbound decoding detects the format automatically (the two key
   namespaces are disjoint) and the `/api/event` service mirrors the requester's format in
   its response. Outbound selection: `event.over.http.format` (default `standard`;
   `compact` is the fallback for peers on older versions) plus a per-call
   `x-event-format` header.
2. **Application log context is now on by default (#215).** platform-core ships a built-in
   `default-log-context.yaml` so the structured JSON appenders (`log.format=json` or
   `compact`) stamp the standard trace context (`cid`, `traceId`, `tracePath`, `spanId`,
   `parentSpanId`, `service`, `timestamp`) into every log line a traced function emits —
   no setup required. An application can replace the template with its own
   `app-log-context.yaml`, or opt out with the new `app.log.context=false` key in
   application.properties. Applications already providing an `app-log-context.yaml` are
   unaffected. Plain-text logging (`log.format=text`, the default) is unaffected.
3. **RPC telemetry now records span lineage (#215).** The `round_trip` record a caller emits for
   each RPC response carries `span_id` (the callee's span) and `parent_span_id` (the
   caller's span), so trace visualizers can chain RPC round-trips into the span tree —
   including across Event-over-HTTP hops. The span id is adopted only from a direct
   responder; a relayed reply (e.g. an event flow answering on behalf of the flow adapter)
   keeps `parent_span_id` without claiming another function's span.
4. **Ready-to-run Event-over-HTTP demo in the examples — both patterns (#215).** The
   lambda-example exposes a public `hello.world` echo with a `hello.declarative` alias.
   The composable-example's `POST /api/event/http/demo` endpoint runs a flow whose task is
   that foreign alias route — resolved through `event-over-http.yaml` with zero
   orchestration code — while its `POST /api/event/http/programmatic` twin reaches the same
   peer function by passing the Event API endpoint URL directly to the PostOffice request
   API. The same demo doubles as a cross-language interop demo against the official Rust
   implementation's counterpart examples — see the step-by-step walk-through in the
   [Event over HTTP](https://accenture.github.io/mercury-composable/guides/event-over-http/)
   guide.

### Removed

1. **Retired the rest-spring-example Event-over-HTTP demo (#215).** The `HelloPoJoEventOverHttp` /
   `HelloPoJoEventOverHttpByConfig` controllers, their `event-over-http.yaml`, and the
   `lambda.example.port` / `yaml.event.over.http` keys are removed from both
   rest-spring-3-example and rest-spring-4-example, and the `hello.pojo2` alias is removed
   from the lambda-example. The composable-example's programmatic + declarative demo
   endpoints (see Added) supersede them as the canonical Event-over-HTTP walk-through; the
   rest-spring examples stay focused on Spring Boot integration.

### Fixed

1. **HTTP client read timeout no longer truncates a sub-second TTL to 1 second (#214).**
   `AsyncHttpRequest.getTimeoutSeconds()` now rounds the TTL up and the underlying HTTP
   client adds a one-second grace period, so a remote Event-over-HTTP call with a TTL
   that is not a whole number of seconds gets its in-band 408 from the remote side
   instead of a transport-level read timeout.
2. **Logger recursion warning on startup eliminated (#215).** The log-context configuration is
   initialized before log4j2 reconfigures to the JSON/compact appenders, so its first
   log lines no longer re-enter an appender that is still initializing
   ("Recursive call to appender").

---
## Version 4.9.2, 7/21/2026

Code-quality patch release: resolves all 19 SonarQube findings reported by an enterprise
quality-gate scan of v4.9.1 (8 HIGH, 11 MEDIUM), all in the 4.9.0/4.9.1 minigraph
companion/discovery code. Every change is behavior-preserving; no functional changes.

### Changed

1. **Cognitive complexity reduced by extracting focused helpers (#210).**
   `PostCompanionCommandSync.handleEvent` (20→~5), `GraphCommandService.handleCommand`
   (17→~8), `describeDeployedGraph` (19→~6), and `collectPathTokens` (25→small, keeping the
   4.9.1 unbalanced-bracket behavior exactly). The new structure leaves headroom for future
   changes in methods that sat at the Sonar threshold.
2. **Duplicated string literals replaced with constants (#210)** — `"command"`, `"Total "`,
   `"nodes"`, `"properties"`.
3. **`deployedModel` returns an empty map instead of null (#210)** — internal contract
   change; both callers updated.
4. **Test-quality cleanup (#210)** — one invocation per `assertThrows` lambda; the
   27-assertion companion sync test split at its natural seam; a multi-line command
   converted to a text block; prose comments that pattern-matched as commented-out code
   reworded. Regression-verified: HTTP-404 from a downstream service handled correctly by
   the API fetcher in both dry-run (graph traveler) and deployed execution (graph executor).

---
## Version 4.9.1, 7/20/2026

Patch release: a cosmetic fix to the `describe graph` contract view, and a documentation-site
overhaul — the Material for MkDocs theme with mermaid diagrams replacing all scanned images, and
the wide reference tables restructured into readable, deep-linkable per-entry sections.

### Fixed

1. **`describe graph {graph-id}` printed a stray trailing `]` on the derived output surface (#206).**
   The contract view scanned each node's properties via Java's `Map.toString()` form, so a dotted-path
   token ending a mapping list absorbed the list's closing bracket (`output.body]`). Properties are
   now serialized to JSON before scanning — restoring byte-identical contract output with the Rust
   engine — and the tokenizer additionally trims an unbalanced trailing `]`. Test assertions
   tightened to exact-line matches so a trailing-character regression fails the suite.
   Found by the Rust-port session while cross-verifying the two engines.

### Changed

2. **Documentation site: Material for MkDocs theme (#207).** Switched from the readthedocs theme —
   light/dark palettes, navigation tabs, native mermaid rendering. All 10 scanned PNG diagrams are
   now mermaid flowcharts living in the markdown (editable, theme-aware, reviewable as text), plus a
   new sequence diagram for the sync-over-async request/response pattern.

3. **Readable reference pages (#207).** Wide tables whose description columns forced horizontal
   scrolling became per-entry sections (heading + Type/Default mini-table + full-width prose,
   matching the Rust port's format): configuration-reference (127 keys), flow-schema-reference
   (24 fields), annotations-reference (18 parameters), event-envelope-reference (58 methods).
   Long-cell listings (the built-in plugin catalog, three command-reference tables) became
   definition lists.

4. **Documentation content fixes (#207).** The Distributed Architecture overview now presents
   Event over HTTP, Minimalist Kafka (recommended for fully asynchronous event-driven
   architecture), and the service mesh with its two-problem scope (sync-over-Kafka RPC + service
   discovery). References to the out-of-sync Node.js port removed (a fresh re-port is planned);
   Rust cross-links kept. The unit-test example now matches the shipped `lambda-example`
   (`AutoStart` is idempotent — no sequence guard needed). rest.yaml `methods` corrected to
   "one or more HTTP methods".

---
## Version 4.9.0, 7/20/2026

Feature release: the MiniGraph Playground becomes fully operable by AI agents — a synchronous
companion endpoint with a truthful contract, self-service discovery of deployed graphs and flows,
and battle-tested AI-agent documentation (hardened by 25 fresh-agent exercises across this engine
and the Rust port; the last thirteen passed with zero documentation lookups). Also delivers two
latent join-barrier fixes, numeric promotion for the simple-plugin arithmetic family, and
cross-links to the official Rust implementation at github.com/Accenture/mercury.

### Added

1. **Synchronous AI-companion endpoint (ADR-0008) (#189, example wiring #190).** `POST /api/companion/{id}/sync` returns
   the command outcome in-band as `{ok, output, error, result}` — the existing fire-and-forget
   `/api/companion/{id}` leaves an AI caller blind (outcome and errors were WebSocket-only). The same
   output is also teed to the session's WebSocket `.out`, so a watching human — and any
   `session subscribe`d session — sees it live (real-time human+AI collaboration). Additive; the
   existing endpoint and the WebSocket console are unchanged.

2. **Discovery commands: `list graphs` and `list flows` (#199).** Read-only enumeration of the
   deployable graph models (compiled registry ∪ deployed folder, each with its root node's
   `purpose` — living documentation) and the Event Script flows — so valid `extension=` /
   `extension=flow://` delegation targets are discoverable without an out-of-band brief, on the
   console and both companion endpoints. The graph compiler now enforces a non-empty root
   `purpose` so every listed model is self-describing.

3. **`describe graph {graph-id}` — a deployed model's contract view (#200).** Purpose,
   node/connection counts, and the `input.*`/`output.*` data surface derived from the model's own
   mappings — completing self-service delegation: list → contract → delegate, all read-only.
   Tutorial-3/5 fixture purposes differentiated so purpose-based discovery can tell them apart.

4. **Numeric promotion for simple-plugin arithmetic + new `f:round` (#196).** `add`/`subtract`/
   `multiply`/`div`/`mod`/`increment`/`decrement` and `gt`/`lt` now accept mixed numbers: whole
   numbers promote to long (exact 64-bit arithmetic, including integer division), any decimal
   argument promotes the whole computation to double — strictly widening, no previously-working
   call changes. New `f:round(number[, places])` rounds half-up on the decimal representation
   (`1.005` → `1.01` at 2 places; binary error never leaks into the decision).

5. **AI-agent documentation hardening (#187, #203).** The `graph.math`/`graph.js` statement
   grammar documented (#187); then the full grammar hardening back-ported from the Rust R&D
   effort (#203): Provider & Dictionary authoring, the constants closed set + `f:`/`$.` source
   forms, `help {topic}`, fork/join state-safety, iterative fetching with the guaranteed ordered
   aggregation, the required Island knowledge layer, composite keys + array append, the
   `graph.extension` delegation contract, failure routing with the canonical bounded-retry
   pattern, the sync-envelope contract, and more — across `command-reference.md`,
   `minigraph-commands.json`, `skills-reference.md`, `ai-agent-guide.md`, `llms.txt` (new
   AI-agent map sections), `event-script/syntax.md`, and `help graph-api-fetcher.md`.

6. **Cross-links to the official Rust implementation (#204).** README, docs home, and `llms.txt`
   now point at github.com/Accenture/mercury (same three layers, same flow YAML; flow files port
   unchanged) — the two projects' `llms.txt` maps reference each other.

### Fixed

1. **`/api/companion/{id}/sync` now returns the whole `run` outcome (ADR-0008, #191/#193).** `run` is
   asynchronous — the command handler replies before the traveler streams its `Walk to…` / `Executed…`
   / `output` / terminal lines — so the FIFO sentinel raced (and usually beat) that tail and truncated
   the response to just `Walk to root` / `Walk to end`. A traversal is now drained on the traveler's
   **terminal line** (`Graph traversal completed in N ms` | `Graph traversal aborted`), always emitted
   last. To make that signal reliable, every `run` now ends with one terminal line: the early-failure
   paths (no instance yet, missing root/end node) emit their reason *then* the canonical
   `Graph traversal aborted`, so `run` before `instantiate` returns promptly (`ok:false`) instead of
   waiting out the timeout. Synchronous commands keep the sentinel drain. This keeps the `/sync` REST
   contract byte-identical with the Rust port — the companion surface is language-neutral.

2. **Companion endpoints limit `session` to the read-only status query (#194).** Executed through
   the sync endpoint, `session subscribe` durably registered the ephemeral per-request capture
   route as a subscriber (a dangling ghost). A companion is an *assistant to* a session, not a
   WebSocket session of its own — the topology subcommands (`subscribe`/`unsubscribe`/`reset`)
   are now rejected before dispatch on both companion endpoints, with the refusal returned
   in-band and echoed to the live console.

3. **`/sync` `ok` false-negative on import's benign fallback (#195).** `import graph from
   {deployed}` succeeds via the classpath fallback but reported `ok:false` — the per-line
   heuristic tripped on the benign "Graph model not found in /tmp/…" line. Classification is now
   whole-output-aware: the not-found line is forgiven only when the same output carries the
   fallback's success marker; a genuine miss stays `ok:false`.

4. **Join barrier: only valid completions count (#197, #198).** The barrier's completion mark
   meant "ran", not "completed" — it was stamped even when a branch failed into its `exception=`
   route, and `RESET` left the stale mark behind, so a fork whose failing branch retries could
   fire the join prematurely and silently lose that branch's data. The mark is now success-only
   and `RESET` clears it (#197); a downstream join judges an upstream join by its recorded
   outcome, not its run mark, so chained joins can't fire off a sunk barrier (#198). Traveler
   (dry-run) and executor (deployed) behave identically.

5. **`/sync` contract gaps (#201).** The 1-second identical-command dedup guard (a WebSocket
   double-submit protection) silently swallowed a repeated command from the sync endpoint —
   `ok:true` with empty output; `/sync` dispatches are now marked direct and bypass the guard
   (the WS path keeps it). A malformed command answered with a `Syntax: …` usage hint now
   classifies `ok:false` with the hint as the in-band error.

6. **`flow-schema-reference.md` documented `error.status`; the engine key is `error.code`
   (#203).** Doc corrected in all mapping examples (found while source-verifying the Rust
   port's documentation site).

### Changed

1. **The Playground welcome message no longer prints the companion endpoint (#202).** With the
   synchronous endpoint in place the line advertised the legacy fire-and-forget form; the
   session id — the one thing a human shares with an AI agent — remains.

---
## Version 4.8.6, 7/14/2026

Maintenance release: the flow state-machine's read-only contract is now fully enforced, plus
code-quality touch-up from the field pipeline scan.

### Changed

1. **BREAKING for misconfigured flows: reserved state-machine keys are fully enforced (#184).**
   The flow-instance metadata (`model.cid`, `model.instance`, `model.flow`, `model.ttl`,
   `model.trace`) and the `model.none` null constant are READ only. `model.trace` and
   `model.none` now join the compile-time enforcement that already covered the other metadata
   keys, and a **dynamic** mapping target (`x -> model.{model.pointer}`) whose pointer resolves
   to a reserved key at runtime is now rejected as well - it aborts the task and routes the
   error to the flow's exception handler.

   **What the field will see:** an Event Script flow that overwrites a reserved key (e.g.
   `... -> model.ttl`) logs an ERROR at application startup -
   `Skip invalid task (input|output) <task> in <flow>.yml that overwrites the reserved
   state-machine key '<key>'` - and the offending task is dropped, so the flow fails when
   executed. **Remedy:** map the value to a non-reserved model key instead (e.g.
   `model.my_ttl`). To READ metadata, use it as a mapping source (`model.ttl -> ttl`) - that
   remains fully supported in both input and output mappings.

2. **HttpRouter ingress refactored for clarity (#183)** - behavior-preserving: the trace-context
   resolution (including the 4.8.5 conflated-header one-id rule) and the auth-service
   reachability check are now cohesive helpers, guarded by the existing regression tests.

### Fixed

1. **Documentation corrections for the flow state machine (#184).** The Flow Configuration
   Schema reference wrongly described `model.flow` (the flow configuration ID) and
   `model.instance` (the flow instance ID) as aliases, omitted `model.cid`/`model.ttl`, and
   contained an example that itself wrote to `model.trace`. The Event Script syntax guide now
   states the metadata's READ-only contract explicitly.
2. **Test-only quality items (#183):** the last `*Exception`-named non-Throwable test fixture
   renamed (java:S2166) and a generous span-collection deadline in the OpenTelemetry flow-trace
   test (same busy-CI-executor convention as the 4.8.5 boot deadlines).

---
## Version 4.8.5, 7/14/2026

Maintenance release: trace/correlation impedance-matching edge case and CI build reliability.

### Fixed

1. **Conflated trace/correlation header names now yield ONE generated id (#179).** When
   `trace.id.header` and `correlation.id.header` resolve to the same name (the legacy conflation
   config, e.g. both `X-Correlation-Id` for an API gateway that only passes that header) and the
   caller supplies no header, both ingress paths - REST automation and the Minimalist Kafka flow
   adapter - previously generated two unrelated ids. They now yield a single id: the trace id is
   authoritative (a caller `traceparent` still wins), and the correlation id adopts it. A supplied
   shared header feeds both ids unchanged, and distinct header names keep their independent
   semantics. Validated live across a two-app HTTP hop: one trace id end-to-end with correct
   spanId/parentSpanId chains; W3C-shaped (32-hex) ids additionally stamp `traceparent` outbound,
   which enables cross-application span parenting.

2. **CI build reliability on busy or differently-ordered executors (#178, #180, #181).**
   App-boot readiness polls in tests now use generous deadlines (90s boot / 60s health warm-up)
   sized for the slowest pipeline executor (#178). The twin-kafka bridge test is independent of
   test-class execution order (#180): the embedded Schema Registry URL is injected as a System
   property under the exact config key (honored live on every read) instead of a `${ENV_VAR}`
   reference that `AppConfigReader` freezes at singleton initialization, and the module pins
   surefire to alphabetical run order so every build environment exercises the same class order -
   fixes a field pipeline failure that GitHub CI's filesystem-dependent ordering never hit.
   Test configurations no longer read machine-level environment variables (#181):
   `REDIS_PASSWORD` and `OTEL_*` references were replaced with plain values so instrumented build
   agents cannot leak credentials or exporter endpoints into hermetic tests; the embedded
   PostgreSQL `PG_USER`/`PG_PASSWORD` references are documented as deliberate (surefire-pinned,
   leak-immune).

---
## Version 4.8.4, 7/13/2026

Maintenance release: completes the Kafka health-check story for dual-cluster applications.

### Added

1. **Secondary Kafka health check (`secondary.kafka.health`).** The twin of minimalist-kafka's
   `kafka.health`, probing the SECONDARY cluster through the secondary consumer template with
   identical semantics - a single no-ACL Metadata request, a start-up grace period with a
   placeholder healthy status, and HTTP 503 when unreachable. A dual-cluster bridge is only
   healthy when both clusters are reachable:
   ```properties
   mandatory.health.dependencies=kafka.health, secondary.kafka.health
   ```
   The `/health` dependency list distinguishes the clusters by service name (`kafka` vs
   `secondary.kafka`), each reporting its own `bootstrap.servers`. Tunables follow the twin-kafka
   fallback convention: `secondary.kafka.health.timeout` / `secondary.kafka.health.startup.grace`
   fall back to the `kafka.health.*` globals, then to the built-in defaults (5s / 30s).

### Changed

1. **Both Kafka health checks now run with 5 worker instances** (previously 1). The `/health`
   endpoint is polled concurrently in the field - operations tooling plus the container platform's
   liveness/readiness probes - so info and placeholder responses now run in parallel; the
   non-thread-safe KafkaConsumer stays correct because every cluster probe serializes on the
   function's ReentrantLock. `KafkaConsumer.close(Duration)` (deprecated since Kafka 4.1) replaced
   with the `CloseOptions` API.
2. **The "Kafka Flow Adapter" guide is renamed to "Minimalist Kafka"** for module/guide naming
   consistency with twin-kafka - the page documents the whole library (inbound flow adapter,
   outbound notification, Schema Registry integration, and the health checks). All cross-references
   updated; "Kafka Flow Adapter" remains the name of the inbound component, and the
   `kafka-flow-adapter.yaml` config file is unchanged.

---
## Version 4.8.3, 7/13/2026

Security patch: remediates the three transitive OSS vulnerabilities the field security gate
flagged against v4.8.2, and hardens distributed-tracing regression coverage.

### Security

1. **Apache HttpComponents `httpcore5`/`httpcore5-h2` 5.4.2 → 5.4.3** (HIGH, CWE-770 - resource
   allocation without throttling). Arrives transitively via the Confluent Schema Registry client's
   `httpclient5`; Spring Boot's `dependencyManagement` pins the vulnerable version and managed
   versions beat Maven's nearest-wins resolution, so the fix overrides Spring Boot's
   `httpcore5.version` property in each of the six modules that resolve the chain
   (minimalist-kafka, twin-kafka, sync-over-async, kafka-demo, twin-kafka-demo,
   sync-over-async-demo). The override self-retires when Spring Boot's managed version catches up.
2. **`log4j-api` 2.25.4 → 2.26.1** (MEDIUM, CWE-116 - improper output encoding). Four poms
   (minimalist-kafka, twin-kafka, sync-over-async, opentelemetry-forwarder) never declared the
   `log4j2.version` property, so Spring Boot's default applied; the property is now declared
   everywhere log4j is resolved.
3. **`reactor-netty-http` 1.3.5 → 1.3.6** (MEDIUM, CWE-319 - cleartext transmission).
   `reactor-bom` 2025.0.5 → 2025.0.6 across all 28 poms importing it, including the non-reactor
   api-playground and pg-example subprojects.

### Added

1. **Kafka health check (`kafka.health`).** minimalist-kafka now ships a ready-made health-check
   function for the platform's `/health` endpoint - opt in by adding `kafka.health` to
   `mandatory.health.dependencies` (or the optional list). The probe is a single Kafka Metadata
   request (`KafkaConsumer.listTopics`) from the module's consumer template: no consumer group, no
   offsets, no admin privileges. During application start-up it reports a placeholder healthy status
   while the client warms up in the background (`kafka.health.startup.grace`, default `30s`); after
   the first successful probe an unreachable cluster fails `/health` with HTTP 503
   (`kafka.health.timeout`, default `5s`).
2. **Trace-continuity regression tests.** A new platform-core test drives the
   application-to-application HTTP case end-to-end over the real HTTP stack - a traced app A
   calling app B through `async.http.request` - asserting one continuous W3C trace across both
   hops; outbound `X-Trace-Id` stamping (the carrier for non-W3C trace ids) is now directly
   asserted as well.
3. **Observability guide - header impedance matching.** New section documenting the configurable
   trace-id / correlation-id header names: the four `application.properties` globals, per-entry
   overrides (rest.yaml and kafka-flow-adapter.yaml), twin-kafka's `secondary.*` globals, the
   precedence rule (per-entry > global > built-in default; W3C `traceparent` always wins for the
   trace id), and the two-convention bridging recipe via `model.cid`.

### Fixed

1. **Code-quality touch-up from the field SonarQube scan.** Resolved all reported findings: two
   bugs (an int-multiplication assigned to `long` in the scheduler sample's StateResolver; a
   loop-with-one-iteration in a twin-kafka test helper), the new-code smells (assertThrows lambdas
   with multiple invocations, `record` used as an identifier, superfluous `throws` clauses), the
   example-app smells (public PoJo fields now have accessors, `HelloException` renamed to
   `HelloExceptionHandler`, `Thread.sleep` replaced in tests, field naming and unused-field
   cleanups), and the nine `/tmp` security hotspots in the worked examples (suppressed with
   justification - throwaway demo data by design).
2. **ScheduleAdminTest CI flake (scheduler-example).** The test treated state-file existence as
   readiness, but the sample resolver's write is truncate-then-write, so the file exists while
   still empty. The test now polls the schedule-admin endpoint for a readable record instead of
   polling the filesystem.

---
## Version 4.8.2, 7/12/2026

Patch release: the twin-kafka-demo now faithfully demonstrates cross-cluster correlation-id
impedance matching, and Kafka client template externalization becomes an explicit opt-in.

### Changed

1. **twin-kafka-demo - correlation-id impedance matching.** The demo's two clusters now use
   different business correlation-id header names (on-prem `X-Correlation-Id`, cloud
   `X-Cloud-Correlation-Id`): each flow adapter reads its cluster's configured header into
   `model.cid` and each bridge flow maps `model.cid` back out under the next cluster's name, so
   the same correlation value crosses both clusters without leaking either cluster's header name.
   The system-of-record's response leg now publishes through `secondary.kafka.notification` so the
   response stays on the cloud cluster until the bridge consumes it. The README adds a trace/span
   validation walkthrough. twin-kafka's own test suite gains a wire-level assertion that the bridge
   does not leak the default header name.
2. **Kafka client template externalization is opt-in.** The template location keys
   (`kafka.producer.properties`, `kafka.consumer.properties`, `schema.registry.properties` and the
   `secondary.*` counterparts) now default to the bundled classpath templates only - the
   `file:/tmp/config/...` prefix is no longer a built-in fallback. A devops pipeline externalizes
   configuration by pointing the location key at a rendered file, optionally with a classpath
   fallback as a comma-separated list. **Deployments that relied on the implicit `/tmp/config`
   fallback must now set the location keys explicitly.** Guides, configuration reference and
   bundled template comments updated to match.

### Fixed

1. **CI test stability** - settled a mock-cloud loopback race in the cloud-connector
   ServiceRegistryEdgeTest (test-only; no production code change).

---
## Version 4.8.1, 7/11/2026

Maintenance and quality release: dependency security updates (closes the Jackson dependabot
alert), a stateless random partitioner as the Kafka producer default, the twin-kafka-demo worked
example, retirement of the unused DSA methods, and a repo-wide test-coverage program that brings
the example apps back into the maven reactor. No breaking changes.

### Added

1. **twin-kafka-demo - runnable worked example for the twin-kafka module.** A profile management
   service whose requests enter through HTTP on the on-prem side, cross a dual-cluster bridge
   (pure flow YAML - no bridge code), and are served by a system-of-record on the cloud side, with
   trace and business correlation ids continuous across two Kafka clusters and three apps. The
   topology is deliberately asymmetric - on-prem with a Schema Registry (Confluent JSON Schema
   wire format), cloud with plain JSON bytes - demonstrating the per-cluster-optional registry and
   the decode-and-re-encode bridging rule. One jar, three Spring profiles (rest / bridge / sor),
   with node helpers for topic administration and response observation.
2. **SimpleRandomPartitioner - stateless random distribution as the producer default.** Kafka's
   sticky default partitioner skews low-volume traffic onto a single partition, starving
   multi-instance consumer groups. minimalist-kafka now defaults `partitioner.class` to a perfectly
   stateless uniform-random partitioner (SecureRandom; no per-thread state - virtual thread
   friendly). Explicit-partition records and keyed records (murmur2) keep their existing semantics,
   and a template that sets its own `partitioner.class` wins. The twin-kafka secondary producer and
   the dead-letter writer inherit the default.
3. **Unit tests across the example apps** (rest-spring-3/4-example, scheduler-example, kafka-demo,
   sync-over-async-demo, twin-kafka-demo, lambda-example top-up, pg-example demo-endpoint tests),
   plus branch-coverage tests for cloud-connector, kafka-connector and service-monitor.

### Changed

1. **Example apps rejoined the maven reactor** (nine modules) now that they carry unit tests -
   the reactor build compiles and tests them, and each produces a jacoco report for code quality
   scans. pg-example stays standalone (its tests download an embedded Postgres binary).
2. **Dependency updates:** Jackson core/databind 2.22.1 (fixes the security vulnerability tracked
   by dependabot alert 28, previously advisory-only), log4j2 2.26.1, netty 4.2.16.Final,
   tomcat 11.0.24 (10.1.57 for the Spring Boot 3 line), gson 2.14.0, vertx-core 5.1.4.

### Removed

1. **CryptoApi DSA methods retired** (`generateDsaKey`, `dsaSign`, `dsaVerify`, the DSA-selector
   `getPublic`/`getPrivate` overloads and DSA constants). DSA support existed for historical
   reasons and is unused in production; removing it also removes the SHA256withDSA security
   hotspot at the source. RSA signing/verification and all other crypto functions are unchanged.

---
## Version 4.8.0, 7/10/2026

Feature release: the new twin-kafka module for dual Kafka cluster bridging, configurable trace-id
headers with per-entry overrides for legacy impedance matching, and a hardened business
correlation-id path (model.cid mappings plus a compile-time guard for reserved metadata model keys).
No breaking changes; single-cluster applications and existing configurations work unchanged.

### Added

1. **twin-kafka - dual Kafka cluster support for bridge applications.** A new `system/twin-kafka`
   module on top of minimalist-kafka connects an application to a SECOND Kafka cluster (e.g. on-prem
   Apache Kafka bridging to cloud Confluent Kafka): `secondary.kafka.notification` (full feature
   parity with `simple.kafka.notification`), an optional secondary flow adapter
   (`yaml.secondary.kafka.flow.adapter`), and an optional per-cluster Schema Registry
   (`secondary.schema.registry.url`) - the registry is independent per cluster, so asymmetric
   topologies (one side with a registry, one without) and Kafka-protocol-compatible services such as
   Azure Event Hubs are supported. A bridge is plain flow YAML - consume from one cluster's adapter,
   publish through the other cluster's notification function - with trace and correlation-id
   continuity across both hops. Dead letters from secondary bindings land on the secondary cluster.
   Template defaults align with kafka-standalone's `dual.servers=true` second broker for local
   dual-cluster development. minimalist-kafka gains behavior-preserving reuse seams (template
   location overloads, notification extension accessors, key-prefix schema codec with per-registry
   caches) and remains unchanged for single-cluster use.
2. **Configurable trace-id headers with per-entry overrides.** New globals `http.trace.id.header`
   (default `X-Trace-Id`, previously hard-coded) and `kafka.trace.id.header` (unset by default;
   inbound fallback when no W3C `traceparent` is present, outbound stamped alongside `traceparent`
   for legacy consumers). A rest.yaml endpoint entry or kafka-flow-adapter.yaml consumer binding may
   override the header names with the optional `trace.id.header` / `correlation.id.header` keys -
   impedance matching for pre-existing and third-party systems, with precedence
   per-entry > global > built-in default. The W3C `traceparent` standard always takes precedence for
   the trace-id.

### Changed

1. **Reliable business correlation-id in flows.** Shipped flows map the correlation-id from
   `model.cid` (engine-seeded from the configured header) instead of the raw Kafka record header, so
   an overridden header name (e.g. `X-Correlation-ID`) propagates correctly; the redundant
   header-echo re-capture was removed. `CompileFlows` now rejects any data mapping that would
   overwrite reserved state-machine metadata (`model.cid`, `model.instance`, `model.flow`,
   `model.ttl`) with a precise startup error.
2. Final SonarQube code smells resolved, including IDE-flagged touch-ups across the new modules.

---
## Version 4.7.1, 7/9/2026

Field-driven update for the minimalist-kafka module: OAuth 2.0 authentication for the Schema Registry
protocol and automatic allow-listing of OAuth token endpoint URLs, closing the loose ends found during
the 4.6.3 field deployment. Also resolves the final four SonarQube code smells from the field scan.
No breaking changes.

### Added

1. **Schema Registry OAuth 2.0 (client credentials).** A new `schema-registry.properties` template
   carries the Confluent Schema Registry client configuration, making the Kafka configuration set
   consistent: `kafka-producer.properties` / `kafka-consumer.properties` / `schema-registry.properties`
   (file-then-classpath fallback, `${ENV_VAR:default}` substitution), while `schema.registry.url` stays
   in `application.properties` as the feature switch. Template entries pass verbatim to the Confluent
   client, so bearer auth (`bearer.auth.credentials.source=OAUTHBEARER` with issuer endpoint, client id,
   client secret and scope), optional installation-specific parameters (`bearer.auth.logical.cluster`,
   `bearer.auth.identity.pool.id`), `SASL_OAUTHBEARER_INHERIT`, `STATIC_TOKEN`, basic auth and SSL
   settings work without library changes. The bearer token is cached and refreshed before expiry.
2. **OAuth token URL allow-list automation.** Token endpoint URLs found in any of the three templates
   (`sasl.oauthbearer.token.endpoint.url`, `bearer.auth.issuer.endpoint.url`) are registered on the JVM
   allow-list system property `org.apache.kafka.sasl.oauthbearer.allowed.urls` before client
   construction - merged and deduplicated, never clobbering an operator-set value - removing the manual
   `System.setProperty` workaround previously needed by field applications.

### Changed

1. **Final field-scan code smells resolved.** JUnit 5 lifecycle method visibility, `EtagFile` field
   encapsulation, an intentional-singleton suppression, and IDE-flagged touch ups (`ReentrantLock`
   instead of `synchronized` for virtual-thread friendliness, conditional log arguments, an unused
   constructor, an unnecessary null check).

---
## Version 4.7.0, 7/8/2026

Feature release: the MiniGraph engine gains the `graph.task` skill, so a graph node can invoke any
composable function through its route name. This makes composable functions usable as custom skills
and completes the extension model - built-in skills for zero-code work, `graph.task` for a small
piece of custom business logic, and `graph.extension` for sub-graph/flow orchestration. No breaking
changes; all existing graph models and APIs are unchanged.

### Added

1. **MiniGraph `graph.task` skill.** A Task node with `task=<route>` invokes a composable function
   (a `TypedLambdaFunction` registered with `@PreLoad`) using Event Script style `input[]`/`output[]`
   data mapping. Input mapping supports `*` (merge the mapped value into the request body, applied in
   declaration order), `header.{name}` (set a request header) and composite body keys; the request
   body auto-converts when the function declares a PoJo input. Response body, status and headers land
   at `{node}.result`, `{node}.status` and `{node}.header`. Optional `for_each[]` with `concurrency`
   (1-30, default 3) provides iterative fork-join execution and `exception=<node>` routes failures to
   a handler node; calls are bounded by `model.ttl` (default 30s).
2. **Tutorial 13.** A deployed graph model (`tutorial-13`) and help topics (`help tutorial 13`,
   `describe skill graph.task`) demonstrate the new skill end-to-end with the dev-mode demo function
   `v1.hello.task`.

### Changed

1. **Knowledge-graph documentation and grammar catalog updated for `graph.task`.** The machine-readable
   `minigraph-commands.json` catalog, the skills reference, the command reference and the guide index
   now describe the eight built-in skills; the CI anti-drift gate verifies the catalog stays in sync
   with the shipped help pages.
2. **MiniGraph playground UI bundle refreshed** from the webapp source.

---
## Version 4.6.3, 7/7/2026

Maintenance release: final SonarQube smell cleanup and security-hotspot remediation following the
quality-gate pass in 4.6.2. No behavior changes and no API changes.

### Changed

1. **Remaining code smells resolved with documented suppressions.** Framework singleton classes carry
   `@SuppressWarnings("java:S6548")` with an "Intentional singleton" note; public-field transfer models
   carry `@SuppressWarnings("java:S1104")`. Internal models tightened: `PendingConnection` and
   `PendingRsvp` fields are encapsulated with accessors and `WsMetadata` is now a record (its
   `lastAccess` field was write-only). Test hygiene: JUnit 5 lifecycle method visibility, local-variable
   naming, Java 21 `StringBuilder.repeat`, `assertThrows` lambdas limited to a single throwing call, and
   the standalone `UtilityTest` merged into `UtilityTests`.
2. **Security hotspot removed at the source.** The MiniGraph playground `random` expression function now
   uses `SecureRandom.nextDouble()` instead of `Math.random()` (same `[0,1)` contract). The remaining
   DSA key-generation hotspot in `CryptoApi` is an intentional legacy-interop API surface with no
   internal callers; it is reviewed as safe in the SonarQube dashboard rather than changed in code.

---
## Version 4.6.2, 7/7/2026

Code quality and test coverage release: remediates all SonarQube quality-gate findings on the overall
codebase (1 blocker, 24 critical and 83 major issues plus code smells) and adds unit test suites for the
kafka connector and presence monitor. All refactoring is behavior-preserving; there are no API changes.

### Added

1. **kafka-connector unit tests against an embedded Kafka broker.** The `kafka-standalone` helper is now
   a test-scoped dependency of `kafka-connector`; its MainApplication auto-starts an embedded KRaft broker
   at `127.0.0.1:9092` and the test suite exercises the real connector end-to-end - topic administration
   (create/exists/partitions/list/delete), publish/subscribe for text, map, list and binary payloads,
   embedded event routing with recipient validation, and the user-domain pub/sub (`kafka.pubsub`).
2. **kafka-presence (presence monitor) unit tests.** The executable is booted against a mock cloud
   harness (adapted from service-monitor) covering the `/info`, `/health` and `/livenessprobe` endpoints
   and idempotent re-entry of the main entry point. The placeholder tests (MsgPackTest, ServiceNameTest,
   PoJo) in the kafka-connector and kafka-presence modules were retired in favour of the real suites.

### Changed

1. **SonarQube quality-gate remediation across the codebase.** Behavior-preserving refactoring only:
   cognitive-complexity reduction with extract-method, guard clauses and switch dispatch; re-interruption
   of `InterruptedException` in catch blocks; modern JDK idioms (`Math.clamp`, `computeIfAbsent`,
   `computeIfPresent`, `putIfAbsent`, `Files.deleteIfExists`, enum switch); conditional log arguments;
   private constructors for utility classes; static-field initialization moved out of constructors;
   encapsulated the new trace/correlation fields of `HttpRequestEvent`; unit-test hygiene (blocking-queue
   sleep utility instead of `Thread.sleep`, parameterized tests, removal of redundant `throws` clauses).
   Intentional patterns (stdout log appenders, framework interface contracts) carry targeted suppressions
   with explanatory comments.
2. **kafka-standalone executable jar is renamed with the `-exec` suffix.** The spring-boot repackaged
   (runnable) jar is now `kafka-standalone-<version>-exec.jar` while the main artifact remains a plain
   library jar, so that other modules can use it as a dependency (required by the new kafka-connector
   tests). Local dev scripts should be updated accordingly, e.g.
   `java -jar target/kafka-standalone-4.6.2-exec.jar`. Docs, guides and the kafka-standalone Dockerfile
   have been updated to the new name.

---
## Version 4.6.1, 7/6/2026

Security and maintenance release: remediates OSS dependency vulnerabilities flagged by Snyk static
analysis, adds two opt-in OTLP exporter tunables, and removes the `com.google.protobuf` runtime from the
`opentelemetry-forwarder` module. No breaking changes; the runtime export path is unchanged.

### Security

1. **`reactive-postgres` / `pg-example` — patched the R2DBC PostgreSQL SCRAM dependencies.** Upgraded
   `org.postgresql:r2dbc-postgresql` 1.1.1 → 1.1.2 and pinned `com.ongres.scram:scram-client` /
   `com.ongres.scram:scram-common` to `3.3` as direct dependencies, overriding the vulnerable `3.2` that
   r2dbc-postgresql pulls in transitively (same coordinates and major version, so Maven's nearest-wins
   resolves `3.3` cleanly with no leftover `3.2`).
2. **`opentelemetry-forwarder` — removed the `com.google.protobuf` runtime from the module.** Upgraded the
   OpenTelemetry BOM 1.45.0 → 1.63.0 and dropped the test-scoped `io.opentelemetry.proto:opentelemetry-proto`
   dependency — the only thing pulling in the protobuf-java runtime (retired earlier for a vulnerability with
   no fixed version). `protobuf-java` now resolves on no scope (compile, runtime, or test). The production
   export path was already protobuf-java-free: OpenTelemetry's OTLP/HTTP exporter serializes with its own
   internal marshaler, not protobuf-java.

### Added

1. **`opentelemetry-forwarder` — two new OTLP/HTTP exporter tunables.** `otel.exporter.otlp.compression`
   (`gzip` or `none`, default `none`) gzip-compresses the request body to cut egress bandwidth for high trace
   volumes, and `otel.exporter.otlp.connect.timeout` (milliseconds, default `10000`) bounds the TCP/TLS
   handshake separately from the per-export `otel.exporter.otlp.timeout`. Both support `${ENV:default}`
   substitution and default to the exporter's prior behaviour.

### Changed

1. **`opentelemetry-forwarder` mock collector rewritten to be dependency-free (test scope).**
   `MockOtlpCollector` now decodes the OTLP protobuf payload with a small built-in wire-format reader instead
   of the generated `opentelemetry-proto` classes, so the test harness no longer needs the protobuf runtime.
   Full round-trip coverage — trace/span/parent IDs, span name, and attributes — is retained.

---
## Version 4.6.0, 7/5/2026

### Added

1. **File-backed FIFO overflow buffer for ElasticQueue — now the default store.** A new dependency-free,
   portable, virtual-thread-friendly `FileElasticStore` replaces Berkeley DB as the default per-route reactive
   back-pressure buffer (`elastic.queue.store=file`). It is a per-route sequence of fixed-size, append-only
   segment files (`[4-byte length][payload]`) with immediate O(1) reclamation of fully-consumed segments (no
   compaction, no cleaner thread). Paired with **off-loop dispatch**: when the store is virtual-thread-safe,
   each route's ServiceQueue state machine + blocking spill I/O run on a per-route virtual thread, so a
   disk/OS-flush stall parks that carrier instead of stalling the shared Vert.x event loop. Tunables:
   `elastic.queue.segment.size.bytes` (default 16 MB), `elastic.queue.dispatch.mailbox.size` (default 1024,
   bounded with back-pressure), and `transient.data.store` (tmpfs recommended for latency-sensitive pods). The
   buffer remains transient (wiped on restart).
2. **`benchmark/benchmark-reporter`** — a self-contained, single-JVM end-to-end performance harness that drives
   an echo service via RPC (closed-loop) and callback (open-loop, the path that exercises the ElasticQueue),
   plus a mixed-workload latency-isolation probe, and writes a self-contained HTML report (inline SVG latency
   histogram + percentile plot + environment metadata). It runs anywhere a JRE does — a real deployed
   environment or a benchmark pipeline — and records the active store so `file` and `bdb` can be A/B'd. A
   committed file-vs-bdb reference analysis lives under `benchmark/benchmark-reporter/analysis/`.

### Changed

1. **ElasticQueue is now a pluggable store, defaulting to `file` (was Berkeley DB).** `ElasticQueue` became a
   thin facade over an `ElasticStore` strategy selected by `elastic.queue.store` (`file` default, `bdb`
   fallback). ServiceQueue derives its dispatch mode from the store — `file` runs off the event loop on a
   per-route virtual thread, `bdb` runs inline on the loop — so the single knob picks a safe (store, dispatch)
   pairing and the unsafe virtual-thread + BDB combination is unreachable by construction. Rationale: Berkeley
   DB's internal synchronized/latches stall the shared event loop during housekeeping and pin virtual-thread
   carriers under load; the file store removes both, and is portable and dependency-free. **Berkeley DB
   remains fully supported as a one-flag fallback** (`elastic.queue.store=bdb`) — existing installations can
   opt back at any time, with no data migration (the buffer is transient). The `elastic.queue.cleanup` task is
   now annotated `@KernelThreadRunner` so its heavy BDB work runs on a kernel thread and never pins a
   virtual-thread carrier.

### Fixed

1. **File-store production hardening.** The off-loop dispatch mailbox is bounded and applies back-pressure when
   full instead of growing the heap without bound; open file descriptors are bounded to O(1) (only the write
   tail and read head stay open, sealed segments reopen on demand); crash/stale spill directories are handled
   on startup (RUNNING marker + keepalive, plus conservative removal of stale per-origin stores that still
   contain segment files); and the peek cache is reset on close/reuse in both the file and BDB stores.

---
## Version 4.5.0, 6/25/2026

### Added

1. W3C OpenTelemetry distributed tracing across all three layers (Platform Core, Event Script, MiniGraph):
   every function carries a 16-hex `span_id` + `parent_span_id` propagated end-to-end, plus a new
   `extensions/opentelemetry-forwarder` module that exports completed traces via OTLP/HTTP.
2. New `system/minimalist-kafka` library — reusable Kafka building blocks: a drop-n-forget Kafka
   notification function (`simple.kafka.notification`) and a Kafka Flow Adapter that routes each topic
   into an Event Script flow (one consumer thread per topic; at-least-once via commit-after-process),
   with W3C trace context propagated across the Kafka hops. Includes opt-in Confluent Schema Registry
   integration (`schema.registry.url`) for **JSON Schema and Avro** — see "Removed" below for Protobuf.
3. New `extensions/sync-over-async` extension — exposes synchronous REST semantics over asynchronous
   Kafka processing across horizontally scaled pods, using Redis to carry the cross-pod return route.

### Removed

1. **Protobuf support was removed from `minimalist-kafka`'s Schema Registry integration before this
   release**, i.e. it never shipped. It was implemented and demoed in an earlier development phase, but
   Confluent's `kafka-protobuf-provider` depends on `com.squareup.wire:wire-runtime-jvm`, a **discontinued**
   artifact carrying an unpatched denial-of-service CVE (CVE-2026-45799 / GHSA-7xpr-hc2w-34m9) with no fix
   available in that coordinate — Wire's maintainers will not patch it, and Confluent has not adopted the
   renamed `wire-runtime` replacement as of `kafka-protobuf-provider:8.3.0`. Shipping it would fail our
   security gate. **JSON Schema and Avro are unaffected and fully supported.** This is tracked as a backlog
   item, to be re-wired once Confluent moves to the patched coordinate, or sooner for a specific field
   installation that explicitly needs Protobuf and accepts the residual risk. See the
   [Kafka Flow Adapter guide](docs/guides/minimalist-kafka.md#schema) for detail.
2. **`trace.http.header` and `trace.http.legacy.header.enabled` configuration parameters were removed.**
   Before OpenTelemetry support, `X-Correlation-Id` was mistakenly allowed to double as a trace ID via
   `trace.http.header`; that conflation is retired. Use `X-Trace-Id` / W3C `traceparent` for the trace ID,
   and `http.correlation.id.header` for the correlation-id.

### Changed

1. **Tracing/correlation cleanup (breaking, pre-release).** The trace ID now travels only as the
   `X-Trace-Id` header and the W3C `traceparent` header (traceId + spanId). The framework no longer
   **echoes** the trace ID — or the correlation-id — back to the HTTP client. `X-Correlation-Id` is now
   strictly the **business correlation-id**, not a trace-ID fallback.
2. **Correlation-id is propagated end-to-end.** It is captured at the edge (HTTP or Kafka), preserved as the
   flow's `model.cid` (distinct from the internal reply-routing id), and exposed to every function as the
   read-only `my_correlation_id` header (`PostOffice.getMyCorrelationId()`). Every `PostOffice`
   send/RPC/broadcast now carries it to the next touch point automatically (the same way the trace context is
   carried), so it follows the whole call graph — in-memory, across the cross-instance event-over-HTTP hop,
   and into downstream systems: `simple.kafka.notification` stamps it on the outbound Kafka message and
   `AsyncHttpClient` emits it as the configured HTTP header on downstream calls. The header name is
   configurable: `http.correlation.id.header` (default `X-Correlation-Id`) and `kafka.correlation.id.header`
   (default `cid`). A fresh dash-less UUID is generated when none is supplied upstream.

---
## Version 4.4.11, 5/29/2026

### Added

1. Enhanced collaboration feature for user/user and user/AI such that a user can subscribe
   to another user's session. Both users can use AI to assist creation/update of a graph model.
2. Housekeeper for MiniGraph Playground to clean up expired temporary graphs.

### Removed

N/A

### Changed

1. Update MiniGraph tutorial 5 with correct CURL command example
2. Replace Google Guava Cache with Cafferine Cache

---
## Version 4.4.10, 5/7/2026

### Added

1. Companion endpoint for MiniGraph-Playground-Engine to support use of an AI assistant to collaborate with user
2. Default configuration files of presence.properties and kafka.properties in kafka-connector
   so that connector can start when user application does not provide them.

### Removed

N/A

### Changed

OSS update - spring boot version 3.5.14 and 4.0.6, netty version 4.2.13.Final, tomcat 10.1.55 and 11.0.22

---
## Version 4.4.9, 4/24/2026

### Added

N/A

### Removed

N/A

### Changed

1. For performance improvement, use new virtual threads to handle HTTP response stream in AsyncHttpClient.
2. OSS update - vertx version 5.0.11, spring reactor-bom version 2025.0.5

---
## Version 4.4.8, 4/16/2026

### Added

1. Added keywords "NEXT" and "DELAY" to graph.math and graph.js statement processing in MiniGraph
2. Support of custom exception handler in MiniGraph
3. Graph traversal loop detection
4. Tutorial 12 and 13
5. Unit tests to cover all tutorial 1 to 13

### Removed

The "live" parameter for "dry-run" of graph model is no longer relevant after code refactoring

### Changed

1. Streamlined graph.math, graph.js, graph.api.fetcher and graph.extension
2. Update bouncy-castle bcpkix-jdk18on to version 1.84 for certificate tests in platform-core

---
## Version 4.4.7, 4/14/2026

### Added

Added Island node in tutorials

### Removed

N/A

### Changed

1. Updated MiniGraph Playground UI with directional arrows to represent relationships
2. Added Locale.US in the parsing of floating point numbers in telemetry to preserve behavior
   for deployments in other geographies without overriding locale at JVM level

---
## Version 4.4.6, 4/13/2026

### Added

Tutorial 10 and 11

### Removed

N/A

### Changed

Merged latest UI features in MiniGraph Playground

---
## Version 4.4.5, 4/10/2026

### Added

1. For-each's "begin-End" section wrapper in graph.math and graph.js of MiniGraph playground engine
2. conditional index.html home page processing for minigraph playground engine
3. tutorial 6 to 9 in MiniGraph Playground

### Removed

N/A

### Changed

1. Promote minigraph-playground-engine from "extensions" to "system"
2. Support "OptionalService" annotation in FetcherFeature in MiniGraph playground
3. OSS update: spring boot 4.0.5 and 3.5.13, log4j2 2.25.4, tomcat 10.1.54 and 11.0.21

---
## Version 4.4.4, 4/7/2026

### Added

Tutorial 6 of MiniGraph Playground

### Removed

N/A

### Changed

1. Log stacktrace when EventScriptManager cannot process an event
2. Bugfix for mapping null to boolean value for a model variable. Since version 4.4.1, a side effect
   was introduced to disable "null to boolean" conversion when the left-hand-side key exists with
   a null value.

This release restores the original behavior for "null to boolean" conversion.
This is illustrated in the following input data mapping:

```
- input:
   # left-hand-side does not exist
   - 'model.nothing -> model.null_is_true:boolean(null=true)'
   # left-hand-side exists with null value
   - 'input.body.number -> model.null_is_false:boolean(null=false)'
```

---
## Version 4.4.3, 4/2/2026

### Added

Tutorials 2 to 5 of MiniGraph Playground

### Removed

Remove sample kafka.properties from main/resources folder in cloud-connector and kafka-connector

### Changed

1. Improved MiniGraph's export root node name validation
2. Updated documentation for Active Knowledge Graph (Chapter 4 of developer guide)

---
## Version 4.4.2, 3/31/2026

### Added

N/A

### Removed

N/A

### Changed

Update nullTransportTest in Event Script Engine to avoid false positive in Snyk static code analysis

---
## Version 4.4.1, 3/30/2026

### Added

N/A

### Removed

N/A

### Changed

1. Update platform-core's deepCopy method to support cloning null values
2. Enhance event-script-engine's input/output data mapping to allow mapping null values to model and input

---
## Version 4.4.0, 3/26/2026

### Added

1. 'seen' command in MiniGraph Playground UI to display nodes that have been executed
2. 'reset' command in graph.math and graph.js skill modules in MiniGraph Playground to
   support advanced use cases that execute a node more than once
3. Include extension / data dictionary name in error response when extension or fetcher fails
4. Support Spring Boot versions 3 and 4 by adding a rest-spring-4 library and
   rest-spring-4-example template

### Removed

N/A

### Changed

OSS update:

1. Spring Boot 3.5.12 and 4.0.4
2. Vertx 5.0.9
3. Netty 4.2.12.Final
4. Kafka client 4.2.0
5. Reactor-BOM 2025.0.4
6. JSON-Path 3.0.0
7. jUnit-bom 6.0.3

---
## Version 4.3.84, 3/25/2026

### Added

1. Support "flow" as one kind of extensions in MiniGraph extension skill module
2. For the platform-core, it can select virtual or kernel thread to process Mono/Flux responses
   from a composable function. i.e. When a function uses kernel resource, it Mono/Flux response
   will be subscribed using a kernel thread.

### Removed

N/A

### Changed

Annotate trace information of MiniGraph execution with node-name and essential metadata

---
## Version 4.3.83, 3/24/2026

### Added

N/A

### Removed

Data dictionary extension and example subprojects are retired. The Data dictionary feature
has been ported to the MiniGraph Playground Engine and Example projects.

### Changed

Graph Traveler refactored to be consistent with Graph Executor using event-driven design
so that dry-run in Playground mimics exactly the same behavior as deployed graph execution.

---
## Version 4.3.82, 3/23/2026

### Added

1. Type conversion for "graph.js" embedded JavaScript engine
2. "For each" iterative processing of statement block in both JS and Math skill modules

### Removed

N/A

### Changed

N/A

---
## Version 4.3.81, 3/21/2026

### Added

N/A

### Removed

N/A

### Changed

Bugfix for "has-seen" protocol in graph traversal of Graph Executor

---
## Version 4.3.80, 3/20/2026

### Added

N/A

### Removed

N/A

### Changed

1. Refactor GraphExecutor to be an EventInterceptor and the executeSkill method to be event-driven
2. Improve plugin f:includes() to support list
3. In addition to boolean operators, detect the "@" comparison operator in JSON-Path query so
   variable substitution can be properly handled
4. Simplify MiniGraph's internal representation of adjacent nodes
5. Improved validation of right-hand-side for input/output data-mapping for Graph Traveler and Executor

---
## Version 4.3.79, 3/19/2026

### Added

Plugins f:includes(), f:startsWith(), f:endsWith()

### Removed

N/A

### Changed

N/A

---
## Version 4.3.78, 3/19/2026

### Added

N/A

### Removed

N/A

### Changed

1. Conditionally set Gson's null transport using parameter "serializer.null.transport"
2. Print unit test status for Playground websocket client tests

---
## Version 4.3.77, 3/18/2026

### Added

1. Variable substitution for data dictionary, provider and fetcher in
   MiniGraph Playground and Execution engine.
2. REST endpoint for UI to download larger JSON payload of 62 KB or more.
3. Parameter "serializer.null.transport=true" to enable transport of null values
   over events. Default value is false.

### Removed

N/A

### Changed

Improved parser for data mapping in data dictionary, provider, fetcher to avoid
edge case of mixing JSON-Path left-hand-side value and the MAP_TO assignment indicator.

---
## Version 4.3.76, 3/17/2026

### Added

new plugins (f:parseDate and f:parseDateTime)

### Removed

N/A

### Changed

Updated f:validate() plugin with keyword 'evaluate' so that we can configure
the plugin to return true or false instead of throwing an exception

---
## Version 4.3.75, 3/16/2026

### Added

1. new "app.env=dev" parameter in application.properties for minigraph-playground engine
   so that self-service can be disabled when deployed to production.
2. upload "mock input" for minigraph-playground so that a larger JSON payload can be used
   as mock input data.

### Removed

N/A

### Changed

N/A

---
## Version 4.3.74, 3/15/2026

### Added

New plugins f:validate() for simple field validation and f:now() for current date/time.

f:validate() is a light-weight alternative for JSON schema validation.

### Removed

N/A

### Changed

1. Propagate TTL from REST endpoint to a flow and from a parent flow to a subflow
2. MiniGraph extension skill enhanced to support the "for_each" syntax similar to the fetcher skill
3. Extension mapping supports both input and output data mapping
4. Improved "edit node" feature to display statements in their orginal creation order

---
## Version 4.3.73, 3/11/2026

### Added

N/A

### Removed

N/A

### Changed

1. Allow output mapping in data dictionary and fetcher to support Event Script syntax of constants and plugins
2. Support optional input parameters for data dictionary

---
## Version 4.3.72, 3/11/2026

### Added

new Event Script's plugin "f:defaultValue(original, default)"

### Removed

N/A

### Changed

For minigraph-playground, clear fetcher's temp parameter buffer after each request to ensure correct
response caching behavior.

---
## Version 4.3.71, 3/10/2026

### Added

MiniGraph Playground documentation (executive summary and developer guide)

### Removed

N/A

### Changed

Improved minigraph-playground graph instance cache

---
## Version 4.3.70, 3/9/2026

### Added

1. MiniGraph Playground engine and example.
2. An event script plugin "f:uniqueSet()" is available to remove duplicated entries in a list.

For consistency, the new Playground unifies the MiniGraph active knowledge graph and
Data Dictionary/Provider/API Fetcher into a single framework. The JSON-Path playground feature
is also included.

### Deprecated

Data dictionary framework is replaced by the MiniGraph Playground that applies data dictionary
using knowledge graph technology. This module will be removed in future version 4.4.0 release.

### Changed

Automatic payload segmentation for websocket outgoing messages that are over 64 KB.

---
## Version 4.3.69, 2/23/2026

### Added

Support "end" node in mini-graph

### Removed

N/A

### Changed

1. Support both List and Map in websocket outgoing messages
2. Improved data provider configuration management with support of constants and plugins in LHS

---
## Version 4.3.68, 2/18/2026

### Added

N/A

### Removed

Suppress response data mapping exception in data dictionary processing so that it can return
null to the calling application

### Changed

1. Enforce that TTL for FluxPublisher and FluxConsumer must be larger than 500 ms.
   Otherwise, a default value of 10 seconds will be applied.
2. OSS update - reactor-netty-http version 1.3.3 fetched by reactor-bom 2025.0.3
   to ensure pairing with netty 4.2.10.Final.
3. OSS update - spring boot 3.5.11

---
## Version 4.3.67, 2/18/2026

### Added

N/A

### Removed

N/A

### Changed

Updated OSS

1. tomcat 10.1.52
2. netty 4.2.10.Final
3. vertx 5.0.8

---
## Version 4.3.66, 2/18/2026

### Added

Adjust internal cache within a question of a sequence of API calls to detect the
cached response is correlated to the input parameters.

### Removed

N/A

### Changed

N/A

---
## Version 4.3.65, 2/17/2026

### Added

Support of default value in an input parameter of a data dictionary item.

### Removed

N/A

### Changed

N/A

---
## Version 4.3.64, 2/11/2026

### Added

1. UpdateListOfMap plugin in event-script-engine to merge additional data
   of prior ListOfMap result to address side effect of JSON-Path search
2. RemoveKey plugin in event-script-engine to remove a key from a map or from a list of maps
3. Pre-built UI app for json-path-playground

### Removed

N/A

### Changed

1. Bugfix to avoid racing condition in HTTP response housekeeping
2. Naming convention for data dictionary query method to use hyphen instead of underscore
3. Updated ListOfMap to support one or more list of maps to be merged together

---
## Version 4.3.63, 2/10/2026

### Added

Default data provider configuration `provider.default` in application.properties
for data-dictionary-query module

### Removed

N/A

### Changed

1. Improved ListOfMap plugin for event-script-engine
2. AsyncHttpClient supports setting maximum header size up to 16 KB

---
## Version 4.3.62, 2/9/2026

### Added

N/A

### Removed

N/A

### Changed

1. Bugfix for QuestionSpecsLoader in data-dictionary-query module.
   Refactored validation logic for the "for_each" entry in a complex question.
2. Support output mapping of headers in data-dictionary-query module.

---
## Version 4.3.61, 2/7/2026

### Added

1. `listOfMap(map, label)` plugin for event script
2. Root node feature added to MiniGraph
3. getLhsOrConstant() method in event-script-engine's helper function
4. optional `oversize.http.response.header` parameter in application.properties

### Removed

N/A

### Changed

1. Reject JSON/XML input in JSON-Path playground when payload > 64,000 characters
2. Update CompileFlows and TaskExecutor to allow execution of event script plugins in LHS
   of input and output mapping entries

---
## Version 4.3.60, 2/5/2026

### Added

1. Worked example in Unit Test to demonstrate "nested questions" in the data-dictionary-query project.
2. For consistency, enforce data dictionary syntax for output data mapping in
   the Data Dictionary Query project. Incoming request will be rejected if RHS is not given. 

### Removed

N/A

### Changed

Improved environment variable parsing algorithm in ConfigReader and Utility.
Support nested parameters inside default value of an environment variable.

---
## Version 4.3.59, 2/4/2026

### Added

Enhanced wildcard support for input data mapping in event script.
This allows the mapping of an object to be the whole input to a task.

Earlier wildcard `input.body -> *` is supported when the left-hand-side is a Map.
This version supports List and primitives.

### Removed

N/A

### Changed

Chapter 4 (Event Script Syntax) of the Developer Guide is updated accordingly.

---
## Version 4.3.58, 2/4/2026

### Added

Data Dictionary Query Method

### Removed

N/A

### Changed

1. Bugfix to obtain version information from META-INF/MANIFEST.MF resource file
2. Replace "synchronized" keyword with ReentrantLock

---
## Version 4.3.57, 2/1/2026

### Added

1. DataMappingHelper class added to event-script-engine
2. added flow metadata 'model.ttl' (flow TTL in milliseconds)

### Removed

1. Adjustment for redundant "body." namespace from parent flow to a subflow is no longer required
2. The jsonpath() syntax is replaced with native JSON-Path command syntax in left hand side
   of I/O data mapping

### Changed

1. Refactored CompileFlows and TaskExecutor to use DataMapperHelper
2. Spring Boot to version 3.5.10
3. reactor-bom to version 2025.0.2
4. Junit-bom to version 6.0.2

---
## Version 4.3.56, 1/26/2026

### Added

SQL batch method in PgRequest wrapper in reactive-postgres subproject

### Removed

N/A

### Changed

Bugfix: Suppress printing of event flow summary via Telemetry when tracing is disabled for an
        event trigger. e.g. the trigger may come from a REST endpoint where tracing=false
        in rest.yaml

---
## Version 4.3.55, 1/24/2026

### Added

Pre-processing of parameters with list values for positional parameters in reactive-postgres,
making use of list values consistent for both named and positional parameter methods.

### Removed

N/A

### Changed

Refactor reactive-postgres project by moving list value processing logic from PgRequest to the
base class of SqlPreparedStatement class so that it can be used to extend future DB libraries. 

---
## Version 4.3.54, 1/22/2026

### Added

1. getSimpleType() method in EventEnvelope for easy comparison with class's simple name
2. pre-processing of parameters with list values for named parameters in reactive-postgres

### Removed

N/A

### Changed

N/A

---
## Version 4.3.53, 1/18/2026

### Added

Support of SQL transaction in "reactive-postgres" extension.
This allows a set of SQL statements to be executed together as a single transaction.
Any exception would result in an automatic rollback operation.

### Removed

N/A

### Changed

Upgrade Vertx-Core to version 5.0.7 due to security vulnerability in version 5.0.6.

---
## Version 4.3.52, 1/14/2026

### Added

JSON-Path playground project in the "extensions" folder

### Removed

N/A

### Changed

N/A

---
## Version 4.3.51, 1/9/2026

### Added

1. Support of JSON-Path in MultiLevelMap's getElement method
2. Add "jsonpath(path)" feature in event script's left-hand-side for input/output data mapping 

### Removed

N/A

### Changed

N/A

---
## Version 4.3.50, 1/8/2026

### Added

N/A

### Removed

As per Snyk scan recommendation, remove the restoreBodyAsBody() method from EventEnvelope
to avoid potential security vulnerability caused by automated class restoration.

To restore body to PoJo, the application can compare the classname transported by the
event to a pre-defined class before restoring a PoJo. This eliminates the chance
of arbitrary PoJo restoration.

This is demonstrated in the reactive-postgres subproject.

### Changed

Unit tests associated with the restoreBodyAsPoJo feature.

---
## Version 4.3.49, 1/7/2026

### Added

1. New "spring.component.scan" added to RestServer annotation for Spring to scan components
2. PoJo object restoration is restricted to approved packages in "web.component.scan"
   parameter only 

### Removed

N/A

### Changed

AppStart will execute only once so that there is no need to protect it from multiple
invocation in unit tests.

---
## Version 4.3.48, 1/7/2026

### Added

N/A

### Removed

N/A

### Changed

Bugfix - WorkerHandler in platform-core updated to catch unexpected exception in
input payload processing.

---
## Version 4.3.47, 1/6/2026

### Added

Reactive PostGreSQL R2DBC library in the "extensions" folder and a sample pg-example in the
examples subproject folder.

### Removed

N/A

### Changed

1. Refactored WebLoader class to satisfy SonarQube complexity requirement
2. Update msgPack to version 0.9.11 to address a reported security vulnerability
3. Update asm to version 9.9.1
4. SimplePluginLoader - load plugin classes using getResourceAsStream() instead of
   getSystemResourceAsStream(). The latter fails to read data class streams from
   a packaged JAR file built by the Spring Boot packager.

---
## Version 4.3.46, 12/30/2025

### Added

Added a slf4j bridge for apache common logging for improved compatibility with other frameworks.

```xml
<dependency>
    <groupId>org.slf4j</groupId>
    <artifactId>jcl-over-slf4j</artifactId>
</dependency>
```

### Removed

N/A

### Changed

Simplify "restoreBodyAsPoJo()" method in EventEnvelope

---
## Version 4.3.45, 12/29/2025

### Added

N/A

### Removed

Remove outdated documentation that refers to KotlinLambdaFunction

### Changed

Enhanced interoperability with legacy Mercury version 2 and 3 for PoJo class name transport

---
## Version 4.3.44, 12/27/2025

### Added

N/A

### Removed

N/A

### Changed

Earlier a time stamp is assumed to be a UTC time when time zone information is not given.
i.e. assume to be "+0000" or "Z". This would create incorrect time when converting between
LocalDateTime and Date objects.

This release corrects this in the Utility class as follows:

If time zone suffix is not given in a timestamp, the serializer will assume it
to be a local date time and convert accordingly.

---
## Version 4.3.43, 12/26/2025

### Added

N/A

### Removed

N/A

### Changed

1. AsyncHttpResponse returns empty list when Flex object is empty
2. Update year to 2026 in copyright notice

---
## Version 4.3.42, 12/25/2025

### Added

Support OffsetDateTime (database data type TIMESTAMPTZ) in SimpleMapper

### Removed

N/A

### Changed

1. Minor refactoring to satisfy SonarQube complexity rule
2. Remove unused imports and local variables
3. Log warning when a stream expires

---
## Version 4.3.41, 12/24/2025

### Added

N/A

### Removed

N/A

### Changed

1. Bugfix for AsyncHttpResponse to catch runtime exception from a Flux response
2. Print Flux stream creation and closure events in debug mode to reduce log volume

---
## Version 4.3.40, 12/22/2025

### Added

restoreBodyAsPoJo() method added to EventEnvelope for best effort restoration of
original PoJo.

### Removed

N/A

### Changed

N/A

---
## Version 4.3.39, 12/20/2025

### Added

N/A

### Removed

N/A

### Changed

Update OSS version for apache log4j2 to 2.25.3 using pom.xml's properties

---
## Version 4.3.38, 12/18/2025

### Added

N/A

### Removed

N/A

### Changed

Sync up to Netty 4.2.9.Final due to security vulnerability in version 4.2.8.Final and earlier:
CRLF Injection vulnerability in io.netty.handler.codec.http.HttpRequestEncoder (CVE-2025-67735)

Update OSS versions:

1. Spring Boot 3.5.9
2. Netty 4.2.9.Final
3. Gson 2.13.2
4. Guava 33.5.0-jre
5. Reactor-bom 2025.0.1
6. Vertx 5.0.6
7. Kafka-client 4.1.1

---
## Version 4.3.37, 12/17/2025

### Added

1. AsyncHttpClient supports path parameter rendering of URI. e.g. /api/book/{id}
2. AsyncHttpRequest supports bulk setting of path and query parameters
3. Thread safety mechanism for input/output data mapping when updating a parent state machine
   in a subflow.

### Removed

N/A

### Changed

Enhance dynamic-fork-n-join to make the ".ITEM" and ".INDEX" computed values behaving almost
like a regular model variable.

---
## Version 4.3.36, 12/15/2025

### Added

Simple Plugin feature for input data mapping

### Removed

N/A

### Changed

N/A

---

## Version 4.3.35, 12/15/2025

### Added

Thread safety mechanism for input/output data mapping per event flow instance

### Removed

Redundant thread wrapper for task executor and virtual thread warm-up counter

### Changed

N/A

---
## Version 4.3.34, 12/13/2025

### Added

N/A

### Removed

N/A

### Changed

*Bug fix* for AsyncHttpResponse to render Flux response from a service that
returns a list of map (key-values). The correct behavior is to return a list of maps
instead of an empty map.

Earlier versions assume that a streaming HTTP response contains only bytes or text.
This version supports streaming of maps that originated from a service returning
a Flux object of PoJos or Maps.

e.g. HTTP response of `Flux<PoJo>` originated from a Spring R2DBC repository service.

---
## Version 4.3.33, 12/10/2025

### Added

1. add `isContentLengthDefined()` method to AsyncHttpRequest
2. new parameter "skip.rpc.tracing" to tell the system to skip tracing for certain
   RPC calls. Default is "skip.rpc.tracing=async.http.request" in application.properties
   This feature allows unit tests to measure HTTP RPC calls performance.

### Removed

N/A

### Changed

Updated AsyncHttpClient to support setting content-length of zero for PUT, POST and PATCH
methods

---
## Version 4.3.32, 12/9/2025

### Added

N/A

### Removed

1. For consistency, retire minimalist HTTP server and use REST automation instead
2. Remove dependency of org.lz4:lz4-java from apache's kafka-clients
   due to security vulnerabilities reported for current version 1.8.1

### Changed

Load default rest endpoints for actuator services when rest.yaml is not provided

---
## Version 4.3.31, 12/9/2025

### Added

leader election protocol in mini-scheduler for backward compatibility to
replace the simple-scheduler extension project

### Removed

simple-scheduler extension project

### Changed

Explicitly release state machine for a flow instance to improve GC efficiency

---
## Version 4.3.30, 12/7/2025

### Added

Scheduler-example app to illustrate the use of the mini-scheduler

### Removed

N/A

### Changed

1. Improved mini-scheduler
2. Update Spring Boot parent to version 3.5.8

---
## Version 4.3.29, 11/16/2025

### Added

N/A

### Removed

N/A

### Changed

Update name syntax for alias, type and property key for in-memory property graph to
disallow the use of "." (period or dot character) since "." is used to denote a
composite key.

---
## Version 4.3.28, 11/12/2025

This is a bugfix release to unify the data mapping behavior of regular task and subflow.

For backward compatibility, deprecated syntax will be accepted with a warning log message
during the event script compilation phase.

### Added

N/A

### Removed

N/A

### Changed

*Bugfix*: The input data mapping behavior for regular task and subflow was inconsistent.
Earlier, subflow's input data mapping requires the user to add a "body" namespace.

This release makes subflow executes like a regular task so that the input payload
can be mapped to the input argument of the first task of a subflow without requiring
a redundant "body" namespace.

Input headers (namespace input.header) are also mapped correctly to the first task
of a subflow.

Updated unit tests to demonstrate the consistent input data mapping behavior for subflows.

Chapter 4 of developer guide is also updated.

---
## Version 4.3.27, 11/11/2025

### Added

Improved "external state machine" example in the unit test section
of event-script-engine module.

It illustrates using an external state machine to accumulate result sets
of concurrent worker instances without racing condition.

### Removed

N/A

### Changed

Minor update to the handling of dynamic fork-n-join use case.

---
## Version 4.3.26, 11/7/2025

### Added

Import and export methods for an in-memory property graph

### Removed

N/A

### Changed

N/A

---
## Version 4.3.25, 11/4/2025

### Added

1. Minimalist property graph ("mini-graph") implemented as a fast in-memory knowledge graph.
2. Mini-scheduler module with simple user defined clustering feature.
3. Chapter-10 (mini-graph) in developer's guide.

### Removed

N/A

### Changed

OSS updates:

1. spring boot 3.5.7
2. vertx 5.0.5
3. classgraph 4.8.184
4. reactor-bom 2024.0.11
5. netty 4.2.7.Final
6. quartz 2.5.1
7. junit-bom 6.0.1
8. bouncycastle 1.82

---
## Version 4.3.24, 10/9/2025

### Added

new deepCopy method in platform-core's Utility class to perform recursive copy of lists and maps.

### Removed

N/A

### Changed

updated event-script-engine's TaskExecutor to perform deep copy of list and map when the target of
input/output data mapping is a model variable. This allows a model variable with complex data structure
to be copied by content instead of by "reference".

---
## Version 4.3.23, 10/6/2025

### Added

State machine monitor feature in EventScriptMock class

Updated MultiLevelMap to support a new "getElements" method to retrieve elements using
wildcard index "*".

### Removed

N/A

### Changed

OSS update:

1. spring boot version 3.5.6
2. vertx version 5.0.4
3. netty version 4.2.6.Final

---
## Version 4.3.22, 9/28/2025

### Added

Add envInstances parameter in no.op and resilience.handler to allow developer to override
the default maximum worker instance count.

### Removed

N/A

### Changed

N/A

---
## Version 4.3.21, 8/30/2025

### Added

Enable connection timeout in AsyncHttpClient with a new parameter in application.properties
to support fail-fast when making HTTP requests.

http.client.connection.timeout (default value of 5000, unit in milliseconds)

### Removed

N/A

### Changed

N/A

---
## Version 4.3.20, 8/28/2025

### Added

1. `error.task` in the error namespace to map to the original task that throws exception
2. `@retry` keyword in the first next task list in an exception handler tells the system to
   automatically resolve the original task.

### Removed

N/A

### Changed

Chapter 4 of the Developer Guide updated for the new feature for error handling

---
## Version 4.3.19, 8/27/2025

### Added

Performance metrics for each task in the end-of-flow report

### Removed

N/A

### Changed

1. move "NoOp" composable function from event-script-engine to platform-core
2. adjust concurrency for no op, actuator service, event over http, resilience handler and simple exception handler
3. virtual thread optimization runs at application start-up phase

---
## Version 4.3.18, 8/26/2025

### Added

N/A

### Removed

N/A

### Changed

Streamlined subflow routing in TaskExecutor of the event-script-engine.
Changed subflow RPC call to asynchronous callback for performance optimization.

---
## Version 4.3.17, 8/22/2025

### Added

Validation logic to filter out CR/LF for headers, cookies and session info when creating
an AsyncHttpRequest from a map. For example, when using the "AsyncHttpClient
by configuration" method, the AsyncHttpRequest is created by a map of key-values.
The additional validation prevents creating headers and cookies with CR/LF accidentially.

### Removed

N/A

### Changed

N/A

---
## Version 4.3.16, 8/21/2025

### Added

log4j2.xml in standalone-kafka-server to reduce logging noise

### Removed

Update standalone-kafka-server's pom.xml for unused dependencies:

1. apache commons-beanutils
2. apache commons-digester
3. apache commons-logging

### Changed

Update OSS versions:

1. Spring Boot 3.5.5
2. Kafka client and server 4.0.0
3. Gson 2.13.1
4. junit-bom 5.13.4

---
## Version 4.3.15, 8/20/2025

### Added

1. CR/LF are filtered as a space in the EventEnvelope's setHeader and EventEmitter's asEnvelope methods
2. Avoid "path traversal" attack by rejecting relative parent file path in configuration

### Removed

N/A

### Changed

N/A

---
## Version 4.3.14, 8/19/2025

### Added

To reduce ambiguity in event script configuration, created an alias for `model.parent.` namespace as `model.root.`

The alias is implemented using a memory reference for lowest memory and processing overheads.

### Removed

N/A

### Changed

CompileFlows and TaskExecutor classes are updated to support the `model.root.` namespace alias.

---
## Version 4.3.13, 8/16/2025

### Added

1. Reactor HttpClient
2. Support the use of different upload tags for multipart file upload
3. "content-length" HTTP header integrity protection logic added

### Removed

1. Vertx HttpClient
2. OutputStreamQueue class

### Changed

1. Update AsyncHttpClient to change from Vertx to Reactor HttpClient
2. Change the concurrency of AsyncHttpClient and TemporaryIndex to 500, matching the underlying HTTP client's connection pool
3. Upgrade reactor-bom to version 2024.0.9 that fetches reactor-netty-core version 1.2.9
4. Upgrade netty to version 4.2.4.Final

---
## Version 4.3.12, 8/11/2025

### Added

N/A

### Removed

Content-length is not required to be set when uploading multiple files using multipart/form-data protocol.

### Changed

N/A

---
## Version 4.3.11, 8/11/2025

### Added

N/A

### Removed

N/A

### Changed

Bug fix:

1. Environment variable resolution in the "load" method of the ConfigReader class.
2. Updated model variable string substitution to pass through non-model text.

---
## Version 4.3.10, 8/7/2025

### Added

Support runtime string substitution using a model variable

### Removed

N/A

### Changed

ConfigReader refactored to reduce code complexity to 15 or less as per SonarQube's requirement

---
## Version 4.3.9, 8/6/2025

### Added

Support multipart upload for one or more files in both AsyncHttpClient and reactive HTTP server.

### Removed

N/A

### Changed

OSS updates:

1. Spring Boot parent version 3.5.4
2. Classgraph version 4.8.181
3. Vertx version 5.0.2

---
## Version 4.3.8, 7/29/2025

### Added

1. Static methods in EventEnvelope and PostOffice to instantiate new objects
2. option to render input file content as "json"

### Removed

N/A

### Changed

N/A

---
## Version 4.3.7, 7/26/2025

### Added

N/A

### Removed

N/A

### Changed

1. Refactor event-script-engine to comply with SonarQube's code complexity requirement of 15 or less
2. Rename DistributedTrace class to "Telemetry" for compatibility with node.js version

---
## Version 4.3.6, 7/23/2025

### Added

new "eRequest" APIs for EventEmitter and PostOffice

### Removed

N/A

### Changed

1. restore original return type of java.util.concurrent.Future for the "request" APIs
   that in turns call the new "eRequest" APIs
2. Update netty to version 4.2.3.Final

---
## Version 4.3.5, 7/22/2025

### Added

Support 2nd Kafka server in the kafka-standalone subproject.

### Removed

N/A

### Changed

1. Refactor platform-core to comply with SonarQube's code complexity requirement of 15 or less
2. Update WorkerHandler to catch NoClassDefFoundError, AssertionError and Exception
3. PostOffice's request API provides CompletableFuture instead of Future to support
   both reactive and sequential coding style
4. MsgPack updated to version 0.9.10

---
## Version 4.3.4, 7/3/2025

### Added

N/A

### Removed

Message queuing mechanism in JSON and COMPACT loggers

### Changed

Updated OSS dependency - Kafka-client version 3.9.1

---
## Version 4.3.3, 6/26/2025

### Added

Warm up logic for Java 21 virtual thread system

### Removed

The setBodyWithDefaultSerialization() method in EventEnvelope is retired

### Changed

1. Improve CompileFlow error message.  The new error message will tell where the error comes from.
2. Open source dependency update below.

Spring Boot parent version 3.5.3, Classgraph version 4.8.180, Netty version 4.2.2.Final

---
## Version 4.3.2, 6/23/2025

### Added

1. Support file "append" mode in output data mapping
2. Dynamic fork-n-join feature for parallel processing of a list of elements by multiple instances of the same task

### Removed

N/A

### Changed

N/A

---
## Version 4.3.1, 6/12/2025

### Added

Add kotlin example

### Removed

N/A

### Changed

N/A

---
## Version 4.3.0, 6/10/2025

In this version, we have retired the support of Kotlin suspend function. Therefore, 
the project is 100% pure Java.

In addition to dropping Kotlin dependency, it also streamlines exception handling by
replacing IOException with IllegalArgumentException.

Your applications may need minor refactoring of try-catch that uses the ConfigReader, 
PostOffice and Platform APIs.

In most cases, you can just remove the try-catch block. In some cases, you can change 
the IOException to IllegalArgumentException in the try-catch block for best compatibility 
with your original code.

Composable applications using Event Script should not be affected because composable functions
are self-contained and independent. They usually do not invoke low level PostOffice and Platform
APIs.

### Added

N/A

### Removed

1. TypedKotlinFunction and kotlin dependency
2. Serial ID for AppException

### Changed

1. Update AppException to extend RuntimeException
2. Replace IOException with IllegalArgumentException for ConfigReader, PostOffice and Platform APIs. 

The above changes remove the requirement to do explicit try-catch in normal use cases, thus 
simplifying application code. 

It is a best practice to let run-time exception throw through the chain.

---
## Version 4.2.46, 6/2/2025

### Added

N/A

### Removed

AcknowledgeResult is not required in Vertx 5.0

### Changed

1. Improved negate type mapping logic
2. Updated OutputStreamQueue to use new API for Vertx WriteStream 
3. Refactor HttpsTest to use Vertx 5.0 web client API
4. OSS version updates as follows

Spring Boot 3.5.0
Vertx 5.0.0
netty 4.2.1.Final
Kotlin 2.1.21
reactor-bom 2024.0.6
junit-bom 5.13.0

---
## Version 4.2.45, 5/31/2025

### Added

1. "Empty array index" syntax in data mapping to append an element to an array in a dataset
2. Allow text constant in data mapping to contain any characters including the mapping signature "->"

### Removed

N/A

### Changed

Bugfix for certain edge cases in detecting a non-exist key in a MultiLevelMap

---
## Version 4.2.44, 5/28/2025

### Added

N/A

### Removed

N/A

### Changed

Add unit test for https server

---
## Version 4.2.43, 5/28/2025

### Added

1. Introduce "datatype" in output data mapping of event script
2. Snake case and camel case selection in PreLoad annotation to override default serialization case strategy

### Removed

N/A

### Changed

Event Script improvement - avoid endless loop when top-level exception handler throws exception itself

---
## Version 4.2.42, 5/24/2025

### Added

1. SSL http server options

### Removed

N/A

### Changed

N/A

---
## Version 4.2.42, 5/17/2025

### Added

1. dynamic model variable as index to address an array element (support LHS and RHS mapping)
2. updated documentation of configuration management in Appendix-I of developer guide

### Removed

N/A

### Changed

N/A

---
## Version 4.2.40, 5/9/2025

### Added

1. support of "flows" in the "modules.autostart" feature
2. "length" type matching feature
3. "dynamic model variables in for-loop" - model variable in comparator's left and/or right hand sides

### Removed

N/A

### Changed

N/A

---
## Version 4.2.39, 5/4/2025

### Added

1. Code example to illustrate how to write your own Flow Adapters
2. "modules.autostart" feature to invoke composable functions and libraries at start up.

### Removed

N/A

### Changed

N/A

---
## Version 4.2.38, 4/30/2025

### Added

Spring auto-wiring of composable functions when leveraging the rest-spring-3 module

### Removed

N/A

### Changed

N/A

---
## Version 4.2.37, 4/29/2025

### Added

N/A

### Removed

N/A

### Changed

Windows compatibility in static file handling - convert Windows file path to Unix path

---
## Version 4.2.35, 4/24/2025

### Added

N/A

### Removed

N/A

### Changed

Bugfix for pipeline that contains only one task

---
## Version 4.2.33, 4/24/2025

### Added

N/A

### Removed

Removed SimpleScheduler from the build script at root because SimpleScheduler has not reached
production quality

### Changed

1. Rename variable as per SonarCube quality gate
2. OSS version update - revert Kafka client to version 3.9.0 for compatibility with Confluent Kafka

---
## Version 4.2.32, 4/24/2025

### Added

N/A

### Removed

N/A

### Changed

1. Improvement in custom content-type resolver
2. OSS version update

```
vertx 4.5.14
guava 33.4.8-jre 
junit5-bom 5.12.2
kotlin 2.1.20
Kafka client 4.0.0
gson 2.13.0
```
---
## Version 4.2.31, 4/23/2025

### Added

N/A

### Removed

N/A

### Changed

Minor update to address code smells reported by SonarCube analyzer

---
## Version 4.2.30, 4/22/2025

### Added

1. Support "matrix parameters" and "hash parameters" in HTTP request URI in platform-core
2. "classpath" in LHS of output data mapping for event script

### Removed

N/A

### Changed

N/A

---
## Version 4.2.29, 4/20/2025

### Added

Perform "path traversal" avoidance when decoding incoming HTTP requests

### Removed

Remove "public" qualifier from unit tests since JUnit version 5 does not need it

### Changed

1. Minor refactoring to remove majority of code smells as per SonarQube static code analysis
2. Support custom error message in EventEnvelope

---
## Version 4.2.28, 4/17/2025

### Added

Unit test and updated developer guide to illustate use of AsyncHttpClient in Event Script.

### Removed

1. default application.properties files in platform-core, rest-spring-3 and event-script-engine
2. HTML escape characters in URI path handling in AsyncHttpClient

### Changed

N/A

---
## Version 4.2.27, 3/31/2025

### Added

N/A

### Removed

N/A

### Changed

1. Streamline error handling in TaskExecutor to sync up with Node.js version
2. Update developer guide's chapter-4 for the output data mapping paragraph about file

---
## Version 4.2.26, 3/25/2025

### Added

N/A

### Removed

N/A

### Changed

Use EventInterceptor pattern for the resilience handler for non-blocking deferred response

---
## Version 4.2.25, 3/24/2025

### Added

N/A

### Removed

N/A

### Changed

Rename "alternate" parameter in resilience handler to "alternative"

---
## Version 4.2.24, 3/24/2025

### Added

Generic resilience handler with alternative path and backoff features

### Removed

N/A

### Changed

1. The getError() method in EventEnvelope is updated to return encoded error message.
   This is required for distributed trace processing and proper error handling of subflows.
2. Delete file when mapping a null value from the LHS to the RHS that is defined as a file,
   thus allowing clearing of temporary data files in a flow.
3. OSS update - spring boot parent version 3.4.4 and io.project.reactor bom version 2024.0.4

---
## Version 4.2.23, 3/12/2025

### Added

N/A

### Removed

N/A

### Changed

For security, the parent state machine (namespace "model.parent") is a protected resource.
It can only be shared by the primary flow and all sub-flow instances that are instantiated from it.

---
## Version 4.2.22, 3/11/2025

### Added

N/A

### Removed

N/A

### Changed

All sub-flows instantiated from a primary flow can access the same parent state machine
using the "model.parent" namespace.

---
## Version 4.2.21, 3/8/2025

### Added

1. Support flow and function for external state machine
2. Parent state machine for sub-flow
3. Validation rules to reject access to the whole model or parent namespace

### Removed

N/A

### Changed

N/A

---
## Version 4.2.20, 2/28/2025

### Added

"spring.boot.main=org.platformlambda.rest.RestServer" added to application.properties
so that developer may override it with their own Spring Boot initializer.

### Removed

property setting for Netty version 4.1.118.Final is no longer required in pom.xml
because the updated spring boot parent version 3.4.3 will fetch 4.1.118 correctly.

### Changed

upgrade spring boot version 3.4.3

---
## Version 4.2.19, 2/26/2025

### Added

N/A

### Removed

N/A

### Changed

Allow developer to load base configuration files from the classpath or from the
local file system.

---
## Version 4.2.18, 2/21/2025

### Added

1. java.sql.Timestamp data type added to SimpleMapper
2. simple type matching feature is extended with a new string 'concat' method
3. default REST endpoints for /api/event and actuator services

### Removed

N/A

### Changed

1. Sort REST endpoints for orderly loading
2. Drop "async.http.request" RPC traces to reduce observability noise

---
## Version 4.2.17, 2/20/2025

### Added

LocalDate and LocalTime data type added to SimpleMapper

### Removed

N/A

### Changed

N/A

---
## Version 4.2.15, 2/15/2025

### Added

N/A

### Removed

N/A

### Changed

Update actuator output data structures to be consistent with Composable Node.js implementation

---
## Version 4.2.14, 2/14/2025

### Added

N/A

### Removed

N/A

### Changed

Use different route names for various actuator services to avoid hardcode of URLs

---
## Version 4.2.13, 2/13/2025

### Added

Actuator REST endpoints are now configurable in rest.yaml

### Removed

The feature to shutdown, suspend and resume of an application instance is retired

### Changed

Update actuator services to serve REST requests directly

---
## Version 4.2.12, 2/12/2025

### Added

N/A

### Removed

N/A

### Changed

1. Use ServerCookieEncoder.STRICT.encode() method to detect invalid cookie value
2. Update vertx to 4.5.13 and Netty to 4.1.118.Final to address security vulnerabilities

---
## Version 4.2.11, 2/11/2025

### Added

Support of Spring active profiles using JVM parameter "-Dspring.profiles.active" or
environment variable "SPRING_PROFILES_ACTIVE"

### Removed

N/A

### Changed

Developer Guide's Appendix-I updated for the Spring active profile feature

---
## Version 4.2.10, 2/10/2025

### Added

1. PoJo class hint and custom serializer in FluxConsumer
2. Optional custom serializer in FluxPublisher

### Removed

N/A

### Changed

1. WorkerHandler and WorkerQueue classes for FluxConsumer
2. Developer Guide's Chapter 2
3. Flow diagrams for sample app in Developer Guide

---
## Version 4.2.9, 2/8/2025

### Added

1. uuid generation feature in Event Script's simple type matching
2. inputPoJoClass parameter in PreLoad annotation

### Removed

N/A

### Changed

For feature completeness, the system now supports list of pojo as one type of event input
for sending event programmatically.

However, Event Script's input data mapping is configuration driven and thus list of pojo
is not permitted.

---
## Version 4.2.8, 2/6/2025

In this release, we have improved EventEnvelope and Trace Annotation features
and tested interoperability with applications written in version 2 and 3.

### Added

Support text, map and list in trace annotation

### Removed

The "extra" and "end-of-route" fields in EventEnvelope are retired

### Changed

Updated EventEnvelope data structure for direct support of tags and annotations

---
## Version 4.2.7, 2/4/2025

### Added

N/A

### Removed

redundant and inconsistent log4j2.xml config files from subprojects

### Changed

1. getBodyAsListOfPoJo method in EventEnvelope updated
2. endFlow method of TaskExecutor sends event to distributed trace instead of logging

---
## Version 4.2.6, 2/3/2025

### Added

N/A

### Removed

N/A

### Changed

Observability bugfix to set execution time.

In earlier iteration, input events to the PostOffice are set to be immutable.
However, the execution time in a reply event was missing in the cloned event.

---
## Version 4.2.5, 2/2/2025

### Added

Add 3-part syntax for Event Script's data mapping processing.

Supports the following data mapping syntax:

1. LHS -> RHS
2. LHS -> model.variable -> RHS

### Removed

N/A

### Changed

1. Make input event immutable to PostOffice's send and request API
2. Consistent temporary stream folder name for Java and Node.js under /tmp/composable

---
## Version 4.2.4, 1/30/2025

### Added

Temporary Inbox handler for optimization of request-response event processing

### Removed

FastRPC API removed from the Kotlin subsystem since Kotlin can use Mono/Flux for reactive
programming

### Changed

1. Developer guide updated accordingly
2. Essential services are started as the first "BeforeApplication" using sequence 0
3. Event Script runs as the second "BeforeApplication" using sequence 2
4. BeforeApplication sequence 1 is reserved to handle rare use case that a module must run before event script

---
## Version 4.2.3, 1/28/2025

### Added

Support of negate operator of a model value in event script added to the "simple type matching" feature

### Removed

N/A

### Changed

1. Use virtual thread to decouple JSON logging to optimize application performance.
2. Updated the following OSS versions

- Spring Boot version 3.4.2
- Reactor-bom 2024.0.2
- Vertx-core 4.5.12
- MsgPack 0.9.9

---
## Version 4.2.2, 1/22/2025

### Added

N/A

### Removed

N/A

### Changed

Simplify JSON logging using the parameter formatter `{}` with a map parameter.
The map will be printed as JSON when log.format=json is set in application.properties.

This also slightly improves logging performance.

---
## Version 4.2.1, 1/21/2025

### Added

N/A

### Removed

N/A

### Changed

reconfigure logger to json or compact format early when app starts

---
## Version 4.2.0, 1/20/2025

This is a milestone release for consistent features and behaviors between
Java and Node.js versions

### Added

Composable methodology in developer guide

### Removed

URI path from errorPage.html

### Changed

N/A

---
## Version 4.1.8, 1/17/2025

### Added

Notice in Javadoc to identify system reserved classes

### Removed

N/A

### Changed

log.format parameter changed to be case insensitive

---
## Version 4.1.7, 1/16/2025

### Added

Limit stack trace transport to a max of 10 lines for transport efficiency because
the original stack trace can be retrieved with the getException() method

Flow tests for composable-example application

### Removed

N/A

### Changed

1. Update composable-example to be consistent with Node.js version
2. Change distributed trace to log as pretty print JSON
3. Clean up log4j XML configuration templates in platform-core to be used as examples

---
## Version 4.1.6, 1/15/2025

### Added

Support 3 logging formats using the log.format parameter in application.properties

```text
text - default to text string output
compact - json output without linefeed for redirection to log analytics system
json - pretty print for human readers
```

### Removed

N/A

### Changed

N/A

---
## Version 4.1.5, 1/14/2025

### Added

N/A

### Removed

Custom Map/List deserializers

### Changed

Apply ToNumberPolicy.LONG_OR_DOUBLE to GSON serialization of untyped numbers
in hash map.

---
## Version 4.1.4, 1/13/2025

### Added

1. Task list included in "end of flow" logging
2. Pipeline-while-loop unit tests
3. EventScriptMock helper class to override a function route for a flow task

### Removed

Removed the "threshold" feature in variable HTTP payload in REST automation for
consistent syntax with Node.js Composable version

### Changed

1. Update the setException method in EventEnvelope to handle non-serializable exception
2. Improved event script's pipeline for-loop-continue feature
3. Normalize dataset when loading new configuration using ConfigReader

---
## Version 4.1.3, 1/1/2025

### Added

N/A

### Removed

N/A

### Changed

1. Improved configuration management and refactored AppConfigReader, ConfigReader and
   MultiLevelMap classes
2. Input to MultiLevelMap is now immutable
3. Simplified event script's pipeline condition syntax
4. Consistent exception transport for Java and Node.js composable applications
5. Bugfix to handle untyped map inside a PoJo
6. OSS updates as follows.

```
Spring Boot parent version 3.4.1
Kotlin version 2.1.0
Spring Project Reactor version 3.7.1 (BOM version 2024.0.1)
Google Guava version 33.4.0-jre
JUnit version 5.11.4
```

---
## Version 4.1.2, 12/20/2024

### Added

Unit test in event-script-engine to validate that the config management system can merge
parameters in application.yml and application.properties.

### Removed

N/A

### Changed

N/A

---
## Version 4.1.1, 12/18/2024

### Added

1. "map" constant type in input data mapping
2. AppConfigReader will resolve key-values from system properties and environment variables at startup

### Removed

N/A

### Changed

Updated Chapter-4 for the new "map" constant feature.

---
## Version 4.1.0, 12/11/2024

This milestone version achieves ideal event choreography by removing additional event routing
to and from the Event Manager. This would boost internal event routing performance by 50 percent.

### Added

Performance optimization for Event Script

### Removed

N/A

### Changed

The platform-core module uses virtual threads to execute event.script.manager and task.executor
directly to eliminate additional serialization overheads since the two functions are event routers
themselves.

---
## Version 4.0.33, 12/11/2024

### Added

Support of custom content types in application.yml

### Removed

N/A

### Changed

1. Improved websocket housekeeping logic
2. Use bench.add to replace bench.offer API

---
## Version 4.0.32, 12/9/2024

### Added

1. For completeness, added Boolean AND and OR operations for simple type matching.
2. Added traceId as metadata for a flow instance

### Removed

N/A

### Changed

1. Update Chapter-4 for the new AND/OR type matching feature
2. Consistent custom HTTP headers for event over http protocol and streaming content

---
## Version 4.0.31, 12/5/2024

### Added

N/A

### Removed

N/A

### Changed

1. The "keep.original" key is renamed as "keep-original" to comply with convention.
2. Continue processing if some preload override config files are missing.

---
## Version 4.0.30, 12/5/2024

### Added

Implemented unique task naming feature for event flow configuration.

### Removed

N/A

### Changed

1. The "keep_original" key is renamed as "keep.original" in preload override
2. Chapter-4 of developer guide updated with the new task alias feature

---
## Version 4.0.29, 12/3/2024

### Added

Added integer, long, float, double and boolean type matching for state machine.

### Removed

N/A

### Changed

N/A

---
## Version 4.0.28, 11/29/2024

### Added

1. Support for simple data type matching processing (text, substring, binary and b64)
2. Optional external state machine

### Removed

Removed "http.input." and "http.output." aliases from event script. Instead, use the
generic "input." and "output." namespaces.

### Changed

1. Bugfix for AsyncHttpClient to allow missing HTTP request body in POST, PUT or PATCH request
2. Mono reactive flow control

---
## Version 4.0.27, 11/27/2024

### Added

1. Support for Mono/Flux return type for KotlinLambdaFunction
2. Implemented Websocket handshake handler to adjust to API changes in vertx 4.5.11

### Removed

N/A

### Changed

N/A

---
## Version 4.0.26, 11/26/2024

### Added

N/A

### Removed

Remove pom.xml version override for netty and spring framework because
Spring Boot 3.4.0 fetches the correct versions of netty and spring framework.

Earlier override was done to avoid security vulnerabilities of older versions
of netty and spring framework.

### Changed

1. Handle the case that Mono will not return payload if the payload is null
2. OSS update: Classgraph 4.8.179, Vertx 4.5.11, Spring Boot 3.4.0, Kafka Client 3.9.0

---
## Version 4.0.25, 11/21/2024

### Added

Support more than one REST configuration files.

When a duplicated REST entry is detected, the system will abort REST endpoint rendering
and print out an error message in application log.

If you have unit tests to cover the REST endpoints, the unit tests will fail accordingly.

### Removed

N/A

### Changed

Improved environment variable parsing in config reader. System will skip entries with
invalid environment variable reference syntax.

---
## Version 4.0.24, 11/20/2024

### Added

N/A

### Removed

N/A

### Changed

Bugfix for an edge case in config reader to handle control character of brackets inside
an environment variable reference.

e.g. some.key=${ENV_VAR:something/{test1}/{test2}}

---
## Version 4.0.23, 11/19/2024

### Added

N/A

### Removed

ObjectStreamWriter and AsyncObjectStreamReader are removed

### Changed

1. Replace ObjectStreamWriter with FluxPublisher
2. Replace AsyncObjectStreamReader with FluxConsumer
3. Bugfix for FluxConsumer expiry - change type from "data" to "exception".

---
## Version 4.0.22, 11/18/2024

### Added

FluxPublisher and FluxConsumer for integration with Flux reactive response object

### Removed

N/A

### Changed

1. Unit tests in event streaming and post office to support Flux integration
2. Select reactor-core version 3.7.0 using dependency management (reactor-bom version 2024.0.0)

---
## Version 4.0.21, 11/14/2024

### Added

Support for user function to return a Mono reactive response object

### Removed

N/A

### Changed

1. Update netty to version 4.1.115.Final to address security vulnerability in 4.1.114
2. Move reactor-core library from rest-spring-3 to platform-core

---
## Version 4.0.20, 11/13/2024

### Added

For ease of configuration, added "com.accenture" to the base packages so that user applications
do not need to include it to use the event-script-engine module.

### Removed

if-then-else pipeline feature in event-script

### Changed

1. Update Event Script syntax for consistency
2. Fix error in counting number of compiled flows

---
## Version 4.0.16, 11/10/2024

### Added

Generate unique flow instance ID as reference during flow execution.

### Removed

N/A

### Changed

Save the original correlation-ID from the calling party in a flow instance and
return this value to the calling party at the end of flow execution.

---
## Version 4.0.15, 11/7/2024

### Added

N/A

### Removed

N/A

### Changed

renamed StartFlow to FlowExecutor

---
## Version 4.0.14, 11/7/2024

### Added

N/A

### Removed

N/A

### Changed

1. Health check function can return either a text string or a Map
2. StartFlow API updates

---
## Version 4.0.13, 11/5/2024

### Added

Added helper class "StartFlow" to start a flow, including internal flows without HTTP or Kafka.

### Removed

N/A

### Changed

1. Bugfix for empty YAML file to avoid null pointer exception
2. Sort event scripts for orderly logging in the CompileFlows validation process

---
## Version 4.0.12, 10/31/2024

### Added

New feature to support resolution of more than one environment variable for a parameter
using the ConfigReader

### Removed

N/A

### Changed

Update OSS modules
1. classgraph version 4.8.177
2. kotlin version 2.0.21
3. guava version 33.3.1-jre
4. jUnit version 5 jupiter

Adjusted all unit tests to use jUnit 5

---
## Version 4.0.11, 10/28/2024

### Added

New features to support:
1. multiple preload override config file
2. multiple flow list config files

### Removed

1. unused class "UnauthorizedObj" in platform-core
2. commons-io dependency in Kafka-Standalone subproject

### Changed

1. Unit test for the preload override feature
2. JavaDoc for the MainApplication

---
## Version 4.0.10, 10/24/2024

### Added

N/A

### Removed

N/A

### Changed

1. OSS update - Spring Boot 3.3.5
2. Security patch for CR/LF exploit for HTTP cookie

---
## Version 4.0.9, 10/18/2024

### Added

Added Kafka Raft for the Kafka-standalone app.

### Removed

Removed zookeeper from Kafka-standalone app.

### Changed

Update spring framework verison 6.1.14 to avoid vulnerability in webflux

---
## Version 4.0.8, 10/9/2024

### Added

1. Partial support of Active Profile using the "spring.profiles.active" parameter
2. Hierarchy of flows

### Removed

N/A

### Changed

N/A

---
## Version 4.0.7, 10/1/2024

### Added

A generic "no-op" function for use in event scripts.

### Removed

Feature to ping a function without payload and headers.

### Changed

Simplified api-playground application

---
## Version 4.0.6, 9/27/2024

### Added

1. HTTP request Cookie value filtering using RFC-6265 strict syntax

### Removed

1. Automatic index page redirection filter for Spring Boot

### Changed

1. Upgrade SHA-1 to SHA-512 algorithm in CryptoAPI utility
2. Fix security vulnerability associated with HTTP request header and cookie manipulation

---
## Version 4.0.5, 9/24/2024

### Added

N/A

### Removed

1. Feature for automatic PoJo transport in EventEnvelope and MsgPack
2. Feature for safe.data.model deserialization
3. Benchmark-server is no longer required

### Changed

1. Update OSS versions - vertx 4.5.10, kotlin 2.0.20, spring boot 3.3.4

---

## Version 4.0.4, 9/5/2024

### Added

New feature for AsyncHttpClient to render small streaming HTTP response (i.e. chunked binary data) as byte array.

For details, Please refer to [Appendix III, Developer Guide](https://accenture.github.io/mercury-composable/guides/APPENDIX-III/)

### Removed

N/A

### Changed

Bugfix for parsing default value of environment variable in ConfigReader. 
This resolves an issue when the special character colon (":") is used more than once in the default value.

---
## Version 4.0.3, 9/4/2024

### Added

The "preload override" feature is added. This allows overriding a reusable composable library with a set of new
route names that are unique for use in an event flow configuration script.

For details, Please refer to [Chapter 4, Developer Guide](https://accenture.github.io/mercury-composable/guides/CHAPTER-4/)

### Removed

N/A

### Changed

N/A

---
## Version 4.0.2, 8/31/2024

### Added

1. New "classpath" namespace for input data mapping
2. Support for input data mapping to handle subset of input request body as a Map or PoJo

### Removed

N/A

### Changed

1. Remove the class "type" variable from AsyncHttpRequest
2. Improve the "removeElement" method in MultiLevelMap
3. Make HTTP input request header labels key-insensitive
4. Update Spring Boot to version 3.3.3

---
## Version 4.0.1, 8/19/2024

### Added

new File read/write feature in Event Script's I/O data mapping

### Removed

N/A

### Changed

1. Update Spring Boot to version 3.3.2
2. Update Guava to version 33.3.0-jre
3. Update Vertx to version 4.5.9
4. Update Kotlin to version 2.0.10
5. Change "upstream" to "dependency" in the "/health" endpoint

---
## Version 4.0.0, 6/24/2024

This version merges Event Script into the Mercury Composable repository.

### Added

N/A

### Removed

N/A

### Changed

1. Update Spring Boot to version 3.3.1
2. Update Guava to version 33.2.1-jre
3. Update Vertx to version 4.5.8
4. Update Kotlin to version 2.0.0
5. Update classgraph to version 4.8.174
6. Optional reply event for a flow configuration

> Kafka-standalone is still using Spring Boot 3.2.5 due to compatibility issue

---
## Version 3.1.5, 5/1/2024

This version supercedes 3.1.4 due to updated data structure
for static content handling.

### Added

1. Added optional static-content.no-cache-pages in rest.yaml
2. AsyncHttpClientLoader

### Removed

N/A

### Changed

1. Updated data structure for static-content section in rest.yaml
2. Fixed bug for setting multiple HTTP cookies
3. Unified configuration file prefix "yaml."

---
## Version 3.1.4, 4/28/2024

### Added

Added optional static content HTTP-GET request filter in rest.yaml

### Removed

N/A

### Changed

Updated syntax for static-content-filter

---
## Version 3.1.3, 4/24/2024

### Added

N/A

### Removed

N/A

### Changed

Enhanced OptionalService annotation.

---
## Version 3.1.2, 4/17/2024

### Added

Added "app-config-reader.yml" file in the resources folder so that you can override
the default application configuration files.

### Removed

N/A

### Changed

1. Open sources library update (Spring Boot 3.2.5, Vertx 4.5.7)
2. Improve AppConfigReader and ConfigReader to use the app-config-reader.yml file.
3. Enhanced OptionalService annotation.

---
## Version 3.1.1, 2/8/2024

### Added

1. AutoStart to run application as Spring Boot if the rest-spring-3 library is packaged in app
2. Configurable "Event over HTTP" - automatic forward events over HTTP using a configuration
3. Support user defined serializer with PreLoad annotation and platform API

### Removed

1. Bugfix: removed websocket client connection timeout that causes the first connection to drop after one minute

### Changed

1. Open sources library update (Spring Boot 3.2.2, Vertx 4.5.3 and MsgPack 0.9.8)
2. Rename application parameter "event.worker.pool" to "kernel.thread.pool"

---
## Version 3.1.0, 1/5/2024

### Added

1. Full integration with Java 21 Virtual Thread
2. Default execution mode is set to "virtual thread"
3. KernelThreadRunner annotation added to provide optional support of kernel threads

### Removed

1. Retired Spring Boot version 2
2. Hazelcast and ActiveMQ network connectors

### Changed

platform-core engine updated with virtual thread

---
## Version 3.0.7, 12/23/2023

### Added

Print out basic JVM information before startup for verification of base container image.

### Removed

Removed Maven Shade packager

### Changed

Updated open sources libraries to address security vulnerabilities

1. Spring Boot 2/3 to version 2.7.18 and 3.2.1 respectively
2. Tomcat 9.0.84
3. Vertx 4.5.1
4. Classgraph 4.8.165
5. Netty 4.1.104.Final
6. slf4j API 2.0.9
7. log4j2 2.22.0
8. Kotlin 1.9.22
9. Artemis 2.31.2
10. Hazelcast 5.3.6
11. Guava 33.0.0-jre

---
## Version 3.0.6, 10/26/2023

### Added

Enhanced Benchmark tool to support "Event over HTTP" protocol to evaluate performance
efficiency for commmunication between application containers using HTTP.

### Removed

N/A

### Changed

Updated open sources libraries

1. Spring Boot 2/3 to version 2.7.17 and 3.1.5 respectively
2. Kafka-client 3.6.0

---
## Version 3.0.5, 10/21/2023

### Added

Support two executable JAR packaging system:
1. Maven Shade packager
2. Spring Boot packager

Starting from version 3.0.5, we have replaced Spring Boot packager with Maven Shade.
This avoids a classpath edge case for Spring Boot packager when running kafka-client
under Java 11 or higher.

Maven Shade also results in smaller executable JAR size.

### Removed

N/A

### Changed

Updated open sources libraries

1. Spring-Boot 2.7.16 / 3.1.4
2. classgraph 4.8.163
3. snakeyaml 2.2
4. kotlin 1.9.10
5. vertx 4.4.6
6. guava 32.1.3-jre
7. msgpack 0.9.6
8. slj4j 2.0.9
9. zookeeper 3.7.2

The "/info/lib" admin endpoint has been enhanced to list library dependencies for executable JAR
generated by either Maven Shade or Spring Boot Packager.

Improved ConfigReader to recognize both ".yml" and ".yaml" extensions and their uses are interchangeable.

---
## Version 3.0.4, 8/6/2023

### Added

N/A

### Removed

N/A

### Changed

Updated open sources libraries

1. Spring-Boot 2.7.14 / 3.1.2
2. Kafka-client 3.5.1
3. classgraph 4.8.161
4. guava 32.1.2-jre
5. msgpack 0.9.5

---
## Version 3.0.3, 6/27/2023

### Added

1. File extension to MIME type mapping for static HTML file handling

### Removed

N/A

### Changed

1. Open sources library update - Kotlin version 1.9.0

---
## Version 3.0.2, 6/9/2023

### Added

N/A

### Removed

N/A

### Changed

1. Consistent exception handling for Event API endpoint
2. Open sources lib update - Vertx 4.4.4, Spring Boot 2.7.13, Spring Boot 3.1.1, classgraph 4.8.160, guava 32.0.1-jre

---
## Version 3.0.1, 6/5/2023

In this release, we have replace Google HTTP Client with vertx non-blocking WebClient.
We also tested compatibility up to OpenJDK version 20 and maven 3.9.2.

### Added

When "x-raw-xml" HTTP request header is set to "true", the AsyncHttpClient will skip the built-in 
XML serialization so that your application can retrieve the original XML text.

### Removed

Retire Google HTTP client

### Changed

Upgrade maven plugin versions.


---
## Version 3.0.0, 4/18/2023

This is a major release with some breaking changes. Please refer to Chapter-10 (Migration guide) for details.
This version brings the best of preemptive and cooperating multitasking to Java (version 1.8 to 19) before
Java 19 virtual thread feature becomes officially available.

### Added

1. Function execution engine supporting kernel thread pool, Kotlin coroutine and suspend function
2. "Event over HTTP" service for inter-container communication
3. Support for Spring Boot version 3 and WebFlux
4. Sample code for a pre-configured Spring Boot 3 application

### Removed

1. Remove blocking APIs from platform-core
2. Retire PM2 process manager sample script due to compatibility issue

### Changed

1. Refactor "async.http.request" to use vertx web client for non-blocking operation
2. Update log4j2 version 2.20.0 and slf4j version 2.0.7 in platform-core
3. Update JBoss RestEasy JAX_RS to version 3.15.6.Final in rest-spring
4. Update vertx to 4.4.2
5. Update Spring Boot parent pom to 2.7.12 and 3.1.0 for spring boot 2 and 3 respectively
6. Remove com.fasterxml.classmate dependency from rest-spring

---
## Version 2.8.0, 3/20/2023


### Added

N/A

### Removed

N/A

### Changed

1. Improved load balancing in cloud-connector
2. Filter URI to avoid XSS attack
3. Upgrade to SnakeYaml 2.0 and patch Spring Boot 2.6.8 for compatibility with it
4. Upgrade to Vertx 4.4.0, classgraph 4.8.157, tomcat 9.0.73

---
## Version 2.7.1, 12/22/2022


### Added

1. standalone benchmark report app
2. client and server benchmark apps
3. add timeout tag to RPC events

### Removed

N/A

### Changed

1. Updated open sources dependencies
- Netty 4.1.86.Final
- Tomcat 9.0.69
- Vertx 4.3.6
- classgraph 4.8.152
- google-http-client 1.42.3

2. Improved unit tests to use assertThrows to evaluate exception
3. Enhanced AsyncHttpRequest serialization

---
## Version 2.7.0, 11/11/2022

In this version, REST automation code is moved to platform-core such that REST and Websocket
service can share the same port.

### Added

1. AsyncObjectStreamReader is added for non-blocking read operation from an object stream.
2. Support of LocalDateTime in SimpleMapper
3. Add "removeElement" method to MultiLevelMap
4. Automatically convert a map to a PoJo when the sender does not specify class in event body

### Removed

N/A

### Changed

1. REST automation becomes part of platform-core and it can co-exist with Spring Web in the rest-spring module
2. Enforce Spring Boot lifecycle management such that user apps will start after Spring Boot has loaded all components
3. Update netty to version 4.1.84.Final

---
## Version 2.6.0, 10/13/2022

In this version, websocket notification example code has been removed from the REST automation system.
If your application uses this feature, please recover the code from version 2.5.0 and refactor it as a
separate library.

### Added

N/A

### Removed

Simplify REST automation system by removing websocket notification example in REST automation.

### Changed

1. Replace Tomcat websocket server with Vertx non-blocking websocket server library
2. Update netty to version 4.1.79.Final
3. Update kafka client to version 2.8.2
4. Update snake yaml to version 1.33
5. Update gson to version 2.9.1

---
## Version 2.5.0, 9/10/2022

### Added

New Preload annotation class to automate pre-registration of LambdaFunction.

### Removed

Removed Spring framework and Tomcat dependencies from platform-core so that the core library can be applied
to legacy J2EE application without library conflict.

### Changed

1. Bugfix for proper housekeeping of future events.
2. Make Gson and MsgPack handling of integer/long consistent

Updated open sources libraries.

1. Eclipse vertx-core version 4.3.4
2. MsgPack version 0.9.3
3. Google httpclient version 1.42.2
4. SnakeYaml version 1.31

---
## Version 2.3.6, 6/21/2022

### Added

Support more than one event stream cluster. User application can share the same event stream cluster
for pub/sub or connect to an alternative cluster for pub/sub use cases.

### Removed

N/A

### Changed

Cloud connector libraries update to Hazelcast 5.1.2

---
## Version 2.3.5, 5/30/2022

### Added

Add tagging feature to handle language connector's routing and exception handling

### Removed

Remove language pack's pub/sub broadcast feature

### Changed

1. Update Spring Boot parent to version 2.6.8 to fetch Netty 4.1.77 and Spring Framework 5.3.20
2. Streamlined language connector transport protocol for compatibility with both Python and Node.js

---
## Version 2.3.4, 5/14/2022

### Added

N/A

### Removed

1. Remove swagger-ui distribution from api-playground such that developer can clone the latest version

### Changed

1. Update application.properties (from spring.resources.static-locations to spring.web.resources.static-locations)
2. Update log4j, Tomcat and netty library version using Spring parent 2.6.6

---
## Version 2.3.3, 3/30/2022

### Added

Enhanced AsyncRequest to handle non-blocking fork-n-join

### Removed

N/A

### Changed

Upgrade Spring Boot from 2.6.3 to 2.6.6

---
## Version 2.3.2, 2/21/2022

### Added

Add support of queue API in native pub/sub module for improved ESB compatibility

### Removed

N/A

### Changed

N/A

---

## Version 2.3.1, 2/19/2022

### Added

N/A

### Removed

N/A

### Changed

1. Update Vertx to version 4.2.4
2. Update Tomcat to version 5.0.58
3. Use Tomcat websocket server for presence monitors
4. Bugfix - Simple Scheduler's leader election searches peers correctly

---
## Version 2.3.0, 1/28/2022

### Added

N/A

### Removed

N/A

### Changed

1. Update copyright notice
2. Update Vertx to version 4.2.3
3. Bugfix - RSA key generator supporting key length from 1024 to 4096 bits
4. CryptoAPI - support different AES algorithms and custom IV
5. Update Spring Boot to version 2.6.3

---
## Version 2.2.3, 12/29/2021

### Added

1. Transaction journaling
2. Add parameter `distributed.trace.aggregation` in application.properties such that trace aggregation 
   may be disabled.

### Removed

N/A

### Changed

1. Update JBoss RestEasy library to 3.15.3.Final
2. Improved po.search(route) to scan local and remote service registries. Added "remoteOnly" selection.
3. Fix bug in releasing presence monitor topic for specific closed user group
4. Update Apache log4j to version 2.17.1
5. Update Spring Boot parent to version 2.6.1
6. Update Netty to version 4.1.72.Final
7. Update Vertx to version 4.2.2
8. Convenient class "UserNotification" for backend service to publish events to the UI when REST automation is deployed

---
## Version 2.2.2, 11/12/2021

### Added

1. User defined API authentication functions can be selected using custom HTTP request header
2. "Exception chaining" feature in EventEnvelope
3. New "deferred.commit.log" parameter for backward compatibility with older PowerMock in unit tests

### Removed

N/A

### Changed

1. Improved and streamlined SimpleXmlParser to handle arrays
2. Bugfix for file upload in Service Gateway (REST automation library)
3. Update Tomcat library from 9.0.50 to 9.0.54
4. Update Spring Boot library to 2.5.6
5. Update GSON library to 2.8.9

---
## Version 2.2.1, 10/1/2021

### Added

Callback function can implement ServiceExceptionHandler to catch exception. It adds the onError() method.

### Removed

N/A

### Changed

Open sources library update - Vert.x 4.1.3, Netty 4.1.68-Final

---
## Version 2.1.1, 9/10/2021

### Added

1. User defined PoJo and Generics mapping
2. Standardized serializers for default case, snake_case and camelCase
3. Support of EventEnvelope as input parameter in TypedLambdaFunction so application function can inspect event's 
   metadata
4. Application can subscribe to life cycle events of other application instances

### Removed

N/A

### Changed

1. Replace Tomcat websocket server engine with Vertx in presence monitor for higher performance
2. Bugfix for MsgPack transport of integer, long, BigInteger and BigDecimal

---
## Version 2.1.0, 7/25/2021

### Added

1. Multicast - application can define a multicast.yaml config to relay events to more than one target service.
2. StreamFunction - function that allows the application to control back-pressure

### Removed

"object.streams.io" route is removed from platform-core

### Changed

1. Elastic Queue - Refactored using Oracle Berkeley DB
2. Object stream I/O - simplified design using the new StreamFunction feature
3. Open sources library update - Spring Boot 2.5.2, Tomcat 9.0.50, Vert.x 4.1.1, Netty 4.1.66-Final

---
## Version 2.0.0, 5/5/2021

Vert.x is introduced as the in-memory event bus

### Added

1. ActiveMQ and Tibco connectors
2. Admin endpoints to stop, suspend and resume an application instance
3. Handle edge case to detect stalled application instances
4. Add "isStreamingPubSub" method to the PubSub interface

### Removed

1. Event Node event stream emulator has been retired. You may use standalone Kafka server as a replacement for 
   development and testing in your laptop.
2. Multi-tenancy namespace configuration has been retired. It is replaced by the "closed user group" feature.

### Changed

1. Refactored Kafka and Hazelcast connectors to support virtual topics and closed user groups.
2. Updated ConfigReader to be consistent with Spring value substitution logic for application properties
3. Replace Akka actor system with Vert.x event bus
4. Common code for various cloud connectors consolidated into cloud core libraries

---
## Version 1.13.0, 1/15/2021

Version 1.13.0 is the last version that uses Akka as the in-memory event system.

---
## Version 1.12.66, 1/15/2021

### Added

1. A simple websocket notification service is integrated into the REST automation system
2. Seamless migration feature is added to the REST automation system

### Removed

Legacy websocket notification example application

### Changed

N/A

---
## Version 1.12.65, 12/9/2020

### Added

1. "kafka.pubsub" is added as a cloud service
2. File download example in the lambda-example project
3. "trace.log.header" added to application.properties - when tracing is enabled, this inserts the trace-ID of the 
   transaction in the log context. For more details, please refer to the [Developer Guide](https://accenture.github.io/mercury-composable/guides/CHAPTER-5/)
4. Add API to pub/sub engine to support creation of topic with partitions
5. TypedLambdaFunction is added so that developer can predefine input and output classes in a service without casting

### Removed

N/A

### Changed

1. Decouple Kafka pub/sub from kafka connector so that native pub/sub can be used when application is running in 
   standalone mode
2. Rename "relay" to "targetHost" in AsyncHttpRequest data model
3. Enhanced routing table distribution by sending a complete list of route tables, thus reducing network admin traffic.

---
## Version 1.12.64, 9/28/2020

### Added

If predictable topic is set, application instances will report their predictable topics as "instance ID"
to the presence monitor. This improves visibility when a developer tests their application in "hybrid" mode.
i.e. running the app locally and connect to the cloud remotely for event streams and cloud resources.

### Removed

N/A

### Changed

N/A

---
## Version 1.12.63, 8/27/2020

### Added

N/A

### Removed

N/A

### Changed

Improved Kafka producer and consumer pairing

---
## Version 1.12.62, 8/12/2020

### Added

New presence monitor's admin endpoint for the operator to force routing table synchronization ("/api/ping/now")

### Removed

N/A

### Changed

Improved routing table integrity check

---
## Version 1.12.61, 8/8/2020

### Added

Event stream systems like Kafka assume topic to be used long term. 
This version adds support to reuse the same topic when an application instance restarts.

You can create a predictable topic using unique application name and instance ID.
For example, with Kubernetes, you can use the POD name as the unique application instance topic.

### Removed

N/A

### Changed

N/A

---
## Version 1.12.56, 8/4/2020

### Added

Automate trace for fork-n-join use case

### Removed

N/A

### Changed

N/A

---
## Version 1.12.55, 7/19/2020

### Added

N/A

### Removed

N/A

### Changed

Improved distributed trace - set the "from" address in EventEnvelope automatically.

---
## Version 1.12.54, 7/10/2020

### Added

N/A

### Removed

N/A

### Changed

Application life-cycle management - User provided main application(s) will be started after Spring Boot declares web
application ready. This ensures correct Spring autowiring or dependencies are available.

Bugfix for locale - String.format(float) returns comma as decimal point that breaks number parser. 
Replace with BigDecimal decimal point scaling.

Bugfix for Tomcat 9.0.35 - Change Async servlet default timeout from 30 seconds to -1 so the system can handle the 
whole life-cycle directly.

---
## Version 1.12.52, 6/11/2020

### Added

1. new "search" method in Post Office to return a list of application instances for a service
2. simple "cron" job scheduler as an extension project
3. add "sequence" to MainApplication annotation for orderly execution when more than one MainApplication is available
4. support "Optional" object in EventEnvelope so a LambdaFunction can read and return Optional

### Removed

N/A

### Changed

1. The rest-spring library has been updated to support both JAR and WAR deployment
2. All pom.xml files updated accordingly
3. PersistentWsClient will back off for 10 seconds when disconnected by remote host

---
## Version 1.12.50, 5/20/2020

### Added

1. Payload segmentation

   For large payload in an event, the payload is automatically segmented into 64 KB segments.
   When there are more than one target application instances, the system ensures that the segments of the same event 
   is delivered to exactly the same target.

2. PersistentWsClient added - generalized persistent websocket client for Event Node, Kafka reporter and Hazelcast
   reporter.

### Removed

N/A

### Changed

1. Code cleaning to improve consistency
2. Upgraded to hibernate-validator to v6.1.5.Final and Hazelcast version 4.0.1
3. REST automation is provided as a library and an application to handle different use cases

---
## Version 1.12.40, 5/4/2020

### Added

N/A

### Removed

N/A

### Changed

For security reason, upgrade log4j to version 2.13.2

---
## Version 1.12.39, 5/3/2020

### Added

Use RestEasy JAX-RS library

### Removed

For security reason, removed Jersey JAX-RS library

### Changed

1. Updated RestLoader to initialize RestEasy servlet dispatcher
2. Support nested arrays in MultiLevelMap

---
## Version 1.12.36, 4/16/2020

### Added

N/A

### Removed

For simplicity, retire route-substitution admin endpoint. Route substitution uses a simple static table in 
route-substitution.yaml.

### Changed

N/A

---
## Version 1.12.35, 4/12/2020

### Added

N/A

### Removed

SimpleRBAC class is retired

### Changed

1. Improved ConfigReader and AppConfigReader with automatic key-value normalization for YAML and JSON files
2. Improved pub/sub module in kafka-connector

---
## Version 1.12.34, 3/28/2020

### Added

N/A

### Removed

Retired proprietary config manager since we can use the "BeforeApplication" approach to load config from Kubernetes 
configMap or other systems of config record.

### Changed

1. Added "isZero" method to the SimpleMapper class
2. Convert BigDecimal to string without scientific notation (i.e. toPlainString instead of toString)
3. Corresponding unit tests added to verify behavior

---
## Version 1.12.32, 3/14/2020

### Added

N/A

### Removed

N/A

### Changed

Kafka-connector will shutdown application instance when the EventProducer cannot send event to Kafka. 
This would allow the infrastructure to restart application instance automatically.

---
## Version 1.12.31, 2/26/2020

### Added

N/A

### Removed

N/A

### Changed

1. Kafka-connector now supports external service provider for Kafka properties and credentials. 
   If your application implements a function with route name "kafka.properties.provider" before connecting to cloud, 
   the kafka-connector will retrieve kafka credentials on demand. This addresses case when kafka credentials change 
   after application start-up.
2. Interceptors are designed to forward requests and thus they do not generate replies. However, if you implement a 
   function as an EventInterceptor, your function can throw exception just like a regular function and the exception 
   will be returned to the calling function. This makes it easier to write interceptors.

---
## Version 1.12.30, 2/6/2020

### Added

1. Expose "async.http.request" as a PUBLIC function ("HttpClient as a service")

### Removed

N/A

### Changed

1. Improved Hazelcast client connection stability
2. Improved Kafka native pub/sub

---
## Version 1.12.29, 1/10/2020

### Added

1. Rest-automation will transport X-Trace-Id from/to Http request/response, therefore extending distributed trace 
   across systems that support the X-Trace-Id HTTP header.
2. Added endpoint and service to shutdown application instance.

### Removed

N/A

### Changed

1. Updated SimpleXmlParser with XML External Entity (XXE) injection prevention.
2. Bug fix for hazelcast recovery logic - when a hazelcast node is down, the app instance will restart the hazelcast 
   client and reset routing table correctly.
3. HSTS header insertion is optional so that we can disable it to avoid duplicated header when API gateway is doing it.

---
## Version 1.12.26, 1/4/2020

### Added

Feature to disable PoJo deserialization so that caller can decide if the result set should be in PoJo or a Map.

### Removed

N/A

### Changed

1. Simplified key management for Event Node
2. AsyncHttpRequest case insensitivity for headers, cookies, path parameters and session key-values
3. Make built-in configuration management optional

---
## Version 1.12.19, 12/28/2019

### Added

Added HTTP relay feature in rest-automation project

### Removed

N/A

### Changed

1. Improved hazelcast retry and peer discovery logic
2. Refactored rest-automation's service gateway module to use AsyncHttpRequest
3. Info endpoint to show routing table of a peer

---

## Version 1.12.17, 12/16/2019

### Added

1. Simple configuration management is added to event-node, hazelcast-presence and kafka-presence monitors
2. Added `BeforeApplication` annotation - this allows user application to execute some setup logic before the main 
   application starts. e.g. modifying parameters in application.properties
3. Added API playground as a convenient standalone application to render OpenAPI 2.0 and 3.0 yaml and json files
4. Added argument parser in rest-automation helper app to use a static HTML folder in the local file system if 
   arguments `-html file_path` is given when starting the JAR file.

### Removed

N/A

### Changed

1. Kafka publisher timeout value changed from 10 to 20 seconds
2. Log a warning when Kafka takes more than 5 seconds to send an event

---
## Version 1.12.14, 11/20/2019

### Added

1. getRoute() method is added to PostOffice to facilitate RBAC
2. The route name of the current service is added to an outgoing event when the "from" field is not present
3. Simple RBAC using YAML configuration instead of code

### Removed

N/A

### Changed

Updated Spring Boot to v2.2.1

---
## Version 1.12.12, 10/26/2019

### Added

Multi-tenancy support for event streams (Hazelcast and Kafka).
This allows the use of a single event stream cluster for multiple non-prod environments.
For production, it must use a separate event stream cluster for security reason.

### Removed

N/A

### Changed

1. logging framework changed from logback to log4j2 (version 2.12.1)
2. Use JSR-356 websocket annotated ClientEndpoint
3. Improved websocket reconnection logic

---
## Version 1.12.9, 9/14/2019

### Added

1. Distributed tracing implemented in platform-core and rest-automation
2. Improved HTTP header transformation for rest-automation

### Removed

N/A

### Changed

language pack API key obtained from environment variable 

---
## Version 1.12.8, 8/15/2019

### Added

N/A

### Removed

rest-core subproject has been merged with rest-spring

### Changed

N/A

---
## Version 1.12.7, 7/15/2019

### Added

1. Periodic routing table integrity check (15 minutes)
2. Set kafka read pointer to the beginning for new application instances except presence monitor
3. REST automation helper application in the "extensions" project
4. Support service discovery of multiple routes in the updated PostOffice's exists() method
5. logback to set log level based on environment variable LOG_LEVEL (default is INFO)

### Removed

N/A

### Changed

Minor refactoring of kafka-connector and hazelcast-connector to ensure that they can coexist if you want to include 
both of these dependencies in your project.

This is for convenience of dev and testing. In production, please select only one cloud connector library to reduce
memory footprint.

---

## Version 1.12.4, 6/24/2019

### Added

Add inactivity expiry timer to ObjectStreamIO so that house-keeper can clean up resources that are idle

### Removed

N/A

### Changed

1. Disable HTML encape sequence for GSON serializer
2. Bug fix for GSON serialization optimization
3. Bug fix for Object Stream housekeeper

By default, GSON serializer converts all numbers to double, resulting in unwanted decimal point for integer and long.
To handle custom map serialization for correct representation of numbers, an unintended side effect was introduced in 
earlier releases.

List of inner PoJo would be incorrectly serialized as map, resulting in casting exception. 
This release resolves this issue.

---

## Version 1.12.1, 6/10/2019

### Added

1. Store-n-forward pub/sub API will be automatically enabled if the underlying cloud connector supports it. e.g. kafka
2. ObjectStreamIO, a convenient wrapper class, to provide event stream I/O API.
3. Object stream feature is now a standard feature instead of optional.
4. Deferred delivery added to language connector.

### Removed

N/A

### Changed

N/A

---

## Version 1.11.40, 5/25/2019

### Added

1. Route substitution for simple versioning use case
2. Add "Strict Transport Security" header if HTTPS (https://tools.ietf.org/html/rfc6797)
3. Event stream connector for Kafka
4. Distributed housekeeper feature for Hazelcast connector

### Removed

System log service

### Changed

Refactoring of Hazelcast event stream connector library to sync up with the new Kafka connector.

---

## Version 1.11.39, 4/30/2019

### Added

Language-support service application for Python, Node.js and Go, etc.
Python language pack project is available at https://github.com/Accenture/mercury-python

### Removed

N/A

### Changed

1. replace Jackson serialization engine with Gson (`platform-core` project)
2. replace Apache HttpClient with Google Http Client (`rest-spring`)
3. remove Jackson dependencies from Spring Boot (`rest-spring`)
4. interceptor improvement

---

## Version 1.11.33, 3/25/2019

### Added

N/A

### Removed

N/A

### Changed

1. Move safe.data.models validation rules from EventEnvelope to SimpleMapper
2. Apache fluent HTTP client downgraded to version 4.5.6 because the pom file in 4.5.7 is invalid

---

## Version 1.11.30, 3/7/2019

### Added

Added retry logic in persistent queue when OS cannot update local file metadata in real-time for Windows based machine.

### Removed

N/A

### Changed

pom.xml changes - update with latest 3rd party open sources dependencies. 

---

## Version 1.11.29, 1/25/2019

### Added

`platform-core`

1. Support for long running functions so that any long queries will not block the rest of the system.
2. "safe.data.models" is available as an option in the application.properties. 
   This is an additional security measure to protect against Jackson deserialization vulnerability. 
   See example below:

```
#
# additional security to protect against model injection
# comma separated list of model packages that are considered safe to be used for object deserialization
#
#safe.data.models=com.accenture.models
```

`rest-spring`

"/env" endpoint is added. See sample application.properties below:

```
#
# environment and system properties to be exposed to the "/env" admin endpoint
#
show.env.variables=USER, TEST
show.application.properties=server.port, cloud.connector
```

### Removed

N/A

### Changed

`platform-core`

Use Java Future and an elastic cached thread pool for executing user functions.

### Fixed

N/A

---


## Version 1.11.28, 12/20/2018

### Added

Hazelcast support is added. This includes two projects (hazelcast-connector and hazelcast-presence).

Hazelcast-connector is a cloud connector library. Hazelcast-presence is the "Presence Monitor" for monitoring the 
presence status of each application instance.

### Removed

`platform-core`

The "fixed resource manager" feature is removed because the same outcome can be achieved at the application level. 
e.g. The application can broadcast requests to multiple application instances with the same route name and use a 
callback function to receive response asynchronously. The services can provide resource metrics so that the caller
can decide which is the most available instance to contact. 

For simplicity, resources management is better left to the cloud platform or the application itself.

### Changed

N/A

### Fixed

N/A
