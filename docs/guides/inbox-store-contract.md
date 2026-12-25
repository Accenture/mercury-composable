---
title: Inbox Store Contract
summary: The published contract of the inbox store of the ask-a-person protocol's Inbox dashboard (ADR-0043) -
  every question, answer and notification as the dashboard received it from the two topics, a
  question's state, the comments of every gateway, and the change sequence that a feed reads - written by the
  language packs' inbox-dashboard application on PostgreSQL, so an installation can read the record and
  implement the same contract on its own database.
layer: operate
audience: [architect, developer, operator]
keywords: [inbox, inbox store, inbox dashboard, ask a person, question, answer, notification, comment, state,
  open, pending, answered, expired, change sequence, advisory lock, snapshot, postgresql, schema, purge,
  retention, schema version, refer_to, RFC-0022, ADR-0043]
related:
  - guides/inbox-dashboard-api.md
  - guides/ask-a-person-protocol.md
  - guides/transcript-audit-schema.md
---

# Inbox Store Contract

*Reference: The two tables, the change sequence, the write and read semantics and the operations a store
answers - the contract the Inbox dashboard writes and an installation may re-implement on another database.*

> **At a glance**
>
> - **What** — one row for every message of the ask-a-person protocol that the Inbox dashboard received - a
>   question, an answer, a notification - as it was received, with a question's state beside it; a second
>   table for the comments on a question, those written in the dashboard and those of every other gateway; and
>   one change sequence that both tables draw from, so a reader can ask for every change after a cursor.
>   PostgreSQL is the reference store, shipped with the
>   Python and Node.js packs as `extensions/inbox-dashboard/schema/postgres.sql`, in the database of the
>   [transcript audit tables](transcript-audit-schema.md).
> - **Why it matters** — a question that waits for a person is an event on a topic, and a topic is no place to
>   look something up. The inbox is the record: what was asked, who answered through which gateway, what was
>   said about it, and what happened while a person was away. Several instances of the dashboard, of either
>   pack, write one inbox.
> - **For** architects and operators who run the Inbox dashboard, and anyone implementing the contract on a
>   database other than PostgreSQL.
> - **Where this stands** — schema version 2, which holds the comments of every gateway where version 1 held
>   the dashboard's own, built in both language packs from one shared vector file and one schema file, and not
>   released yet. The protocol is accepted as
>   [ADR-0043](../arch-decisions/ADR.md#adr-0043) (2026-12-25, after its live drive; raised as RFC-0022 in the
>   [RFC register](../arch-decisions/RFC.md), and the design record is
>   `draft-design-specs/ask-a-person-protocol.md`, section 12). The calls that read and write this store for
>   a page are the [Inbox Dashboard API](inbox-dashboard-api.md).

## The record, and who writes it

An engine publishes a question to a Kafka topic and suspends; it publishes the answer it accepted, and its
notifications, to a second topic ([Ask a Person on a Topic](ask-a-person-protocol.md)). The Inbox dashboard is a
gateway: it reads both topics under its own consumer group and writes every message it accepts to the inbox.
It is the store's only writer, and any number of its instances share the store. One message it publishes
itself: a comment that a person writes in it goes to the notify topic, where every gateway reads it.

Three properties shape everything below:

- **Messages have no order and may repeat.** The two topics have no order between them and delivery is at
  least once. A write therefore never depends on what arrived first: a question that arrives finds its
  answer, if one is there, and an answer that arrives marks its question, if one is there.
- **A question is answered only by an answer message.** Whichever gateway collected the answer, the engine
  publishes it, and that message alone sets `answered`. What the dashboard does itself - a person submitted
  an answer here - is `pending`.
- **Every write moves one change sequence.** A reader that holds a cursor asks for every change after it and
  misses none. That is what a browser's stream and a second instance's feed are built on.

## What is recorded

**A message** - one row of `inbox` for each message, under the message's own id:

