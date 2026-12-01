- [ ] **Credentials and PII in the application log - a sprint of its own (the maintainer, 2026-12-01: "This is a
  bigger security subject that needs a separate sprint").** The principle is set and documented (*Credentials -
  security by design* in the skills reference): a credential in a graph's state is not the issue, one in the
  application log is, and what the engine masks is a best effort. Done under it: the tutorial mock's log line (#702)
  and the request-header log of the API fetcher (#703). **On the sprint's table, read from the code on 2026-12-01
  and not changed:**
  - the API fetcher writes each call's method and target URL at INFO and annotates the trace with it; the URL
    carries the path and the query string (probed) and, by `HostUri`, a user name and password written into the
    provider's URL (read, not probed);
  - the maintainer: a URL may carry an encoded user id and password - some databases allow such a URL - and a
    logged URL must mask them; the connection code of the extensions was not read;
  - with its logger at DEBUG the platform's HTTP client writes every request and response in full, headers and
    body (`AsyncHttpClient.logHttpRequest`); the Rust engine's client has no such line;
  - `log-request-headers` masks `Authorization` alone, so an API key in a header of another name is recorded as
    it is, and `log-response-headers` records every header of the answer;
  - no logging configuration shipped here filters or rewrites a message; the maintainer notes that an
    installation may put a credential and PII filter in its logger.
  **Step one, done (2026-12-01, a session of its own on the maintainer's word):** the survey of both engines'
  log sites and the proposal are RFC-0019 in the register (`docs/arch-decisions/RFC.md`, Open; #704, squash
  `a90a4e01e`, MERGED the same day); no engine code changed. Its record is 2026-12-01-154609.md.
  **Next:** the maintainer's ruling on RFC-0019; the packs' helpers and the libraries' own log lines are not
  surveyed yet ([[conv-proposals-not-in-adr-ledger]]).
  - origin: 2026-12-01-023831
  → serves: vision-mercury-composable
  <!-- id: log-credential-hardening | created: 2026-12-01 | last_used: 2026-12-01 | uses: 2 | tier: working | origin: 2026-12-01-023831 -->
