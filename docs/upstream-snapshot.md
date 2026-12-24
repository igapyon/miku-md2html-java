# Upstream Snapshot

- Repository: <https://github.com/igapyon/miku-md2html>
- Current compatibility target: Node `0.7.3` at `e42f10393cff69d8733a46b8901448400dce386b`.
- Java product artifact version: `0.7.3`. See the [0.7.3 comparison procedure](development.md) and [remaining migration items](remaining-migration-items.md).
- Historical verification for 0.7.2 is in the [0.7.2 follow-up plan](upstream-v0.7.2-followup-plan.md).
- Local source/oracle checkout: `../miku-md2html`.

## Historical Node v0.4.0 regression reference

- Commit: `b18a6e390425bd0e15387a2d608980a42a1809e9`
- Runtime bundle SHA-256: `4c5aaeac024b5c31c003e2df40d66d8e8d2e5ad4a4fbe4c2222619c83290f16c`
- Stored expected outputs: `src/test/resources/parity/v0.4.0/expected/`.

## Selective Update from Node v0.6.0

- Latest release reviewed: [`v0.6.0`](https://github.com/igapyon/miku-md2html/releases/tag/v0.6.0),
  source commit `4a0918713f8b94fffe8d447e809800a2e096cb84`.
- Adopted renderer behavior: place the generated table of contents after a
  leading direct H1 and limit repeated formatting blank lines between
  structural elements.
