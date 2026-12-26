---
title: Configuration Reference
summary: Exhaustive listing of application.properties / application.yml configuration keys.
layer: reference
audience: [developer, reference]
keywords: [configuration, application.properties, application.yml, settings, reference]
---

# Configuration Reference

*Reference: All application.properties and application.yml configuration keys for Mercury Composable.*

> **At a glance**
>
> - **What** — every `application.properties` / `application.yml` key supported by the framework
>   and its optional modules, with type, default, and description.
> - **Why it matters** — configuration is how you tune ports, threading, security, and module
>   behavior without touching code.
> - **For** developers and operators configuring and deploying applications.

Mercury Composable applications are configured through `application.properties` (or the
equivalent `application.yml`). This page is the exhaustive reference for every configuration
key supported by the framework and its optional modules.

Properties are set in `src/main/resources/application.properties` and can be overridden with
JVM system properties (`-Dkey=value`), which the config reader checks first. Environment
variables enter through `${ENV_VAR:default}` substitution inside values - a system property's
value included, so `-Dkey='${ENV_VAR}'` keeps a credential out of the process list and resolves
it inside the application (and additionally through Spring Boot's own resolution order in
`rest-spring-4` apps). When both
`application.properties` and `application.yml` are present, they are merged and **`.yml`
values win** for overlapping keys (`application.yml` is merged last).

> **Tip**: In `application.yml`, dots in property names become nested YAML keys.
> For example, `rest.server.port=8100` becomes:
> ```yaml
> rest:
>   server:
>     port: 8100
> ```

## Naming a key: a value or other keys, never both {#key-names}

Configuration names are hierarchical. The reader builds one tree from every file - the dotted names of a
`.properties` file are set into the same nested structure as the keys of a YAML file - so a key holds a value or
it holds other keys, never both. A key that is set *under* a key that holds a value replaces that value:

| In a configuration file | What the application reads |
|:---|:---|
| `feature.x=true` | `feature.x` is `true` |
| `feature.x=true` and `feature.x.limit=5` | `feature.x` is the group that holds `limit`; the value `true` is gone |

Name the second key beside the first and not under it - `feature.x` and `feature.limit` - or give the first a
name of its own inside the group, as `rest.server.ssl-enabled` stands beside `rest.server.ssl.cert` and
`rest.server.ssl.key`. This holds for the keys of this page and for the keys an application adds. A JVM system
property is read by its whole name before the files, so `-Dfeature.x.limit=5` does not replace a `feature.x` that
a file sets; do not rely on that for a key a configuration file may also set.

## Writing a YAML file: YAML 1.2.2 {#yaml-1-2-2}

