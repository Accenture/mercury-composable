- [x] **The tutorial mock's log line and the request-header log no longer carry an `Authorization` header's value
  (closed 2026-12-01).** `mock.account.details` logs whether the header is `present` or `absent` (#702, squash
  `733fd76ab`). The API fetcher's `log-request-headers` saves `***` under the header's own name, and the guides
  state the maintainer's principle - a credential in a graph's state is not the issue, one in the application log
  is, the masking is a best effort (#703, squash `35983ca70`; *Credentials - security by design* in the skills
  reference). The Rust twins are mercury #437 and #438. **Lesson:** before calling a value a leak, ask where it
  leaves the run; the wider subject is [[log-credential-hardening]].
  - origin: 2026-12-01-023831
  → serves: vision-mercury-composable
  <!-- id: mock-authorization-log-line | created: 2026-12-01 | last_used: 2026-12-01 | uses: 2 | tier: archive-candidate | origin: 2026-12-01-023831 -->
