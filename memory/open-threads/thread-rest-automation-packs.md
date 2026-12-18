- [x] **REST automation in the language packs: `rest.yaml` as the router of a Python or Node application
  (RFC-0018) - CLOSED 2026-12-11 by the maintainer at the stalled-thread gate: "Close REST only".** The engines'
  REST automation grammar in both packs - mercury-python #83 (the three modules, a shared vector file of 126
  cases), #84 (upload) and #87, mercury-nodejs #146 and #148 (the extensions' routes as `rest.yaml` entries) -
  and documented: #679 here (squash `b86e9c378`), mercury-python #88 and mercury-nodejs #149. **Not delivered,
  and left with this thread:** the live drive through an engine's `async.http.request` with the trace lineage
  checked, and the promotion that was to follow it; RFC-0018 stays Open in the register. **Lesson:** a pack
  takes the engines' grammar and never a dialect, and refuses by name what it does not serve, so the grammar
  itself shows the scope.
  - origin: 2026-11-24-235243; close 2026-12-11-034349
  → proposal: RFC-0018
  → serves: vision-mercury-composable
  <!-- id: rest-automation-packs | created: 2026-11-24 | last_used: 2026-12-11 | uses: 5 | tier: archive-candidate | origin: 2026-11-24-235243 -->
