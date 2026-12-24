# miku-md2html-java

`miku-md2html-java` is the Java CLI and runtime counterpart to
[`miku-md2html`](https://github.com/igapyon/miku-md2html). It converts local
Markdown into HTML. Local raster images are referenced by default. Use
`--image-mode embed` to include supported raster images in a portable HTML file.

The Java artifact version and upstream compatibility target are both
`0.7.4`. See [remaining migration items](docs/remaining-migration-items.md)
for verified behavior and known differences.

## Build and Run

```sh
mvn -f pom.xml test
mvn -f pom.xml package
java -jar target/miku-md2html-java-0.7.4.jar --help
```

The executable JAR and local distribution ZIP are created under `target/`.
The JAR bundles its runtime dependencies and needs Java 8 or newer. The
user-facing command and option contract is in [CLI reference](docs/cli.md).

For scripts and AI agents, request a JSON report and check the process exit
code and the report's `diagnostics`. A successful conversion can include
warnings.

```sh
java -jar target/miku-md2html-java-0.7.4.jar ./guide.md --out ./out/guide.html --image-mode embed --report-json ./out/result.json
```

Use `--theme default`, `--theme ember`, `--theme harbor`, or `--theme tint` to select the output theme. The default is `default`. Output embeds the shared CSS and only the selected theme override.

The Java version highlights recognized Markdown code fences offline when the
generated HTML opens in a browser with JavaScript enabled. With JavaScript
disabled, the code remains readable as plain text. The Node.js version adds
highlighting during conversion, so its highlighted output is visible even
with JavaScript disabled.

## Upstream Mapping

The upstream snapshot, implementation status, and pinned runtime hash are in
[upstream snapshot](docs/upstream-snapshot.md). Class, test, CLI, and task
mappings are under `docs/`. Five fixed Node 0.4.0 parity fixtures are tracked
under `src/test/resources/parity/v0.4.0/`; maintainer scripts regenerate the
Node oracle and compare it with a packaged Java JAR.

## Repository Operation

`workplace/` is local scratch space for dependency probes, generated
comparisons, and temporary verification files. Maven outputs under `target/`
are ignored. Shared miku-soft references are linked from
[docs/miku-soft-reference.md](docs/miku-soft-reference.md), not copied into
this repository.

GitHub Actions runs the test/package workflow and verifies one packaged JAR
on Java 8 and 25. A separate workflow attaches runtime and sources JARs to a
Release prepared by a human; it does not create tags or Releases.

Maven plugin support is outside the product scope.

## License

Apache-2.0. See [LICENSE](LICENSE). Bundled third-party notices are in the JAR
at `META-INF/THIRD-PARTY-NOTICES.txt` and in the repository's
[third-party notice index](THIRD-PARTY-NOTICES.md).
