- [x] **Bulk publishing through `simple.kafka.notification`, and flow control per route - CLOSED 2026-12-11 on
  the maintainer's word ("Yes, close it"): every piece of its work is merged.** Raised 2026-12-10 from a field
  report. Here #726 (`50aea4890`, ADR-0041, [[event-loop-never-waits-for-a-route]]), #727 (`e87189feb`,
  [[kafka-notification-answers-for-itself]]), #728 (`ae79fe83e`, the guides and the four rulings) and #729
  (`9dfc37523`, the HTTP client's answer); in the Rust port mercury #454 (`16ba5ff2`), #455 (`e19af8b3`) and
  #456 (`5a8c8a02`). Two observations stay on record in the closing log and are no work here: an APM agent on
  the HTTP client's threads, and what was read in the Rust engine and the two language packs.
  **Lesson:** a bound that makes a shared stage wait moves the backlog and bounds nothing; the acknowledgement
  paces a sender that waits for it.
  - origin: 2026-12-10-222859; close 2026-12-11-032444
  <!-- id: route-flow-control-and-bulk-publish | created: 2026-12-10 | last_used: 2026-12-11 | uses: 5 | tier: archive-candidate | origin: 2026-12-10-222859 -->
