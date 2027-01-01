- [ ] **The transcript in one store - the LLM helper keeps a conversation in PostgreSQL alone, and the Redis working
  store is retired (RFC-0023, drafted 2026-12-22 on the maintainer's word, "Draft both"; the design record is
  `draft-design-specs/transcript-single-store.md`, round 2; nothing is built; round 1 raised with RFC-0024 as
  #762, squash `680441ed9`, MERGED 2026-12-22; round 2 raised on 2026-12-23 as #763, squash
  `847702624`, MERGED the same day).** The second proposal of the design sprint
  of 2026-12-22, from the maintainer's note: Redis is an intermediate store that the transcript data store makes
  unnecessary, and one less component reduces the complexity of a deployment. The rows are the record: a turn
  reads the conversation's rows, rebuilds the message list, calls the model and writes the turn row, the
  conversation row and its totals in one transaction, with the turn row's primary key as the compare-and-set. One
  column is added, `resume_until`, for the time to live. On acceptance it supersedes ADR-0035 in its two stores and
  its asynchronous writer; the published schema and its rules are carried over.
  - **Read from the helper before it was proposed:** the working record's message list is exactly each turn's
    `request` followed by its `response`; the model, the turn count, the pending calls and the closed state are on
    the rows; the system prompt, the tools and the parameters are sent again with every turn. Only the time to
    live, the `retention` and the audited mark are the working store's alone.
  - **What it changes, stated in the entry:** a turn needs PostgreSQL where it needs Redis today and no longer
    survives a PostgreSQL outage; several replicas need PostgreSQL; Redis does not leave an installation by this,
    since the engine's suspended graphs and ADR-0042 use it. It retires the helper's Redis client that the rollout
    of 2026-12-18 brought to both topologies ([[redis-clients-regular-and-cluster]]), and the Redis half of
    RFC-0020 ([[llm-store-token-sign-in]]); a single call (RFC-0015, [[llm-chat-single-call-audit]]) writes its
    rows directly.
  - **Reviewed on 2026-12-23 (the maintainer; the spec's section 13):** the rows are the record. The order of
    `jsonb` is accepted, with the keys sorted: the review placed the sort where the request is built, since a
    row's order is the same on every read and the difference is between a message's first send and its later
    ones, and the drive measures the prompt cache with the sort and without it. A single call that is to be
    recorded is refused with 503 before the model is called, because a streamed call has delivered its text
    before a write can fail; a loss in the window after the call is logged. The connection's keys stay. A
    PostgreSQL store for the engine is a follow-up sprint: [[engine-stores-postgres]].
  - **Left:** the build in the order of the spec's section 12.
  - **Carried into the build from mercury-python #106 (closed on 2027-01-01 with that explanation, on the
    maintainer's word):** the helper reads `transcript_schema` when it starts and does not start on an earlier
    version than it writes, by name, as the Inbox dashboard does with `inbox_schema`; and the transcript
    schema's guide gains a *From version 1* section. The spec's section 3.6 has neither: it says that the
    column is applied before the new release starts. In both packs.
  → proposal: RFC-0023
  → serves: vision-mercury-composable
  <!-- id: transcript-single-store | created: 2026-12-22 | last_used: 2026-12-23 | uses: 2 | tier: working | origin: 2026-12-22-200822 -->
