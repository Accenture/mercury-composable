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
  **Next:** the maintainer opens the sprint. A proposal goes to the RFC register first
  ([[conv-proposals-not-in-adr-ledger]]); the Rust engine and the packs' helpers are part of the survey.
  - origin: 2026-12-01-023831
  → serves: vision-mercury-composable
  <!-- id: log-credential-hardening | created: 2026-12-01 | last_used: 2026-12-01 | uses: 1 | tier: working | origin: 2026-12-01-023831 -->
