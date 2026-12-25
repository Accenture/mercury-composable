# Ask a person (`ask.person`, `ask.answer`, `notify.person`)

The engine side of the ask-a-person protocol, ADR-0043 (raised as RFC-0022; design spec:
`draft-design-specs/ask-a-person-protocol.md`). A graph that must wait for a person publishes a question in one
standard format to a Kafka topic, with a signed link by which the answer comes back. Gateways - an inbox, a chat
bridge, an agent that screens first - read the topic, deliver the question and send the reply to the graph's own
endpoint. The engine verifies the reply, publishes the answer, and the run continues.

**Accepted on 2026-12-25, after the protocol's live drive, and not released yet.** ADR-0043 supersedes ADR-0039,
whose hold path is the one that the current release ships; ADR-0039's extensions stay in the language packs until
they are retired.

The module is opt-in: adding the jar registers the three functions. It links no Kafka client. It publishes through
a route name, by default `simple.kafka.notification` of `minimalist-kafka`, which the application adds itself.

```xml
<dependency>
    <groupId>org.platformlambda</groupId>
    <artifactId>ask-person</artifactId>
    <version>x.y.z</version>
</dependency>
```

Use the Mercury release your application builds with in place of `x.y.z`.

## A runnable example

`examples/minigraph-playground` ships three graphs on this hold path: `contract-review`, a deterministic graph
that asks with items of its own, and `order-assistant-next` and `plan-assistant-next`, the two agent-loop graphs.
Its `graph/README.md` has the commands, and the guide `docs/guides/ask-a-person-protocol.md` walks through
the hold path node by node.

## The three functions

A graph reaches each function with `graph.task`. The graph and the node are read from the `x-graph-id` and `x-node`
headers that `graph.task` sets after the input mapping, so a mapping cannot name another graph.

### `ask.person`

Called before the graph suspends. It checks the input, gives the question an id, issues the resume token, and
publishes one `question` message. It answers when the broker has acknowledged the record.

| Input | Required | Meaning |
| --- | --- | --- |
| `correlation_id` | yes | the transaction, mapped from `model.cid` |
| `description` | yes | the use case in the author's words |
| `summary` | yes | one line that a chat or a list can show |
| `details` | no | a longer text |
| `items` | one of `items`, `calls` | what must be answered: each item has an `id`, a `kind` (`yes_no`, `choice` or `text`) and a `prompt`; a `choice` has `options`, each a `value` and a `label` |
| `calls` | one of `items`, `calls` | the `approval.calls` block of `llm.run`; one item is made for each call that waits |
| `context` | no | facts to show with the question, as a JSON object |
| `screening` | no | `human` (the default), `ai` or `both` |
| `ttl` | yes | the suspend node's own time to live: seconds, or a number with `s`, `m`, `h` or `d` |
| `turn` | no | the loop's turn, or a stage |
| `conversation` | no | the transcript's conversation id |
| `topic`, `notify_topic` | no | the node's own topics |

It returns:

| Output | Meaning |
| --- | --- |
| `question_id` | the question's id, 32 hexadecimal characters |
| `expires_at` | when the token expires, UTC to the second |
| `question` | the message as it was published, without its `resume` object |
| `notify_topic` | the topic that the answer to this question is published to |
| `calls` | only when the items came from `calls`: `{id, ask}` for each call that waits, in the order of the calls |

The graph keeps the result in its model (`result -> model.ask`), where `ask.answer` reads it after the resume. The
token is in the published message alone. It is not in the result, so a suspension does not persist it.

**One question for each suspension.** A request that is one iteration of a `for_each` is refused with status 400
before anything is published - the node's own `for_each`, and a node of a subgraph that a parent's `for_each`
runs. The function knows by the `x-iteration-index` header of the graph context. Several things to ask in one wait
are the items of one question.

| Refusal | Status |
| --- | --- |
| the request is an iteration; a required input is missing; an item, the screening, the `ttl` or the `turn` is not valid | 400 |
| `ask.token.key` is not set; `ask.resume.url` is no URL or holds a user id and a password | 500 |
| the question could not be published | 503 |

### `ask.answer`

Called by the node at which a resumed run continues.

| Input | Mapped from | Meaning |
| --- | --- | --- |
| `question` | `model.ask.question` | the question as it was asked |
| `correlation_id` | `model.cid` | the transaction of this request |
| `token` | `input.header.x-resume-token` | the token that the reply presents, if any |
| `answers` | `input.body.answers` | one entry for each item: its `id`, a `value` and an optional `note` |
| `answered_by` | `input.body.answered_by` | the gateway's statement: a `kind` (`human` or `ai`), an `id` and a `via` |
| `notify_topic` | `model.ask.notify_topic` | where the answer is published; the default topic when it is not mapped |
| `calls` | `model.ask.calls` | only for the agent loop: the calls that wait, so that `decisions` is returned |

A request without a token is not a reply: the function returns `{accepted: false}` and publishes nothing. A request
with a token is checked in this order, and the first rule that fails is the refusal:

