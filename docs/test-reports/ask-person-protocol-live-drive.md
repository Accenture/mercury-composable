---
title: Test Report — Ask a person on a topic, the protocol's live drive
summary: Permanent record of the live drive of RFC-0022 - a graph asks a person through one question on a Kafka topic
  and is resumed through the question's signed link. Both engines, each with its Simple inbox, and the Inbox dashboard
  of both language packs, on one broker - a question answered through each gateway, two replies at the same moment, an
  expired token, refused replies, a gateway that is down and catches up, an agent and a person who hand a question
  over, and an ask node in a for_each and in a subgraph iteration, with the controls first; then the example's two
  assistants on a model through each pack's LLM helper, where an agent loop's approval and its question are asked on
  the topic and answered back into the loop. Every scenario held in the four combinations; the drive's own wrong
  checks are reported.
layer: reference
audience: [developer, architect]
keywords: [ask a person, RFC-0022, ask.person, ask.answer, notify.person, resume token, Kafka, Simple inbox,
  Inbox dashboard, gateway, screening, auto-pilot agent, for_each, x-iteration-index, agent loop, llm.run,
  LLM helper, live drive, Rust, Python, Node.js, test report]
---

# Test Report — Ask a person on a topic, the protocol's live drive

*The live drive of RFC-0022 (`draft-design-specs/ask-a-person-protocol.md`, step 7 of the build plan in its section
23), conducted 2026-12-25 (UTC). Four combinations, each built from `main`: the Java engine (mercury-composable
`b4a378fcc`) and the Rust engine (mercury `abfea949`), each as its Playground example with its own Simple inbox, and
the Inbox dashboard of the Python pack (mercury-python `81b7466`) and of the Node.js pack (mercury-nodejs
`58c22bb`). Until this drive each piece had been proven by a vector file that its twin shares and by a run of its
own on a local broker; no run had an engine and both gateways together. A second part, the same day and from the
same commits, drove the example's two assistants on a model through each pack's LLM helper. The proposal is open:
its decision follows this record.*

## Result in brief

- **Every scenario held in the four combinations:** nine steps and 131 checks in each, after two controls of three
  checks on each engine, and in the part with a model four steps and 75 checks in each. Two checks failed while
  the drive ran, and both were the drive's own (finding 8).
- **A question reaches both gateways and is answered through either.** The file's own command, as a person runs
  it, and the dashboard's API each brought the engine's decision back, and each gateway then showed who had
  answered through the other.
- **Of two replies one stands.** Sent at the same moment through both gateways, one was accepted and the other
  was answered 409, and both gateways named the same person. The drive saw the three ways the later reply can be
  refused (finding 3).
- **An expiry is told in two ways, and a gateway shows it without being told.** A reply after the token's expiry
  is answered 410 while the run still waits and 409 once the suspension is gone. The dashboard and the Simple
  inbox each marked the question expired by their own sweep.
- **A gateway that is down misses nothing.** Each gateway was stopped, missed a question, its answer and its
  notification, and held all three about five seconds after its start command.
- **An agent and a person hand a question over in the file.** A scripted agent followed the rules of the Simple
  inbox's README: it answered what a graph marked for it, handed over with `@human`, and was refused with 403
  when it answered a question screened `human`. The comments stayed in the file when the file was marked.
- **An ask node in an iteration publishes nothing.** Under the node's own `for_each` and in a subgraph that a
  parent runs for each element, the request was answered 400 with the rule's own reason, and the topic and the
  folder were as before. The same subgraph run by itself asked.
- **An agent loop's stop is a question, and the answer goes back into the loop.** With a model behind each pack's
  LLM helper, `order-assistant-next` asked a supervisor for the refund that its model proposed, and
  `plan-assistant-next` asked its owner to pick one of the plans that its model drafted. A Yes ran the call, a No
  refused it, a chosen option became the call's result, and the model's answer was the reply to the person's
  command. All 16 first runs waited for a person on the first attempt.
- **No log held a token, a person's id, an answer's text or a comment's text,** in any engine, gateway, broker or
  store log; the same words were found in the folders, which is the control. In the part with a model no log held
  the API key either, the helpers' logs included.
- **With the topics created first, no first message was late.** The first question of each combination was in
  the folder and in the dashboard within 69 ms of the engine's answer.

## What was driven

Seven graphs, deployed from a folder (`graph.model.automation`), the same files on both engines:

