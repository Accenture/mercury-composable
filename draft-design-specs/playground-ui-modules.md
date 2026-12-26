# The Playground UI from modules - one bundle served by the engine in every environment, with the Inbox dashboard as the module that also runs in production - design spec

**Status:** ROUND 2 - round 1 was written on 2026-12-22 (Claude Code for the maintainer) from the maintainer's design
note of that day and his rulings R5 and R6 on the ask-a-person protocol. Round 2, 2026-12-23, records his review of
round 1 (section 17). The build started on 2026-12-25 on his word: steps 1 to 3 of section 12 are built - the
shell with the Playground as its first module, the Inbox module in the web application, and the relay that leads
the Inbox's calls to the dashboard, in both engines behind `inbox.ui.enabled` - and section 18 records what the
build set. Steps 4 to 6 are not built: the page has no sign-in of its own yet, so an engine offers the Inbox of a
dashboard that asks nobody to sign in. Raised as RFC-0024 in
[`docs/arch-decisions/RFC.md`](../docs/arch-decisions/RFC.md).
**Serves:** `bp-agent-orchestration` → `vision-mercury-composable` (the collaboration foundation of both tracks, and
Track 2's person in the loop).
**Builds on:** RFC-0022, since 2026-12-25 ADR-0043, [`ask-a-person-protocol.md`](./ask-a-person-protocol.md): the
Inbox dashboard's backend and its API (that paper's section 12) are what the Inbox module calls. The shell and the
move of the Playground into a module (step 1 of section 12 here) depend on nothing and can start first.
**Replaces on acceptance:** the React application of ADR-0039, `extensions/agent-question-ui` in the Node.js pack, and
the engine's plain service page.
**Repo scope:** here - the web application `system/minigraph-playground-engine/webapp`, its committed bundle, the
engine module's entry page and a few functions; the Rust port takes the bundle by `release:all` and the same
functions. The Node.js pack loses its UI subproject and both packs the copy of its bundle.

---

## 1. Why

The maintainer's note (2026-12-22): rewrite the UI in a micro-frontend design. The Playground UI holds three modules -
the MiniGraph playground and the JSON playground in development, and the Inbox dashboard UI in development and in
production, with an extension hook for sign-in. The Inbox UI reaches composable functions in a language pack through
the engine, "therefore, the minigraph-playground is the only user facing UI". The plain page of the engine goes: the
UI "asks the engine at startup time if it is running in dev mode".

His ruling R5: the modules are built into one bundle, and the design is modular because "we want to use this as a
template for the fields to implement their own UI dashboard". His ruling R6: the UI is not trusted and needs a login
mechanism; the framework provides a sample and the field integrates its own identity provider.

His review of 2026-12-23 refines R5 (section 17): what the field builds on is the Inbox dashboard's API, and no
module is published as a template. The modular design serves the UI's own growth - the Playground is decomposed
further in a later sprint - and a longer-term micro-frontend design is discussed in another sprint.

## 2. What exists

- **One single-page application for the Playground** (React 19, React Router, Vite, Vitest; 61 test files). Its two
  playgrounds are one component, `Playground.tsx`, configured twice by an array in `src/config/playgrounds.ts`, with
  flags that switch features on. One connection manager above the router opens a WebSocket for each entry when the
  page loads. Nothing is loaded lazily, and there is no boundary that could be called a module: the application's
  own code is one chunk of about 730 KB.
- **The engine serves two pages.** `get.index.html` returns the Playground's entry page when `app.env` is `dev` and
  a plain "MiniGraph Service" page otherwise, and writes `playground.panel.name` into the page. The UI asks the
  engine nothing about its mode. Every Playground service is absent outside development
  (`@OptionalService("app.env=dev")`).
- **A second application for a person's questions,** in the Node.js pack: four screens, a sign-in by Authorization
  Code with PKCE, a stream read with `fetch`. It is built there and its bundle is committed into both packs, each of
  which serves it from its own origin.
- **Two legacy pages,** raw WebSocket consoles at `/api/ws/{id}`, linked from the navigation with a fixed address.

## 3. Principles

- **P1 - One UI, served by the engine.** A person meets one address. What runs behind it - an engine, a language
  pack - is not their concern.
- **P2 - Modules in one bundle.** The modules are composed when the bundle is built. The bundle stays one committed,
  reproducible build, deployed into both engines, as it is today.
- **P3 - A module stands alone.** It imports from the shell's small interface and from shared kits, never from
  another module. That is what lets the Playground be decomposed further without touching the Inbox.
- **P4 - The engine decides the mode; the UI reflects it.** A module that is absent from the page is a courtesy. The
  gate is on the server, where every development service is absent outside development, and that does not change.
- **P5 - The browser is not trusted.** It signs in, it never holds a resume token, and it reaches the dashboard only
  through calls that the dashboard authenticates itself.
- **P6 - The engine relays and does not decide.** For the Inbox it forwards a request and a stream. It holds no
  inbox data and no identity logic.

## 4. The shell

The shell is the part of the bundle that every environment loads. It does six things:

