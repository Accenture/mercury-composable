---
title: Test Report — Hot deployment with a deployment store, live on the Java engine
summary: Permanent record of the live drive of RFC-0021 on the Java engine - hot-deployed graph sets held in Redis in
  place of a folder that every instance mounts. The released 4.12.33 on a shared folder as the control, then two and
  three instances with folders of their own on a standalone Redis and on a Redis Cluster of three masters - a store
  seeded from a folder, the window after a deploy measured, a delete missed and a sync, Redis stopped, replaced by an
  empty one and absent at a start; every scenario held, two of the drive's own checks were wrong, one follow-up found.
layer: reference
audience: [developer, architect]
keywords: [hot deployment, deployment store, Redis, Redis Cluster, graph set, RFC-0021, sync, reconcile,
  graph.hot.store, minigraph-deploy-redis, graph.deployment.health, deploy-graph-set.mjs, test report]
---

# Test Report — Hot deployment with a deployment store, live on the Java engine

*The live drive of RFC-0021 (`draft-design-specs/hot-deploy-undeploy-graph-sets.md`, section 9, work package WP6),
conducted 2026-12-18 (UTC): the Java engine's Playground example with the `minigraph-deploy-redis` extension, built
from `main` at `d74af61ec`, against Redis 7.4.12. Until this drive the store had been proven in the engine's tests over a
store double, in the extension's tests on an embedded Redis 6.2 and on a single Redis 7.4 node, and its clients - the
scripts and the Deploy view - on two instances over a standalone Redis. This record covers the rows of the plan that
need the Java engine alone. **The row with the Java and the Rust engine on one store is not here: it follows the Rust
twin.***

## Result in brief

- **Every scenario held**, on a standalone Redis and on a Redis Cluster of three masters: 38 steps, each with its
  checks. Two checks failed, and both were the drive's own: they expected one wording of a refusal and the engine
  answered, correctly, with another (finding 3).
- **The control shows what the shared folder gives and the store declares away.** On the released 4.12.33, with two
  instances over one folder, the instance that did not take an upload served the new set, the new version and the 404
  after an undeploy *at its very next request*. With a store that instance answered 404 for a new set, or ran the
  previous version, for 10 to 13 ms after the deploy's answer (finding 1). The guide declares this window.
- **An instance's folder is disposable.** An instance stopped and started with an empty folder had its four sets
  213 ms before its HTTP server opened, and its first answer was 200.
- **Nothing is removed without a `delete` or a `sync`.** An instance whose link to Redis was cut across an undeploy
  kept the set, listed it as its own only, and reported it through its health function; a Redis that came back empty
  removed nothing from two instances that ran five sets. A sync removed them, on every instance, within milliseconds.
- **A Redis that is not there costs the hot-deployed path and nothing else.** Running instances kept serving, every
  deployment entry answered 503 with the configured address and the cause, `/health` stayed 200 with the dependency
  reported, and an instance that started without Redis served its bundled graphs, answered 503 for every other graph
  id, and loaded its sets by itself 1.1 s after Redis returned.
- **On the Cluster the events crossed nodes.** The three keys were in one slot on one master, the two instances'
  subscriptions were on the other two masters, and every announcement the scripts published reached them. That is
  the run the design left open for a cluster of several nodes.

## What was tested

Sets of one graph each, so that a run's answer names the version: a root and an end node whose data mapper answers a
fixed text (`alpha-one`, `alpha-two`, ...). They were packed through the dev engine's own pack entry
(`POST /api/graph-set/pack`), on the released engine, before any store existed.

| Package | Content | Used for |
| --- | --- | --- |
| `certified/alpha.pack`, `bravo.pack`, `charlie.pack` | version 1 of three sets | seeding with `--folder` |
| `certified/broken.pack` | 23 bytes that are not a graph set | the refusal that must not stop a folder |
| `updates/alpha.pack` | version 2 of `alpha` | a replacement, sent with its digest |
| `win1` to `win6`, `window.pack` | six versions of one set | the window after a deploy |
| `owner-a.pack`, `owner-b.pack` | two sets that both hold the graph id `shared` | ownership |
| `owner-c.pack` | a set that holds the graph id `lonely` | ownership refused by the store |
| `echo.pack`, `foxtrot.pack` | version 1 of two more sets | an add during a cut, a deploy after a recovery |

