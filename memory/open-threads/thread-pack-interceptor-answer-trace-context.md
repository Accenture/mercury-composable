- [ ] **In both language packs, the answer of a function that answers for itself carried nothing of its
  execution (found 2026-12-04, on the maintainer's question whether the HTTP client's flaw applies to the packs).**
  An interceptor answers through its reply address, and the caller writes the record of a request-response call
  from that answer: it held no `exec_time`, no `span_id` and no annotations, and a function that received the
  answer through a reply route ran untraced.
  **Fixed on the maintainer's word, test first, and merged:** the answer takes its execution's span, annotations
  and elapsed time, and the sender and the trace where it has none, in the one place every reply passes
  (`registry.send_event` / `sendEvent`); the host writes the function's round-trip record for a wire
  request-response call to an interceptor, also on a timeout; the Python pack's caller records hold their
  annotations under `annotations`, not `notes`. mercury-python #98, merge `df90f71`, and mercury-nodejs #158, merge
  `1dbb20a`, both MERGED 2026-12-05.
  **Ruled after it (the maintainer, 2026-12-05): the packs follow the Java reference implementation for an
  answer's annotations.** The Java worker sets them from the execution's trace, and a returned envelope transports
  its body, its headers and its status; the packs had merged them, in opposite orders. mercury-python #99, merge
  `c79d0a5`, and mercury-nodejs #159, merge `5e67a06`, both MERGED 2026-12-05.
  **A finding of mine corrected (2026-12-05):** I reported that the Java engine attaches no annotations without a
  trace, and the maintainer asked for the packs to be adjusted to it. A probe showed the report was wrong - a
  trackable function there always has a trace context - so nothing was adjusted, and a test in each pack pins it.
  **Next:** the maintainer's word on two things seen beside the work, neither changed. A single-shot answer
  relayed by a pack's host keeps the sink's route name in its `to` field on the wire. And in the Java engine a
  caller never reads an answer's annotations - the inbox takes them off for the record - where a pack's
  `PostOffice.request` returns the reply with them, as the packs' guides say. With neither taken up, the thread
  is complete. Records: 2026-12-05-004003.md here; 2026-12-05-011101.md and 2026-12-05-013448.md in
  mercury-python; 2026-12-05-011126.md and 2026-12-05-013504.md in mercury-nodejs.
  - origin: 2026-12-05-004003
  → serves: vision-mercury-composable
  <!-- id: pack-interceptor-answer-trace-context | created: 2026-12-05 | last_used: 2026-12-05 | uses: 1 | tier: working | origin: 2026-12-05-004003 -->