Write every YAML file of an application - `application.yml`, `rest.yaml`, `flows.yaml`, a flow, and any
other file a `yaml.*` key names - to the [YAML 1.2.2 specification](https://yaml.org/spec/1.2.2/), and
do not use the additional syntax of YAML 1.1. This is the recommendation for developers and for the AI
assistants that write configuration with them.

YAML 1.2 dropped the forms of YAML 1.1 that let a value mean something other than what it shows, to be
compatible with JSON. The Rust engine reads YAML 1.2, and the Python and Node.js language packs do from
their next release. The Java engine's reader (SnakeYAML) is a YAML 1.1 reader and still accepts the older
forms, so a file that uses them reads one way in a Java application and another way in the other
runtimes. Its library does not change for the moment; following the recommendation is how one file means
the same everywhere.

| Write | Do not write | Why |
|:---|:---|:---|
| `true`, `false` | `yes`, `no`, `on`, `off` | Booleans in YAML 1.1 only: the Java engine reads `yes` as `true`, the other runtimes read the text `yes` |
| `10` | `010`, `0o10` | A leading zero is octal in YAML 1.1, so the Java engine reads `010` as 8; YAML 1.2 writes octal as `0o10`, which the Java engine reads as text |
| `16000` | `16_000` | An underscore in a number is YAML 1.1 only |
| `90` or `'1:30'` | `1:30` | Base 60 is YAML 1.1 only: the Java engine reads `1:30` as 90 |
| `5` | `0b101` | Binary is YAML 1.1 only |
| `'2026-11-30'` | `2026-11-30` | An unquoted date is a date in YAML 1.1 only: the Java engine makes a moment of it and writes it in the time zone of its JVM |
| each key written out | the merge key `<<` | Not part of YAML 1.2 |

Put quotes around any text that could be read as something else: `'yes'`, `'on'`, `'NO'`, `'010'`,
`'1:30'`, `'null'`, `'~'`, and `'1.0'` when it is a version. A number in hexadecimal (`0x1F`), with a
fraction (`1.5`) or with an exponent (`1e3`), and `null` or `~` for no value, read the same in every
runtime.

---

## Application Identity

### `application.name`

| Type | Default |
|------|---------|
| `String` | `application` |

Human-readable service name shown in the `/info` actuator response. Falls back to `spring.application.name` if set.

### `info.app.version`

| Type | Default |
|------|---------|
| `String` | — |

Application version string (e.g. `1.2.3`) shown in the `/info` actuator response.

### `info.app.description`

| Type | Default |
|------|---------|
| `String` | — |

Application description shown in the `/info` actuator response.

### `spring.application.name`

| Type | Default |
|------|---------|
| `String` | `application` |

Standard Spring Boot application name; used as a fallback for `application.name`.

---

## Server

### `api.origin`

| Type | Default |
|------|---------|
| `String` | `*` |

Value for the `Access-Control-Allow-Origin` CORS response header.

### `hsts.feature`

| Type | Default |
|------|---------|
| `boolean` | `true` |

Enable the `Strict-Transport-Security` response header (HSTS).

### `rest.server.port`

| Type | Default |
|------|---------|
| `int` | `8085` |

Listening port for the built-in reactive HTTP server.

### `rest.server.ssl-enabled`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Enable TLS on the reactive HTTP server. Requires `rest.server.ssl.cert` and `rest.server.ssl.key`.

### `rest.server.ssl.cert`

| Type | Default |
|------|---------|
| `String` (path) | — |

Path to a PEM-format X.509 certificate. Use `classpath://` or `file://` prefix. Required when `rest.server.ssl-enabled=true`.

### `rest.server.ssl.key`

| Type | Default |
|------|---------|
| `String` (path) | — |

Path to a PEM-format private key. Use `classpath://` or `file://` prefix. Required when `rest.server.ssl-enabled=true`.

### `server.port`

| Type | Default |
|------|---------|
| `int` | `8085` |

Fallback listening port used when `rest.server.port` is not set; also the Tomcat port under Spring Boot.

### `websocket.binary.size`

| Type | Default |
|------|---------|
| `int` | _(framework default)_ |

Maximum WebSocket binary message size in bytes.

### `websocket.idle.timeout`

| Type | Default |
|------|---------|
| `int` | `60` |

WebSocket idle connection timeout in seconds (floor 10): a connection with no traffic for this long is closed with
code 1003 ("Idle for N seconds"). The Playground web UI pings every 20 seconds to stay inside it, and the AI companion
broker does the same; a browser that throttles a background tab stops the pings, so that tab's session closes here.

### `websocket.server.port`

| Type | Default |
|------|---------|
| `int` | _(same as `rest.server.port`)_ |

Listening port for WebSocket connections. Defaults to `rest.server.port`.

---

## REST Automation

REST Automation enables declarative HTTP endpoint mapping via a YAML configuration file.
Set `rest.automation=true` and provide a `yaml.rest.automation` path to activate it. See
[REST Automation](rest-automation/index.md) for the full endpoint configuration syntax.

### `rest.automation`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Enable the REST Automation engine.

### `spring.mvc.static-path-pattern`

| Type | Default |
|------|---------|
| `String` | `/**` |

URL pattern for serving static resources (Spring MVC).

### `spring.web.resources.static-locations`

| Type | Default |
|------|---------|
| `String` (path) | — |

Spring Boot alias for `static.html.folder`; checked as a fallback.

### `static-content.filter.exclusion`

| Type | Default |
|------|---------|
| `String` (comma-sep) | — |

URL paths excluded from the static content filter.

### `static-content.filter.path`

| Type | Default |
|------|---------|
| `String` (comma-sep) | — |

URL prefixes that the static content filter applies to.

### `static-content.filter.service`

| Type | Default |
|------|---------|
| `String` | — |

Route name of a function that pre-processes matching static content requests.

### `static-content.no-cache-pages`

| Type | Default |
|------|---------|
| `String` (comma-sep) | — |

URL paths served with `Cache-Control: no-cache`.

### `static.html.folder`

| Type | Default |
|------|---------|
| `String` (path) | `classpath:/public` |

Location of static web content (HTML, CSS, JS, images).

### `yaml.rest.automation`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `classpath:/rest.yaml` |

Location(s) of REST endpoint configuration file(s). Multiple files are merged. A missing or
empty file degrades gracefully — a warning is logged, no endpoints are rendered, and startup
continues.

---

## Event Script / Flow Engine

Flow configuration files are compiled at startup. Each file lists one or more flow definitions
identified by `flow.id`. Multiple comma-separated paths are merged. See
[Event Script Syntax](event-script/syntax.md) for the full DSL reference.

### `max.model.array.size`

| Type | Default |
|------|---------|
| `int` | `1000` |

Maximum array index size for dynamic list variables in event script data models.

### `yaml.event.over.http`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `classpath:/event-over-http.yaml` |

Location(s) of the event-over-HTTP target mapping configuration.

### `yaml.flow.automation`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `classpath:/flows.yaml` |

Location(s) of Event Script flow definition files. A missing file degrades gracefully
(warning logged; no flows deployed), and a flow with structural violations is skipped with an
error log — startup continues in both cases. (A task-level data-mapping violation only omits
that task: the flow still deploys and fails at runtime when the missing task is reached.)

### `yaml.journal`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `classpath:/journal.yaml` |

Location(s) of the journal configuration (lists routes whose messages are recorded).

### `yaml.multicast`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `classpath:/multicast.yaml` |

Location(s) of the multicast route configuration. Multicast is a **local-JVM fan-out**: a message sent to a source route is automatically relayed to all listed target routes within the same in-memory event bus. Format: `multicast: [{source: "a.route", targets: ["b.route", "c.route"]}]`. Not the same as `PostOffice.broadcast()`, which is a distributed service-mesh operation.

---

## Knowledge Graph (MiniGraph)

### `graph.model.automation`

| Type | Default |
|------|---------|
| `String` (comma-sep manifest paths) | — |

Location of the graph deployment manifest (e.g. `classpath:/graphs.yaml`) listing the graph
model ids the CompileGraph gate compiles at startup; the manifest's own optional `location`
key (default `classpath:/graph`) says where the model JSON files live. Since 4.12.19 the property
accepts a comma-separated list of manifests, each carrying its own location, and when two manifests
list the same graph id the later manifest wins — its copy replaces the earlier one, and if that copy
is rejected the id is not executable (the `yaml.flow.automation` convention; a manifest that cannot
be loaded is skipped with a warning). When this property is absent, a warning is logged and **no
graphs are executable** — every `/api/graph/{graph-id}` call answers 404 ("compiled or 404",
ADR-0011). Like every property, a JVM system property overrides it for one run
(`java -Dgraph.model.automation='classpath:/graphs.yaml, file:/tmp/graph/deploy/graphs.yaml' -jar app.jar`):
the bundled manifest keeps its graphs, and a `file:/` manifest beside it deploys an exported graph
without a rebuild — the [rapid-prototyping path](knowledge-graph/ai-agent-guide.md#deploy-without-rebuild).
Only the ids the listed manifests name are executable.

**Packaged sets (ADR-0027).** Beside its `graphs`, a manifest may list `sets` — graph sets packed as
`<set>.pack` ([the canonical package](canonical-package-format.md#graph-sets)), read from the manifest's
`location` — and must then name an `unpack` folder: a `file:/` location the application can write, where the
loader writes every graph of a set as `<unpack>/<graph-id>.json` before the gate reads it. A `classpath:` value,
the Playground's temp folder (`location.graph.temp`) or a folder inside it, the hot deployment folder
(`location.graph.deploy`, below) or a folder inside or above it, and a folder another manifest already uses are refused:
`sets` need a writable `unpack` folder of their own, and without one the manifest's sets are skipped with an ERROR while
its loose graphs still compile. A graph set deployed to the running engine (hot deployment, `graph.hot.deploy`) is not
listed in any manifest: the hot folder's own records are its allowlist, and a configured manifest owns its ids and one hot-deployed set owns an id — a set that carries a
bundled graph's id, or an id another hot-deployed set holds, is refused with 409 and the owner named.

```yaml
graphs:
  - 'tutorial-1'
location: 'classpath:/graph'          # where <graph-id>.json AND <set>.pack are read from

sets:
  - 'settlement'                      # <location>/settlement.pack
unpack: 'file:/opt/graphs/unpacked'   # required with sets: file:/ only, read-write, one manifest per folder
```

At startup each set is read strictly and its names are checked before any path is built — every entry is
`<graph-id>.json`, the root node is named after its id, an optional `graph_id` names one of the entries — so a set
with a crafted entry name is rejected before any file is written. Its graphs are then unpacked and pass the gate
like any deployed graph, and a set registers all of its graphs or none: one rejected graph leaves none of its set
executable, and the ERROR names every failure. A manifest's sets compile right after its own graphs, in the order
listed, and the precedence rule above holds across sets — a later copy in compile order owns a duplicate id, and
a duplicate that involves a set is logged as an ERROR (between loose manifests it stays a warning). The loader
writes a generated manifest, `<unpack>/graphs.yaml`, listing the graphs it deployed and every file it wrote, so
the next start removes a graph a new version of the set no longer holds and touches no other file; the generated
manifest is the implicit next entry of the automation list — logged at every start, never added to the property —
which is why `list graphs` shows a set's graphs with their set and version (`tutorial-1 (set settlement, version
1.0.0)`) and `import graph from <id>` finds the unpacked copy. The startup log reads `Deployed set settlement
(version 1.0.0) from file:/... - 2 graphs into file:/opt/graphs/unpacked`; a set that cannot be read (a missing
or non-canonical file) is skipped with an ERROR and the other sets still deploy. The graph packager and the
Playground's **Graph set packaging** panel write the file; a deployment is still a restart.

### `graph.schema.validator` {#graph-schema-validator}

| Type | Default |
|------|---------|
| `String` (route name) | `graph.schema.validator` |

The function both walkers call for the **assumed validation step** of [the graph
contract](knowledge-graph/graph-contract.md#validation): when a root node carries a `schema`
property, the executor and the Playground's traveler send `{body, header, schema}` to this route as
the first thing at the root on every run, before the root's own skill, and stage a failure under the
root as the standard task error path (HTTP 400 with every violation, or the root's `exception=`
handler). The default is the built-in validator of the closed OpenAPI 3.0 subset; a substitute names
another function with the same contract — `{valid: true}` on success, a 400 whose error is the
violation message on failure — for an installation that wants a different vocabulary or an audit hook.
Nothing is written into the graph for the step, so a substitute applies to every graph of the
application at once.

### `big.decimal.precision` {#big-decimal-precision}

| Type | Default |
|------|---------|
| `int` (0 to 1000) | `6` |

The most decimal places a `graph.math` [`DECIMAL` statement](knowledge-graph/skills-reference.md#math-decimal)
result may carry when its node sets no `precision` of its own. A result with more decimal places is rounded
`HALF_UP` to the limit; one with fewer keeps its computed scale, so the setting never pads a result. The limit
applies to each statement's result, not to the arithmetic inside the expression (a non-terminating quotient
keeps its 34 significant digits until the statement ends). A node overrides it with `precision=<n>` in the same
range. The setting exists so that inputs from several sources, each with its own number of decimal places,
leave every result under one rounding policy ([ADR-0034](../arch-decisions/ADR.md#adr-0034)). A value outside
the range or not a whole number fails the first `DECIMAL` statement with an error naming the key. The
`f:decimal*` plugins of Event Script are not affected; `f:decimalRound` states their rounding.

### `location.graph.temp`

| Type | Default |
|------|---------|
| `String` (local path) | `/tmp/graph` |

Where the Playground's `export graph` command writes model JSON. Must be a local filesystem
path (read/write requirement): either a plain path (`/tmp/graph`) or the `file:` form the tutorials
use (`location.graph.temp=file:/tmp/graph` — the prefix is stripped). A `classpath:` location is
rejected with an error and the default is used instead.

### `location.graph.deploy`

| Type | Default |
|------|---------|
| `String` (`file:/` path) | `file:/tmp/deploy` |

The hot deployment folder (RFC-0017): where a graph set deployed to the *running* engine lives — per set, the package
`<id>.pack`, one `<graph-id>.json` per graph, and the engine-written record `<id>.deployed.yaml` (set, version, SHA-256,
time, graphs, files). It must be a `file:/` folder the application can write, outside the Playground's temp folder
(`location.graph.temp`) and outside every manifest's `unpack` folder - a folder that meets the temp folder, or that the
application cannot write, turns hot deployment off for the run with an ERROR and the entries answer 503, while one that
meets a manifest's `unpack` folder refuses that manifest's sets at startup with an ERROR, since the hot folder is
configured first; mount it as a persistent volume to survive a
restart, since at startup the engine re-registers every set whose record the folder holds, from the bytes the record's
digest vouches for, through the same gate as a bundled graph. The records are the allowlist: a package copied into the
folder by hand is ignored with a WARN, so the deploy entry is the only door at run time as the manifest is at startup.
Read only when `graph.hot.deploy` is on. On a developer's machine `/tmp` is cleared at reboot,
so point the key at a folder under the home directory when a deployment should outlive one.

Every instance over the same folder converges on demand, with no poll: a registry lookup for a hot-deployed graph reads
its set's record and reconciles the set when the record changed or is gone, and a lookup for an unknown id checks whether
a record of that name exists — a set is registered, replaced or removed as a unit, in one swap, so a run never sees half of it. Real time is the volume's: a network
volume with attribute caching shows a change after its cache window.

A folder that every instance mounts is the folder mode, which suits local development and tests. For production the
recommendation is a deployment store (`graph.hot.store=redis`, below): this folder is then an instance's own working
copy, and no volume is mounted for it.

### `graph.hot.deploy`

| Type | Default |
|------|---------|
| `boolean` | `false` |

The one switch of hot deployment: on, a graph set may be deployed to the running engine and removed from it. It
registers three entries and makes the engine read the hot folder at startup and on demand:

- `POST /api/graph-set/deploy` — a certified graph set (`<set>.pack`, named after its one main graph) sent as
  `application/octet-stream`, an optional `X-Graph-Set-SHA256` header checked against the bytes, the set read strictly,
  every graph through the deployment gate, registered all or none in one swap;
- `POST /api/graph-set/undeploy/{graph-id}` — the set named by its main graph leaves the registry in one swap, its
  record is deleted first and then its files. A bundled graph is never undeployed this way (404): removing one is a
  rebuild;
- `GET /api/graph-set/deployed` — the deployed sets, with a status per set.

With a deployment store (`graph.hot.store`, below) a fourth entry is served, `POST /api/graph-set/sync`, which
makes every instance of the application equal to the store.

Off, the functions do not register, REST automation skips their entries at startup
(`Skip [POST] /api/graph-set/deploy - Service deploy.graph.set not available` in the log) and the URLs answer 404 as
any unknown path does, and the engine behaves exactly as before. 503 is the answer of a deploy, an undeploy and the
list when the switch is on but the engine turned hot deployment off for the run; the message names the key and the
reason - a folder that is refused (`location.graph.deploy`, above), or a durable copy that is not there
(`graph.hot.store`, below). One artifact ships; the installation decides per
environment (`-Dgraph.hot.deploy=true`). The Playground's packaging panel has a Deploy view for dev mode, and the starter
template's `scripts/deploy-graph-set.mjs` and `undeploy-graph-set.mjs` serve an engine without the Playground; with a
deployment store the view has a Sync action, and the deploy script's `--folder` seeds the store from a folder of
packages and its `--sync` posts the sync.

### `graph.hot.undeploy`

**Retired.** Through 4.12.33 it was a second switch, which registered the undeploy entry. `graph.hot.deploy` is now
the one switch for deploy, undeploy and the list, and this key decides nothing. A configuration that still sets it
gets a WARN at startup that names the one switch and says what the run does:

| Settings through 4.12.33 | Now |
|---|---|
| deploy `true`, undeploy `true` | unchanged |
| deploy `true`, undeploy `false` | the undeploy entry is served |
| deploy `false`, undeploy `true` | hot deployment is off: no hot-deployed set is served, and none can be removed |
| both `false` | unchanged |

The third row was a frozen release with an emergency exit: nothing new entered, and a removal was one request away.
An installation that wants it turns `graph.hot.deploy` on and refuses the deploy path at its gateway. Remove the key
from the configuration in every case.

### `graph.hot.store`

| Type | Default |
|------|---------|
| `String` (`folder` or `redis`) | `folder` |

The durable copy of the hot-deployed sets, read when `graph.hot.deploy` is on. `folder` is the hot folder
(`location.graph.deploy`): every instance of the application mounts the same one, and a restart re-registers from it.
`redis` is a deployment store, which holds the sets' records and packages in place of the folder and announces every
change to the instances; the folder then is each instance's own working copy. The engine ships no store: one is
installed by an extension, `minigraph-deploy-redis` for this value. With `redis` and no such extension on the
classpath, or with any other value, the engine turns hot deployment off for the run with an ERROR that says which,
and a deploy, an undeploy and the list answer 503 with the same reason. The value is read without regard to case.

**Which value to use.** `folder` is for local development and for tests: one engine and one folder, with nothing
else to run, which is why it is the default. **`redis` is the recommendation for production.** It follows the
cloud-native principle that a pod's local storage is ephemeral: the folder of `location.graph.deploy` is then an
instance's own working copy, which it may lose, and the installation needs no network file system and no shared
persistent volume.

**With `redis`** (the `minigraph-deploy-redis` extension, which builds on `redis-connection`):

- The store is two Redis hashes that never expire and a third for ownership, in one hash slot of a Redis Cluster:
  `graphset:{<namespace>}:records` (set name to the set's record), `graphset:{<namespace>}:packs` (set name to the
  package's bytes) and `graphset:{<namespace>}:owners` (graph id to the set that owns it). A deployment or an
  undeployment is one script: it writes or removes the package and the record and publishes the event, so no
  change is left unannounced.
- Every change is published on the channel `graphset:{<namespace>}:events` with its operation - `add`, `update`,
  `delete` or `sync` - and each instance confirms the operation against the store before it acts. An instance
  subscribes until it is subscribed, and reconciles whenever its subscription is established: it loads what it
  lacks or runs at another version, and it never removes. `delete` and `sync` are the two removals.
- A request for a graph reads nothing from the store. Until an instance has read the store for the first time,
  an unknown graph id answers 503 and not 404; a bundled graph is served throughout.
- When Redis cannot be reached, a deploy, an undeploy, the list and a sync answer 503 with the reason, and the
  instance keeps serving what it has.
- `POST /api/graph-set/sync` is the administrator's command: every instance loads as its own reconcile does and
  removes every hot-deployed set the store holds no record of. Read `GET /api/graph-set/deployed` first, since
  the list is what a sync enforces.
- The extension registers the health function `graph.deployment.health`. Name it in
  `optional.health.dependencies`, so that a Redis outage is reported and does not fail `/health`: it reports an
  instance that is not subscribed, one that has not finished the reconcile after its subscription, and one that
  differs from the store.

This Redis is the system of record for the deployments: it must persist, and it must not evict a key that has no
expiry (an `allkeys-*` eviction policy does). The procedures, what happens when Redis is not there, and the design
rules that are declared rather than enforced are in the
[AI agent guide](knowledge-graph/ai-agent-guide.md#deployment-store); the health function's answers are in the
[actuator guide](actuators-and-http-client.md#graph-deployment-health).

### `graph.hot.namespace`

| Type | Default |
|------|---------|
| `String` | the application's name (`application.name`, or `spring.application.name`) |

The scope of the store's keys and channel, read with `graph.hot.store=redis`: the `<namespace>` of
`graphset:{<namespace>}:records`. The instances of one application share one namespace, and two graph applications
on one Redis do not deploy each other's sets. A name without a brace or a blank; with any other value no store is
installed, with an ERROR.

### `graph.hot.redis.*`

The connection of the deployment store, read with `graph.hot.store=redis`: `graph.hot.redis.host`,
`graph.hot.redis.port`, `graph.hot.redis.username`, `graph.hot.redis.password`, `graph.hot.redis.ssl`,
`graph.hot.redis.database`, `graph.hot.redis.timeout.ms`, `graph.hot.redis.cluster.detect`,
`graph.hot.redis.cluster.mode` and `graph.hot.redis.cluster.nodes` - the same keys, types and defaults as
[`soa.redis.*`](#sync-over-async). Each key falls back to its un-prefixed `redis.*` form when it is absent, so an
application that already configures Redis configures nothing more. The settings are read when a connection is
opened, not when the application starts, so a credential that the application publishes after its start is used.

### `graph.hot.throttle`

| Type | Default |
|------|---------|
| `long` (milliseconds) | `0` |

The least time between two reads of one set's record on the lookup path. At the default the record is read at every
lookup for a hot-deployed or unknown id (one small read; a manifest's graph pays nothing); on a volume where a metadata
read is a network round trip and a hot-deployed graph is busy, a few hundred milliseconds bounds the cost, at the price
of seeing another instance's change that much later.

Named `graph.hot.deploy.throttle` through 4.12.33. That name lay under the `graph.hot.deploy` switch, so in a
configuration file it replaced the switch's value and turned hot deploy off, with no line that said why
([*Naming a key*](#key-names)). A key set under the switch is now reported at startup with an ERROR that names the
switch and the key. The old name is still read where it never had that effect, as a system property
(`-Dgraph.hot.deploy.throttle=...`), with a WARN.

### `graph.traversal.log`

| Type | Default |
|------|---------|
| `boolean` | `true` |

Stepwise traversal logging for deployed graph execution (`graph.executor`) — the same trail
the Playground dry-run prints to its console, emitted as INFO **structured records**
(`log.info("{}", map)`). Each record carries three keys: `text` — the traveler-style
message (`Walk to {node}`, `Executed {node} with skill {skill} in {time} ms`,
`Graph traversal completed in {time} ms`, or `Graph traversal aborted: {reason}`),
`graph` — the graph id, and `id` — the run's **trace id** (fallback: the flow instance id
when tracing is off), so an OpenTelemetry dashboard can join these app-log lines with the
exported spans and metrics. The reason of an aborted traversal is the status and the error
text (`status=409, error=the order is closed`). A structured error body is a payload, so
the record names it by its kind and size (`status=422, error body not written (a map of 2
keys)`); the caller receives it as before. With `log.format=json` or `compact` the record renders as a
nested structure that log-analytics platforms (Dynatrace, Splunk, ...) index as
key-values; in plain `text` format the map prints as its string form. Note that the
executor deliberately runs as a `@ZeroTracing` interceptor (the trace is captured once
from the initiating event, not re-spanned per node), so its worker thread holds no trace
bracket and the app-context-log `context` block does **not** accompany these lines in any
format — the record's `id` key is the correlation surface. On by default; set it to
`false` (for example with the runtime override `-Dgraph.traversal.log=false`) to reduce
log volume on busy installations.

### `fetcher.mask.extra.headers` {#fetcher-mask-extra-headers}

| Type | Default |
|------|---------|
| `String` (comma-separated header names) | *(empty)* |

Header names that the API fetcher's two header logs mask beside the four they always mask. The built-in fetch
features `log-request-headers` and `log-response-headers` save a provider's request and response headers into the
fetcher node's `header` section, and write `***` in place of the value of `Authorization`, `Proxy-Authorization`,
`Cookie` and `Set-Cookie`. This parameter adds names to those four
(`fetcher.mask.extra.headers=X-Api-Key, X-Session-Token`): each name is trimmed, an empty item is ignored, and a
name is compared as a whole name, in any case. It takes none of the four out. The entry keeps the header's name, so
the log shows that the header was there. Read once, with the application configuration. A best effort for the names
it knows ([credentials](knowledge-graph/skills-reference.md#credentials)).

---

### `return.path.routes` {#return-path-routes}

| Type | Default |
|------|---------|
| `String` (comma-separated route names) | none |

The routes a caller may name as its `x-return-path` (RFC-0011): the graph engine sends a run's progress events and
its final result to a caller's route only when this list declares it. An entry that ends with `*` matches a route
prefix (`order.status.*` matches `order.status.kafka`, not `order.status` itself or `order.statuses`); any other
entry matches one route exactly - the rule `invocation.observer.include` applies to route names. A bare `*`, a `*`
anywhere but at the end, and an entry whose fixed part is not a valid route name are refused at startup, each
logged by name, and declare nothing.

```properties
return.path.routes=order.status.*, progress.relay, kafka.progress.publisher
```

### `graph.websocket.enabled` {#graph-websocket-enabled}

| Type | Default |
|------|---------|
| `boolean` | `false` |

Turns on the WebSocket entry for a watched graph run, `/ws/graph-run/{graph_id}`: the session's first text frame
(`{"header": {...}, "body": {...}}`) starts the run, and its progress events and result come back as text frames
before the session closes. Off by default, because a WebSocket path is outside the REST automation and its
authentication: an application that turns it on puts it behind a gateway that authenticates the upgrade request.

### `graph.websocket.ttl`

| Type | Default |
|------|---------|
| duration | `30m` |

The TTL of a graph run started from the WebSocket entry.

### `playground.panel.name` {#playground-panel-name}

| Type | Default |
|------|---------|
| `String` | none - the panel shows `Minigraph Playground` |

Renames the Minigraph Playground panel, the heading in its top-left corner. It applies in dev mode (`app.env=dev`),
where the web application shows the Playground; the browser tab's title and the JSON-Path playground keep theirs. A
blank value keeps the default. Set it in `application.properties` or on the command line,
`-Dplayground.panel.name='My Awesome Dev Dashboard'`. The engine reports the name to the web application in its answer
to `GET /api/ui/config`, and the web application shows it, as text, in place of its built-in title.

### `inbox.ui.enabled` {#inbox-ui-enabled}

| Type | Default |
|------|---------|
| `boolean` | `false` |

Offers the Inbox page - the page of the [ask-a-person protocol](ask-a-person-protocol.md)'s Inbox dashboard, at
`/inbox` - in an application that depends on `minigraph-playground-engine`, in dev mode and outside it. With `true`
the engine names `inbox` among the modules of `GET /api/ui/config`, so that the web application shows the page, and
registers the relay: the functions `relay.inbox.*`, which forward the page's calls under `/api/inbox/` to the
dashboard's functions and return each reply as it came. For any other value, and for none, the functions do not
register, their `rest.yaml` entries are skipped with a warning at start-up, and the calls answer 404.

The dashboard runs in a language pack, and the engine reaches each of its functions through
[`yaml.event.over.http`](#yamleventoverhttp): the routes `inbox.config`, `inbox.messages`, `inbox.message`,
`inbox.events`, `inbox.answer`, `inbox.comment`, `inbox.transcripts` and `inbox.transcript`, each mapped to the
dashboard's event endpoint. A route that the map does not name answers 503 with the route's name. The application's
`rest.yaml` carries one entry for each call, with the dashboard's function behind `relay.` - `relay.inbox.messages`
for `GET /api/inbox/messages` - the `stream: true` entry of `GET /api/inbox/events`, and two entries that bind
`get.index.html` to `/inbox` and `/inbox/*`. The Playground example (`examples/minigraph-playground`) has all of it.
The relay reads no header: the dashboard resolves who is at the page from each request
([Inbox Dashboard API](inbox-dashboard-api.md#who-is-at-the-page)).

## Component Scanning & Startup

### `modules.autostart`

| Type | Default |
|------|---------|
| `String` (comma-sep or YAML list) | — |

Route names or `flow://<flow-id>` identifiers to activate at startup without an inbound request.

### `spring.component.scan`

| Type | Default |
|------|---------|
| `String` | — |

Package for Spring Boot component scanning; used alongside `web.component.scan` when running with `rest-spring-4`.

### `web.component.scan`

| Type | Default |
|------|---------|
| `String` (comma-sep packages) | — |

Java packages to scan for `@PreLoad`, `@MainApplication`, `@BeforeApplication`, and `@WebSocketService` annotations.

### `yaml.preload.override`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | — |

YAML file(s) that override `@PreLoad` annotation settings (route name, instance count) without recompiling.

---

## Threading & Performance

By default all functions run on Java 21 virtual threads — this is the platform's
**sync-over-async contract**: blocking-style code (a `PostOffice` request, a
`future.get()`) suspends only its virtual thread and releases the carrier, so
sequential code performs like reactive with none of the ceremony. Use `@KernelThreadRunner` to pin a
function to the kernel thread pool for blocking-I/O operations that are incompatible with
virtual threads.

### `elastic.queue.segment.size.bytes`

| Type | Default |
|------|---------|
| `long` | `16777216` (16 MB) |

Size of each spill segment file in the ElasticQueue overflow buffer. The buffer holds the first 20 events per route in memory and spills the overflow to a per-route sequence of append-only segment files under [`transient.data.store`](#transientdatastore); a segment is deleted as soon as it is fully read. Larger segments mean fewer file rolls and fewer deletes; smaller segments reclaim disk sooner under a long backlog. Rarely needs changing.

> **Tip: the spill directory may be put on tmpfs.** Spill I/O is transient — nothing in the buffer survives a restart — so durability buys nothing here. The one latency blemish measured for the file store is a rare OS dirty-page-flush outlier, which a memory-backed filesystem removes entirely. The spill directory is [`transient.data.store`](#transientdatastore) (default `/tmp/reactive`), not the JVM temp directory, so `-Djava.io.tmpdir` does not move it: on Linux, set `transient.data.store` to a directory on a tmpfs mount (`transient.data.store=/dev/shm/mercury`, or `-Dtransient.data.store=/dev/shm/mercury` for one environment). **A tmpfs is memory:** what the queue spills there counts against the host's memory, and in a container against the container's memory limit, so size the mount for your worst-case backlog and keep the directory on disk where a backlog can be large - an application that receives bulk work faster than a route absorbs it, for example.

### `elastic.queue.dispatch.mailbox.size`

| Type | Default |
|------|---------|
| `int` | `1024` |

The number of events waiting in a route's dispatch mailbox above which the route logs a warning. The Vert.x event loop hands each event for a route to that route's mailbox and returns, and a per-route virtual thread takes the events from it, running the state machine and the blocking spill I/O off the loop. The mailbox has no limit: the routes of an application share one event-loop thread, so the event loop never waits for a route ([ADR-0041](../arch-decisions/ADR.md#adr-0041)), and a route that cannot keep up holds its own events while the other routes are served. A route whose mailbox holds more events than this value logs `<route> dispatch mailbox holds <n> events`, once a minute at most: it receives events faster than it can forward or spill them. Those events are in memory until then, and nothing slows the sender, so a sender of bulk work asks for a reply and awaits it (`po.request`, or a flow's task) with a bounded number of requests in flight. Floored at the 20-event memory buffer size. In releases up to 4.12.32 the value was the mailbox's capacity, and a full mailbox held the event loop.

### `kernel.thread.pool`

| Type | Default |
|------|---------|
| `int` | `100` |

Size of the kernel thread pool for `@KernelThreadRunner` functions. The framework enforces a minimum of 32; there is no hard maximum, but ~200 is advisory — a JVM can rarely sustain more than ~250 kernel threads.

### `worker.instances.<route>`

| Type | Default |
|------|---------|
| `int` | _(from `@PreLoad`)_ |

Override the concurrency instance count of a function whose `@PreLoad` declares this key as its
`envInstances` parameter. Declared instance counts are rules of thumb — this key is what lets an
operations team tune a function's concurrency in QA and Perf environments before promoting to
Production, without a rebuild. The built-ins below all follow the `worker.instances.<route>`
naming convention; your own functions opt in the same way, e.g.
`@PreLoad(route="my.service", instances=50, envInstances="worker.instances.my.service")`.
To override the instance count of a function that does not declare `envInstances`, use
[`yaml.preload.override`](#yamlpreloadoverride) instead.

### `worker.instances.actuator.services`

| Type | Default |
|------|---------|
| `int` | `5` |

One knob for the whole actuator family — `actuator.services` and its aliases
(`info.actuator.service`, `routes.actuator.service`, `env.actuator.service`,
`health.actuator.service`, `liveness.actuator.service`, `lib.actuator.service`) share a
single worker pool size.

### `worker.instances.http.flow.adapter`

| Type | Default |
|------|---------|
| `int` | `200` |

Instance count for the built-in `http.flow.adapter` (Event Script's HTTP-to-flow adapter).

### `worker.instances.no.op`

| Type | Default |
|------|---------|
| `int` | `500` |

Instance count for the built-in `no.op` placeholder function.

### `worker.instances.resilience.handler`

| Type | Default |
|------|---------|
| `int` | `500` |

Instance count for the built-in `resilience.handler`.

### `worker.instances.simple.exception.handler`

| Type | Default |
|------|---------|
| `int` | `250` |

Instance count for the built-in `simple.exception.handler`.

> Keys keep the route's dots as-is: a function declared with
> `envInstances = "worker.instances.v1.get.profile"` is tuned by `worker.instances.v1.get.profile=100`.

---

## HTTP Client

### `async.http.temp`

| Type | Default |
|------|---------|
| `String` (path) | `/tmp/async-http-temp` |

Temporary folder used to buffer large async HTTP response bodies.

### `http.client.connection.timeout`

| Type | Default |
|------|---------|
| `int` (ms) | `5000` |

Connection timeout in milliseconds for the built-in async HTTP client.

### `oversize.http.response.header`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Lets the built-in async HTTP client (`async.http.request`) accept a response whose headers total up to 16 KB,
where the default limit is 8 KB (Netty's). Without it, a downstream API that answers with larger headers
fails the call before the body is read, with a decoder error saying the header is larger than 8192 bytes.
The switch applies to every downstream call the application makes, not per target, so turn it on only for
the service that needs it and measure its headers first; the request headers the application itself serves
are governed by the REST server, not by this key. Added in v4.3.61 for a third-party service that returns
headers above 8 KB.

### `event.over.http.format`

| Type | Default |
|------|---------|
| `String` | `standard` |

Serialization format for outbound [Event over HTTP](event-over-http.md) calls: `standard`
(the language-neutral [wire format](event-envelope-wire-format.md), interoperable with the
Rust implementation and future ports) or `compact` (the classic single-character-key
format — a fallback for peers on older versions). Inbound decoding always accepts both
formats automatically, and the `/api/event` service replies in the requester's format.
Overridable per call (or per target in `yaml.event.over.http`) with the
`x-event-format` header.

---

## Distributed Tracing & Observability {#observability}

See the [Observability guide](observability.md) for the tracing design and OpenTelemetry/OTLP export; the keys
below tune it. The `otel.*` keys are read by the `opentelemetry-forwarder` extension.

### `app.log.context`

| Type | Default |
|------|---------|
| `boolean` | `true` |

Turns the [application log context](observability.md#log-context) on or off. When on (the default), the
structured JSON appenders (`log.format=json` or `compact`) stamp a `context` block — correlation id,
trace/span ids, service name — into every log line a traced function emits, using the built-in
`default-log-context.yaml` template. Provide your own `app-log-context.yaml` on the classpath to replace
the template, or set this key to `false` to opt out. A UTC timestamp is
[added automatically](observability.md#log-context-utc) whether or not your template asks for one — you do
not configure it.

### `log.format`

| Type | Default |
|------|---------|
| `String` | `text` |

Application log output format: `text` (human-readable), `compact`, or `json`.

### `show.application.properties`

| Type | Default |
|------|---------|
| `String` (comma-sep list) | — |

Application property keys to expose via the `/env` actuator endpoint.

### `show.env.variables`

| Type | Default |
|------|---------|
| `String` (comma-sep list) | — |

Environment variable names to expose via the `/env` actuator endpoint.

### `skip.rpc.tracing`

| Type | Default |
|------|---------|
| `String` (comma-sep list) | `async.http.request` |

Route names whose RPC calls produce no caller-side `round_trip` trace record - an RPC to a listed route folds into
the calling function's span. A callback-mode execution of a listed route (the Event-over-HTTP stream relay's
client leg) still records its own span; see [Observability](observability.md#edge-span).

### `stack.trace.transport.size`

| Type | Default |
|------|---------|
| `int` | `10` |

Maximum stack-trace lines embedded in an `EventEnvelope` when an exception occurs.

### `http.correlation.id.header`

| Type | Default |
|------|---------|
| `String` | `X-Correlation-Id` |

HTTP header carrying the business correlation-id (enterprise-specific; case-insensitive on inbound). Captured at the edge and preserved end-to-end — exposed to flows as `model.cid` and to functions via `PostOffice.getMyCorrelationId()`. A fresh dash-less UUID is generated when the header is absent, and the resolved value is **echoed on every HTTP response** under the same header name so an edge caller can correlate without parsing the body (a response header of the same name set by the function takes precedence). Overridable per endpoint with `correlation.id.header` in a rest.yaml entry (impedance matching for a legacy caller).

### `http.trace.id.header`

| Type | Default |
|------|---------|
| `String` | `X-Trace-Id` |

HTTP header recognized (inbound, when no W3C `traceparent` is present) and emitted (outbound by the async HTTP client) as the trace-id. A well-formed `traceparent` always takes precedence inbound. When neither is present, REST automation continues the trace context of an APM agent already tracing the request (a [live invocation observer](observability.md#live-tracing)), else it generates a fresh trace id. Overridable per endpoint with `trace.id.header` in a rest.yaml entry.

### `http.traceparent.header`

| Type | Default |
|------|---------|
| `String` | `traceparent` |

HTTP header name carrying the **W3C trace context** (the full `traceparent` value: trace-id, parent span-id and flags). When customized, outbound HTTP calls (the async HTTP client and Event-over-HTTP) stamp the same W3C value under **both** names. Inbound, the **standard `traceparent` always wins** — the custom name is read only when the standard header is absent: a well-formed standard traceparent means the caller already speaks W3C/OTel, so a proprietary header alongside it is residual and safely ignored. Overridable per endpoint with `traceparent.header` in a rest.yaml entry.

> **Our position: use the standard.** `traceparent` is the W3C Trace Context header that
> OpenTelemetry and the wider observability ecosystem interoperate on, and the framework
> implements it as the default with zero configuration. This optional setting exists for
> **backward compatibility with legacy systems only** — an intermediary (typically an API
> gateway with a header allow-list) or an upstream convention that cannot be fixed promptly.
> **Departure from the standard is discouraged:** a renamed carrier is invisible to
> standards-compliant tooling (OpenTelemetry SDKs, service meshes, APM agents) and every
> participant must be configured alike. Treat a custom name as a temporary bridge, and plan
> the migration back to the standard header (e.g. fixing the gateway allow-list).

### `kafka.correlation.id.header`

| Type | Default |
|------|---------|
| `String` | `cid` |

Kafka message header carrying the business correlation-id (no cross-vendor standard exists for non-HTTP transport, so it is configurable). Read inbound by the Kafka Flow Adapter and written outbound by `simple.kafka.notification`; a fresh UUID is generated inbound when absent. Overridable per binding with `correlation.id.header` in a kafka-flow-adapter.yaml entry.

### `kafka.trace.id.header`

| Type | Default |
|------|---------|
| `String` | — |

Optional Kafka message header for the trace-id. Inbound: a fallback trace-id source when the upstream sends no W3C `traceparent` (which always takes precedence); without either, the flow adapter continues the trace context of an APM agent tracing the delivery (a [live invocation observer](observability.md#live-tracing)), else it generates a fresh trace id. Outbound: `simple.kafka.notification` stamps the current trace-id under this name alongside `traceparent`, for legacy downstream consumers. Unset = traceparent-only behavior (unchanged). Overridable per binding with `trace.id.header` in a kafka-flow-adapter.yaml entry.

### `kafka.traceparent.header`

| Type | Default |
|------|---------|
| `String` | `traceparent` |

Kafka message header name carrying the **W3C trace context** — the Kafka twin of `http.traceparent.header`, for **backward compatibility with legacy middleware or an upstream convention only** (see the standards position under `http.traceparent.header` — departure from the standard `traceparent` name is discouraged). When customized, `simple.kafka.notification` stamps the same value under **both** names, and the Kafka Flow Adapter honors the **standard `traceparent` first** — the custom name is read only when the standard header is absent. Overridable per binding with `traceparent.header` in a kafka-flow-adapter.yaml entry.

### `kafka.health.timeout`

| Type | Default |
|------|---------|
| `String` (duration) | `5s` |

Timeout for the `kafka.health` probe - a single Kafka Metadata request (`KafkaConsumer.listTopics`) issued from the module's consumer template; no consumer group, no offsets, no admin privileges. Add `kafka.health` to `mandatory.health.dependencies` (or the optional list) to include the cluster in `/health`.

### `kafka.health.startup.grace`

| Type | Default |
|------|---------|
| `String` (duration) | `30s` |

Start-up grace period for `kafka.health`: within it the check reports a placeholder healthy status while the Kafka client warms up in the background, so `/health` never fails or blocks during application start-up. After the first successful probe (or once the grace expires) every check is live and an unreachable cluster fails the check with a 503 status and a key-value message (`text` + `code`).

### `otel.forwarding`

| Type | Default |
|------|---------|
| `boolean` | `false` |

**Master switch for OpenTelemetry trace forwarding.** The `opentelemetry-forwarder` extension lives under `org.platformlambda`, a base scan package, so the jar alone would auto-register its route — the forwarder is therefore annotated `@OptionalService("otel.forwarding")` and **nothing is registered unless this is `true`**. That lets an application carry the dependency while DevOps decides, per environment, whether traces leave the process. Set it in `application.properties`, or at runtime without rebuilding: `java -Dotel.forwarding=true -jar your-app.jar`.

### `otel.exporter.otlp.endpoint`

| Type | Default |
|------|---------|
| `String` | `http://localhost:4318/v1/traces` |

OTLP/HTTP traces endpoint the `opentelemetry-forwarder` extension exports spans to.

### `otel.exporter.otlp.timeout`

| Type | Default |
|------|---------|
| `int` (ms) | `10000` |

OTLP export timeout for the `opentelemetry-forwarder` extension.

### `otel.exporter.otlp.connect.timeout`

| Type | Default |
|------|---------|
| `int` (ms) | `10000` |

TCP/TLS connect timeout for the `opentelemetry-forwarder` extension's OTLP exporter, separate from the export timeout.

### `otel.exporter.otlp.compression`

| Type | Default |
|------|---------|
| `String` | `none` |

OTLP request-body compression for the `opentelemetry-forwarder` extension: `gzip` or `none`. `gzip` cuts egress bandwidth for high trace volumes.

### `otel.service.name`

| Type | Default |
|------|---------|
| `String` | `application.name` |

`service.name` resource attribute the `opentelemetry-forwarder` extension stamps on every exported span.

### `otel.exporter.otlp.headers`

| Type | Default |
|------|---------|
| `String` (comma-sep `key=value`) | — |

Request headers for the `opentelemetry-forwarder` extension — **where backend API credentials go** (e.g. `Authorization=Api-Token …` for Dynatrace, `X-SF-Token=…` for Splunk). Source it from the environment with **no default** — `otel.exporter.otlp.headers=${OTEL_EXPORTER_OTLP_HEADERS}` — so no secret is hard-coded; unset resolves to no headers.

> The `otel.*` values support `${ENV_VAR:default}` substitution, so the forwarder is configured entirely from `application.properties` while secrets stay in the environment.

The next keys belong to the live invocation observers, which bracket each composable-function hop for an APM agent's code-level view (see [Code-level tracing with an agent](observability.md#live-tracing)).

### `dynatrace.oneagent.enabled`

| Type | Default |
|------|---------|
| `boolean` | `false` |

**Master switch for the `dynatrace-oneagent` extension** (`@OptionalService("dynatrace.oneagent.enabled")`): each hop is bracketed with the OneAgent SDK, linked by a Dynatrace tag on the event envelope. Without an attached OneAgent the SDK is inactive and nothing is registered. The key ends in `.enabled` because the extension's settings share its prefix: a key cannot be both a value and the parent of other keys, so a bare `dynatrace.oneagent=true` beside `dynatrace.oneagent.destination` would be lost.

### `dynatrace.oneagent.destination`

| Type | Default |
|------|---------|
| `String` | `application-route` |

The OneAgent messaging destination of every hop, a topic in the Kafka sense, which Dynatrace shows as the endpoint `Topic: <name>`: `application-route` (`<application> - <route>`, such as `Topic: lab-edge - lab.validate`, the default), `application` (the application name) or `route` (the hop's route). Every value keeps all hops in one Dynatrace service, "Mercury Messaging". The `Topic:` prefix comes from the destination type and cannot be dropped: a message tracer is the one OneAgent SDK tracer that carries the linkage tag. An unknown value is logged and taken as `application-route`.

### `dynatrace.oneagent.log.context`

| Type | Default |
|------|---------|
| `boolean` | `false` |

`true` writes OneAgent's own trace and span ids into the application log context as `dt.trace_id` and `dt.span_id`. Do not combine it with OneAgent's own log enrichment, which writes the same field names.

### `invocation.observer.include`

| Type | Default |
|------|---------|
| `String` (comma-sep routes) | — |

When set, only these routes are observed by a live invocation observer. An entry ending in `*` matches a route prefix.

### `invocation.observer.exclude`

| Type | Default |
|------|---------|
| `String` (comma-sep routes) | `distributed.tracing, distributed.trace.forwarder, transaction.journal.recorder, temporary.inbox` |

Routes a live invocation observer never observes; setting the property replaces the default.

### `invocation.observer.unlinked`

| Type | Default |
|------|---------|
| `String` (comma-sep routes) | — |

The **negative control** of a tracing check: these routes are observed but never see the incoming linkage tag, so each of their invocations starts a new trace. Their reply keeps the caller's tag, so the route alone is a separate fragment and the rest of the request stays in the caller's trace. A check that cannot see this break cannot tell a connected trace from a broken one.

---

## Health & Actuators

### `mandatory.health.dependencies`

| Type | Default |
|------|---------|
| `String` (comma-sep list) | — |

Route names of health-check functions that must all report healthy for `/health` to return HTTP 200.

### `optional.health.dependencies`

| Type | Default |
|------|---------|
| `String` (comma-sep list) | — |

Route names of health-check functions whose failure is reported but does not fail `/health`.

### `protect.info.endpoints`

| Type | Default |
|------|---------|
| `boolean` | `false` |

When `true`, the `/info`, `/routes`, `/lib`, and `/env` endpoints require an `X-App-Instance` header.

---

## Spring Boot Integration

These properties are relevant only when using the `rest-spring-4` module.

### `spring.boot.main`

| Type | Default |
|------|---------|
| `String` | `org.platformlambda.rest.RestServer` |

Main class for the Spring Boot application. Override to use a custom entry point.

### `spring.profiles.active`

| Type | Default |
|------|---------|
| `String` (comma-sep list) | — |

Active Spring profiles; enables profile-specific config files (e.g. `application-prod.properties`).

---

## Service Mesh / Cloud Connector

The service mesh is provided by the optional `connectors` modules. Set `cloud.connector=kafka`
to enable inter-instance routing through Kafka. See [Minimalist Service Mesh](service-mesh.md)
for a setup walkthrough.

### Core Connector

#### `application.feature.route.substitution`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Enable the route substitution feature to redirect one route name to another at runtime.

#### `cloud.client.properties`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `file:/tmp/config/kafka.properties, classpath:/kafka.properties` |

Location(s) of the Kafka client properties file.

#### `cloud.connector`

| Type | Default |
|------|---------|
| `String` | `none` |

Cloud connector type. `none` disables the service mesh; `kafka` enables the Kafka connector.

#### `cloud.services`

| Type | Default |
|------|---------|
| `String` (comma-sep list) | — |

Additional cloud services to register at startup.

#### `route.substitution`

| Type | Default |
|------|---------|
| `String` (comma-sep `a:b` pairs) | — |

Inline route substitutions where `b` replaces `a`. Example: `old.route:new.route`.

#### `user.cloud.client.properties`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `file:/tmp/config/second-kafka.properties, classpath:/second-kafka.properties` |

Location(s) of a second Kafka client properties file for dual-cluster deployments.

#### `yaml.route.substitution`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | — |

YAML file(s) defining route substitution mappings.

### Kafka Topic Management

#### `app.partitions.per.topic`

| Type | Default |
|------|---------|
| `int` | `32` |

Maximum Kafka partitions per application topic.

#### `app.topic.prefix`

| Type | Default |
|------|---------|
| `String` | `multiplex` |

Prefix for auto-generated application Kafka topics.

#### `application.feature.topic.substitution`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Enable topic substitution for pre-allocated Kafka topics.

#### `closed.user.group`

| Type | Default |
|------|---------|
| `int` | `1` |

Closed user group number for this instance (must be between 1 and `max.closed.user.groups`).

#### `default.app.group.id`

| Type | Default |
|------|---------|
| `String` | `appGroup` |

Default Kafka consumer group ID for application instances.

#### `default.monitor.group.id`

| Type | Default |
|------|---------|
| `String` | `monitorGroup` |

Kafka consumer group ID for presence monitor instances.

#### `kafka.replication.factor`

| Type | Default |
|------|---------|
| `int` | `3` |

Replication factor for auto-created Kafka topics.

#### `max.closed.user.groups`

| Type | Default |
|------|---------|
| `int` | `10` |

Number of closed user groups (range 3–30).

#### `max.virtual.topics`

| Type | Default |
|------|---------|
| `int` | `288` |

Maximum number of virtual topics (= partitions × topic count).

#### `monitor.topic`

| Type | Default |
|------|---------|
| `String` | `service.monitor` |

Kafka topic name for presence monitoring signals.

#### `presence.properties`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `file:/tmp/config/presence.properties, classpath:/presence.properties` |

Kafka connection properties for the presence monitor.

#### `service.monitor`

| Type | Default |
|------|---------|
| `boolean` | `false` |

When `true`, this instance acts as a presence monitor rather than a regular service node.

#### `yaml.topic.substitution`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `file:/tmp/config/topic-substitution.yaml, classpath:/topic-substitution.yaml` |

YAML file(s) defining topic substitution mappings.

---

## Scheduler

These settings are used by the optional `mini-scheduler` module. `yaml.cron` and the `scheduler.environment.*` keys are
application properties; `deferred.start` and a job's `timezone` are keys of the cron file itself. The
[Mini-Scheduler guide](mini-scheduler.md) describes the cron file, the state resolver and the active environment.
`leader.election`, a cron-file key of releases before 4.12.31, is retired: the state resolver's conditional claim picks
the instance that runs a job and the environment store the site, so the scheduler ignores the key with a warning at
startup.

### `deferred.start`

| Type | Default |
|------|---------|
| `boolean` | `false` |

A key of the cron file. Delay each scheduled run by a random 0 to 9 seconds in each instance, which spreads the instances'
questions to the state resolver over those seconds. It does not pick one instance: with more than one instance the state
resolver's `expires` claims the job in one conditional write, which the mini-scheduler README's *Running more than one
instance* shows for PostgreSQL and MongoDB. With the delay on, the resolver's window covers the 9 seconds as well.

### `jobs[].timezone` {#scheduler-job-timezone}

| Type | Default |
|------|---------|
| `String` (time zone id) | the JVM's default time zone |

A key of a job in the cron file: the time zone its `cron` statement is read in, e.g. `timezone: "America/New_York"`. Name a
region, not an abbreviation: a region's daylight saving moves the job's UTC fire time, so `0 0 9 * * ?` runs at 09:00 New
York time all year, 13:00 UTC in summer and 14:00 UTC in winter. A fixed offset such as `UTC` or `-05:00` never moves. Without
the key a job runs in the JVM's time zone, which is UTC in most containers. An id the JVM does not know (`America/NewYork`)
rejects the job with an error at startup rather than run it on GMT. The startup log names each job's time zone, and the state
resolver's `schedule` header, recorded for information, carries it after the cron statement: `0 0 9 * * ? @America/New_York`.
A job without the key sends the statement alone. On a
changeover day a job set in the hour the clocks skip does not run (02:30 New York time on the second Sunday of March), and a
job set in the hour they repeat runs once, on the second pass (01:30 on the first Sunday of November, 06:30 UTC).

### `yaml.cron`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `file:/tmp/config/cron.yaml, classpath:/cron.yaml` |

Location(s) of the cron file. The scheduler reads the first file that exists and skips the rest, so the files are not merged: a
file in `/tmp/config` replaces the one in the classpath and must list every job.

### `scheduler.environment.name` {#scheduler-environment}

| Type | Default |
|------|---------|
| `String` | `prod` |

This instance's environment in an active-active deployment, e.g. `scheduler.environment.name=${ENV_NAME:prod}`; one word of letters,
digits, hyphens and underscores, compared case-insensitively with the *active environment* - the one whose scheduler runs the jobs,
`prod` until the operations team sets another. When this instance's environment is not the active one, the scheduler stands by: a scheduled job is skipped with one log line, and an operator's manual run is still honoured. The operations team moves the active environment through the application's REST endpoint (the example's
`POST /api/scheduler/environment`), which writes the store below.

Before 4.12.26 the name was set as `scheduler.environment`. A key cannot be both a value and the parent of other keys, so beside
`scheduler.environment.store` that value was lost and the application failed to start. `scheduler.environment` is now a parent only. Its
plain value is still read, with a deprecation warning; next to the store, the application refuses to start and asks for
`scheduler.environment.name`, rather than taking `prod` on a DR site.

### `scheduler.environment.store` {#scheduler-environment-store}

| Type | Default |
|------|---------|
| `String` (route) | `v1.environment.store` |

The function that holds the active environment - its source of truth - read at every scheduled point before a job runs and written
when the active environment moves, so one call moves every instance of every site and a pod restart does not reset the operations
team's choice. The application implements it against its own data store (header `type=get` answers the persisted name as text,
empty when none was set yet; `type=set` with `environment` and `operator` persists it and answers `true`); the scheduler example's
`EnvironmentStore` keeps it in MongoDB. When the route is not registered, the value lives in memory only and the scheduler
says so at startup.

---

## API Playground (`api-playground` extension) {#api-playground}

The API playground (`extensions/api-playground`) is a standalone application: Swagger UI in a Mercury-branded page that loads a
graph's OpenAPI document from a MiniGraph application (the **MiniGraph** dialog), a URL, a dropped file or its own specs folder. See
the [graph contract](knowledge-graph/graph-contract.md#api-playground) round trip.

### `api.playground.specs` {#api-playground-specs}

| Type | Default |
|------|---------|
| `String` (folder path) | `/tmp/api-playground` |

The specs folder: the specs documents (yaml, yml or json) the playground serves itself. `GET /api/specs` lists the folder's files
beside the sample document `demo.yaml`, the page's **Specs** list offers them, `GET /api/specs/{filename}` serves one as
`application/yaml` or `application/json`, and the page's **Deploy** button writes the loaded document into the folder through
`PUT /api/specs/{filename}` (an existing name answers 409 unless `?overwrite=true`, so the page asks first). The folder is created on
the first Deploy; a `demo.yaml` in it replaces the sample document. A file name must be a plain name - letters, digits, dot, dash and
underscore. When the property is unset, the sample document is the only one and Deploy answers 503.

---

## PostgreSQL (`reactive-postgres` extension)

These properties configure the optional `reactive-postgres` extension. `postgres.host`,
`postgres.port`, `postgres.user`, and `postgres.password` are **required** when the extension
is on the classpath.

### `logging.level.io.r2dbc.postgresql.PARAM`

| Type | Default |
|------|---------|
| `String` | — |

R2DBC parameter logging level (e.g. `DEBUG`). **Never set in production** — exposes parameter values and may leak PII.

### `logging.level.io.r2dbc.postgresql.QUERY`

| Type | Default |
|------|---------|
| `String` | — |

R2DBC query logging level (e.g. `DEBUG`). **Never set in production** — exposes SQL queries.

### `postgres.connection.pool`

| Type | Default |
|------|---------|
| `int` | `20` |

R2DBC connection pool size (minimum 5).

### `postgres.database`

| Type | Default |
|------|---------|
| `String` | `postgres` |

PostgreSQL database name.

### `postgres.host`

| Type | Default |
|------|---------|
| `String` | — |

PostgreSQL server hostname or IP. **Required.**

### `postgres.password`

| Type | Default |
|------|---------|
| `String` | — |

PostgreSQL password. **Required.** Supports `${ENV_VAR}` substitution.

### `postgres.port`

| Type | Default |
|------|---------|
| `int` | — |

PostgreSQL server port. **Required.**

### `postgres.repository.scan`

| Type | Default |
|------|---------|
| `String` | — |

Java package(s) to scan for Spring Data R2DBC repositories. **Required.**

### `postgres.ssl`

| Type | Default |
|------|---------|
| `boolean` | `true` |

Enable SSL/TLS for the PostgreSQL connection.

### `postgres.user`

| Type | Default |
|------|---------|
| `String` | — |

PostgreSQL username. **Required.** Supports `${ENV_VAR}` substitution.

---

## Minimalist Kafka library {#kafka-flow-adapter}

The opt-in `minimalist-kafka` library routes Kafka topics into Event Script flows and publishes events to
Kafka. See the [Kafka Flow Adapter guide](minimalist-kafka.md). The inbound adapter starts only when
`yaml.kafka.flow.adapter` is set; the outbound `simple.kafka.notification` function registers automatically.

### `yaml.kafka.flow.adapter`

| Type | Default |
|------|---------|
| `String` (path) | — |

Location of the `kafka-flow-adapter.yaml` binding file (`topic -> flow`). Unset = inbound adapter disabled.

### `kafka.producer.enabled`

| Type | Default |
|------|---------|
| `boolean` | `true` |

Whether this cluster's producer is built. Set `false` on a consume-only leg of a [bridge](twin-kafka.md#one-way), where the cluster issues no producer credentials and building the client would fail the deployment. `simple.kafka.notification` stays registered and fails naming this key. A binding that declares `dlq-topic` while the producer is disabled **fails startup** — dead letters are published through that same producer, so the contradiction is rejected rather than silently dropping poison messages. The flag is a veto, not a trigger: only the literal `false` disables, and leaving the default starts nothing not otherwise configured.

### `kafka.consumer.enabled`

| Type | Default |
|------|---------|
| `boolean` | `true` |

Whether this cluster's consumer is used. Set `false` on a produce-only leg: no adapter consumer starts even when `yaml.kafka.flow.adapter` is set, and `kafka.health` builds its Metadata probe from the **producer** template instead (filtered to the consumer config surface, so producer-only keys such as `acks` are dropped) — keeping a one-way bridge health-checkable on both legs. Disabling both clients is allowed and logs a startup `WARN`.

### `kafka.producer.properties`

| Type | Default |
|------|---------|
| `String` (path, or comma-sep fallback list) | `classpath:/kafka-producer.properties` |

Producer client config template location. Externalization of configuration is opt-in: point this at a file rendered by the devops pipeline (e.g. `file:/tmp/config/kafka-producer.properties`), optionally with a classpath fallback. The producer's own settings - `acks`, `linger.ms` and the others - are lines of this template, with the Kafka client's defaults as the recommended values: see [tuning the producer](minimalist-kafka.md#producer-tuning).

### `kafka.consumer.properties`

| Type | Default |
|------|---------|
| `String` (path, or comma-sep fallback list) | `classpath:/kafka-consumer.properties` |

Consumer client config template location. Externalize the same way as the producer template.

### `kafka.dlq.timeout.ms`

| Type | Default |
|------|---------|
| `long` (ms) | `10000` |

Confirm-write timeout for the dead-letter publish (broker ack). Flow processing has no timeout knob — the flow's own `ttl` is the deadline (Kafka is asynchronous).

### `kafka.flow.max.retries`

| Type | Default |
|------|---------|
| `int` | `3` |

Retry attempts on a flow-processing failure before dead-lettering.

### `kafka.flow.retry.backoff.ms`

| Type | Default |
|------|---------|
| `long` (ms) | `500` |

Pause between retry attempts.

### `schema.registry.url`

| Type | Default |
|------|---------|
| `String` (URL) | — |

Confluent Schema Registry URL. Unset = schema features off (raw `byte[]`); set to enable the [Schema Registry integration](minimalist-kafka.md#schema) (JSON Schema / Avro — Protobuf is [not currently supported](minimalist-kafka.md#schema)).

### `schema.registry.properties`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) | `classpath:/schema-registry.properties` |

Registry client template location; externalize the same way as the producer template. Entries pass verbatim to the Confluent client — [authentication](minimalist-kafka.md#schema-auth) (`bearer.auth.*` OAuth 2.0, basic auth) and SSL. OAuth token endpoint URLs found in a template are auto-registered on the JVM `org.apache.kafka.sasl.oauthbearer.allowed.urls` allow-list.

### `schema.registry.cache.ttl`

| Type | Default |
|------|---------|
| duration | — (retired) |

**Retired.** It timed an in-memory `ManagedCache` in front of the Confluent registry client's own caches - every
schema fetched by id, kept for the life of the process, and a subject's `latest` version - and saved no registry
request. A value an application still sets is passed to the registry client as `latest.cache.ttl.sec` (in seconds,
logged as a warning at startup), unless the registry client template sets `latest.cache.ttl.sec` itself, so it
keeps deciding how soon a newly registered `latest` version is picked up. Set `latest.cache.ttl.sec` in
`schema-registry.properties` instead (60 seconds by default; `0` re-resolves `latest` on every publish). The same
holds for every prefix: `schema.registry.consumer.cache.ttl`, `secondary.schema.registry.cache.ttl`. See the guide's
[schema notes](minimalist-kafka.md#schema-notes).

### `schema.registry.version.cache.ttl`

| Type | Default |
|------|---------|
| duration | `10d` |

Time-to-live for a pinned `subject` + numeric `version` resolution, bounded to 3000 entries. A pinned version maps to one
immutable schema id, so the TTL only bounds memory; Confluent's registry client does not cache this lookup, so this cache is
what spares the registry a request on every publish that names a pinned version. Cleared at startup.

### `schema.registry.serde.*`

| Type | Default |
|------|---------|
| `String` (prefix family) | — |

Pass-through prefix for Confluent serde configuration: every `schema.registry.serde.<key>`
property is handed to the serializer/deserializer as `<key>` verbatim — e.g.
`schema.registry.serde.access.key.id=${AWS_ACCESS_KEY_ID}` supplies global KMS driver
credentials for [CSFLE](minimalist-kafka.md#csfle). Omit entirely to use the cloud default
credential chain.

### `schema.registry.consumer.properties` / `schema.registry.consumer.serde.*`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) / `String` (prefix family) | — (the flow adapter shares the producer's codec) |

Opt-in [separate Schema Registry identity for the consumer side](minimalist-kafka.md#schema-consumer-identity). When `schema.registry.consumer.properties` names a registry client template, the Kafka flow adapter decodes with its own codec built under the `schema.registry.consumer` prefix — the same `schema.registry.url`, that template (the producer's file or a second one), `schema.registry.consumer.serde.*` pass-through overrides on top of it, and its own caches (`schema.registry.consumer.version.cache.ttl` for pinned versions) — so a CSFLE installation that grants key access through separate produce and consume identity pools can serve both. The consumer codec reads only its own prefix (repeat a `schema.registry.serde.*` KMS credential under it). Unset or blank: unchanged, one shared codec; `schema.registry.url` remains the feature switch.

### `yaml.secondary.kafka.flow.adapter`

| Type | Default |
|------|---------|
| `String` (location) | — |

[twin-kafka](twin-kafka.md): secondary-cluster adapter config location; unset = secondary inbound adapter off.

### `secondary.kafka.producer.enabled` / `secondary.kafka.consumer.enabled`

| Type | Default |
|------|---------|
| `boolean` | `true` |

[twin-kafka](twin-kafka.md#one-way): the secondary cluster's twins of `kafka.producer.enabled` / `kafka.consumer.enabled`, with identical semantics. Each cluster reads only its own keys and names its own key in any resulting error, so a [one-way bridge](twin-kafka.md#one-way) declares its direction as four settings — the shape a managed cluster's per-client credentials actually force.

### `secondary.kafka.producer.properties` / `secondary.kafka.consumer.properties`

| Type | Default |
|------|---------|
| `String` (path, or comma-sep fallback list) | `classpath:/secondary-kafka-*.properties` |

[twin-kafka](twin-kafka.md): secondary-cluster client template location; same mechanics as the primary templates.

### `secondary.schema.registry.url` / `secondary.schema.registry.properties`

| Type | Default |
|------|---------|
| `String` | — |

[twin-kafka](twin-kafka.md): the secondary cluster's own optional Schema Registry (URL = feature switch; template passed verbatim to the Confluent client). Registries and their schema-id caches are per-cluster.

### `secondary.schema.registry.consumer.properties` / `secondary.schema.registry.consumer.serde.*`

| Type | Default |
|------|---------|
| `String` (comma-sep paths) / `String` (prefix family) | — (the secondary adapter shares the secondary producer's codec) |

[twin-kafka](twin-kafka.md#asymmetric-registry): the secondary cluster's twin of `schema.registry.consumer.properties` — an opt-in [separate Schema Registry identity](minimalist-kafka.md#schema-consumer-identity) for the secondary flow adapter, built under the `secondary.schema.registry.consumer` prefix against the same `secondary.schema.registry.url`, with identical semantics (presence is the opt-in, blank stays off, the consumer codec reads only its own prefix).

### `secondary.kafka.health.timeout` / `secondary.kafka.health.startup.grace`

| Type | Default |
|------|---------|
| `String` (duration) | fall back to the `kafka.health.*` globals |

[twin-kafka](twin-kafka.md#health): tunables for `secondary.kafka.health`, the secondary cluster's twin of `kafka.health`. A bridge lists both: `mandatory.health.dependencies=kafka.health, secondary.kafka.health`.

### `secondary.kafka.correlation.id.header` / `secondary.kafka.trace.id.header` / `secondary.kafka.traceparent.header`

| Type | Default |
|------|---------|
| `String` | fall back to the `kafka.*` globals |

[twin-kafka](twin-kafka.md): outbound header names on the secondary cluster when the two clusters follow different conventions. Each key falls back to its primary `kafka.*` setting when unset (`secondary.kafka.traceparent.header` → `kafka.traceparent.header` → `traceparent`).

The Kafka **connection and security** settings (`bootstrap.servers`, `security.protocol`, `sasl.*`, `ssl.*`,
`acks`, `auto.offset.reset`) live in the `kafka-producer.properties` / `kafka-consumer.properties` template
files — not as `application.properties` keys — so any enterprise installation is configured by editing or
overriding those templates. All template values support `${ENV_VAR:default}` substitution; `bootstrap.servers`
defaults to `${KAFKA_BOOTSTRAP_SERVERS:127.0.0.1:9092}`. The library pins the (de)serializers; the consumer's
`enable.auto.commit` / `max.poll.records` are a per-binding overlay (see `auto-commit` below), not a global
template setting. The producer's performance settings (`acks`, `linger.ms`, `batch.size`, `buffer.memory`) are
lines of the producer template too; [tuning the producer](minimalist-kafka.md#producer-tuning) gives their
defaults, what each decides and when to change one.

Per-binding fields in `kafka-flow-adapter.yaml` (all `${ENV_VAR:default}`-substitutable): exactly one of
`topic` (literal) or `topic-pattern` (regex, subscribed via `subscribe(Pattern)`) is required; exactly one
of `flow` (direct routing: one flow id for every record) or `flows` (second-level routing: a rule list
`<selector>(<matcher>) -> <target>` picking the target `flow://<flow-id>` or `task://<route>` per record,
first match wins, mandatory `default` — see
[second-level routing](minimalist-kafka.md#routing)); `group` (optional consumer group, used verbatim;
default `kafka-flow-adapter.<topic>` for a literal topic, required for `topic-pattern`); `partition`
(optional; pins one partition via manual assignment, mutually exclusive with `topic-pattern`);
`schema.enabled` (optional `boolean`, default `false`; when `true`, decode the Confluent-framed value to a
`Map` before routing — see the [Schema Registry integration](minimalist-kafka.md#schema)); `serializer`
(optional; `'json'` = best-effort SimpleMapper decode of the record value on a non-schema topic, raw
`byte[]` kept when parsing fails — mutually exclusive with `schema.enabled`, see
[payload prerequisites](minimalist-kafka.md#routing-payload)); `ttl` (optional duration, default `30s`;
the deadline for `task://` routing targets — flow targets use their own flow ttl); `dlq-topic` (optional;
pre-provisioned dead-letter topic for this binding, used verbatim — no DLQ if omitted); `auto-commit`
(optional `boolean`, default `false`; `true` uses Kafka-native auto-commit instead of manual
commit-after-process); and `max-poll-records` (optional `int`; overrides the delivery mode's default of
`1` for manual-commit or `500` for auto-commit). See the
[Kafka Flow Adapter guide](minimalist-kafka.md#adapter-yaml) for the full per-field rationale and
validation rules.

---

## Sync-over-Async (`sync-over-async` extension) {#sync-over-async}

The opt-in `sync-over-async` extension exposes a synchronous REST request/response over an asynchronous,
cross-pod backend using a Redis return route - and generalizes the same rendezvous to a streaming return
route for cross-pod progressive rendering. See the [Sync-over-Async guide](sync-over-async.md). It is
off by default and starts (eagerly connecting to Redis) only when `sync.over.async.enabled=true`.

> **Every `soa.redis.*` key below falls back to the un-prefixed `redis.*` form when absent.** That is backward compatibility for deployments predating the namespace, and for applications running sync-over-async alone. When the [distributed cache](#distributed-cache) also runs, configure the two separately and set the **whole** `soa.redis.*` connection set — a partial override inherits the other module's credentials through the fallback. See [Separate Redis clients, by design](distributed-cache.md#separation).

### `sync.over.async.enabled`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Master switch. `true` starts the Redis return-route coordinator at boot.

### `soa.redis.host`

| Type | Default |
|------|---------|
| `String` | `127.0.0.1` |

Redis host.

### `soa.redis.port`

| Type | Default |
|------|---------|
| `int` | `6379` |

Redis port.

### `soa.redis.username`

| Type | Default |
|------|---------|
| `String` | — (blank) |

ACL/RBAC username; blank = the default user (password-only or no auth). Set it for a named user such as an AWS ElastiCache RBAC user. Source from the environment (`${REDIS_USERNAME}`). Authentication is identical for standalone and cluster - AWS applies one credential set to the whole replication group.

### `soa.redis.password`

| Type | Default |
|------|---------|
| `String` | — (blank) |

Auth password; blank = no auth. Source from the environment (`${REDIS_PASSWORD}`).

### `soa.redis.ssl`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Use TLS (`rediss://`).

### `soa.redis.database`

| Type | Default |
|------|---------|
| `int` | `0` |

Logical Redis database index (standalone only; a Redis Cluster is database 0).

### `soa.redis.timeout.ms`

| Type | Default |
|------|---------|
| `long` (ms) | `5000` |

Default Redis command timeout.

### `soa.redis.cluster.detect`

| Type | Default |
|------|---------|
| `String` (`auto` \| _other_) | `auto` |

Cluster auto-detection switch. `auto` probes the seed at start-up (`INFO` -> `cluster_enabled:1` = cluster, otherwise standalone). Any other value (e.g. `off`) skips the probe and defers to `soa.redis.cluster.mode`. Falls back to the un-prefixed `redis.cluster.detect` when absent. See the [Sync-over-Async guide](sync-over-async.md#cluster).

### `soa.redis.cluster.mode`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Cluster on/off used when `soa.redis.cluster.detect` is not `auto`, and the fallback when an `auto` probe is inconclusive (e.g. `INFO` restricted): `true` = cluster client, `false` = standalone. The boolean form matches a common cache-config convention, so it can be shared with a co-resident `redis.cluster.mode` through the fallback. The return route is cluster-safe (every operation single-key; the one two-key delete is split so no command spans two hash slots).

### `soa.redis.cluster.nodes`

| Type | Default |
|------|---------|
| `String` | — (blank) |

Cluster seed nodes as `host:port,host:port`. Blank = the single `soa.redis.host:soa.redis.port` seed - enough on its own, since the client discovers the shard topology from any seed (point it at an AWS ElastiCache configuration endpoint). Used only when the resolved selection is cluster.

### `soa.redis.health.timeout`

| Type | Default |
|------|---------|
| `duration` | `5s` |

Timeout for the `soa.redis.health` probe - a single Redis PING on a dedicated connection built from the `soa.redis.*` parameters (one successful call proves connectivity, TLS, and authentication). Add `soa.redis.health` to `mandatory.health.dependencies` (or the optional list) to include the server in `/health`. (The plain `redis.health` route name is the health check of the [distributed cache](distributed-cache.md) module - see [Distributed Cache](#distributed-cache).)

### `soa.redis.health.startup.grace`

| Type | Default |
|------|---------|
| `duration` | `30s` |

Start-up grace period for `soa.redis.health`: within it the check reports a placeholder healthy status while the Redis client warms up in the background, so `/health` never fails or blocks during application start-up. The probe's configuration is resolved lazily and re-resolved on every rebuild, and an unusable configuration (unbuildable values, or credentials the server rejects - the signature of a vault-published password that has not landed yet) is a passing `Waiting for Redis connection` status; only a genuine connectivity failure fails the check, with a 503 status and a key-value message (`text` + `code`).

### `sync.return.channel.prefix`

| Type | Default |
|------|---------|
| `String` | `svc-return` |

Prefix for the per-pod Pub/Sub return channel.

### `sync.route.ttl.seconds`

| Type | Default |
|------|---------|
| `long` (s) | `90` |

TTL for a one-shot return-route key; should cover the REST timeout plus a buffer.

### `sync.response.ttl.seconds`

| Type | Default |
|------|---------|
| `long` (s) | `30` |

TTL for a one-shot rendezvous queue (short rendezvous window).

### `sync.max.pending.requests`

| Type | Default |
|------|---------|
| `int` | `10000` |

Per-pod ceiling on in-flight synchronous requests (backpressure).

### `sync.stream.ttl.seconds`

| Type | Default |
|------|---------|
| `long` (s) | `1800` |

TTL for a streaming rendezvous's route key and segment queue, refreshed on every post. Session-scale
by design - an SSE notification channel legitimately idles for long stretches - and only the crash
safety net: completed or closed streams delete their keys eagerly.

### `sync.max.pending.streams`

| Type | Default |
|------|---------|
| `int` | `1000` |

Per-pod ceiling on concurrently open streaming rendezvous (backpressure).

All `soa.redis.*` and `sync.*` values support `${ENV_VAR:default}` substitution.

---

## Distributed Cache {#distributed-cache}

The [distributed cache](distributed-cache.md) (`v1.cache.redis`) uses the plain `redis.*` connection namespace — the same keys as `soa.redis.*` above without the `soa.` prefix (`redis.host`, `redis.port`, `redis.username`, `redis.password`, `redis.ssl`, `redis.database`, `redis.timeout.ms`, `redis.cluster.detect`, `redis.cluster.mode`, `redis.cluster.nodes`) — plus the cache tunables below.

The graph state store ([`minigraph-state-redis`](knowledge-graph/workflow-suspension.md#the-redis-store-module)) reads the same plain `redis.*` keys, the three `cluster.*` keys included, so it runs on a regular Redis and on a Redis Cluster as the cache does.

> **Running the cache alongside sync-over-async?** Give each module its own Redis client: `redis.*` here, the **complete** `soa.redis.*` set there. See [Separate Redis clients, by design](distributed-cache.md#separation). The `soa.redis.*` → `redis.*` fallback exists for backward compatibility (sync-over-async deployed alone), so leaving `soa.redis.*` unset points **both** modules at this server — workable, but you then own the eviction risk and share one memory budget. Two clients also mean two probes: `mandatory.health.dependencies=redis.health, soa.redis.health`.

### `redis.cache.enabled`

| Type | Default |
|------|---------|
| `boolean` | `false` |

Master switch. `true` registers the cache action function `v1.cache.redis` and the `redis.health` check; `false` (default) loads neither.

### `redis.cache.instances`

| Type | Default |
|------|---------|
| `int` | `20` |

Number of virtual-thread worker instances for `v1.cache.redis` (function concurrency) - **not** a connection count. Every instance shares the module's one multiplexed Lettuce connection.

### `redis.cache.default.ttl`

| Type | Default |
|------|---------|
| `duration` | `1h` |

Default TTL applied to a write (`PUT` / `MPUT` / `LIST_PUSH`) that omits a `ttl` header. Every stored key carries a TTL from creation.

### `redis.cache.key.prefix`

| Type | Default |
|------|---------|
| `String` | — (blank) |

Optional namespace prepended to every cache key (and stripped again from `MGET` results), so multiple applications can share one Redis without colliding.

### `redis.health.timeout`

| Type | Default |
|------|---------|
| `duration` | `5s` |

Timeout for the `redis.health` probe (a single Redis PING on a dedicated `redis.*` connection). Add `redis.health` to `mandatory.health.dependencies` (or the optional list) to include the cache's Redis in `/health`. Same semantics as `soa.redis.health.timeout`.

### `redis.health.startup.grace`

| Type | Default |
|------|---------|
| `duration` | `30s` |

Start-up grace period for `redis.health` - a placeholder healthy status while the client warms up, with the same lazy-config / waiting-on-credential semantics as `soa.redis.health.startup.grace`.

All `redis.cache.*` and `redis.*` values support `${ENV_VAR:default}` substitution.

---

## Ask a person (`ask-person` extension) {#ask-person}

The opt-in `ask-person` extension is the engine side of the ask-a-person protocol (ADR-0043): a
graph publishes a question for a person to a topic with a signed resume link, and verifies the reply. Its three
functions - `ask.person`, `ask.answer` and `notify.person` - register when the jar is on the classpath. The
module's `README.md` is its reference.

### `ask.token.key`

| Type | Default |
|------|---------|
| `String` | — |

The signing text of the resume token (HMAC-SHA256 under its UTF-8 bytes). **Required:** `ask.person` issues no
token without it and fails with a status 500 that names the key. Every engine instance of an installation shares
it. Keep it out of the configuration files: `ask.token.key=${ASK_TOKEN_KEY}`.

### `ask.token.previous-key`

| Type | Default |
|------|---------|
| `String` | — |

A signing text that still verifies a token, for a rotation: move the current text here, set the new one in
`ask.token.key`, and remove this key once the questions issued under it have expired.

### `ask.resume.url`

| Type | Default |
|------|---------|
| `String` (URL) | `http://127.0.0.1:${rest.server.port}/api/graph/{graph_id}` |

The graph's REST endpoint as a gateway reaches it; `{graph_id}` is replaced by the graph that asks. It is the URL
of the resume link in a question. A URL that holds a user id and a password is refused.

### `ask.topic.question`

| Type | Default |
|------|---------|
| `String` | `ask-person` |

The topic that a question is published to when the node names none.

### `ask.topic.notify`

| Type | Default |
|------|---------|
| `String` | `notify-person` |

The topic that an answer and a notification are published to when the node names none.

### `ask.publish.route`

| Type | Default |
|------|---------|
| `String` (route) | `simple.kafka.notification` |

The function that publishes: it receives the topic in a `topic` header and the message as a JSON body, and
answers when the record is acknowledged. The default is the `minimalist-kafka` library's function, which the
application adds as a dependency of its own. An installation without Kafka names a function with the same
contract.

## Simple inbox (`simple-inbox` sample gateway) {#simple-inbox}

The Simple inbox is a sample gateway of the ask-a-person protocol (ADR-0043): an application of
the `extensions` folder that writes each question of the question topic as a Markdown file of `curl` commands,
marks it when the answer arrives, and publishes the comments that a person or an agent writes into a file. Its
topics, its consumer group and its dead-letter topic are in its `kafka-flow-adapter.yaml`. The module's
`README.md` is its reference.

### `simple.inbox.folder`

| Type | Default |
|------|---------|
| `String` (path) | `/tmp/questions/inbox` |

Where the files go. The folder is created when it is not there. A question's file holds its resume token, so
whoever can read the folder can answer: give it to the person and the agent who screen it, and to nobody else.

### `simple.inbox.comment.topic`

| Type | Default |
|------|---------|
| `String` (topic) | `${ASK_TOPIC_NOTIFY:notify-person}` |

Where a comment goes. A person or an agent writes a comment as a line of a question's file, and the application
publishes it to this topic, so that the other gateways show it. The default is the notify topic that the
application reads. An installation with several notify topics names the one that every gateway reads.

---

## Serialization & Content Types

### `custom.content.types`

| Type | Default |
|------|---------|
| `String` (comma-sep list) | — |

Content-type resolver rules in `vendor-type -> canonical-type` format. Example: `application/vnd.acme+json -> application/json`.

### `mime.types`

| Type | Default |
|------|---------|
| Map (YAML only) | — |

Map of file extension to MIME type. Example: `mime.types.svg: image/svg+xml`.

### `snake.case.serialization`

| Type | Default |
|------|---------|
| `boolean` | `true` |

JSON field names use `snake_case` by default — the cross-language wire convention shared with
the Rust engine, whose serialization is snake_case at compile time. Set `false` for `camelCase`.

---

## Data Storage

### `running.in.cloud`

| Type | Default |
|------|---------|
| `boolean` | `false` |

When `false`, a per-instance subdirectory is created under `transient.data.store` and removed when the application shuts down. When `true`, the path is used as-is (for ephemeral containers).

### `transient.data.store`

| Type | Default |
|------|---------|
| `String` (path) | `/tmp/reactive` |

Base directory for the ElasticQueue overflow buffer that absorbs event bursts when consumers are slower than producers: each route's spill segments are written here, in a subdirectory for the application instance unless [`running.in.cloud`](#runningincloud) is `true`. It is an ordinary application property, so it can be set for one environment with `-Dtransient.data.store=<path>`. See the [tmpfs tip](#elasticqueuesegmentsizebytes) before pointing it at a memory-backed filesystem.

---

## Complete Example

A typical `src/main/resources/application.properties` for a REST-serving composable
application. This covers the properties most developers will need to configure.

```properties
#
# Mercury Composable — Example application.properties
#

# --- Application Identity ---
application.name=my-service
info.app.version=1.0.0
info.app.description=My composable microservice

# --- Server ---
rest.server.port=8100

# --- REST Automation ---
rest.automation=true
yaml.rest.automation=classpath:/rest.yaml
static.html.folder=classpath:/public

# --- Event Script / Flows ---
yaml.flow.automation=classpath:/flows.yaml

# --- Component Scanning ---
web.component.scan=com.example.myapp

# --- Threading ---
# Increase only if many @KernelThreadRunner functions are used.
kernel.thread.pool=100

# --- HTTP Client ---
http.client.connection.timeout=5000

# --- Distributed Tracing ---
# The trace ID travels as the "X-Trace-Id" header and the W3C "traceparent" header (traceId + spanId).
# Both are emitted outbound and accepted inbound; "traceparent" takes precedence on inbound. No config.

# --- Correlation ID ---
# Business correlation-id headers (configurable; defaults shown). Captured at the edge, preserved as
# model.cid, and propagated downstream. A fresh UUID is generated when absent.
http.correlation.id.header=X-Correlation-Id
kafka.correlation.id.header=cid

# --- Health ---
# List health-check routes that must all pass for /health to return 200.
# Add cloud.connector.health when cloud.connector != none.
# mandatory.health.dependencies=cloud.connector.health

# --- Actuators ---
protect.info.endpoints=false

# --- Serialization ---
snake.case.serialization=true

# --- Logging ---
log.format=text

# --- Cloud Connector (uncomment for service mesh) ---
# cloud.connector=kafka
# cloud.client.properties=file:/tmp/config/kafka.properties,classpath:/kafka.properties
```

---

## See Also

- [REST Automation](rest-automation/index.md) — declarative REST endpoint configuration syntax
- [Event Script Syntax](event-script/syntax.md) — flow YAML configuration syntax
- [Actuators & HTTP Client](actuators-and-http-client.md) — built-in actuator endpoint reference
