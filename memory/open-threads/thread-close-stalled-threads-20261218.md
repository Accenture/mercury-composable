- [ ] **Close stalled threads (due):** `docs-tracks-converging` (71 sessions),
  `pack-interceptor-answer-trace-context` (50 sessions), `bp-agent-orchestration` (43 sessions) - for each,
  close it, or re-affirm it (`DECAY.md` §6). The counts are those of the third review of 2026-12-18.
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
  - `bp-agent-orchestration` (added by the third review of 2026-12-18) is the Blueprint's one gap, kept in
    `continuity.md` under *Blueprint*: AI agent orchestration, Track 2. Its foundation is delivered and
    released by 4.12.31 on both engines and in the packs, and at the invariant walk of 2026-11-25 the gap was
    left open for growth - additional tools in future iterations. It was last declared on 2026-12-06, at the
    promotion of ask a person to ADR-0039, and no session since has built on it. To close it is an altitude
    decision: the Blueprint would hold no gap. To re-affirm it keeps the one long-horizon epic open.
  The review closes nothing itself: the maintainer closes each, with what is undelivered recorded as dropped
  on purpose, or re-affirms it with the reason it stays open.
  → serves: vision-mercury-composable
  <!-- id: close-stalled-threads-20261218 | created: 2026-12-18 | last_used: 2026-12-18 | uses: 3 | tier: working | origin: 2026-12-18-013346 -->
