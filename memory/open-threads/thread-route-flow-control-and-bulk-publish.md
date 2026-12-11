- [ ] **Bulk publishing through `simple.kafka.notification`, and flow control per route (raised 2026-12-10 from a
  field report and the maintainer's four points; the order is his: "Yes, loop fix first").** Done first: the event
  loop never waits for a route ([[event-loop-never-waits-for-a-route]], ADR-0041, #726, merged). Open, none ruled:
  - **The Kafka path: DONE, #727, merged ([[kafka-notification-answers-for-itself]]).** The maintainer: "Answer on
    delivery". The function is an event interceptor: the worker is free once the Kafka client has the record,
    and a caller with a reply address is answered on delivery. A setting of the maintainer's own,
    `kafka.publishing.answer.on.delivery`, was built and then removed on his ruling after the benchmark: answer
    on delivery is the standard behaviour. Measured before and after: a burst with a reply address 727 and
    61,209 records a second; 64 awaited requests in flight 728 and 12,835; 500 in flight 725 and 55,439. The
    failed publish that logged nothing for a `po.send` is logged in the delivery callback. **Open, none ruled:**
    `envInstances` for the worker count (the maintainer wanted
    20 before the workers stopped waiting; a worker now only prepares and hands over, so the need is to be
    measured again, and an installation can set it today with `yaml.preload.override`); `acks` and `linger.ms`
    as lines of the producer template that the environment can set (kafka-clients 4.x defaults `linger.ms` to
    5; `acks=1` turns idempotence off and reaches the dead-letter writer, which shares the producer).
  - **Seen while building it, not changed:** `AsyncHttpClient` sends its answer outside a live observer's scope.
    `InvocationObservers.current()`, added for the Kafka notification, is there for it. Whether an agent's own
    instrumentation carries its trace onto the client's threads is not known.
  - **Flow control per route, at the sender.** A proposal of its own for the RFC register. Until then a bulk
    sender asks for a reply and bounds its requests in flight. The maintainer asked (2026-12-10) whether the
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
  - **Documentation gap.** The tmpfs tip of the configuration reference and ADR-0024's last sentence name
    `-Djava.io.tmpdir`, and the spill directory is `transient.data.store`. (The Kafka guide's sentence about a
    small pool is closed with the Kafka path.)
  - **The sibling runtimes, read on 2026-12-10, nothing changed.** None has the Java shape. Rust: synchronous
    spill I/O on a runtime worker thread, no cap on the disk backlog, and the same setting read as a capacity.
    Python pack: an in-process loop of `await po.send()` never yields, and plain `def` handlers share one
    executor. Node.js pack: the mailbox is dequeued with `shift()`, whose cost grows with the backlog, and a
    handler that does not truly wait drains its backlog in one loop turn. Each is a question for its repository.
  - origin: 2026-12-10-222859
  <!-- id: route-flow-control-and-bulk-publish | created: 2026-12-10 | last_used: 2026-12-10 | uses: 2 | tier: working | origin: 2026-12-10-222859 -->
