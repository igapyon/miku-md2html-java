import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';

const upstream = process.argv[2];
if (!upstream) throw new Error('Usage: node scripts/build-highlight-viewer.mjs <node-project>');
const require = createRequire(resolve(upstream, 'package.json'));
assert.equal(require('highlight.js/package.json').version, '11.11.1');
const grammars = 'bash css diff java javascript json markdown powershell python typescript xml yaml'.split(' ');
const entry = [
  "import hl from 'highlight.js/lib/core';",
  ...grammars.map(name => `import ${name} from 'highlight.js/lib/languages/${name}';`),
  ...grammars.map(name => `hl.registerLanguage('${name}', ${name});`),
  readFileSync(new URL('./highlight-viewer-entry.js', import.meta.url), 'utf8'),
].join('\n');
const license = readFileSync(resolve(upstream, 'node_modules/highlight.js/LICENSE'), 'utf8').trim();
const result = await require('esbuild').build({
  stdin: { contents: entry, resolveDir: resolve(upstream) },
  bundle: true,
  write: false,
  minify: true,
  target: 'es2020',
  banner: { js: `/*! highlight.js 11.11.1\n${license}\n*/` },
});
writeFileSync(new URL('../src/main/resources/jp/igapyon/mikumd2html/viewer/highlight.js', import.meta.url),
  result.outputFiles[0].text);