1. **It asks the engine what it is.** One call at startup, `GET /api/ui/config`, served by a function that exists
   in every environment: the mode (`dev` or not, from `app.env`), the panel name, and which modules the application
   offers. This replaces the server's choice between two pages and the value written into the page.
2. **It registers modules.** One file lists them. A module whose availability is `dev` is registered only in
   development; a module that needs something the engine does not report is left out.
3. **It routes and navigates.** A route prefix and a navigation entry for each registered module, and a home view.
   Outside development, with no module offered, the home view is what the plain page was: the application's name and
   the links to its actuator endpoints.
4. **It loads a module when its route is first opened,** as a chunk of its own. A production page never fetches the
   Playground's code.
5. **It holds the session.** The sign-in of section 8, and a request helper that adds the session's authorization.
6. **It offers a stream helper:** a stream of events read with `fetch`, with replay from the last event's id.

## 5. The module contract

```ts
export interface UiModule {
  id: string                                  // 'playground', 'inbox'
  availability: 'dev' | 'always'
  offered?: (config: UiConfig) => boolean     // e.g. the engine reports the inbox
  entries: ModuleEntry[]                      // a title and a route for each view in the navigation
  load: () => Promise<{ default: React.ComponentType<{ shell: Shell }> }>
}

export interface Shell {
  config: UiConfig                            // what the engine reported
  session: Session | null                     // who is signed in
  request: (path: string, init?: RequestInit) => Promise<Response>
  events: (path: string, onEvent: (event: StreamEvent) => void, lastId?: string) => () => void
}
```

- **The layout.** `src/shell/` (the entry, the router, the navigation, the session, the two helpers),
  `src/modules/<id>/` (a module with its components, its client, its styles and its tests), `src/kits/` (code that
  more than one module uses), and `src/modules.ts`, the registry.
- **The boundary is tested.** A test reads the imports of every file under `src/modules/` and fails when one module
  imports another, or reaches into the shell past its interface. No lint dependency is added for it.
- **Adding a module** is a folder and one line in the registry. The web application's own page on extending it says
  so, with the Inbox module as the worked example.
- **The interface is internal.** It is the web application's own structure and not a published contract, so the
  later sprint on the micro-frontend design may change it (ruled, Q1 and Q6). What the field builds on is the
  dashboard's API.

## 6. The modules

### 6.1 The Playground, in development

The two playgrounds are one component and one connection manager, so they are **one module with two entries**, the
graph playground and the JSON-path playground. Ruled on 2026-12-23 (Q1): two modules for now, and the Playground is
decomposed into further modules in a later sprint. The move is of files, not of behaviour: today's `components`,
`hooks`, `protocol`, `contexts` and the rest go under the module, and the connection manager moves from above the
router into the module, so that a page in production opens no WebSocket. The 61 test files move with their code.
The help pages and their rule - a help edit needs a bundle release in both engines - are unchanged.

### 6.2 The Inbox, in every environment

A new module, written against the dashboard's API (RFC-0022, section 12.3) and drawing on the screens of ADR-0039's
application. A person uses it on a laptop or a phone that is not always connected.

- **Inbox.** The questions that wait, in the order they were asked, with a text search and filters for the graph,
  the screening and "assigned to me". A question that an AI agent screens first is shown as such until it is handed
  over. The list is paged, since an inbox that nobody answers grows to hundreds of messages. New messages arrive by
  the stream, and a device that reconnects replays from its last event.
- **A question.** The summary, the details and the facts shown with it; each item with the control for its kind - a
  yes and a no, the options, a text field - and a note; the submit. After a submit the question shows as pending,
  and as answered when the answer arrives, with who answered and through which gateway. A refusal is shown with its
  reason and the question is open again. Below it: the comments, a field to add one and to ask another person to
  follow up, the notifications that followed, and the link to the transcript.
- **History.** Every question, answer and notification, newest first, with the same search.
- **Transcripts.** The conversations of a case and their turns, as the model exchanged them.
- **Unread** is the device's own state, kept in the browser, as ADR-0039 ruled for `seen`.

## 7. Reaching the dashboard through the engine

The Inbox dashboard runs in a language pack. The browser calls the engine, and the engine forwards.

- **A `rest.yaml` entry cannot name a remote function.** REST automation skips an entry whose `service` is not
  registered locally, and answers 503 for one that disappears; the Event-over-HTTP map is not consulted there. The
  same holds for an entry's `authentication` function. Sending an event to a route does consult the map.
- **So the engine has a relay.** The entries under `/api/inbox/` are bound to a local function that forwards the
  request, as REST automation built it, to the dashboard's function over the Event-over-HTTP map and returns its
  answer. The dashboard's function receives the same input as when its own `rest.yaml` calls it.
- **The stream has a relay too.** `GET /api/inbox/events` is a `stream: true` entry on a local interceptor that
  forwards with the caller's reply address, so the dashboard's events reach the browser as Server-Sent Events. This
  is the chain that the progressive-rendering report proved, with both engines at the edge and both packs behind
  them.
