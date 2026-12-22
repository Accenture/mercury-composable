- [ ] **The transcript in one store - the LLM helper keeps a conversation in PostgreSQL alone, and the Redis working
  store is retired (RFC-0023, drafted 2026-12-22 on the maintainer's word, "Draft both"; the design record is
  `draft-design-specs/transcript-single-store.md`, round 1; nothing is built; raised with RFC-0024 as
  #762, commit `3730345aa`, OPEN).** The second proposal of the design sprint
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
  - **Left:** the maintainer's review and his rulings on Q1 to Q5 (the rows or a working copy in a table; `jsonb`
    and the order of keys, with the prompt cache as the drive's evidence; a single call's rows during an outage;
    the connection's keys; a PostgreSQL state store for the engine as a proposal of its own); the merge of #762, which is
    his; the build in the order of the spec's section 12.
  → proposal: RFC-0023
  → serves: vision-mercury-composable
  <!-- id: transcript-single-store | created: 2026-12-22 | last_used: 2026-12-22 | uses: 1 | tier: working | origin: 2026-12-22-200822 -->
