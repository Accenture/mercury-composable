- [ ] **For a ruling: what a record removed in the deployment store by hand leaves behind (found 2026-12-18 in
  the live drive of both engines on one store; follow-up 4 of `docs/test-reports/hot-deploy-store-live-drive.md`).**
  With the record of a set removed from `graphset:{<namespace>}:records` by hand, a sync removes the set from
  every instance and changes nothing in the store: the set's package and its ownership entries stay. Another
  set that holds one of those graph ids is then refused with 409, by both engines, with the name of a set the
  store has no record of. Deploying the removed set again and undeploying it clears all three. The two scripts
  always change the three hashes together, so the state comes from an edit by hand and not from a deployment.
  ADR-0042 declares it as no part of the decision.
  - **Two ways, neither begun:** the guide declares it - the store is changed through the deployment entries
    alone, and the cure is a deploy and an undeploy of that set - which is what I would do, on the posture of
    [[clean-knowledge-design-over-engine-coverage]]; or the sync entry also clears a package and ownership
    entries that have no record, in both engines.
  → serves: vision-mercury-composable
  <!-- id: deployment-store-record-removed-by-hand | created: 2026-12-18 | last_used: 2026-12-18 | uses: 1 | tier: working | origin: 2026-12-18-181349 -->
