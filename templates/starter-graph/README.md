# starter-graph — Layer 3 template

A minimal Active Knowledge Graph application with **zero imperative code**: the deployed
graph model (`starter-quote`) validates the request and answers from its own knowledge.
Changing what the service does means editing the model, not writing code. Copy this
directory out of the Mercury repository to begin a new project — the build files are
standalone.

## Choose your build tool

The template ships both. Keep one, delete the other:

- **Maven** — keep `pom.xml`
- **Gradle** — keep `build.gradle` + `settings.gradle` (run `gradle wrapper` once in
  your copy to pin a Gradle version)

## Prerequisite

Mercury artifacts are not published to Maven Central. Build the
[mercury-composable](https://github.com/Accenture/mercury-composable) repository once with
`mvn clean install` (this installs them into your local Maven repository), or point the
build at your organization's artifact repository.

## Build, test, run

> **Note**: `x.y.z` denotes the project version set in `pom.xml` / `build.gradle` — the current Mercury version.

```bash
# Maven
mvn clean package
java -jar target/starter-graph-x.y.z.jar

# Gradle
gradle build
java -jar build/libs/starter-graph-x.y.z.jar
```

Then:

```bash
curl -s -X POST http://127.0.0.1:8303/api/graph/starter-quote \
     -H "content-type: application/json" \
     -d '{"item": "widget"}'
# → {"item": "widget", "unit_price": 100, "currency": "USD", "status": "quoted"}
```

**One endpoint serves every graph.** `/api/graph/{graph_id}` takes the id from the URL path, so
deploying a second model means adding its id to `graphs.yaml` — never a second REST entry.

## Dev mode is on — build graphs with an AI agent

`application.properties` ships with **`app.env=dev`**, so the app serves the MiniGraph Playground
alongside your graph endpoint: the UI at <http://127.0.0.1:8303>, the session WebSocket, and the
AI companion endpoint `POST /api/companion/{session-id}/sync`. Open the URL and you are in the
workbench; there is nothing else to install.

To have an AI agent **host** the session — so you and the agent co-author one live model as equals,
and a dropped browser tab loses nothing — start the bundled AI companion broker and subscribe to the
id it prints:

```bash
node scripts/ai-companion-broker.mjs --target http://127.0.0.1:8303
# → session id: ws-NNNNNN-N   ·  in the Playground console, type: session subscribe ws-NNNNNN-N
```

Every Playground service is gated by `@OptionalService("app.env=dev")`, so **deleting that one
line from `application.properties` closes the whole surface** — the matching `rest.yaml` entries
are then skipped at start-up. Do that before you ship to production; there is no auth on these
endpoints. The home page follows the same switch: `get.index.html` (routed at `/index.html`, also
reached at `/`) serves the web application's entry page, which asks `GET /api/ui/config` what the
application is - it shows the Playground in dev mode and a home view with the service endpoints
otherwise, so a production deployment never shows the Playground UI.

## What to look at

| File | Role |
|:---|:---|
| `src/main/resources/graph/starter-quote.json` | The application — a graph whose nodes execute during traversal |
| `src/main/resources/graphs.yaml` | The deployment manifest: only listed graphs that pass the CompileGraph gate are executable ("compiled or 404") |
| `src/main/resources/flows/graph-executor.yml` | The standard exposure flow behind `/api/graph/{graph_id}` |
| `src/test/java/com/accenture/starter/QuoteGraphTest.java` | End-to-end graph tests, including the 404 gate behavior |
| `src/main/resources/rest.yaml` | The one graph endpoint, the home page, plus the dev-mode Playground / companion routes |
| `src/main/resources/application.properties` | App config — including the `app.env=dev` switch that opens the Playground |
| `scripts/ai-companion-broker.mjs` | The AI companion broker: lets an AI agent **host** a Playground session for you (keep-alive, auto-reconnect, localhost control API) — see `scripts/README.md` |

## Next steps

- Evolve the model: add nodes, decisions, and skills — the
  [built-in skills reference](https://accenture.github.io/mercury-composable/guides/knowledge-graph/skills-reference/)
  catalogs what nodes can do without code.
- Draft and dry-run models interactively in the Playground (already enabled — see above) — the
  [Playground & AI companion guide](https://accenture.github.io/mercury-composable/guides/knowledge-graph/playground-and-companion/)
  covers the command grammar; use the bundled broker rather than a hand-rolled WebSocket client,
  because the keep-alive is easy to miss.
- Custom logic when the model needs it: attach a skill function (`@PreLoad`) to a node —
  the deliberate seam between the model and code. See the
  [AI developer guide](https://accenture.github.io/mercury-composable/guides/ai-developer-guide/).