## Setup

| Part | How |
| --- | --- |
| Control | `examples/minigraph-playground` of the released 4.12.33: the tag `v4.12.33` (`33f70b6a9`) exported with `git archive` and packaged without installing it; two instances on 8191 and 8192 with `-Dgraph.hot.deploy=true -Dgraph.hot.undeploy=true` and one `location.graph.deploy` |
| Engine under test | the same example from `main` at `d74af61ec` with the dependency `minigraph-deploy-redis` added, run from a copy of the jar outside `target/`; `-Dgraph.hot.deploy=true -Dgraph.hot.store=redis -Dgraph.hot.redis.host=127.0.0.1 -Dgraph.hot.redis.port=<port> -Dgraph.hot.redis.timeout.ms=2000 -Doptional.health.dependencies=graph.deployment.health`, and a `location.graph.deploy` of each instance's own; the namespace is the application's name, so the keys are `graphset:{minigraph-playground}:*` |
| Standalone Redis | Redis 7.4.12 in a container (`redis:7-alpine`, `--appendonly yes`) on 16390; instance A on 8193 connected to it directly, instance B on 8194 through a TCP relay on 16395, instance C on 8195 directly |
| The cut | the relay closes every connection and refuses new ones while a flag file exists: B loses its commands and its subscription, A does not |
| Redis Cluster | three masters in one container on 17000 to 17002, `--cluster-announce-ip 127.0.0.1`, slots 0-5460, 5461-10922 and 10923-16383; instance A on 8196 seeded with 17000, instance B on 8197 seeded with 17001 |
| Clients | `templates/starter-graph/scripts/deploy-graph-set.mjs` and `undeploy-graph-set.mjs` on Node.js 26.15.1; the Playground's Deploy view from the built bundle in a browser pane; plain HTTP from the driver |
| Driver | one script, one phase per run; each step records its facts and its checks, and a check is a fact of structure - a status, a body, a name. Times are taken on one machine, from the moment the deploy or the command answered |
| Host | macOS, OpenJDK 27.0.1.1 |

## Scenarios

### The control: the released 4.12.33, two instances on one folder

| # | Scenario | Result |
| --- | --- | --- |
| C1 | A set deployed through A with its digest | B served it at its first request |
| C2 | A replacement through A | B ran the new version at its first request |
| C3 | An undeploy through B | A answered 404 at its first request |
| C4 | The new `--folder` against the released engine | three deployed, `broken.pack` refused with 400, exit 1; B listed the three; the list names no store |
| C5 | The new `--sync` against the released engine | 404, and the script's hint that the entry is not served |
| C6 | The shared folder | a package, a graph file and a record per set |
| C7 | B stopped and started over the folder | it served at its first request, re-registered from the records |

### A standalone Redis: two instances, a folder each

| # | Scenario | Result |
| --- | --- | --- |
| S0 | Both started on an empty store | each `subscribed and reconciled`; the list names `redis graphset:{minigraph-playground}` |
| S1 | `--folder` over four packages through A | three answers in name order, `refused (400) broken.pack`, `3 of 4 deployed ... 1 refused`, exit 1; B listed the three 12 ms later and ran each |
| S2 | Six versions of one set through A, B asked at once and until it turned | at once B answered 404 for the new set and then the previous version each time; it turned after 11 to 13 ms (median 12.5) |
| S3 | A replacement through B with `X-Graph-Set-SHA256` | A ran the new version 15 ms later |
| S4 | A second set that holds another set's graph id | 409 with the owner named, nothing of it in the store - see finding 3 for the two wordings (S4a, S4b) |
| S5 | An undeploy through B | A answered 404 after 5 ms and no longer listed it |
| S6 | The store and the two folders | the three keys have no expiry; each folder holds a package per recorded set |
| S7 | B stopped and started with an empty folder | `4 sets deployed` in its log 213 ms before `Reactive HTTP server running`; its first answer was 200, and its list was A's |
| V1 | The Deploy view on A, a set removed from the store by hand | the view names the store; the row says `a sync removes it`; the confirmation lists the two sets the store holds and the one this instance removes; "Keep as it is" posted nothing; "Yes, sync" posted once and the set was gone on A, B and C |

### A delete missed, and a sync

