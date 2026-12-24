- [ ] **Close stalled threads (due):** `docs-tracks-converging` (80 sessions),
  `pack-interceptor-answer-trace-context` (59 sessions), `llm-chat-attachments` (41 sessions) - for each,
  close it, or re-affirm it (`DECAY.md` §6). The counts are those of the review of 2026-12-24; the third is
  counted with that review's own log, which took it past the window of 40.
  - `docs-tracks-converging` (in the gate since the review of 2026-12-18, then at 52 sessions) is the
    documentation todo of the invariant walk of 2026-11-25: the guides, the Vision's prose and the AI agent
    guides present a delivered application track and a design-phase AI SDLC track, where the two are
    converging and the certification practice runs in the field. Its scope was to be settled at a sprint's
    start, and no session has taken it up since.
  - `pack-interceptor-answer-trace-context` (added by the second review of 2026-12-18): its fixes are merged
    in both language packs (mercury-python #98 and #99, mercury-nodejs #158 and #159, 2026-12-05). It waits
    for a word on two things seen beside the work, neither changed: a single-shot answer relayed by a pack's
    host keeps the sink's route name in its `to` field on the wire; and a pack's `PostOffice.request` returns
    the reply with its annotations, where the Java inbox takes them off for the record. Its own text says
    that with neither taken up it is complete.
  - `llm-chat-attachments` (added by the review of 2026-12-24) is RFC-0016, attachments on a single
    `llm.chat` call. It is built in both language packs (mercury-python #82, mercury-nodejs #145) and has
    its part of the schema page (#730). At the gate of 2026-12-11 the maintainer re-affirmed it for what is
    left - the measurement of a PDF cut beside a stream and a live drive, with the entry's defaults open to
    the review - and no session has declared it since. Its audit part depends on
    `llm-chat-single-call-audit`, which was last declared on 2026-12-23 and is not stalled.
  - `bp-agent-orchestration` (added by the third review of 2026-12-18, then at 43 sessions) left the gate
    at the review of 2026-12-24, with nothing closed: it is no longer stalled. The maintainer opened the
    design sprint of 2026-12-22 on it and ordered the build of RFC-0022 on 2026-12-23, and the sessions of
    that work declare it.
  The review closes nothing itself: the maintainer closes each, with what is undelivered recorded as dropped
  on purpose, or re-affirms it with the reason it stays open.
  → serves: vision-mercury-composable
  <!-- id: close-stalled-threads-20261218 | created: 2026-12-18 | last_used: 2026-12-24 | uses: 4 | tier: working | origin: 2026-12-18-013346 -->
