import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync, truncateSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';

const [bundle, jar] = process.argv.slice(2);
if (!bundle || !jar) {
  throw new Error('Usage: node scripts/compare-node-v0.7.4-java.mjs <node-bundle> <java-jar>');
}
const node = [process.execPath, resolve(bundle)];
const java = ['java', '-jar', resolve(jar)];
const cwd = mkdtempSync(join(tmpdir(), 'miku-md2html-parity-'));

function run([command, ...prefix], args, status = 0, warning = false) {
  const result = spawnSync(command, [...prefix, ...args], { cwd });
  if (result.error) throw result.error;
  assert.equal(result.status, status, result.stderr.toString('utf8'));
  if (status === 0 && !warning) assert.equal(result.stderr.length, 0);
  return result.stdout;
}

function viewer(html, element) {
  const match = html.match(new RegExp(`<${element}>([\\s\\S]*?)</${element}>`));
  assert.ok(match, `Missing ${element}`);
  return match[1];
}

try {
  assert.match(run(node, ['--version']).toString('utf8'), /^miku-md2html 0\.7\.4\n$/);
  const javaVersion = run(java, ['--version']).toString('utf8').trim().split(' ').pop();
  const nodeHelp = run(node, ['--help']);
  assert.equal(javaVersion, '0.7.4');
  const javaHelp = run(java, ['--help']);
  const expectedTitle = Buffer.from('miku-md2html 0.7.4\n');
  assert.deepEqual(nodeHelp.subarray(0, nodeHelp.indexOf(10) + 1), expectedTitle, 'Node help title');
  assert.deepEqual(javaHelp.subarray(0, javaHelp.indexOf(10) + 1), expectedTitle, 'Java help title');
  const javaBody = javaHelp.subarray(javaHelp.indexOf(10) + 1).toString('utf8')
    .replaceAll(`java -jar miku-md2html-java-${javaVersion}.jar`, 'node miku-md2html-0.7.4.mjs');
  const javaHighlightNotice = [
    'Viewing:',
    '  The Java viewer highlights recognized Markdown code fences offline when',
    '  JavaScript is enabled. With JavaScript disabled, code remains plain text.',
    '',
    '',
  ].join('\n');
  assert.ok(javaBody.includes(javaHighlightNotice), 'Java help must describe browser-side highlighting');
  assert.deepEqual(Buffer.from(javaBody.replace(javaHighlightNotice, '')),
    nodeHelp.subarray(nodeHelp.indexOf(10) + 1));

  writeFileSync(join(cwd, 'guide.md'), '---\ntitle: "A & -->"\n---\n# One\n\n## Two\n\n### Three\n');
  for (const [name, flags, levels] of [
    ['default', [], [1, 2, 3]],
    ['ember', ['--theme=ember'], [1, 2, 3]],
    ['harbor', ['--theme', 'harbor'], [1, 2, 3]],
    ['tint', ['--theme', 'tint'], [1, 2, 3]],
    ['limited', ['--toc-depth=2', '--preserve-front-matter'], [1, 2]],
    ['hidden', ['--toc-depth', '2', '--no-toc'], []],
  ]) {
    const outputs = [node, java].map((runtime, index) => {
      const output = `${name}-${index}.html`;
      run(runtime, ['guide.md', '--out', output, ...flags]);
      const html = readFileSync(join(cwd, output), 'utf8');
      assert.deepEqual(Array.from(html.matchAll(/<li data-level="([1-6])"/g), m => Number(m[1])), levels);
      assert.match(html, /id="miku-h-three"/);
      const comment = html.match(/<!-- Markdown front matter \(entities escaped\)\n([\s\S]*?)\n-->/);
      if (name === 'limited') assert.equal(comment?.[1], '---\ntitle: "A &amp; --&gt;"\n---');
      else assert.equal(comment, null);
      for (const element of ['style', 'script']) viewer(html, element);
      return html;
    });
    assert.deepEqual(outputs[0], outputs[1], `${name}: complete HTML`);
  }
  for (const runtime of [node, java]) {
    run(runtime, ['guide.md', '--out', 'invalid.html', '--toc-depth', '7'], 2);
    run(runtime, ['guide.md', '--out', 'invalid.html', '--theme', 'unknown'], 2);
  }
  writeFileSync(join(cwd, 'pixel.png'), Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/odcAAAAASUVORK5CYII=', 'base64'));
  writeFileSync(join(cwd, 'images.md'), '![One](pixel.png)\n\n![Two](pixel.png)\n');
  for (const mode of ['reference', 'embed']) {
    const outputs = [node, java].map((runtime, index) => {
      const output = `${mode}-${index}.html`;
      const report = `${mode}-${index}.json`;
      run(runtime, ['images.md', '--out', output, '--image-mode', mode, '--report-json', report]);
      const result = JSON.parse(readFileSync(join(cwd, report), 'utf8'));
      assert.equal(result.success, true);
      assert.equal(result.output.imageMode, mode);
      assert.equal(result.stats.imageOccurrences, 2);
      assert.equal(result.stats.uniqueAssets, 1);
      return { html: readFileSync(join(cwd, output), 'utf8'), stats: result.stats };
    });
    assert.deepEqual(outputs[0], outputs[1], `${mode}: HTML and image statistics`);
  }
  writeFileSync(join(cwd, 'vector.svg'),
    '<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><rect width="10" height="10"/></svg>');
  writeFileSync(join(cwd, 'vector.md'), '![One](vector.svg)\n\n![Two](vector.svg)\n');
  for (const mode of ['reference', 'embed']) {
    const vectors = [node, java].map((runtime, index) => {
      const output = `vector-${mode}-${index}.html`;
      const report = `vector-${mode}-${index}.json`;
      run(runtime, ['vector.md', '--out', output, '--image-mode', mode, '--report-json', report]);
      const result = JSON.parse(readFileSync(join(cwd, report), 'utf8'));
      assert.equal(result.stats.embeddedImageOccurrences, 2);
      return { html: readFileSync(join(cwd, output), 'utf8'), stats: result.stats, diagnostics: result.diagnostics };
    });
    assert.deepEqual(vectors[0], vectors[1], `${mode}: repeated local SVG`);
  }
  const png = readFileSync(join(cwd, 'pixel.png'));
  for (const [size, count, status] of [[700000, 1, 0], [800000, 1, 1], [1048577, 1, 1], [390000, 2, 1], [380000, 2, 0]]) {
    writeFileSync(join(cwd, 'budget.png'), png);
    truncateSync(join(cwd, 'budget.png'), size);
    writeFileSync(join(cwd, 'budget.md'), '![Pixel](budget.png)\n\n'.repeat(count));
    const outputs = [node, java].map((runtime, index) => {
      const output = `budget-${size}-${index}.html`;
      const report = `budget-${size}-${index}.json`;
      run(runtime, ['budget.md', '--out', output, '--report-json', report, '--image-mode', 'embed', '--max-output-mib', '1'], status);
      const result = JSON.parse(readFileSync(join(cwd, report), 'utf8'));
      assert.equal(existsSync(join(cwd, output)), status === 0);
      return { html: status === 0 ? readFileSync(join(cwd, output), 'utf8') : null, stats: result.stats, diagnostics: result.diagnostics };
    });
    assert.deepEqual(outputs[0], outputs[1], `embed budget ${size} bytes x ${count}`);
  }

  writeFileSync(join(cwd, 'large.png'), png);
  writeFileSync(join(cwd, 'large.bin'), 'unknown image format');
  for (const file of ['large.png', 'large.bin']) {
    truncateSync(join(cwd, file), 100 * 1024 * 1024 + 1);
  }
  writeFileSync(join(cwd, 'large.md'), '![Raster](large.png)\n\n![Unknown](large.bin)\n');
  const large = [node, java].map((runtime, index) => {
    const output = `large-${index}.html`;
    const report = `large-${index}.json`;
    run(runtime, ['large.md', '--out', output, '--report-json', report], 0, true);
    const result = JSON.parse(readFileSync(join(cwd, report), 'utf8'));
    assert.equal(result.success, true);
    assert.equal(result.stats.referencedImageOccurrences, 1);
    assert.equal(result.stats.omittedImageOccurrences, 1);
    assert.equal(result.diagnostics.filter(d => d.code === 'W_IMAGE_INSPECTION_SKIPPED').length, 2);
    return { html: readFileSync(join(cwd, output), 'utf8'), stats: result.stats, diagnostics: result.diagnostics };
  });
  assert.deepEqual(large[0], large[1], 'bounded image inspection');

  writeFileSync(join(cwd, 'missing.md'), '![Missing](missing.png)\n');
  for (const [index, runtime] of [node, java].entries()) {
    for (const [input, target] of [['images.md', 'pixel.png'], ['missing.md', 'missing.png']]) {
      const output = `collision-${index}-${target}.html`;
      run(runtime, [input, '--out', output, '--force', '--report-json', target], 1);
      assert.equal(existsSync(join(cwd, output)), false, 'colliding report must prevent HTML publication');
      assert.equal(existsSync(join(cwd, 'missing.png')), false, 'missing image path must remain absent');
      assert.deepEqual(readFileSync(join(cwd, 'pixel.png')), png, 'referenced image bytes must be preserved');
    }
  }
  writeFileSync(join(cwd, 'tables.md'),
    '- Before\n  | A | B |\n  | --- | --- |\n  | a | b |\n\n| Header |\n| --- |\n\n<table><thead><tr><th>Raw</th></tr></thead><tbody></tbody></table>\n');
  const tables = [node, java].map((runtime, index) => {
    const output = `tables-${index}.html`;
    run(runtime, ['tables.md', '--out', output]);
    return readFileSync(join(cwd, output), 'utf8');
  });
  assert.equal(tables[0], tables[1], 'list table, header-only Markdown table, and author HTML table');
  writeFileSync(join(cwd, 'table-cells.md'),
    '| A | B | C |\n| --- | --- | --- |\n| `a\\|b` | c | d | ignored |\n| only |\n');
  const cellOutputs = [node, java].map((runtime, index) => {
    const output = `table-cells-${index}.html`;
    run(runtime, ['table-cells.md', '--out', output]);
    return readFileSync(join(cwd, output), 'utf8');
  });
  assert.equal(cellOutputs[0], cellOutputs[1], 'escaped pipe, excess cells, and missing cells');
  writeFileSync(join(cwd, 'footnotes.md'),
    'First[^note], second[^note], third[^other].\n\n[^other]: Other footnote.\n\n[^note]: Note with **bold**.\n\n    Follow-up.\n');
  const footnotes = [node, java].map((runtime, index) => {
    const output = `footnotes-${index}.html`;
    const report = `footnotes-${index}.json`;
    run(runtime, ['footnotes.md', '--out', output, '--report-json', report], 0, true);
    const html = readFileSync(join(cwd, output), 'utf8');
    const ids = [...html.matchAll(/<li id="(miku-fn-[^"]+)">/g)].map(match => match[1]);
    const links = [...html.matchAll(/<a href="#(miku-fn(?:ref)?-[^"]+)" ([^>]+)>(.*?)<\/a>/g)]
      .map(match => match.slice(1));
    const result = JSON.parse(readFileSync(join(cwd, report), 'utf8'));
    assert.equal(result.diagnostics.some(d => d.code === 'W_ANCHOR_UNRESOLVED'), false);
    assert.equal(links.length, 6, 'three references and three return links');
    return { ids, links };
  });
  assert.deepEqual(footnotes[0], footnotes[1], 'footnote destinations and accessible link names');
  console.log('Node 0.7.4 / Java comparison passed, including tables and repeated footnote links.');
} finally {
  rmSync(cwd, { recursive: true, force: true });
}