- **The relay is switched on by one key,** `inbox.ui.enabled`, off by default. With it off, the engine reports no
  inbox, the shell registers no Inbox module, and the entries answer 404. The dashboard's address is the map's
  entries for its routes, as for any pack function.
- **A field's own dashboard** needs none of this: it calls the dashboard's API on the pack's host.

## 8. Sign-in

- **The dashboard authenticates every call itself** (ruled, Q2). The relay forwards the `Authorization` header
  untouched. The dashboard resolves it to a person through one identity function, on the relayed path and on its own
  HTTP path alike, and that person is what it states as `answered_by`. The engine is told nothing it must be trusted
  for, so a caller that reaches the pack's event endpoint without a valid token gets nowhere. A relayed call does not
  pass the pack's `rest.yaml`, so the function resolves the person itself; section 12.5 of the protocol's spec says
  the same since its round 2.
- **The hook is two seams.** In the dashboard, the identity function: the field replaces it to integrate its
  identity provider. In the shell, a `SignIn` interface - who is signed in, sign in, sign out, the header for a
  request - of which the field replaces the implementation.
- **The sample** (ruled, Q3) is what ADR-0039's applications already hold, moved behind the two seams: an access
  token validated against an issuer's published keys in the dashboard, Authorization Code with PKCE in the browser,
  the issuer and the client named by `GET /api/inbox/config`, and a development realm in a container. In
  development the mode is `none`: a name typed into the page.
- **The Playground has no sign-in,** as today: it exists in development only.

## 9. The entry page

There is one entry page in every environment. The engine's choice between `template/playground.html` and
`template/index.html` goes, and with it the plain page, its copy under `public/`, and the panel name written into the
page. Whether the page is then a static file or stays behind `get.index.html` is the build's. A reload on a
module's route must return the entry page, in both engines.

The two legacy WebSocket consoles and their links are older than the Playground and outside the maintainer's note.
They are retired in the same change (ruled, Q4): the pages `ws-graph.html` and `ws-json.html`, the function behind
them, the `/api/ws/{id}` entry of the engine's and the example's `rest.yaml`, the two links in the navigation, and
the sample of that entry in the AI agent guide. The Playground's own WebSocket paths are not touched. An endpoint
that shipped is removed, so the release states it in its upgrade notes, in both engines.

## 10. The bundle

- **One build.** The shell, a chunk for each module, and the vendor chunks that a module brings: the graph view and
  the Markdown renderer load with the Playground, the sign-in library with the Inbox.
- **Committed, reproducible, deployed to both engines** by `release:all`, with its notices file, as today. No
  workflow builds it, so the rule for a help edit and for a bundler bump stands.
- **The Node.js pack's subproject and the copies of its bundle in both packs are removed** when this module replaces
  them; the packs' static content service stays for the field's own applications.

## 11. What the field builds on

Ruled on 2026-12-23 (Q6): no starter module is published, under `templates/` or anywhere else. "The Inbox dashboard
API is sufficient for the field to implement/integrate their own operational dashboard." So the template that R5
means is the API, and this paper offers the field two things:

1. **The API.** A field with an operational dashboard of its own calls the Inbox dashboard's API (RFC-0022, section
   12.3) on the pack's host and writes no module. The API is published as a contract on a page of its own.
2. **The sign-in.** The two seams of section 8. The dashboard's identity function is what the field replaces for its
   identity provider, whichever UI it uses; the shell's `SignIn` implementation is for a field that runs the shipped
   UI.

A field that changes the shipped UI works from its source. This paper designs nothing for that, and how a field's
bundle would take the place of the shipped one is no longer a question for the build.

## 12. Build plan

1. **The shell and the Playground as its first module.** The config call and its function in both engines, the
   registry, the lazy load, the boundary test, the home view, the one entry page, and the legacy consoles removed
   with their upgrade note. In development nothing else that a user sees changes; outside development the home view
   replaces the plain page. A release to both engines.
2. **The Inbox module** against the dashboard's API, with its tests on a stand-in for the backend.
3. **The relay and the stream relay,** Java and Rust, behind `inbox.ui.enabled`.
4. **The sign-in seams and the sample.**
5. **The live drive:** development and production mode on both engines, each with the Python and the Node.js
   dashboard behind it; a question asked, answered and confirmed in the page; two browsers on one question; a device
   that goes away and replays; an inbox of several hundred messages; the sign-in against the development realm; a
   reload on each route. The promotion of RFC-0024 follows the drive.
