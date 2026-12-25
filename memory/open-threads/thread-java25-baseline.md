- [ ] **(blueprint) Raise the minimum Java to 25 (planned 2026-11-20, Eric; approval pending).** When approved: the
  reactor's compiler release and the toolchain pins, the CI matrix (the `Build & Unit Tests (Java 21)` job and the
  starter-template checks), the starter templates' Gradle and Maven files, the docs that name Java 21 as the baseline
  ([[stack-language-java21]]), and then the lift of [[conv-reentrantlock-not-synchronized]] - JEP 491 makes
  `synchronized` non-pinning on JDK 24+, so the `ReentrantLock` rule becomes a preference, not a requirement; the lock
  code written under it (#661, #662) stays as it is. Until approval nothing changes: the rule holds and the build stays
  on 21. Status: planned, awaiting Eric's approval; the trigger used to be field adoption of Java 25.
  **Waiting on this (2026-11-29):** ClassGraph 6.x, which is compiled for Java 25 - `platform-core` stays on 4.8.x
  until then (4.8.201 since #732), and `SimpleClassScanner` then enables class, annotation, method and field information and class
  visibility explicitly, since 6.x has no `enableAllInfo()` ([[conv-upgrade-check-java-baseline]]).
  **Re-affirmed 2026-12-25 at the stalled-thread gate** (the maintainer: "Still planned"): the lift stays planned
  and waits for his approval; the build stays on Java 21 and the `ReentrantLock` rule holds.
  → serves: vision-mercury-composable
  <!-- id: java25-baseline | created: 2026-11-20 | last_used: 2026-12-25 | uses: 5 | tier: working | origin: 2026-11-20-104438 -->