| Column | Meaning |
|:--|:--|
| `id` | the message's id, 32 lower-case hexadecimal characters: the key, so a message that is delivered again changes nothing |
| `seq` | the change sequence: a new value at every write of the row, greater than every value a reader has seen |
| `type` | `question`, `answer` or `notification` |
| `question_id` | a question's own id; an answer's question; a notification's question, or null when it names none |
| `graph_id`, `correlation_id` | the graph - or the flow - and the transaction, from the message. A question joins its transcript by them |
| `node`, `turn` | from the message; null when it names none. `turn` is a whole number from 0 to 2147483647 |
| `topic` | the topic the message arrived on |
| `summary` | a question's or a notification's one line, for a list and a search; null for an answer |
| `message` | the message as it was received, as JSON. A question's holds its `resume` object - the request that answers it, with the token - while the question is `open` or `pending`, and loses it when the question is `answered` or `expired` |
| `sent_at` | the message's `time` |
| `received_at` | when the inbox took the message |
| `state` | a question's state (below); null for an answer and a notification |
| `screening` | a question's `screening`, as the message gave it |
| `expires_at` | a question's expiry |
| `assigned_to` | whoever the latest comment with a `refer_to` asks to follow up: a person, an agent, or `human` or `ai` for a hand-over that names nobody. The latest is by the comment's `created_at` and then its `message_id` |
| `pending_by`, `pending_at` | who submitted an answer through this dashboard, and when. Null again when the question returns to `open`; left as they are when the answer message arrives, so an answered row still says who submitted here |
| `answered_by`, `answered_at` | from the answer message that stands: its `answered_by` object (`kind`, `id`, `via`) and its `time` |
| `updated_at` | the row's last write |

**A comment** - one row of `inbox_comment` for each comment on a question:

| Column | Meaning |
|:--|:--|
| `id` | the comment's number, from the table's own sequence |
| `seq` | the change sequence, the same one as the inbox's |
| `question_id` | the question the comment is on, which may arrive after it |
| `author` | the comment's `by.id`: who wrote it. For a comment written here, the signed-in person |
| `kind` | the comment's `by.kind`: `human` or `ai` |
| `via` | the comment's `by.via`: the gateway it was written in, `inbox-dashboard` for one written here |
| `text` | the comment as it was written; the API takes at most 10,000 characters |
| `refer_to` | whoever the comment asks to follow up, or null: a name, or `human` or `ai` |
| `created_at` | the comment message's `time`: when its gateway says it was written |
| `received_at` | when the inbox took it |
| `message_id` | the comment message's id, held once: a comment that is delivered again changes nothing. Null for a comment that version 1 wrote, which was never published |

A comment is the fourth message of the protocol ([Ask a Person on a Topic](ask-a-person-protocol.md)): one
that a person writes in the dashboard, which the dashboard publishes to the notify topic, and one of another
gateway, which arrives from it - a hand-over that an auto-pilot agent wrote into a file of the Simple inbox,
for instance. It is no row of `inbox`: it answers nothing and changes no state. A part of `by` that a comment
leaves out is written `unknown`. Who commented is a statement of the gateway that published the comment, as
who answered is.

## A question's state

| State | Set when |
|:--|:--|
| `open` | the question arrives, no answer for it is in the inbox and its expiry has not passed |
| `pending` | a person submitted an answer through this dashboard; the reply went, or is going, to the question's resume link |
| `answered` | an answer message that names the question is in the inbox |
| `expired` | the expiry passed while the question was `open` |

The moves, and the write that makes each:

| From | To | Write | Condition |
|:--|:--|:--|:--|
| - | `open` | the question's intake | no answer names it, and it arrives at or before its expiry |
| - | `answered` | the question's intake | an answer that names it is already in the inbox |
| - | `expired` | the question's intake | it arrives past its expiry, and no answer names it |
| `open` | `pending` | `pending` | the question is `open` and its expiry has not passed |
| `pending` | `open` | `reopen`, when the engine did not accept the reply | the question is `pending` |
| `pending` | `open` | the sweep | it has been pending since before the instant the sweep names |
| `open` | `expired` | the sweep | its expiry has passed |
| `open`, `pending`, `expired` | `answered` | the answer's intake | - |

