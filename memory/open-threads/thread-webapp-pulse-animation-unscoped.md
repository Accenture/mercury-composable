- [ ] **The Playground's connection dots do not pulse: two CSS modules name an animation that only the global
  stylesheet defines (found 2026-12-18, in the stylesheet check of the bundle rebuild; older than it).**
  `Navigation.module.css` (`.toolDotConnecting`, `.toolDotConnected`) and `NavMenu/NavMenu.module.css`
  (`.dotConnecting`, `.dotConnected`) write `animation: pulse ...`; `@keyframes pulse` is in `index.css`. A CSS
  module scopes the animation's name, so the built stylesheet uses `_pulse_7x22x_...` and `_pulse_9dbh2_...`
  and defines neither, in the Vite 8.3.5 bundle and in the 8.4.4 one. Read from the built stylesheet; the dots
  were not watched in a browser.
  - **Left, for the maintainer's word:** the fix in the webapp's source - the keyframes in each module, or the
    global name referenced as global - with a look at the dots in a browser, and the bundle released for both
    engines.
  → serves: vision-mercury-composable
  <!-- id: webapp-pulse-animation-unscoped | created: 2026-12-18 | last_used: 2026-12-18 | uses: 1 | tier: working | origin: 2026-12-18-012805 -->
