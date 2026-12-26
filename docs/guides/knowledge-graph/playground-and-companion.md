---
title: Playground & AI companion
summary: The MiniGraph Playground — an interactive workbench for building, dry-running, and
  inspecting Active Knowledge Graphs — its command grammar and collaborative sessions, plus the
  companion endpoint that lets an AI co-author graphs in a live session.
layer: knowledge-graph
audience: [developer, architect]
keywords: [minigraph playground, cli, session, collaboration, companion endpoint, user-ai collaboration, websocket]
related:
  - guides/knowledge-graph/build-your-first-graph.md
  - guides/knowledge-graph/index.md
---

# Playground & AI companion

> **At a glance**
>
> - The **MiniGraph Playground** is a browser workbench (a WebSocket session at `/ws/graph`) for
>   building, dry-running, and inspecting graphs interactively.
> - You drive it with a small **command grammar**; sessions can be **shared** for collaborative
>   modeling; and the **companion endpoint** lets a script or an AI dispatch commands into a live
>   session.
> - **Dev-only.** The Playground and companion endpoints are gated by `app.env=dev` and are not
>   registered in production.

## The command grammar {#cli}

Everything you do in the Playground is a command typed into the console (multi-line where noted).
The essentials:

| Intent | Command |
|---|---|
| Create a node | `create node <name>` + `with type <Type>` + `with properties` + `k=v` lines |
| Update a node | `update node <name>` + `with type <Type>` + `with properties` + `k=v` lines |
| Connect / disconnect | `connect <a> to <b> with <relation>` · `delete connection <a> and <b>` |
| Delete a node | `delete node <name>` |
| Instantiate (seed input) | `instantiate graph` + optional `type(value) -> input.body.<key>` lines |
| Run / single node | `run` · `execute <node>` |
| Inspect state | `inspect <key>` (e.g. `inspect output`, `inspect model.sum`) |
| Describe | `describe graph` · `describe node <name>` · `describe skill <route>` |
| List | `list nodes` · `list connections` · `seen` |
| Persist | `export graph as <name>` · `import graph from <name>` · in the UI: **Download** (`<graph-id>.json` to your computer) and **Import Graph** or a `.json` file dropped on the canvas (`POST /api/graph/import/{id}`) |
| Package | in the UI: **Graph set packaging** (Tools menu) packs graph files and the current graph into `<set>.pack` on the engine (`POST /api/graph-set/pack`) and inspects a dropped set (`POST /api/graph-set/unpack`); `help package` |
| Schema | in the UI: **Graph schema** (Tools menu, or the root/end node editor) declares the request and response contract as rows — pre-filled from the engine's contract view of the draft (`GET /api/openapi/session/{sessionId}?view=contract`) and from the last run, saved through `update node`, the draft's OpenAPI document downloadable; `help schema` and [the graph contract](graph-contract.md#panel) |
| Help | `help` · `help <topic>` |

A typical loop — build, seed, dry-run, inspect:

```
create node fetcher
with type Fetcher
with properties
skill=graph.api.fetcher
dictionary[]=person-name
input[]=input.body.person_id -> person_id
output[]=result.name -> output.body.name

connect root to fetcher with fetch
connect fetcher to end with done

instantiate graph
int(100) -> input.body.person_id

execute fetcher
inspect output
```

`describe skill <route>` (e.g. `describe skill graph.api.fetcher`) prints the authoritative,
shipped help for each skill — the same content this Part documents.

## Collaborative sessions {#sessions}

Each open Playground connection is a **session** with a public id like `ws-178443-2`. Sessions can
be shared so several people model the same graph together:

```
session                       # show this session + its subscribers
session subscribe ws-178443-2 # join that primary session as an equal co-author
session unsubscribe           # detach, keeping your current graph
session reset                 # clear the primary session; subscribers keep their graphs
```

When you subscribe to a primary session, commands mirror **both ways** — every command except the
`session` topology commands propagates to the primary and all subscribers alike, so all parties
(human or AI) are equal co-authors of one shared model. A mock-data upload (`POST /api/mock/{id}` for
the JSON body, `?namespace=header` for request headers, processed as a request's are - the names in
lower case and the correlation-ID header setting `model.cid` - and `?namespace=model` for model
variables) propagates the same way, into every member's graph instance, so a dry-run started by any
member runs with the same `input.body`, `input.header` and model variables; a graph model imported from a file (`POST /api/graph/import/{id}`, the
Graph view's Import Graph button or a dropped `.json` file) replaces every member's draft the same
way. (You can't subscribe to yourself or to a
non-primary session; a primary session has nothing to unsubscribe.)

Joining copies the draft: subscribing to a primary that holds a graph replaces yours with it, and
subscribing to an empty primary hands it yours. Leaving keeps it: when a primary session closes (its
tab closed, or timed out at the idle timeout, `websocket.idle.timeout`, 60 seconds by default), each
of its subscribers becomes a primary of its own, keeping its graph. So the work-in-progress survives
as long as any member holds it, and a member who dropped recovers it by subscribing again.

**To start a collaboration with an AI agent**, the recommended way is that the agent hosts the
session with the AI companion broker (`scripts/ai-companion-broker.mjs`, in the `starter-graph`
template) and the human subscribes to it: the human starts the application in a terminal to see its
log, the agent hands over `session subscribe {id}`, and the session never times out because the
broker keeps it alive. The broker also lets an agent subscribe to a session a human opened first. It
replaces a hand-rolled WebSocket client, which typically misses the session contract's keep-alive
(ping every ~20 s) and dies silently at the idle timeout. See
[Start a collaboration](ai-agent-guide.md#start).

## The companion endpoint {#companion}

The **companion endpoint** lets an HTTP client — a script, a test harness, or an AI agent —
dispatch a Playground command into an **already-open** session. The command runs as if typed;
the outcome comes back **in the HTTP response**, and every output line is *also* teed to that
session's browser console so a watching human sees the same thing live.

```
POST /api/companion/{session-id}/sync
Content-Type: text/plain

<exactly ONE Playground command>
```

The response carries the command's outcome in-band:

```json
{
  "ok": true,
  "id": "ws-123456-7",
  "command": "create node root ...",
  "output": ["> create node root ...", "node root created"],
  "result": [ ... structured data, e.g. a run's output.body ... ]
}
```

Null fields are omitted (`error` appears only on failure, `result` only when the command yields
data). When `ok` is `false`, `error` carries the first failing line — read `output` for the full
picture, fix, and re-issue. The complete contract, including the `ok` derivation and the rules an
AI driver should follow, is in the [AI agent guide](ai-agent-guide.md).

Status codes: **200** executed (read `ok`/`error` in the body); **400** missing/empty/non-text
body; **404** no active session for that id — **operationally, a 404 means the session is gone**
(for example, the app was restarted): stop and obtain a fresh session id, because every command
against a dead id will keep failing. To read the current model for a live session,
`GET /api/graph/session/{id}`.

A minimal call:

```bash
SESSION_ID="ws-384729-17"
curl -sS -X POST "http://localhost:8300/api/companion/${SESSION_ID}/sync" \
  -H 'Content-Type: text/plain' \
  --data-binary $'create node root\nwith type Root\nwith properties\nskill=graph.math'
```

> **Retired:** the original fire-and-forget `POST /api/companion/{session-id}` (which returned
> only `{status:"accepted"}` and streamed the real outcome to the console) was **retired in
> 2026-09** — it hid errors from the caller and forced slower, sleep-padded drivers. The bare URL
> now answers 404; use `/sync`.

Under the hood, the endpoint (`post.companion.command.sync`) confirms the session is live, then
dispatches to a **singleton** command handler so commands execute in order without races. Like the
Playground itself, it is gated by `@OptionalService("app.env=dev")` — **do not expose it beyond
trusted dev environments** (there is no auth).

> **Restarting the app ends every session — export first.** The working graph lives in the
> session, not on disk: `export graph as {name}` before any restart (deploying a graph requires
> one), or the unexported work is lost. For a prototype or a demo the restart need not be a
> rebuild — see [Rapid prototyping — deploy without a rebuild](ai-agent-guide.md#deploy-without-rebuild)
> — and the shipped broker survives it: it reconnects, reports the new session id, and the agent
> re-imports the export before the humans re-subscribe.

## Turning dev mode on in your own app {#enabling}

The Playground is not a separate application — it rides along in any Mercury app that depends on
`minigraph-playground-engine`. Two things switch it on:

1. **`app.env=dev`** in `application.properties`. Every Playground service is annotated
   `@OptionalService("app.env=dev")`, so without this line none of them register.
2. **The dev-mode `rest.yaml` entries** — the companion endpoint, the live-model and
   describe-model reads, the two upload dialogs, and the state-machine inspector. A REST entry
   whose service is not registered is **skipped with a warning at start-up**, so the two settings
   belong together: `app.env=dev` without the routes gives you a WebSocket and no HTTP surface;
   the routes without `app.env=dev` give you a start-up log full of
   `Skip [POST] /api/companion/{id}/sync - Service ... not available`.
3. **The web application's two routes** — `get.index.html` at `/index.html`, which a request for
   `/` also reaches, and `get.ui.config` at `/api/ui/config`. The first serves the web
   application's entry page, the same page in every environment. The page asks the second what the
   application is, and shows the Playground when the answer reports dev mode: for any other value
   of `app.env`, or none, it shows a home view with the application's name and the service
   endpoints, so a production deployment never shows the Playground UI - and none of the
   Playground's code is fetched there. Without the `get.ui.config` entry the page shows the home
   view in dev mode too. A third entry binds `get.index.html` to `/json-path`, the route of the
   JSON-Path playground, so that a reload there returns the page. The entry page lives outside the
   static folder (`template/webapp.html` in the engine jar); without the `get.index.html` route,
   `/` falls through to the static `index.html` of `platform-core` or of the event script engine,
   a placeholder page.
   `playground.panel.name` renames the panel's heading, for example
   `-Dplayground.panel.name='My Awesome Dev Dashboard'`; without it the panel reads `Minigraph Playground`
   ([Configuration Reference](../configuration-reference.md#playground-panel-name)).

All three ship pre-wired in [`templates/starter-graph`](https://github.com/Accenture/mercury-composable/tree/main/templates/starter-graph)
— copy that directory and the Playground is live on first run. The
[distributed-cache example](https://github.com/Accenture/mercury-composable/tree/main/examples/distributed-cache-example)
shows the same wiring inside an app that also serves ordinary Layer 1 and Layer 2 endpoints: dev
mode is additive, so a real application can be co-authored in the Playground and still serve its
production routes. Remove the single `app.env=dev` line to close the whole surface for production.

> **The Inbox page is a second module, with a switch of its own.** The web application also holds
> the page of the [ask-a-person protocol](../ask-a-person-protocol.md)'s Inbox dashboard. It is no
> part of dev mode: [`inbox.ui.enabled=true`](../configuration-reference.md#inbox-ui-enabled) offers
> it at `/inbox` in every environment, and the engine then relays the page's calls under
> `/api/inbox/` to the dashboard of a language pack. The Playground example carries the `rest.yaml`
> entries and the Event-over-HTTP map; the starter template does not.

> **Depend on the graph engine alone.** `minigraph-playground-engine` pulls in
> `event-script-engine` and `platform-core` transitively — one dependency, all three layers. Until
> 4.12.14, adding the other two by hand could also hide the Playground: its page was the engine
> jar's static `classpath:/public/index.html`, `platform-core` ships a placeholder welcome page at
> the same resource path, and whichever jar came first on the classpath won — every test, `curl`,
> and companion command still succeeded while the browser showed the placeholder. Since 4.12.15 the
> page is served by `get.index.html` from outside the static folder - `template/webapp.html`, the
> web application's entry page - so the classpath order no longer decides what the browser shows:
> the engine jar carries no static `index.html`, and the other two jars' are placeholder pages.

## User–AI collaboration {#collaboration}

Put the two together and you get the seed of the framework's collaboration vision: a person watches
the Playground in the browser while an **AI companion** builds the graph through the companion
endpoint, one command per request, pausing for the human to confirm on the console between steps.
The human steers and certifies; the AI drafts and refines; both work on the *same* live model.

This is collaboration over a *model*, not over code — which is exactly the point of treating a
[Knowledge Graph as the application](index.md). Today the AI is an external session driving the
endpoint; maturing it into an integrated, pluggable companion is on the roadmap (see
[the maturity section](index.md#maturity)).

## See also {#see-also}

- [AI agent guide](ai-agent-guide.md) — the full companion contract for AI drivers (the `ok` derivation, self-correction rules, one-command-per-request).
- [Build your first Active Knowledge Graph](build-your-first-graph.md) — the command loop in a full walkthrough.
- [Built-in skills reference](skills-reference.md) — what `describe skill` documents in the console.
- [Knowledge Graph as Application](index.md) — the paradigm and where collaboration fits.
