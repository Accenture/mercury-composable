---
title: Inbox Dashboard API
summary: The published contract of the API of the ask-a-person protocol's Inbox dashboard (ADR-0043) -
  the calls under /api/inbox/ that list the questions an application asks a person, follow their changes as
  Server-Sent Events, send a signed-in person's answer to a question's resume link, publish a person's
  comment and show the comments of every gateway, and read the transcripts of a case - served by the
  language packs' inbox-dashboard application, for the Inbox page
  and for an installation that builds a dashboard of its own.
layer: operate
audience: [architect, developer, operator]
keywords: [inbox, inbox dashboard, API, ask a person, question, answer, comment, follow up, refer_to,
  assigned_to, Server-Sent Events, change sequence, cursor, replay, resume link, pending, inbox.identity,
  sign-in, oauth2,
  PKCE, transcripts, rest.yaml, RFC-0022, ADR-0043, RFC-0024]
related:
  - guides/inbox-store-contract.md
  - guides/ask-a-person-protocol.md
  - guides/transcript-audit-schema.md
  - guides/http-streaming.md
---

# Inbox Dashboard API

*Reference: The calls, their parameters and replies, the stream of changes and the sign-in - the contract a
page calls and an installation's own dashboard builds on.*

> **At a glance**
>
> - **What** — eight entries under `/api/inbox/`, each a function of the Inbox dashboard: the sign-in
>   configuration, a page of messages or the replay of every change after a cursor, one message with what
>   belongs to it, the stream of changes, an answer, a comment, and the transcripts of a case. JSON in and
>   out; the stream is Server-Sent Events.
> - **Why it matters** — a question that an application asks a person reaches people through a gateway. The
>   Inbox dashboard is the gateway that keeps the record, and this API is all of it that a browser sees. It is
>   what the field builds on: no UI module is published as a template, so an installation that wants the inbox
>   inside an operational dashboard of its own calls the same entries.
> - **For** developers who build a page on the inbox, and architects and operators who place the dashboard
>   behind their own sign-in.
> - **Where this stands** — built in both language packs (`extensions/inbox-dashboard`, Python and Node.js)
>   from one `rest.yaml` and one shared vector file, on version 2 of its store's schema, and not released yet.
>   The calls are those of the first build; since the dashboard's half of the protocol's `comment` type was
>   built, a comment is published, the comments of every gateway are shown, and a comment carries four more
>   fields. The protocol is accepted as
>   [ADR-0043](../arch-decisions/ADR.md#adr-0043) (2026-12-25, after its live drive; raised as RFC-0022 in the
>   [RFC register](../arch-decisions/RFC.md), and the design record is
>   `draft-design-specs/ask-a-person-protocol.md`, section 12). The page that calls this API is the Inbox module
>   of RFC-0024, which is open: the module is built in the engines' web application, and an engine whose
>   [`inbox.ui.enabled`](configuration-reference.md#inbox-ui-enabled) is `true` offers it and relays its calls
>   here. The page's own sign-in is a later step of that build, so the page works with `inbox.auth=none`. The
>   record behind the calls is the [Inbox Store Contract](inbox-store-contract.md).

## Where the API is served

The Inbox dashboard is a standalone application of a language pack, run in its own process, on port 8093
unless `rest.server.port` says otherwise. It reads the question topic and the notify topic of the
[ask-a-person protocol](ask-a-person-protocol.md) and keeps every message; an engine reaches it through Kafka
alone, and it reaches an engine through each question's own resume link. It publishes one kind of message
itself, a comment, to the notify topic.

Each call is an entry of the application's `rest.yaml` - the engines'
[REST automation](rest-automation/index.md), served by the pack's host - that names one function. The
functions are public routes, so an engine may also reach them by [Event over HTTP](event-over-http.md): that
is how an engine relays a page's calls (RFC-0024), and such a call does not pass `rest.yaml`.
Every function therefore asks who is at the page for itself ([Who is at the page](#who-is-at-the-page)), and
the answer is the same on both paths.

## The calls

| Call | Function | Answers |
|:--|:--|:--|
| `GET /api/inbox/config` | `inbox.config` | what a page needs before it signs a person in. Open: it holds no secret |
| `GET /api/inbox/messages` | `inbox.messages` | [a page](#the-list) of messages, newest first; with `since`, [the replay](#the-replay) of every change after a cursor |
| `GET /api/inbox/messages/{id}` | `inbox.message` | [one message](#one-message) and, for a question, its answer, its comments and its notifications |
| `GET /api/inbox/events` | `inbox.events` | [the stream](#the-stream) of changes, as Server-Sent Events |
| `POST /api/inbox/messages/{id}/answer` | `inbox.answer` | sends `{answers}` to the question's resume link and tells [the outcome](#answering-a-question) |
| `POST /api/inbox/messages/{id}/comments` | `inbox.comment` | publishes [a comment](#comments-and-follow-up) to the notify topic and keeps it; a comment may ask somebody to follow up |
| `GET /api/inbox/transcripts` | `inbox.transcripts` | the conversations of [the transcript audit store](#transcripts), newest first |
| `GET /api/inbox/transcripts/{conversation}` | `inbox.transcript` | one conversation with its turns |

Every entry but the configuration names `inbox.identity` as its authentication function.

## Conventions

**Values.** A reply is JSON, and a field without a value is `null` and not left out.

| Value | Written as |
|:--|:--|
| a message id, a conversation | 32 lower-case hexadecimal characters |
| an instant | ISO 8601: a date, an upper-case `T`, a time, then `Z` or an offset. A reply writes UTC with milliseconds, `2026-12-22T07:30:20.001Z` |
| a cursor of the change sequence | one to nineteen ASCII digits, no larger than 9223372036854775807 |
| a page size | a whole number in ASCII digits; 0 is taken as 1, and a value above the most a page takes as that most |
| a name, a search text | at most 200 characters, counted in Unicode code points, without the white space around it |
| a comment | at most 10,000 characters |

**Errors.** An error is the engines' standard body, with the HTTP status of the same number:

```json
{"type": "error", "status": 409, "message": "the question is answered"}
```

| Status | When |
|:--|:--|
| 400 | a parameter or a body that cannot be read; the message names the parameter |
| 401 | nobody is signed in, or the access token was not accepted |
| 404 | the inbox holds no such message, or the audit store no such conversation |
| 409 | the message cannot be answered: it is no question, it is answered, or an answer is pending |
| 410 | the question has expired |
| 503 | the store cannot be read or written (`the inbox is not available`), the broker did not take a comment (`the comment could not be published`), or the issuer's keys cannot be fetched |

## A row

A page, the replay, the stream and every other call carry a message as one row. For a question:

```json
{
  "id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06",
  "seq": 1,
  "type": "question",
  "question_id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06",
  "graph_id": "contract-review",
  "correlation_id": "contract101",
  "node": "ask",
  "turn": 2,
  "topic": "ask-person",
  "summary": "Clause 14 differs from the template",
  "message": {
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
    "details": "The supplier's draft limits liability to the contract value.",
    "items": [
      {"id": "a1", "kind": "choice", "prompt": "Which wording applies?",
       "options": [{"value": "1", "label": "Keep the template"},
                   {"value": "2", "label": "Accept the supplier's wording"}]}
    ],
    "screening": "both",
    "expires_at": "2026-12-24T07:30:20Z",
    "conversation": "0f8e7d6c5b4a39281706f5e4d3c2b1a0"
  },
  "sent_at": "2026-12-22T07:30:20.001Z",
  "received_at": "2026-12-22T07:31:00.000Z",
  "state": "open",
  "screening": "both",
  "expires_at": "2026-12-24T07:30:20.000Z",
  "assigned_to": null,
  "pending_by": null,
  "pending_at": null,
  "answered_by": null,
  "answered_at": null,
  "updated_at": "2026-12-22T07:31:00.000Z"
}
```

| Field | Meaning |
|:--|:--|
| `id`, `type` | the message's id and its type: `question`, `answer` or `notification` |
| `seq` | the change sequence, new at every change of the row: the cursor of the replay and of the stream |
| `question_id` | a question's own id; an answer's question; a notification's question, or null |
| `graph_id`, `correlation_id`, `node`, `turn` | from the message |
| `topic` | the topic the message arrived on |
| `summary` | from the message: what a list shows. Null for an answer |
| `message` | the message as it was received, **without `resume`**. A page builds its form from a question's `items` |
| `sent_at`, `received_at`, `updated_at` | the message's time, when the inbox took it, and the row's last change |
| `state`, `screening`, `expires_at` | a question's; null for the other types. The state is `open`, `pending`, `answered` or `expired` |
| `assigned_to` | whoever the latest comment that asks for a follow-up names: a person, an agent, or `human` or `ai` |
| `pending_by`, `pending_at` | who submitted an answer through this dashboard, and when |
| `answered_by`, `answered_at` | from the answer message: `{kind, id, via}` and the answer's time |

**No call returns the resume link.** A question's `resume` object - the request that answers it, with the
token - is what makes its holder able to answer. The dashboard keeps it while the question waits and sends
the reply itself, so a browser never holds a token.

A question joins its transcript by its correlation id:
`GET /api/inbox/transcripts?correlation_id=contract101`.

## The list

`GET /api/inbox/messages` answers `{messages, next, more}`: the rows that pass the filters, newest first.

| Parameter | Does |
|:--|:--|
| `state` | only the questions in that state: `open`, `pending`, `answered` or `expired` |
| `type` | only that type: `question`, `answer` or `notification` |
| `assigned_to` | only the questions assigned to that name. `assigned_to=human` lists the questions that an agent handed over to a person |
| `q` | a text search, in any letter case, over the summary, the description, the graph and the correlation id |
| `limit` | the page size: 100 unless given, at most 1,000 |
| `before` | the `next` of the page before: the older page |

The order is the message's own time and then its id, so two messages of one millisecond are told apart.
`next` is `<time>,<id>` of the last row, and `before` takes it as it is; a `before` that is a time alone
continues below that time. `more` is true when the page is full, and `next` is null for an empty page.

```text
GET /api/inbox/messages?state=open&limit=3
GET /api/inbox/messages?state=open&limit=3&before=2026-12-22T07:30:00.000Z,00000000000000000000000000000005
```

The list is paged because an inbox that nobody answers grows to hundreds of messages.

## The replay

`GET /api/inbox/messages?since=<seq>` answers every row and every comment that changed after the cursor,
oldest change first: `{messages, comments, next, more}`. It takes `limit` and no filter, and `since` together
with `before` is refused. `next` is the cursor to continue from - the highest sequence in the reply, or the
cursor that was given when nothing changed - and `more` is true when the reply is full.

```json
{"messages": [{"id": "c41d07b2a9e84f13b6d5a0e7f2c98b14", "seq": 5, "type": "answer", "...": "..."},
              {"id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06", "seq": 6, "type": "question", "state": "answered", "...": "..."}],
 "comments": [{"id": 1, "seq": 2, "question_id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06", "...": "..."}],
 "next": 6, "more": false}
```

A row appears once, as it stands, under its newest sequence: the question above was written, commented on and
answered, and the replay from 0 tells it once. `since=0` tells the whole record. The replay is what a page
calls when it comes back after a pause, and what a second system calls to follow the inbox without a stream.

## One message

`GET /api/inbox/messages/{id}` answers `{message, answer, comments, notifications}`:

- `message` is the row;
- `answer` is the row of the answer message that stands for a question, or null;
- `comments` are the question's [comments](#comments-and-follow-up), of every gateway, by the time they were
  written, oldest first;
- `notifications` are the rows of the notifications that name the question, oldest first.

For a message that is no question, `answer` is null and the two lists are empty.

## The stream

`GET /api/inbox/events` holds a connection open and answers `text/event-stream`. Each event has a name and
one line of JSON:

```text
event: ready
data: {"seq": 4}

event: message
data: {"id": "c41d07b2a9e84f13b6d5a0e7f2c98b14", "seq": 5, "type": "answer", ...}

event: message
data: {"id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06", "seq": 6, "type": "question", "state": "answered", ...}
```

| Event | Data |
|:--|:--|
| `ready` | `{"seq": <cursor>}`: the cursor the stream starts from. It is always the first event |
| `message` | a row that changed, as above |
| `comment` | a new comment, written here or in another gateway |

- **Without a cursor the stream starts at the present.** The inbox is a record that keeps growing, so what it
  already holds is read with the list, a page at a time. A page that opens the stream, waits for `ready` and
  then reads the list misses no change.
- **With a cursor the stream first tells every change after it,** then follows. The cursor is the `since`
  parameter or a `Last-Event-ID` header, and the header wins when a request carries both. `since=0` tells the
  whole record.
- **An event carries no `id:` line.** A page keeps the highest `seq` it has seen and comes back with
  `?since=<seq>`. An `EventSource` that reconnects by itself sends no cursor, so its stream starts at the
  present again: a page that must miss nothing reconnects itself with `since`, or calls the replay.
- **A row is told as it stands when the feed reads it.** The instance that wrote a change tells its own
  streams at once; another instance finds it with its poll, a second by default (`inbox.poll`). A state that
  lasts less than a poll - `pending`, when the answer message follows at once - may not be told by an instance
  that did not write it.
- **A page parses the data and compares no text.** The Python pack writes a space after a colon and a comma
  (`{"seq": 4}`) and the Node.js pack writes none (`{"seq":4}`).
- **The stream ends when the application stops,** and after a day without an event. The host sends
  keep-alive comments while nothing changes. A page reconnects, to any instance, with its cursor.

## Answering a question

`POST /api/inbox/messages/{id}/answer` with the answers, one entry for each item of the question:

```json
{"answers": [{"id": "a1", "value": "2", "note": "Agreed with legal"}]}
```

1. **The question must be open and in time.** 404 for an id the inbox does not hold; 409 for a message that
   is no question, for an answered question and for one whose answer is pending; 410 for an expired one.
   Nothing is sent.

2. **The question becomes `pending`,** by the signed-in person. Of two people who submit at once, one is told
   409 and no second reply is sent.

3. **The reply goes to the question's resume link,** with the link's method and headers as the question gave
   them and `application/json` as its content type:

    ```json
    {"answers": [{"id": "a1", "value": "2", "note": "Agreed with legal"}],
     "answered_by": {"kind": "human", "id": "jane.doe", "via": "inbox-dashboard"}}
    ```

    A redirect is not followed: the token goes to the URL that the question names.

4. **The call answers 200 with the row and the outcome** - the status and the body of the engine's answer:

    ```json
    {"message": {"id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06", "seq": 4, "state": "pending",
                 "pending_by": "jane.doe", "pending_at": "2026-12-22T08:02:00.000Z", "...": "..."},
     "outcome": {"status": 200, "body": {"...": "..."}}}
    ```

**The outcome decides, not the call's own status.** A 2xx outcome leaves the question `pending` until its
answer message arrives from the notify topic, which is what makes it `answered`. Any other outcome returns the
question to `open`, and `outcome.body` carries the engine's reason - for example 400 for an answer that does
not fit its item, 409 when another reply was first, 410 for a token that has expired. A link that does not
answer within `inbox.reply.timeout`, ten seconds by default, is the outcome 502.

Whether each answer fits its item is the engine's to say, in its own words: the dashboard checks only that
`answers` is a list of maps that is not empty. A question that stays pending for longer than
`inbox.pending.timeout`, five minutes by default, is open again; its answer message normally arrives within
seconds.

## Comments and follow-up

A comment is a note on a question, by a person or an agent, and the fourth message of the protocol
([Ask a Person on a Topic](ask-a-person-protocol.md)). Every gateway publishes the comments that are written
in it to the notify topic and reads the comments of the others, so a question shows the same comments wherever
it is read: a hand-over that an auto-pilot agent wrote into a file of the Simple inbox is a comment here, and
a comment written here is a line of that file. A comment answers nothing. It resumes no graph and changes no
state, a question in any state takes one, and whoever may answer the question may still answer it.

### A comment

One message, the replay, the stream and the comment call carry a comment as:

```json
{"id": 2, "seq": 5, "question_id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06", "author": "autopilot",
 "text": "@human the knowledge base holds no earlier decision on a liability limit", "refer_to": "human",
 "created_at": "2026-12-22T07:41:00.000Z", "message_id": "4761e644610803344902f17589bb63b9",
 "kind": "ai", "via": "simple-inbox", "received_at": "2026-12-22T07:41:21.000Z"}
```

| Field | Meaning |
|:--|:--|
| `id` | the comment's number in this inbox |
| `seq` | the change sequence: the cursor of the replay and of the stream |
| `question_id` | the question it is on |
| `author`, `kind`, `via` | who wrote it, of which kind - `human` or `ai` - and through which gateway: `by.id`, `by.kind` and `by.via` of the comment message. A part that the message leaves out is `unknown` |
| `text` | the comment as it was written |
| `refer_to` | whoever it asks to follow up, or null |
| `created_at` | the comment message's time: when its gateway says the comment was written |
| `received_at` | when this inbox took it |
| `message_id` | the comment message's id. Null for a comment that version 1 of the store wrote, which was never published |

Who wrote a comment is a statement of the gateway that published it, as who answered is.

### Writing a comment

`POST /api/inbox/messages/{id}/comments` writes a comment by the signed-in person:

```json
{"text": "Jane, can you take this?", "refer_to": "jane.doe"}
```

`text` is required, and `refer_to` is optional.

1. The id must be a question's that the inbox holds: 404 otherwise, and nothing is published.
2. The comment becomes a `comment` message of the protocol with an id of its own, by
   `{"kind": "human", "id": <person>, "via": "inbox-dashboard"}`, for the question's graph and correlation id.
   The text is published as it was written.
3. The message is published to the notify topic. A broker that does not take it within 10 seconds is a 503,
   `the comment could not be published`, and nothing is kept.
4. The comment is kept, and the call answers 201 with the comment and the question's row as it then stands:

```json
{"comment": {"id": 1, "seq": 2, "question_id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06", "author": "sam.lee",
             "text": "Jane, can you take this?", "refer_to": "jane.doe",
             "created_at": "2026-12-22T07:40:00.000Z", "message_id": "3d9c1b7e2a5f48c06e1d4b8a9f0c7e25",
             "kind": "human", "via": "inbox-dashboard", "received_at": "2026-12-22T07:40:00.000Z"},
 "message": {"id": "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06", "seq": 3, "state": "open",
             "assigned_to": "jane.doe", "...": "..."}}
```

The comment comes back from the notify topic like any other and changes nothing, since the inbox holds its
message id: a page is told a comment once.

**A 503 says that the comment was not kept here.** When the broker did not take it, it is nowhere. When the
broker took it and the store did not, the call says `the inbox is not available` and the comment is kept when
it arrives from the topic. A page that sends a comment again after a 503 writes a second comment, so it reads
the question's comments first.

| Key | Default | For |
|:--|:--|:--|
| `inbox.comment.topic` | `notify-person` | the topic a comment that is written here is published to: the notify topic that the dashboard's adapter file binds, so that every gateway reads it |

A dashboard whose configuration names no adapter file reads no topic and publishes nothing: a comment is then
kept in its inbox alone, and the application says so when it starts.

### Follow-up

`refer_to` names whoever is asked to follow up: a person's id, an agent's name, or `human` or `ai` for a
hand-over that names nobody. The question is then assigned to that name - `assigned_to` in its row, which the
list filters by. A question is assigned to whoever its latest comment with a `refer_to` names, by the
comment's time and then its message id, in whatever order the comments and the question arrive. A comment
without a `refer_to` leaves the assignment as it is.

The dashboard reads no name out of a comment's text and puts none in: `refer_to` alone names whoever is asked.
The Simple inbox shows such a comment with the name after an at sign at its start. A name is not checked
against a directory: the person is whoever the installation's sign-in names that way.

## Transcripts

A question of an agent loop has a transcript: what the model was told and what it said. The two calls read the
[transcript audit store](transcript-audit-schema.md), which lives in the same database as the inbox, and write
nothing.

`GET /api/inbox/transcripts` answers `{conversations, next, more}`, newest first by `started_at`:

| Parameter | Does |
|:--|:--|
| `correlation_id` | only the conversations of that transaction |
| `graph_id` | only the conversations of that graph |
| `limit` | the page size: 50 unless given, at most 200 |
| `before` | an instant: only the conversations that started before it. `next` is the `started_at` of the last one |

A conversation in the list is the audit store's conversation row without its `system` prompt and its `tools`.
`GET /api/inbox/transcripts/{conversation}` answers `{conversation, turns}`: the row with both, and the turns
in order, each with its `request`, `response` and `calls` as the model exchanged them. The columns are those
of the [Transcript Audit Schema](transcript-audit-schema.md).

With the inbox in memory (`inbox.store: memory`) there is no audit store: the list is empty and a
conversation is 404.

## Who is at the page

One function, `inbox.identity`, decides. It is the authentication function of the `rest.yaml` entries, and
each function of the API asks it once more with the request as it came. A function never reads the request's
session map: an engine that relays a call does not pass `rest.yaml`, and a caller of the event endpoint
writes that map itself.

The function receives the request as the engines' request map and answers `true` with the person in a `who`
header, or an error whose status and message the page sees. The person it names is `pending_by` of an answer
submitted here, `answered_by.id` of the reply to the engine, and `by.id` of a comment written here - its
`author`.

**An installation integrates its own identity provider by registering its own function under the route
`inbox.identity`.** The sample that ships is selected by `inbox.auth`:

| Mode | Who is at the page |
|:--|:--|
| `none` | for development: nobody is asked. A page names its user in the `X-Inbox-User` header, and a call without it is made by `anonymous` |
| `oauth2` | the bearer access token of the `Authorization` header, validated against the issuer's published keys: its signature, its expiry, and its issuer and audience where they are configured. The person is the token's `preferred_username`, else its `email`, else its `sub` |

`GET /api/inbox/config` tells a page which one applies, before anybody is signed in:

```json
{"auth": "oauth2", "title": "Inbox",
 "oauth2": {"issuer": "https://id.example.com/realms/inbox", "client_id": "inbox-ui",
            "scopes": "openid profile email", "audience": "inbox"}}
```

Under `none` the reply is `{"auth": "none", "title": "Inbox"}`. Under `oauth2` a page signs a person in by
Authorization Code with PKCE, as a public client in the browser, from the issuer and the client id of this
reply. The reply holds no secret, since a public client has none.

| Key | Default | For |
|:--|:--|:--|
| `inbox.auth` | `none` | `none` or `oauth2` |
| `inbox.oauth2.issuer`, `.audience`, `.jwks-url` | none | the token's validation. The keys are read from `.jwks-url`, or from the issuer's discovery document. A URL that holds a user id and a password stops the application at start, by the key's name |
| `inbox.oauth2.client-id`, `.scopes` | none, `openid profile email` | the page's sign-in |
| `inbox.title` | `Inbox` | the page's title |

## Building a page on it

The order that misses no change:

1. `GET /api/inbox/config`, and sign the person in when the mode asks for it.
2. Open `GET /api/inbox/events` and wait for `ready`. Keep its `seq` as the cursor.
3. Read the list, `GET /api/inbox/messages`, a page at a time, for what the inbox already holds.
4. Apply each `message` and `comment` event to what is shown, by its id, and keep the highest `seq`. A row
   that the list already showed arrives again when it changes, whole.
5. After a break, open the stream again with `?since=<seq>`.
6. To answer, post the answers and show the outcome. The question's row arrives on the stream as `pending`,
   and as `answered` once the engine's answer message is there.
7. To comment, post the text. The comment arrives on the stream as a `comment` event, as a comment of another
   gateway does, and a question that it assigns arrives as a `message` event.

## What to know before a deployment

- **A gateway is trusted and a browser is not.** The dashboard holds the resume links and sends the replies;
  a browser holds a sign-in and nothing that answers a question. Whoever the identity function names is
  stated to the engine as the person who answered, so the function is the installation's to get right.
- **`none` is for development.** It takes the name a page offers as given.
- **The dashboard's own log lines** name a message by its id, its type and its graph, a reply by the status
  of the engine's answer, and a failure of the store by its type. They are written without the resume link,
  the token, a person's name and a comment's text. What the libraries beneath the application write is
  theirs.
- **Personal data.** A question, an answer and a comment are shown as they were written, and a comment that
  is written here is published to the notify topic with the name of whoever wrote it.
- **The dashboard writes to the notify topic.** Its Kafka principal reads the question topic and the notify
  topic, writes its dead-letter topic and, for the comments, writes the notify topic.
- **A comment is published, then kept.** The publisher waits 10 seconds for the broker. A record that the
  Kafka client delivers only after that arrives from the topic and is kept, although the call said 503.
- **Not run yet:** the `oauth2` mode against an identity provider, a broker with TLS or SASL, and dashboards
  of both packs at once. The dashboard ran beside both engines in the protocol's
  live drive of 2026-12-25 (`docs/test-reports/ask-person-protocol-live-drive.md`), with `inbox.auth=none`;
  with the comments, each pack's dashboard ran beside the Java engine and its Simple inbox, the two gateways
  exchanging comments (the design record's build notes, section 24).
- **Relayed by an engine,** each call answers as it does here: each engine relayed the calls of each pack's
  dashboard on 2026-12-26, with `inbox.auth=none`, and the replies were equal - a refusal as the same JSON
  object, whose keys the engine writes in its own order (`draft-design-specs/playground-ui-modules.md`,
  section 18.3). A dashboard that is down answers a relayed call with 500, in the words of the engine's HTTP
  client.

## See also

- [Inbox Store Contract](inbox-store-contract.md) — the record behind these calls: the tables, a question's states and the change sequence.
- [Ask a Person on a Topic](ask-a-person-protocol.md) — the protocol: the question, the resume link, the reply and the answer.
- [Transcript Audit Schema](transcript-audit-schema.md) — the conversations and turns that the two transcript calls return.
- [HTTP Response Streaming](http-streaming.md) — how a function writes a stream of events through REST automation.
- [REST Automation](rest-automation/index.md) — the `rest.yaml` entries and the authentication function.
- [ADR ledger](../arch-decisions/ADR.md#adr-0043) — ADR-0043, the decision this API belongs to.
- [RFC register](../arch-decisions/RFC.md) — RFC-0022, where the protocol was proposed and ruled on, and RFC-0024, the page that calls this API.
