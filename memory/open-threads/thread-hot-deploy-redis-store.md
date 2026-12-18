- [ ] **Hot deployment without a shared volume - graph sets held in Redis and announced over Redis pub/sub, each
  pod's folder ephemeral (RFC-0021, on `main` since #744, MERGED 2026-12-18, squash `1a1a1f57c`; raised
  2026-12-17 on the maintainer's word, "Raise RFC-0021").** A second mode of hot
  deployment beside ADR-0038's folder mode, for an installation whose pods share the hot folder through a network
  file system today. The design record is section 9 (round 6) of
  `draft-design-specs/hot-deploy-undeploy-graph-sets.md`; accepted, it amends ADR-0038 and does not supersede it.
  - **Ruled by the maintainer in the sitting (R1 to R12 of the spec's 9.13, each quoted there):** the sets in a Redis
    hash that does not expire, announced by pub/sub, downloaded by a pod that starts; nothing checked during graph
    execution; the event names its operation - `add`, `update`, `delete`, `sync` - and a missing entry is never a
    deletion; an undeploy removes the entry; one switch, `graph.hot.deploy`, for deploy and undeploy; with Redis
    unavailable a call is refused with the reason, the pods serve what they have, the subscriber retries with a
    backoff and a reconcile follows the recovery; a pod that starts while Redis is down serves the bundled graphs;
    `graph.deployment.health`, asynchronous and recommended as optional; 503 for an unknown graph id on a pod that
    has never synced; a sync entry for the administrator, whose `sync` removes what the store does not hold;
    migration through an updated `deploy-graph-set.mjs`; configuration names hierarchical, so no key is both a
    value and a parent.
  - **Found on that last ruling (the spec's 9.8), a defect of the released engine, 4.12.31 to 4.12.33:**
    `graph.hot.deploy.throttle` set in a configuration file beside `graph.hot.deploy=true` replaces the switch's
    value with a map, and hot deploy is off with no line that says why. Run through `AppConfigReader`, the switch
    alone as the control; a system property is not affected. The existing code checked three ways - the 193
    keys the main sources read, the 154 shipped configuration files, the documented keys - holds this pair
    alone. The
    entry's own first name for the mode, `graph.hot.deploy.store`, had the same effect and is now
    `graph.hot.store`. The Rust engine carries the same two keys and a reader that follows the Java
    one - read, not run. Beside it, and for a change of its own: the Kafka and Schema Registry client templates
    pass through the same reader, and a template that sets both names of a pair such as `bearer.auth.scope` and
    `bearer.auth.scope.claim.name` hands on the longer one alone; no shipped file does.
  - **Two recommendations of the review were not taken, and the design follows the rulings:** a record kept as
    deleted after an undeploy (he chose to remove the entry), and a `sync` that reports and removes nothing (he
    ruled that it removes). What follows from them is declared in the spec's 9.11: a pod that missed a `delete`
    keeps the set until a `sync` or its restart, and a `sync` against an empty store removes every hot-deployed set.
  - **The thirteen questions of 9.13 are answered as proposed (the maintainer, 2026-12-17: "Q1 to Q13 - accepted
    your recommendation"):** the store mode an elective extension selected by `graph.hot.store=redis`, the folder
    mode the default; a pod's own reconcile loads and never removes, so `delete` and `sync` are the two removals;
    two hashes, a change committed with its event in one script, the store's record deciding `add`, `update` or
    unchanged, an event confirmed against the store; a store hook at `@BeforeApplication`, the first sync tried
    before the HTTP server opens; keys and channel scoped by `application.name`, `graph.hot.namespace` to
    override; healthy only when subscribed and reconciled, a differing pod reported; the list entry 503 when the
    store cannot be reached; the window after a deploy declared; the one switch in the folder mode too, with a
    WARN for `graph.hot.undeploy` and an upgrade note; the names as written; ownership across pods closed in the
    commit script with a 409; the Rust twin in the same sprint; and the released throttle key renamed
    `graph.hot.throttle`, with an ERROR at start-up for a switch that reads as a map, fixed ahead of the build
    as a change of its own, in both engines.
  - **Done ahead of the build:** the fix of the released throttle key in the Java engine, on his word ("Fix it
    now"): #743, squash `8f600152b`, MERGED 2026-12-18. Its Rust twin, on his word ("the parameter name fix
    also applies to the Rust twin"): mercury #463, merge `c61cffa2`, MERGED 2026-12-18. The register entry and
    the spec say so since #745 (squash `023439261`).
  - **The build begun 2026-12-18, on his word ("begin implementation of RFC-0021"):** the store seam in the
    Java engine, the first part of WP1 - `DeploymentStore`, deploy, undeploy, list, reconcile, `sync` and the
    event handler over it, the 503 before a first read, ten tests over a store double - #747, squash
    `69b5a8960`, MERGED 2026-12-18.
    WP1 is built in two parts: the one switch and the `graph.hot.store` key follow with their documentation,
    help page and bundle. A set is loaded from the store through the folder mode's reconcile.
  - **The second part of WP1, on his word ("Build it"), 2026-12-18:** `graph.hot.deploy` is the one switch for
    the deploy, the undeploy and the list function; `graph.hot.undeploy` is retired with a WARN that says what
    the run does; the engine reads `graph.hot.store` (`folder` or `redis`) and turns hot deployment off, with
    the module named, for `redis` without an installed store; a deploy's or an undeploy's 503 gives the reason;
    the guides, the shipped properties, the help page, the starter scripts and the Deploy view's hint name one
    key, and the bundle is released for the Java engine alone. #748, squash `68e4f56aa`, MERGED 2026-12-18.
  - **The order, ruled 2026-12-18:** "please complete the Java implementation to validate correctness of the
    features before doing the Rust twin" - the Java build and its live drive first, so that loose ends are
    found and resolved before the Rust implementation.
  - **WP2, on his word ("Redis extension"), 2026-12-18:** `extensions/minigraph-deploy-redis` - the store over
    two hashes, a third for ownership and one channel, a script for a commit and one for a removal, the
    subscriber with its retry and a reconcile at every subscription, `graph.deployment.health`; in the engine
    the sync function and its entry, the 409 for an id another instance's set owns, and what an instance
    tells of its differences. Run on an embedded Redis 6.2 and, through colima, on Redis 7.4 standalone and
    as a Cluster node that holds every slot; a cluster of several nodes not run. #749, squash `46389680f`,
    MERGED 2026-12-18; its 17 tests passed in CI, and `memory/instructions.md` names the module among the
    extensions.
  - **WP3, on the order above, 2026-12-18:** `deploy-graph-set.mjs --folder <dir>`, which seeds a store from
    a folder of packages and tries all of them, and `--sync`; the Deploy view names the store and has a
    Sync action behind a confirmation shown over a list read again; the scripts and the view read a 503 by
    the engine's words, so a store that cannot be reached is no longer read as hot deployment being off.
    Beyond the plan's row: the list entry answers 503 with the reason when hot deployment is off for the
    run, where it answered 200 with no sets - a change to a released answer, with an upgrade note. The
    bundle is released for the Java engine alone. Driven on two instances over Redis 7.4 beside an engine in
    the folder mode. #750, squash `15ee28cc2`, MERGED 2026-12-18.
  - **WP4, 2026-12-18:** the AI agent guide's section on the deployment store, with the declarations of the
    spec's 9.11 as design rules; the actuator guide's `graph.deployment.health`; ten claims in the registry,
    each pinned by a test; no behaviour change. #751, squash `d74af61ec`, MERGED 2026-12-18.
  - **WP6, the Java rows, 2026-12-18:** driven on the Java engine with the released 4.12.33 on a shared
    folder as the control, on a standalone Redis 7.4 and on a Redis Cluster of three masters, where the
    instances' subscriptions were on masters that do not hold the keys; every scenario held in 38 steps. The
    record is `docs/test-reports/hot-deploy-store-live-drive.md`. #752, squash `46d625597`, MERGED
    2026-12-18.
  - **The follow-up the drive declared, on his word ("Fix the wording"), 2026-12-18:** an instance that
    has heard of an owner refused a second owner from its own registry and named its working folder, where
    the store's refusal names the store - one refusal, two wordings. With a store the registry's refusal
    now reads as the store's, and a set that the instance's last reconcile found without a record is
    named as this instance only. #753, squash `5cbb76b86`, MERGED 2026-12-18. The drive's record still
    lists the follow-up; it is marked closed when the record is next extended.
  - **The Rust twin, on his word ("Start the Rust twin"), 2026-12-18:** two increments there, in the order
    of the Java build. The engine's half - the store trait, one switch, `graph.hot.store`, the sync entry,
    the list's 503, 503 for an unknown id until the store is read, the one wording - with the starter
    scripts and the Rust copy of the bundle, so the two engines' bundles are the same again once it merges:
    mercury #465, merge `b43901f2`, MERGED 2026-12-18. The port found no loose end in the Java engine's answers.
    The store crate, `mercury-minigraph-deploy-redis` - the keys, the channel, the events and the two scripts
    of this extension, the scripts' digests pinned by a test, with the subscriber, the health function, the
    guide's section and eleven claims - is mercury #466, merge `a8524dd5`, MERGED 2026-12-18. Its suites pass against
    Redis 7.4.12, and two Rust instances were driven live on one Redis. The port found no loose end in this
    extension.
  - **The drive's row with both engines on one store, 2026-12-18:** one Java and one Rust instance on one
    Redis 7.4, a Rust instance on another namespace as the control; 25 steps. Each engine served, replaced and
    removed the other's sets and started from an empty folder with them; packages, records, announcements,
    refusals and the health function's report of a difference are the same from both. Six of the drive's own
    checks were wrong. The report's follow-ups 1 and 2 are closed. #754, squash `34eb56bda`, MERGED
    2026-12-18.
  - **WP7, the promotion, on his word ("Please promote RFC-0021 as ADR"), 2026-12-18:** ADR-0042 in the
    ledger, ADR-0038 marked amended and ADR-0011 marked with its one exception, the register entry promoted
    with the record of the build and the drive, the report packaged with the contract snapshot. With it his
    recommendation - the folder for local development and tests, the store for production - in the ADR, the
    guides, the two READMEs and the scripts' README. Raised as #755, open. The decision's fact is
    [[deployment-store-commit-then-follow]].
  - **The Rust twin of the recommendation's texts, on his word ("Do the Rust twin"), 2026-12-18:** the Rust
    guides, its crate's README, its root README and getting-started guide, and its copy of the scripts'
    README, taken from the commit of #755. Raised as mercury #467, open.
  - **Left:** the merge of #755 and of mercury #467, then one comparison of the scripts' README in the two
    repositories; after it this thread closes. **For a ruling, the report's follow-up 4:** a record removed in the store by hand
    leaves the set's package and ownership entries there and a sync does not clear them - declare it in the
    guide, or have the sync entry clear them. Not driven: a Cluster with replicas and a failover, both engines
    on a Cluster, a Redis with a credential or TLS, a long outage, packages of a realistic size.
  → proposal: RFC-0021
  → serves: vision-mercury-composable
  <!-- id: hot-deploy-redis-store | created: 2026-12-17 | last_used: 2026-12-18 | uses: 13 | tier: working | origin: 2026-12-17-235844 -->
