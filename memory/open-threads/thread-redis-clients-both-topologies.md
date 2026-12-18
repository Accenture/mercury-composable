- [ ] **Every Redis client on a regular Redis with replicas and on a Redis Cluster - the rollout across the
  four repositories (the maintainer's rule of 2026-12-18, [[redis-clients-regular-and-cluster]]).**
  - **Done:** the survey; the Java graph state store through `redis-connection` (#757, squash `b9d674c59`,
    MERGED 2026-12-18); the shared connection reset on a `READONLY` reply, with the refused command sent once
    more (#758, squash `db8e76900`, MERGED the same day).
  - **Done too:** #759 (squash `144f067cf`, MERGED 2026-12-18) - a script that a read-only replica refuses
    is followed on a server older than Redis 7 too, which wraps the refusal in the script's error; found
    while the Rust twin was built.
  - **Next, in this order:** (2) the Rust twin, DONE: mercury #469 (Increment 252), MERGED 2026-12-18,
    merge `fa011b1c` -
    its state store through the shared backend, its sync-over-async store, which built a standalone backend
    on purpose and runs on a cluster once it may choose (400 of 400 steps, against 288 failures as the
    control), and the `READONLY` rule with its 503, which there also reads a discarded `MULTI`/`EXEC`
    block (the queue push across a role swap: 36 of 36, against 28 of 28 refused as the control); (3) the Python pack's transcript store, RAISED: mercury-python #119, open -
    redis-py's cluster client for a cluster, chosen by the engines' three keys under the store's prefix, and
    the `READONLY` rule (a role swap: 44 of 44 writes accepted, against 36 of 36 refused as the control);
    (4) the Node.js pack's transcript store, RAISED: mercury-nodejs #173, open - the twin, with the `redis`
    package's cluster client; a cluster node's client there never gives up and the topology is read again
    while it is tried, since without the two a stopped master's shard was never found at its promoted
    replica (19 writes failed and none recovered; with them 11 failed in the 5.6 s until the promotion).
    Each was run on a cluster and on a pair, across the four forms of a failover, in colima.
  - **Left:** the two pack pull requests wait for the maintainer; each is merged by a merge commit and
    then recorded in its pack and here, and this thread closes. Not run in either pack: the older major
    versions of the Redis client (read in the source for Python, not installed), and a token sign-in
    against a managed cluster. A review is due in each pack's memory (lines and cadence), the
    maintainer's call.
  - **The containers and the tools** were in the session's scratch folder only: a cluster of three masters
    with a replica each (17000 to 17005, `--cluster-announce-ip 127.0.0.1`), a primary with a replica (16400,
    16401), a relay that plays a managed primary endpoint (16410, control on 16411), and the probes. The
    containers and the relay were removed when the packs' pull requests were raised; they are written again
    from the log of 2026-12-18-190740.
  - **Seen, not changed:** the health function of the deployment store can answer its first 503 after a
    cut without the reason - `lost()` clears the two flags before it writes the problem, in both engines
    (by reading; one run in nine on the cluster). It waits for the maintainer's word.
  → serves: vision-mercury-composable
  <!-- id: redis-clients-both-topologies | created: 2026-12-18 | last_used: 2026-12-18 | uses: 2 | tier: working | origin: 2026-12-18-190740 -->