6. **The guides,** the web application's own docs, and the removal of the Node.js pack's UI, which follows the
   drives of this paper and of RFC-0022 (that paper's R16).

Steps 2 to 5 need step 5 of RFC-0022's build plan, the dashboard's backend.

## 13. Defaults set without a ruling

- The names: `GET /api/ui/config`, `inbox.ui.enabled`, the folders of section 5.
- Round 2: the module interface stated as internal, and the dashboard's API on a published page of its own.
- One relay function for the requests and one for the stream, in the engine module.
- The boundary enforced by a test.
- Unread kept in the browser.
- The home view in place of the plain page.

## 14. The questions of round 1, and their answers

Answered by the maintainer on 2026-12-23. His answers are in section 17.

- **Q1 - Two modules or three.** The note names three. The two playgrounds are one component configured twice and
  share one connection manager, so the draft makes them one module with two entries. Splitting them means a shared
  kit that both import and buys nothing a user sees. Agreed, or three? **Ruled: two, for now.**
- **Q2 - Where a call is authenticated.** Proposed in section 8: in the dashboard, with the engine as a relay. The
  alternative is an authentication function on the engine's entries, which must be local to the engine, so the
  field would write it in Java or Rust, and the dashboard would have to trust the engine for who the person is.
  **Ruled: in the dashboard.**
- **Q3 - The sample sign-in.** The same question as RFC-0022's Q5, seen from the browser: the OIDC code that exists,
  or a simpler sample. **Ruled: the OIDC sample.**
- **Q4 - The legacy consoles.** Retire `ws-graph.html`, `ws-json.html` and `/api/ws/{id}` with this change? **Ruled:
  retired.**
- **Q5 - The Inbox in a development engine.** Proposed: offered whenever `inbox.ui.enabled` is on, in development
  too, so that a developer drives the whole chain from one page. **Ruled: agreed.**
- **Q6 - A field's own bundle.** Is "copy the web application, change a module, build and serve it" the template
  that R5 means, or should the Inbox module also be published as a starter under `templates/`? **Ruled: no
  starter; the API is what the field builds on.**

## 15. Alternatives considered

- **A - Modules composed at run time,** each built and served on its own. Ruled otherwise (R5): one bundle.
- **B - The Inbox UI stays in a language pack,** as ADR-0039 has it. Two user-facing addresses and two UI builds.
- **C - The browser calls the pack directly,** with the engine out of the path. It needs a second origin and its
  cross-origin settings, and it is what "the only user facing UI" rules out.
- **D - A WebSocket for the Inbox's events.** REST automation's authentication does not apply to a WebSocket path,
  and the stream over REST is proven through a relay.
- **E - Flows in place of the relay function,** one for each call of the API. A flow reaches a remote function
  without code, but its input is the flow's dataset and not the request as REST automation built it, so the
  dashboard's function would need a second input shape. The stream needs a function either way.

## 16. Declared limits

- A relayed call crosses two processes; the dashboard must be reachable from the engine.
- The Playground's chunks are files of the production bundle, as its assets are today. They are not loaded, and the
  services they would call do not exist there.
- The mode that the config call reports is not a secret and is not a gate.
- The streaming reply pool of REST automation bounds the number of browsers that hold a stream on one engine
  instance.
- The module interface is the web application's own and is no contract for the field.

## 17. The review of 2026-12-23

The maintainer's answers to the six questions of round 1, named by their question: R5 and R6 in this paper are his
rulings on the protocol.

- **Q1.** Two modules in the short term. "The micro-frontend pattern proposal addresses not only the new Inbox
  Dashboard UI but a longer term plan." The Playground is decomposed into further modules in future iterations, for
  performance and usability, and that refactoring is discussed in another development sprint.
- **Q2.** A call is authenticated in the dashboard.
- **Q3.** The OIDC sample.
- **Q4.** The legacy consoles are retired.
- **Q5.** The Inbox is offered in a development engine too.
- **Q6.** No starter module in the templates folder. "The Inbox dashboard API is sufficient for the field to
  implement/integrate their own operational dashboard." A longer-term micro-frontend design is discussed in another
  sprint.

## 18. The build

### 18.1 Step 1 - the shell and the Playground as its first module (2026-12-25)

Built in both engines on the maintainer's word, "Start the build of RFC-0024". The web application's own pages
(`system/minigraph-playground-engine/webapp/docs/`) describe the result; this section records what the build set
where the paper left a choice, and where it differs from the paper's text.

**Set in the build, for the maintainer's review.**

- **The config answer.** `GET /api/ui/config`, function `get.ui.config`, answers
  `{"dev": true, "name": "<application>", "panel_name": "", "modules": ["playground"]}`. `dev` is true for
  `app.env=dev` and for no other value. The panel name is reported in development mode alone, since the panel
  exists there alone. The engine names a module by its id; `playground` is on offer in development mode alone.
- **What is registered.** A module is registered when the engine names it among `modules`, and a module whose
  availability is `dev` needs development mode as well. Both conditions hold for the Playground, so the page
  cannot show it from an answer that names it outside development.
- **An answer that does not come is read as no development mode and no module.** An application whose `rest.yaml`
  has no entry for the call shows the home view, in development mode too. This is the one upgrade action of the
  step, and the CHANGELOG states it.
- **The page asks before it renders.** The entry calls the engine and then renders, so the shell is a function of
  the answer and holds no loading state.
- **The routes.** The Playground keeps `/` and `/json-path`. The home view is shown at `/` when no registered
  module has an entry there, and any other path leads to `/`. Section 4 speaks of a route prefix for each module;
  a prefix for the Playground would have changed an address that a developer has, so a module declares the routes
  of its entries and the shell mounts it on each and below it.
- **The entry page is `template/webapp.html`, served by `get.index.html`** (section 9 left this to the build). It
  cannot be the static `public/index.html`: `platform-core` and the event script engine each carry a page of that
  name, and in an application the first one on the classpath is served. The build first put the page there, its
  unit tests passed, and the Playground example showed the event script engine's page. The knowledge-graph guides
  have described this collision since 4.12.15; the build should have read them first.
- **A reload on a view** is one `rest.yaml` entry that binds `get.index.html` to the view's route. The shipped
  files have it for `/json-path`. Before this step a request for `/json-path` answered 404 in both engines.
- **The engine module carries no `public/index.html`.** In the Java engine an application that does not route
  `get.index.html` gets the placeholder page of `platform-core` or of the event script engine at `/`; in the Rust
  engine it answers 404 there, unless it has a page of its own.
- **React has a chunk of its own, made first.** Without it the bundler put `react` into one library's chunk and
  `react-dom` into another's, the entry imported them, and a page outside development would have fetched the
  Playground's libraries. The deprecated `manualChunks` function became `codeSplitting` groups for this.
- **The first kit** is the list of the service endpoints, which the home view and the Playground's Quick Links
  menu both show.
- **The browser tab** reads the application's name on the home view and `Minigraph Playground` in the Playground.

**Differs from the paper's text.**

- **The `Shell` interface holds `config` alone.** `session`, `request` and `events` of section 5 have no user in
  this step and come with the steps that use them: the request and the stream helper with the Inbox module (step
  2), the session with the sign-in (step 4).
- **The navigation between modules** is built with the second module. With one module registered there is nothing
  to move between: in development the Playground's own menu lists its two views, and outside development the home
  view is the whole page. The home view already lists the views of a registered module that has no entry at `/`.
- **The boundary test also holds the lazy load:** the shell and the registry import a module's description and
  nothing else of it, and a description imports types of the shell's interface and reaches its module's code
  through `import()` alone.
- **An unknown path** leads to `/`, where the application led it to `/json-path`.

**Checked.** The web application's suite, 67 files and 567 tests. The engine module's suites in both engines. In a
browser on both engines, in development mode and with `app.env=prod`: the files a page fetches, the config call,
the home view, a reload on `/json-path`, and a renamed panel whose name holds markup. The page of a jar built from
`main` and the new page, compared on the Java engine by a digest of every element at eight steps: equal at seven,
and different at the Quick Links menu by the two retired links alone.

**Not run.** A browser other than the one of the development tool. A device of a phone's width: the home view is
one column and the Playground is unchanged. The Vite development server on port 3000 against a running engine.

### 18.2 Step 2 - the Inbox module (2026-12-26)

Built on the maintainer's word, "Start step 2", in the web application, and its bundle released to both engines.
No engine offers the module yet: the relay that leads its calls to the dashboard is step 3, so no page shows it.
The web application's own pages describe the result (`webapp/docs/architecture.md`, *The Inbox module*); this
section records what the build set where the paper left a choice, where it differs from the paper's text, and what
it found.

**What is built.**

- **The module, `src/modules/inbox/`,** against the Inbox Dashboard API
  ([`docs/guides/inbox-dashboard-api.md`](../docs/guides/inbox-dashboard-api.md)). Four views at `/inbox` and
  below it: the inbox, a message, the history and the transcripts. Its code is a chunk of its own of about 35 kB,
  which needs React and the router and nothing of the Playground.
- **The shell's two helpers of section 4,** `request` and `events`, and the page's views (`entries`), from which
  each module shows the way to the others.
- **A stand-in for the dashboard, and the tests on it.** The stand-in holds the contract's replies over a record
  in memory, and a test plays everything that is not the page: the engine that asks and says what it makes of a
  reply, the notify topic, another gateway, a connection that breaks. The page is tested as a whole - the shell,
  the registry, the module loaded as the shell loads it - with the stand-in in place of `fetch`.

**Set in the build, for the maintainer's review.**

- **The routes.** `/inbox` (the questions that wait), `/inbox/messages/{id}`, `/inbox/history`,
  `/inbox/transcripts` and `/inbox/transcripts/{conversation}`. The module has one entry, *Inbox*, and shows its
  own three views as tabs. A reload on any of them needs `get.index.html` bound to `/inbox` and below it, which is
  step 3's entry in `rest.yaml`.
- **The order of the inbox is the API's: newest first, by when a question was asked.** Section 6.2 says "in the
  order they were asked" and names no direction. The API lists from the newest and a page is read from there, so a
  list that began with the oldest question would have to read every page before it shows the first row.
- **A list is read a page at a time, and a view shows no row below what it has read.** The page holds one store of
  rows, which every call and the stream feed. A row that changes below the last row of a view's last page - an old
  question that is assigned to somebody - is held and is shown once the view reads that far, so a list has no gap
  that a person cannot see. How far each list was read is kept while the module is open.
- **A pending question is listed with the open ones,** marked with who sent the answer, until its answer arrives.
  The page reads the open questions a page at a time and the newest page of the pending ones.
- **Unread** is a baseline - the change sequence at the device's first visit, so that the record it finds asks for
  no attention - and the messages opened since, at most 1,000 of them. It counts the questions that wait and the
  notifications, and shows in the *Inbox* tab and in the browser's title. A message is read when its page is
  opened, and what follows a question while its page is open is read as it is shown. The history has *Mark
  everything as read*. Since section 18.4 the count is over what the inbox holds after the baseline, and not
  over what the page has read.
- **Who is at the page under `none`** is a name typed into the module's header, sent as `X-Inbox-User` and kept in
  the browser. A character that a header cannot carry is left out of it. Without a name the dashboard takes the
  page for `anonymous`, and "assigned to me" is not offered.
- **Under `oauth2` the module says that the page's sign-in is not built, shows nothing and opens no stream.** The
  sign-in is step 4.
- **A refusal keeps what the person filled in.** The reason is shown in the engine's words, and the question is
  open again with its form as it was.
- **A comment that may not have been kept.** After a 503 the text stays in its field, the page reads the question
  again and tells the person to read the comments before sending it once more, as the API's page advises.
- **Moving between modules.** The shell draws no bar of its own: the Playground lists the other views at the foot
  of its Tools menu, and the Inbox shows them in its header - the Playground's two views in development, and
  *Home* where the root shows the home view.
- **The stream helper** opens a stream that ended or failed again after a second, then twice as long each time up
  to half a minute, and at once when the device is online again. It has no watch on a connection that goes
  silent without ending.
- **The page reads nothing twice after a break.** It comes back with `?since=<seq>`, the dashboard tells what
  changed meanwhile, and no list is read again.
- **Where a whole page is tested.** A module's tests keep to the module boundary, so they cannot hold the shell.
  The tests of the page as a whole are in `src/test/__tests__/`, which the boundary leaves free.

**Differs from the paper's text.**

- **`events` takes a path that is read for every connection, and options, in place of a last id** (section 5).
  The API's events carry no id, and its page says that a page keeps the highest sequence it has seen and comes
  back with `?since=<seq>`. So the cursor is the module's, and it writes it into the path. A stream whose events
  do carry an id is asked to continue after the last one, with `Last-Event-ID`.
- **`Shell.session` is still absent.** It comes with the sign-in, step 4. Until then `request` adds nothing.
- **The filters for the graph and the screening work on what the page has read** (section 6.2 names them beside
  the text search). The API's list takes a state, a type, an assignment and a text, and no graph and no screening.
  The text search covers a graph's id.
- **No library loads with the Inbox** (section 10 names the sign-in library). It comes with step 4.

**Found.**

- **The API's list has no parameter for a graph or a screening.** In an inbox of several hundred questions the two
  filters therefore show what the page has read and not what the inbox holds. Two parameters on the list would
  close it. The API is a published contract that both packs hold, so the build did not change it: it is the
  maintainer's to rule.
- **Without the relay an engine answers a call under `/api/inbox/` with its own 404,** and the page says "The
  inbox did not answer: Resource not found." Seen when the development server's proxy led the call to an engine.
  With `inbox.ui.enabled` off the engine reports no inbox and the module is not registered, so a person does not
  meet it.

**Checked.**

- The web application's suite, 75 files and 672 tests, of which 105 are new. Eleven defects planted one at a time
  were each caught: the cursor left out when the stream is opened again, a row shown below what a view has read,
  a yes and a no sent as text, a list read before the stream is ready, an earlier change replacing a later one,
  the name left out of a call, a comment shown twice, a refusal that leaves no word, a module that imports the
  other, a stream helper that never opens a stream again, and a notification left unread on its question's page.
- In a browser on the stand-in, served by the development server: every view at a desktop's width and at 390
  pixels, where nothing is wider than the page; in development mode, the way from the Playground's Tools menu to
  the Inbox and back.
- **In a browser against the Node.js pack's Inbox dashboard** - its inbox in memory, nobody signing in - beside
  the Java engine's Playground example on a local broker, with no model. The development server's proxy stood in
  for the relay. Four questions asked through the engine were listed, the fourth by the stream and as unread. An
  answer sent through the page was accepted by the engine, its answer message made the question answered, and the
  engine's notification followed. A reply whose value was no option of its item - the page's request was
  changed on its way for this, since the form sends no such value - came back with the engine's reason, and the
  question was open again with its form as it was. A comment that asked somebody to follow up was
  published and assigned the question. A comment of another gateway, published to the notify topic, showed with
  who wrote it, of which kind and through which gateway, and assigned the question anew. The history listed all of
  it, and the transcripts were empty, as the API says of an inbox in memory. The dashboard's log held no token.
- The bundle: a fresh build equals the files deployed to both engines. The engine module's suite in both engines.

**Not run.** The Python pack's dashboard. A stream that breaks, two browsers on one question and several hundred
messages against a real dashboard: they ran on the stand-in. The `oauth2` mode. A real phone, and a browser other
than the one of the development tool. A page served by an engine, which needs the relay. They are step 5's drive.

### 18.3 Step 3 - the relay and the stream relay (2026-12-26)

Built on the maintainer's word, "Start step 3", in both engines. With `inbox.ui.enabled=true` an engine names the
inbox among the modules of `GET /api/ui/config`, relays the page's calls under `/api/inbox/` to the Inbox
dashboard of a language pack, and returns the page for `/inbox` and every route below it. The web application
did not change, so the bundle is step 2's. This section records what the build set where section 7 left a choice,
and what it found.

**What is built.**

- **The relay,** `InboxRelay` in the Java engine module and `inbox_relay` in the Rust engine crate: one function
  for the seven calls of the API that answer once. It sends the request as REST automation built it to the
  dashboard's function and returns the reply's status, headers and body as they came.
- **The stream relay,** `InboxStreamRelay` and `inbox_stream_relay`: an interceptor behind the `stream: true`
  entry of `GET /api/inbox/events`. It sends the request on with the caller's reply address and correlation id
  and asks for an event stream, so the dashboard's events reach the browser through the engine's own stream
  writer. It answers nothing itself, except to fail its caller when the stream has nowhere to go.
- **The config call** names `inbox` among `modules` when the switch reads `true`, in development mode and
  outside it: `["playground", "inbox"]` in development, `["inbox"]` outside.
- **The Playground example of both engines** carries the entries, the map and the switch, which is off.

**Set in the build, for the maintainer's review.**

- **One route for each call, and no second URL matcher.** The relay is registered under the dashboard's route
  behind `relay.` - `relay.inbox.messages` forwards to `inbox.messages` - and reads the target from the route it
  was called by. Each entry of `rest.yaml` is therefore the dashboard's own entry with `relay.` before its
  function, and `rest.yaml` stays the one place that maps a URL to a function. One function that matched the URL
  again would have held a second copy of the API's paths. The relay's routes are private.
- **The dashboard's address is the Event-over-HTTP map,** eight routes, as section 7 says. The example reads the
  host and the port from `inbox.peer.host` and `inbox.peer.port`, `127.0.0.1` and 8093 unless set.
- **A route that the map does not name answers 503,** "The inbox dashboard is not configured - map the route
  `<route>` in yaml.event.over.http": the route to configure, and no address. The engine writes one line at
  startup: that the relay is on, or a warning that lists such routes, the stream's among them. A route that the
  application itself holds counts as reachable, which is how a test puts a stand-in behind the relay.
- **The entries name no authentication function and no CORS section.** The dashboard resolves who is at the page
  from the relayed request (section 8), and the page and the API have one origin. An application that serves the
  API to another origin adds its own section.
- **The time a call may take is its entry's timeout,** which REST automation carries in the request: 10 seconds
  for the config, 60 for an answer, 30 for the others. For the stream it is the wait for the stream to open; the
  dashboard's first event then sets the stream's own idle allowance.
- **The stream's response headers are a section of their own,** `header_stream`: `Cache-Control: no-cache,
  no-store` and `X-Accel-Buffering: no`, so that a reverse proxy does not buffer the events.
- **The page's routes are two entries,** `/inbox` and `/inbox/*`, bound to `get.index.html`. They are not behind
  the switch: with it off they return the page, which leads such a route to `/`.
- **The switch is on for the value `true`** in any letter case, and off for every other value and for none.
- **The starter template and the distributed-cache example are unchanged.** Neither has an Event-over-HTTP map
  or asks a person. An application that wants the Inbox copies the entries, the map and the switch from the
  Playground example; the CHANGELOG's upgrade note lists them.

**Found.**

- **A dashboard that is down answers 500, and the message holds its address.** The map names the route, so the
  relay sends the call; the engine's HTTP client then reports the refused connection in its own words, with the
  host and the port, and the relay returns that reply as any other. This is what every Event-over-HTTP call
  answers when its peer is down. With the relay it reaches a browser for the first time. The relay cannot tell
  this reply from a 500 of the dashboard's own, so a change belongs to the Event-over-HTTP client - a mark on a
  reply that no peer wrote - after which the relay could answer 503 without the address. Not changed: it is the
  maintainer's to rule.
- **A refusal's JSON has the engine's key order.** A refusal travels as a status and a message, and the REST
  automation that answers the browser writes the JSON: the engine's through the relay, the pack's on the direct
  path. The object is the same; the bytes are not. Every other reply is equal byte for byte.
- **On the Rust engine the stream's response carries `Cache-Control` twice,** the section's `no-cache, no-store`
  and the stream head's own `no-cache`. The stream head means its value as a default that a section's header
  replaces, and looks for the header in lower case, where the section's name is kept as it is written. The two
  values do not contradict each other. It is a defect of that engine's stream head and not of the relay, and it
  is not changed here; the Java engine sends the section's header alone. Section 18.4 closes it.
- **With the switch off, an application that carries the entries writes eight lines at startup,** `Skip [GET]
  /api/inbox/config - Service relay.inbox.config not available` and seven more, as for any entry whose function
  is not registered.
- **Of step 2, seen with the page served by an engine:** after a reload on a question's page the count of unread
  messages shows only once the inbox or the history has been read, since the count is over the rows that the
  page holds. Not changed in this step; section 18.4 closes it.

**Checked.**

- **The Java engine module's suite, 424 tests,** of which 15 are new, and the example's 64. The relay's tests run
  through the HTTP edge on a stand-in for the dashboard: a reply returned byte for byte with its content type; the
  request behind the relay equal to the same request at an entry bound directly, but for the URL; a call that
  crosses the wire to the application's own event endpoint; a refusal; a POST with its body; the stream as
  Server-Sent Events with `Last-Event-ID` and `since` seen by the stand-in; a refusal before the stream opens;
  and both relays with nowhere to go. Eleven defects planted one at a time were each caught: the request rebuilt
  without its headers, the reply's status dropped, its headers dropped, a route with nowhere to go not refused,
  the stream not asked for as a stream, the stream relay silent with nowhere to go, the engine never naming the
  inbox, the stream's entry without `stream: true`, `/inbox/*` not bound, the report at startup without the
  stream's route, and the report listing the routes that the map names.
- **The Rust engine crate:** one test of fourteen steps in lock-step with the Java tests, through the HTTP edge
  on a port of its own, and the same eleven defects, each caught.
- **Each engine with each pack's dashboard behind it** - the inbox in memory, nobody signing in, a local broker
  whose topics exist before the applications start, no model. In each of the four combinations, fifteen calls of
  the API, sent to the dashboard and through the relay, answered the same: eight byte for byte and seven
  refusals as the same JSON object. The stream through the relay began with `ready` and replayed the record. An
  answer sent through the relay was accepted, a second one was refused with 409, and a comment was published:
  on the Java engine with the Python dashboard, and on the Rust engine with the Node.js dashboard.
- **In a browser, the page served by each engine** in development mode, with the Node.js dashboard: the inbox
  listed the questions that wait and showed the stream as live; a fourth question arrived by the stream as
  unread; an answer sent through the page made the question answered, with the engine's notification below it;
  a reload on a question's page opened it again. On the Java engine also a comment that asked for a follow-up,
  the history, the transcripts, and the way from the Playground's Tools menu. With `app.env=prod` each engine's
  page showed the home view with the Inbox, loaded the Inbox's chunk when it was opened, and fetched no file of
  the Playground.
- **The switch off,** the example's default, and **the dashboard down,** the first finding above: on each
  engine. With the switch off the config names the Playground alone, the calls answer 404, and `/inbox` returns
  the page. On the Rust engine also the relay on without a map: the warning at startup lists the eight routes,
  and a call answers 503 with its route's name.
- **The logs.** Neither engine wrote an `Authorization` or an `X-Inbox-User` value or the name of the person at
  the page, and the dashboards wrote no token.

**Not run.** The `oauth2` mode: the page has no sign-in until step 4, and the relay passes the header without
reading it, which the tests hold on a stand-in. A dashboard on another host, and one behind TLS. A reverse proxy
before the engine. Two browsers on one question and several hundred messages through the relay. A real phone, and
a browser other than the one of the development tool. They are step 5's drive.

### 18.4 After step 3 - two findings closed (2026-12-26)

On the maintainer's word, "a follow up small PR is good", for the two findings that step 3 left as they were.

- **The Inbox page counts what is unread the same after a reload, on every view.** A view reads the list it
  shows and no more, so the count was over the rows that the page happened to hold: none on a question's page
  after a reload, and no notification on the inbox. A device that was here before now reads the API's replay,
  `GET /api/inbox/messages?since=<baseline>`, once the stream is ready - a page at a time to its end - and the
  rows join the page's one store. A view still shows no row below what its own list has read. A first visit has
  no baseline and reads no replay; a reload after which nothing changed reads none either; a replay that fails
  is read again when the stream is ready the next time. The page takes the replay's rows and leaves its
  comments, since a question's comments are read with the question.
- **Declared with it:** a device reads at each load what changed since its baseline, and the baseline moves
  with *Mark everything as read* alone. On a device that never marks, the replay grows with the inbox.
- **The Rust engine holds a header that a `rest.yaml` section adds under its lowercase name,** as the Java
  engine does when it loads the file. A header name is case-insensitive, and the maps that a response is built
  from hold lowercase names: a name written with capitals was a second key beside a header that was already
  there. So the stream head's default `Cache-Control` now yields to a section's, and a header that a function
  set is replaced by the section's and not doubled. One line in the loader; the Java engine does not change.

**Checked.** The web application's suite, 75 files and 676 tests, of which 4 are new; five defects planted one at
a time were each caught - the replay never read, the replay stopped after its first page, a replay that failed
counted as read, a first visit not marked as caught up, and a reload reading the replay when nothing changed.
The bundle: a fresh build equals the files deployed to both engines; the entry and the Playground's chunk are
the earlier ones under new names, and the Inbox's chunk alone changed. The Rust engine: the loader's test and
two tests of a streamed response, and the relay's test, which each fail with the name kept as written.