| # | Scenario | Result |
| --- | --- | --- |
| M1 | B's link to Redis cut | B's health entry turned to 503 `not subscribed ... - the connection dropped` within 231 ms; `/health` stayed 200 |
| M2 | Through A: an undeploy of `bravo` and a deploy of `echo` | A removed the one and served the other; B still served `bravo` and did not have `echo` |
| M3 | The link restored | `echo` reached B 577 ms later, by its reconnection; B kept `bravo`, listed it `deployed on this instance only - the store holds no record of it`, and its health entry said `this instance differs ... running without a record in the store [bravo]`; an undeploy of it through B answered 404 |
| M4 | `--sync` through A | A had nothing to remove; B answered 404 for `bravo` 3 ms later and was healthy again |

### Redis stopped, replaced by an empty one, and absent at a start

| # | Scenario | Result |
| --- | --- | --- |
| O1 | Redis stopped while A and B run | both kept serving; a deploy through A answered 503 `the deployment store cannot be reached - Redis at 127.0.0.1:16390 - Connection reset`; the list through B answered 503 with B's own address, `Redis at 127.0.0.1:16395 - Command timed out after 2 second(s)`; `--sync` printed the refusal with the hint to repeat the call; both health entries 503, both `/health` 200 |
| O2 | Redis started | both healthy within 0.6 s; a deploy through A reached B in 20 ms |
| L1 | The container replaced by a new, empty Redis | both instances joined again and still served; A listed its five sets as its own only; the health entry named the five |
| L2 | `--sync` through B against the empty store | B removed the five; A answered 404 for them 8 ms later; no package was left in either folder; both healthy |
| L3 | Recovery: `--folder` again | three of four deployed; B listed them 22 ms later |
| D1 | C started while Redis was stopped | it started; `/health` 200 with the entry `not subscribed ... - Redis at 127.0.0.1:16390 - Connection refused`; a hot-deployed id and an id nobody deployed answered 503, the first with `this instance has not yet read its deployment store`; a bundled graph's OpenAPI document was served; a deploy answered 503 |
| D2 | Redis started | C served its sets 1.1 s later, by itself; an unknown id answered 404; C's list was A's |

### A Redis Cluster of three masters

| # | Scenario | Result |
| --- | --- | --- |
| K0 | The cluster and the two instances | `cluster_state:ok`, three masters; the three keys in slot 9842, on the master at 17001; both instances `subscribed and reconciled` |
| K1 | `--folder` through A | as S1; B listed the three 43 ms later and ran each |
| K2 | The window, six versions | at once 404 and then the previous version; B turned after 10 to 13 ms (median 11) |
| K3 | A replacement through B, a second owner, an undeploy through B | A ran the new version after 12 ms; 409 with the owner named (K3a, K3b, finding 3); A answered 404 after 3 ms |
| K4 | A set removed from the store by hand, then `--sync` through A | listed as A's own only; A removed it; B answered 404 after 4 ms |
| K5 | Where things are | 3 keys on 17001 and none on the other masters; 12 `EVAL` and 13 `PUBLISH` on 17001 - twelve from the scripts, one for the sync - and none elsewhere; one subscription on 17000, one on 17002, none on 17001; no key expires |
| K6 | The cluster stopped and started | stopped: a deploy answered 503 `Redis at 127.0.0.1:17000 - Connection reset` and both instances kept serving; started: both healthy after 3.8 s, and a deploy through A reached B in 18 ms |

## Findings

1. **The window after a deploy is there, and it is as the guide declares it.** Asked in the moment the deploy
   answered, the instance that did not take the upload said 404 for a new set and ran the previous version of a
   replaced one; 10 to 13 ms later it had the new one. On the released engine over a shared folder the same request
   was already right (C1 to C3), because that engine reads the set's record at the lookup. The figures are from one
   machine with Redis beside the engines; a network adds its own time. A pipeline that deploys and at once calls the
   graph through a load balancer waits, retries, or calls the instance it deployed to.
2. **The script's `PUBLISH` reaches subscribers on other masters of a Cluster.** Neither instance was subscribed on
   the master that holds the keys, and no event was lost in 12 changes and a sync. This closes what section 9.3 of
   the design left unverified, for a cluster of several masters. A cluster with replicas and a failover was not run.
