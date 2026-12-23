# The transcript in one store - the LLM helper keeps a conversation in PostgreSQL alone, and the Redis working store is retired - design spec

**Status:** ROUND 2 - round 1 was written on 2026-12-22 (Claude Code for the maintainer) from the maintainer's design
note of that day and the scope he agreed for the sprint. Round 2, 2026-12-23, records his review of round 1 (section
13). Nothing is built. Raised as RFC-0023 in [`docs/arch-decisions/RFC.md`](../docs/arch-decisions/RFC.md).
**Serves:** `bp-agent-orchestration` → `vision-mercury-composable` (Track 2, the graph as AI SDLC).
**Supersedes on acceptance:** [ADR-0035](../docs/arch-decisions/ADR.md#adr-0035) (RFC-0012; its design record is
[`transcript-audit-store.md`](./transcript-audit-store.md)) in its two stores and its asynchronous writer. Its
published schema, its write semantics for a row, its retention rule and the engine's two identity headers stand and
are carried into the new decision. It changes one clause of ADR-0033: where the helper keeps a conversation.
**Touches:** RFC-0015 (a single call, built in both packs), whose record no longer has a working store to pass
through; RFC-0020 (the stores' sign-in), whose Redis half ends for the helper.
**Beside:** RFC-0022, the ask-a-person protocol, whose Inbox dashboard reads the same tables. Neither waits for the
other.
**Repo scope:** the language packs (Python first, Node.js in lockstep) - the LLM helper. Here: the schema page, the
guides that name the working store. The engines change nothing.

---

## 1. Why

The maintainer's note (2026-12-22): the helper "will record the transcript in the transcript data store. The current
design uses Redis as an intermediate store - we can eliminate this since we use PostgreSQL as the transcript data
store. One less infrastructure component reduces complexity of deployment."

An installation that runs an agent loop on several replicas of the helper runs two stores for it today: Redis for the
conversation while it is open, and PostgreSQL for the audit. The second is the one people and the Inbox dashboard read.
The first exists because the audit was added beside a working store that was already there (ADR-0033, then
ADR-0035). This paper asks what the working store does that the audit tables cannot, and finds one thing: a time to
live.

## 2. What the working store does today

Read from the Python helper (`extensions/llm-helper/llm_helper.py`); the Node.js twin is built from the same vectors.

- **It holds the conversation between turns.** The record (version 2) holds the model, the turn count, the pending
  call ids, whether the run is closed, the first turn's system prompt and tools, the facts of every turn, and the full
  message list. On turn N the helper loads it, sends `[*record.messages, the tool results]` to the model, appends the
  assistant's blocks as returned, and saves it.
- **It decides a race.** The save is a compare-and-set on the turn count - a Lua script in Redis. The loser is told
  409, `moved on before turn N was saved - a duplicated turn`.
- **It expires.** Every save resets the key's time to live to the turn's `ttl` (7 days unless the request says
  otherwise). A run that the model ended gets the `retention` (0: the key is deleted). An abandoned run disappears by
  itself, and its next turn is told 404, `not found - it ended or expired`.
- **It is shared by replicas,** so a resume may be served by another instance or by the other pack.
- **It is on the turn's path.** A store that cannot be reached is 503, `transcript store unreachable`.

The audit beside it is off that path. After the save, `llm.chat` sends a local event to `transcript.audit`, a private
function with one instance, which reads the record and writes the rows that the audit store lacks. A closing turn
sends a check behind its write; a closed record waits for the check under a grace period and is released after it; an
`audited` mark beside the record says how far the audit got; a sweep, one replica per interval, sends the check again
for every record whose audit lags.

**What the rows hold already.** A turn's `request` is the messages that the turn added - the prompt on the first
turn, the one message of tool results afterwards - and its `response` is the assistant's blocks as returned. The
record's message list is exactly each turn's `request` followed by its `response`, in turn order. The model is on the
conversation row, the turn count is its `turns`, the pending calls are the last row's `calls`, and a closed run is a
`status` other than `open`. The system prompt, the tools, a structured-output schema and the model's parameters are
in neither store on a later turn: the loop sends them again with every turn. **What only the working store holds:**
the time to live, the `retention`, and the `audited` mark.

## 3. The design

### 3.1 The rows are the record

There is one store. A conversation is its row in `transcript` and its rows in `transcript_turn`, and the helper keeps
no second copy. The published schema is the store's schema, with one column added (3.6).

### 3.2 A turn

1. **Read.** For turn N greater than 1, the helper reads the conversation row and its turn rows in order, and
   rebuilds the message list from them. The checks are today's, with today's answers: no row is 404; a `status` other
   than `open` is 409, `has ended - start a new one`; a turn count other than N - 1 is 409, `holds turn X, not Y`; a
   model other than the pinned one is 400; a conversation past its time to live is 404 (3.3).
2. **Call the model,** with the message list in the form of section 3.9.
3. **Write, in one transaction.** The turn row is inserted, the conversation row is inserted or updated, and its
   totals are recomputed from the turn rows - the three statements the audit runs today. The turn row's primary key
   `(conversation, turn)` is the compare-and-set: an insert that finds the row lost the race, the transaction is
   rolled back and the turn is told 409, as today.
4. **Answer.**

A turn is accepted when its row is committed. There is no event, no function behind it, no check and no sweep, because
there is no second store to bring into line. A database that cannot be reached is 503, as a Redis that cannot be
reached is today.

### 3.3 The time to live

A conversation that waits for a person is open for days, and an abandoned one must stop being resumable. The
conversation row gains `resume_until`: the time of the last accepted turn plus that turn's `ttl`. A turn that
arrives after it is told 404, `not found - it ended or expired`, as today. The installation's purge marks such a row
`expired`, by the column and no longer by a fixed interval.

The `retention` of a request has nothing left to release. It is accepted and ignored. A closed conversation is told
409 for as long as its row exists, where a deleted working record gave 404; the engines' loop never sends a turn to
a closed conversation.

### 3.4 A single call

A call without tools is recorded as a conversation of one turn when `llm.transcript.audit.single` is on (RFC-0015).
Today it is saved to the working store by a background task and brought to the audit by a check. With one store the
helper writes its two rows directly. What is lost is the repair: today a sweep writes the rows that an outage
deferred, and without a working store nothing holds them.

Ruled on 2026-12-23 (R3): the transcript database is an audit trail, so a call that is to be recorded is refused
when the database is not available. The refusal has one possible place. A streamed call has delivered its text by
the time the model ends, so a write that fails afterwards cannot take the answer back.

- **Before the model is called,** a recorded single call asks the store whether it can be reached - one statement on
  a pooled connection - and is refused with 503, `transcript store unreachable`, before a token is spent.
- **After the model answered,** the two rows are written without making the reply wait, as today. If the database
  went away while the model answered, the answer is delivered and the loss is logged by type, with the correlation
  id. That window is declared (section 11).
- **A call that is not recorded** - the switch is off, or the store is `memory` - asks nothing and is never refused.

### 3.5 Development and tests

`llm.transcript.store` is `memory` or `postgres`. The memory store keeps the same rows in the process, for a single
instance, for tests and for a developer without a database, as it does today. A value of `redis` stops the
application at start, by name, with the reason.

### 3.6 The schema, version 2

```sql
ALTER TABLE transcript ADD COLUMN IF NOT EXISTS resume_until TIMESTAMPTZ;  -- null: closed, or written before version 2
INSERT INTO transcript_schema (version) VALUES (2) ON CONFLICT DO NOTHING;

-- schema/purge.sql, its second statement
UPDATE transcript SET status = 'expired' WHERE status = 'open' AND resume_until < now();
```

Every other column, index and meaning of the [Transcript Audit Schema](../docs/guides/transcript-audit-schema.md)
page stays. A reader written for version 1 reads version 2. The contract for another database gains one sentence: the
store accepts a turn row only if none exists for that conversation and turn, and says which happened.

### 3.7 Configuration

| Key | Change |
| --- | --- |
| `llm.transcript.store` | `memory` or `postgres`; `redis` is refused at start |
| `llm.transcript.ttl` | stays: the default time to live of a turn that names none |
| `llm.transcript.audit.postgres.*` | stays: the connection, now the store's; not renamed (R4) |
| `llm.transcript.audit.retention`, `llm.transcript.audit.single` | stay |
| `llm.transcript.audit` | no longer selects anything: the store is the audit. `postgres` and unset are accepted |
| `llm.transcript.redis.*`, `llm.transcript.retention`, `llm.transcript.audit.grace`, `llm.transcript.audit.sweep.ms` | retired; a retired key that is set is named in a warning at start |

A new key sets the pool's size. The pool holds four connections today, which is enough for a writer behind one
function and may not be for fifty instances of `llm.chat` that read and write on every turn. The build measures it
and sets the default.

### 3.8 Health

One health function for the store, `llm.transcript.health`, which asks the database. `llm.audit.health` answers the
same for one release and is then removed.

### 3.9 The request's bytes

The provider's prompt cache reads a prefix only when it is the same bytes as before, and the provider's
documentation names a reordered key of an object among the changes that end a prefix. With the rows as the record, a
message is sent once as the helper built it and from the next turn on as its row returns it. `jsonb` returns an
object's keys in an order of its own - by length, then by bytes - so a tool result that was built as `type`,
`tool_use_id`, `content` comes back as `type`, `content`, `tool_use_id`.

Ruled on 2026-12-23 (R2): the order of the database is accepted, with an enhancement that the maintainer asked to
have reviewed - the keys sorted in ascending order when a row is read. The review found where it has an effect.
Sorting when a row is read changes nothing that the row does not give already, because a row returns the same order
on every read. The difference is between a message's first send and its later ones. So the helper sorts when it
**builds the request**: every object of the message list has its keys in ascending order, the messages read from
rows and the turn's new message alike.

- What is sent then depends on neither the database, nor the store, nor the pack that serves the turn, and the
  vector file states one expected message list.
- The system prompt, the tools and the parameters are not stored. They are sent as the caller gave them, as today.
- The rows are written as today. Only what is sent is sorted.
- **Not established:** whether the provider's cache counts a reordered key of a typed block as a change. The live
  drive measures `cache_read_input_tokens` on a later turn with the sort and without it, which is the evidence the
  ruling asks for.
- **Keys that read as integers.** The JavaScript runtime orders such keys of an object by number, whatever order is
  asked for. The vector file holds the case, and the build settles one order that both packs give.

## 4. What goes away

- The Redis store: the client, the two Lua scripts, the cluster and topology handling added on 2026-12-18, the
  `READONLY` handling, and RFC-0020's token sign-in for Redis. About 350 lines in the Python helper.
- The asynchronous path: `transcript.audit`, its two events, the closing check, the grace period, the `audited` mark,
  the sweep and its lock, and five of the working store's eight methods. About 200 lines.
- The open question of how many instances the audit function may run (the round 4 notes of ADR-0039's design record).
- The `redis` extra of each pack and its test double, since nothing else in a pack uses Redis.
- From an installation: a Redis for the helper.

## 5. What it changes for an installation

- **The store on a turn's path is PostgreSQL.** Today a turn needs Redis and survives a PostgreSQL outage, which
  costs a logged failure and a sweep interval. After this, a turn needs PostgreSQL. There is one store to keep
  available where there were two, and no store whose outage a turn survives.
- **Several replicas need PostgreSQL** where they need Redis today. A single instance may still run on memory.
- **The audit of a loop is no longer a switch.** With `postgres` every turn is a row, because the row is the
  conversation. With `memory` there is no audit. Today the two are set apart.
- **A turn's cost:** one read of the conversation's rows and one transaction, on the installation's own database,
  beside a model call that takes seconds. The live drive measures it on both packs.
- **Redis does not leave the installation by this proposal.** The engine's suspended graphs are kept in its state
  store, Redis as shipped, and ADR-0042 recommends Redis for hot deployment in production. What ends is the helper's
  use of it. A follow-up sprint builds a PostgreSQL store for suspend and resume and one for hot deployment, so that
  a field installation selects either and writes no store adapter of its own (R5).

## 6. The way over

- **An installation that runs the audit store** has every accepted turn as a row already, so an open conversation is
  continued from the rows after the upgrade. Its `resume_until` is null, and the helper then applies
  `llm.transcript.ttl` to the row's `updated_at`.
- **An installation that ran Redis without the audit store** has no rows. Its open conversations are told 404 after
  the upgrade. It upgrades when none is open, or turns the audit store on first and lets the sweep bring it up to
  date.
- **No mixed fleet.** A replica of the earlier release writes the record first and its row a moment later, so a
  replica of this release could read a conversation one turn short. All replicas of a helper are replaced together.
- The schema change is one added column and is applied before the new release starts.

## 7. What stands of ADR-0035

Stands: PostgreSQL as the reference with a published schema that an installation implements on another database;
the two tables and their meanings; idempotent row writes and totals recomputed from the turn rows; `expires_at`,
with retention and purge the installation's; the roles and TLS; no redaction; the engine contributing identity only,
through `x-graph-id` and `x-node`. Superseded: the working record as the carrier; the function with one instance;
the two events and the check; the release of a record after its check; the sweep.

## 8. Defaults set without a ruling

- The column's name, `resume_until`, and a null read as `updated_at` plus `llm.transcript.ttl`.
- `retention` accepted and ignored.
- `llm.transcript.audit` accepted and without effect.
- Round 2: a recorded single call's check before the model call is one statement on a pooled connection, and its
  refusal has the loop's text.
- Round 2: the sort covers the message list, and not the system prompt, the tools or the parameters.
- `llm.audit.health` kept for one release.
- No mixed fleet during an upgrade.

## 9. The questions of round 1, and their answers

Answered by the maintainer on 2026-12-23. The rulings are R1 to R5 of section 13.

- **Q1 - The rows as the record, or a working copy in a table.** Proposed: the rows. The alternative keeps today's
  record as one row of text in a table of its own, written in the same transaction as the turn row and deleted when
  the run ends. It changes less of the helper and holds the content twice while a run is open. **Ruled (R1): the
  rows.**
- **Q2 - `jsonb` and the order of keys.** The helper stores the assistant's blocks "exactly so" and sends them back
  as stored. The rows are `jsonb`, which keeps the values and not the order of an object's keys. The order it gives
  is the same on every read, so every later turn sends the same history. Proposed: accept it, and have the live
  drive show that the provider's prompt cache still reads on a later turn - the row's own
  `cache_read_input_tokens` is the evidence. If it does not, Q1's alternative is the fix. **Ruled (R2): accepted,
  with the sort of section 3.9.**
- **Q3 - A single call's rows during an outage.** Proposed in 3.4: written off the reply's path, and lost when the
  database is down. The alternative makes the reply wait for the write and fail with it, as a loop's turn does.
  RFC-0015 left the same question open. **Ruled (R3): refused before the model is called (3.4).**
- **Q4 - The connection's keys.** Proposed: `llm.transcript.audit.postgres.*` stays, so that an installation changes
  one value. The alternative renames it to `llm.transcript.postgres.*` and reads the old names for one release.
  **Ruled (R4): the keys stay.**
- **Q5 - The engine's state store.** This proposal ends the helper's Redis and no other. Whether the engine's
  suspended graphs should have a PostgreSQL store, so that an installation without hot deployment runs no Redis at
  all, is a proposal of its own. Is it wanted? **Ruled (R5): a follow-up sprint.**

## 10. Alternatives considered

- **A - Two stores, as ADR-0035 has them.** It works and stays until this is driven. It is the component that the
  maintainer's note removes.
- **B - A working copy in a PostgreSQL table.** Q1.
- **C - The row written behind the turn, as today, with the state in the process.** A conversation would then live
  in one instance, which ADR-0033 ruled out: a resume is served by any replica.
- **D - Redis alone, with the audit read from it.** It has no index for people, no retention policy and no schema to
  publish, which is why ADR-0035 exists.

## 11. Declared limits

- A turn fails when the database cannot be reached, and the model's answer to that turn is lost. The same holds for
  Redis today.
- A single call that the model answered while the database went away is delivered and not recorded; the log says so
  (3.4).
- The order of an object's keys in a stored block is the database's, and what is sent is sorted (3.9). A reader of
  the rows does not find the order in which the model wrote a block.
- A closed conversation answers 409 where a deleted record answered 404.
- An upgrade of a helper that ran without the audit store ends its open conversations.

## 12. Build plan

1. **The vectors.** The loop's shared vector file gains the cases of a conversation rebuilt from rows: the message
   list with its keys sorted, an object whose keys read as integers, the pending calls, the five refusals, the lost
   race, the time to live. The audit's vector file keeps its cases for a single call and gains the refusal before
   the model is called.
2. **The Python helper:** the store interface reduced to load, accept a turn and ping; the PostgreSQL and memory
   stores; the turn's path; the single call; the configuration with its refusals and warnings; the Redis store and
   the asynchronous path removed, with their tests.
3. **The Node.js twin,** from the same vectors.
4. **The schema page and the guides** here; the packs' READMEs and their schema and purge files.
5. **The live drive,** controls first, with the released helper as the control: a loop of several turns on each pack,
   a resume served by the other pack, a wait across a restart, two replicas that race for one turn, a stopped
   database, a single call refused while the database is stopped, an expired conversation, the prompt cache on a
   later turn with the sort and without it, an upgrade with a conversation open, and the pool under load. The
   promotion of RFC-0023 follows the drive.

## 13. The review of 2026-12-23

The maintainer's answers to the five questions of round 1. R3 could be read two ways and was settled the same day,
after the review was read back to him.

- **R1 (Q1).** The rows are the record.
- **R2 (Q2).** The order of `jsonb` is accepted, with a minor enhancement to review: the keys sorted in ascending
  order when a row is read, "to see if it helps". The review placed the sort where the request is built (3.9), and
  the drive measures it.
- **R3 (Q3).** Acceptable, "because transcript database is an audit trail. The system can reject a llm.chat request
  when the database is not available." A recorded single call is refused before the model is called, and a loss in
  the window after it is logged (3.4).
- **R4 (Q4).** The connection's keys stay as they are.
- **R5 (Q5).** A follow-up sprint creates a PostgreSQL store for suspend and resume and for hot deployment, "so that
  a field installation can select from either of these, thus reducing the need to build custom store adapter in the
  field". His first answer named the shape: a facade, so that suspend and resume and hot deployment can use another
  data store, with the mini-scheduler's data stores as the precedent of such a contract. It is no part of this
  proposal.
