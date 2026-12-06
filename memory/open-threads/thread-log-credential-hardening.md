- [ ] **Credentials and PII in the application log - a sprint of its own (the maintainer, 2026-12-01: "This is a
  bigger security subject that needs a separate sprint").** The principle is set and documented (*Credentials -
  security by design* in the skills reference): a credential in a graph's state is not the issue, one in the
  application log is, and what the engine masks is a best effort. Done under it before the sprint: the tutorial
  mock's log line (#702) and the request-header log of the API fetcher (#703).
  **Step one, done (2026-12-01):** the survey of both engines' log sites and the proposal are RFC-0019 in the
  register (`docs/arch-decisions/RFC.md`, Open; #704, squash `a90a4e01e`). Its record is 2026-12-01-154609.md.
  **Step two, done (2026-12-04):** the maintainer ruled on the entry's questions, and the design is
  `draft-design-specs/log-credentials-and-pii-masking.md`; the entry is reduced to the proposal as ruled. The
  rulings, in short:
  - the trace path is the method and the URI path - the query string and a fragment are left out, at the edge of
    both engines and both packs;
  - a URL the engine writes masks a user id and password and leaves the query string out, by one public function
    in each runtime and one shared vector file;
  - the fetcher's two header logs always mask `Authorization`, `Proxy-Authorization`, `Cookie` and `Set-Cookie`,
    and `fetcher.mask.extra.headers` adds names;
  - the HTTP client's dump stays as it is, since DEBUG is prohibited in production;
  - the trace record is written whatever the level says, without a parameter, in the Rust engine and both packs,
    and in the Java engine as a nice-to-have (probed: possible);
  - an elective log-masking module in each runtime, its patterns in a configuration file: here an extension in the
    root reactor, in Rust a public logger that an extension crate wraps;
  - the packs get the same treatment, after the engines.
  Its record is 2026-12-04-215116.md; #712, squash `565dfe6b7`, MERGED the same day.
  **The build, by work package (the spec's section 7):**
  - WP1, the URL function and its vectors: `Utility.maskUrl` and `mask-url-vectors.json` (35 vectors, seven of
    them the declared limits), test first; the Rust twin `util::mask_url` is its Increment 230. #713, squash
    `b0116431c`, and mercury #442, merge `2e72fba6`, both MERGED 2026-12-04. No line of either engine passes
    through the function yet. Record: 2026-12-04-222018.md.
  - WP2, the trace path at the edge and the rule at its sites: the trace path is the method and the path
    (`HttpRouter.tracePathOf`), and the fetcher's line and annotation, the client's `destination`, `server.url`,
    the Event-over-HTTP, relay and WebSocket client targets and the start-up lines of the schema codec, the OAuth
    allow-list and the forwarder pass through `Utility.maskUrl`; the Rust twin is its Increment 231. Built test
    first on the branch `feat/trace-path-and-url-sites` in both repositories. #714, squash `888a5f0f8`, and
    mercury #443, merge `d015b5f5` over the commit `039d5e1f`, both MERGED 2026-12-05. Record:
    2026-12-04-232056.md.
  - WP3, the header rule: `HeaderMask` in the graph engine holds the four names and those of
    `fetcher.mask.extra.headers`, and both header logs write through it; the pages, three help pages and the
    bundle say so, and the claim is `fetcher-header-logs-mask-credential-headers`; the Rust twin is its
    Increment 234. Built test first on the branch `feat/fetcher-header-rule` in both repositories, one commit
    each. #717, squash `9f4ad25d1`, and mercury #446, merge `94a37573` over the commit `619bade9`, both MERGED
    2026-12-05. Record: 2026-12-05-022949.md.
  - WP4, the refusals and the three small lines: a refused `server.url`, relay target and target host pass
    through the rule or are named by their fault, a `server.header[]` entry by its position, a cookie by
    `invalid name` or `invalid value`, a REST entry by its methods and its URL; the record of an aborted
    traversal holds the status and the error text and names a structured body by kind and size, and so does
    the line of the graph's exception handler (the maintainer, 2026-12-04, "Yes, name it"); an Event-over-HTTP
    target with a user id and a password is rejected with a text that says where a credential travels (the
    maintainer, the same day); an event of an unknown type is named by its type; three reference applications
    write names. The Rust twin is its Increment 235. Built test first on the branch
    `feat/refusals-and-small-lines` in both repositories, one commit each. #718, squash `3ca927c5e`, and mercury
    #447, merge `6d2ff1ef` over the commit `108c2d85`, both MERGED 2026-12-05. Record: 2026-12-05-031331.md.
  - WP5, the trace record whatever the level says: `TraceRecordWriter` hands the record of `Telemetry` to its
    logger past the level check and through the logger's appenders, and the record is the line it was; the
    `Telemetry` logger line leaves the three shipped log4j2 files and five copies. In the Rust engine the
    telemetry function hands the record to the installed logger with the target `distributed.tracing`, which
    the engine's logger writes at any level (its Increment 236). The pages say what can still stop the record:
    a deliberate step, such as a filter on an appender, and not a level. Built test first on the branch
    `feat/trace-record-any-level` in both repositories, one commit each, `0838773d2` here and `825797aa` there,
    and probed with an example of each engine at the level off. #719, squash `458a1f310`, and mercury #448,
    merge `c996108c` over the commit `825797aa`, both MERGED 2026-12-05. Record: 2026-12-05-043420.md.
  - WP6, the logger's elective filter: `extensions/log-masking`, a module of the root reactor. `LogMasking`, a
    rewrite policy for log4j2's `Rewrite` appender, applies the rules of a `log-masking.yaml` (`MaskingRules`)
    to a line's message, to the text values of a structured message and to the text of an attached exception;
    rules that cannot be used stop the start; a sample rule file and the three log4j2 files with the step in
    place are files to copy from the jar's folder `log-masking/`. In the Rust engine `PlatformLogger` is public
    and the crate `mercury-log-masking` wraps it (its Increment 237). `log-masking-vectors.json` is byte for
    byte the same in the two repositories, and each has a guide, `docs/guides/log-masking.md`. The maintainer's
    two cases, a text message with a parameter and a map logged as `{}`, are held by tests in both, in the
    three formats. Declared and not reached: the `context` block of a JSON line, where the probe showed a
    trace path as it was - a possible ruling of its own. Built test first on the branch `feat/log-masking` in
    both repositories, one commit each, `7c4425521` here and `125101c2` there. #720, squash `81b59b1aa`, and
    mercury #449, merge `73f75960` over the commit `125101c2`, both MERGED 2026-12-06. Record:
    2026-12-06-042636.md.
  - WP7, the pages: the section *What the log holds, and what the engine masks* (`#log-content`) of the
    observability guide - a table of what is written where, ten rows, one for each kind of value, and the list
    of what is declared and not masked, ten items; the three gaps closed on their pages (the trace path, on
    four pages; `LOG_LEVEL` and DEBUG; the codec's start-up line); pointers from *Credentials - security by
    design* and three checklists; eight claims in the registry (65), three of which failed first.
    Documentation only, no engine code. In the Rust repository it is Increment 238, with a fix of its claims
    check. One commit in each repository on the branch `docs/log-content-pages`, `73c6d13a8` here and
    `1e82d9ba` there. #721, squash `cd1930f94`, and mercury #450, merge `10e120c2` over the commit `1e82d9ba`,
    both MERGED 2026-12-06. Record: 2026-12-06-052210.md.
  **Found at the build of WP2, and closed in WP4:** the HTTP client of both engines could not reach a host that
  is written with a user id and a password, and the error text of that failure named them. The maintainer agreed
  with the spec's 3.5 (2026-12-04), and the client refuses such a target before the call, with status 400.
  Asked again for an outbound request to a third-party service and kept (the maintainer, 2026-12-04: "Keep the
  refusal since the existing code does not support it anyway"); offered and not chosen: the client sends them
  as `Authorization: Basic`.
  **Found at the build of WP4, and closed in it:** a failing node of a built-in skill writes no aborted record;
  the graph's exception handler wrote that failure at ERROR, where `app.env` is `dev`, with a structured error
  body in full. The handler names such a body now. Not changed: a flow's own exception handlers write a
  failure's error as it is.
  **Found at that build, and fixed on the maintainer's word (2026-12-04):** the HTTP client answers its caller
  itself, and the record of a request-response call is written from that answer, which carried neither the
  `destination` annotation nor the client's span here, and the span without the annotation in the Rust engine.
  Both clients' answers carry them now; here a function that the client answers through a reply route gains
  its `parent_span_id` too. The record exists only where the client is off `skip.rpc.tracing`. Built test first
  on the branch `fix/http-client-answer-trace-context`, stacked on the WP2 branch and rebased onto `main` after
  its merge. #715, squash `3d0441731`, and mercury #444, merge `e82c555e` over `9cbee4af` (its Increment 232),
  both MERGED 2026-12-05. Record: 2026-12-05-000628.md. What the client's `exec_time` holds was ruled and
  built after it, as a change of its own and no part of this sprint: #716, squash `34cb8a3ed`, and mercury #445,
  merge `fafc7ffb` (its Increment 233), both MERGED 2026-12-05 (2026-12-05-004003.md).
  **WP8, the packs (the maintainer, 2026-12-06: "please proceed with WP8 for the language packs"): BUILT in
  both packs, test first, on two stacked branches each, OPENED on the maintainer's word ("Yes, open
  them") and all four MERGED 2026-12-06.** mercury-python: `ea4f3ef` on `fix/log-credential-hardening`, #100, and `e0b11e4` on
  `feat/log-masking-extension`, #101. mercury-nodejs: `6db4358`, #160, and `40d40a5`, #161, on branches of the
  same names. **The merges:** #100 `67b8fb2`, #160 `673c06f`, then #101 `94743d9` and #161 `91bdb4f`, the
  two drafts after GitHub moved their base to `main` and they were marked ready on the maintainer's word.
  #101's commit is
  `67aa942`: the type check of its Python 3.11 job failed on the hook's filter type, which now follows the
  running Python. The first change in each pack: the trace path at its REST edge, the
  URL function (`mask_url()`, `maskUrl()`) on the shared vectors, the lines that wrote a URL, the trace record
  at any level, and an endpoint with a user id and a password refused by the engines' text. The second: the
  logger's hook (`add_log_filter()`, `setLogWriter()`) and `extensions/log-masking` on the shared vectors and
  the engines' sample file. The four repositories hold the two vector files and the sample byte for byte.
  **Found by the packs' survey:** the Node.js runtime's `fetch` refuses a URL with a user id and a password
  by a text that holds the whole URL, the twin of what section 2.9 found for the Java client; and the Python
  host wrote the HTTP library's access line for every request, query string included, a line that no code of
  the pack writes and that only a run showed. **Ruled (the maintainer, 2026-12-06): "Your notes about OTLP
  and MCP. Both of these protocols do not use plain user id and password encoded in URL so it should not be a
  security issue."** So no refusal is built for an MCP server `url`, and the packs' refusal of such an OTLP
  endpoint stays as merged - that it stays is my reading. **Still left for the maintainer's ruling,** in each
  pack's thread (`log-credential-hardening-python`, `log-credential-hardening-nodejs`): `ask.graphs` and
  `ask.reply.url`, masked and not refused; a structured error body in the line for a function that fails
  with no caller waiting. **The spec's section 3.11 has no "Built" note yet:** it
  is a tracked file, so the note goes with the next pull request of this repository. Records: 2026-12-06-161356.md in
  mercury-python, 2026-12-06-161509.md in mercury-nodejs, 2026-12-06-161603.md here.
  **Next:** a live drive; then
  promotion to an ADR ([[conv-proposals-not-in-adr-ledger]]). Not surveyed: the libraries' own lines. Answered (the maintainer, 2026-12-04): `Set-Cookie` is
  one of the always-masked base, although the guides name `log-response-headers` as the way a graph reads a
  provider's response headers; a graph that carries a session cookie uses a fetch feature of its own.
  - origin: 2026-12-01-023831
  → proposal: RFC-0019
  → serves: vision-mercury-composable
  <!-- id: log-credential-hardening | created: 2026-12-01 | last_used: 2026-12-06 | uses: 12 | tier: working | origin: 2026-12-01-023831 -->
