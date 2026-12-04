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
  **Next:** WP2, the trace path at the edge and the rule at its sites, on the maintainer's word; the further work
  packages, each starting with a failing test; a live drive; then promotion to an ADR
  ([[conv-proposals-not-in-adr-ledger]]). Not surveyed yet: the packs' lines, which is the first step of their work
  package, and the libraries' own lines. Not answered yet: whether `Set-Cookie` stays in the always-masked base,
  since the guides name `log-response-headers` as the way a graph reads a provider's response headers; it stays
  until the maintainer says otherwise.
  - origin: 2026-12-01-023831
  → proposal: RFC-0019
  → serves: vision-mercury-composable
  <!-- id: log-credential-hardening | created: 2026-12-01 | last_used: 2026-12-04 | uses: 4 | tier: working | origin: 2026-12-01-023831 -->
