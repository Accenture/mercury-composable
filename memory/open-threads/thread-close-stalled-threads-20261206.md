- [ ] **Close stalled threads (due):** agent-loop-llm-run (48 sessions), ask-a-person-channel (41 sessions) — for
  each, close it, or re-affirm it (DECAY.md §6). Raised by the review of 2026-12-06; the counts include the
  review's own log, which is the one that took the second thread past the window of 40.
  - **agent-loop-llm-run:** its body records as delivered the build plan's steps 1 to 5 in both engines and
    both packs, the end-to-end drives and the trace lineage, RFC-0011 promoted to ADR-0033, the packs' 4.12.30
    with the loop contract and the bindings, and the agent graphs in both engines' Playground since 4.12.31. Its
    last "Next" lines point at work that has records of its own: the transcript audit store (ADR-0035), the
    essential tools (ADR-0036), and the promotion of an AI graph through the governance lifecycle, which
    [[bp-agent-orchestration]] carries. The review found nothing undelivered in it.
  - **ask-a-person-channel:** delivered and driven live - `person.ask`, the hold path of the two example graphs,
    the agent-question backend and its React UI, the record in the audit log, in both packs (RFC-0014, released
    with 4.12.31). Not delivered, each "on the maintainer's call" in the body: step 6, the chat, mail and topic
    examples; step 7, the promotion of RFC-0014 to an ADR; and three follow-ups - the reply page's own sign-in
    against an issuer, `llm.transcript.audit.instances`, and the loop carrying a decision into the turn's facts.
    Closing it records those as dropped, or as items of a thread of their own; re-affirming it keeps them here.
  The decision on each is the maintainer's.
  <!-- id: close-stalled-threads-20261206 | created: 2026-12-06 | last_used: 2026-12-06 | uses: 1 | tier: working | origin: 2026-12-06-051334 -->
