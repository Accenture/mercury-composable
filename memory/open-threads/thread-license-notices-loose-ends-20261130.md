- [ ] **License statements and notices: what the review of #692 left open** (2026-11-30; #692 to #695 merged,
  and the notices' Rust twin, mercury #434; the rule is [[conv-artifacts-state-their-own-license]]).
  - **The packs' question UI.** `extensions/agent-question/resources/public/assets/index-*.js` in mercury-python
    and mercury-nodejs - one bundle of 310 kB, built from `extensions/agent-question-ui` in the Node.js pack -
    carries no license notice either, and neither pack has a notices file for it. Reported to the maintainer
    2026-11-30; not raised.
  - **The starter templates.** A Maven build of an application copied out of `templates/starter-*` inherits
    `Apache License, Version 2.0` and Spring Boot's url, scm and developer from `spring-boot-starter-parent`, though
    template sources carry no Apache header by the ruling of 2026-09-11 (a field application is not open source).
    The remedy, measured with Maven's model builder: `<url/>`, `<licenses><license/></licenses>`,
    `<developers><developer/></developers>`, an `<scm>` with empty fields, and a description - the form Spring
    Initializr generates. The Gradle build of the same template claims nothing.
  - **Poms outside the three folders.** The five `helpers/` modules declare no license of their own
    (`kafka-standalone` is a test-scope dependency of `kafka-connector`; `redis-standalone` nests the embedded
    Redis binaries, so its notice needs a look first). The root aggregator `parent-mercury` has no parent and
    therefore no license from any source; nothing resolves it.
  - **Jars and sources.** No library jar carries `META-INF/LICENSE`. Sixteen main sources lack the header:
    fourteen in `minigraph-playground-engine` (`math/*` and `models/GraphSession.java`), two in `platform-core`
    (`services/ActuatorServices.java`, `services/TemporaryInbox.java`). The exported `mercury-platform` skill's
    frontmatter states no license. `LICENSE` line 190 says "Accenture." where the source headers say "Accenture
    Technology".
  - **The scanner.** Nothing shows that the license block was re-run through the scanner that reported "unknown".
    What it reports for `io.netty:netty-buffer`, whose own pom names no license either, tells whether it reads raw
    poms at all.
  - **A guard.** Nothing checks that a new library pom carries the five elements.
  - origin: 2026-11-30-195734
  <!-- id: license-notices-loose-ends-20261130 | created: 2026-11-30 | last_used: 2026-11-30 | uses: 1 | tier: working | origin: 2026-11-30-195734 -->
