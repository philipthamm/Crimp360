import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cameraTravelSeconds, GripShowcase } from './grip-showcase.mjs';

test('Close-ups follow five-second overviews and hold for four seconds after the camera settles', () => {
  const short = { label: 'Outer edge · 20 mm', deep: false, offset: 0.14 };
  const deep = { label: 'Two-finger pocket · 25 mm', deep: true, offset: 0.07 };
  const showcase = new GripShowcase([deep, short], false, () => 0);
  showcase.update(4.9, true);
  assert.equal(showcase.phase, 'overview');
  showcase.update(0.1, true);
  assert.equal(showcase.deep, true);
  showcase.update(3, false);
  assert.equal(showcase.preview, undefined);
  showcase.update(0, true);
  assert.equal(showcase.preview, deep);
  showcase.update(cameraTravelSeconds, true);
  showcase.update(3.9, true);
  assert.equal(showcase.preview, deep);
  showcase.update(0.1, true);
  assert.equal(showcase.preview, undefined);
  showcase.update(cameraTravelSeconds, true);
  showcase.update(4.9, true);
  assert.equal(showcase.preview, undefined);
  assert.equal(showcase.deep, true);
  showcase.update(0.1, true);
  assert.equal(showcase.deep, false);
  showcase.update(0, true);
  assert.equal(showcase.preview, short);
});

test('Three distinct grips separate repeats across reshuffles and board flips', () => {
  const labels = ['Outer edge · 20 mm', 'Outer edge · 30 mm', 'Center edge · 22 mm', 'Pocket inset · 30 mm'];
  const pockets = labels.flatMap((label, index) => [-1, 1].map(offset => ({ label, offset, deep: index % 2 === 0 })));
  pockets.push({ ...pockets[0], deep: false });
  const showcase = new GripShowcase(pockets, false, () => 0);
  const seen = new Set();
  const recent = [];
  for (let i = 0; i < labels.length * 3; i++) {
    showcase.update(5, true);
    if (showcase.phase === 'turn') showcase.update(0, true);
    const pocket = showcase.preview;
    assert.ok(!recent.includes(pocket.label));
    seen.add(pocket);
    recent.unshift(pocket.label);
    if (recent.length > 3) recent.pop();
    showcase.update(cameraTravelSeconds, true);
    showcase.update(4, true);
    showcase.update(cameraTravelSeconds, true);
  }
  assert.equal(seen.size, pockets.length);
});
