- [ ] **The LLM helper's stores sign in with the workload's identity - a short-lived token from a token source in
  place of a stored password, AWS first (RFC-0020, on `main` since #738, MERGED 2026-12-16, squash `64a5a8377`;
  raised from a contributor's proposal, mercury-python #96, and the design spec of its pull request,
  mercury-python #97; the maintainer: "create a RFC from the design specs").** Round 1, nothing ruled: one `auth`
  key for each store (`password`, or a token source), a seam in which the stores know a user and a token and never
  the cloud, the first source `aws` (an IAM authentication token presigned in the process, for ElastiCache and
  RDS), a refusal at start for every setting of it, one retry of a sign-in that a store refuses, TLS as a
  condition.
  - **Step 1, the Python pack, is merged:** mercury-python #97 (merge `2d51666`, 2026-12-16), and issue #96 is
    closed at the maintainer's word, with a comment that names the entry. The review of 2026-12-16 is on the pull
    request. It found three defects, each fixed on the branch before the merge with a test that fails without the
    fix: the retry on the connection a command opens again, the RDS signer's client made before the chain had
    credentials, and a store's own region (`aws.region`, added to the proposal).
  - **Step 2, the Node twin, is merged:** mercury-nodejs #171 (merge `4df89cc`, 2026-12-16), with a shared vector
    file, `llm-store-auth-vectors.json`, whose Python half is mercury-python #117 (merge `b4d7667`, the same
    minute). Writing the shared cases found a fourth defect in the merged Python helper, fixed in #117: boto3
    does not read `AWS_REGION`, which the helper's message names. The entry's Resolution holds both steps since
    the step-2 note, raised as a pull request on 2026-12-16 at the maintainer's word ("Please proceed with RFC
    step-2"); what differs in the Node pack is listed there as set without a ruling.
  - **The build order is the maintainer's (2026-12-16):** "once python PR is merged, proceed to the node twin".
  - **Left:** the rulings on the entry's eight questions, three of them answered in effect by the merges; the sources of Google Cloud and Azure; whether the engines'
    own Redis and PostgreSQL connections follow; a live drive of the project's own (the Python pull request's
    text reports a run in a deployment on Amazon EKS) - which, since each pack's transcript store has a client
    for a Redis Cluster (mercury-python #119, mercury-nodejs #173, 2026-12-18), includes a token sign-in on a
    managed cluster, pinned on the client's settings and not driven; where a pack's design spec lives.
  → proposal: RFC-0020
  → serves: vision-mercury-composable
  <!-- id: llm-store-token-sign-in | created: 2026-12-16 | last_used: 2026-12-22 | uses: 3 | tier: working | origin: 2026-12-16-003251 -->
