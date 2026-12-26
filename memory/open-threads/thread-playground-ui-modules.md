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
  - **Left:** steps 2 to 6 of the spec's section 12 - the Inbox module, the relay and the stream relay
    behind `inbox.ui.enabled`, the sign-in seams and the sample, the live drive, the guides and the removal
    of the Node.js pack's UI. They need the dashboard's backend of RFC-0022, which is on the `main` of both
    packs since 2026-12-25, with its API page at schema version 2 (steps 5 and 8 of the build of ADR-0043,
    as RFC-0022 is since its promotion). The retirement step of that build waits for the drive of the Inbox
    module.
  → proposal: RFC-0024
  → serves: vision-mercury-composable
  <!-- id: playground-ui-modules | created: 2026-12-22 | last_used: 2026-12-25 | uses: 6 | tier: working | origin: 2026-12-22-200822 -->
