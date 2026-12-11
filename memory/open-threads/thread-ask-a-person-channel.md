- [x] **Ask a person: an agent's question or approval carried to a person and the decision brought back (RFC-0014)
  - CLOSED 2026-12-06 by the maintainer at the stalled-thread gate: "these features have been delivered".**
  `person.ask`, the hold path of `order-assistant` and `plan-assistant` (#654, #657), the agent-question backend
  and its React UI, and the question record in the audit log, in both packs; driven live
  (`docs/test-reports/ask-a-person-live-drive.md`, `agent-question-ui-live-drive.md`) and released with 4.12.31.
  **Not delivered, and left with this thread:** step 6, the chat, mail and topic examples; the live drive of the
  reply page's own sign-in against an issuer (the sign-in is built); `llm.transcript.audit.instances`; the loop
  carrying a decision into the turn's facts. **RFC-0014 is promoted to ADR-0039** on the maintainer's word of the
  same day ("You can promote ask-a-person as ADR"; #722, squash `8d6ba83a0`, MERGED); the decision is
  [[ask-person-engine-waits-pack-delivers]], and the ADR declares these four as no part of it. **Lesson:** the
  main flow records and the channels only deliver, so the record holds what every channel delivered.
  - origin: 2026-11-19-023727; close 2026-12-06-052210
  → proposal: RFC-0014
  → serves: vision-mercury-composable
  <!-- id: ask-a-person-channel | created: 2026-11-19 | last_used: 2026-12-06 | uses: 9 | tier: archive-candidate | origin: 2026-11-19-023727 -->
