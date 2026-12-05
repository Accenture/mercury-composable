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
  **Found at that build, and open:** the HTTP client of both engines cannot reach a host that is written with a
  user id and a password, and the error text of that failure names them; the spec's 3.5 proposes a refusal before
  the call, for WP4, and the maintainer has not ruled on it.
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
  **Next:** WP4 on the maintainer's word, with the ruling on the refusal of the spec's 3.5; the further work
  packages, each starting with a failing test; a live drive; then
  promotion to an ADR ([[conv-proposals-not-in-adr-ledger]]). Not surveyed yet: the packs' lines, which is the
  first step of their work package, and the libraries' own lines. Answered (the maintainer, 2026-12-04): `Set-Cookie` is
  one of the always-masked base, although the guides name `log-response-headers` as the way a graph reads a
  provider's response headers; a graph that carries a session cookie uses a fetch feature of its own.
  - origin: 2026-12-01-023831
  → proposal: RFC-0019
  → serves: vision-mercury-composable
  <!-- id: log-credential-hardening | created: 2026-12-01 | last_used: 2026-12-05 | uses: 8 | tier: working | origin: 2026-12-01-023831 -->
