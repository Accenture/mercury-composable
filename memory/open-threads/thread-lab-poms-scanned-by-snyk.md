- [x] **Contradiction: a lab outside the root reactor is scanned by Snyk after all - RESOLVED and CLOSED
  2026-12-25 at the stalled-thread gate (the maintainer: "No placeholder").** Outcome: Snyk imports every
  manifest that it finds in the repository, whatever the root pom lists, so a lab's poms take every dependency
  fix that the reactor's poms take (#708); a retired lab module gets no placeholder pom, and its Snyk project
  is removed by the field's admin. The two sentences are reworded in [[conv-lab-outside-root-reactor]] and
  [[snyk-retired-manifest-placeholders]], both brought back from the archive for it. Lesson: a sentence about
  what a scanner reads names the scanner - the one about the reactor was true of the static analysis and not
  of Snyk.
  - origin: 2026-12-02-184959
  <!-- id: lab-poms-scanned-by-snyk | created: 2026-12-02 | last_used: 2026-12-25 | uses: 3 | tier: active | origin: 2026-12-02-184959 -->
