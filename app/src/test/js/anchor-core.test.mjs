import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const A = require('../../main/assets/reader/anchor-core.js');

const text = 'Supervenience is a relation between sets of properties. ' +
  'A-properties supervene on B-properties if no two things differ in A without differing in B. ' +
  'The notion of supervenience was used by Moore in ethics.';

function sel(quoteStart, quote) { return A.describe(text, quoteStart, quoteStart + quote.length); }

test('describe captures quote and 32 chars of context', () => {
  const i = text.indexOf('no two things');
  const s = A.describe(text, i, i + 13);
  assert.equal(s.quote, 'no two things');
  assert.equal(s.prefix.length, 32);
  assert.ok(text.slice(0, i).endsWith(s.prefix));
  assert.ok(text.slice(i + 13).startsWith(s.suffix));
});

test('locates at the stored position when text is unchanged', () => {
  const i = text.indexOf('relation');
  assert.deepEqual(A.locate(text, sel(i, 'relation')), { start: i, end: i + 8 });
});

test('locates moved text after an insertion earlier in the section', () => {
  const i = text.indexOf('used by Moore');
  const s = sel(i, 'used by Moore');
  const edited = 'A new opening sentence was added in the revision. ' + text;
  const r = A.locate(edited, s);
  assert.equal(edited.slice(r.start, r.end), 'used by Moore');
});

test('uses context to pick the right one of repeated words', () => {
  const second = text.lastIndexOf('supervenience');
  const s = sel(second, 'supervenience');
  const edited = 'Intro. ' + text; // shifts everything, both occurrences still present
  const r = A.locate(edited, s);
  assert.equal(r.start, edited.lastIndexOf('supervenience'));
});

test('survives whitespace changes', () => {
  const i = text.indexOf('no two things differ');
  const s = sel(i, 'no two things differ');
  const edited = text.replace('no two things differ', 'no two\n   things  differ');
  const r = A.locate(edited, s);
  assert.equal(edited.slice(r.start, r.end), 'no two\n   things  differ');
});

test('returns null (detached) when the passage was deleted', () => {
  const i = text.indexOf('used by Moore');
  const s = sel(i, 'used by Moore in ethics');
  const edited = text.replace('The notion of supervenience was used by Moore in ethics.', 'Later uses differ.');
  assert.equal(A.locate(edited, s), null);
});

test('empty quote never anchors', () => {
  assert.equal(A.locate(text, { quote: '', prefix: '', suffix: '', start: 0, end: 0 }), null);
});
