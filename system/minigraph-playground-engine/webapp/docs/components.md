# Components

The component tree for one playground, as `Playground.tsx` composes it. The graph canvas and its
sub-components are in [graph-view.md](graph-view.md).

```
Playground
├── ToastContainer
├── ConnectionPopover                      (only during a create-connection session)
├── header: title, GraphSaveButton, SavedGraphsMenu, Console toggle, Workspace toggle,
│           Navigation ── SessionMenu, NavMenu "Tools", NavMenu "Quick Links",   help toggle (?)
├── ClipboardDuplicateDialog               (only while a clip collides)
└── panel group (react-resizable-panels)
    ├── left slot:  NodeEditPanel | MockUploadPanel | GraphSetPanel | SchemaPanel | LeftPanel ── Console (ConsoleMessage*) + CommandInput
    ├── right:      RightPanel ── tabs: PayloadEditor (+SampleButtons) | GraphView | GraphDataView
    │                             └── vertical split with HelpBrowser when help is open
    └── sidebar:    ClipboardSidebar ── ClipboardItem*, ClipboardItemContextMenu, ClipboardEmptyState
```

## Rules every component follows

- **No transport in components.** None of them subscribes to the `ProtocolBus`, calls
  `sendRawText` or reads `localStorage`; they receive classified events through the
  `classificationMap` prop and call parent callbacks. The commands behind those callbacks live in
  `Playground.tsx` and the hooks ([hooks-and-state.md](hooks-and-state.md)). Two exceptions by
  design: `MockUploadPanel` POSTs through `useMockUpload`, and `Navigation` connects and
  disconnects sockets through the WebSocket context. `RightPanel` keeps its help split in
  `sessionStorage`.
- **In-place editors, not modals.** `NodeEditPanel`, `MockUploadPanel`, `GraphSetPanel` and `SchemaPanel` take the console's slot;
  the parent swaps the slot and the console's open flag is never touched, so closing the editor
  gives the slot back to whatever it held. `ConnectionPopover` is a popover anchored at the gesture.
- **Escape closes the thing that opened last.** The node editor, the upload panel, the graph-set
  panel, the connection popover, the clipboard context menu and the sort popover each register a
  document-level Escape handler; an in-flight submit blocks closing, exactly like the disabled
  Cancel button.
- **Presentational components own only transient UI state** (an open flag, an inline form); all
  domain state and validation sit in the hooks.

## Console

### `Console` (`components/Console/Console.tsx`)

Props: `messages: {id, raw}[]`, `classificationMap?`, `onCopy`, `onClear`, `consoleRef`,
`onGraphLinkMessage?(msg)`, `onCopyMessage?()`, `onSendToJsonPath?(json)`,
`onUploadMockData?(uploadPath)`, `successfulUploadPaths?: Set<string>`.

Renders the "Console Output" header with copy-all and clear buttons, then the log
(`role="log"`, `aria-live="polite"`) with one `ConsoleErrorBoundary`-wrapped `ConsoleMessage` per
row, or the empty state "No messages yet. Use the Start button in the header to connect." The
parent owns `consoleRef` (auto-scroll lives in `useWebSocket`, plus a re-scroll when the console
remounts).

### `ConsoleMessage` (`components/Console/ConsoleMessage.tsx`)

Looks up its events in `classificationMap.get(msgId)` and renders by kind:

