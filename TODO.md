# TODO

## Current compatibility target

The Java artifact and Node compatibility target are both `0.7.4`.
See the [upstream snapshot](docs/upstream-snapshot.md) for the pinned commit
and [migration status](docs/remaining-migration-items.md) for verification and known differences.

## Node 0.7.2 follow-up history

The [0.7.2 follow-up plan](docs/upstream-v0.7.2-followup-plan.md) records the earlier comparison baseline. Open items still apply.

- [x] Port TOC depth, front matter comments, and the Default, Ember, and Harbor themes.
- [x] Align CLI help and document browser-side syntax highlighting.
- [x] Compare help, TOC, front matter, and repeated PNG references and embeds
  against the Node 0.7.2 bundle.
- [x] Compare image budgets, bounded reads, and repeated SVG embeds against
  Node 0.7.2.
- [ ] Compare remaining asset and output path races during conversion.
- [ ] Compare Markdown parser edge cases, including tables after prose in
  list items, escaped pipes in inline code, footnotes, and raw HTML diagnostic
  ranges. Use the [older parser findings](docs/upstream-v0.4.0-gap-analysis.md)
  to select cases.
- [ ] Check browser-side highlighting across the supported languages and
  compare printing and behavior with JavaScript disabled.
- [x] Run the packaged JAR smoke test and Node 0.7.2 comparison on Java 25.
- [ ] Verify the same packaged JAR on Java 8 and check release asset
  attachment when a matching release is published.

Keep the pinned 0.4.0, 0.5.0, and 0.6.0 fixtures for regression testing.
The [image follow-up](docs/upstream-v0.5.0-followup-plan.md) documents earlier
boundary and race cases. Use Node 0.7.2 to verify their current behavior.
