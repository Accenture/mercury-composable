- [x] **Hot deployment without a shared volume: graph sets held in Redis (RFC-0021) - CLOSED 2026-12-18, promoted
  to ADR-0042.** Outcome: the store mode built in both engines (#747 to #751, #753; mercury #465, #466), the
  released throttle key fixed ahead of it (#743, mercury #463), driven live on the Java engine, on a Redis
  Cluster and with both engines on one store (#752, #754), promoted with the recommendation - the folder for
  local development and tests, the store for production (#755, squash `cc854c071`; mercury #467). Lesson: the
  Java build and its drive came first, on the maintainer's order, and the Rust port then found no loose end.
  The decision's fact is [[deployment-store-commit-then-follow]]; the one ruling left is
  [[deployment-store-record-removed-by-hand]].
  - origin: 2026-12-17-235844
  → proposal: RFC-0021
  → serves: vision-mercury-composable
  <!-- id: hot-deploy-redis-store | created: 2026-12-17 | last_used: 2026-12-18 | uses: 14 | tier: archive-candidate | origin: 2026-12-17-235844 -->
