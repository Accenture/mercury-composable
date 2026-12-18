# minigraph-state-redis

Redis implementation of the knowledge graph's **suspend/resume state-store contract**:

| Route | Contract | Redis operation |
|---|---|---|
| `v1.redis.persist.model` | headers `type=put`; body `{cid, graph, node, ttl, model, seen, run}` | `SETEX graph:<graph_id>:<cid>` (MsgPack bytes, native expiry) |
| `v1.redis.retrieve.model` | headers `type=get`; body `{cid, graph}` → record, or empty map when absent/expired | `GETDEL graph:<graph_id>:<cid>` (atomic consume) |

Both functions are ordinary composable functions registered by `@PreLoad` — **include this
jar on the classpath of a graph application (e.g. the `minigraph-playground` example app)
and they register automatically**; point the graph's `suspend`/`resume` nodes at them
through the `task` property:

```text
create node suspend
with type Suspend
with properties
purpose=Persist workflow state to the external state store
skill=graph.suspend
task=v1.redis.persist.model
ttl=2d
```

## Behavior

- **Durability ack**: the persist function replies only after Redis accepts the SETEX —
  the `graph.suspend` skill treats anything but 2xx as a failed suspension.
- **Consume-on-retrieve**: the record is removed atomically on retrieval, so a duplicate
  resume request (a double click, a retried message) cannot execute the continuation twice
  — via native `GETDEL` on Redis 6.2+, or one equally atomic script that pairs `GET` with
  `DEL` on older servers (detected once per connection from `INFO server`).
- **Expiry is native**: the `ttl` from the suspend node becomes the Redis key TTL — no
  sweeper. An expired record simply reads as absent, which the resume skill treats as a
  fresh transaction.
- **Scoped by graph + cid**: the key is `graph:<graph_id>:<cid>`, so the same business
  correlation ID suspends independently in each domain's graph and in each subgraph (an
  orchestrating parent and its subgraph paths never collide), and a resume only ever sees
  records written by its own graph.
- **Cross-instance by design**: any application instance sharing the same Redis can resume
  a workflow suspended by another.
- **A regular Redis or a Redis Cluster**: the store connects through the shared
  `redis-connection` module, as the cache, sync-over-async and the deployment store do. With
  `redis.cluster.detect=auto`, the default, it asks the server which one it is. Every operation
  is one command on one key, so on a cluster the client sends it to the node that owns the
  key's slot; the records of one graph are spread over the shards.
- **Lazy connection**: the app boots normally without Redis; the first persist/retrieve
  connects (and fails loudly if Redis is unreachable, and the next one tries again). Once open,
  the connection reconnects after an outage and is reset when it stops answering.

## Configuration

The plain `redis.*` keys of the shared `redis-connection` module - the ones the distributed
cache reads, and the ones `soa.redis.*` and `graph.hot.redis.*` fall back to - so an application
configures Redis once (all support `${ENV_VAR:default}` substitution):

```properties
redis.host=127.0.0.1
redis.port=6379
redis.username=${REDIS_USERNAME:}
redis.password=${REDIS_PASSWORD:}
redis.ssl=false
redis.database=0                      # a regular Redis only; a cluster is database 0
redis.timeout.ms=5000
redis.cluster.detect=auto             # auto = ask the server at the first connection; else the boolean below
redis.cluster.mode=false              # true = cluster, false = regular Redis (when detect is not auto)
redis.cluster.nodes=                  # cluster seeds host:port,host:port (blank = redis.host:redis.port)
```

For a regular Redis with replicas, `redis.host` is the address that follows the primary - a
managed service's primary endpoint. For a Redis Cluster one seed is enough - a managed
service's configuration endpoint - and the client finds the shards from it.

Worker instances default to 50 per function and are ops-tunable via
`worker.instances.v1.redis.persist.model` / `worker.instances.v1.redis.retrieve.model`.

## Custom stores

Any composable function honoring the same put/get contract can replace this module —
implement your own for PostgreSQL, DynamoDB, MongoDB, etc., and name its route in the
node's `task` property. If the store has no native TTL, implement record expiry yourself.
The engine's unit tests ship the smallest possible reference implementation (a temp-file
store). Tests here use embedded Redis (a real `redis-server` binary — no Docker; on an Apple
Silicon Mac it needs Homebrew's OpenSSL 3, see the
[platform prerequisites](../../helpers/redis-standalone/README.md#platform-prerequisites) of
`redis-standalone`) on port 16380.