A question at the instant of its expiry is in time, and one a millisecond later is not, which is the engine's
own rule for a reply. A pending question does not expire: it returns to `open` first, by the sweep, and
expires from there. An answer message marks a question `answered` whatever state it is in, an expired one
included, because the engine's message is the fact.

**Of two answer messages for one question the earlier one stands,** by the message's `time` and then its id,
whichever arrives first. An engine gives a suspended question to one reply, so two answers are rare; the rule
makes every instance and every order of arrival write the same row. Each answer message is still its own row.

**The token leaves the row with the wait.** The intake and the sweep remove `resume` from a question's
`message` when they write `answered` or `expired`. While the question waits, the store holds a credential:
whoever reads the `message` column of an open question can answer it.

## The reference schema (PostgreSQL)

Shipped as `extensions/inbox-dashboard/schema/postgres.sql` in each language pack, byte for byte the same,
and applied by an installation's own migration or, for development, by the pack's
`extensions/inbox-dashboard/dev/schema-apply.sh`. Every statement is safe to repeat. This is version 2. The
dashboard reads `inbox_schema` when it starts and does not start on an earlier version; its refusal names the
file.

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

The `question` table of the earlier ask-a-person flow ([Ask a Person](ask-a-person.md), ADR-0039) is left as it
is, and nothing is migrated.

### From version 1

Version 1 held the comments of the dashboard alone, which were no messages. The same file brings a database of
version 1 to version 2 and keeps what it holds: it adds the four columns to `inbox_comment`, marks the comments
it finds as what they are - a person's, written in the dashboard, without a message id - and records the
version.

To upgrade, apply the file and then replace the instances. An instance of version 1 keeps working on a
database of version 2, with two effects until the last one is gone:

- it ignores a comment that it takes from the notify topic, as a type it does not know, so that comment is not
  kept;
- a comment written through it is not published, and has no `kind`, `via` and `received_at` until the file is
  applied once more.

## The change sequence

Every write of a message's row and every new comment takes the next value of `inbox_seq`. A reader keeps the
highest value it has seen as its cursor and asks for what came after it. For that to miss nothing, a change
must never appear below a cursor that a reader already holds, and a sequence alone does not give that: a
transaction that took its value first may commit last. The store adds two rules.

**A write is one transaction that begins with one lock.** Every write runs
`SELECT pg_advisory_xact_lock(452823510904)` first - the key is the word `inbox` read as a number - so the
writes of all instances run one after another and the sequence is in the order of the commits. The same lock
is what makes a question and its answer, written by two instances at the same moment, leave the question
`answered`: whichever runs second sees the other's row.

**A read of both kinds is one snapshot.** The rows and the comments after a cursor are two statements. They
run in one transaction that begins with `SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY`, so both
are read as of one instant. Read on two snapshots, a comment written between the two statements could be told
while a row written before it was not, and a reader that went on from the comment's sequence would never be
told that row.

## Write semantics

A value travels the same way in both packs, so they run the same statements: JSON as compact text cast to
`jsonb`, an instant as ISO-8601 text in UTC with milliseconds cast to `timestamptz`.

**The intake is idempotent.** A message is `INSERT ... ON CONFLICT (id) DO NOTHING`: a message whose id the
inbox holds changes nothing and moves no sequence. A question is settled before it is inserted - the store
looks for the earliest answer row that names it, and the row is written `answered` with that answer's
`answered_by` and time, `expired` when its expiry has passed, or `open` - and it is written with the
`assigned_to` that the comments which arrived before it ask for. After an answer is inserted the
store reads the earliest answer of its question and updates the question's row unless the row already says
the same; that update sets `answered`, `answered_by`, `answered_at` and removes `resume`. The intake returns
the rows it changed, and the dashboard wakes its feed when there are any.