| Row | Rendering |
|---|---|
| JSON body (`json.response`) | collapsible tree (`react-json-view-lite`), top level expanded |
| graph link | the 🕸 icon; the row is a `role="button"` ("Click to load graph in Graph View") that calls `onGraphLink` |
| mock-upload invitation | ⬆ icon; a "⬆ Upload JSON…" button re-opens the upload panel for that path; a ✅ "Upload succeeded" badge once the path is in `successfulUploadPaths` |
| large payload | ⬇ icon (the content itself is appended as a separate JSON row by `useLargePayloadDownload`) |
| lifecycle JSON | the type icon (ℹ️ info, ❌ error, 👋 welcome) and the local time as `HH:MM:SS` (the full start time is the `session` command's) |
| anything else | plain text (markdown candidates are not rendered as markdown here; the help panel renders markdown) |

Per-row hover buttons: copy (📄 → ✅ for two seconds, via `useCopyToClipboard`), ➡️ "send to
JSON-Path" for JSON rows (sends the pretty-printed JSON), and the upload re-open. Invitation and
large-payload rows are never activatable as a whole row (WCAG: no nested interactive controls).

`ConsoleErrorBoundary` shows the raw text and logs to `console.error` if a row fails to render.

### `CommandInput` (`components/CommandInput/CommandInput.tsx`)

Props: `command`, `onChange`, `onKeyDown` (the history navigation from `useWebSocket`), `onSend`,
`sendDisabled`, `disabled`, `history` (newest first).

- A `role="combobox"` textarea that grows with its content; placeholder "Not connected" when
  disabled. **Send** button and hint line below.
- **Command palette** (the prompt icon next to the label): `COMMAND_QUICKSTART` rows from
  `utils/commandSuggestions.ts` (help, create, update, edit, delete node/connection/cache, connect,
  list nodes/connections, describe graph/node/connection/skill, export, import graph/node,
  instantiate (`start`), upload mock data, execute, inspect, run). Picking a row **replaces** the
  input with the row's template and refocuses the textarea.
- **History dropup** ("Recent Commands"): `useHistoryAutocomplete` filters the history by a
  case-insensitive prefix of the first line, at most 8 entries; navigated with
  `aria-activedescendant`, focus never leaves the textarea.
- The box's placeholder is "Enter command" ("Not connected" while offline); the keys are stated once,
  in the hint below it, as symbols: "⏎ to send · ⇧⏎ for new line · ↑↓ for history".
- Keys: `Enter` accepts a highlighted suggestion or sends; `Shift+Enter` inserts a newline; `Tab`
  accepts the active (or first) suggestion and is always consumed; `Escape` closes the dropup;
  `ArrowUp`/`ArrowDown` move in the dropup when open, otherwise reach the history only from the
  first/last line of the text. In the palette, arrows wrap and `Escape` returns to the textarea.

## Payload editor (JSON-Path)

### `PayloadEditor` and `SampleButtons`

Props: `payload`, `onChange`, `validation` (`{valid, error, type}` from `utils/validators.ts`),
`onFormat`, `onUpload?`. Shows the character count, a JSON/XML badge with ✅/❌, **Format** (JSON
only), **Upload** (only when `onUpload` is passed and the JSON is valid: it starts the
`upload` handshake, see [protocol.md](protocol.md)), the textarea and the error line.
`SampleButtons` renders the `SAMPLE_DATA` keys of `config/playgrounds.ts` grouped by prefix
(`json_*`, `xml_*`); a click replaces the payload.

## Panels and help

### `LeftPanel`

A pass-through that stacks `Console` over `CommandInput` and forwards their props.

### `RightPanel` (`components/RightPanel/RightPanel.tsx`)

Props: the tab set (`tabs`, `activeTab`, `onTabChange`), the payload editor props, the graph
props (`graphData`, `graphName`, `graphRunControls?`, `isGraphRefreshing?`, the clip and
authoring callbacks, `isConnected`, `supportsAuthoring`), `panelLayoutKey` and `helpPanel`.

- The tab strip renders only with more than one tab: "Payload Editor", "Graph" (with a 🕸 badge
  while a graph is loaded), "Raw" (the `graph-data` tab; its label was "Graph Data (Raw)" until
  2026-10-03). **Every enabled tab stays mounted** and is hidden by CSS, so the canvas keeps its
  zoom and pan.
- The graph file callbacks pass through: `onImportFiles?` and `onImportGraph?` to `GraphView`,
  `onDownloadGraph?` to both `GraphView` and `GraphDataView` (their toolbars' Download button),
  `onGraphImageSaved?` and `onGraphImageError?` to `GraphView` (the Export PNG toasts).
- With `helpPanel` set, the panel becomes a vertical split: the tab content above (`minSize` 0%),
  the help below (`minSize` 15%, default 45%). `helpPanel` may be a render function receiving
  `(toggleMaximize, isMaximized)`; maximize resizes to 0/100 and restore returns to the saved
  resting size. Dragging to ≥ 98% counts as maximized.
- `sessionStorage` keys `help-split-percent` (resting size only) and `help-split-maximized`
  (`'1'`/`'0'`): the split survives help toggles and playground navigation and clears with the
  browser tab, matching the engine session's lifetime.

### `HelpBrowser` (`components/HelpBrowser/HelpBrowser.tsx`)

Props: `activeTopic` (`''` = the root `help.md`; `'create'` = `help create.md`), `onNavigate`,
`onClose?`, `onToggleMaximize?`, `isMaximized?`, `contentProfile` (`'minigraph'` default, or
`'json-path'`).

Category tabs from `getHelpCategories(profile)` (Overview, Graph Model, Graph Skills, Instance
Model, Tutorials with the "Chapters" chip strip), a chip strip when a category has several pages,
maximize (⛶/⊞) and close (×) buttons, and the page as markdown (`react-markdown` + `remark-gfm`).
On the root page, list items that start with `help ` become buttons when the topic is bundled
("help create (node)" opens `create`). The body scrolls to the top on every topic change.
`useHelpScrollNavigation` flips to the previous/next page in the global order when the user keeps
scrolling past the top or bottom (120 px of overscroll with a rubber-band hint, 650 ms cooldown).
Content comes only from the bundled `data/helpContent.ts`; a missing topic shows
"`help <topic>` not found in the local bundle."

## Header bar

### `Navigation` (`components/Navigation.tsx`)

Props: `addToast`, `sessionCollaboration?` (null hides the Session menu). Renders:

- `SessionMenu` when enabled.
- **Tools** menu with an aggregate status dot (connected / idle / connecting / partial): a
  "Connect All" / "Disconnect All" button (connects only idle slots, disconnects connected and
  connecting ones) and, per playground, a `NavLink` with its dot plus a Start / Stop button whose
  title is the socket URL. The button is separate from the link so it never navigates. With
  `otherViews` set - the views of the page's other modules, which the module's `index.tsx` reads
  from `shell.entries` - the menu lists them below the playgrounds: the Inbox, where the engine
  offers it. With
  `onPackageGraphs` set (the Minigraph playground), the menu ends with **📦 Graph set packaging**,
  which closes the menu and opens the graph-set panel in the left slot, and with `onDeployGraphs` set
  **🚀 Graph set deployment**, which opens the same panel straight in its Deploy view (RFC-0017) - deploy
  and undeploy one click from the menu, as the other tools are.
- **Quick Links** (new tab): `/info`, `/info/lib`, `/info/routes`, `/health`, `/env` - the list of
  `src/kits/serviceLinks.ts`, which the shell's home view shows too.

Uses `useWebSocketContext()` directly: `getSlot(wsPath).phase`, `connect(wsPath, addToast)`,
`disconnect(wsPath)`.

### `NavMenu`

A dropdown primitive: trigger with an optional status dot and `aria-expanded`, a `role="menu"`
that is **unmounted while closed** (children lose their state on close), closing on the trigger,
an outside `mousedown`, or Escape (which refocuses the trigger). Nothing closes it when an item is
clicked, unless the children are a function of `close` and the item calls it (the Tools menu's
Graph set packaging does).

### `SessionMenu` (`components/SessionMenu/SessionMenu.tsx`)

Prop: `controller: SessionCollaborationController` (from `useSessionCollaboration`). The "Session"
NavMenu shows: the session id with a copy button (`navigator.clipboard`, check icon for 1.4 s),
"Started since …", a **+** toggle for the subscribe form (placeholder `ws-123456-1`, the Subscribe
button calls `controller.subscribeToSession`), the "Subscribed to" row with **Unsubscribe**, the
"Subscribers" list, **Reset Session** (shown only for a primary session that has subscribers), and
the controller's error line. While disconnected it says "Connect Minigraph to view session
details." The dot is connecting while a refresh is pending, connected once the id is known.

### `SavedGraphsMenu` and `GraphSaveButton`

`SavedGraphsMenu` ("Load Graph (N)"): one row per `localStorage` bookmark (name, saved date)
with **Load** (disabled while disconnected; sends `import graph from <name>`) and **Delete**
(removes the bookmark only, no confirmation). `GraphSaveButton` shows "💾 Save Graph" or
"✅ Saved: <name>" and opens an inline name form (pre-filled with the default name from
`useGraphSaveName`, "Overwrite?" when the name exists, Enter confirms, Escape cancels); `onSave`
receives the trimmed name and the parent runs `export graph as <name>`. It is disabled with no
graph or no connection (`connected` defaults to `false`, so the parent must pass it).

## Graph toolbar and data view

### `GraphToolbar` and `GraphRunControls` (`components/GraphToolbar/`)

`GraphToolbar` shows the graph name (default "Untitled"), "N node(s) · M connection(s)", optional
`extraActions`, then up to four icon buttons: **Import** (`onImport?`, disabled with
`importDisabledReason` as its tooltip — "Connect first to import a graph"), **Download**
(`onDownload?`, disabled without a graph; the tooltip names the file, `<graph-id>.json` from
`suggestGraphId(graphName)`), **Export PNG** (`onExportImage?`; the tooltip names
`<graph-id>.png`; disabled without a graph and while `exportingImage`) and **Copy**, which writes
the graph JSON (pretty-printed) to the clipboard. `GraphView` wires Import, Download and Export PNG
([graph-view.md](graph-view.md#image-export)); `GraphDataView` wires Download only.
`GraphRunControls` (rendered inside the toolbar by `GraphView`) is a `role="group"` with the three
steps **Instantiate**, **Upload** (optional) and **Run**:

| Phase | Instantiate label | Upload | Run |
|---|---|---|---|
| idle | Instantiate | disabled ("Instantiate the graph first") | disabled ("Instantiate the graph first") |
| instantiating / outcome-uncertain | Instantiating… / Waiting… (`aria-busy`) | disabled | disabled |
| ready | Instantiate (enabled: a fresh instance) | Upload (the tooltip says how many `input.body` paths and input headers the graph reads, or that uploading is optional) | Run |
| running | disabled | disabled | Running… |

Upload opens this session's mock-input form locally (`Playground.handleOpenMockUpload`,
`/api/mock/{sessionId}`); it sends no console command.

Each button has a tooltip with its purpose and the current reason when disabled
(`disabledReason`: "Load a graph first", "Connect first to run the graph", …); a disabled button's
wrapper is focusable so keyboard users can read it. The phase machine is `useGraphRunWorkflow`.

### `GraphDataView`

The raw graph JSON (the "Raw" tab) with the toolbar's "Expand all" / "Collapse all" actions, the
Download button (`onDownload?`) and a `JsonView`; "No graph data yet." when nothing is loaded.

### `GraphDownloadDialog` and `GraphImportConfirmDialog` (`components/GraphFileDialogs/`)

Native `<dialog>`s opened with `showModal()` (the `ClipboardDuplicateDialog` pattern), rendered by
`Playground` next to the toasts.

- **`GraphDownloadDialog`** (`defaultGraphId`, `supportsFolderPicker`, `onConfirm(graphId)`,
  `onCancel`): asks for the graph id the file is saved under. The id follows the engine's file-name
  rule (`GRAPH_ID_RE`: letters, digits, hyphen, underscore; the hint turns into an error and
  Download disables otherwise), the extension is always `.json`, and the hint says that the root
  node's name in the file becomes the graph id (as `export graph as` does) and where the file goes:
  the browser's "save as" dialog when `supportsSaveFilePicker()` (Chromium), else the download
  folder. `Playground.handleConfirmDownload` then calls `saveTextFile(buildGraphFileText(graph,
  id), graphFileName(id))` (`utils/graphFile.ts`) and toasts "Graph saved as …"; a cancelled
  native dialog toasts nothing.
- **`GraphImportConfirmDialog`** (`pending`, `onReplace`, `onCancel`): shown by `Playground` when
  `useGraphFileImport` parks a validated file because a graph is already loaded — "Replace the
  current graph?" with the file name, the node and connection counts and the root name, and the
  consequence (every member's draft is replaced, a graph instance is cleared, no undo).

## Toasts

`ToastContainer` (`components/Toast.tsx`) renders `useToast`'s list: an icon per type (✅ ❌ ℹ️),
click to dismiss, an optional action button (used for **Undo**). Auto-dismiss (3 s by default,
6 s for undo toasts) is timed in `useToast`.

## In-place editors and popovers

### `MockUploadPanel` (`components/MockUploadPanel/MockUploadPanel.tsx`)

Props: `uploadPath` (e.g. `/api/mock/ws-417669-24`), `onSuccess(body, uploadPath)`,
`onClose(uploadPath)`, `onError(message)`, and the optional `title`, `description`,
`inputPathHints`, `inputHeaderHints` and `submitLabel`. `Playground` passes a description (the JSON
becomes the instance's `input.body`, the optional headers its `input.header` and the optional model
variables its `model.{name}`; in a shared session every member's instance receives them), the
`input.body.*` paths the graph references and the input header names it references as hints, for the
toolbar's Upload step and the console row's re-open button alike. The JSON editor is labelled
**JSON payload (input body)**. Below it an optional **Input header** row editor (name and text value,
`+ Add header`; a value without a name and a duplicate name, case-insensitively, are refused inline)
collects mock request headers, which the engine processes as a request's (the names in lower case,
the correlation-ID header setting `model.cid`); an optional **Model variables** row editor (a name
under `model.`, a type - text, number, boolean or JSON - and the value, `+ Add model variable`; a value
without a name, a repeated name, an empty path segment and a value that does not read as its type are
refused inline, by `modelRowIssues`) collects mock model variables. `useMockUpload` posts the body
first, then the header rows to `${uploadPath}?namespace=header`, then the model variables to
`${uploadPath}?namespace=model`, so a failure names the step and a model variable the author names
wins over one a header derives. Headers or model variables alone are a valid upload.

A ribbon with the path and a close button, the hints (first six as `<code>`), a drop zone with a
hidden `.json` file input and "Browse file…", the textarea (focused on mount), the status line
("⚠ Invalid JSON — check syntax"), **Format**, **Cancel** and the submit button. Only a JSON
object or array can be submitted (`tryParseJSON`, primitives refused on purpose: the mock endpoint
is JSON-only). `Ctrl/⌘+Enter` submits, `Escape` closes unless an upload is in flight. The POST is
`useMockUpload` (raw textarea text, `Content-Type: application/json`); a non-2xx answer shows
"❌ Upload failed: HTTP <status> — <body>" inline and reaches the parent's toast. One panel is open
at a time; a further open request queues FIFO in `useMockUploadPanel`.

### `GraphSetPanel` (`components/GraphSetPanel/GraphSetPanel.tsx`)

Props: `controller` (the `useGraphSetPanel` return value, which owns the state and the transport)
and `supportsFolderPicker`. Opened from the Tools menu's **Graph set packaging** (assemble mode) or
**Graph set deployment** (the Deploy view, `openInDeploy`); the panel for graph
sets (ADR-0027): graph models packed together as one `<set>.pack`, checked by the deployment gate
as they are packed on the engine.

- **Assemble mode** (`📦 Graph set packaging`): a ribbon with the file name the set will be saved as and a
  close button; a drop zone with a hidden multi-file input and "Browse files…" that take several
  `.json` graph files at once (each becomes an entry named after its file, `<graph-id>.json`) or one
  `.pack` (which switches to inspect mode); **Add current graph** (the live graph as an entry named
  after its display name, the root node renamed as Download does; a re-add replaces it) and **Clear
  list**; the entries with their node and connection counts, a remove button each, and the engine's
  refusal reasons flagged in place (an id that breaks the file-name rule, a root name that differs
  from the id, a duplicate id); the manifest editor - the **Set name** (required, the file-name rule,
  the `.pack` suffix shown) and free field rows seeded with `version` and `description` (a blank value
  is left out; `set`, `format` and `format_version` are refused as the engine refuses them; `graph_id`
  must name an entry); the engine's refusal of the whole set as an inline banner; **Cancel** and
  **Pack and download**, enabled once there is an entry, no flag and a valid name. The footer says
  where the file goes (the native "save as" dialog or the download folder). The set name is focused
  on open; `Escape` closes unless a request is in flight.
- **Inspect mode** (`📦 Graph set`, after a `.pack` drop): the file name, the manifest as the package
  holds it, the graphs with their counts and an **Import as draft** button each (through the file-import
  path, so the UI asks before replacing a loaded graph), the drop zone again, **Back** and **Edit as
  new set** (the set's graphs and caller fields replace the editor's list, to pack it again). `Escape`
  goes back to the editor.

- **Deploy view** (`🚀 Deploy to this engine`, RFC-0017 D17), from the **Deploy…** button of the assemble
  footer or **Deploy to this engine** in the inspect view: the drop zone takes one `.pack` and deploys it;
  **Pack and deploy** packs the assembled set on the engine and deploys the bytes in one step; an optional
  **Expected SHA-256** is sent as `X-Graph-Set-SHA256`; the package's digest, computed in the browser, is shown
  with the answer or the refusal; the last deployment card shows the set, version, digest, graphs, outcome and
  the advisory rows (task routes known, unknown or remote; extension targets known, unknown or private); the
  **Deployed sets** table lists the engine's records with a status per set, **Refresh**, and **Undeploy**
  behind an inline confirmation. When the engine's switch is off (its entries are not served, 404; a 503 is the
  switch on with hot deployment turned off for the run), the view says so and names `graph.hot.deploy`. Escape goes back to the editor.

### `SchemaPanel` (`components/SchemaPanel/SchemaPanel.tsx`)

Props: `controller` (the `useSchemaPanel` return value, which owns the state and the transport),
`graphName` and `supportsFolderPicker`. Opened from the Tools menu's **Graph schema** or from the
root or end node editor's "Open the Schema panel…" link; the panel for the graph contract
(RFC-0007): the optional `schema` property on the root node (the request, `input.body` and
`input.header`) and on the end node (the response), each part a schema object in the closed
OpenAPI 3.0 subset the engines validate.

- **Ribbon and tabs** (`📐 Graph schema`): the graph name and the node of the current side; the
  **Input** (`root`) and **Output** (`end`) tabs, a dot on a tab with unsaved rows. The Input
  text says the request is validated at the root on every run; the Output text says the response
  schema is documentary.
- **Rows.** A body section (`input.body`, one row per path) and a header section
  (`input.header`, one row per header name): the path or name (the node grammar's rule, `[]` after
  an array), the type (`(any)`, string, number, integer, boolean, and for a body object or array;
  an array also has an item type), **req**, the description, an example, and the chips -
  `declared`, `discovered`, `from last run` or `new` (the tooltip names the referencing nodes),
  `used by <node>`, and a summary of the keywords the row carries unchanged (`enum (2) · minimum
  0`, edited in the node editor, never here). What the gate or the grammar would refuse is flagged
  in place (a blank or malformed path, a duplicate, a `[]` path that is not an array, a scalar with
  nested paths, a header with an object type). The engine's declaration-versus-model issues of the
  side are listed above the rows; a missing `root` or `end` node is said.
- **Footer.** **Fill from last run** (types and examples from the instance's `input.body`,
  `input.header`, `output.body` and `output.header` through `/api/inspect/{sessionId}/…`;
  "No instance data yet" before a run), **Reload** (discards unsaved rows), **Download YAML** (the
  draft's OpenAPI document from `GET /api/openapi/session/{sessionId}`), **Cancel** and **Save
  root schema** / **Save end schema**, enabled once the side has unsaved rows, no flag, the node
  and a connection. `Escape` closes unless a request is in flight; unsaved rows survive a close.

### `NodeEditPanel` (`components/NodeEditPanel/NodeEditPanel.tsx`)

Props: `mode` (`'create'` | `'edit'`), `formState` (`alias`, `nodeType`, `properties[{id, key,
value}]`), `phase` (`'editing'` | `'sending'`), `lockReason` (`null` | `'sending'` |
`'disconnected'`), `serverMessage`, `validationErrors`, `onFormStateChange`, `onSubmit`, `onClose`,
and the optional `onOpenSchemaPanel`, given for the `root` and `end` nodes in edit mode: a note
"This node carries the graph's request/response contract" with an "Open the Schema panel…" link
(the editor closes).

A form card coloured by the node type's accent (`utils/minigraphNodeTheme.ts`): the ribbon (alias
input in create mode, text in edit mode; the type badge; close), the server message and validation
alerts, the "type" input, property rows (⠿ grip, key input, value textarea sized 1–10 rows,
remove) and "+ Add Property", then **Cancel** and **Create Node** / **Save Changes**. Rows can be
reordered by drag and drop and are kept sorted by key: rows sharing a key use the `[]` append
signature, so their order is the array order on submit. Initial focus: alias (create) or type
(edit). `Escape` closes unless sending; inputs lock while sending or disconnected. Validation,
transport and result matching are `useGraphAuthoring`'s ([graph-view.md](graph-view.md)).

### `ConnectionPopover` (`components/ConnectionPopover/ConnectionPopover.tsx`)

Props: `formState` (`sourceAlias`, `targetAlias`, `relation`), `phase`, `lockReason`,
`serverMessage`, `validationErrors`, `anchor` (viewport point of the drop; null = top centre),
`onFormStateChange`, `onSubmit`, `onClose`. A `role="dialog"` "Create connection from A to B":
the relation chips from `graphActions/connectionRelations.ts` (fetch, details, ext-call, mapping,
compute, calculate, evaluate, fork, join, one, two, three, more, done, complete, finish, positive,
negative), a custom relation input (autofocused, Enter submits) and **Connect**. Clicking a chip
sets the relation and submits once the new value has come back through props. Positioned 14 px
below the anchor and clamped 12 px inside the viewport; `Escape` or a pointer-down outside closes
it unless sending.

## Workspace clipboard sidebar

### `ClipboardSidebar` (`components/ClipboardSidebar/ClipboardSidebar.tsx`)

Props: `connected`, `onPasteToInput(item)`. Reads the `ClipboardContext` (IndexedDB-backed items,
`removeItem`, `clearAll`). Header "Workspace" with **Clear**, a **Sort** popover (Recent, Type,
Alias, Source, Connections, Property with a key input; direction; defaults from
`getDefaultClipboardSortDirection`), the item list (or "Loading…" / `ClipboardEmptyState`), an
inline "Inspect node <alias>" JSON panel, and the item context menu ("Paste to Input" when
connected, "Inspect"). Sort state is local and not persisted. A menu or inspect panel whose item
vanished (removed in another tab) closes itself.

### `ClipboardItem`, `ClipboardItemContextMenu`, `ClipboardDuplicateDialog`, `ClipboardEmptyState`

`ClipboardItem` shows the node preview (`MinigraphNodeBody` with alias, first type and
properties) and "Clipped <relative time> from <source>"; it is draggable (MIME type
`application/x-minigraph-clipboard-item`, payload = the item id) and opens its menu on right-click,
the ContextMenu key or Shift+F10. The menu clamps 16 px inside the viewport and closes on outside
pointer-down, Escape, scroll or resize. `ClipboardDuplicateDialog` is a native `<dialog>`
("Duplicate Node… Replace it with the new snapshot?") with Cancel / Replace; `Escape` cancels.
`ClipboardEmptyState` says "Right-click a node in the Graph view to get started."