| Check | Status |
| --- | --- |
| the token is well formed, of version `v1`, and signed with the current or the previous key | 401 |
| the token's graph and correlation id are the request's | 401 |
| the token is not past its expiry | 410 |
| the token's question id is the id of the question that waits | 409 |
| `answered_by` holds a kind, an id and a via | 400 |
| an answer of kind `ai` is not for a question screened `human` | 403 |
| every item is answered once, with a value that fits its kind | 400 |
| the answer could be published | 503 |

A refusal names the rule and never the token, a text of the question or an answer. An accepted answer is published
to the notify topic before it is returned, so "answered" on the topic and "resumed" in the engine do not disagree.

It returns `{accepted: true, question_id, answers, answered_by, answered_at}`, with the answers in the order of the
items. With `calls` it also returns `decisions` in the shape `llm.run` takes, in the order of the calls:
`{id, answer}` for an ask row, and `{id, approved, note}` for a marked write, where the note begins with who
answered and when, `[jane.doe at 2026-12-22T08:02:11.482Z]`, as ADR-0039 wrote it.

### `notify.person`

Publishes one `notification` message, which asks for nothing. Input: `correlation_id` and `summary`, and optionally
`details`, `turn`, `question_id` (the question it follows) and `topic`. It returns the notification's `id` and
`time`. Give the node an exception handler of its own, so that a broker that is down does not stop a run for a
notification.

## The resume link and the token

A question message holds a `resume` object - the method, the URL and the headers of the request that answers it. A
gateway sends it as given and adds the reply body.

```json
"resume": {
  "method": "POST",
  "url": "https://graphs.example.com/api/graph/contract-review",
  "headers": {"X-Correlation-Id": "contract101", "X-Resume-Token": "v1.eyJjIjoi..."}
}
```

The token is `v1.<payload>.<mac>`: the canonical JSON of `{c, e, g, q}` - the correlation id, the expiry in epoch
seconds, the graph and the question id - and its HMAC-SHA256 under the UTF-8 bytes of `ask.token.key`, each part
base64url without padding. It holds no text of the question and no person. The engine verifies it with the key
alone, so every instance of an installation shares the key. A token has one spelling: a part with padding, a
payload with a space or a field too many is malformed whoever signed it.

Possession of the token is the authority to answer, and the token is on the question topic. Who may read that
topic decides who may answer.

## Configuration

| Key | Default | Meaning |
| --- | --- | --- |
| `ask.token.key` | none | the signing text; `ask.person` issues no token without it |
| `ask.token.previous-key` | none | accepted for verification during a rotation |
| `ask.resume.url` | `http://127.0.0.1:${rest.server.port}/api/graph/{graph_id}` | the graph endpoint as a gateway reaches it; `{graph_id}` is replaced |
| `ask.topic.question` | `ask-person` | the question topic of a node that names none |
| `ask.topic.notify` | `notify-person` | the notify topic of a node that names none |
| `ask.publish.route` | `simple.kafka.notification` | the function that publishes |

The header that carries the correlation id in the resume link is the application's `http.correlation.id.header`.
Each function runs up to 50 instances; `worker.instances.ask.person`, `worker.instances.ask.answer` and
`worker.instances.notify.person` change that.

Keep the signing text out of the configuration files: `ask.token.key=${ASK_TOKEN_KEY}` reads it from the
environment, as the application reads its other credentials.

### The publisher

The function behind `ask.publish.route` receives the topic in a `topic` header, the headers `type`, `spec` and
`graph_id` for the record's headers, and the message as a JSON object in the body. It answers when the record is
acknowledged and fails when it is not. A publish that takes longer than 10 seconds counts as failed. An
installation without Kafka binds another function with this contract to the key; the module's tests bind a
recorder.

## The messages

One JSON object for each record, in the format `ask-person/1`: a `question` on the question topic, an `answer` and
a `notification` on the notify topic. The design spec's Part II is the format's reference. A consumer ignores a
field it does not know and a message whose `type` it does not know, and refuses another major version.
`MessageCheck.of(message)` applies those rules for a consumer written in Java.

The format has a fourth type, `comment`, which is a gateway's: a comment that a person or an agent writes in one
gateway is published to the notify topic, so that it shows in the others. The functions of this module neither
publish nor read one, and a comment resumes no graph. `MessageCheck` knows what a comment needs, for a gateway
such as the Simple inbox.

## What the log holds

Each function writes one line: the question's or the notification's id, the graph, and for a question the number
of items, the screening and the expiry, for an answer the kind of who answered and the gateway. No line and no
refusal holds the token, a text of the question, an answer or a person's id. A publish that fails logs the publish
route, the topic and the status.

## Tests

- `AskVectorsTest` runs `src/test/resources/vectors/ask-person-vectors.json`, the contract as cases: the token
  issued and verified, the three functions with what each publishes and returns or the status and reason of its
  refusal, and what a consumer does with a message. A recorder stands in for the publisher, and each case gives
  its own time and ids. The Rust crate runs the same file byte for byte, and the language packs run its messages.
  The file is written by `scripts/generate-ask-person-vectors.py`, a second implementation of the contract in
  Python: to add a case, edit a list there, run the script and then these tests. With `--check` the script says
  whether the file is what it writes.
- `AskPlatformTest` runs the three functions through the platform: the registration from the classpath scan,
  every key read from a configuration file, the publish route, a token signed with the previous text, a refusal
  that reaches the caller with its status, a publisher that fails and a publish route that is not bound.
