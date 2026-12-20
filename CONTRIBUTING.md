# Contributing to jxlactose

Bug reports, feature ideas, and pull requests are welcome. Keep changes focused and prefer small PRs.

## Getting started

1. Fork and clone the repository.
2. Create a topic branch from `main` (one concern per branch / PR).
3. Make commits of logical units with meaningful messages.
4. Open a pull request against `main`.

## Toolchain

- **Runtime / bytecode**: Java 8 (`maven.compiler.release` = 8)
- **Build host**: JDK ≥ 21 recommended (embeds Multi-Release `module-info`; on JDK 8–20 that step is skipped)
- **Maven** ≥ 3.9
- Zero runtime dependencies; keep it that way unless discussed first

```sh
mvn clean verify   # unit (*Test) + integration (*IT) + package
```

CI runs Temurin Java 8 / 21 / 25 × Maven 3.9.16 (`mvn verify`).

## Formatting

Java sources are formatted with [`formatter-maven-plugin`](https://github.com/revelc/formatter-maven-plugin) using `eclipse_formatter.xml` (CRLF line endings). On JDK > 8, `validate` runs during the build; on JDK 8 it is skipped.

```sh
mvn formatter:format     # rewrite sources to match the formatter profile
mvn formatter:validate   # fail if any .java file is out of format
```

Format before committing; `mvn verify` on JDK 21+ will reject unformatted code.

Respect existing style (`com.inanna.jxlactose` packages, Java 8 APIs only). Prefer minimal diffs: if you want a large reformat, open a separate PR for that.

## Tests

- Unit tests (`*Test`, Surefire): helpers, math, bitstream — no image I/O
- Integration tests (`*IT`, Failsafe): decode samples, API smoke, PNG goldens

```sh
mvn test                              # unit only
mvn verify                            # unit + integration
mvn -pl jxlactose-lib verify
mvn -pl jxlactose-cli verify
```

Include or update tests when behavior changes.

## Adding a sample

Parameterized sample lists are **manual**. There is a single copy under root `samples/` (both modules pick it up as a test resource directory; do not add copies under `src/test/resources/`).

1. Put the `.jxl` in root `samples/`
2. Add it to the `Stream` / parameterized list in the IT class(es)
3. For third-party files, add attribution to `samples/README.md`
4. For PNG golden coverage, regenerate after intentional encode/output changes:

```sh
mvn -pl jxlactose-cli verify -Djxlactose.regenGoldens=true
```

## Commit messages

- Prefer a short summary that explains *why*, not only *what*
- Do not bump version / `JXLactose.JXLACTOSE_VERSION` unless the change is a release

If an AI agent authored or materially assisted the change, the commit **must** end with an `Assisted-by` trailer. Full rules (including the ban on unreviewed agent-only submissions) live in [AGENTS.md](AGENTS.md).

## Before opening a PR

- Run `mvn verify` locally
- Match existing style
- Include or update tests when behavior changes
- Add user-visible changes under `## [Unreleased]` in [CHANGELOG.md](CHANGELOG.md)
- Leave version bumps for release commits
- If AI-assisted, include the `Assisted-by` trailer on each relevant commit and have a **human** review the diff before opening the PR
