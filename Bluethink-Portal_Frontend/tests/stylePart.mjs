import { readFileSync } from 'node:fs';

// All portal styles now live in src/styles/bluethink.css, built from the former layer
// files in their original order. Each former file is a section starting with
// "Part: <file name>". These helpers let older tests keep checking a single layer.
// Windows checkouts may use CRLF line endings, so they are normalised to LF first.
export const allStyles = readFileSync(new URL('../src/styles/bluethink.css', import.meta.url), 'utf8').replace(/\r\n/g, '\n');

export function stylePart(name) {
  const start = allStyles.indexOf(`Part: ${name}\n`);
  if (start < 0) throw new Error(`No style part named ${name}`);
  const next = allStyles.indexOf('\n   Part: ', start + 6);
  return allStyles.slice(start, next < 0 ? undefined : next);
}
