- [ ] **The Playground UI from modules - one bundle served by the engine in every environment, with the Inbox
  dashboard as the module that also runs in production (RFC-0024, drafted 2026-12-22 on the maintainer's word,
  "Draft both"; the design record is `draft-design-specs/playground-ui-modules.md`, round 2, with the build's
  notes in its section 18; round 1 raised with RFC-0023 as #762, squash `680441ed9`, MERGED 2026-12-22; round
  2 raised on 2026-12-23 as #763, squash `847702624`, MERGED the same day; the build ordered on 2026-12-25,
  "Start the build of RFC-0024").** The third proposal of the
  design sprint of 2026-12-22, from the maintainer's note and his rulings on RFC-0022: the UI's modules are built
  into one bundle, modular as the template for a field's own dashboard, and the UI signs in through a hook for
  which the framework ships a sample. A shell asks the engine at startup what it is, registers modules and loads
  each as a chunk of its own; the Playground becomes the first module, in development only; the Inbox is a new
  module in every environment, written against the dashboard's API of RFC-0022 ([[ask-person-protocol]]). The
  plain service page and the server's choice between two pages go. On acceptance it replaces the React application
  of ADR-0039 in the Node.js pack.
  - **Read from the engine before it was proposed, and verified in the source:** a `rest.yaml` entry cannot name a
    function in another process - REST automation checks the service and the authentication function locally and
    does not consult the Event-over-HTTP map, while sending an event does. So the Inbox reaches the dashboard
    through a local relay function, and its event stream through a local interceptor behind a `stream: true`
    entry, the chain of the progressive-rendering report. The dashboard authenticates every call itself, so the
    engine is trusted for nothing.
  - **Read from the web application:** its two playgrounds are one component configured twice with one connection
    manager above the router, nothing is loaded lazily, and there is no module boundary. The draft makes them one
    module with two entries and says so as its first question, since the maintainer's note names three modules.
  - **Reviewed on 2026-12-23 (the maintainer; the spec's section 17):** two modules for now, and the Playground
    is decomposed further in a later sprint; a call is authenticated in the dashboard; the OIDC sample; the two
    legacy WebSocket consoles are retired with this change, which removes a shipped endpoint and needs an
    upgrade note; the Inbox is offered in a development engine; no starter module - the Inbox dashboard's API is
    what the field builds on, so it is published as a contract and the module interface stays internal. A
    longer-term micro-frontend design is for another sprint.
  - **Step 1 of the build, the shell with the Playground as its first module (built 2026-12-25 in both
    engines; #777, squash `26e669db4`, and mercury #478, merge `7ecd091b`, Increment 261 of the Rust
    repository, both MERGED 2026-12-26).** The page asks `GET /api/ui/config` (`get.ui.config`, every
    environment) and registers its modules from the answer; the Playground's folders are under
    `src/modules/playground/` and its code is a
    chunk of its own; outside development the page shows a home view and fetches five files, none of them
    the Playground's; `get.index.html` serves one page, `template/webapp.html`, and is bound to `/json-path`
    too, so a reload there returns the page; the two legacy consoles and `get.ws.html` are gone. Checked in a
    browser on both engines in both modes, and against a jar built from `main` by a digest of every element
    at eight steps: equal at seven, different at Quick Links by the two retired links. Its log is
    2026-12-25-235521.md.
  - **Set in that step and open to the maintainer's review (the spec's section 18):** the config answer
    (`dev`, `name`, `panel_name`, `modules`); a failed call reads as no development mode and no module, so
    an application adds the `get.ui.config` entry to its `rest.yaml` - the step's one upgrade action beside
    the removed endpoint; the routes stay `/` and `/json-path`; the `Shell` interface holds `config` alone
    until a later step needs more; the navigation between modules comes with the second module.
  - **Lessons for the steps that follow.** The entry page cannot be `public/index.html`: three jars carry
    that name and the first on the classpath is served - the module's own tests pass all the same, since
    its resources come first there, so a resource under a common name is checked in the packaged example;
    the knowledge-graph guides had said so since 4.12.15. A library's chunk takes its dependencies with it:
    the chunks are `codeSplitting` groups with React made first, and the built entry page is read for what
    it preloads. A view's route needs its `rest.yaml` entry on `get.index.html`. A new module keeps to
    `src/shell/api.ts` and `src/kits/`; `boundary.test.ts` fails otherwise.
  - **Step 2 of the build, the Inbox module (built 2026-12-26 in the web application, its bundle released
    to both engines; #778, squash `a769103ca`, and mercury #479, merge `969bcf29`, Increment 262 of the
    Rust repository, both MERGED 2026-12-26).** `src/modules/inbox/`
    against the Inbox Dashboard API of ADR-0043: the questions that wait, a question with a control for each
    of its items, the comments of every gateway, the history and the transcripts, at `/inbox` and below.
    The shell gained what the module needs - `request`, `events` (a stream that is opened again after a
    break) and `entries`, from which each module shows the way to the others. The module is tested on a
    stand-in for the dashboard, with the page as a whole in `src/test/__tests__/`: 75 files and 672 tests,
    and eleven planted defects each caught. Checked in a browser on the stand-in and against the Node.js
    pack's dashboard beside the Java engine, the development server's proxy in place of the relay. No
    engine offers the module yet, so no page shows it. Its log is 2026-12-26-010944.md.
  - **Set in that step and open to the maintainer's review (the spec's section 18.2):** the routes; the
    inbox in the API's order, newest first; a list read a page at a time, with no row shown below what a
    view has read; what unread counts, kept in the browser; the name typed into the header under `none`,
    and a notice in place of the page under `oauth2`; `events` takes a path read for every connection in
    place of a last id, since the API's events carry none; a whole page is tested outside the module's
    folder. **For his ruling:** the API's list has no parameter for a graph or a screening, so the page's
    two filters work on what it has read; the API is a published contract and was not changed.
  - **Lessons of step 2 for the steps that follow.** The Java engine module's suite and the Rust engine
    crate's test binaries both bind port 8090 and are run one after the other. A proxy or a route table
    takes the first entry that matches: `/api/inbox` goes ahead of `/api`, or the engine answers the
    page's call with its own 404. What a browser shows and no test holds gets its test, seen to fail,
    before it is called fixed.
  - **Step 3 of the build, the relay and the stream relay (built 2026-12-26 in both engines, behind
    `inbox.ui.enabled`, off by default; #779, squash `a851b8b79`, and mercury #480, merge `60bf3c01`,
    Increment 263 of the Rust repository, both MERGED 2026-12-26).** `InboxRelay`, one function under seven routes -
    the dashboard's route behind `relay.` - sends a call under `/api/inbox/` as REST automation built it
    to the dashboard's function over the Event-over-HTTP map and returns the reply as it came;
    `InboxStreamRelay`, an interceptor behind the `stream: true` entry, sends `GET /api/inbox/events` on
    with the caller's reply address. With the switch on the engine names `inbox` among its modules in
    every mode, and `get.index.html` is bound to `/inbox` and below. The Playground example of both
    engines carries the entries, the map and the switch. The engine module's suite is 424 tests, and
    eleven planted defects were each caught in each engine. Each engine ran with each pack's dashboard
    behind it: fifteen calls of the API answered the same on both paths, and the page served by an engine
    listed, received by the stream, answered and reloaded. Its log is 2026-12-26-022340.md.
  - **Set in that step and open to the maintainer's review (the spec's section 18.3):** one route for
    each call, the target read from `my_route`, so that `rest.yaml` stays the one map of URLs; no
    authentication function and no CORS section on the entries; a route that the map does not name
    answers 503 with the route's name, and a line at startup lists such routes; the stream's own header
    section; the starter template unchanged. **For his ruling:** a dashboard that is down answers a
    relayed call with 500 and its address in the message, which is what every Event-over-HTTP call
    answers for a peer that is down - the relay cannot tell it from the dashboard's own 500, so hiding
    it is a change of the Event-over-HTTP client.
  - **Lessons of step 3 for the steps that follow.** A relay that returns every reply as it came returns
    the transport's failure too. The response headers of both engines are read whole in a drive: the
    Rust engine's stream sends `Cache-Control` twice, its own default beside the section's, which no
    test named. A twin's write-up reviews the original: the Java report at startup had left the stream's
    route out. Two requests are compared with one correlation id sent, since REST automation mints one
    for each request; a refusal is compared as JSON, since the engine that answers the browser writes it.
  - **After step 3, its two findings closed (built 2026-12-26 on the maintainer's word, "a follow up
    small PR is good"; #780, squash `58f3affb2`, and mercury #481, merge `9a9ff9f5`, Increment 264 of the
    Rust repository, both MERGED 2026-12-26).** The Inbox page counts what is unread the same after a
    reload: a device that was here before reads the API's replay from its baseline once the stream is
    ready, a page at a time, and the rows join the page's one store; a first visit and a reload after
    which nothing changed read none. The bundle is rebuilt in both engines. In the Rust engine the loader of REST automation holds the name of
    a header that a `rest.yaml` section adds in lower case, as this engine's does, so a streamed response
    carries one `cache-control`. Set in the build (the spec's section 18.4): the replay is read to its end
    with no cap, and one that fails is read again at the next `ready`. A count that every view shows is
    computed from what every view reads; step 2's tests of the count all began on the inbox. Its log is
    2026-12-26-031354.md.
  - **Left:** steps 4 to 6 of the spec's section 12 - the sign-in seams and the sample, without which the
    page works with a dashboard that asks nobody to sign in; the live drive; the guides and the
    removal of the Node.js pack's UI. The dashboard's backend of RFC-0022 is on the `main` of both packs
    since 2026-12-25, with its API page at schema version 2 (steps 5 and 8 of the build of ADR-0043, as
    RFC-0022 is since its promotion). The retirement step of that build waits for the drive of the Inbox
    module.
  → proposal: RFC-0024
  → serves: vision-mercury-composable
  <!-- id: playground-ui-modules | created: 2026-12-22 | last_used: 2026-12-26 | uses: 9 | tier: working | origin: 2026-12-22-200822 -->
