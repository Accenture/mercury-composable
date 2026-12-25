- [x] **Attachments on a single `llm.chat` call: images and PDF pages by reference (RFC-0016) - CLOSED 2026-12-25
  at the stalled-thread gate (the maintainer: "Fold into RFC-0015"); its open work is carried by
  [[llm-chat-single-call-audit]].** Outcome: built in both language packs from one vector file of 48 cases
  (mercury-python #82, merge `c367951`; mercury-nodejs #145, merge `d8713c0`), with the entry and its resolution
  in the register (#668, #670) and the attachment's part of the schema page (#730, squash `53fc6f011`). RFC-0016
  stays open in the register, its defaults not ruled. Not dropped, moved: the measurement of a PDF cut beside a
  stream, and attachments in a live drive. Lesson: the audit keeps a reference with the file's SHA-256 and never
  the file, so an installation that must reconstruct an exchange keeps its files for the audit's retention.
  - origin: 2026-11-24-051753
  → proposal: RFC-0016
  → serves: vision-mercury-composable
  <!-- id: llm-chat-attachments | created: 2026-11-24 | last_used: 2026-12-25 | uses: 4 | tier: active | origin: 2026-11-24-051753 -->
