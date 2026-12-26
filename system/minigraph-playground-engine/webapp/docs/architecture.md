# Architecture

A single-page React application in two parts: a small **shell** that every environment loads, and
**modules** that the shell loads on demand. The shell asks the engine what the application is and
registers the modules on offer. There are two modules: the **Playground**, offered in development
mode alone, and the **Inbox**, the page of the ask-a-person protocol's Inbox dashboard, for every
environment in which the engine offers it. An engine offers the Inbox when `inbox.ui.enabled` is
`true`: it names the module in its answer to the config call and relays the module's calls under
`/api/inbox/` to the dashboard (RFC-0024's build, step 3). With no module at `/`, the shell shows
its home view there.

The Playground talks to a MiniGraph engine over one WebSocket per playground and a handful of REST
endpoints. The engine owns every graph, instance and session; the Playground mirrors what the
engine acknowledges and turns gestures into the same console commands a user could type. Nothing in
it infers graph state that the backend has not confirmed in a line of text.

## Stack

React 19 with the React Compiler (`babel-plugin-react-compiler`, so components are written without
manual memoisation for rendering concerns), TypeScript 5.9 in strict mode, Vite 8 (Rolldown),
react-router 8, `@xyflow/react` 12 for the canvas, `react-resizable-panels` for the layout,
`react-markdown` + `remark-gfm` for help pages, `react-json-view-lite` for JSON rows, `idb` for the
workspace clipboard. Tests: Vitest 4 with happy-dom and Testing Library. Versions and scripts:
[build-test-deploy.md](build-test-deploy.md).

## The shell and the modules

```
src/
  shell/
    main.tsx                 entry: asks the engine (GET /api/ui/config), then renders the App
    config.ts                the config call and its fallback (no development mode, no module)
    api.ts                   the shell's interface: UiConfig, UiModule, ModuleEntry, Shell
    registry.ts              which modules are registered, the view for a path, the page's views
    request.ts               the request helper: a call to the server that serves the page
    stream.ts                the stream helper: server-sent events read with fetch
    App.tsx                  the router; shows a module, the home view, or the way back to "/"
    ModuleHost.tsx           loads a module's chunk the first time one of its routes is opened
    Home.tsx                 the home view: the application's name and the service endpoints
    index.css                the global stylesheet: the colours, radii and fonts every view uses
  modules.ts                 the registry: one line for each module
  modules/playground/        the Playground module (below)
  modules/inbox/             the Inbox module (below)
  kits/                      code that the shell and a module, or two modules, both use
  test/                      the test setup, and the tests of a whole page (the shell with a module)
```

- **The shell asks first.** `main.tsx` calls `GET /api/ui/config` before it renders anything. The
  engine answers with the mode (`dev`), the application's `name`, the `panel_name` and the
  `modules` on offer. Any failure - an application whose `rest.yaml` has no such entry, an error
  status, no network - gives the fallback: no development mode and no module, so the page shows
  the home view.
- **What is registered.** A module is registered when the engine names it among its `modules`, and
  a module whose `availability` is `dev` needs development mode as well (`registry.ts`). The
  answer is a courtesy to the page and not a gate: every Playground service is absent outside
  development (`@OptionalService("app.env=dev")`), whatever a page shows.
- **Routes.** A module declares its views (`entries`: a title and a route). The shell shows the
  module on each of its routes and below them, keeps it mounted while the path stays on its
  routes, shows the home view at `/` when no registered module has an entry there, and leads any
  other path back to `/`. The module renders its own `<Routes>`.
- **A module is a chunk of its own.** `modules.ts` imports a module's description (`module.ts`)
  and nothing else; the code is reached through the description's `load: () => import('./index')`.
  The entry page therefore loads the shell, React and the router - about 240 kB - and a page
  outside development never fetches the Playground or its libraries. The Inbox is a chunk of
  about 35 kB that needs React and the router alone. `vite.config.ts` gives React a chunk of its
  own and makes it first, which is what keeps it out of the libraries' chunks.
- **What the shell hands a module** (`Shell` in `api.ts`): `config`, what the engine reported;
  `entries`, every view that the page offers - the home view where the root shows it, and each
  registered module's views - from which a module builds the links to the others; `request`, the
  one way a module calls the server, where the session's authorization is added once the sign-in
  is built; and `events`, a stream of server-sent events read with `fetch`. A stream that ends or
  fails is opened again after a pause that grows from a second to half a minute, and at once when
  the device is online again; the path is read for every connection, so a module that keeps a
  cursor writes it into the path.
- **Moving between modules.** The shell draws no bar of its own. Each module shows the other
  views in its own frame: the Playground at the foot of its Tools menu, the Inbox in its header.
- **A module stands alone.** It imports from `src/shell/api.ts` and from `src/kits/`, never from
  another module and never from the rest of the shell. `src/shell/__tests__/boundary.test.ts` reads
  the imports of every source file and fails on one that crosses the boundary. The interface is
  the web application's own structure and no contract for an application outside this folder.

## The Inbox module

The page of the Inbox dashboard: the questions that an application asks a person, their answers
and comments, the history and the transcripts. It calls the Inbox Dashboard API
(`docs/guides/inbox-dashboard-api.md` at the repository root) under `/api/inbox/` and holds
nothing that answers a question: the dashboard keeps each question's resume link and sends the
reply itself.

```
src/modules/inbox/
  module.ts                  the description: id `inbox`, availability `always`, the entry `/inbox`
  index.tsx                  the module: the provider above its <Routes>
  routes.ts                  the module's routes, all at `/inbox` and below
  types.ts                   what the API carries: a row, a comment, a page, an outcome
  client.ts                  the eight calls over the shell's request helper; InboxError
  model.ts                   the pure half: merging rows and comments, a list's window, the filters,
                             an answer's values, what a person reads
  InboxContext.tsx           the module's state and its one stream
  useListWindow.ts           reads one list a page at a time
  identity.ts                the name a person types while the dashboard asks nobody to sign in
  unread.ts                  what this device has read
  components/                Layout, Waiting, MessageView, Question, Comments, History, Transcripts
  inbox.module.css           the module's styles, on the shell's variables
```

- **The order is the API's own** (*Building a page on it*): the configuration, then the stream,
  and a list only once the stream has said `ready`. A change between a list and the stream is
  therefore told and never missed. The page keeps the highest change sequence that the stream has
  told and comes back with `?since=<seq>` after a break, and the dashboard first tells what
  changed meanwhile, so a list is not read again.
- **One store, many views.** Every row and comment that a call or the stream brings is merged into
  one map (`InboxContext`): of two versions of a row the later change stands. A view shows what
  the map holds of its kind. The module's provider is above its routes, so the stream and the
  store survive a move between its views.
- **A list is read a page at a time, and a view shows no row below what it has read**
  (`ListWindow` in `model.ts`). The API lists newest first, so a view vouches for every matching
  row down to the last row of its last page. A row that changes below it - a question that is
  assigned to somebody, say - is in the store and is shown once the view reads that far. How far
  each list was read is kept for the module's life, by the list's key.
- **What narrows a list.** The text search and "assigned to me" are parameters of the API, so the
  dashboard finds what the page has not read. The graph and the screening narrow what the page
  has read: the API has no parameter for them.
- **An answer.** A submit makes the question `pending`. The engine's outcome decides what follows:
  accepted, the question is `answered` once the engine's answer message arrives by the stream;
  refused, the page shows the engine's reason and the question is open again with what the person
  filled in.
- **Who is at the page.** While the dashboard asks nobody to sign in (`auth: none`, for
  development) the page sends the name that the person types in `X-Inbox-User`. Where the
  dashboard asks for a sign-in the page says so and shows nothing: the sign-in is a later step.
- **Unread is the device's own state** (`unread.ts`, in `localStorage`): a baseline - the change
  sequence at the device's first visit - and the messages opened since. Nothing of it is sent.
  A device that was here before reads the API's replay from its baseline once the stream is ready
  (`client.replay`, a page at a time), so that what is unread is the same on every view after a
  reload: a view reads the list it shows and no more. The replay's rows join the store, and a
  view still shows no row below what its own list has read. A replay that fails is read again
  when the stream is ready the next time.
- **Tests.** The module's own tests cover the pure half and the client. The page as a whole - the
  shell with its two helpers, the registry and the module loaded as the shell loads it - is tested
  in `src/test/__tests__/inboxPage.test.tsx` on a stand-in for the dashboard
  (`src/modules/inbox/__tests__/standIn.ts`), in which a test plays the engine, the notify topic
  and another gateway. A test of a whole page lives in `src/test/`, the one place that may import
  both the shell and a module.

## The Playground module

Unless it starts with `src/shell/`, `src/kits/`, `src/test/` or `src/modules/inbox/`, a source path
in these pages is relative to `src/modules/playground/`.

```
src/modules/playground/
  module.ts                  the description: id, availability, the two entries, load
  index.tsx                  the module: the connection manager and one <Route> per playground
  config/playgrounds.ts      the two playground declarations, feature flags, limits, sample payloads
  contexts/
    WebSocketContext.tsx     navigation-persistent sockets, one slot per wsPath; message log; ping
    ClipboardContext.tsx     workspace clipboard over IndexedDB + BroadcastChannel
  protocol/
    events.ts                the typed event union (discriminated on `kind`)
    classifier.ts            classifyMessage(): one raw backend line -> ProtocolEvent[]
    bus.ts                   ProtocolBus: synchronous typed emitter
    useProtocolKernel.ts     classifies new messages once and emits them on the bus
  utils/messageParser.ts     the regexes behind the classifier (graph links, uploads, mutations, node results)
  session/                   session collaboration: parser of the session text lines + the view-model hook
  graphRun/                  run-workflow protocol helpers (command text, terminal lines, input.body hints)
  hooks/                     one hook per concern (socket, graph data, auto-refresh, run workflow, undo, help, ...)
  graphActions/              pure authoring helpers: command builder, validation, connection edits, undo recipes
  clipboard/                 pure clipboard helpers: db schema, sorting, paste plans, drag payloads
  components/                Playground.tsx (the orchestrator) and the UI components
    GraphView/               the React Flow canvas, node renderer, context menus, minimap
    GraphAuthoring/          useGraphAuthoring: the create/edit/connect session state machine
  utils/graphTransformer.ts  layout + edge routing from MinigraphGraphData to React Flow nodes/edges
  data/helpContent.ts        the help pages, compiled in from the engine's src/main/resources/help/*.md
```

## Runtime layers

```
 engine (Java or Rust)  ──WebSocket text lines──▶  WebSocketContext slot (messages[], phase, epoch)
                                                        │ messages
                                                        ▼
                                              useProtocolKernel ──▶ classifyMessage ──▶ ProtocolBus.emit
                                                        │                                   │ typed events
                                                        ▼                                   ▼
                                               classificationMap            hooks: useAutoGraphRefresh, useGraphRunWorkflow,
                                              (msgId -> events,             useSessionCollaboration, useGraphAuthoring,
                                               for console rendering)       useGraphUndo, useAutoHelpNavigate, useLargePayloadDownload,
                                                                            useMockUploadPanel, useGraphSaveName, ...
                                                        │                                   │
                                                        ▼                                   ▼
                                                   Console rows                  state + commands back to the engine
                                                                                 (sendRawText) and REST fetches
```

1. **Transport** — `WebSocketContext` lives *above* the router, so sockets survive navigation between
   playgrounds. Each `wsPath` has a slot: `phase` (`idle` | `connecting` | `connected`), a monotonic
   message id, the message log (capped at 200), and `connectionEpoch` (the id of the "connected" row —
   a new epoch means a new backend session). The provider auto-connects every configured playground
   on mount; the Start/Stop button connects with toasts. Keep-alive pings go out every 20 s and
   ping/pong frames never reach the console.
2. **Protocol kernel** — `useProtocolKernel` classifies every new message exactly once
   (watermark on the message id) and emits the resulting typed events on the playground's
   `ProtocolBus`. `classificationMap` covers *all* visible messages so `ConsoleMessage` can render a
   row by its classification. The classifier is pure and is the only place that knows the backend's
   text patterns ([protocol.md](protocol.md)).
3. **Hooks** — each concern subscribes to the bus and keeps its own small state machine; the
   subscriptions are the integration points. The engine is authoritative: a hook moves to a new
   state only on an acknowledged line (instance created, mutation confirmed, session status) and
   treats a graph mutation while a command is outstanding as "outcome uncertain" because the text
   protocol has no correlation ids.
4. **Components** — `Playground.tsx` composes everything for one playground from its config; the
   components below it are presentational or own only local UI state
   ([components.md](components.md), [graph-view.md](graph-view.md)).

## Playground.tsx, the orchestrator

For one `PlaygroundConfig` it creates the `ProtocolBus`, runs the kernel, and wires the hooks:

- `useWebSocket` (console state, history, the `load`/`upload` handshakes, local interception of
  bundled help commands) and `useProtocolKernel`.
- `useSessionCollaboration` first, because the session id it captures from the `session` round-trip
  on mount is what addresses the live graph endpoint `GET /api/graph/session/{id}`.
- `useGraphData` (fetch + reveal the Graph tab) and `useAutoGraphRefresh` (re-fetch on mutation
  events; clear on session reset).
- `useGraphUndo` with pre-mutation snapshots captured in refs, pushed as compensating commands
  only once the backend accepts the mutation.
- `useGraphAuthoring` with a `createGraphAuthoringExecutor(ws.sendRawText)`; the create/edit panel
  and the connection popover render from its state.
- `useGraphRunWorkflow` (Instantiate / Run), `useMockUploadPanel` (the upload form in the left
  slot), `useGraphFileImport` (a graph file as the draft), `useGraphSetPanel` (the graph-set panel
  in the left slot), `useSchemaPanel` (the schema panel in the left slot), `useLargePayloadDownload`, `useAutoHelpNavigate`, `useSavedGraphs` +
  `useGraphSaveName` + `useSavedGraphWorkflow`, `useSendToJsonPath`, the clipboard context.

Layout: a horizontal `react-resizable-panels` group — the **left slot** (the node editor, or the
mock-upload form, or the graph-set panel, or the console, in that priority), the **right panel**
(tabs: graph / graph data / payload, with the help browser splitting it vertically) and the optional
**workspace sidebar**. Default widths are one third for the console (30% for the in-place cards),
20% for the sidebar, the right panel takes the
complement; the split is deliberately not persisted across page loads (a saved drag kept looking like
a wrong default). On viewports narrower than 768 px the group stacks vertically.

## State ownership

| State | Owner | Persistence |
|---|---|---|
| Socket phase, message log, connection epoch, pending cross-playground payload | `WebSocketContext` | memory (survives navigation) |
| Command text, history cursor, draft | `useWebSocket` local reducer | memory; history in `localStorage` (50 entries) |
| Payload editor text | `Playground` via `useLocalStorage` | `localStorage` per playground |
| Live graph (`MinigraphGraphData`), selected right tab | `useGraphData` | memory; tab in `localStorage` |
| Session id, subscriptions, pending session command | `useSessionCollaboration` | memory (reset on reconnect) |
| Run phase (idle → instantiating → ready → running) | `useGraphRunWorkflow` | memory |
| Authoring session (create / edit / connect form, phase, server message) | `useGraphAuthoring` | memory |
| Undo stack of compensating commands | `useGraphUndo` | memory |
| Help topic, help/console/sidebar open flags, minimap toggle, compact nodes | `useLocalStorage` keys | `localStorage` |
| Saved graph snapshots, untitled counter | `useSavedGraphs`, `useGraphSaveName` | `localStorage` |
| Workspace clipboard items | `ClipboardContext` | IndexedDB (shared across tabs via BroadcastChannel) |

The complete key list is in [hooks-and-state.md](hooks-and-state.md).

## Design decisions that must survive a change

1. **The backend is the source of truth; the UI mirrors acknowledgements.** Graph, instance and
   session state move only on classified backend lines. This is why hooks quarantine an outstanding
   command after a mutation (`outcome-uncertain`) instead of guessing.
2. **Every UI mutation is a console command.** The node editor, the connection popover, drag-to-
   connect, delete keys, clipboard paste and undo all build text through
   `graphActions/minigraphCommandBuilder.ts` and send it with `sendRawText`. The engine stays a
   lightweight command executor and a collaborator sees the same commands in its own console.
3. **Undo is compensation, not rollback.** A mutation's inverse (delete the created node; re-issue
   the previous `update node`; reconnect the removed relations) is captured *before* the command and
   pushed *after* the backend accepts it. Ctrl/Cmd+Z and the toast's Undo button replay it.
