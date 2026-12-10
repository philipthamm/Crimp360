import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cameraTravelSeconds, GripShowcase } from './grip-showcase.mjs';

test('Close-ups wait for the other board face, hold for two seconds and visit every grip', () => {
  const short = { deep: false, offset: 0.14 };
  const deep = { deep: true, offset: 0.07 };
  const showcase = new GripShowcase([deep, short], false, () => 0);
  showcase.update(0.6, true);
  assert.equal(showcase.deep, true);
  showcase.update(3, false);
  assert.equal(showcase.preview, undefined);
  showcase.update(0, true);
  assert.equal(showcase.preview, deep);
  showcase.update(cameraTravelSeconds, true);
  showcase.update(1.9, true);
  assert.equal(showcase.preview, deep);
  showcase.update(0.1, true);
  assert.equal(showcase.preview, undefined);
  showcase.update(cameraTravelSeconds, true);
  showcase.update(0.6, true);
  assert.equal(showcase.deep, false);
  showcase.update(0, true);
  assert.equal(showcase.preview, short);
});
