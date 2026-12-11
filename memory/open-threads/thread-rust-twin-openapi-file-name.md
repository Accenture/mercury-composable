- [ ] **The Rust engine's twin of #735: a draft's OpenAPI file name by the graph-id rule, and the bundle's copy.**
  The Rust engine writes a draft's root `name` into `Content-Disposition` as typed
  (`crates/knowledge-graph/src/rest.rs`, read on 2026-12-11 and not changed), as this engine did before #735, and
  it holds a copy of the Playground bundle, which #735 rebuilt for the Java target only (`npm run release`).
  For the maintainer's word: the same rule in the Rust route with a test that fails first, and
  `npm run release:rust` - #735 is merged, squash `0af19129e` - as a pull request in the Rust repository
  ([[help-edit-needs-bundle-release]], [[finding-answered-for-every-input-of-its-line]]).
  <!-- id: rust-twin-openapi-file-name | created: 2026-12-11 | last_used: 2026-12-11 | uses: 1 | tier: working | origin: 2026-12-11-200620 -->
