- [ ] **Move the superseded ADRs to `docs/arch-decisions/ARCHIVE.md` — agent-memory v4.43.0's ledger step, not done
  in the upgrade (2026-12-17).** Since v4.43.0 an ADR ledger lists only the decisions in force: an entry that is
  superseded or deprecated has its `Status` updated and moves, whole, to a sibling `ARCHIVE.md`
  (`memory/PROTOCOL.md`, *Work from intent*; `.agent/schema.md`). The upgrade re-copied the protocol and stamped
  4.43.0, and left this ledger as it is.
  **Why it was left.** The ledger is packaged into the AI contract snapshot, and the snapshot's build fails on a
  relative link to a page it does not carry (`conv-proposals-not-in-adr-ledger`). After a move the ledger's
  `Supersedes:` links, and its header, point into the archive. So the step needs one of two things, and both are
  changes to this repository's own files, which the tool's upgrade does not make: the archive added to the
  snapshot's three enumerations (the `ai-contract-provider` pom include set, `skill/files.list`,
  `SkillSnapshotTest`'s fixed extras), or a ledger that names the archive without linking to it.
  **What moves when it is done:** ADR-0030, ADR-0025 and ADR-0024, the three entries marked `Superseded`.
  ADR-0027, ADR-0011 and ADR-0010 stay: each is `Accepted`, and a later ADR only amends or extends it. A
  same-file link that then crosses the two files is repaired in both directions.
  **What changes with it:** the ledger's header sentence ("with its text left in place"), and the clause of
  `conv-proposals-not-in-adr-ledger` that says superseded handling "stays in `ADR.md`, marked in place". That
  clause and the re-copied protocol disagree until this thread is closed; neither was edited to match the other.
  → serves: vision-mercury-composable
  <!-- id: adr-ledger-archive-move | created: 2026-12-17 | last_used: 2026-12-17 | uses: 1 | tier: working | origin: 2026-12-17-184008 -->
