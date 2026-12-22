- [ ] **The Playground UI from modules - one bundle served by the engine in every environment, with the Inbox
  dashboard as the module that also runs in production (RFC-0024, drafted 2026-12-22 on the maintainer's word,
  "Draft both"; the design record is `draft-design-specs/playground-ui-modules.md`, round 1; nothing is built;
  raised with RFC-0023 as #762, commit `3730345aa`, OPEN).** The third proposal of the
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
  - **Left:** the maintainer's review and his rulings on Q1 to Q6 (two modules or three; where a call is
    authenticated; the sample sign-in; the two legacy WebSocket consoles; the Inbox in a development engine; a
    starter template); the merge of #762, which is his; the build in the order of the spec's section
    12, whose first step depends on nothing and whose other steps need the dashboard's backend of RFC-0022.
  → proposal: RFC-0024
  → serves: vision-mercury-composable
  <!-- id: playground-ui-modules | created: 2026-12-22 | last_used: 2026-12-22 | uses: 1 | tier: working | origin: 2026-12-22-200822 -->
