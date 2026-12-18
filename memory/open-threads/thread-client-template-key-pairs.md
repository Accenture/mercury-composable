- [ ] **A client template cannot set two settings whose names continue one another (found 2026-12-17, beside the
  hot-deploy key conflict; not fixed, and no shipped file is affected).** `KafkaClientConfig` reads the producer,
  consumer and Schema Registry templates through `ConfigReader`, and `SchemaCodec` takes `schema.registry.serde.*`
  from the application's composite keys, so a client's own setting names pass through the hierarchical reader
  ([[conv-config-key-value-or-parent]]). The names in the clients' configuration classes (Kafka clients 4.4.0,
  the Schema Registry client 8.3.2) hold such pairs: `bearer.auth.scope` and `bearer.auth.scope.claim.name`,
  `sasl.oauthbearer.scope` and `sasl.oauthbearer.scope.claim.name`, `schema.registry.url` and
  `schema.registry.url.randomize`, `buffer.memory` and `buffer.memory.allocation.strategy`. Run through
  `ConfigReader`: a template with `bearer.auth.scope` and `bearer.auth.scope.claim.name` hands on the second
  alone, the same file without it as the control.
  - The names were read from the classes' strings, not from the clients' documentation: some may be a broker's
    setting or a prefix constant, and the list is not checked against what an installation would set together.
  - **Left, on the maintainer's word:** whether a template is read flat, as `java.util.Properties` reads it, or
    the limit is declared in the Kafka guide; and the same question in the Rust engine.
  → serves: vision-mercury-composable
  <!-- id: client-template-key-pairs | created: 2026-12-18 | last_used: 2026-12-18 | uses: 1 | tier: working | origin: 2026-12-18-002537 -->
