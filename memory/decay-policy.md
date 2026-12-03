# Memory Policy — mercury-composable

> Tunable windows and triggers for the evolving-memory layer. All windows are in
> **sessions**, not days — they measure project activity, not wall-clock time, so a
> vacation doesn't fade your memory. Integers only: the agent *counts session
> files*, it never computes a score. The rules these feed live in `DECAY.md` /
> `REVIEW.md` at the repo root.

## Lifecycle windows (sessions)
- working_window:   3     # new facts stay "working" until re-referenced within this many sessions
- active_window:    8     # referenced within this many sessions → active
- archive_window:   20    # not referenced for more than this → archived
- thread_stale_window: 40  # an unchecked Open Thread (pinned — it never decays) not referenced for more
                             #    than this many sessions is STALLED: a signal for closure, decided by a
                             #    human — the review lists every stalled thread in one closure gate
                             #    (REVIEW.md step 8); the owner closes it or re-affirms it. Never auto-closed.
                             #    Default = the invariant re-check cadence (v4.40.0, added 2026-09-17 — the
                             #    feature grew out of this repo's own staleness report of 2026-09-16).

## Review triggers
- review_every:         10   # run a review this many sessions after the last one
- continuity_max_facts:  35  # ...or when continuity.md holds more than this many decaying facts/threads
                             #    (the PRIMARY lean signal — a count, immune to verbosity & session velocity)
                             #    (30 → 35 by Eric, 2026-08-21: this mature multi-module reactor sat
                             #    chronically at the old cap — recurring the moment threads closed, only
                             #    aging out over the 20-session window; see memory-health-fact-cap-2026-08-14)
- continuity_max_lines: 1200 # ...or this many lines (a coarse backstop; raised from 300 in v4.24.0 — a mature,
                             #    actively-developed layer legitimately sits ~450–600 lines even when healthy).
                             #    (Reviewed and deliberately KEPT at 1000 by Eric, 2026-09-01, after the
                             #    fresh-agent re-measure: healthy lean size is ~600, so the once-floated 600
                             #    cap would fire permanently; the sharp re-bloat guards are
                             #    continuity_max_facts + closed_narrative_max_lines.)
                             #    Meant to be raised for a legitimately large/complex repo — a 29-module
                             #    reactor with many dense, active Key Decisions can sit well above 600 with
                             #    nothing archivable. When lines exceed this but nothing has faded/superseded,
                             #    memory-lint says so (condense shipped decisions, or raise this) rather than
                             #    prescribing a review that can't help (v4.28.3).
                             #    (1000 → 1200 by the maintainer, 2026-12-02: "relax continuity's line limit to
                             #    1200 to support the current amount of work for framework improvement" -
                             #    continuity stood at the old limit with nothing faded past the window, so the
                             #    review of that day could only condense.)
- closed_narrative_max_lines: 150  # ...or when completed [x] threads carry more narrative than this while
                             #    waiting out archive_window. Close records are 3–6-line stubs; the full
                             #    story lives in the origin session log (v4.38.0 — measured here 2026-08-21:
                             #    64% of continuity was closed-thread narrative). Reviews condense (REVIEW.md);
                             #    matches the terse-close-record convention in memory/instructions.md.

## Invariant verification
- verify_invariants_every: 40  # sessions between human re-checks of core / invariants (raised from 20 in
                               # v4.24.0: anti-fatigue at burst velocity)

## Auto-core (default: off — core is human-set)
- enabled:          false
- core_min_uses:    12
- core_min_reviews: 5

## Never decays
- tier: core
- anything under "## Architectural Invariants"
- unchecked Open Threads ( - [ ] )

> Edit the integers to taste. Hand-setting a `tier:` in `continuity.md` always wins
> over these rules.
