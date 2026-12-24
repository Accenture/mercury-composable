- [x] **Every Redis client on a regular Redis with replicas and on a Redis Cluster - the rollout across the
  four repositories (the maintainer's rule of 2026-12-18, [[redis-clients-regular-and-cluster]]) - CLOSED
  2026-12-18.** Outcome: the survey found four modules outside the rule and each is on `main`: the Java graph
  state store (#757, squash `b9d674c59`), the Rust state store and store of sync-over-async (mercury #469, merge
  `fa011b1c`), the packs' transcript stores (mercury-python #119, merge `4662bea`; mercury-nodejs #173, merge
  `5214dd4`). With them a failover that swaps the roles under an open connection is followed in all four (here
  #758, squash `db8e76900`, and #759, squash `144f067cf`). Lesson: the four forms of a failover fail
  differently, and a rule about what a server answers is built on a server's answer, not on a test double's.
  Not run: the older major versions of the packs' Redis clients, and a token sign-in against a managed cluster.
  - origin: 2026-12-18-190740; the closing record is 2026-12-18-200301
  → serves: vision-mercury-composable
  <!-- id: redis-clients-both-topologies | created: 2026-12-18 | last_used: 2026-12-18 | uses: 2 | tier: archive-candidate | origin: 2026-12-18-190740 -->
