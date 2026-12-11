- [ ] **Bulk publishing through `simple.kafka.notification`, and flow control per route (raised 2026-12-10 from a
  field report and the maintainer's four points; the order is his: "Yes, loop fix first").** Done first: the event
  loop never waits for a route ([[event-loop-never-waits-for-a-route]], ADR-0041, #726, merged). The four points
  that were left open were ruled by the maintainer on 2026-12-11 and written into the guides (#728, merged); what
  stays below as open is two observations, no work:
  - **The Kafka path: DONE, #727, merged ([[kafka-notification-answers-for-itself]]).** The maintainer: "Answer on
    delivery". The function is an event interceptor: the worker is free once the Kafka client has the record,
    and a caller with a reply address is answered on delivery. A setting of the maintainer's own,
    `kafka.publishing.answer.on.delivery`, was built and then removed on his ruling after the benchmark: answer
    on delivery is the standard behaviour. Measured before and after: a burst with a reply address 727 and
    61,209 records a second; 64 awaited requests in flight 728 and 12,835; 500 in flight 725 and 55,439. The
    failed publish that logged nothing for a `po.send` is logged in the delivery callback.
  - **The worker count: RULED, five stay** ("we can keep the current number of 5"). Measured on the merged
    function, three runs each: 20 workers publish about a seventh more than 5 for a burst (69,550 against 61,170
    records a second), a tenth more for 500 awaited requests in flight, the same for 64. The guide gives the
    figure, and `yaml.preload.override` as the way for an installation to raise it.
  - **`acks` and `linger.ms`: RULED, documented with the Kafka client's defaults as the recommended values**
    ("document it so the field installations can tune the value"). *Tuning the producer* in the Kafka guide. One
    exception, from the measurement: a sender of one record at a time - an inbound binding runs one flow at a
    time - pays the client's 5 ms `linger.ms` for every record, 143 records a second against 4,130 with `0`; a
    burst is faster with the default, 61,992 against 54,446. `acks` cannot be measured against one broker. The
    shipped templates do not get the two settings as environment-settable lines: the maintainer, "Docs are
    enough".
  - **Seen while building it, not changed:** `AsyncHttpClient` sends its answer outside a live observer's scope.
    `InvocationObservers.current()`, added for the Kafka notification, is there for it. Whether an agent's own
    instrumentation carries its trace onto the client's threads is not known.
  - **Flow control: RULED, no engine change** ("if the app is using a flow, the acknowledgement serves as flow
    control. We just have to ensure the field application implements it"). Confirmed in the code, with the
    condition that the guide states in *Bulk publishing and flow control*: the acknowledgement paces whoever
    waits for it - a flow's next task, the inbound adapter, a function that calls `po.request` - and a function
    that calls `po.send` or `FlowExecutor.launch` in a loop is paced by nothing. No proposal goes to the RFC
    register. Earlier, the maintainer asked (2026-12-10) whether the
    mailbox can go altogether, to save memory. Measured with the same flood, prototypes outside the repository:
    deleting it puts the manager's step back on the shared loop (another route's slowest answer 1,254 ms, 256,067
    events waiting on the loop's queue, 1.4 GB), because Vert.x has no queue per consumer; running the manager's
    step on the SENDER's thread under a lock per route removes the mailbox and the dispatch thread and slows the
    sender to the spill rate (1 ms, 1 event waiting, 160 MB; the senders 3.0 s in place of 0.5 s), and 597 of
    platform-core's 598 tests pass on it - the one that fails sends through the event bus itself. **Ruled the
    same day: "We will keep the per-route mailbox for non-blocking operation."** The mailbox stays and `send`
    does not wait, so the second design is not taken. What it would have needed, kept as the record: `send`
    blocks on the disk while a route spills; a caller on an event loop or on a library's I/O thread (the HTTP
    client's callbacks, a timer, the thread that completes a `Mono` and so sends a ready signal) hands off and
    never runs the step; no path into a manager stays on the event bus. My reading, not the maintainer's word: a
    limit per route that parks the sender also makes `send` wait, so it needs his word before it is proposed.
  - **The tmpfs tip: DONE.** The configuration reference names `transient.data.store`, and says that a tmpfs is
    memory. The superseded ADR-0024 keeps its sentence about the temp directory, as written.
  - **The sibling runtimes, read on 2026-12-10, nothing changed.** None has the Java shape. Rust: synchronous
    spill I/O on a runtime worker thread, no cap on the disk backlog, and the same setting read as a capacity.
    Python pack: an in-process loop of `await po.send()` never yields, and plain `def` handlers share one
    executor. Node.js pack: the mailbox is dequeued with `shift()`, whose cost grows with the backlog, and a
    handler that does not truly wait drains its backlog in one loop turn. Each is a question for its repository.
  - origin: 2026-12-10-222859
  <!-- id: route-flow-control-and-bulk-publish | created: 2026-12-10 | last_used: 2026-12-11 | uses: 3 | tier: working | origin: 2026-12-10-222859 -->
