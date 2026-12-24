# Upstream CLI Mapping

The option names, single-input contract, defaults, stdout/stderr roles, and
exit-code classes follow upstream Node 0.7.4. The Java executable uses JAR
invocation syntax and documents browser-side syntax highlighting.

| Upstream option / behavior | Java implementation | Status / difference |
| --- | --- | --- |
| `<input.md>` plus required `--out <output.html>` | `CliArguments`, `FileConversion` | Implemented; `.md` and `.markdown` input accepted. |
| `--title`, `--lang`, `--asset-root` | `CliOptions`, `LocalAssetResolver` | Implemented with same option names and intent. |
| `--theme` | `CliOptions`, `HtmlDocumentRenderer` | Selects default, ember, harbor, or tint at conversion time. |
| `--image-mode` | `CliOptions`, `ImageEmbeddingSession` | Defaults to reference and supports explicit embedding. |
| `--toc-depth`, `--preserve-front-matter` | `CliOptions`, `MarkdownConverter` | TOC levels 1–6 and optional escaped source YAML comment. |
| Syntax highlighting | Bundled HTML viewer | Java highlights in the browser. Node inserts spans during conversion. |
| `--no-toc`, `--max-output-mib` | `CliOptions`, `MarkdownConverter` | Implemented; cap is checked against input and completed output. |
| `--report-json`, `--force` | `FileConversion` | Implemented for ordinary files; Node's complete publication/race contract remains to be ported. |
| `--help`, `--version` | `MikuMd2htmlCli` | Implemented; help uses Java invocation syntax. |
| Exit codes 0/1/2/3 | `MikuMd2htmlCli`, `FileConversion` | Implemented for success, processing/I/O, usage, and internal failures. |
| Strict UTF-8 and bounded input read | `FileConversion` | Implemented with JDK decoder and configured cap. |
| Atomic output/report staging | `FileConversion` | Stages both beside their targets before commit; injected report-stage/commit tests pass. Reference-scan collision guards are implemented. Additional filesystem race cases remain. |

See [CLI reference](cli.md) for user-facing behavior and
[remaining migration items](remaining-migration-items.md) for known gaps.
