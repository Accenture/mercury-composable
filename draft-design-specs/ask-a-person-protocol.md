# Ask a person, the protocol - the engine asks over a topic and is resumed through a signed link; gateways deliver, collect and record - design spec

**Status:** ACCEPTED - promoted to [ADR-0043](../docs/arch-decisions/ADR.md#adr-0043) on 2026-12-25 (the maintainer),
after the live drive of section 23's step 7; this spec stays as the design record. Round 1 was written on
2026-12-22 (Claude Code for the maintainer) from the maintainer's design note and architecture diagram of that
day, and from his rulings on the eight points that the study of the note raised. Round 2, 2026-12-23, records his
review of round 1: his answers to its eight questions and one instruction (section 18). Steps 1 to 7 of section
23 are built, and section 24 has the notes of each. Step 8, the `comment` type, is being built: its contract and
the Simple inbox of both engines first (section 24). Step 9, the retirement of ADR-0039's extensions, is not
built. Neither step is part of the decision.
Raised as RFC-0022 in [`docs/arch-decisions/RFC.md`](../docs/arch-decisions/RFC.md).
**Serves:** `bp-agent-orchestration` → `vision-mercury-composable` (Track 2, the graph as AI SDLC).
**Supersedes:** [ADR-0039](../docs/arch-decisions/ARCHIVE.md#adr-0039) (raised as RFC-0014; its design
record is [`ask-a-person-channel.md`](./ask-a-person-channel.md)). That design was built in both language packs,
released with 4.12.31 and used; this paper streamlines and standardizes it.
**Stands:** ADR-0033 (the loop, its approval block and the ask row), ADR-0036 (the tools) and the published
[Workflow Suspension](../docs/guides/knowledge-graph/workflow-suspension.md) guide - the engine's suspend and resume
are used as they are. ADR-0035 stands for this paper; its working store is the subject of a proposal of its own.
**Not in this paper** (the scope agreed on 2026-12-22, three proposals): the LLM helper's transcript in PostgreSQL
alone, without the Redis working store; and the Playground UI built from modules, with the Inbox dashboard UI as one
of them. This paper defines the Inbox dashboard's backend and its API, which is the seam the UI stands on.
**Repo scope:** the engines (Java first, Rust in lockstep) - an elective extension `ask-person` with three functions,
one header in the graph context of `graph.task`, the Playground's reference graphs, a sample gateway
`simple-inbox` among the extensions (R19), the guide. The language packs (Python first, Node.js in lockstep) - an extension `minimalist-kafka`
and the Inbox dashboard's backend, `inbox-dashboard`. Retired once this design is proven by its live drives (R16):
the packs' `ask-person`, `agent-question` and `agent-question-ui`.

---

# Part I - The protocol

## 1. Why a redesign

ADR-0039 put the person into the loop: the graph's hold path called `person.ask` in a language pack, the pack issued
a signed ticket and a link to its own reply page, called each configured channel route, took the answer at its reply
endpoint and resumed the graph through an allowlist of graph entries. It works, and its use showed where it is
heavier than it needs to be. The maintainer's reasons (2026-12-22):

- **Suspend and resume are the engine's.** Workflow coordination is the engine's responsibility, so the engine issues
  the resume link, and "the language packs should have no knowledge of suspend/resume". Under ADR-0039 the pack held a
  ticket key, an allowlist of entries and a page that read the wait from the engine by a re-advice.
- **Loose coupling by store-and-forward.** A Kafka topic between the engine and whatever delivers the question. The
  engine publishes and is done; a gateway that is down, slow or added later reads the topic when it can.
- **Gateways plug in.** One standardized message format, so that the field writes a gateway for a chat, mail or a
  ticketing system without reading this project's code.
- **One inbox for an occasionally connected person.** The Inbox dashboard keeps the questions, the answers and the
  notifications, shows what is unanswered and lets a person browse the history beside the transcripts.

## 2. Principles

- **P1 - The engine owns the wait.** It issues the resume link, verifies the token that the link carries, accepts the
  first reply and publishes the answer. No other component can say that a question was answered.
- **P2 - The engine publishes and knows no gateway.** `ask.person` hands one message to a publish route and a topic
  name. What reads the topic is not its concern. This is ADR-0039's rule "the tool sends an event and knows no
  channel", with a topic in place of a list of routes.
- **P3 - A gateway is a trusted application; a person's browser is not.** A gateway authenticates to Kafka and is
  trusted by the engine for what it says about who answered. A person signs in to a gateway, never to the engine.
- **P4 - One reply path.** Every answer, from any gateway, is an HTTP request on the resume link. The first reply
  wins, and the answer message on the notify topic is the only confirmation that a question is answered.
- **P5 - A message stands on its own.** Each message carries its identity and what it refers to. A consumer needs no
  order between messages and no other message to understand one.
- **P6 - Screening is designed, not decided at run time.** Whether an AI agent, a person or both may answer a
  question is a value on the graph's node, proposed by the AI companion, agreed with the human collaborator and
  certified with the graph.
- **P7 - A reply never starts a fresh run, and a fetch of the link never answers.** Both hold from ADR-0039.
- **P8 - Limits are declared.** What the design does not cover is listed in section 22 and goes into the guide's
  design rules; it is not engineered around. One rule is enforced, on the maintainer's instruction: a question is
  never asked from a `for_each` iteration (4.1).

## 3. The flow

1. A graph node needs a person. An AI node gets there when `llm.run` returns `status: approval` - a marked write, or
   the model's call of the ask row. A deterministic node gets there by its own logic.
2. The graph routes to a node that calls **`ask.person`**. The function builds the question, issues the token and the
   resume link, and publishes one question message to the question topic (`ask-person` unless the node names
   another).
3. The graph stages its reply to the caller and **suspends** through `graph.suspend`, as any graph does.
4. Every gateway reads the question under its own consumer group, so each of them gets every message. The Inbox
   dashboard saves it and tells the connected browsers. The Simple inbox writes a Markdown file. A field gateway posts
   it to its messaging system.
5. A person or an AI agent answers through a gateway. The gateway sends the answer to the **resume link**: an HTTP
   `POST` on the graph's own REST endpoint with the headers that the message gave it.
6. The engine resumes the graph. The node after the suspension calls **`ask.answer`**, which verifies the token and
   the answer, publishes one answer message to the notify topic (`notify-person`) and hands the answer to the graph.
7. Every gateway reads the answer and marks the question answered, whichever gateway collected it. A second reply
   finds nothing waiting and is told `already answered`.
8. The graph may publish a notification at any point through **`notify.person`** - a progress advisory, the outcome
   of a run - to the notify topic. A notification asks for nothing.

## 4. The engine's functions

An elective extension, `extensions/ask-person` in the Java repository and the crate `mercury-ask-person` in the Rust
port, as `llm.run` is the extension `agent-loop`. A graph reaches each function with `graph.task`. The engine core
gains no dependency: the extension publishes through a route name, by default the `simple.kafka.notification`
function of `minimalist-kafka`, which the application adds as its own dependency. It gains one header, by which a
function can tell that a request is one iteration of a `for_each` (4.1).

### 4.1 `ask.person`

| Input | Required | Meaning |
| --- | --- | --- |
| `correlation_id` | yes | the transaction, mapped from `model.cid` |
| `description` | yes | the use case in the author's words; the function never invents text |
| `summary` | yes | one line a chat or a list can show |
| `details` | no | a longer text |
| `items` | one of `items`, `calls` | what must be answered, in the standard shape of section 9.2 |
| `calls` | one of `items`, `calls` | the loop's `approval.calls` block; the function derives the items (section 9.5) |
| `context` | no | facts the author wants shown with the question, as a JSON object |
| `screening` | no | `human` (the default), `ai` or `both` (section 9.4) |
| `ttl` | yes | the suspend node's own time to live, so the token expires when the suspension does |
| `turn` | no | the loop's turn, or a flow's stage |
| `conversation` | no | the transcript's conversation id, when an AI node led to the question |
| `topic`, `notify_topic` | no | the node's own topics; the defaults are section 8's |

The graph and the node come from the `x-graph-id` and `x-node` headers that `graph.task` sets on every task request
after the input mapping (ADR-0035), so a mapping cannot name another graph.

The function validates the input, gives the question an id (32 hexadecimal characters), computes `expires_at`, issues
the token, builds the `resume` object and publishes the message. It waits for the broker's acknowledgement. A
question that could not be published is a wait that nobody can answer, so the function fails and the node's
exception handler decides; the reference graphs stop with the error. It returns `{question_id, expires_at,
question, notify_topic}`, where `question` is the message without its `resume` object, and for the loop's calls
also `calls`, `{id, ask}` for each call that waits (section 24). The graph keeps it in the model
(`result -> model.ask`), where `ask.answer` reads it after the resume. The token is not kept in the model.

**One question for each suspension, enforced** (R17). A `for_each` on the node would send one request for each
element, so one question and one token for each, for a single suspension and a single place in the model for the
question that waits. People would receive questions that no reply can answer. `ask.person` therefore refuses a
request that is one iteration of a `for_each`, with status 400 and before it publishes anything.

- **How it knows.** A function cannot tell an iteration from any other request today: `graph.task` sets `x-graph-id`
  and `x-node`, and neither says so. The graph context gains `x-iteration-index`, the header that a subgraph iteration
  already carries. `graph.task` sets it on a request when the node itself carries `for_each`, and when the graph
  runs as one iteration of a parent's `for_each`, which the engine keeps as `model.iteration_index`. It is absent
  otherwise. The header is generic: the engine learns nothing of this extension, and the rule stays in the function.
- **Both forms are refused.** The second is a subgraph that asks, run by a parent's `for_each`. Each of its
  iterations has a suspension of its own, but the resume link does not name the iteration, so a reply would find no
  record. A link that named it would tie a person's answer to a position in an array, which the suspension guide
  declares safe only while the array is appended to.
- **The way out is in the refusal.** Several things to ask in one wait are the items of one question (section 9.2),
  and a deterministic node maps `items` from a list. The refusal names the node and says so.

### 4.2 `ask.answer`

Called by the node at which a resumed run continues.

| Input | Mapped from | Meaning |
| --- | --- | --- |
| `question` | `model.ask.question` | the question as it was asked |
| `correlation_id` | `model.cid` | the transaction of this request |
| `token` | `input.header.x-resume-token` | the token the reply presents, if any |
| `answers` | `input.body.answers` | the reply's answers |
| `answered_by` | `input.body.answered_by` | the gateway's statement of who answered |
| `notify_topic` | `model.ask.notify_topic` | the question's notify topic; the default topic when it is not mapped |
| `calls` | `model.ask.calls` | for the loop only: the calls that wait, so that `decisions` is returned |

- **A request without a token is not a reply.** It is the caller's own retry or poll. The function returns
  `{accepted: false}` and the graph holds again with the same staged reply. Nothing is published.
- **A request with a token is verified, in this order:** the signature under the current or the previous key; the
  token's graph and correlation id against the request's; its expiry; its question id against the question that
  waits; who answered, as a kind, an id and a gateway; the screening rule; every item answered exactly once with a
  value that fits its kind.
- **An accepted answer is published before it is returned.** The function publishes the answer message to the
  question's notify topic and waits for the acknowledgement. If the publish fails, the reply is refused with 503 and
  the question stays open, so "answered" on the topic and "resumed" in the engine never disagree.
- It returns `{accepted: true, question_id, answers, answered_by, answered_at}`. When the items came from the loop's
  `calls`, it also returns `decisions` in the shape `llm.run` takes: `{id, approved, note}` for a marked write, with
  who answered and when prefixed to the note as ADR-0039 does, and `{id, answer}` for an ask row.

| Refusal | Status | The question afterwards |
| --- | --- | --- |
| the token is malformed or of another version, or its signature, graph or correlation id is wrong | 401 | open |
| the token is past its expiry | 410 | expired |
| the token is for another question of this transaction | 409 | open |
| `answered_by` without a kind, an id or a gateway | 400 | open |
| an answer of kind `ai` for a question screened `human` | 403 | open |
| an item unanswered, answered twice, or a value that does not fit | 400 | open |
| the answer could not be published | 503 | open |

A refusal names the reason and never the token (ADR-0040).

### 4.3 `notify.person`

Input: `correlation_id`, `summary`, optional `details`, `turn`, `question_id` (the question it follows) and `topic`.
It publishes one notification message and returns its `id` and `time`. The reference graphs give the node a handler
of its own, so a broker that is down never stops a run for a notification.

## 5. The resume link and the token

The **resume link** is the `resume` object of a question message - the method, the URL and the headers of the request
that answers it:

```json
"resume": {
  "method": "POST",
  "url": "https://graphs.example.com/api/graph/contract-review",
  "headers": {"X-Correlation-Id": "contract101", "X-Resume-Token": "v1.eyJjIjoi..."}
}
```

A gateway sends `method` to `url` with `headers` as given and adds `content-type: application/json` and the reply
body. It never builds a header by itself, so an installation that renames its correlation id header
(`http.correlation.id.header`) changes no gateway. The URL is the graph's own REST endpoint: a resume is an ordinary
request on the graph, as the suspension guide teaches it. The token travels in a header, so the reply body holds only
the answer and a person can edit it by hand.

The **token** is ADR-0039's ticket, issued by the engine: `v1.<payload>.<mac>`, the canonical JSON of `{g, c, q, e}` -
the graph, the correlation id, the question id and the expiry - and its HMAC-SHA256 under `ask.token.key`, each part
base64url without padding. It holds no question text, no business data and no person. It is stateless: the engine
verifies it with the key alone, and every engine instance of an installation shares the key. `ask.token.previous-key`
verifies during a rotation. A gateway treats the token as opaque.

Possession of the token is the authority to answer. The token is on the question topic, so who may read that topic
decides who may answer (section 16).

## 6. The reply

```bash
curl -s -X POST 'https://graphs.example.com/api/graph/contract-review' \
  -H 'content-type: application/json' \
  -H 'X-Correlation-Id: contract101' -H 'X-Resume-Token: v1.eyJjIjoi...' \
  -d '{"answers": [{"id": "a1", "value": "2", "note": "Agreed with legal"}],
       "answered_by": {"kind": "human", "id": "jane.doe", "via": "simple-inbox"}}'
```

- `answers` holds one entry for each item: its `id`, a `value` - `true` or `false` for `yes_no`, the option's `value`
  for `choice`, a string for `text` - and an optional `note`.
- `answered_by` is the gateway's statement: `kind` is `human` or `ai`, `id` names the person or the agent, `via` names
  the gateway.
- **A 2xx means the engine accepted the answer.** The body is whatever the graph stages next - a further wait, or
  the run's result. A gateway does not mark the question answered on it: it waits for the answer message.
- **Any other status leaves the question as it was** for the gateway, which shows the reason. 409 with
  `already-answered` means that nothing waits for this transaction: another reply was first, and its answer message
  is on the topic or on its way.

## 7. The hold path on a graph

The reference shape, wired from the engine's existing vocabulary. The Playground ships it three times:
`order-assistant-next` (a marked write) and `plan-assistant-next` (the ask row), beside the shipped graphs until the
live drive and swapped for them at the retirement (the maintainer, 2026-12-23), and `contract-review`, a
deterministic graph that asks.

```mermaid
flowchart LR
    root(["root"]) --> resume
    resume -->|"no record"| gate{"gate"}
    gate -->|"no token: a new run"| work["the graph's work"]
    gate -->|"token: nothing waits"| answered["answered (409)"]
    work --> ask["ask<br>(ask.person)"]
    ask -.->|failed| askfailed["ask-failed<br>(the run stops)"]
    ask --> hold["hold<br>(checkpoint)"]
    hold -->|pause| suspend[["suspend"]]
    hold -->|"a resumed run<br>starts here"| answer["answer<br>(ask.answer)"]
    answer --> settle{"settle"}
    settle -->|accepted| next["the graph continues"]
    settle -->|"no token"| hold
    answer -.->|refused| refused{"refused<br>(stages the refusal)"}
    refused --> hold
```

- **Ask, then hold, then suspend.** `ask` is a `graph.task` node on `ask.person`, without `for_each` (4.1). `hold` is
  a checkpoint: it stages the reply to the caller - `{type: "waiting", question_id, expires_at}`, without the token -
  and pauses. A resumed run continues at `answer` and never runs `ask` again, so a question is published once.
- **The gate tests one thing,** and it stays on the graph (R9). On the resume node's fresh path a request that
  carries `X-Resume-Token` is a reply that found nothing waiting: it is answered 409 `already-answered` and starts
  nothing. A request without the header is a new run. ADR-0039's gate probed the request's shape; this one reads a
  header.
- **A refusal holds again.** `refused` stages the refusal's status and reason and returns to `hold`, which pauses
  again. So does a request without a token.
- **What ADR-0039's hold path had and this one has not:** the call to a pack and its handler for a pack that is
  down; the acknowledgement advice after a decision, since the answer message is the acknowledgement; the re-advice
  that the pack's reply page read the wait with; the Event-over-HTTP entry for `person.ask`; and the second ask
  after a failure of the loop (section 24).
- The exact statements of each node were settled in the build with the Playground's graphs and their tests, as
  ADR-0039's were (section 24, and the guide `docs/guides/ask-a-person-protocol.md`).

## 8. Configuration of the extension

| Key | Default | Meaning |
| --- | --- | --- |
| `ask.token.key` | none | the HMAC key; `ask.person` refuses to issue without it, naming the key |
| `ask.token.previous-key` | none | accepted for verification during a rotation |
| `ask.resume.url` | `http://127.0.0.1:${rest.server.port}/api/graph/{graph_id}` | the graph endpoint as a gateway reaches it; `{graph_id}` is replaced. A URL that holds a user id and a password is refused (ADR-0040) |
| `ask.topic.question` | `ask-person` | the question topic of a node that names none |
| `ask.topic.notify` | `notify-person` | the notify topic of a node that names none |
| `ask.publish.route` | `simple.kafka.notification` | the function that publishes: a `topic` header and a JSON body |

Each key holds a value and no key lies under another that holds one (the configuration reference's *Naming a key*).
Topics are a field decision: several graphs may share one pair, a graph may have its own, and a node may name its
own. The publish route is a route name, so an installation without Kafka binds another publisher with the same
contract, and the tests bind a recorder.

---

# Part II - The messages

## 9. The standardized format

One JSON object in UTF-8 for each Kafka record. Four types: `question` on the question topic, and `answer`,
`notification` and `comment` on the notify topic. The engine publishes the first three, and a gateway the fourth
(9.7). Field names are in snake case, as the event of ADR-0039 was.

### 9.1 The fields every message has

| Field | Meaning |
| --- | --- |
| `spec` | `ask-person/1`: the format and its major version. A consumer ignores a field it does not know, ignores a message whose `type` it does not know, and refuses a major version it does not know |
| `type` | `question`, `answer`, `notification` or `comment` (9.7) |
| `id` | the message's own id, 32 hexadecimal characters. A redelivery repeats it |
| `time` | when the engine built it, UTC, ISO 8601 with milliseconds; a comment's is its gateway's (9.7) |
| `graph_id` | the graph, or a flow's id |
| `correlation_id` | the transaction; it joins the transcript tables of ADR-0035 |
| `node` | the node that asked, answered or notified; a comment has none |
| `turn` | optional: the loop's turn or a flow's stage |

### 9.2 A question

```json
{
  "spec": "ask-person/1",
  "type": "question",
  "id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06",
  "time": "2026-12-22T07:30:20.001Z",
  "graph_id": "contract-review",
  "correlation_id": "contract101",
  "node": "ask",
  "turn": 2,
  "description": "Contract review: a clause needs the owner's decision",
  "summary": "Clause 14 differs from the template",
  "details": "The supplier's draft limits liability to the contract value; the template names no limit.",
  "items": [
    {"id": "a1", "kind": "choice", "prompt": "Which wording applies?",
     "options": [{"value": "1", "label": "Keep the template"},
                 {"value": "2", "label": "Accept the supplier's wording"}]}
  ],
  "screening": "both",
  "expires_at": "2026-12-24T07:30:20Z",
  "conversation": "0f8e7d6c5b4a39281706f5e4d3c2b1a0",
  "resume": {
    "method": "POST",
    "url": "https://graphs.example.com/api/graph/contract-review",
    "headers": {"X-Correlation-Id": "contract101", "X-Resume-Token": "v1.eyJjIjoi..."}
  }
}
```

`description`, `summary`, `items`, `screening`, `expires_at` and `resume` are required. `details`, `context` (a JSON
object of facts to show), `turn` and `conversation` are optional. An item has an `id`, a `kind`, a `prompt` and:

| `kind` | The person sees | `options` | The answer's `value` |
| --- | --- | --- | --- |
| `yes_no` | a yes and a no | none | `true` or `false` |
| `choice` | the options; one is chosen | required, each a `value` and a `label` | the chosen option's `value` |
| `text` | a text field | none | a string |

An item may carry a `context` object of its own. A question holds one item or several, and a reply answers all of
them.

### 9.3 An answer and a notification

```json
{
  "spec": "ask-person/1", "type": "answer",
  "id": "c41d07b2a9e84f13b6d5a0e7f2c98b14", "time": "2026-12-22T08:02:11.482Z",
  "graph_id": "contract-review", "correlation_id": "contract101", "node": "answer", "turn": 2,
  "question_id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06",
  "answers": [{"id": "a1", "value": "2", "note": "Agreed with legal"}],
  "answered_by": {"kind": "human", "id": "jane.doe", "via": "inbox-dashboard"}
}
```

```json
{
  "spec": "ask-person/1", "type": "notification",
  "id": "5a2b8c7d1e0f4936a7b8c9d0e1f2a3b4", "time": "2026-12-22T08:02:40.120Z",
  "graph_id": "contract-review", "correlation_id": "contract101", "node": "report",
  "summary": "The contract was sent back to the supplier with the accepted wording",
  "details": "Clause 14 follows the supplier's draft. Nothing further is needed from you.",
  "question_id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06"
}
```

An answer's `time` is when the engine accepted it. A notification's `question_id` is optional: the question it
follows, when there is one.

### 9.4 Screening

`screening` says who may answer, and it is set at design time (P6):

- `human` - a person answers. An AI agent may add what it knows as a comment and never answers. This is the default
  of a node that sets nothing, so an auto-pilot agent picks up only what a graph marks for it.
- `ai` - the auto-pilot agent screens the question first and answers it when its knowledge base holds the answer. When
  it does not, it hands the question to a person with a comment (section 14).
- `both` - an agent or a person, whoever answers first.

The engine applies one rule: an answer whose `answered_by.kind` is `ai` is refused for a question screened `human`.
A person may answer any question. The maintainer confirmed these meanings on 2026-12-23 (R14).

### 9.5 From the loop's approval block to items

`ask.person` given `calls` makes one item for each call that waits:

- **An ask row** (`ask: true`): the call's `input` in the standard question shape - `question` becomes the `prompt`,
  `options` make a `choice`, a `kind` is taken as given, and a question without options is a `text`. The agent-tools
  guide publishes this input schema for an ask row. ADR-0039 left the row's input to each author, so a gateway that
  did not know the graph could not render it.
- **A marked write:** a `yes_no` item whose `prompt` is the call's name and whose `context` holds the call's name,
  route and input, since a person cannot approve what they cannot see.

Calls of the same turn that do not wait go into the question's `context`. A deterministic node maps `items` itself.

### 9.6 The Kafka record

- **The value** is the JSON object. **The headers** repeat `type`, `spec` and `graph_id`, beside the `cid` and the
  `traceparent` that the publish function sets, so a consumer routes on a header without parsing the body - the
  flow adapter's second-level routing reads `input.header.type`.
- **No record key and no order.** `simple.kafka.notification` publishes without a key, the two topics have no order
  between them, and delivery is at least once. A consumer therefore applies three rules: a message whose `id` it has
  seen changes nothing; an answer may arrive before its question; `time` orders what a person reads.
- **Nobody announces an expiry.** A question is expired when `expires_at` has passed; a consumer computes it.
- **The content is the installation's data.** A question's text, an answer's free text and `answered_by.id` may be
  personal data. The engine does not redact them.

### 9.7 A comment

Ruled on 2026-12-23 (R12): a comment travels. A hand-over from the auto-pilot agent is a comment in a file on one
machine, and a product owner works in the dashboard. The fourth type, `comment`, is what a gateway - not the engine -
publishes to the notify topic, so that a comment or a hand-over written in one gateway shows in the others. The
Inbox dashboard records every one of them, which serves the audit. It is built as step 8 (section 24).

```json
{
  "spec": "ask-person/1", "type": "comment",
  "id": "4761e644610803344902f17589bb63b9", "time": "2026-12-22T07:41:00.000Z",
  "graph_id": "contract-review", "correlation_id": "contract101",
  "question_id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06",
  "text": "@human the knowledge base holds no earlier decision on a liability limit",
  "by": {"kind": "ai", "id": "autopilot", "via": "simple-inbox"},
  "refer_to": "human"
}
```

- **Its fields.** The fields of 9.1 without `node`, and with `time` as the gateway's own: when the comment was
  written. `question_id`, `text` and `by` are required. `by` has the shape of an answer's `answered_by`: who wrote
  the comment, of which kind, and through which gateway. `refer_to` is optional: the name of whoever is asked to
  follow up - a person's id, an agent's name, or `human` or `ai` for a hand-over that names nobody.
- **The flow** (the maintainer, 2026-12-25; section 18). A person or an agent writes a comment in a gateway, and
  that gateway publishes it. Any other trusted application that is authenticated to Kafka may publish one. Every
  gateway reads the notify topic under its own group, so each receives the comment and adds it to what it holds
  for the question. The question message is never changed and never published again.
- **A comment answers nothing.** It carries no token, the engine does not read it, and the graph stays suspended
  until an answer arrives at the resume link. A comment changes no state, and an answered or an expired question
  takes one.
- **Where it goes** (R20). A gateway publishes its comments to the notify topic that its configuration names. A
  question does not name its notify topic. An installation with several notify topics names, for each gateway,
  the one that every gateway reads.
- **A consumer's rules** are those of 9.6: a comment whose `id` it has seen changes nothing, a comment may arrive
  before its question, and `time` orders what a person reads. The gateway that published a comment receives it
  too, as it receives every message of the topic, and changes nothing.
- **The version.** A consumer of version 1 ignores a type it does not know (9.1), so the type arrived without a
  new major version. A gateway that was built before it shows no comment of another gateway.
- **The content is the installation's data** (9.6): a comment's text and `by.id` may be personal data.

---

# Part III - Gateways

## 10. What a gateway is

A gateway is an application that reads the question topic and the notify topic under a consumer group of its own,
delivers what it reads to its medium, and sends an answer to the resume link. Its contract:

1. It reads both topics from its own group, so every gateway gets every message. Several instances of one gateway
   share its group.
2. It shows a question with at least the `summary`, the items and the expiry, to the audience that the `screening`
   allows.
3. It answers by the request of section 6 and states who answered.
4. It marks a question answered only when the answer message arrives, and expired when `expires_at` has passed.
5. It keeps the token to itself: it is a trusted application, and what it shows to a person or sends to another
   system does not contain the `resume` object, unless that system is itself the place where the answer is sent
   from.
6. It may take comments. A comment that is written in it is published to the notify topic, and a comment of
   another gateway is shown with its question (9.7).

Two gateways come with the framework. They may run at the same time, and the first reply wins.

## 11. Kafka in the language packs: the `minimalist-kafka` extension

Ruled on 2026-12-22 (R4): each pack gains an extension `minimalist-kafka`, so that a Python or Node.js application
subscribes and publishes as an engine application does. It is an optional dependency of the pack, as the Redis and
PostgreSQL clients are. Python first, Node.js in lockstep, from one vector file.

Ruled on 2026-12-23: version 1 has the inbound and the outbound half (R11). The dashboard's intake needs the inbound
half alone. The outbound half is built with it, so that the extension serves any other use of Kafka in a pack
application, and the dashboard itself publishes once a comment travels (9.7). The client is the librdkafka family
in the Python pack (R10) and a client written in JavaScript in the Node.js pack (R18).

- **Inbound.** `kafka-flow-adapter.yaml` in the engines' grammar, read from `yaml.kafka.flow.adapter`. A pack runs no
  flows, so a binding names its function through the routing rules: `flows: ['default -> task://inbox.intake']`. A
  `flow` binding or a `flow://` target is refused by name at load, as REST automation in the packs refuses a flow
  binding (RFC-0018). The function receives the engines' dataset: `body`, `header` and `metadata`.
- **Delivery** is the engines' default: a manual commit after the function returns, so at least once. Version 1
  serves `topic`, `group`, `serializer: 'json'`, `ttl`, the routing rules and `dlq-topic` with the engines' retry
  keys.
- **Outbound.** `simple.kafka.notification` with the engines' contract - a `topic` header, the other headers as Kafka
  headers, the body as bytes or JSON, an answer on the broker's acknowledgement.
- **Client configuration and health** follow the engines: the `kafka.consumer.properties` and
  `kafka.producer.properties` templates, `group.protocol`, and a `kafka.health` function.
- **Declared out of version 1,** each refused by name at load: the Schema Registry and field-level encryption, a
  `topic-pattern`, partition pinning and auto-commit. The ruling for both halves does not lift them.
- **The client library of the Python pack** is the librdkafka family (R10): `confluent-kafka`, with its asyncio
  consumer and its ordinary producer, since its asyncio producer sends no headers. The Rust engine's `rdkafka` is
  the same core, so the client properties, the security settings and the consumer protocol of KIP-848 are the same
  in the Rust engine and the Python pack. The cost is a native library in an optional extra, where the pack's own
  dependencies are pure Python.
- **The client library of the Node.js pack** is `@platformatic/kafka`, a client written in JavaScript (R18, which
  amends R10 for this pack). The Node.js package of the librdkafka family is unpacked by an installer whose archive
  library has findings in a vulnerability database, and no fixed version of that library works with the installer.
  The templates keep Kafka's property names; the extension gives the client the keys that its guide lists, each as
  the client's option, and refuses any other by name. The contract of this section and the packs' shared vector
  file are the same for both packs (section 24).

## 12. The Inbox dashboard

A standalone application on the pack framework, `extensions/inbox-dashboard`, in Python and in Node.js. It replaces
the `agent-question` application of ADR-0039 and is the backend of the Inbox dashboard UI.

### 12.1 Intake and states

The flow adapter binds the question topic and the notify topic - one pair or several - to `inbox.intake`, under the
dashboard's group. The function checks `spec` and `type`, writes the message to the inbox table - a comment to the
comment table (12.4) - and wakes the feed of the connected browsers. A question moves through four states:

| State | Set when |
| --- | --- |
| `open` | the question arrives and no answer for it is known |
| `pending` | a person submits an answer through this dashboard ("answer pending submission"); it stays so until the topic confirms it |
| `answered` | the answer message arrives from the notify topic, whichever gateway collected the answer |
| `expired` | `expires_at` has passed while the question was `open` |

A reply that the engine refuses returns the question to `open` with the reason. A question is `answered` only through
the topic, so the dashboard records an answer that came through any gateway in the same way as its own.

A question whose answer arrived before it is written `answered`, and one that arrives past its expiry `expired`. Of
two answer messages for one question the earlier one stands, by the message's time and then its id, whichever arrives
first. A question that stays `pending` for longer than `inbox.pending.timeout` without its answer message is `open`
again.

### 12.2 The inbox table

Ruled on 2026-12-22 (R3): a new table in the same PostgreSQL store as the transcript tables. The schema file ships
with the extension, byte for byte the same in the two packs; a memory store with the same interface is for the tests,
and a field that keeps its record in another database implements the interface (ADR-0039's rule R13 stands). The
contract is published as [`docs/guides/inbox-store-contract.md`](../docs/guides/inbox-store-contract.md); the schema
below is the file as shipped, at version 2.

```sql
CREATE TABLE IF NOT EXISTS inbox_schema (
  version     INTEGER PRIMARY KEY,
  applied_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO inbox_schema (version) VALUES (1) ON CONFLICT DO NOTHING;
INSERT INTO inbox_schema (version) VALUES (2) ON CONFLICT DO NOTHING;

CREATE SEQUENCE IF NOT EXISTS inbox_seq;

CREATE TABLE IF NOT EXISTS inbox (
  id              TEXT         PRIMARY KEY,              -- the message's id: a redelivery changes nothing
  seq             BIGINT       NOT NULL,                 -- the change sequence that a feed reads from
  type            TEXT         NOT NULL CHECK (type IN ('question','answer','notification')),
  question_id     TEXT,                                  -- an answer's or a notification's question; a question's own id
  graph_id        TEXT         NOT NULL,                 -- a graph's id, or a flow's
  correlation_id  TEXT         NOT NULL,                 -- the transaction: joins the transcript tables
  node            TEXT,
  turn            INTEGER,
  topic           TEXT         NOT NULL,                 -- the topic it arrived on
  summary         TEXT,                                  -- a question's or a notification's one line, for the list and the search
  message         JSONB        NOT NULL,                 -- the message as received; a question's without its resume link once the wait is over
  sent_at         TIMESTAMPTZ  NOT NULL,                 -- the message's time
  received_at     TIMESTAMPTZ  NOT NULL,
  state           TEXT         CHECK (state IN ('open','pending','answered','expired')),  -- a question's; else null
  screening       TEXT,                                  -- a question's: human, ai or both
  expires_at      TIMESTAMPTZ,                           -- a question's
  assigned_to     TEXT,                                  -- the person asked to follow up, if any
  pending_by      TEXT,                                  -- who submitted an answer through this dashboard
  pending_at      TIMESTAMPTZ,
  answered_by     JSONB,                                 -- the answer message's answered_by: kind, id, via
  answered_at     TIMESTAMPTZ,                           -- the answer message's time
  updated_at      TIMESTAMPTZ  NOT NULL
);
-- the feed, the questions that wait, a case's history, a question's answer and notifications, the list's order
CREATE INDEX IF NOT EXISTS inbox_seq_idx   ON inbox (seq);
CREATE INDEX IF NOT EXISTS inbox_open      ON inbox (state, sent_at) WHERE type = 'question';
CREATE INDEX IF NOT EXISTS inbox_case      ON inbox (correlation_id, sent_at);
CREATE INDEX IF NOT EXISTS inbox_question  ON inbox (question_id);
CREATE INDEX IF NOT EXISTS inbox_sent      ON inbox (sent_at, id);

-- the comments of every gateway: the ones written in this dashboard, which it publishes, and the ones it reads from
-- the notify topic
CREATE TABLE IF NOT EXISTS inbox_comment (
  id           BIGSERIAL    PRIMARY KEY,
  seq          BIGINT       NOT NULL,                    -- the same change sequence as the inbox's
  question_id  TEXT         NOT NULL,                    -- the question it is on, which may arrive after it
  author       TEXT         NOT NULL,                    -- the comment's by.id: who wrote it
  text         TEXT         NOT NULL,
  refer_to     TEXT,                                     -- whoever is asked to follow up: a name, or human or ai
  created_at   TIMESTAMPTZ  NOT NULL,                    -- the comment's time, as its gateway wrote it
  message_id   TEXT,                                     -- the comment message's id: a redelivery changes nothing
  kind         TEXT,                                     -- the comment's by.kind: human or ai
  via          TEXT,                                     -- the comment's by.via: the gateway it was written in
  received_at  TIMESTAMPTZ                               -- when this dashboard took it
);
-- from version 1: the four columns on a table that version 1 created, and its comments as what they are - a person's,
-- written in this dashboard and never published, so without a message id
ALTER TABLE inbox_comment ADD COLUMN IF NOT EXISTS message_id TEXT;
ALTER TABLE inbox_comment ADD COLUMN IF NOT EXISTS kind TEXT;
ALTER TABLE inbox_comment ADD COLUMN IF NOT EXISTS via TEXT;
ALTER TABLE inbox_comment ADD COLUMN IF NOT EXISTS received_at TIMESTAMPTZ;
UPDATE inbox_comment SET kind = 'human', via = 'inbox-dashboard', received_at = created_at WHERE via IS NULL;
CREATE INDEX IF NOT EXISTS inbox_comment_seq_idx  ON inbox_comment (seq);
CREATE INDEX IF NOT EXISTS inbox_comment_question ON inbox_comment (question_id, created_at);
CREATE UNIQUE INDEX IF NOT EXISTS inbox_comment_message ON inbox_comment (message_id);
```

- **Every message is a row,** as it was received. A question's row also carries its state. The writes are
  independent of order: a question that arrives finds its answer row, if one is there, and is `answered` at once; an
  answer that arrives marks its question's row, if one is there.
- **The token leaves the row with the wait.** A question's `message` holds the `resume` object while the question is
  `open` or `pending`, because the dashboard needs it to answer. The intake removes it when the question is answered
  or expired. No call of the API returns it.
- **Comments are a second table** (R7), and since schema version 2 the comments of every gateway (9.7, 12.4): one
  row for each comment message, held once under the message's id, with who wrote it, of which kind and through
  which gateway. In version 1 they were the dashboard's own and no messages. The file brings a database of
  version 1 to version 2: it adds four columns and marks the comments it finds as a person's, written in the
  dashboard. The dashboard reads the version when it starts and does not start on an earlier one.
- **One change sequence.** Every write of a row and every comment takes the next value of `inbox_seq`, in a
  transaction that begins with one advisory lock, so the sequence is in the order of the commits. The rows and the
  comments after a cursor are read on one snapshot. A feed that asks for every change after its cursor misses none.
- **The dashboard never deletes a row.** The purge is the installation's, and `schema/purge.sql` holds its three
  statements; the third removes a comment whose question the inbox does not hold.
- **ADR-0039's `question` table is left as it is.** It stays readable for the history of the earlier flow, and
  nothing is migrated.

### 12.3 The API

Each call is a function of the dashboard and an entry of its `rest.yaml`. A field installation that integrates the
dashboard into an operational dashboard of its own calls the same entries, and the UI reaches the same functions.
Ruled on 2026-12-23 (RFC-0024, its Q6): this API is what the field builds on, and no UI module is published as a
template. The API is therefore published as a contract on a page of its own, as the transcript audit schema is:
[`docs/guides/inbox-dashboard-api.md`](../docs/guides/inbox-dashboard-api.md).

| Call | Does |
| --- | --- |
| `GET /api/inbox/config` | the sign-in mode and the title, without authentication |
| `GET /api/inbox/messages` | a page of messages, newest first: `state`, `type`, `assigned_to`, `q` (a text search over the summary, the description, the graph and the correlation id), `before`, `limit`; or, with `since`, the replay of every row and comment that changed after that cursor |
| `GET /api/inbox/messages/{id}` | one message with its answer, its comments and the notifications that follow it |
| `GET /api/inbox/events` | the stream of changes as Server-Sent Events. Its first event is `ready` with the cursor it starts from: the present, or the cursor that `since` or `Last-Event-ID` names, after which it first tells every change |
| `POST /api/inbox/messages/{id}/answer` | sends `{answers}` to the resume link with the signed-in person as `answered_by`, marks the question `pending`, and answers with the row and the engine's outcome |
| `POST /api/inbox/messages/{id}/comments` | publishes `{text, refer_to}` as a comment message to the notify topic and keeps it; a `refer_to` asks that one to follow up and sets `assigned_to` |
| `GET /api/inbox/transcripts`, `GET /api/inbox/transcripts/{conversation}` | the conversations of a case and their turns, from the transcript tables |

The list is paged because an inbox that nobody answers grows to hundreds of messages.

### 12.4 Comments and follow-up

A person adds a comment or further context to a question, and may ask another product expert to follow it up (R7).
The comment is kept with the question, the named person sees the question as assigned to them, and anyone who may
answer the question may still answer it. In version 1 of the dashboard a comment stayed inside it. A comment
travels between the gateways by the `comment` type of 9.7 (R12): the Simple inbox publishes and reads it, and so
does the dashboard since the second change of step 8 (section 24).

- **Published, then kept.** The comment call builds the comment message - by the signed-in person, of kind
  `human`, through `inbox-dashboard` - publishes it to the notify topic that `inbox.comment.topic` names (R20), and
  keeps it then, under the message's id. The comment that comes back from the topic changes nothing. A broker that
  does not take the comment is a 503, and nothing is kept.
- **The comments of every gateway.** The intake accepts a `comment` from the notify topic and keeps it once, with
  who wrote it, of which kind and through which gateway. It may arrive before its question.
- **Follow-up.** A `refer_to` sets the question's `assigned_to`, `human` and `ai` included, so an agent's
  hand-overs are the questions assigned to `human`. A question is assigned to whoever its latest comment with a
  `refer_to` names, by the comment's time and then its message id, in every order in which the comments and the
  question arrive.

### 12.5 Sign-in

A gateway is trusted and a browser is not (R6). Every entry of the API except `config` names an authentication
function, which is REST automation's own hook: the function decides whether the request passes and supplies the
person's id, and the dashboard states that id as `answered_by.id`. The framework ships a sample. The field replaces
the function to integrate its own identity provider. The sample (R13) is the code that ADR-0039's applications
already hold: an access token validated against an issuer's published keys, a sign-in by Authorization Code with
PKCE in the browser, a development realm in a container, and `none` for local development.

A call that the engine relays for the UI does not pass the pack's `rest.yaml`. The dashboard therefore resolves the
person through one identity function on both paths, its own entries and the relayed call (RFC-0024, section 8, ruled
with its Q2).

## 13. The Simple inbox

A sample gateway in Java and in Rust, the module `extensions/simple-inbox`: an application on `minimalist-kafka`
(R19). It is the inbox that an auto-pilot AI agent and a person screen together (section 14) - a working gateway,
and the sample from which a field writes a gateway of its own - and it shows how the resume works. Its flow
adapter binds both topics, under its own group, to a function that writes Markdown.

- **A question becomes a file** in `simple.inbox.folder` (`/tmp/questions/inbox`), named
  `{date_time}-{graph_id}.md`, where the date and time are the message's `time`, local and with milliseconds:
  `20261222-083020-001-contract-review.md`. Of the graph's id only letters, digits, the hyphen and the underscore
  are kept. A name that exists gets a counter.
- **The file holds** the summary, the facts of the question, each item with one `curl` command for each way to answer
  it - yes and no, each option, a text to fill in - and a section for comments. A question of several items holds one
  command with a placeholder for each item, since one reply answers them all. Every word of a command is quoted
  for the shell.
- **A person or an agent** copies a command, changes the payload if needed and runs it in a terminal. The file may be
  deleted or archived afterwards.
- **An answer message** marks the question's file as answered, with who answered and when, so that nobody answers it
  again: the state in the file's fourth line and one line below it, and nothing else of the file. **A
  notification** becomes a file of its own, whose name ends in `-notification`. **An expiry** is marked by a sweep
  every 30 seconds. The application never deletes a file.
- **A comment travels** (9.7). A person or an agent writes a comment as a line of its own below the file's last
  `## Comments` heading: `- YYYY-MM-DD HH:MM name: text`, in the folder's local time. An agent signs as
  `name (ai)`, and a line without a kind is a person's. A text that begins with `@` and a name asks that one to
  follow up, and the name is the comment's `refer_to`: `@ai` and `@human` hand the question over (section 14).
  The sweep reads the comments of every open question and publishes the ones it has not published, to the topic
  of `simple.inbox.comment.topic`, which is the notify topic unless it is set.
- **A comment's id is computed** from the question's id and the line's parts - the time as written, the name, the
  kind and the text: the first 32 hexadecimal characters of their SHA-256. The file is therefore all that the
  inbox needs. The same line is the same comment after a restart, when the comments of the open questions are
  published again and a consumer that has seen them changes nothing. A line that is changed is another comment.
- **A comment of another gateway becomes a line** of its question's file:
  `- YYYY-MM-DD HH:MM [gateway] name (kind): text`, the text on one line and beginning with `@` and the name of
  whoever it asks to follow up. A line whose name begins with a bracket is never published, so a comment does
  not go round. A comment without a file is kept, and written with its question.
- **What it remembers** lasts until it stops: where each message's file is, read from the folder when it starts,
  up to 1,000 answers and as many comments that arrived before their questions (9.6), and which comments it has
  published. The folder is not a record (section 22).

````markdown
# Clause 14 differs from the template

- Question `7f3a9c2e5b1d4f60a8c3e7d2b9f41a06` of graph `contract-review`, case `contract101`
- Screening: `both` - Expires: 2026-12-24 08:30:20 +01:00 - State: open

Contract review: a clause needs the owner's decision

## Which wording applies?

Keep the template:

```bash
curl -s -X POST 'https://graphs.example.com/api/graph/contract-review' -H 'content-type: application/json' \
  -H 'X-Correlation-Id: contract101' \
  -H 'X-Resume-Token: v1.eyJjIjoi...' \
  -d '{"answers":[{"id":"a1","value":"1"}],"answered_by":{"kind":"human","id":"YOUR-ID","via":"simple-inbox"}}'
```

## Comments

- 2026-12-22 08:41 autopilot (ai): @human the knowledge base holds no earlier decision on a liability limit
- 2026-12-22 09:10 [inbox-dashboard] jane.doe (human): @ai Legal agreed to the supplier's wording last year
````

## 14. The auto-pilot agent

The third AI role of the design, beside the companion that co-designs a graph and the model behind `llm.chat`. It is
an agent with access to a knowledge base that answers questions marked for AI screening. The framework ships no
agent: any agent that reads a folder, queries its knowledge base with the tools of ADR-0036 and runs a command can
take the role, and the Simple inbox is its interface. The rules it follows:

- It picks up a question only when its `screening` is `ai` or `both`.
- It answers with `answered_by.kind` set to `ai` and its own name as the `id`.
- When its knowledge base does not hold the answer, it does not guess. It adds a comment to the file that says what
  is missing and hands the question to a person: a comment that begins with `@human`.
- A person delegates a question to the agent by adding context as a comment that begins with `@ai`, and the agent
  follows up. For a question screened `human` the agent adds what it finds as a comment, and the person answers.
- It signs its comments as `name (ai)`.

The comments travel (9.7). The agent's hand-over is published for the other gateways, and a comment that a
person wrote in another gateway for the agent is a line of the file, beginning with `@ai`.

This is the collaboration the design is for: a person and an agent work on the same question, each handing over what
the other is better placed to answer.

## 15. Other gateways

A chat, mail or a ticketing system is a gateway by the contract of section 10, written by the field. It reads the
standardized messages, renders a question in its medium, and sends the answer to the resume link when the person acts
there. This paper builds none of them; the message format and the reply are everything such a gateway needs.

---

# Part IV - Governance and plan

## 16. Trust and security

- **The token is a capability.** Whoever holds it can answer once, until it expires. It is published on the question
  topic, so the topic's access rules are the list of applications that may answer. The notify topic carries no token
  and may have a wider audience.
- **The engine trusts a gateway** (R6). A gateway is authenticated to Kafka, and the engine takes its statement of
  who answered as given. The engine authenticates no person.
- **A browser is not trusted.** It signs in to the dashboard, never sees the token, and never calls the engine.
- **A fetch of the URL alone does nothing for the wait.** It carries neither the correlation id nor the token.
- **The correlation id stays a resume capability,** as the suspension guide's design rules say. A request that
  presents it without a token reads the suspended record, cannot answer, and the graph holds again (section 22).
  The guide's advice stands: protect the graph's endpoint with `rest.yaml` `authentication` and use ids that cannot
  be guessed.
- **The token is not written to a log.** The engine's refusals name the reason; a gateway that logs a message leaves
  the `resume` object out. The Simple inbox writes the token into a file on purpose: the file is the place where
  the answer is sent from (section 10), so whoever can read the folder can answer, and the folder is given to the
  person and the agent who screen it. The guide says so.
- **Rotation and expiry.** A new `ask.token.key` with the old one as `ask.token.previous-key` keeps the open
  questions answerable. An expired token is refused without a look at the store.

## 17. What changes from ADR-0039, and the way over

| | ADR-0039 | This design |
| --- | --- | --- |
| The link | issued by the pack, opens the pack's reply page | issued by the engine, the graph's own endpoint |
| Delivery | the pack calls each route of `ask.channels` | one message on a topic, a consumer group for each gateway |
| The reply | the pack's reply endpoint, then an allowlist of graph entries | a request on the engine |
| The acknowledgement | an advice that the graph wires | the answer message |
| The record | the `question` table, written by the pack's recorder | the `inbox` table, written by the dashboard from the two topics |
| Engine code | none | the `ask-person` extension, three functions; one header of the graph context |
| Pack code | `ask-person`, `agent-question`, the UI | `minimalist-kafka`, `inbox-dashboard` |

A graph moves by rewiring its hold path; the two designs do not serve one graph together. The release that carries
this design states the action for an installation that runs ADR-0039's flow: the Event-over-HTTP entry for
`person.ask` goes, the application adds `minimalist-kafka` and the two topics, and the pack applications are
replaced. ADR-0039's extensions stay in the packs until the new protocol is proven by its live drives - this
paper's and the UI's (RFC-0024), since ADR-0039's React application is the only UI until the Inbox module replaces
it - and are retired then (R16).

## 18. The rulings of 2026-12-22

The maintainer's answers to the eight points of the study, in his order:

- **R1.** The resume link carries a signed token that the engine verifies.
- **R2.** `ask.person` is a function.
- **R3.** The inbox store is a new table in the same PostgreSQL store.
- **R4.** The packs gain a `minimalist-kafka` extension.
- **R5.** The UI's modules are built into one bundle. The design is modular because it is the template from which
  the field implements a UI dashboard of its own. It is the UI proposal's; this paper's part is the API of 12.3.
- **R6.** A gateway is authenticated to Kafka and is a trusted application, so the engine trusts it. The UI is not
  trusted and needs a login mechanism for the Inbox dashboard. The framework provides a sample implementation, and
  the field integrates its own identity provider.
- **R7.** The screening target is AI, human or both, a key-value defined when the graph is designed; the AI companion
  proposes it and agrees it with the human collaborator. An auto-pilot agent picks up only the questions marked for
  AI screening. When it cannot answer from its knowledge base, it adds a comment to the Markdown file and asks the
  human to answer. A person delegates a question to the agent by adding context as a comment. In the dashboard a
  user adds a comment or context to a question and may ask another product expert to follow it up.
- **R8.** Three proposals: this protocol, the helper's single store, and the UI.

### The review of 2026-12-23

The maintainer's answers to the eight questions of round 1 (section 20) and one instruction. Where R17 is enforced,
and its second form, were put to him after the review was read back, and agreed the same day.

- **R9 (Q1).** The gate stays on the graph.
- **R10 (Q2).** The packs' Kafka client is the librdkafka family.
- **R11 (Q3).** The dashboard needs only the inbound path. The inbound and the outbound capability are both built,
  for completeness, so that the extension is reused wherever a pack application needs Kafka.
- **R12 (Q4).** A comment travels: "the Inbox dashboard can record it, thus serving audit purpose".
- **R13 (Q5).** The sample sign-in is ADR-0039's code behind the hook.
- **R14 (Q6).** `ai` and `both` mean what section 9.4 says.
- **R15 (Q7).** The suspension's time to live is declared as it is.
- **R16 (Q8).** ADR-0039's extensions are retired "once the new ask-a-person protocol is proven with live drives".
- **R17.** One question for each suspension is enforced and not stated as a limit: for integrity and simplicity, a
  `for_each` iteration is rejected for the `ask.person` node. The function refuses at run time, by a header of the
  graph context, and it refuses a subgraph that a parent's `for_each` runs as well (4.1).

### The build of step 4, 2026-12-24

The Node.js twin of the packs' extension was first built on the librdkafka family's package, as R10 says. Its
dependency tree then held findings of a vulnerability database in the archive library of the package's installer.
The maintainer: "find an alternative for tar", and, with the alternatives measured (section 24), "Pure JavaScript
client".

- **R18.** The Node.js pack's Kafka client is written in JavaScript. R10 stands for the Python pack.

### The build of step 6, 2026-12-25

The Simple inbox was being built as an example application, as section 13 said. The maintainer: "let's
reposition the simple-inbox as a sample gateway and relocate it in the extension folder. It is because the
simple-inbox is a fully functional utility that is useful for integration with an "auto-pilot" AI agent that
collaborates with a user to screen the inbox and answer the questions."

- **R19.** The Simple inbox is a sample gateway and a module of the extensions folder, `extensions/simple-inbox`,
  in both engines.

### The build of step 8, 2026-12-25

Before the comment type was built, the maintainer stated its event flow and asked whether it was right: "a user
or an AI agent can add a comment to a question in the inbox by publishing the message to the Kafka topic. Then
the inbox dashboard and all the gateway will get the updated question. The event does not need to invoke a
suspended graph." It is, with two precisions that 9.7 states: a gateway publishes for the person or the agent,
and what the other gateways receive is the comment, not a changed question. Two points that no ruling covered
were put to him as the build's defaults, and he agreed: "I agree with your design".

- **R20.** A gateway publishes its comments to the notify topic that its configuration names, and a question
  does not name its notify topic. The Simple inbox publishes the comments of its files by its sweep.

## 19. Defaults set without a ruling

- The function names `ask.person`, `ask.answer` and `notify.person`, and the extension's name.
- The token travels in the header `X-Resume-Token`, not in the reply body.
- A node that sets no `screening` asks a human.
- The engine refuses an answer of kind `ai` for a question screened `human`, and no other combination.
- A question that cannot be published fails the node; an answer that cannot be published is refused.
- A request with the correlation id and no token, while a question waits, holds again and publishes nothing.
- The reply staged for the caller carries the question id and the expiry and not the token.
- The item kinds `yes_no`, `choice` and `text`; a choice is a single choice.
- No record key and no partition on a publish.
- The dashboard removes the `resume` object from a row whose wait is over, and its API never returns it.
- A comment stayed inside its gateway until the reserved type was built (R12), which is step 8.
- The Simple inbox's counter for a file name that exists, and its mark on an answered file.
- Round 2: status 400 for the refusal of an iteration, and the name `x-iteration-index` for a node's own `for_each`
  as for a subgraph iteration.
- Round 2: the fields of a comment in 9.7, and a later schema version for the comments of other gateways.
- Round 2: the dashboard's API on a published page of its own (12.3).
- Step 6, the Simple inbox: a file's name from the message's `time`, and `-notification` at the end of a
  notification's; the times of a file with their offset; one header on each line of a command; the placeholders
  `YOUR-ID`, `YOUR-TEXT`, `OPTION-VALUE` and `TRUE-OR-FALSE`; the hint under the comments heading; the first answer
  to arrive stands; at most 1,000 answers kept; a sweep every 30 seconds; what the inbox refuses (section 24);
  and, with its place among the extensions, the package `org.platformlambda.simpleinbox` and a jar that runs.
- Step 8, the comment type: `refer_to` as a name, with `human` and `ai` for a hand-over that names nobody; in the
  Simple inbox, the form of a comment line and the signature `name (ai)`; the name after the at sign that begins
  a text as `refer_to`, without the punctuation after it; a comment's id from its line; the line of another
  gateway's comment, with the gateway in brackets; which files a sweep reads; the key
  `simple.inbox.comment.topic`; and what a comment is refused for (section 24).
- Step 8, the dashboard's half. Four were stated before the build, and the maintainer started it: a comment is
  published first and kept then, and a broker that does not take it is a 503; a comment of another gateway is
  kept under its message id, as schema version 2; `refer_to` sets `assigned_to`, `human` and `ai` included; and
  the assignment is that of the latest comment that asks, whatever the order of arrival. Set in the build: the
  latest is by the comment's time and then its message id; the four columns of a comment, and the mark on the
  comments of version 1; a dashboard that does not start on an earlier schema; the key `inbox.comment.topic` with
  the default `notify-person`; ten seconds for the broker; the parts of `by` that are missing as `unknown`; a
  comment that names no question of the inbox is kept; a dashboard without an adapter file keeps a comment and
  does not publish it; the writer's right to read the schema's version; and the purge's third statement.

## 20. The questions of round 1, and their answers

Answered by the maintainer on 2026-12-23. The rulings are R9 to R16 of section 18.

- **Q1 - The gate stays on the graph.** The study said that an engine which verifies a token could answer "already
  answered" by itself and that the gate would leave the graphs. The code says otherwise: `graph.resume` decides fresh
  or resumed by the record alone, on purpose, and a request without a token is how a caller retries and how every
  other suspension is resumed. Proposed: the gate stays, as one test of the token header (section 7). The alternative
  is a refinement of `graph.resume` in both engines, so that a request that presents a token never starts a fresh
  run. **Ruled (R9): the gate stays.**
- **Q2 - The Kafka client of the packs.** Proposed in section 11: the librdkafka family. Agreed, or a pure-language
  client in each pack? **Ruled (R10): the librdkafka family.** Amended at the build for the Node.js pack (R18): a
  client written in JavaScript.
- **Q3 - The packs' extension, version 1.** Inbound and outbound as section 11 lists them, with the declared
  omissions. The dashboard needs only the inbound half; the outbound half is there for the field's own applications
  and for Q4. Agreed? **Ruled (R11): both halves, and the declared omissions stay.**
- **Q4 - A comment that travels.** A hand-over from the auto-pilot agent is a comment in a file on one machine, and a
  product owner works in the dashboard. Proposed: the format reserves a fourth type, `comment`, published by a
  gateway to the notify topic, so that a comment or a hand-over written in one gateway shows in the others. It is
  built after the first live drive. Agreed, or do comments stay local? **Ruled (R12): a comment travels (9.7).**
- **Q5 - The sample sign-in.** Proposed in 12.5: ADR-0039's code as the sample behind the authentication hook.
  Agreed, or a simpler sample? **Ruled (R13): ADR-0039's code.**
- **Q6 - `ai` and `both`.** As proposed in 9.4, `ai` means that the agent screens first and a person answers after a
  hand-over, and `both` means whoever is first. A person is never refused. Is that the meaning? **Ruled (R14): it
  is.**
- **Q7 - The suspension's time to live.** `graph.suspend` takes its `ttl` as written, so a hold after a refusal waits
  for a fresh period while the token keeps its expiry. ADR-0039 declared the same. Proposed: declared again; keeping
  the first expiry across a re-suspend stays an engine refinement of its own. **Ruled (R15): declared.**
- **Q8 - The retirement of ADR-0039's extensions.** Proposed: they stay in the packs until the new chain is driven
  live and the dashboard has its UI, and are removed in the release that carries the UI. **Ruled (R16): retired
  once the protocol is proven by its live drives, this paper's and the UI's.**

## 21. Alternatives considered

- **A - The pack issues the link (ADR-0039).** Set aside by the redesign: the pack then knows of suspend and resume.
- **B - `ask.person` as a skill of the engine core.** Ruled a function (R2): the core stays free of the topic, the
  token and the format, and the publisher is a route.
- **C - The engine refuses a reply that finds nothing.** A change of `graph.resume`; set aside (R9).
- **D - A reply topic.** An answer needs a refusal that the sender sees at once - already answered, expired, does not
  fit - and at most one acceptance. A request gives both; a topic gives neither.
- **E - One topic for the three types.** The question carries the token and the other two do not, so two topics let
  an installation give the second a wider audience. The headers carry the type, so one topic also works where a field
  wants it.
- **F - No Kafka client in the packs,** an engine adapter that forwards each message to a pack function. Ruled
  otherwise (R4): a pack application subscribes by itself.
- **G - The record in the engine's flow,** as ADR-0039's recorder was in the pack's main flow. Not needed: both
  topics reach every gateway, so the dashboard's record holds what every gateway collected.
- **H - A random token kept in the suspended record.** It needs no key, but it cannot tell an expired wait from an
  answered one, and it changes the state store's contract.
- **I - A CloudEvents envelope.** A dependency on a second specification for four fields; a field that standardizes
  on it wraps the message, whose `id`, `type` and `time` map onto it.
- **J - The deploy gate refuses a `for_each` on an ask node.** It is the earliest point, but the engine core would
  name an extension's route, and the gate sees that one literal shape and not a subgraph that a parent's `for_each`
  runs. The function refuses at run time instead (R17).

## 22. Declared limits

- **Order and repetition.** Messages have no order and may repeat (9.6).
- **The record is the dashboard's.** An installation that runs only the Simple inbox or a chat gateway keeps no
  record beyond the topics' retention.
- **A refused reply reads the record.** `graph.resume` consumes the record before `ask.answer` can refuse the reply,
  and the graph suspends again at once. A reply that arrives in that instant is told `already-answered` and can be
  sent again; the question stays open until its answer message arrives.
- **The time to live** of a suspension is renewed by a hold after a refusal (R15).
- **Two questions before one hold.** One question for each suspension is enforced against a `for_each` iteration
  (4.1). A graph that runs two `ask` nodes before one hold publishes two questions and keeps one. Neither the
  function nor the gate sees that shape, and a reply to the other question is told 409. An iteration that reaches a
  graph through a flow is outside the suspension guide's rules already, and its header does not survive the hop.
- **A comment in a file.** The Simple inbox reads the comments of the questions that are open. A comment that is
  added to a file after its question was answered or has expired, and after a sweep has found no new comment
  there, stays in the file. A line that is not in the form of a comment is not published, and nothing says so. A
  comment that is changed in its file is published as another comment, and the first stays where it was shown.
- **A comment in the dashboard.** A comment is published and then kept, so a comment whose call was told 503
  may be in the inbox: the broker took it and the store did not, or the Kafka client delivered it after the ten
  seconds. A person who sends it again writes a second comment. Nothing edits or removes a comment. The
  assignment goes by the times that the comments state, each its gateway's own: a comment line of a file states
  its time to the minute, so within one minute a comment of the dashboard is the later one, and a gateway whose
  clock is behind does not take an assignment over. An instance of schema version 1 that still runs ignores the
  comments it takes from the topic.
- **Who answered is a statement** of the gateway, and so is who commented. The engine does not verify it.
- **Infrastructure.** Asking a person needs a broker, or another publisher bound to `ask.publish.route`. The engine's
  suspended graphs stay in its state store, Redis as shipped; a PostgreSQL store for it is a follow-up sprint
  (RFC-0023, its Q5).
- **Personal data** in a question or an answer is on the topics and in the inbox table as written.

## 23. Build plan

1. **The contract.** The vector file `ask-person-vectors.json` - the token's cases, the three message types, valid
   and refused, and a message of a type that a consumer ignores - in the Java repository, copied byte for byte to
   the Rust port and, for the messages, to the packs.
2. **The Java extension** `ask-person` with its tests on a recording publisher; `x-iteration-index` in the graph
   context of `graph.task`, with the refusal of both forms of an iteration; the Playground's graphs rewired, with a
   deterministic reference graph; the guide's draft.
3. **The Rust twin.**
4. **The packs' `minimalist-kafka`,** Python then Node.js, inbound and outbound, on the librdkafka family in the
   Python pack and on a client written in JavaScript in the Node.js pack (R18), with its vector file.
5. **The Inbox dashboard's backend,** Python then Node.js, with the schema, the published store contract and the
   published page of its API.
6. **The Simple inbox,** Java and Rust, a sample gateway among the extensions (R19).
7. **The live drive,** controls first, on both engines and both packs with a broker and the two gateways running
   together: a question answered through each, two replies to one question, an expired token, a refused reply, a
   gateway that is down and catches up, an auto-pilot hand-over, and an ask node under `for_each` and in a subgraph
   iteration, each refused before a question is published. Its record is a test report; the promotion of RFC-0022
   follows the drive. Done on 2026-12-25, and RFC-0022 was promoted to ADR-0043 the same day.
8. **The comment type** (9.7), in the dashboard and the Simple inbox, with the schema version for the comments of
   other gateways. Its contract and the Simple inbox of both engines are the first change, and the dashboard's
   half in the two packs is the second (section 24). Built on 2026-12-25.
9. **The retirement** of ADR-0039's extensions after this drive and the UI's (R16), the guides, and the release's
   upgrade notes.

The UI proposal builds on step 5. The helper's single store is independent of every step here.

## 24. Build notes

What each step of the build settled beyond the sections above. The sections state the result; a note says why.

### Steps 1 and 2, the contract and the Java extension (2026-12-23)

Step 2 is built in two changes: the extension with the engine's header first, then the Playground's graphs with
the guide's draft.

- **The vector file was generated by a second implementation,** in Python, and the Java extension was run against
  it. The generator is kept as `scripts/generate-ask-person-vectors.py` (the maintainer, 2026-12-23), so that a
  new case is computed and not written by hand; its `--check` says whether the file is what it writes. The first
  run disagreed on three cases, and the generator was wrong in each: a question with a time to live
  of 90 seconds or 10 minutes was answered 32 minutes later, and the Java check refused it with 410. The cases now
  answer inside the time to live, and two cases pin the boundary: a reply in the second of the expiry is in time,
  and one a millisecond later is not.
- **A token's time is the engine's clock to the second.** `e` is the question's time, with its milliseconds
  dropped, plus the time to live. A reply is refused when the engine's time in milliseconds is past `e` times
  1,000.
- **Times in the vector file are ISO 8601 text.** A time in epoch milliseconds is a run of thirteen digits, which
  this repository's commit guard reads as a card number in a `.json` file, and the same file is copied to four
  repositories.
- **`ask.person` returns the notify topic,** and `ask.answer` takes it as an input. A question does not name its
  notify topic, and a node may name its own, so the graph carries it from the one function to the other in
  `model.ask`. Whether a question should name its notify topic for a gateway is settled with the comment type
  (9.7), which a gateway publishes there.
- **`ask.person` returns the calls that wait** as `{id, ask}`, and `ask.answer` takes them as an input and builds
  `decisions` in their order. The function holds no state between the two calls, and the question's items do not
  say which call is an ask row and which a marked write.
- **Statuses the sections did not name.** A token that is malformed or of another version is 401, as a wrong
  signature is: a caller learns nothing about why. `ask.token.key` that is not set is 500 and names the key, in
  `ask.answer` too. `ask.resume.url` that is no URL, or that holds a user id and a password, is 500 at the first
  question; the URL is built for each question, so it is not checked at start-up.
- **A publish that takes more than 10 seconds has failed.** The time is a constant. The publisher's own error
  text is not passed on: the refusal names the topic, and the log line the route, the topic and the status.
- **The engine alone states an iteration.** `graph.task` sets `x-iteration-index` after the input mapping and
  removes a value that the mapping gave the header on a request that is no iteration. With the node's own
  `for_each` inside a subgraph iteration, the node's own element is the value.
- **The token has one spelling.** A part that the encoder would write differently, a payload that is not the
  canonical JSON of the four fields, and an expiry written with a fraction are malformed whoever signed them.
  Every key is tried for every token, so the time taken does not say which key signed.

### Step 2, the Playground's graphs and the guide's draft (2026-12-23)

- **The graphs stand beside the shipped ones** as `order-assistant-next` and `plan-assistant-next` until the live
  drive (the maintainer: "agree"). Rewired in place, the example on `main` would ask through topics that no
  shipped gateway reads. The names are temporary on purpose.
- **A refused reply is told by its status and by `message`.** `refused` is a decision node that is the handler of
  `answer`: it stages `error.code` as the status and `error.message` as `message`, and goes back to `hold`. The
  body's `type` stays `waiting`, since the question still waits, and `hold` writes neither a status nor a message,
  so what `refused` staged stays in the reply of the request that was refused. A later poll starts with a clean
  output. `message` is where every error body of the engine carries its reason, so a gateway reads one field.
- **The hold path resets itself.** A node runs once in a run and the marks survive a suspension. `settle` resets
  `hold`, `answer` and itself before a request without a token holds again, and `refused` does the same; an
  accepted answer in an agent-loop graph also resets the loop node, `route` and `ask`, since the loop may ask
  again. Without the reset in `settle` the next request never returns.
- **A failed loop does not ask again.** ADR-0039's graphs went back to the checkpoint when the loop refused a
  decision, a case that a reply cannot cause here: `ask.answer` builds the decisions from the question's own
  calls. What remains is a failure after the answer was accepted - the helper is down, a turn times out - and the
  loop runs an approved call before the next model turn, so a second question for the same calls could run a
  write twice. The graphs end the run with the error and report it with `notify.person`. The transaction is lost
  as any failed run is; a graph whose writes are safe to repeat may choose otherwise.
- **Only a run that asked reports.** A decision before `notify.person` tests whether the model holds a question
  id, so a chat that needed no approval puts nothing on the notify topic.
- **The caller's reply of an agent-loop graph shows the items** beside the question's id, its expiry and the
  turn: what waits, and never the token.
- **The example's producer is off by default.** `minimalist-kafka` builds its producer when the application
  starts, and a producer without a broker writes reconnect lines for as long as it runs. With
  `kafka.producer.enabled=false` the application starts as before, and `ask.person` answers 503 until the switch
  is on.
- **A configuration reference is resolved once,** when the configuration is first loaded. The extension's
  platform test gave `ask.token.key` as a reference and set its value in `@BeforeAll`: it passed when its class
  was the first to load the configuration and failed, four tests of seven, when the vector test ran first. The
  build now gives the two values to the test JVM before any class loads. The example's tests set the key as a
  system property, which is read whenever the key is.
- **A smoke run on a local broker, by hand,** with the helpers `kafka-standalone` and `redis-standalone` and the
  example started with `-Dkafka.producer.enabled=true`: the question was on the topic `ask-person`, which the
  broker created at the first publish, with the record headers `type`, `spec`, `graph_id`, `cid` and
  `traceparent` and no key; a poll held; a reply with a label for a choice was refused with 400; the reply was
  accepted; the same reply again was answered 409; the topic `notify-person` held the answer and the
  notification; the application's log held no token. `simple.kafka.notification` writes the JSON value over
  several lines, so a consumer parses a record's whole value. It is not the live drive of step 7: one engine, no
  gateway, no language pack.

### Step 4, the packs' `minimalist-kafka` (2026-12-24)

- **One vector file holds both packs.** The Python pack's generator writes it, the Node.js pack holds it byte for
  byte, and each pack's tests pin its digest: 206 cases - the adapter file's grammar with every refusal, the
  routing rules, the dataset of a record, the record of a publish, the client's settings and the outcome of a
  delivery. They passed in the Node.js pack on the first run, and again after its client was changed, without a
  change to the file. What the file holds is the half that is the same whatever the client is. A 207th case came
  with the probe's fix, below.
- **The Python pack's producer is the client's ordinary one.** The asyncio producer of `confluent-kafka` sends no
  headers, and the contract's record carries its type, its correlation id and its trace in headers. The consumer
  is the asyncio one.
- **What a stand-in for the client passes, a run without a working broker finds.** In the Python pack three runs
  found defects that every test on a stand-in had passed: the asyncio consumer awaits its error callback, a
  consumer with no broker reports about twenty times a second, and a broker without the consumer protocol is
  reported as a fatal error with the reason in its text. In the Node.js pack the same kind of run decided most of
  the runtime half.
- **The alternatives for the Node.js client, as measured.** The installer of the librdkafka family's package does
  not unpack with the fixed version of its archive library, and no release of the package or of the installer asks
  for it. The package built from source needs no installer and builds its libraries for minutes. A second package
  of the same family has no archive library, compiles when it is installed and links what the machine has; a round
  trip with it on a broker read nothing. A client written in JavaScript has no native part, no install script and
  no finding, and a probe of it passed on a broker with the consumer protocol and on one without.
- **What the JavaScript client changes in the Node.js pack,** each read from a run. Its options are not Kafka's
  property names, and it accepts an option that it does not know: the extension reads every key of a template and
  refuses one that it does not serve. Its idempotent producer does not end a send to a cluster that does not answer:
  a publish first asks for the topic's partitions, a cluster that does not answer is status 503, and every send has
  `delivery.timeout.ms` as its deadline. It takes a partition number modulo the topic's partitions: the extension
  hands over the hash of a key as it is, which is the Java client's choice for the key, and refuses a partition
  that the topic does not have. It heartbeats beside the function, so `max.poll.interval.ms` is the group's
  rebalance timeout and no limit on a function's time. A consumer that is used again after its broker came back
  without its groups fails without an end: a binding has a new consumer each time it joins. Its close ends the
  sends on their way: the extension waits for them first.
- **The health probe takes the switch for the certificate's verification.** A pack's probe reads how the cluster
  is reached from the client template by the names of the keys: the servers, the client's name, and the keys that
  begin with `security.`, `sasl.` and `ssl.`. `enable.ssl.certificate.verification` begins with none of them, so
  a template that switched the verification off had consumers that reached the cluster and a probe that verified:
  the health check reported a working cluster as down. Found at the build of the Node.js twin and fixed on the
  maintainer's word ("please fix as per your recommendation") with a case of the shared file, in mercury-python
  #122 and mercury-nodejs #177. The list of names is the Rust engine's, which applies it to the template of an
  application that only produces and takes a consumer's whole template otherwise; its fix is mercury #472. The
  Java client has no such setting.
- **Not run in either pack:** SASL and TLS against a secured cluster, and a record between an engine and a pack,
  which is the live drive of step 7. In the Node.js pack, also the `snappy` and `lz4` codecs, which the helper
  broker does not carry.

### Step 5, the Inbox dashboard's backend (2026-12-24 and 2026-12-25)

Built in the Python pack first and then, from the same vector file, in the Node.js pack. The contracts are published
as two pages, [Inbox Store Contract](../docs/guides/inbox-store-contract.md) and
[Inbox Dashboard API](../docs/guides/inbox-dashboard-api.md).

- **One vector file holds the pure half of both packs.** 498 cases in sixteen lists: what the intake does with a
  message and the row it writes, how the states move step by step, the request a reply sends, the list and its page,
  the replay, the stream's cursor, and the readers of a time, a text, a page size, an id and a setting. The Python
  pack's generator writes it from inputs written by hand, the Node.js pack holds it byte for byte, and each pack pins
  its digest. The engines' contract file of step 1 is copied to both packs for the rule of a consumer, and its
  `consume` cases pass there.
- **A stream without a cursor starts at the present, and its first event is `ready`.** ADR-0039's application
  replayed its whole record through the stream. The inbox keeps growing and has a paged list, so the list reads what
  is there and the stream follows. The pack's host writes no `id:` line, so a page had no cursor to come back with
  before the first change: `ready` carries one. A page that opens the stream, waits for `ready` and then reads the
  list misses no change.
- **The health check reads the store.** The function taken over from ADR-0039's application answered that it was
  running whatever the store did. A store that cannot be read now takes the application out of service, by the
  failure's type.
- **Of two answers the earlier one stands.** As first built, the first to arrive stood, so two orders of arrival
  left two different rows. The rule is the message's time and then its id.
- **A sequence alone does not order the changes.** A transaction that takes its value first may commit last, and a
  feed that had read past that value would never be told the change. Every write therefore takes one advisory lock
  for its transaction. With 24 questions and their answers written at the same moment through a pool of eight
  connections, every question was answered in five runs of five; with the lock replaced by a statement that locks
  nothing, the test failed in five of five.
- **The feed's read is one snapshot.** Found by the port to the Node.js pack: the rows and the comments after a
  cursor are two statements, and on two snapshots a comment written between them could be told while the row written
  before it was not. Both packs now read them in one transaction that begins with a repeatable-read snapshot. Shown
  on a live PostgreSQL with a write between the two statements: with the snapshot neither change is read, and
  without it the comment alone.
- **The store is open before a consumer starts.** Also found by the port: the application adopted the Kafka extension
  before it registered its own start-up hook, the platform runs the hooks in the order they were registered, and a
  consumer could hand a record to the intake before the store was open. The hooks are registered first.
- **A settings case of the shared file names a connection by the configuration's names,** `host`, `port`,
  `database`, `username`, `ssl` and `timeout_ms`, and without the password. The cases first held the Python driver's
  own names, which a pack with another driver cannot meet.
- **The answer call answers 200 with the row and the engine's outcome,** its status and its body, also when the
  engine refused: the call did what it was asked, and the reason is the engine's to give. A link that does not answer
  is the outcome 502. A redirect is not followed, since the token goes to the URL that the question names, and the
  reply's content type is its own whatever the link's headers say.
- **The Node.js pack sends the reply with the runtime's own HTTP client.** Its `fetch` refuses a port of the Fetch
  standard's blocked list whatever listens there, and an engine may listen on one.
- **What the sections left open,** each stated on the published pages: port 8093 and the configuration keys; the
  list's order, by the message's time and then its id, with `<time>,<id>` as its cursor; the replay by `since`, which
  takes no filter; a comment of at most 10,000 code points and a name of at most 200; a resume link whose method is
  `POST`, `PUT` or `PATCH` and whose URL is `http` or `https`; the `X-Inbox-User` header of the `none` mode; a
  refused message as a 400, which the adapter's retries end in the dead-letter topic.
- **Where the two packs differ,** and a page does not see it: the Node.js pack writes an event's JSON without white
  space and keeps every digit of a sequence past 2^53-1, and names a failure of its driver by the driver's fixed
  text, since that driver reports its failures without a type of their own.
- **The runs as a process,** each pack on a local broker and PostgreSQL in a container, with a stand-in for the resume
  link. One instance of each pack on one database and in one consumer group: a question was on both streams within
  a second, a comment written through the one reached the other's stream after a second, which is the poll, and an
  answer sent through the one was told `answered` by both. A message that the intake refused held the message behind
  it on its topic for 1.5 seconds, and a message on the other topic arrived in a tenth of a second.
- **Not ruled: a store that does not answer for longer than the adapter's retries.** The messages that arrive
  meanwhile are dead letters, after 46 seconds in the Python pack's run and about 26 in the Node.js pack's. Publishing
  them again is safe, since a message whose id the inbox holds changes nothing. The retries are the Kafka extension's
  and apply to every failure alike. The alternative is an intake that waits for its store.
- **Not run in either pack:** the `oauth2` mode against an identity provider, TLS to the database, a call that an
  engine relays, and the dashboard beside a running engine, which is the live drive of step 7.

### Step 6, the Simple inbox (2026-12-25)

`extensions/simple-inbox` in both engines, an application on each engine's `minimalist-kafka`: both topics go to
the function `simple.inbox.intake` under the group `simple-inbox`, and a timer sends `simple.inbox.sweep` an event
every 30 seconds.

- **A sample gateway among the extensions (R19).** It was first built as `examples/simple-inbox`, as section 13
  said, and moved on the maintainer's word while it was built. As a module of the extensions folder it states its
  own license and identity and carries the license text, which the repository's guard checks for every module
  there, and its package is the framework's. It stays an application with a jar that runs: a gateway is an
  application (section 10), and nothing takes it as a dependency.

- **A vector file states what the folder holds.** `simple-inbox-vectors.json`, 33 cases of 128 steps, is written
  by `scripts/generate-simple-inbox-vectors.py`, an implementation of its own, and is byte for byte the same in
  both repositories. A case is a run in an empty folder - messages at a time of the clock, sweeps, restarts of the
  application, and what a person does to a file by hand - and the files that the folder then holds. The Java
  module passed the 31 cases of the file as first written on its first run, and so did the Rust port; four
  planted drifts - a character of a file, an outcome, a refusal's reason, a sweep's list - each failed their
  case in both.
- **What the Rust port settled.** Its build found three points where the script, the Java module and the port
  could differ, and two cases were added, which failed in both engines until each took the rule. A text is
  blank when it holds nothing but the 24 characters of white space that the Inbox dashboard takes off a text,
  not by either language's own rule. A details text is shown when something is left of it as a paragraph. The
  keys of a facts block and the headers of a command are in the order of their UTF-16 code units, which is
  Java's order of strings.
- **The file as built.** The name is the message's `time`, local and to the millisecond, so the sample of section
  13 is `20261222-083020-001` at one hour east of UTC, not `073020`. Every time in a file carries its offset: a
  time without one cannot be read back, and a sweep after a restart reads the expiry from the file. The
  description is written as the message gives it. A command has one header on each line, the headers in the order
  of their names. The facts of a question and of an item are a JSON block with its keys sorted.
- **The first four lines are the application's.** The fourth carries the state. An answer and an expiry replace
  that line - an answer adds one below it - and nothing else, so a comment stays. A file whose state line a person
  changed is left alone, and so is a file that the application did not write.
- **A message cannot write a command that runs something else.** Every word of a command is quoted for a POSIX
  shell, a text that must fit on one line is put on one, and a resume link whose URL or headers hold a control
  character is refused. Only letters, digits, the hyphen and the underscore of a graph's id reach a file name.
- **What it refuses** is what the Inbox dashboard refuses, with the dashboard's reader of a time, so the two
  gateways dead-letter the same messages; and an item without a prompt, of a kind that has no command, or a
  choice without options, in the engine's own words. A refusal is status 400, which the flow adapter retries and
  then writes to the dead-letter topic `simple-inbox-dlq`.
- **Order and repetition (9.6).** A message whose file exists changes nothing. An answer without a file is kept
  in memory, 1,000 at most, and its question is written as answered. Of two answers the first to arrive stands;
  the dashboard keeps the earlier by time, so the two can name different people for a question that was answered
  twice, which the engine does not accept.
- **Decided without a ruling:** the points that section 19 lists for this step.
- **Declared in the module's README:** the folder is not a record; what the application remembers lasts until
  it stops, so a question whose answer was kept before a restart is written as open; one instance for a folder;
  a file is replaced whole when its state changes, so an editor that holds it open may write its own copy back;
  a file saved with other line ends is not recognised; a comment stays in its file until step 8.
- **The run of the Java module,** on one broker with the Java engine's Playground example: `contract-review`
  asked and the file was there; the file's own command, its placeholders replaced, was answered 200 with the
  decision; the answer message marked the file and the notification became a second file; the same command again
  was answered 409; neither application's log held the token. The gateway was stopped, a question was asked, and
  after its start the file was written. An open file with an expiry in the past, put into the folder by hand,
  was marked by the timer. A message of another version and a record that is no JSON were each tried four times
  and written to the dead-letter topic with the adapter's `dlq.error`.
- **The Rust twin** is the crate `simple-inbox`, an application that is not published, as the port's API
  playground is not; it links no crate that the workspace did not have. Run beside the Java engine's Playground
  example, it did what the Java module did, the restart and the dead letters included. Its first question and
  its first answer reached it about three seconds after they were published, and a tenth of that after its
  restart; the next note has the cause.
- **The first delivery, measured (2026-12-25).** The maintainer first left the three seconds for the live drive
  ("let's investigate during the live drive after code complete") and then named the experiment: "creating a
  new topic first. Then have a consumer subscribes to the topic. When a producer publishes the first message.
  Check the time between message publication and reception." It was run on a local broker after the step was
  merged. With the topic created first, a plain librdkafka client, with no code of an engine, received the
  first message 14 ms after its publication and the later ones after about 10 ms, and the Rust gateway wrote
  its first question after 23 ms and the later ones after about 11 ms. With the topic absent at the
  subscription, which was the condition of the step's run, the plain client received the first message after
  1.2, 4.5 and 2.8 seconds in three runs and the Rust gateway after 1.1 seconds; every message after the
  assignment took about 10 ms. **The cause is the consumer group protocol and not the gateway:** a member that
  subscribed before its topic existed is given the topic's partition at its next heartbeat, and the heartbeats
  are five seconds apart. In the step's run the broker's log has the creation of each topic at the
  Playground's first publish and the group's new assignment 3.05 and 3.13 seconds later. Under the classic
  protocol the Rust gateway wrote its first question 4.0 seconds after its publication, in one run: its client
  found the new topic within a second and joined the group, and the broker holds the first rebalance of a new
  group for three seconds. The Java gateway did not show it, because the Java client's consumer has a broker
  that creates topics create a subscribed topic at the subscription (`allow.auto.create.topics`, on by default
  in the Java client and off in librdkafka): its topics existed before the first question, and started with
  its topics absent it wrote its first question after 44 ms. Nothing is changed in an engine. The maintainer:
  "Generally in the field installations, Kafka topics are created administively ahead of application startup."
  The Rust gateway's README says that the topics are created before the gateway starts, and the live drive
  creates its topics first.
- **Not run:** the Inbox dashboard beside it and a reply through each gateway, which is step 7; an agent that
  screens; a broker with TLS or SASL.

### Step 7, the live drive (2026-12-25)

The record is `docs/test-reports/ask-person-protocol-live-drive.md`: the four combinations of an engine with its
Simple inbox and a language pack's Inbox dashboard, on one broker, with the controls first. Every scenario of
the plan held in each. What the drive adds to the sections above:

- **The topics are created before the applications start,** as the note of step 6 found. The first question of
  each combination was in the folder and in the dashboard within 69 ms of the engine's answer.
- **A late reply is answered 410 or 409** (section 6). While the run waits with a token past its expiry, which
  happens after a refused reply has suspended the run again for a fresh time to live, `ask.answer` reads the
  token and answers 410. Once the suspension is gone the graph's gate answers 409 and the token is not read.
  A gateway shows either as a question that can no longer be answered.
- **A second reply is refused in one of three places** (section 12.1): by the engine when both replies reach
  it; by the engine, as the outcome of the dashboard's call, when the dashboard sends a reply after another
  gateway's was accepted; and by the dashboard itself, with nothing sent, once the answer message has arrived.
- **The two gateways show an expiry at different moments,** each by its own sweep, since nobody announces one
  (sections 12.1 and 13).
- **The hand-over needs nothing from the engine but the screening rule** (section 14). A scripted agent and a
  person worked four questions in the files alone - an answer of kind `ai`, a hand-over with `@human`, a
  delegation with `@ai`, a refusal with 403 for a question screened `human` - and the comments stayed in each
  file when it was marked. The agent was a script: what an agent knows is not the protocol's subject.
- **The custom graphs** were the example's `contract-review` with one mapping changed for each scenario, a
  graph that only asks, and a parent that runs it for each element. They were deployed from a folder on both
  engines, and neither engine was changed for the drive.
- **The two assistants were driven with a model** (sections 4.2 and 9.5), in the same four combinations, through each
  pack's LLM helper on a model that a probe had pinned. The loop's stop and the question fit: `ask.person` made
  one yes/no item from the refund that `order-assistant-next` proposes, a marked write, and one choice item
  from the `ask_owner` call of `plan-assistant-next`, with the options as the model wrote them; `ask.answer`
  returned the decisions, so a Yes ran the call, a No refused it without running it, and a chosen option was the
  call's result. An answer of kind `ai` to the refund's question was refused with 403. The reply to a person's
  command returns with the model's answer, one to two seconds later in this drive, and the dashboard holds its
  call for that time. With the helper stopped an assistant answers 500 and asks nobody.
- **Not driven:** a real agent with a knowledge base, the dashboard's `oauth2` sign-in, more than one instance
  of a piece, a store or a broker that goes away during a question, a broker with TLS or SASL, and of the
  assistants a question that expires and a run in which the model asks twice. The report lists them.
- **Promoted.** On this record the maintainer accepted the proposal the same day ("promote RFC-0022 as ADR since
  live drive is successful"): ADR-0043, which supersedes ADR-0039. The ADR declares what the drive did not
  cover as no part of the decision. ADR-0039's extensions stay in the packs until step 9.

### Step 8, the comment type (2026-12-25)

Built in two changes: the contract and the Simple inbox, in the Java engine and in its Rust twin, and then the
dashboard's half in the two packs with its schema version. This note covers the first, and the next one the
second.

- **The contract.** `ask-person-vectors.json` states what a consumer does with a comment: the case of the
  reserved type, which was ignored, is accepted now, and a comment without its question, its text or its writer
  is refused - 109 cases. The engine's `MessageCheck` says what a comment needs, for a gateway written in Java;
  the engine itself neither publishes nor reads a comment, and `ask.person` is unchanged.
- **`refer_to` is a name, not a map.** One field serves the dashboard's request to a person and the file's
  hand-over to `human` or to `ai`. The dashboard's `assigned_to` therefore shows an agent's hand-overs as the
  questions that are assigned to `human`.
- **The text travels as it was written.** The at sign and the name stay in the `text`, and `refer_to` repeats
  the name. A gateway that writes a comment whose text does not begin with the name puts it there.
- **The file is the state.** The inbox keeps no store, so it cannot remember across a restart what it published.
  An id that is computed from the line needs no memory: publishing a line again repeats the id, which 9.6
  already makes harmless. The alternative was a mark that the inbox writes into a line after it published it,
  and the inbox would then rewrite a file while a person or an agent works in it.
- **Which files a sweep reads.** Every open question, at every sweep, whole: a file's time is only as fine as its
  file system keeps it, so a change is not detected by it. A question that the inbox itself marked answered or
  expired is read until a sweep finds no new comment there, so a hand-over that was written just before the
  answer is published after it.
- **The sweep hands over, the function publishes.** The folder's class returns the comments that it has not
  published and is told which were taken. The function publishes each through `simple.kafka.notification`, with
  the record headers of 9.6, in the order of the files and their lines, and stops at the first that the broker
  did not take: that one and the ones behind it go to the next sweep.
- **A message cannot write a comment.** Only the lines below a file's last comments heading are comments.
  Everything below that heading is a person's, or a line that the inbox wrote for another gateway's comment, and
  such a line's name begins with a bracket. A question's description that holds a line in the form of a comment
  lies above the heading.
- **A comment names the graph and the case as its file shows them,** which is as the question gave them unless
  they held a backtick or a run of spaces. The inbox has nothing else to read them from.
- **What a comment is refused for:** a `question_id` that is not 32 hexadecimal characters, a blank `text`, a
  `by` that is no map, and a `refer_to` that is given and blank. The parts of `by` that are missing or no text
  are written as `unknown`, as an answer's are.
- **The vector file** `simple-inbox-vectors.json` holds 55 cases of 245 steps, 22 of them new: a sweep states
  the comments that it hands over, and a step may say that the publisher fails. The 33 cases of step 6 are as
  they were but for the hint under the comments heading, an empty list of comments in each sweep, and the type
  of the message that the inbox ignores. The Java module passed the 55 on its first run, and six planted drifts
  each failed a case: the punctuation after a name, a closed question that is not read, the inbox's own comment
  that is not recognised, a line of another gateway that is published, an id without the kind, and the blank
  line before a comment.
- **The run of the Java module,** on one broker with the Java engine's Playground example and the topics created
  first. A hand-over written into the file of an open `contract-review` question was on the notify topic 21
  seconds later, at the next sweep, without a record key and with the headers `type`, `spec` and `graph_id`; it
  came back to the inbox and changed nothing. A comment as the dashboard will publish it, sent twice, became one
  line. Nothing was published again in the 40 seconds after. A comment written just before the reply was
  published after the answer had marked the file, and the file kept its three lines. The inbox's log held
  neither a token nor a comment's text.
- **The Rust twin** holds the two vector files byte for byte and passed the 55 cases on its first run. The six
  drifts were planted there too and failed the same numbers of cases: 2, 2, 2, 4, 12 and 5. The port reads a
  line by hand, since its crate links no pattern library; takes the SHA-256 from the library that its engine
  links for the token; and reads a comment line's time in the machine's zone with its zone library, by the
  rule of the Java `LocalDateTime.atZone` - a time that the zone has twice is the earlier one, and a time that
  it skips is read with the offset before the gap. The vector file runs on fixed offsets and holds no case of
  that rule. Run beside the Java engine's Playground example, the Rust gateway did what the Java module did.
- **Not built in this change:** the dashboard's half - the schema version, the intake of a comment, the
  publication of its own, and the pages of its store and its API - which is the next note.
- **Not run in this change:** two gateways that exchange comments, which waited for the dashboard's half; a
  broker with TLS or SASL; a zone with a change of its offset at the time that a comment line names.

### Step 8, the dashboard's half of the comment type (2026-12-25)

Built in the Python pack and ported to the Node.js pack, both from one vector file (mercury-python #125 and
mercury-nodejs #179), with the two published pages brought to schema version 2.

- **The intake keeps a comment.** `inbox.intake` accepts a `comment` and writes it to `inbox_comment` under the
  message's id, with `by.id` as its author, `by.kind`, `by.via`, the message's time and the time the inbox took
  it. A comment is no row of `inbox`: it has no state and answers nothing. The packs hold the engines' contract
  file of 109 cases byte for byte, and refuse a comment with the engines' reasons.
- **The comment call publishes.** It reads the question - 404 when the id is no question, before anything is
  published - builds the message with a new id, hands it to `simple.kafka.notification` with the headers `topic`,
  `type`, `spec` and `graph_id` and no key, and writes the comment when the publisher has answered. The other
  order would keep a comment that no other gateway ever shows when the broker fails. The price is the reverse
  case, which section 22 declares: the broker took the comment and the store did not.
- **One writer of a comment.** Two instances may take the same comment at the same moment: the one that
  published it writes it after the call, and another reads it from the topic. The write looks for the message's
  id and inserts when there is none, inside the advisory lock that every write of the inbox takes; a unique index
  holds the id once. An `INSERT ... ON CONFLICT DO NOTHING` was the first form and was given up, since a conflict
  spends a value of the comment's number and of the change sequence.
- **The assignment is a function of what the inbox holds.** A comment with a `refer_to` does not simply set
  `assigned_to`: after its insert the store reads the question's latest comment that asks - by the comment's time,
  then its message id, then its number - and sets the row when it says something else. A question that arrives
  after its comments is settled with the same read. The assignment is therefore the same in every order of
  arrival, which the vector file's state cases show in both orders.
- **Schema version 2.** Four columns on `inbox_comment` and a unique index on the message's id. The same file
  brings a database of version 1 up: `ADD COLUMN IF NOT EXISTS`, and one update that marks the comments without a
  gateway as a person's, written in the dashboard, with the time they were written as the time they were taken.
  The store reads `inbox_schema` when it opens and refuses an earlier version by name, since its first comment
  would otherwise fail on a column. That read needs a right the writer's role did not have, so the file's role
  comments grant it; opened as that role without the grant, the store was refused by the database.
- **The purge reaches a comment without a question.** In version 1 a comment was written only for a question
  that the inbox held, and the purge removed the comments of the questions it removed. A comment of another
  gateway may name a question that never arrives, or one that an earlier purge removed, and the two statements
  left it for good. A third statement removes it once the inbox has held it for the retention. Run on seeded
  rows, the released purge left three such comments and the new one left the one that was held for a day.
- **`inbox.comment.topic`** names the topic, `notify-person` unless set, since the adapter file binds topics by
  their names and a question does not name its notify topic (R20). A dashboard without an adapter file keeps a
  comment and publishes nothing, and says so when it starts.
- **The vector file** `inbox-dashboard-vectors.json` is version 2 and holds 536 cases, 38 more: 21 intake cases
  of a comment in place of the one case of the reserved type; 12 new state cases, where a step may be a comment
  message; 4 cases of the message that a person's comment is published as; and 2 settings cases. The Node.js port
  passed the file on its first run.
- **On a live PostgreSQL,** in both packs: a database of version 1 was refused by name and one without the
  schema by the failure's type; the file, applied twice, brought version 1 to version 2 and its comment read back
  as a person's; the 30 state cases ran step by step against the reference store; and 24 comments, each written
  twice at the same moment, were kept once each in each of 3 runs. With the lock taken out of the comment's write
  each of 3 runs failed on the unique index, in both packs. The store of the released dashboard ran on the
  version 2 database beside the new one: each read the other's comments and assignments, the released one ignored
  a comment message, and a comment written through it had no kind and no gateway until the file was applied once
  more. That is the order of an upgrade: the file first, then the instances.
- **Two gateways exchanged comments,** on one broker with the Java engine's Playground example, the Java Simple
  inbox and one pack's dashboard on PostgreSQL, the topics created first and no model in the run. A hand-over
  written into the file of an open `contract-review` question was a comment in the dashboard at the Simple
  inbox's next sweep - by `autopilot`, `ai`, through `simple-inbox` - and assigned the question to `human`, by
  which the list found it. A comment written in the dashboard with `refer_to: ai` became a line of the file,
  `[inbox-dashboard] jane.doe (human): ...`, and assigned the question to `ai`. Each gateway held each comment
  once, and its own comment coming back changed nothing. After 40 seconds the notify topic held the two comments
  and no other, the dashboard's without a key and with the headers `type`, `spec` and `graph_id`. The reply
  through the file's command was accepted, both gateways marked the question answered, and the assignment stayed.
  The answered question took a further comment, which reached the file. No answer of the dashboard held a resume
  link, and its log held no token, no comment's text and no name. 20 of 20 checks held with the Python pack and
  20 of 20 with the Node.js pack.
- **A broker that is down.** With the broker stopped after the question had arrived, the comment call answered
  503 after ten seconds, `the comment could not be published`, in both packs; nothing was kept and nobody was
  assigned, and the log named the publisher's status and not the comment.
- **Not run:** the `oauth2` mode; a broker with TLS or SASL; a record that the Kafka client delivers after the
  ten seconds; dashboards of both packs at once; the Rust engine and its Simple inbox beside a dashboard, whose
  comment message is the Java module's by the shared vector file; and a comment that the Simple inbox shows with
  a name it puts in front, which its own vector file holds.