4. **The live graph comes from `GET /api/graph/session/{id}`**, never from the `/api/graph/model/…`
   links in the console: those describe temp files for humans. Mutations re-fetch the live endpoint
   (debounced 300 ms for node commands, immediately for an import).
5. **One classifier, pure, fixture-tested.** New backend lines get a classifier rule and a fixture
   entry; components never regex the raw text themselves.
6. **`WebSocketProvider` stays above the module's `<Routes>`** (`index.tsx`) and socket instances
   live in refs, never in React state: moving either breaks navigation-persistent connections or
   causes render storms. It stays inside the module, so that a page which never shows the
   Playground opens no WebSocket.
7. **Help is bundled.** The help panel works before connecting and `help`/`describe skill` for a
   bundled topic never round-trips; the price is that a help edit needs a bundle release
   ([build-test-deploy.md](build-test-deploy.md)).
8. **Equal partners in a session.** A subscribed session can run the graph; the engine runs a
   subscriber's command through the primary in every member's session. The only role-specific UI
   is the Session menu (subscribe / unsubscribe / reset).

## Where to go next

- The exact lines and patterns: [protocol.md](protocol.md).
- Component by component: [components.md](components.md) and [graph-view.md](graph-view.md).
- Hooks, state machines and storage keys: [hooks-and-state.md](hooks-and-state.md).
- Changing things safely: [extending.md](extending.md).
