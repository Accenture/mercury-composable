# MiniGraph Playground

This is a sample MiniGraph Playground application for user to create and test Knowledge Graphs

## Build and run

To build this application from source, use `mvn clean package`.

To run this application, do `java -jar target/minigraph-playground-{version}.jar`

## Getting started

1. Visit http://127.0.0.1:8085 to get started
2. Select "MiniGraph Playground" from the top right selection box
3. Click the help button to learn more
4. Follow the tutorials as a step-by-step study guide

## Model answers

While the model answers for tutorials 1 to 14 are embedded, we recommend you follow the tutorials one by one.

When you want to compare your graph model with the model answer, you can use the 'import tutorial-n' where
n is a tutorial chapter number.

## AI demo graphs

The deployed graphs reach an LLM through the LLM helper app of a language pack, with the engine holding no credential:
`support-triage` (one AI node, the graph routes on its verdict), `order-assistant` (an agent loop whose one write
waits for a supervisor through suspend and resume), `diagram-assistant` (an MCP server's tool in the loop, below) and
three graphs on the built-in agent tools of RFC-0013 - `site-notes` (a crawl of a documentation section, then a
supervised write of the notes into the pack's workspace), `document-ingest` (a document of the synthetic corpus in
`corpus/` extracted into the agent's knowledge graph by a node that declares `mode: auto`), `document-query`
(the graph read, the sources cited) and `plan-assistant` (a question for the owner through the ask row - the model
drafts the plans and asks which to follow). Since RFC-0014, `order-assistant` and `plan-assistant` tell a person about
the wait through `person.ask` before they suspend, and the advice carries the resume link. See
`src/main/resources/graph/README.md` for the setup and the protocols, and `OrderAssistantTest`, `PlanAssistantTest`
and `AgentToolsGraphsTest` for the token-free end-to-end tests. Three more graphs - `contract-review`,
`order-assistant-next` and `plan-assistant-next` - ask a person on a Kafka topic, the hold path of ADR-0043 (raised as
RFC-0022); they stand beside the shipped ones until the earlier hold path is retired. The Rust port's Playground
example (`examples/minigraph-playground` of mercury) ships every one of these models unchanged, compiled by that
engine. The ones that 4.12.31 shipped were driven live there too, the hold path's call to a person and
`plan-assistant` included (`docs/test-reports/agent-graphs-live-drive.md` and `release-4-12-31-live-drive.md` in
that repository); the three of ADR-0043 were driven live on both engines on 2026-12-25
(`docs/test-reports/ask-person-protocol-live-drive.md`).

## Demo: an MCP server's tool in an agent loop, watched from the Playground

The `diagram-assistant` graph turns a description into a Mermaid diagram, validated and rendered by a Mermaid MCP
server through the MCP binding of a language pack, with the rendered image stored out of band. Four processes take part:
this application, the LLM helper, the MCP binding (both from mercury-python or mercury-nodejs) and the AI companion
broker that lets an agent drive the Playground while you watch.

1. **The MCP binding**, whose own function `mermaid.render` binds the Mermaid server's tool, the digest of the tool's
   input schema pinned in the binding's code so a server-side change stops the binding by name (`mcp/mermaid-servers.yml`
   here is a copy of the server entry the binding's default file carries):

   ```bash
   cd mercury-python && pip install -e '.[mcp]'
   mercury-serve extensions/mcp-binding/mcp_binding.py
   ```

   Its default server file names the Mermaid server and its own function `mermaid.render` binds the tool, so no
   override is needed (`-Dmcp.servers=<absolute path of mcp/mermaid-servers.yml>` points it at this example's copy of
   the server entry). Its log ends with `MCP server mermaid: tool validate_and_render_mermaid_diagram bound`.
2. **The LLM helper**, with the credential in its environment only (`ANTHROPIC_API_KEY`), on port 8086:

   ```bash
   mercury-serve extensions/llm-helper/llm_helper.py -Dllm.model=claude-haiku-4-5
   ```
3. **This application**, from a copy of its jar outside `target/` (a rebuild rewrites the jar under a running JVM):

   ```bash
   java -jar minigraph-playground-x.y.z.jar
   ```

   The startup log shows `Compiled graph diagram-assistant` and `Event-over-HTTP mermaid.render -> http://127.0.0.1:8088/api/event`.
4. **The Playground**, at http://127.0.0.1:8085. Two ways to watch a run:
   - **Alone:** in the console, `import graph from diagram-assistant` (the deployed model), then a dry run, which uses the
     real helper, binding and server:

     ```text
     instantiate graph
     text(Draw a flowchart of a refund approval with four steps, the request, the review, approve or reject.) -> input.body.question
     long(60000) -> model.ttl
     ```

     then `run`. The 60 s budget matters: a dry run's default deadline is 30 s, and the loop node allows 50 s for the model.
   - **With an agent (the recommended collaboration):** the agent starts the AI companion broker against this application
     (`node ../../templates/starter-graph/scripts/ai-companion-broker.mjs --target http://127.0.0.1:8085`), reads the
     session id from its `GET /session`, and you type `session subscribe <that id>` in your console. If your session
     came first, the agent's broker subscribes to yours instead (`POST /subscribe`). Either way the agent sends the two
     commands above through `/api/companion/<its session id>/sync`, one per request, and every line lands on your
     canvas and console too. The companion endpoint answers within 30 s, so for a long run the agent reads the outcome from
     the broker's `GET /console`.

What you see: the walk from `root` through `check-input` to `assist`; `assist` runs the agent loop, two model turns on
Haiku 4.5 in about 10 s: the model drafts the diagram and calls `render_diagram`, the loop calls `diagram.render`, a
function of this application that calls `mermaid.render`, a function of the pack's MCP binding, and stores the SVG the server returned
as `/tmp/rendered_diagrams/<reference>.svg` (`diagram.store.folder`) beside a page, `<reference>.html`, that inlines it,
returning the verdict, the code and the reference; the model answers with the validated code, one sentence, and the
reference. Open `<reference>.html` from Finder or a browser to see the rendered image with its Mermaid code (the server's
SVG is not a standalone document, so the page inlines it rather than linking it). The result body carries the call log (`render_diagram` → `diagram.render`, ok) and the usage; the image
never reaches the model, so a turn costs a few thousand tokens. An invalid draft comes back as `valid: false` with the
server's error, and the model fixes it and calls again.

Without the Playground, the same run is one request: `POST /api/graph/diagram-assistant` with `{"question": "..."}`, or
`POST /api/stream/graph/diagram-assistant` with `accept: text/event-stream` to watch the loop's events.

## The Inbox page

The web application's second module is the page of the ask-a-person protocol's Inbox dashboard: the questions that
`contract-review`, `order-assistant-next` and `plan-assistant-next` ask, their answers and their comments. The
dashboard runs in a language pack (`extensions/inbox-dashboard` of mercury-python or mercury-nodejs, port 8093),
and this application relays the page's calls to it. The page is off by default:

1. Start the dashboard beside the broker, as its README says, for example
   `KAFKA_BOOTSTRAP_SERVERS=127.0.0.1:9092 mercury-serve extensions/inbox-dashboard/inbox_dashboard.py`.
2. Start this application with `-Dinbox.ui.enabled=true`, and with what the graphs of the hold path need
   (`src/main/resources/graph/README.md`).
3. Open `http://127.0.0.1:8085/inbox`. In dev mode the Playground's Tools menu lists the Inbox as well; with another
   `app.env` the home view does.

`rest.yaml` binds each call under `/api/inbox/` to the relay - the dashboard's function behind `relay.` - and
`event-over-http.yaml` maps the dashboard's eight routes; `-Dinbox.peer.host` and `-Dinbox.peer.port` select another
dashboard. The dashboard decides who is at the page, and the relay passes each request as it came. The page has no
sign-in of its own yet, so it works with a dashboard that runs with `inbox.auth=none`, where it sends the name that
a person types (RFC-0024; `draft-design-specs/playground-ui-modules.md`, section 18.3).

## Application template

You can use this subproject as a template to build your own MiniGraph application.
