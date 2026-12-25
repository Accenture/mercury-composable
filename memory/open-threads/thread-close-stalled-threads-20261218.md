- [ ] **Close stalled threads (due):** `docs-tracks-converging` (90 sessions),
  `pack-interceptor-answer-trace-context` (69 sessions), `llm-chat-attachments` (50 sessions),
  `java25-baseline` (48 sessions), `lab-poms-scanned-by-snyk` (48 sessions) - for each, close it, or
  re-affirm it (`DECAY.md` §6). The counts are those of the review of 2026-12-25, before its own log.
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
  - `java25-baseline` (added by the review of 2026-12-25) is the lift of the minimum Java to 25, planned on
    2026-11-20 and waiting for the maintainer's approval; no session has declared it since 2026-12-11, and
    nothing in the build has changed for it. Its text names ClassGraph 4.8.200 as the version that
    `platform-core` stays on; the pom holds 4.8.201 since #732, and its point holds: ClassGraph 6.x waits
    for Java 25. The two rules it links, on `ReentrantLock` and on checking an upgrade against the Java
    baseline, are in the archive and return when a session declares them.
  - `lab-poms-scanned-by-snyk` (added by the review of 2026-12-25) is the contradiction raised on
    2026-12-02: a lab outside the root reactor is scanned by Snyk after all. It waits for a ruling on two
    things - which scanners the sentence about the reactor is true of, and whether a retired lab module gets
    a placeholder pom. The two facts whose sentences conflict have both faded into the archive since, so
    the rewording waits there. Until the ruling a lab's poms take every dependency fix that the reactor's
    poms take.
  The review closes nothing itself: the maintainer closes each, with what is undelivered recorded as dropped
  on purpose, or re-affirms it with the reason it stays open.
  → serves: vision-mercury-composable
  <!-- id: close-stalled-threads-20261218 | created: 2026-12-18 | last_used: 2026-12-25 | uses: 5 | tier: working | origin: 2026-12-18-013346 -->
