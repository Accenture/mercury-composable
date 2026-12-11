- [x] **The agent loop: `llm.run` in the engines, model turns and MCP bindings in the packs (RFC-0011 → ADR-0033) -
  CLOSED 2026-12-06 by the maintainer at the stalled-thread gate: "these features have been delivered".** The
  build plan's five steps in both engines and both packs (`extensions/agent-loop`, #605 to #611; the Rust
  catch-up, mercury #403 to #407; the packs' loop contract and MCP bindings), driven live end to end with a
  continuous trace (`docs/test-reports/agent-loop-live-drive.md`, `agent-loop-trace-lineage.md`), promoted to
  ADR-0033 on 2026-11-14, released by 4.12.29 and 4.12.30 and, for the example graphs, 4.12.31. Nothing was
  left undelivered; what followed has records of its own (ADR-0035, ADR-0036, [[bp-agent-orchestration]]).
  **Lesson:** a route names the capability and never the transport (`mermaid.render`).
  - origin: 2026-10-28-233011; close 2026-12-06-052210
  → proposal: RFC-0011
  <!-- id: agent-loop-llm-run | created: 2026-10-28 | last_used: 2026-12-06 | uses: 29 | tier: archive-candidate | origin: 2026-10-28-233011 -->
