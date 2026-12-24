# CLI Reference

The Java artifact is version `0.7.4` and follows the Node 0.7.4 CLI contract.
The Java help uses JAR invocation syntax and documents the browser-side
highlighting behavior.

```text
java -jar miku-md2html-java-0.7.4.jar <input.md> --out <output.html> [options]
```

Options:

- `--out <file>`: required `.html` destination.
- `--title <text>`: override the document title.
- `--lang <tag>`: set the document language; default is `ja`.
- `--asset-root <directory>`: allow local images under this directory. Paths
  in Markdown remain relative to the Markdown file.
- `--toc-depth <n>`: include levels 1 through n in the table of contents, with a default of 6. `--no-toc` takes precedence.
- `--preserve-front-matter`: include the original front matter in an HTML head comment, escaping `&`, `<`, and `>`.
- `--no-toc`: omit the generated table of contents.
- `--image-mode <reference|embed>`: choose how local raster images are handled;
  `reference` is the default and uses a relative URL from the HTML output,
  while `embed` stores image bytes in the HTML.
- `--max-output-mib <n>`: input and HTML size limit, 1 through 1024 MiB;
  default is 100 MiB.
- `--report-json <file>`: write a schema version 2 conversion report.
- `--force`: replace existing regular output and report files.
- `--help`, `--version`: print help or product version.

When the first direct article element is an H1, the generated table of
contents follows that heading; otherwise it appears before the article.
Repeated formatting blank lines between structural elements are limited to
one blank line. Inline text and code whitespace are preserved.

The executable JAR bundles its parser and sanitizer dependencies. Remote images
are rejected. Local raster images are referenced by default or embedded with
`--image-mode embed`; Base64 images, validated SVG, and inline SVG are embedded
in both modes. See [remaining migration items](remaining-migration-items.md)
for parser, sanitizer, and CLI differences from Node.

Successful conversion prints one summary line to stdout. Diagnostics go to
stderr. Exit codes are 0 for success, 1 for conversion or I/O failure, 2 for
usage errors, and 3 for unexpected internal errors.

## Themes

Use `--theme default`, `--theme ember`, `--theme harbor`, or `--theme tint` to select the output theme. The default is `default`. Output embeds the shared CSS and only the selected theme override. Harbor uses a white background even when the system is set to dark mode.

## Code highlighting

Recognized Markdown fences are highlighted by bundled highlight.js in the
viewer, with no network access required. Code stays readable as plain text
with JavaScript disabled, for unknown languages, or when a block exceeds
256 KiB or the remaining 1 MiB document budget. Raw HTML code is not
highlighted. Node 0.7.4 instead inserts highlighted spans during conversion.

## Output publication

Without `--force`, publication uses a hard link from a temporary file in the
destination directory. This prevents replacing an existing destination,
including one created while conversion runs. As in the Node CLI, the
destination filesystem must support hard links for this mode.