**`pending` is a claim.** One `UPDATE` sets `pending`, `pending_by` and `pending_at` where the row is a
question, its state is `open` and `expires_at` is not before now. It returns the row, or nothing when the
question is not open any more: of two people who submit at once, one is told so and no second reply is sent.

**`reopen` and the sweep undo a claim.** `reopen` returns one pending question to `open` and clears
`pending_by` and `pending_at`. The sweep does the same for every question that has been pending since before
an instant, and then marks every open question whose expiry has passed `expired`, without its `resume`. The
two statements are one transaction.

**A comment is kept once, and the latest one that asks decides the assignment.** The store looks for a
comment with the message's id and, when it holds one, changes nothing and moves no sequence. Otherwise it
inserts the comment, whether its question is in the inbox or not. When the question is there, the store reads
the question's latest comment with a `refer_to` - by `created_at`, then `message_id`, then `id` - and sets the
question's `assigned_to` to the name it gives unless the row already says so, which moves the question's
sequence too. A question that arrives after its comments is written with the same assignment, so the outcome
does not depend on the order of arrival. A comment does not change a question's state, and an answered or an
expired question takes comments. The look-up and the insert run under the write's lock: without it, two
instances that take one comment at the same moment both find nothing, and the second insert fails on the
index.

**Nothing is deleted.** The dashboard never deletes a row. The inbox is a record, and a person who was away
wants to see what happened without them.

## Read semantics

**A page** is the messages that pass the filters, ordered by `sent_at` and then `id`, newest first, with a
limit. The filters are equalities on `state`, `type` and `assigned_to`, and one text search: the text in lower
case, anywhere in the lower-case `summary`, the message's `description`, `graph_id` or `correlation_id`, with
`%`, `_` and `\` matched as themselves. An older page continues below a `sent_at` and, when the cursor names
one, an `id`, so messages of one millisecond are told apart.

**The replay** is the rows with `seq` greater than a cursor in the order of `seq`, and the comments likewise,
each up to a limit, on one snapshot. The caller merges the two by `seq`, keeps the first `limit` of them and
continues from the last one it kept. A store returns up to a limit of each kind and not of both together,
which is why the merged run holds every change up to its last one.

**One message** is its row and, for a question, the earliest answer row that names it, its comments by
`created_at` and then `id`, and the notifications that name it by `sent_at` and then `id`, at most 1,000 of
each.

**The newest sequence** is the greater of the two tables' highest `seq`, and 0 for an empty inbox. A stream
without a cursor starts there. The health check reads it, so a store that cannot be read takes the
application out of service.

**The transcripts** are read from the two tables of the [Transcript Audit Schema](transcript-audit-schema.md),
which live in the same database: the conversations, newest first, by an optional correlation id and graph id,
and one conversation with its turns. The inbox store writes neither table.

## The operations a store answers

The dashboard reaches its store through one interface, `InboxStore` in the Python pack and the class of the
same name in the Node.js pack. This is what an implementation on another database answers:

| Operation | Does | Answers |
|:--|:--|:--|
| `open`, `close` | opens the store when the application starts, before the first record is taken, and closes it at shutdown | - |
| `intake(fields, now)` | writes an accepted question, answer or notification | the rows it changed: none for a message it holds; the row; and for an answer its question's row when that changed |
| `pending(question_id, who, now)` | claims an open question that is in time for the person who submitted | the row, or nothing when the question is not open |
| `reopen(question_id, now)` | returns a pending question to `open` | the row, or nothing when it is not pending |
| `sweep(now, pending_before)` | reopens the questions pending since before the instant, then expires the open ones past their expiry | the rows it changed |
| `comment(fields, now)` | writes a comment under its message's id - one written here, after it was published, or one read from the notify topic - and assigns its question to whoever the latest comment with a `refer_to` names | the comment as the store holds it; the question's row, or nothing while the question has not arrived; and the changes, none for a comment it holds |
| `get(id)` | reads one row | the row with its `resume`, or nothing: the dashboard needs the link to send a reply |
| `detail(id)` | reads one message with what belongs to it | the row, its answer, its comments and its notifications |
| `page(query)` | reads a page | the rows, newest first |
| `since(seq, limit)` | reads the changes after a cursor | the rows and the comments, each oldest change first, both as of one instant |
| `latest()` | reads the newest sequence | a whole number, 0 for an empty inbox |
| `counts()` | counts the rows by a question's state and another message's type | the counts, which the health check reports beside the store's name |
| `conversations(before, limit, correlation_id, graph_id)`, `conversation(id)` | read the transcript audit store | the conversation rows, newest first; one conversation with its turns, or nothing |

The shipped application selects its store by `inbox.store`: `postgres`, or `memory`, which carries the same
semantics in one process for development and the tests, is empty again after a restart and holds no
transcripts. No key loads a store by name. An installation that keeps its inbox on another database adds its
class to its copy of the extension and constructs it where the application chooses the store at boot.

## Retention, roles and TLS

**Retention and purge are the installation's.** Each pack ships `schema/purge.sql`, the three statements a
purge is, and `dev/inbox-purge.sh`, a sample a developer runs against the development container by hand.
Operations run the same statements on their own schedule and with their own interval:

```sql
-- the comments of a question that is about to go
DELETE FROM inbox_comment WHERE question_id IN (
  SELECT id FROM inbox WHERE type = 'question' AND state IN ('answered', 'expired')
    AND updated_at < now() - interval '30 days');

