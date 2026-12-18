# minigraph-deploy-redis

The Redis **deployment store** for the hot deployment of graph sets (RFC-0021, decided as ADR-0042): the sets a
running engine serves are held in Redis, in place of a hot folder that every instance of the application mounts. An
instance's local folder becomes its own working copy, and its file system can be ephemeral.

**It is the recommended mode for production.** It follows the cloud-native principle that a pod's local storage is
ephemeral, and the installation needs no network file system and no shared persistent volume. The engine's own
folder mode, the default, is for local development and for tests.

It is elective. With the jar on the classpath of a graph application, one key selects it:

```properties
graph.hot.deploy=true
graph.hot.store=redis
# the connection - each key falls back to its redis.* form
graph.hot.redis.host=127.0.0.1
graph.hot.redis.port=6379
# the health function is an optional dependency: a Redis outage is reported and does not fail /health
optional.health.dependencies=graph.deployment.health
```

Without `graph.hot.store=redis` the jar changes nothing, and the engine keeps the folder.

## What it holds

| Key | Field | Value |
|---|---|---|
| `graphset:{<namespace>}:records` (hash) | set name | the set's record - the text of `<id>.deployed.yaml` |
| `graphset:{<namespace>}:packs` (hash) | set name | the package's bytes |
| `graphset:{<namespace>}:owners` (hash) | graph id | the set that owns the id |
| `graphset:{<namespace>}:events` (channel) | | `{"op": "add" \| "update" \| "delete" \| "sync", "set", "sha256", "origin"}` |

The namespace is the application's name unless `graph.hot.namespace` sets it. No key expires. The braces are a
hash tag, so the three hashes are in one slot of a Redis Cluster.

## How it behaves

- **A change is one script.** A deployment writes the package and the record and publishes the event; an
  undeployment removes both and publishes. The script reads the store's record first, so the store decides
  whether an upload is an `add`, an `update` or the bytes already deployed, and it refuses a set that holds a
  graph id another set owns (409).
- **An instance follows the store.** It subscribes until it is subscribed, and reconciles whenever the
  subscription is established: it loads what it lacks or runs at another version, and it never removes. An
  event is confirmed against the store before anything moves.
- **`delete` and `sync` are the two removals.** `POST /api/graph-set/sync` makes every instance equal to the
  store; read `GET /api/graph-set/deployed` first, since the list is what a sync enforces.
- **When Redis is not there** an instance starts and serves its bundled graphs, an unknown graph id answers 503
  until the store is read, the deploy, undeploy, list and sync entries answer 503 with the reason, and an
  instance that runs keeps serving what it has.
- **`graph.deployment.health`** answers from the subscription's state and makes no call to Redis.
- **The clients are the engine's own.** The graph starter template's `scripts/deploy-graph-set.mjs` seeds the
  store from a folder of certified packages (`--folder`), lists it (`--list`) and posts the sync (`--sync`);
  the Playground's Deploy view names the store and has a Sync action behind a confirmation that shows the list.

This Redis is the system of record for the deployments: it must persist, and it must not evict a key that has
no expiry.

The keys are in the [configuration reference](../../docs/guides/configuration-reference.md); the guide, with the
design rules that are declared rather than enforced, is the
[AI agent guide's deployment store section](../../docs/guides/knowledge-graph/ai-agent-guide.md#deployment-store);
the design is section 9 of `draft-design-specs/hot-deploy-undeploy-graph-sets.md`.
