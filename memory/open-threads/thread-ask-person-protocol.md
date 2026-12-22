- [ ] **Ask a person, the protocol - the engine asks over a topic and is resumed through a signed link; gateways
  deliver, collect and record (RFC-0022, raised 2026-12-22 on the maintainer's word: "Please proceed to draft the
  specs in the "draft-design-specs" and a summary as RFC-0022"; the design record is
  `draft-design-specs/ask-a-person-protocol.md`, round 1; nothing is built; raised the same day as #761, squash
  `1ac949126`, MERGED 2026-12-22, so the entry is on `main`).** The redesign of ADR-0039 after its use, to streamline and
  standardize it, from the maintainer's design note and architecture diagram of 2026-12-22. An elective engine
  extension `ask-person` holds three functions reached with `graph.task`: `ask.person` issues a signed token and
  publishes a question with the resume link to a topic, `ask.answer` verifies a reply on the graph's own endpoint and
  publishes the answer to a second topic, `notify.person` publishes a notification. One message format,
  `ask-person/1`. Gateways read both topics under their own consumer groups: the Inbox dashboard in the packs, with
  a new `inbox` table and an API, and the Simple inbox, an example in Java and Rust that writes Markdown files of
  `curl` commands. The packs gain a `minimalist-kafka` extension. On acceptance it supersedes ADR-0039.
  - **Ruled on 2026-12-22 (the maintainer, the spec's section 18):** a signed token that the engine verifies;
    `ask.person` as a function; the inbox store as a new table in the same PostgreSQL store; a `minimalist-kafka`
    extension in the packs; the UI's modules built into one bundle, modular as the field's template; a gateway is
    trusted by the engine, the UI signs in, the framework ships a sample login and the field integrates its
    identity provider; the screening target is AI, human or both, set at design time, with hand-over by comments
    between a person and the auto-pilot agent and follow-up between people in the dashboard; three proposals for
    the sprint.
  - **A correction the study owed, made in the spec's Q1:** the study said the gate would leave the graphs once the
    engine verified a token. `graph.resume` decides fresh or resumed by the record alone, on purpose, and a request
    without a token is how a caller retries, so the proposal keeps the gate on the graph as one test of the token
    header. A refinement of `graph.resume` is the alternative put to the review.
  - **Left:** the maintainer's review of round 1 and his rulings on Q1 to Q8 (the gate, the packs' Kafka client,
    the scope of the packs' extension, a `comment` message type, the sample sign-in, the meaning of `ai` beside
    `both`, the suspension's time to live, the retirement of ADR-0039's extensions); the build in the order of the spec's section 23; the sprint's two other proposals,
    raised together as #762: [[transcript-single-store]] and [[playground-ui-modules]]. The second refines this
    spec's section 12.5 for a call that the engine relays: the dashboard resolves the person itself.
  → proposal: RFC-0022
  → serves: vision-mercury-composable
  <!-- id: ask-person-protocol | created: 2026-12-22 | last_used: 2026-12-22 | uses: 2 | tier: working | origin: 2026-12-22-194741 -->