-- a message that waits for nobody and has not changed for the retention
DELETE FROM inbox WHERE (state IS NULL OR state IN ('answered', 'expired'))
  AND updated_at < now() - interval '30 days';

-- a comment whose question the inbox does not hold - it never arrived, or it went in an earlier purge - once the
-- inbox has held the comment for the retention
DELETE FROM inbox_comment c WHERE COALESCE(c.received_at, c.created_at) < now() - interval '30 days'
  AND NOT EXISTS (SELECT 1 FROM inbox q WHERE q.id = c.question_id AND q.type = 'question');
```

A question that is `open` or `pending` is never purged, and neither are its comments. A comment may name a
question that the inbox does not hold - one that never arrived, or one that an earlier purge removed - and the
third statement removes it once the inbox has held it for the retention. The transcript tables keep their own
retention.

**Roles.** The dashboard connects as a writer that may `SELECT`, `INSERT` and `UPDATE` the inbox, `SELECT` and
`INSERT` its comments, use the two sequences (`inbox_seq`, `inbox_comment_id_seq`), `SELECT` the version
(`inbox_schema`), which it reads when it starts, and `SELECT` the two transcript tables. It deletes nothing,
so the purge runs under a role of its own. People and an SQL browser connect as a reader with `SELECT` only. A
reader of `inbox` reads the resume link of every question that waits, so the role is given as a credential is.

**TLS** is on by default (`inbox.postgres.ssl`).

**What the inbox holds is personal data until proven otherwise.** A question, an answer and a comment are kept
as they were written, with the names of the people who answered and commented - a comment of another gateway
included. The store does not redact.

## Implementing the contract on another database

An installation that keeps its inbox elsewhere implements the operations above with these properties:

- the two tables, or their equivalent: one row for each message under the message's id with the columns
  above and the message's JSON unchanged, and one row for each comment under its message's id;
- the key semantics: a message whose id the store holds changes nothing, and so does a comment whose message
  id it holds; a question and its answer settle the same way in either order of arrival; of two answers the
  earlier one stands, by time and then id; a question is assigned to whoever its latest comment with a
  `refer_to` names, in every order in which the comments and the question arrive; `pending` succeeds for one
  caller only;
- the four state values, null for a message that is no question, and `resume` removed from a question's
  message when the wait is over;
- one change sequence for both kinds of change, **in the order in which the changes become visible** to a
  reader, and a read of both kinds after a cursor **as of one instant**. PostgreSQL gets the first from the
  advisory lock and the second from a repeatable-read transaction; a database that orders its commits itself
  needs neither;
- the list's order and its search: `sent_at` and then `id`, and the text search over the four fields in any
  letter case;
- the indexes that the reads use: the sequence of each table, a question's state with its time, a
  correlation id with its time, a question id, the time with the id, a comment's question with its time, and
  a comment's message id, once;
- the version, in `inbox_schema.version`: 2.

The pure half of the contract - the row a message is written as, how the states move step by step, the page
and the replay - is pinned by the packs' shared vector file, `inbox-dashboard-vectors.json`, 536 cases, byte
for byte the same in the two packs. Its state cases are the ones to run a new store against: each is a
sequence of writes - a message, a claim, a sweep, a comment - with the changes, the rows and the comments it
must leave.

## Configuration (the dashboard, both packs)

| Key | Default | For |
|:--|:--|:--|
| `inbox.store` | `memory` | `memory` or `postgres`. Any other value stops the application at start, by the key's name |
| `inbox.postgres.host`, `.port`, `.database`, `.username` | `127.0.0.1`, `5432`, `mercury`, `mercury` | the connection, each also read from `POSTGRES_HOST`, `POSTGRES_PORT`, `POSTGRES_DB` and `POSTGRES_USER` |
| `inbox.postgres.password` | none | a reference to `POSTGRES_PASSWORD`: the credential comes from the environment, never from a file |
| `inbox.postgres.ssl` | `true` | TLS to the database |
| `inbox.postgres.timeout.ms` | `5000` | how long a connection may take to open and a statement to answer |
| `inbox.sweep` | `15s` | how often the sweep runs |
| `inbox.pending.timeout` | `5m` | how long a question stays `pending` without its answer message before the sweep reopens it |
| `inbox.poll` | `1s` | how often an instance's feed reads the changes that another instance wrote |

The driver is an optional extra of each pack (`psycopg[binary,pool]` in Python, `pg` in Node.js). A store set
to `postgres` without its driver, and a database that does not answer when the application starts, stop the
application by name.

## What to know before a deployment

- **A store that does not answer sends messages to the dead-letter topic.** The intake answers 503 when the
  store cannot be written, the Kafka flow adapter retries a failure of any kind, and a record whose retries
  are used up goes to the binding's dead-letter topic, `inbox-dashboard-dlq`. Publishing those records to
  their topic again is safe at any time, since a message whose id the inbox holds changes nothing. This is the
  behaviour as built; whether the intake should wait for its store instead is not ruled.
- **A row is told as it stands when it is read.** A state that lasts less than a poll - `pending`, when the
  answer message follows at once - may never be seen by an instance that did not write it.
- **A comment may be in the inbox although its call said 503.** The dashboard publishes a comment and keeps
  it then. When the store fails after the broker took the comment, the call answers 503 and the comment is kept
  when it arrives from the topic ([Inbox Dashboard API](inbox-dashboard-api.md#comments-and-follow-up)).
- **Not run yet:** TLS to the database, and a database other than PostgreSQL. The dashboard ran beside both
  engines in the protocol's live drive of 2026-12-25 (`docs/test-reports/ask-person-protocol-live-drive.md`),
  on schema version 1. On version 2 each pack's dashboard ran beside the Java engine and its Simple inbox,
  the two gateways exchanging comments; the record is the build notes of the design record, section 24.

## See also

- [Inbox Dashboard API](inbox-dashboard-api.md) — the calls a page and an installation's own dashboard make, which read and write this store.
- [Ask a Person on a Topic](ask-a-person-protocol.md) — the protocol whose messages the inbox records.
- [Transcript Audit Schema](transcript-audit-schema.md) — the two tables beside the inbox, which a question joins by correlation id and graph id.
- [Minimalist Kafka](minimalist-kafka.md) — the flow adapter's bindings, retries and dead-letter topic, which the packs' extension follows.
- [ADR ledger](../arch-decisions/ADR.md#adr-0043) — ADR-0043, the decision this store belongs to.
- [RFC register](../arch-decisions/RFC.md) — RFC-0022, where the protocol was proposed, and its rulings.
