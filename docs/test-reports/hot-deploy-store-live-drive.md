---
title: Test Report — Hot deployment with a deployment store, live drive
summary: Permanent record of the live drive of RFC-0021 - hot-deployed graph sets held in Redis in place of a folder
  that every instance mounts. On the Java engine, the released 4.12.33 on a shared folder as the control, then two and
  three instances with folders of their own on a standalone Redis and on a Redis Cluster of three masters - a store
  seeded from a folder, the window after a deploy measured, a delete missed and a sync, Redis stopped, replaced by an
  empty one and absent at a start. Then a Java and a Rust instance on one store - each engine serving, replacing and
  removing what the other deployed, with the same refusals, records and announcements. Every scenario held; the
  drive's own wrong checks are reported.
layer: reference
audience: [developer, architect]
keywords: [hot deployment, deployment store, Redis, Redis Cluster, graph set, RFC-0021, sync, reconcile,
  graph.hot.store, minigraph-deploy-redis, mercury-minigraph-deploy-redis, Rust, interop, graph.deployment.health,
  deploy-graph-set.mjs, test report]
---

# Test Report — Hot deployment with a deployment store, live drive

*The live drive of RFC-0021 (`draft-design-specs/hot-deploy-undeploy-graph-sets.md`, section 9, work package WP6),
conducted 2026-12-18 (UTC): the Java engine's Playground example with the `minigraph-deploy-redis` extension, built
from `main` at `d74af61ec`, against Redis 7.4.12. Until this drive the store had been proven in the engine's tests over a
store double, in the extension's tests on an embedded Redis 6.2 and on a single Redis 7.4 node, and its clients - the
scripts and the Deploy view - on two instances over a standalone Redis. The sections up to "A Redis Cluster of three
masters" are the rows of the plan that need the Java engine alone. **The row with the Java and the Rust engine on one
store was driven the same day, after the Rust twin merged (mercury #465 and #466), and is the section "Both engines
on one store".***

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
- **A Java and a Rust instance are one application to the store.** Each served, replaced and removed what the other
  deployed, within 1 to 24 ms, and each started from an empty folder with the sets the other had committed. A
  refusal, a set's record, the health function's report of a difference and an announcement read the same from
  both. Where they differ is the cause of an outage, which each engine words as its Redis client does (findings 7
  to 11).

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

## Both engines on one store

*The plan's last row, conducted 2026-12-18 (UTC) after the Rust twin merged: one Java and one Rust instance, a
folder each, on one standalone Redis 7.4.12. The Java instance is the engine under test of the rows above, built
again from `main` at `5cbb76b86`, which holds the fix of follow-up 1. The Rust instance is built from the Rust
repository's `main` at `a8524dd5`, the merge of mercury #466.*

### Setup of this row

| Part | How |
| --- | --- |
| Java instance (J) | `examples/minigraph-playground` with the dependency `minigraph-deploy-redis` added, a copy of the jar outside `target/`, on 8193, with the options of the rows above. Its namespace is the application's name: `graphset:{minigraph-playground}` |
| Rust instance (R) | the Rust repository's `templates/starter-graph` with the crate `mercury-minigraph-deploy-redis` linked - a dependency, and one line of `main.rs` that names the crate - a copy of the binary, on 8191: `-Dgraph.hot.deploy=true -Dgraph.hot.store=redis -Dgraph.hot.namespace=minigraph-playground -Dgraph.hot.redis.host=127.0.0.1 -Dgraph.hot.redis.port=16390 -Dgraph.hot.redis.timeout.ms=2000 -Doptional.health.dependencies=graph.deployment.health`, and a `location.graph.deploy` of its own. Its application is named `starter-graph`, so the namespace is set |
| Redis | Redis 7.4.12 in a container (`redis:7-alpine`, `--appendonly yes`) on 16390, both instances connected to it directly |
| A third subscriber | a script subscribed to `graphset:{minigraph-playground}:events` that records every announcement as it arrives |
| Clients and driver | as above: the starter scripts, which are the same files in the two repositories, and plain HTTP from the driver, one phase per run |
| Host | macOS, OpenJDK 27.0.1.1, rustc 1.98.1, Node.js 26.15.1 |

The packages are those of the rows above, and four more. `golf.pack` is one set packed through the Rust
instance's pack entry. `owner-a`, `owner-b` and `owner-c` were packed again as sets of two graphs in which the
main graph calls the other through `graph.extension` and answers what it answers: `owner-a` and `owner-b` both
hold the graph id `shared`, `owner-c` holds `lonely`. A set's name is its main graph's id, and its other graphs
are private - 404 at the endpoint - so a run of the main graph is what shows that the subgraph is there and whose
it is.

### Scenarios of this row

| # | Scenario | Result |
| --- | --- | --- |
| N0 | The control: J, and a Rust instance with `graph.hot.namespace=elsewhere`, on the one Redis | each `subscribed and reconciled`, J naming `redis graphset:{minigraph-playground}` and the Rust instance `redis graphset:{elsewhere}` |
| N1 | A set deployed through J | J served it; one second later the Rust instance answered 404 and listed nothing; the three keys were of the playground namespace alone |
| N2 | The set undeployed | no key left; the Rust instance was then started on the shared namespace |
| P1 | One set packed by each engine's pack entry | 345 bytes from each, the same digest |
| P2 | The three sets of two graphs, packed by each engine | 778 bytes each, each pair the same bytes |
| X0 | J and R on the empty store | both `subscribed and reconciled`; both lists name `redis graphset:{minigraph-playground}`; the two health entries carry the same message |
| X1 | `--folder` over four packages through J | `3 of 4 deployed ... 1 refused`, `refused (400) broken.pack`, exit 1; R listed the three 20 ms later, and each graph answered the same from both |
| X2 | A replacement of `alpha` through R with `X-Graph-Set-SHA256` | the answer names the replaced version 1 with its digest; J answered the previous version at once and the new one 9 ms later; both list `2 deployed` |
| X3 | The same bytes again, through J | 200 with `changed: false`, and no announcement |
| X4a | `owner-a` through J, then `owner-b` through R and through J | R served `owner-a` 24 ms after its deploy; both engines refused `owner-b` with 409 and one text, `graph id shared is owned by set owner-a in redis graphset:{minigraph-playground}`; nothing of `owner-b` in the store or in either folder; `owner-a` still answered `from-a` through its subgraph on both, and `shared` answered 404 at the endpoint on both |
| X4b | An owner of `lonely` written into the store by hand, `owner-c` through R and through J, then the entry removed | both refused with 409 and one text, `graph id lonely is owned by set elsewhere in redis graphset:{minigraph-playground}`; as the control the same package then deployed through R, and J served it 22 ms later |
| X5 | An undeploy through the other engine, both ways | `bravo`, which J deployed, undeployed through R: J answered 404 after 1 ms; `echo` deployed through R: J ran it after 12 ms; undeployed through J: R answered 404 after 1 ms |
| X6 | A package of each engine through the other | `golf`, packed by Rust, through J: R ran it after 10 ms; `foxtrot`, packed by Java, through R: J ran it after 9 ms |
| X7 | The store and the two folders | six records, three committed through each engine, each the same text in form - the comment line, `set`, `version`, `sha256`, `deployed_at`, `graphs`, `files`; an ownership entry for each of the eight graph ids; no key expires; the two folders hold the same twenty file names |
| X8a | The record of `charlie` removed by hand; Redis restarted; a sync through R | both listed the set `deployed on this instance only - the store holds no record of it`; neither health entry changed until a reconcile (finding 9); 0.9 s after the restart both reported, in one text, `this instance differs from redis graphset:{minigraph-playground} - refused [], running without a record in the store [charlie]; read GET /api/graph-set/deployed, then POST /api/graph-set/sync`; the sync answered `removed: ["charlie"]`, J answered 404 after 3 ms, both healthy again |
| X8b | The record of `foxtrot` removed by hand; a sync through J | `removed: ["foxtrot"]`; R answered 404 after 2 ms; the two lists equal, four sets |
| X9 | What the third subscriber read | the 13 announcements of X1 to X8, each with the origin of the instance that issued it: adds and deletes from both engines, the update from R, a sync from each. An operation has one set of keys whichever engine issued it: `op`, `origin`, `set`, `sha256` for an add or an update; `op`, `origin`, `set` for a delete; `op`, `origin` for a sync |
| X10 | R stopped and started with an empty folder | its first answers were 200: `alpha` at version 2, which R had committed, `golf`, which J had committed, and the two main graphs through their subgraphs. Its log counts seven compiled graphs - the template's one and the six of the four sets - before the application reports that it runs, and the reconcile of its subscription then loads none. Its list was J's |
| X11 | J stopped and started with an empty folder | the same four first answers, 200 each; its list was R's |
| X12 | Redis stopped while both run | both health entries 503 within 15 ms, both `/health` 200; both kept serving; a deploy and the list answered 503 on both, each `the deployment store cannot be reached - Redis at 127.0.0.1:16390 - ` and then its cause (finding 8); an unknown graph id 404 on both |
| X13 | Redis started | both `subscribed and reconciled` 5.7 s later; a deploy through J reached R in 14 ms, one through R reached J in 12 ms; the lists equal, six sets |
| X14 | The starter scripts against R | `--list` named the store and the six sets; `undeploy-graph-set.mjs --graph echo` succeeded and J answered 404 after 8 ms; `--sync` succeeded with nothing to remove |
| X15 | Every set undeployed, through the two engines in turn | 200 each; both lists and both folders empty. The store still held the package and the ownership entry of `charlie`, whose record X8a had removed by hand (finding 10) |
| X16a | That leftover on its own: a set deployed, its record removed by hand, a sync, then another set that holds the same graph id | the sync removed the set on both instances; the store held no record and still the package and the ownership entry; both engines refused the other set with 409 and one text, `graph id charlie is owned by set charlie in redis graphset:{minigraph-playground}` |
| X16b | The set deployed again and undeployed | it deployed as an add and J ran it after 12 ms; its undeploy left no key; the other set then deployed through J and R ran it after 10 ms; at the end the store and both folders were empty |

Twenty-five steps with 111 checks. One check of these runs was wrong, and five of a first run of X0 to X9; all six
were the drive's own (finding 11).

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
7. **To the store, a Java and a Rust instance are instances of one application.** The same namespace gave the
   same three keys and the same channel. Each engine's pack entry produced the same bytes for the same set. A
   record reads the same whichever engine committed it, and so does an announcement. Each engine loaded, replaced
   and removed the other's sets on the announcement, 1 to 24 ms after the answer, and at a start from an empty
   folder. With another namespace the Rust instance saw nothing of the Java instance's sets (N0 to N2), so the
   namespace is what joins them.
8. **One text for what the engines decide, the client's words for an outage.** An ownership refusal, the list's
   `deployed on this instance only`, and the health function's report of a difference were the same text from
   both engines, character for character. A reason for a store that cannot be reached opens with the same words
   and the configured address on both and ends with the cause as each engine's Redis client gives it: `Connection
   reset` and `the connection dropped` from the Java instance, `Redis request timed out after 2000 ms` and
   `Connection refused (os error 61)` from the Rust instance. No credential appears in any of them; none was
   configured.
9. **The health function reports what the last reconcile found, on both engines.** A record removed in the store by
   hand showed in the list at once, since the list reads the store, and in neither health entry until the
   instance reconciled again - here after Redis was restarted. That is what the guide says of the function: it
   answers from state the instance holds and makes no call to Redis. An operator who suspects a difference reads
   the list.
10. **A record removed by hand leaves the set's package and its ownership entries in the store, and a sync does not
    clear them.** A sync makes every instance equal to the records; it changes nothing in the store. After X8a
    the store held no record of `charlie` and still its package and the entry that `charlie` owns the graph id
    `charlie`, and another set that holds this graph id was refused, by both engines, with the name of a set the
    store has no record of (X16a). Deploying the set again and undeploying it cleared all three (X16b). The two
    scripts always change the three hashes together, so this state came from the drive's own edit and not from a
    deployment - see the follow-ups.
11. **Six of the drive's checks in this row were wrong, and none was an engine's fault.** A first run of X0 to X9
    failed five steps. It read `replaced` in a deploy's answer as a flag, where it is the replaced version and its
    digest (X2). It ran a set's subgraph at the endpoint, which answers 404 by design on both engines (X4a, X4b).
    It expected the health entry to change without a reconcile (X8a). It expected two shapes of an announcement,
    where a delete has a third (X9). The checks were corrected, the ownership steps were made to call the
    subgraph through its main graph, the store was emptied and the twelve steps were run again: all held. The
    sixth is in X15, which expected an empty store after the hand edit of X8a.

## Follow-ups (declared here, not changed)

1. **The wording of the instance's own ownership refusal with a store** (finding 3). It names the instance's working
   folder where the store's names the store. Naming the store in both would give one refusal one text. It is a
   message and no behaviour, and it is best settled before the Rust twin copies it. **Closed** by #753: with a
   store the refusal names the store wherever it is decided, and the Rust twin was written with that text. X4a and
   X4b show one text from both engines.
2. **Both engines on one store.** The plan's row; it needs the Rust twin of the store. **Closed** by the section
   *Both engines on one store*.
3. **A Redis Cluster with replicas, through a failover.** The engine leaves topology changes to the Redis client;
   this drive ran masters only.
4. **What a record removed by hand leaves behind** (finding 10). Either the guide declares it - the store is
   changed through the deployment entries alone, and a set whose record was removed by hand is cleared by
   deploying and undeploying it - or the sync entry also clears a package and ownership entries that have no
   record. Nothing was changed.

## Not covered

- Both engines on a Redis Cluster: the row with the Rust engine ran on a standalone Redis. The Rust engine by
  itself - two Rust instances on one Redis - is in the Rust repository's record of its Increment 249.
- The Playground's Deploy view against the Rust instance.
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

# a Rust instance of the same application on the same store: the Rust repository's starter-graph template with the
# crate mercury-minigraph-deploy-redis linked, and the Java application's name as its namespace
<the Rust application> -Dgraph.hot.deploy=true -Dgraph.hot.store=redis -Dgraph.hot.namespace=minigraph-playground \
     -Dgraph.hot.redis.port=16390 -Doptional.health.dependencies=graph.deployment.health \
     -Dlocation.graph.deploy=file:/tmp/hot-r -Drest.server.port=8191
node scripts/deploy-graph-set.mjs --engine http://127.0.0.1:8191 --list     # the sets the Java instance deployed
curl -s -X POST -H 'content-type: application/json' -d '{}' http://127.0.0.1:8191/api/graph/alpha
```

## What this record settles for the RFC

The Java rows of the plan's live drive held: a start from an empty folder, a start without Redis, an outage and its
recovery, a delete missed and a sync, an emptied store and a sync, and the script on a Redis Cluster of several
masters. The declarations of the design's section 9.11 were each met as written - the window, the instance that
missed a `delete`, the lost store - and none needed engineering. The row for both engines on one store held too:
the store contract - the keys, the record, the announcement and its four operations - is one contract for the two
engines, as the RFC's proposal commits the project to. Follow-up 1 is closed by #753. With that the plan's live drive
is complete, and what stands between this record and the RFC's promotion is the maintainer's acceptance. Follow-ups
3 and 4 are declared and open.
