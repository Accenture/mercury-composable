- [ ] **Every Redis client on a regular Redis with replicas and on a Redis Cluster - the rollout across the
  four repositories (the maintainer's rule of 2026-12-18, [[redis-clients-regular-and-cluster]]).**
  - **Done:** the survey; the Java graph state store through `redis-connection` (#757, open).
  - **Next, in this order:** (1) `redis-connection` here: a connection whose server has become a read-only
    replica answers `READONLY` on every write and never recovers - reset it on that reply and try the command
    once more, as a pull request of its own; (2) the Rust state store's twin, and the four failover probes on
    the Rust clients; (3) the Python pack's transcript store (`redis.asyncio.Redis` to a client for both
    topologies; its scan of the keys and its sign-in by token are the parts to look at); (4) the Node.js
    pack's transcript store (`createClient`, the same). Each on a cluster and on a pair with a failover, in
    colima.
  - **The containers and the tools** are in the session's scratch folder only: a cluster of three masters
    with a replica each (17000 to 17005, `--cluster-announce-ip 127.0.0.1`), a primary with a replica (16400,
    16401), a relay that plays a managed primary endpoint (16410, control on 16411), and the two probe
    classes. They are written again from the log of 2026-12-18-190740 if the folder is gone.
  → serves: vision-mercury-composable
  <!-- id: redis-clients-both-topologies | created: 2026-12-18 | last_used: 2026-12-18 | uses: 1 | tier: working | origin: 2026-12-18-190740 -->