| Graph | What it is |
| --- | --- |
| `contract-review` | the example's deterministic graph, byte for byte: one question with a choice and a text, screened `both`, living two days |
| `review-short` | `contract-review` with a question and a suspension that live 20 seconds |
| `review-human`, `review-ai` | `contract-review` screened `human` and `ai` |
| `review-each` | `contract-review` with `for_each` on its ask node |
| `ask-only` | a root, the question's items, one `ask.person` node and its handler: it asks and ends |
| `review-fanout` | a root and one `graph.extension` node that runs `ask-only` for each element of `input.body.items` |

No model is involved in these seven: the items are graph data, so every answer of the engine is determined by the
request.

The agent of the hand-over is a script of the driver, not a model with a knowledge base. The subject is the
hand-over - who may pick a question up, how it is handed on, what the engine refuses - and not what an agent knows.

The part with a model added three graphs to the folder:

| Graph | What it is |
| --- | --- |
| `order-assistant-next` | the example's graph, byte for byte: an agent loop (`llm.run`) with two lookups and a refund; the refund is a marked write, so the loop stops and the graph asks a supervisor one yes/no item, screened `human` |
| `plan-assistant-next` | the example's graph, byte for byte: an agent loop whose one tool, `ask_owner`, is a question, so the graph asks the owner one choice item whose options the model wrote, screened `both` |
| `model-probe` | a root and one `llm.chat` node with a fixed prompt: the control that a helper and its model answer |

In these the model decides whether a run asks and what an option says. Their checks are therefore facts of
structure - a status, a type, a call's name and its status, a row, a file - and never what the model wrote.

## Setup

One machine, every process from a copy of its artifact outside the build folders.

| Piece | What ran |
| --- | --- |
| Broker | the `kafka-standalone` helper, Apache Kafka 4.4.0, one node; the consumer group protocol |
| Graph state | the `redis-standalone` helper, for the suspended runs |
| Inbox store | PostgreSQL 17.12 in a container, with the transcript audit schema and the inbox schema of the packs |
| Engine | the Playground example on port 8085, `-Dkafka.producer.enabled=true`, `ASK_TOKEN_KEY` from the environment; one engine at a time |
| Simple inbox | `extensions/simple-inbox` of the engine that runs, a folder for each combination, the consumer group `simple-inbox` |
| Inbox dashboard | `extensions/inbox-dashboard` of one pack on port 8093, `-Dinbox.store=postgres`, sign-in `none`, the consumer group `inbox-dashboard`; one pack at a time |
| LLM helper, in the part with a model | `extensions/llm-helper` of the pack that runs, the Python one on port 8086 and the Node.js one on 8087: the Claude API backend, the transcripts in memory, no audit store; the engine reaches it over Event-over-HTTP (`-Dllm.peer.port`) |

The Kafka clients are four: the Java client 4.4.0 in the Java engine and its Simple inbox, librdkafka 2.12.1 in
the Rust engine and its Simple inbox, librdkafka 2.16.0 in the Python dashboard and `@platformatic/kafka` 2.24.0 in
the Node.js dashboard. The topics `ask-person` and `notify-person` were created before any application started
(finding 2). The signing text was drawn at random for the drive, kept in a file for the engine's start, and removed
when the drive ended.

The driver is one script run once for each combination. A step records facts and checks, and a check is a fact of
structure: a status, a type, a state, a count. A reply through the Simple inbox is the command of the question's
file, its placeholders replaced as a person replaces them, with one addition that makes `curl` print the status.
A reply through the dashboard is `POST /api/inbox/messages/{id}/answer` with a person's name in `X-Inbox-User`.

For the part with a model the broker and the stores were started again, the topics created first, and each
combination was started afresh with its helper: the example's order book is in memory, and a refund is issued
once for an order. The model was pinned by a probe before the first assistant ran: `claude-haiku-5-5` answered
one `llm.chat` call, and both helpers ran with `-Dllm.model=claude-haiku-5-5`. The graphs name no model, and the
helper reads its API key from the environment.

## Controls

Each engine was started twice before its drive, without a gateway, and asked `contract-review`:

| Control | Java engine | Rust engine |
| --- | --- | --- |
| The producer is off (the example's default) | 503, `the question could not be published to topic 'ask-person'` | the same status and text |
| `ASK_TOKEN_KEY` is not set | 500, `ask.token.key is not set` | the same status and text |

In both the end offsets of the two topics were as before: nothing was published, and no run waited.

Every step has a control of its own where a check could hold for the wrong reason: the same command sent again
(409), the subgraph of the iteration step run by itself (it asks), the words of the log scan counted in the
folder (found), a gateway asked while it is down (no answer, no file).

The part with a model had two controls of its own. Before an assistant ran in a combination, `model-probe` was
answered 200 by the pinned model through that pack's helper. And with the helper stopped, each engine answered an
assistant's first request with 500, the type `error` and the loop's node as the source - `llm.chat failed` with
the refused connection - while the end offsets of the two topics stayed as they were: an assistant that cannot
reach its model asks nobody.

## Scenarios

The nine steps, each with the same checks in the four combinations:

| Step | What it does | Checks |
| --- | --- | --- |
| A reply through the file | asks, runs the file's command, reads both gateways, the notification and the topics; the same command again | 14 |
| A reply through the dashboard | asks, answers through the API, reads both gateways; a second answer through each gateway | 10 |
| Two replies | twice: one reply through each gateway, at the same moment and 150 ms apart | 15 |
| Refused replies | a choice that is no option, a token with two characters of its signature swapped, an item without an answer, then the right reply | 13 |
| The hand-over | four questions between a scripted agent and a person | 37 |
| Iterations | the ask node under a `for_each`, in a subgraph iteration, and the subgraph by itself | 9 |
| An expired token | a question of 20 seconds: a refused reply, a reply after the expiry, the two sweeps, a reply after the suspension | 10 |
| A gateway is down | each gateway stopped in turn across a question, its answer and its notification, then started | 15 |
| The logs | tokens, people's ids, an answer's text and a comment's text counted in every log and in the folder | 8 |

### A question answered through each gateway

`contract-review` answered `{"type": "waiting", "question_id", "expires_at"}`. The Simple inbox had written the
question's file and the dashboard held its row, both `open`, and no call of the dashboard returned the resume
link. The file's command was answered 200 with `{"type": "decided"}` and who answered; the file then read
`Answered by ... through simple-inbox`, the dashboard's row was `answered` with the same `answered_by`, the
notification was a second file and a row under the question, and the topics had gained one question, one answer
and one notification. The same command again was answered 409, `already-answered`.

Through the dashboard the call answered 200 with the engine's 200 as its outcome and the row `pending`; the row
became `answered` when the answer message arrived, and the file read `through inbox-dashboard`. A second answer
through the dashboard was refused with 409 by the dashboard, and the file's command with 409 by the engine.

### Two replies to one question

Sent at the same moment, the dashboard's reply stood in all four combinations and the file's command was answered 409.
With the file's command sent first and the dashboard's call 150 ms later, the file's reply stood, and the
later one was refused in two ways: in three combinations the dashboard had sent it and reported the engine's 409
as the outcome, and in one the answer message had already arrived and the dashboard answered 409 itself, sending
nothing. In every case one answer message and one notification were published, and both gateways named the reply
that stood.

### Replies that the engine refuses

| The reply | Status | The engine's reason |
| --- | --- | --- |
| a choice that is not an option, through the dashboard | 400, as the call's outcome | `item 'wording' takes the value of one of its options` |
| the file's command with two characters of the token's signature swapped | 401 | `the token's signature is invalid` |
| an item without an answer, through the dashboard | 400, as the call's outcome | `item 'note' is not answered` |
| an answer of kind `ai` for a question screened `human` | 403 | `an answer of kind ai is refused for a question screened human` |

After each the file was `open` and the dashboard's row was `open` again, and the right reply after them was
answered 200. The drive kept the reason of the first, the second and the fourth; the third's is the engine's
text for that refusal, of which the drive read the status.

### An expired token

`review-short` asks a question that lives 20 seconds, as its suspension does. A refused reply at 6 seconds was
answered 400 and suspended the run again for a fresh 20 seconds, while the token kept its expiry. A right reply
at 22 seconds was answered **410**, `the token has expired`: the run still waited, so `ask.answer` read the
token. The dashboard marked the row `expired` at its next sweep and refused an answer to it with 410 without
sending anything, and the Simple inbox marked the file `expired` at its own sweep. A reply at 47 seconds, when
the last suspension was gone, was answered **409**, `already-answered`: nothing waited, so the graph's gate
answered and the token was not read.

### A gateway that is down

With the Simple inbox stopped, a question was asked and answered through the dashboard, and the folder had no
file. Started again, the Simple inbox wrote the question as `answered`, with who had answered through the
dashboard, and the notification, 5.1 to 6.6 seconds after its start command in the three combinations whose
time was kept. With the dashboard stopped, a
question was asked and answered through the file's command, and the dashboard did not answer. Started again, it
held the question as `answered` with who had answered through the file, and the notification, 4.7 to 5.1 seconds
after its start command. The times include the start of the process and its group's first assignment.

### An agent and a person

The agent follows the rules that `extensions/simple-inbox/README.md` gives: it picks up a file whose screening is
`ai` or `both` while its state is `open`, and answers with a command of the file with `"kind":"ai"` and its own
name.

1. **Screened `both`.** The agent answered, the engine accepted, and both gateways showed `(ai)` as the kind.
2. **Screened `ai`.** The agent did not answer: it added a comment that begins with `@human`. The person answered
   with the file's command, which the engine accepts for any screening, and the comment was still in the file
   after the file was marked.
3. **Screened `human`.** The file is not the agent's to pick up. The person asked with a comment that begins with
   `@ai`; an answer of kind `ai` was refused with 403 and the question was as it was; the agent added what it
   found as a comment, and the person answered. Both comments stayed.
4. **Screened `both`, delegated.** The person handed the question to the agent with `@ai` and the context, and the
   agent's answer was accepted.

The file of the third question, as the drive left it:

```text
- Question `...` of graph `review-human`, case `java-python-s7c-9dc3b6`
- Screening: `human` - Expires: 2026-12-26 19:17:34 -08:00 - State: answered
- Answered by `jane.doe` (human) through `simple-inbox` at 2026-12-24 19:17:35 -08:00
...
## Comments
...
- 2026-12-24 19:17 jane.doe: @ai what does the supplier policy say about a liability cap?
- 2026-12-24 19:17 drive-agent: the supplier policy caps liability at the contract value
```

A comment stays in its file: the dashboard knows nothing of it until the protocol's `comment` type is built, which
is the next step of the build.

### An ask node in an iteration

`review-each`, with two clauses in the request, and `review-fanout`, with two elements, were each answered 400:
`ask.person does not run in a for_each iteration (node 'ask') - one question for each suspension: put what must
be answered into the items of one question`. Three seconds later the end offset of `ask-person` and the number of
files in the folder were as before. `ask-only` run by itself answered 200, its question was on the topic and in
the folder, and it expired there 30 seconds later, since nothing waits for it.

### The two assistants, with a model

Four steps in each combination:

| Step | What it does | Checks |
| --- | --- | --- |
| The probe | one model call through the helper | 2 |
| The order assistant | two lost orders: an agent's Yes and then the supervisor's Yes through the file; the supervisor's No through the dashboard | 32 |
| The planning assistant | two tasks: the agent picks the second option through the file; a person sends a value that is no option and then picks the first through the dashboard | 32 |
| The logs | tokens, people's ids and the API key counted in every log, the helper's included; the helper's model calls read | 9 |

**The order assistant.** Asked about an order that the carrier lost, the model looked the order up, then its
shipment, and on its third turn called `issue_refund`. The tool is a marked write, so `llm.run` stopped with the
call and the graph asked: `{"type": "waiting", "question_id", "items"}` with one `yes_no` item whose context is
the call - its name, its route `demo.refund.issue` and its input, the order's id in it - published on
`ask-person` with the screening `human`. The file held the call's facts with a Yes and a No command, and the
dashboard's row named the graph, the node `ask` and turn 3. A Yes of kind `ai` through the file's command was
refused with 403, and nothing was published. The supervisor's Yes through the same command was answered 200 with
`{"type": "answer", "run": "resume", "turn": 4}`: the loop had run the call that the question showed, with the
status `ok`, the model had written its answer, and that answer was the reply to the supervisor's command. Both
gateways then named the supervisor, the graph's report was a notification under the question in both, and the
same command again was answered 409. For the second order the supervisor answered No through the dashboard: the
outcome was the engine's 200 with the assistant's answer, and the call's status was `refused` - it was not run.

**The planning assistant.** The model drafted the plans and called `ask_owner` on its first turn. The tool is a
question, so the graph asked one `choice` item whose prompt and options the model wrote - three options in each
of the eight questions - with the screening `both`, and the file held one command for each option. The agent
answered with the second option's command and `"kind":"ai"`: it was accepted, the answer message held that
option's value, the call's status was `answered`, and the model wrote the plan on turn 2. For the second task a
person sent a value that is no option through the dashboard - the engine's 400, `takes the value of one of its
options`, as the call's outcome, with the row open again - and then picked the first option, which was accepted
the same way.

**The logs.** No log of this part held a token, a person's or the agent's id, or the API key; the tokens and the
ids were found in the folders. The helpers' own lines count 13 model calls in each combination - the probe, four
for each order and two for each task - every one on the pinned model.

## Findings

1. **The protocol held between every pair of its implementations.** The engine's three functions in Java and in
   Rust, the Simple inbox in Java and in Rust and the Inbox dashboard in Python and in Node.js exchanged 59
   questions, 51 answers and 51 notifications; the inbox table ended with 51 questions answered and 8 expired, and
   the four folders with the same 59. No record was dead-lettered: neither gateway's dead-letter topic was
   created.
2. **With the topics created first, the first message was not late.** The step 6 build had measured a first
   delivery of seconds when a topic is created after a consumer subscribed. Here the first question of each
   combination was in the folder 44 to 69 ms after the engine's answer and in the dashboard 16 to 58 ms after
   it, and the median over a combination's questions was 7 to 10 ms for the file and 18 to 28 ms for the row.
   The times are the driver's, which looks every 20 ms.
3. **A later reply is refused in one of three places.** By the engine when both replies reach it; by the engine
   again, reported as the outcome of the dashboard's call, when the dashboard sends a reply after another gateway's
   was accepted; and by the dashboard itself, with nothing sent, once the answer message has arrived. A caller
   reads 409 in each.
4. **410 and 409 for a late reply.** A gateway author meets both: 410 while the run still waits with a token
   past its expiry, which happens after a refused reply has suspended the run again, and 409 once nothing
   waits. The dashboard maps an expired row to its own 410.
5. **A gateway shows an expiry by its own clock.** Nobody announces one. The dashboard's sweep runs every 15
   seconds and the Simple inbox's every 30, so the two gateways show `expired` at different moments.
6. **A stopped gateway catches up from its consumer group,** in the order of the notify topic: the answer, then the
   notification, 14 ms apart in one run that was read to the millisecond.
7. **The engines log a refusal without its content.** A refused reply is one ERROR line of the graph's exception
   handler with the status and `error body not written`, followed by the number of the body's keys; the refusal
   of an iteration is logged with its text, which names a node and holds nothing of a question.
8. **Two checks were the drive's own errors.** The second race expected the file's reply to win because it left
   30 ms earlier; starting `curl` takes longer, the dashboard's reply stood, and the protocol had done what it
   promises - one reply stands. The check now holds for either winner, and the head start is 150 ms. The
   gateway-down step read the dashboard's row at the moment it became `answered` and found no notification; the
   notification's row was written 14 ms later. The check now waits for it. The first was corrected before the
   Rust engine was driven and run again on both Java combinations; the second failed in the last combination
   alone, was run again there, and had held in the other three in its first form.
9. **The loop's stop and the protocol's question fit, on both engines and through both helpers.** `ask.person`
   made the item from the loop's `approval.calls` - a yes/no for a marked write, a choice for a call that asks -
   and `ask.answer` returned the decisions in the shape that `llm.run` takes, so the same hold path carried a
   refund's approval, its refusal and an owner's choice. The four combinations published 16 questions, 16 answers
   and 16 notifications; the inbox table holds the 16 questions as answered, and each folder 4 answered questions
   and 4 notifications.
10. **A person's reply returns with the model's answer.** The reply to a file's command or to the dashboard's call
    came back when the loop's next turn had ended, 1.1 to 2.0 seconds after it was sent, and the dashboard holds
    its call for that time, since the outcome is the engine's reply. The first run of an assistant reached its
    question after 2.4 to 3.4 seconds for an order, which takes three model turns, and 1.6 to 2.6 seconds for a
    task, which takes one.
11. **The model asked every time, which is a fact of this drive and not a promise.** Each of the 16 first runs
    waited for a person on its first attempt; the driver allows three. The helpers logged 52 model calls on
    `claude-haiku-5-5`, by their own lines 200 input tokens outside the cache, 43,344 read from the cache and
    9,064 output tokens; a line does not count what a call writes to the cache. A first look by hand, before the
    driver's steps for this part were written, added six calls on the Java engine with the Python helper and left
    one planning question open. The driver's log step failed once on its own error - it sorted the calls' statuses,
    and the probe's line has none - and was corrected before its record was kept.

## Not covered

- **Of the two assistants:** a model other than the pinned one; the helper's transcripts on Redis and its audit
  store beside the hold path; a question of an assistant that expires; a run in which the model asks a second
  time or stops without an answer; and two replies to an assistant's question at the same moment.
- **A real agent** with a knowledge base in the hand-over, and the dashboard's side of a comment, which is the
  `comment` type of the build's next step.
- **Sign-in:** the dashboard ran with `inbox.auth=none`. Its `oauth2` mode is held by the packs' tests.
- **An engine that relays the dashboard's API for the UI,** and the Inbox page itself (RFC-0024).
- **More than one instance** of an engine, of the Simple inbox or of the dashboard, and both packs' dashboards
  together beside an engine. The two packs' dashboards ran on one database and in one group in the build of step
  5, without an engine.
- **A store or a broker that goes away** during a question, and the open ruling on a message that arrives while
  the dashboard's store does not answer.
- **A broker with TLS or SASL, a cluster of several brokers, and the classic group protocol.**
- **The reply as a `PUT` or a `PATCH`,** and a resume link on another host than the engine's.

## Reproduce by hand

```bash
# the stores, and the two topics before any application starts
java -jar helpers/redis-standalone/target/redis-standalone-<version>.jar
java -jar helpers/kafka-standalone/target/kafka-standalone-<version>-exec.jar
# create ask-person and notify-person with any Kafka client, one partition each

# the engine and its Simple inbox; the signing text from the environment
export ASK_TOKEN_KEY='a long random text'
java -Dkafka.producer.enabled=true -jar examples/minigraph-playground/target/minigraph-playground-<version>.jar
SIMPLE_INBOX_FOLDER=/tmp/questions/inbox java -jar extensions/simple-inbox/target/simple-inbox-<version>.jar

# a pack's Inbox dashboard on its PostgreSQL (its README has the two schema scripts)
mercury-serve extensions/inbox-dashboard/inbox_dashboard.py -Dinbox.store=postgres -Dinbox.postgres.ssl=false

# ask, then answer through the file or through the dashboard
curl -s -X POST http://127.0.0.1:8085/api/graph/contract-review -H 'content-type: application/json' \
  -H 'x-correlation-id: contract101' \
  -d '{"contract": "C-2041", "clause": 14, "supplier_wording": "The liability is limited to the contract value."}'
curl -s -X POST http://127.0.0.1:8093/api/inbox/messages/<question id>/answer -H 'content-type: application/json' \
  -H 'X-Inbox-User: jane.doe' \
  -d '{"answers": [{"id": "wording", "value": "supplier"}, {"id": "note", "value": "Accepted as drafted"}]}'

# with a model: a pack's LLM helper, its API key from the environment, then an assistant
mercury-serve extensions/llm-helper/llm_helper.py -Dllm.model=claude-haiku-5-5
curl -s -X POST http://127.0.0.1:8085/api/graph/order-assistant-next -H 'content-type: application/json' \
  -H 'x-correlation-id: order101' -d '{"question": "My order ORD-1002 never arrived. Can you help?"}'
curl -s -X POST http://127.0.0.1:8085/api/graph/plan-assistant-next -H 'content-type: application/json' \
  -H 'x-correlation-id: plan101' -d '{"task": "Ship the payment-service migration"}'
```

The Rust engine is `cargo run -p minigraph-playground -- -Dkafka.producer.enabled=true` with
`cargo run -p simple-inbox`, and the Node.js dashboard is
`node dist/src/cli.js extensions/inbox-dashboard/inbox-dashboard.mjs` with the same two settings. The drive's
variants of `contract-review` change one mapping each: `text(20s) -> ttl` with the suspend node's `ttl` for
`review-short`, `text(human) -> screening` and `text(ai) -> screening`, and
`"for_each": ["input.body.clauses -> model.each"]` on the ask node for `review-each`.

The Node.js helper is `node dist/src/cli.js extensions/llm-helper/llm-helper.mjs` on port 8087. The Java example
reaches the Python helper's port by default and the Rust example the Node.js helper's; `-Dllm.peer.port` names the
other. An order's refund is issued once in a run of the example, so a second case takes ORD-1004.

## What this record settles for the RFC

Step 7 of the build plan asks for a drive, controls first, on both engines and both packs with a broker and the
two gateways running together: a question answered through each, two replies to one question, an expired token, a
refused reply, a gateway that is down and catches up, an auto-pilot hand-over, and an ask node under `for_each`
and in a subgraph iteration, each refused before a question is published. Each was driven in the four
combinations and held. The two assistants, which the retirement of ADR-0039's extensions will lean on, were then
driven with a model in the same four combinations and held. What the drive did not cover is listed above.
