import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';

const [nodeRepo, rhinoJar] = process.argv.slice(2);
if (!nodeRepo || !rhinoJar) {
  throw new Error('Usage: node scripts/probe-highlight-rhino.mjs <node-project> <rhino-jar>');
}
const modules = resolve(nodeRepo, 'node_modules');
const highlight = join(modules, 'highlight.js');
assert.equal(JSON.parse(readFileSync(join(highlight, 'package.json'), 'utf8')).version, '11.11.1');

const cases = [
  ['bash', 'echo "$HOME"'],
  ['css', 'a { color: red; }'],
  ['diff', '+added\n-removed\n'],
  ['java', 'public class Example { String name = "雪"; }'],
  ['javascript', 'const x = /a+/u;'],
  ['json', '{"test": true}'],
  ['markdown', '# Heading\n**bold**'],
  ['powershell', 'Write-Output $env:PATH'],
  ['python', 'def f():\n    return "雪"'],
  ['typescript', 'const n: number = 3;'],
  ['xml', '<script>const x = 1;</script>'],
  ['xml', '<?xml version="1.0"?><svg />'],
  ['yaml', 'test: true\ncount: 2'],
];

function run(command, args) {
  const result = spawnSync(command, args, { encoding: 'utf8', timeout: 20000 });
  if (result.error) throw result.error;
  assert.equal(result.status, 0, result.stderr || result.stdout);
  assert.equal(result.stderr, '');
  return result.stdout;
}

const temp = mkdtempSync(join(tmpdir(), 'miku-rhino-probe-'));
try {
  const grammars = [...new Set(cases.map(([grammar]) => grammar))];
  const sources = ['core.js', ...grammars.map(name => `languages/${name}.js`)];
  run(process.execPath, [join(modules, 'typescript/bin/tsc'), '--allowJs', '--target', 'ES5',
    '--module', 'commonjs', '--outDir', temp, ...sources.map(name => join(highlight, 'lib', name))]);
  const output = join(temp, 'probe.cjs');
  const wrap = body => `(function () { var module = { exports: {} };\n${body}\nreturn module.exports; }())`;
  const read = name => readFileSync(join(temp, name), 'utf8');
  let matched = 0;
  for (const [grammar, source] of cases) {
    const fixture = [
      `var hl = ${wrap(read('core.js'))};`,
      `hl.registerLanguage(${JSON.stringify(grammar)}, ${wrap(read(`languages/${grammar}.js`))});`,
      `var result = hl.highlight(${JSON.stringify(source)}, { language: ${JSON.stringify(grammar)}, ignoreIllegals: true });`,
      'if (result.errorRaised) throw result.errorRaised;',
      'var line = JSON.stringify(result.value);',
      'if (typeof print === "function") print(line); else console.log(line);',
    ];
    writeFileSync(output, fixture.join('\n'));
    const expected = run(process.execPath, [output]);
    const actual = spawnSync('java', ['-cp', resolve(rhinoJar), 'org.mozilla.javascript.tools.shell.Main',
      '-version', '200', output], { encoding: 'utf8', timeout: 20000 });
    if (actual.error) throw actual.error;
    if (actual.status !== 0 || actual.stderr) {
      console.error(`${grammar}: ${actual.stderr.split(/\r?\n/, 1)[0] || `exit ${actual.status}`}`);
      continue;
    }
    if (JSON.parse(actual.stdout) !== JSON.parse(expected)) {
      console.error(`${grammar}: tokenizer output differs`);
      continue;
    }
    matched++;
  }
  console.log(`Rhino and Node matched on ${matched} of ${cases.length} isolated tokenizer samples.`);
  if (matched !== cases.length) process.exitCode = 1;
} finally {
  rmSync(temp, { recursive: true, force: true });
}
