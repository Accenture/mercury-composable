- [ ] **The Playground bundle is behind its lock file: Vite 8.4.4 is locked, and the committed bundle is a Vite
  8.3.5 build (found 2026-12-18, while a help page was released for #743).** The Dependabot merge #740 (squash
  `6724cd0df`) moved `package.json` and `package-lock.json` from Vite 8.3.5 to 8.4.4 - Rolldown 1.2.15 to 1.5.1,
  with `postcss`, `source-map-js` and `@oxc-project/types` - and changed no bundle file. A build of the unchanged
  sources with the installed 8.3.5 reproduces the committed bundle byte for byte, so the bundle is what 8.3.5
  builds, and a build from the lock file would rewrite every chunk, as the bump to 8.3.5 did (#572).
  - **Left, on the maintainer's word:** `npm ci` (it fetches the five packages, which the local npm cache does not
    hold), `npm run release:all`, a comparison of the two bundles in a browser, and the same files in the Rust
    repository. The help page of #743 is in the bundle already and would be carried along.
  - Nothing is broken meanwhile: the bundle that ships is a consistent 8.3.5 build.
  - **Raised 2026-12-18, on his word ("please rebuild bundle for Vite 8.4.4"):** #746 here and mercury #464,
    both open. Every chunk, the application's stylesheet and the entry page changed; the two bundles gave the
    same page at every step of a side-by-side drive in a browser. Left: the two merges.
  → serves: vision-mercury-composable
  <!-- id: bundle-rebuild-vite-8-4-4 | created: 2026-12-18 | last_used: 2026-12-18 | uses: 2 | tier: working | origin: 2026-12-18-002537 -->
