# Log masking

An elective filter for the application log (RFC-0019): a log4j2 rewrite policy that applies the rules of your
`log-masking.yaml` to a line before an appender writes it.

It is a best effort. It masks what your rules match, in what it reads, and nothing else; it is not a detector of
credentials or of personal data. Nothing is masked until you adopt it, and it costs time on every line.

The guide is [Log Masking](https://accenture.github.io/mercury-composable/guides/log-masking/)
(`docs/guides/log-masking.md`): the rule file, how to write a pattern, what the filter reads and what it does not
reach, and what it costs.

## Adopt it

1. Add the dependency, with the version of your `platform-core`:

    ```xml
    <dependency>
        <groupId>org.platformlambda</groupId>
        <artifactId>log-masking</artifactId>
        <version>x.y.z</version>
    </dependency>
    ```

2. Copy the sample rule file `src/main/resources/log-masking/log-masking.yaml` into the `resources` folder of your
   application, and make it yours.
3. Copy `log4j2.xml`, `log4j2-json.xml` and `log4j2-compact.xml` from the same folder into the `resources` folder
   of your application. Each is the engine's own file with the appender wrapped in a `Rewrite` appender whose
   policy is `LogMasking`.

When the application starts, the line `Log masking is in force: ...` says how many rules were read and from where.
A rule file that is not there, or that holds a rule the module cannot use, stops the start and names the key at
fault.

## What is in the module

| | |
|:--|:--|
| `LogMasking` | The rewrite policy, a log4j2 plugin: `<LogMasking rules="classpath:/log-masking.yaml"/>` |
| `MaskingRules` | The rules of a rule file, and what they do to a text and to a structured message |
| `LogMaskingStartup` | The check before an application's functions load: rules that cannot be used stop the start |
| `log-masking/` in the resources | The sample rule file and the three log4j2 files, to copy |

## Tests

- `LogMaskingVectorsTest` holds the rules to `log-masking-vectors.json`, the vector file that the Rust engine's
  crate `mercury-log-masking` shares, and holds the sample rule file to the vectors' sample set.
- `LogMaskingPolicyTest` runs the three log4j2 files with the sample rules: a text line, a structured message, an
  exception and a trace record.
- `SampleRulesTimingTest` times the sample rules against texts made to provoke them.
- `LogMaskingCostTest` measures lines per second with the module and without it.
