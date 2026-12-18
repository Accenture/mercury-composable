- [x] **The Playground bundle is built by its lock file's Vite 8.4.4 again - CLOSED 2026-12-18.** The Dependabot
  merge #740 had moved the lock file from Vite 8.3.5 to 8.4.4 and rebuilt no bundle. Rebuilt on the maintainer's
  word: #746 (squash `3425349d3`) and mercury #464 (merge `d6252db2`), both MERGED 2026-12-18; every chunk, the
  application's stylesheet and the entry page changed, and the two bundles gave the same page at every step of
  a side-by-side drive in a browser. Lesson: a bundler update that rebuilds no bundle leaves the shipped bundle
  behind its lock, so its merge is read for bundle files. origin: 2026-12-18-012805.
  → serves: vision-mercury-composable
  <!-- id: bundle-rebuild-vite-8-4-4 | created: 2026-12-18 | last_used: 2026-12-18 | uses: 2 | tier: archive-candidate | origin: 2026-12-18-002537 -->
