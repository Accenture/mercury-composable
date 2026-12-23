- [ ] **A PostgreSQL store for suspend and resume and for hot deployment, so that a field installation selects a
  store and writes no adapter of its own (a follow-up sprint, on the maintainer's word of 2026-12-23: "Suggest a
  follow up sprint to create a PostGreSQL store for suspend/resume and hot deployment so that a field installation
  can select from either of these, thus reducing the need to build custom store adapter in the field"; it answers
  RFC-0023's Q5; nothing is designed or built).** His first answer of the same day named the shape: a facade, so
  that suspend and resume and hot deployment can use another data store, with the mini-scheduler's data stores as
  the precedent of such a contract.
  - **What exists, read on 2026-12-23:** suspend and resume reach their store as a function by route name - the
    `task` of the suspend and of the resume node, `type=put` and `type=get`, the contract that the suspension guide
    publishes - as the scheduler reaches its state resolver. `extensions/minigraph-state-redis` is the only store
    that ships; the guide names PostgreSQL as one that "plugs in the same way" and ships none. Hot deployment
    reaches its store through a Java interface, `DeploymentStore`, that an extension installs for
    `graph.hot.store`, and `extensions/minigraph-deploy-redis` is the only one
    ([[deployment-store-commit-then-follow]]).
  - **What the sprint has to settle:** whether the two keep their two kinds of contract or get one; how an
    installation selects a store by configuration; a PostgreSQL store for each, in both engines - the deployment
    store needs an announcement to every instance and a conditional commit, which Redis gives by its channel and a
    script; whether each ships as an extension beside `reactive-postgres`. The Rust port's side was not read.
  - **Left:** the maintainer opens the sprint; a proposal in the register comes first. Relates
    [[transcript-single-store]], which ends the helper's Redis and no other.
  → serves: vision-mercury-composable
  <!-- id: engine-stores-postgres | created: 2026-12-23 | last_used: 2026-12-23 | uses: 1 | tier: working | origin: 2026-12-23-222654 -->
