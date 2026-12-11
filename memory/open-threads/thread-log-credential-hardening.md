- [x] **Credentials and personal data in the application log - the sprint of RFC-0019: CLOSED 2026-12-06, decided
  as ADR-0040.** Built in eight work packages in the two engines and the two language packs: here #713, #714 and
  #717 to #721, in the Rust port mercury #442, #443 and #446 to #450, in the packs mercury-python #100 and #101 and
  mercury-nodejs #160 and #161. Driven live with the released version of each runtime as the control
  (`docs/test-reports/log-content-live-drive.md`) and promoted by #723, squash `42e3f97a2`. The rule is
  [[log-masks-best-effort-declared]]; the narrative is the session logs from 2026-12-01-154609 to
  2026-12-06-171610 and the spec's built notes. Still open, in the packs' own threads: two rulings.
  **Lesson:** a clean run proves nothing until the same run has shown the value on the version that had it; the
  control also caught the drive's own receiver keeping empty bodies.
  - origin: 2026-12-01-023831
  → proposal: RFC-0019
  → serves: vision-mercury-composable
  <!-- id: log-credential-hardening | created: 2026-12-01 | last_used: 2026-12-06 | uses: 14 | tier: archive-candidate | origin: 2026-12-01-023831 -->
