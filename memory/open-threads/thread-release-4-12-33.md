- [ ] **Release v4.12.33 - PREPARED 2026-12-11 (UTC) on the local branch `release/4.12.33`, one commit
  `b6d86b204`, not pushed (the maintainer: "please prepare release v4.12.33 for the 4 mercury repos").** In
  lock-step with Rust 4.12.33 and with the two language packs, which move from 4.12.31; each is prepared on a
  local branch `release/4.12.33` of its own repository the same day, and each repository's thread of the same
  id has its record.
  - **What it carries (`v4.12.32..main`, #712 to #730):** credentials and personal data in the application log
    (ADR-0040, [[log-masks-best-effort-declared]]); the event loop that never waits for a route (ADR-0041,
    [[event-loop-never-waits-for-a-route]]) and the Kafka notification that answers on delivery
    ([[kafka-notification-answers-for-itself]]); the HTTP client's trace; ADR-0039; the transcript audit schema
    page on a single call. 22 entries, none added at the cut; one action among the upgrade notes, a user id and
    a password in an Event-over-HTTP target or a `server.url`.
  - **Verified:** the reactor at 4.12.33, 313 suites and 3,246 tests without a failure; the lab, the API
    playground and the PostgreSQL example outside it; the four documentation checks; the CHANGELOG by script; the
    Playground bundle equal to the Rust repository's; no open alert and no open pull request.
  - **Drafted outside the repository:** the pull request's description and the release notes, which are the
    CHANGELOG section with its heading.
  - **Waits for the maintainer's word, each step:** the push and the pull request; the merge; the tag and the
    GitHub release. After the release: `latest_release` in continuity, and the checkouts synced.
  → serves: vision-mercury-composable
  <!-- id: release-4-12-33 | created: 2026-12-11 | last_used: 2026-12-11 | uses: 1 | tier: working | origin: 2026-12-11-042647 -->
