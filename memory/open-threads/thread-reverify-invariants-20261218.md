- [ ] **Re-verify invariants (due):** confirm `stack-language-java21`, `stack-build-maven`,
  `stack-integration-spring-boot4`, `stack-messaging-kafka`, `stack-ci-gha`, `functions-decoupled-routes`,
  `typed-io-map-or-pojo`, `virtual-threads-rpc`, `clean-knowledge-design-over-engine-coverage`,
  `trace-thread-keyed-mono-gotcha`, `kafka-mesh-opt-in`, `event-script-over-code`,
  `event-api-local-routes-only`, `conv-add-capability`, `conv-serialization-gotchas`,
  `conv-declare-consulted-references`, `conv-proposals-not-in-adr-ledger`,
  `conv-compartment-downstream-secrets`, `eric-release-rhythm`, `eric-code-changes-via-pr` and the Vision
  (`vision-mercury-composable`) still hold, or supersede any that don't (`DECAY.md` §9). Raised by the review
  of 2026-12-18: 52 sessions since the walk of 2026-11-25 (`2026-11-25-054937.md`), against a cadence of 40.
  - **What moved since that walk, for the walk to look at:** `virtual-threads-rpc` gained the unbounded mailbox
    of ADR-0041 (2026-12-10); `trace-thread-keyed-mono-gotcha` its third and fourth instance and the HTTP
    client's observer scope (2026-12-04 to 2026-12-11); `conv-proposals-not-in-adr-ledger` the move of a
    superseded entry to `ARCHIVE.md` (2026-12-17); the Vision's Track 2 line the promotion of ask a person,
    ADR-0039 (2026-12-06), and then of the ask-a-person protocol, ADR-0043, which supersedes ADR-0039
    (2026-12-25, added here by the review of that day). The Java 25 lift is still planned and not approved
    ([[java25-baseline]]).
  - The review prompts and never invalidates: the maintainer confirms each or supersedes it.
  → serves: vision-mercury-composable
  <!-- id: reverify-invariants-20261218 | created: 2026-12-18 | last_used: 2026-12-25 | uses: 2 | tier: working | origin: 2026-12-18-013346 -->
