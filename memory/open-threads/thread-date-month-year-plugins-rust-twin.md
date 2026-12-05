- [x] **The Rust engine gains `f:addMonths`, `f:monthsBetween`, `f:addYears` and `f:yearsBetween` - CLOSED
  2026-11-30.** The twin of #667 (squash `df358e62e`) shipped as mercury #420 (merge `e4393a5d`, its Increment 210)
  on the shared `date-plugin-vectors.json`, byte-identical in the two repositories. The last step here - the two
  sentences that still said the plugins were in the Java engine for now - landed as #696 (squash `eea66d39a`), after
  the memory review of 2026-11-30 found the thread delivered elsewhere and still open. Lesson: a twin's thread
  closes in the session that lands the twin, or its "for now" sentences outlive it.
  - origin: 2026-11-24-033752
  <!-- id: date-month-year-plugins-rust-twin | created: 2026-11-24 | last_used: 2026-11-30 | uses: 2 | tier: archive-candidate | origin: 2026-11-24-033752 -->
