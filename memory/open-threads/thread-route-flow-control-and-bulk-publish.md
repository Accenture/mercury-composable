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
  - **The HTTP client's answer: DONE (the maintainer, 2026-12-11: "for your finding about the HTTP client, please
    fix it as well"; #729, squash `9dfc37523`, MERGED 2026-12-11).** `AsyncHttpClient` sent its answer outside a
    live observer's scope. It now hands its hop over on the worker thread and resumes it for its answer, or for the
    head of a progressive stream, and the answer carries the request's tags, so the negative control holds for the
    client too. Tested with a recording observer and the OneAgent extension's stand-in, not against an agent;
    whether an agent's own instrumentation carries its trace onto the client's threads is still not known.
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
  - **The Rust `simple.kafka.notification`: read on 2026-12-11 on the maintainer's question, then built on his
    word ("Yes, build it"): its Increment 241, mercury #454, merge `16ba5ff2`, MERGED 2026-12-11.** The handler awaited
    the delivery report and a Rust worker has one event in flight, so each of the five workers was held for every
    acknowledgement, for a caller with a reply address and for one without: 702 records a second for a burst,
    measured. The Rust function is no event interceptor: it leaves the wait for the delivery to its worker as a
    future, a new engine call `PostOffice::answer_later`, so the worker's own code builds the answer and writes the
    record. After: 56,374 for a burst, 46,282 for 500 in flight, 9,473 for 64. The unchanged Rust function with
    1,000 workers, which are tasks there, reaches the same rate: both mechanisms were put to the maintainer, who
    chose the engine call, and the Rust ledger's ADR-0020 records it and amends its ADR-0019. The record is the
    Rust repository's thread `kafka-notification-answer-on-delivery`.
  - **The Rust twin of #728 and the Rust producer template (2026-12-11).** The two guide sections, with
    librdkafka's settings and figures of their own, are mercury #455 (its Increment 242, merge `e19af8b3`,
    MERGED 2026-12-11). One difference came out of it: the Java client is idempotent by default and
    librdkafka is not, and an idempotent producer of librdkafka stops for good on a sequence error where the
    Java client continues. The maintainer's rulings for the Rust template, which differ from this
    repository's "Docs are enough": it sets `enable.idempotence: true` "with recovery" - the Rust publisher
    replaces a producer that the client has stopped - and `linger.ms: 0` ("agree to set linger.ms=0 in the
    template"), since with an idempotent librdkafka producer `0` was the faster setting for every sender that
    waits for its answers. That is mercury #456 (its Increment 243, merge `5a8c8a02`), MERGED 2026-12-11.
    With it every piece of work in this thread is merged; what is left is the two observations named above.
  - origin: 2026-12-10-222859
  <!-- id: route-flow-control-and-bulk-publish | created: 2026-12-10 | last_used: 2026-12-11 | uses: 4 | tier: working | origin: 2026-12-10-222859 -->
