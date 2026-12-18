- [x] **Move the superseded ADRs to `docs/arch-decisions/ARCHIVE.md` — done 2026-12-17, on the maintainer's word
  (PR #742).** ADR-0030, ADR-0025 and ADR-0024 moved, whole; the links between the two files are repaired in both
  directions; the ledger lists 38 decisions in force (ADR-0027, ADR-0011 and ADR-0010 stay: accepted, and only
  amended or extended). The archive is carried in the AI contract snapshot — the pom include set,
  `skill/files.list`, `SkillSnapshotTest`'s fixed extras — and is in the site navigation and `llms.txt`.
  `conv-proposals-not-in-adr-ledger` now says a superseded entry moves to the archive, so it agrees with the
  protocol again. Lesson: the agent-memory upgrade could not do this step, because a page the packaged ledger
  links to is a Java change; `SkillSnapshotTest` was run both ways and fails on the link without the three entries.
  → serves: vision-mercury-composable
  raised in 2026-12-17-184008; closed in 2026-12-17-190617
  <!-- id: adr-ledger-archive-move | created: 2026-12-17 | last_used: 2026-12-17 | uses: 2 | tier: archive-candidate | origin: 2026-12-17-184008 -->
