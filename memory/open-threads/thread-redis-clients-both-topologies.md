- [ ] **Every Redis client on a regular Redis with replicas and on a Redis Cluster - the rollout across the
  four repositories (the maintainer's rule of 2026-12-18, [[redis-clients-regular-and-cluster]]).**
  - **Done:** the survey; the Java graph state store through `redis-connection` (#757, squash `b9d674c59`,
    MERGED 2026-12-18); the shared connection reset on a `READONLY` reply, with the refused command sent once
    more (#758, squash `db8e76900`, MERGED the same day).
  - **Next, in this order:** (2) the Rust twin, in work on the Rust branch `feat/state-store-redis-cluster`:
    its state store through the shared backend, its sync-over-async store, which built a standalone backend
    on purpose and runs on a cluster once it may choose (400 of 400 steps, against 288 failures as the
    control), and the `READONLY` rule with its 503; (3) the Python pack's transcript store (`redis.asyncio.Redis` to a client for both
    topologies; its scan of the keys and its sign-in by token are the parts to look at); (4) the Node.js
    pack's transcript store (`createClient`, the same). Each on a cluster and on a pair with a failover, in
    colima.
  - **The containers and the tools** are in the session's scratch folder only: a cluster of three masters
    with a replica each (17000 to 17005, `--cluster-announce-ip 127.0.0.1`), a primary with a replica (16400,
    16401), a relay that plays a managed primary endpoint (16410, control on 16411), and the two probe
    classes. They are written again from the log of 2026-12-18-190740 if the folder is gone.
  → serves: vision-mercury-composable
  <!-- id: redis-clients-both-topologies | created: 2026-12-18 | last_used: 2026-12-18 | uses: 1 | tier: working | origin: 2026-12-18-190740 -->
