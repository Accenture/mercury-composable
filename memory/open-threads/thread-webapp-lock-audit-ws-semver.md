- [ ] **`npm audit` names two advisories in the Playground webapp's lock file, in packages that are not compiled
  into the bundle (found 2026-12-18, at the rebuild for Vite 8.4.4).** `ws` 8.21.1, high, GHSA-37g9-w4hg-h9qr
  (fixed in 8.23.0), comes through `happy-dom`, the tests' environment; `semver` 6.3.1, moderate,
  GHSA-rfgr-cjwv-66j6 (fixed in 6.3.2), comes through `vite-plugin-svgr`, `@svgr/core` and `@babel/core`, a
  build plugin. The notices file names neither, and the repository's Dependabot alerts list no open alert for
  an npm package, so no automated update is on its way.
  - **Left, for the maintainer's word:** an update of the lock file for the two (`npm audit fix` says a fix is
    available for both), with `npm test`, and a build to show that no bundle file changes.
  - A field scanner that reads the lock file may report them before that.
  → serves: vision-mercury-composable
  <!-- id: webapp-lock-audit-ws-semver | created: 2026-12-18 | last_used: 2026-12-18 | uses: 1 | tier: working | origin: 2026-12-18-012805 -->
