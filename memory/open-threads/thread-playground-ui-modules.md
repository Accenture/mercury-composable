- [ ] **The Playground UI from modules - one bundle served by the engine in every environment, with the Inbox
  dashboard as the module that also runs in production (RFC-0024, drafted 2026-12-22 on the maintainer's word,
  "Draft both"; the design record is `draft-design-specs/playground-ui-modules.md`, round 2; nothing is built;
  round 1 raised with RFC-0023 as #762, squash `680441ed9`, MERGED 2026-12-22; round 2 raised on 2026-12-23
  as #763, squash `847702624`, MERGED the same day).** The third proposal of the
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
  - **Left:** the build in the order of the spec's section 12,
    whose first step depends on nothing and whose other steps need the dashboard's backend of RFC-0022.
    That backend is on the `main` of both packs since 2026-12-25, with its API page at schema version 2
    (steps 5 and 8 of the build of ADR-0043, as RFC-0022 is since its promotion; noted by the review of
    2026-12-25). The retirement step of that build waits for the drive of the Inbox module.
  → proposal: RFC-0024
  → serves: vision-mercury-composable
  <!-- id: playground-ui-modules | created: 2026-12-22 | last_used: 2026-12-25 | uses: 5 | tier: working | origin: 2026-12-22-200822 -->
