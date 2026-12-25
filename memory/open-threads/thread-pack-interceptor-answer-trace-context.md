- [x] **In both language packs, the answer of a function that answers for itself carried nothing of its
  execution - CLOSED 2026-12-25 at the stalled-thread gate (the maintainer: "Close, drop both").** Outcome: an
  interceptor's answer takes its execution's span, annotations and elapsed time, and the host writes the
  round-trip record (mercury-python #98, merge `df90f71`; mercury-nodejs #158, merge `1dbb20a`); the packs follow
  the Java reference for an answer's annotations (mercury-python #99, merge `c79d0a5`; mercury-nodejs #159, merge
  `5e67a06`); all MERGED 2026-12-05. Dropped on purpose, neither changed: a single-shot answer relayed by a pack's
  host keeps the sink's route name in its `to` field on the wire; and a pack's `PostOffice.request` returns the
  reply with its annotations, as the packs' guides say, where the Java inbox takes them off for the record.
  Lesson: a report of what the Java engine does is probed before a pack is adjusted to it - mine was wrong, and
  a test in each pack pins what the probe showed.
  - origin: 2026-12-05-004003
  → serves: vision-mercury-composable
  <!-- id: pack-interceptor-answer-trace-context | created: 2026-12-05 | last_used: 2026-12-25 | uses: 2 | tier: active | origin: 2026-12-05-004003 -->