3. **One refusal, two wordings.** A second set that holds another set's graph id is refused with 409 either way,
   and the owner set is named either way. When the instance has heard of the owner its own registry refuses, as in
   the folder mode, and names the instance's folder: `graph id shared is owned by set owner-a (file:<folder>)`. When
   it has not, the store's script refuses: `graph id lonely is owned by set elsewhere in redis
   graphset:{minigraph-playground}`. The drive first checked for the second wording in a case that yields the first,
   twice (S4, K3); the cases were then run apart (S4a and K3a; S4b and K3b, with an owner written into the store by
   hand and, as the control, the same package deploying once that entry was removed). With a store the instance's
   folder is a working copy an operator does not know by name - see the follow-ups.
4. **A reason names the address the instance is configured with**, which is what its operator can act on: B, which
   reached Redis through the relay, named the relay's port. The cause's words follow how the outage shows -
   `Connection reset`, `Connection refused (connect failed)`, `Command timed out after 2 second(s)` - and no
   credential appears in any of them; none was configured in this drive.
5. **Recovery is the instance's own.** After a stop of seconds, instances were subscribed and reconciled again within
   0.6 s on the standalone Redis and 3.8 s on the Cluster, and the instance that had started without Redis had its
   sets after 1.1 s. The subscriber's delay doubles up to half a minute, so after a long outage the same recovery can
   take that long; an outage of that length was not driven.
6. **The new scripts serve the released engine too.** `--folder` deployed to 4.12.33 as it does to the store, and
   `--sync` reported that the entry is not served.

## Follow-ups (declared here, not changed)

1. **The wording of the instance's own ownership refusal with a store** (finding 3). It names the instance's working
   folder where the store's names the store. Naming the store in both would give one refusal one text. It is a
   message and no behaviour, and it is best settled before the Rust twin copies it.
2. **Both engines on one store.** The plan's row; it needs the Rust twin of the store.
3. **A Redis Cluster with replicas, through a failover.** The engine leaves topology changes to the Redis client;
   this drive ran masters only.

## Not covered

- The Rust engine, and therefore two engines on one store.
- A Redis that asks for a credential or for TLS: the connection settings are `redis-connection`'s and were left at
  an open, local Redis.
- An outage long enough for the subscriber's delay to reach its ceiling; a partition that cuts an instance from some
  nodes of a Cluster and not from others.
- Packages of a realistic size and a store of many sets: the drive's packages are about 350 bytes, and the store
  held at most six sets.
- Load: every figure above is one request at a time.

## Reproduce by hand

```bash
# Redis, and two instances with a folder each
docker run -d --name deploy-redis -p 16390:6379 redis:7-alpine redis-server --appendonly yes
java -Dgraph.hot.deploy=true -Dgraph.hot.store=redis -Dgraph.hot.redis.port=16390 \
     -Doptional.health.dependencies=graph.deployment.health \
     -Dlocation.graph.deploy=file:/tmp/hot-a -Drest.server.port=8193 -jar <example with minigraph-deploy-redis>.jar
# ... the same with file:/tmp/hot-b and 8194

# seed through one instance, read and run through the other
node scripts/deploy-graph-set.mjs --engine http://127.0.0.1:8193 --folder ./certified
node scripts/deploy-graph-set.mjs --engine http://127.0.0.1:8194 --list
curl -s -X POST -H 'content-type: application/json' -d '{}' http://127.0.0.1:8194/api/graph/alpha

# a set the store loses, then a sync
docker exec deploy-redis redis-cli hdel 'graphset:{minigraph-playground}:records' bravo
node scripts/deploy-graph-set.mjs --engine http://127.0.0.1:8193 --list     # deployed on this instance only
node scripts/deploy-graph-set.mjs --engine http://127.0.0.1:8193 --sync     # removed: ["bravo"]

# an outage
docker stop deploy-redis && curl -s http://127.0.0.1:8193/health            # 200, graph.deployment 503
docker start deploy-redis
```

## What this record settles for the RFC

The Java rows of the plan's live drive held: a start from an empty folder, a start without Redis, an outage and its
recovery, a delete missed and a sync, an emptied store and a sync, and the script on a Redis Cluster of several
masters. The declarations of the design's section 9.11 were each met as written - the window, the instance that
missed a `delete`, the lost store - and none needed engineering. What stands between this record and the RFC's
promotion is the Rust twin with the row for both engines on one store, and the wording of follow-up 1.
