- [ ] **Contradiction: a lab outside the root reactor is scanned by Snyk after all - resolve (reword the two
  sentences, and rule on a placeholder).** [[conv-lab-outside-root-reactor]] says "A module outside the root reactor
  is never scanned and needs no placeholder", and [[snyk-retired-manifest-placeholders]] says that a lab "never
  needs a placeholder". The Snyk project list read on 2026-12-02 holds the lab's two modules, `lab-edge` and
  `lab-worker`: Snyk imports the manifests it finds in the repository, whatever the root pom lists, and the two
  were among the seven projects that failed 4.12.31. For the maintainer: say which scanners the sentence about
  the reactor is true of, and rule whether a lab module that is retired gets a placeholder pom, as a retired
  reactor module does. Until then a lab's poms take every dependency fix that the reactor's poms take (#708), and
  the lab stays out of the root reactor as ruled.
  <!-- id: lab-poms-scanned-by-snyk | created: 2026-12-02 | last_used: 2026-12-11 | uses: 2 | tier: working | origin: 2026-12-02-184959 -->
