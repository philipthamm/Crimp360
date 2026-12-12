import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cameraTravelSeconds, GripShowcase, WorkoutGripPreview } from './grip-showcase.mjs';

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
  const labels = ['Outer edge · 20 mm', 'Outer edge · 30 mm', 'Center edge · 22 mm', 'Two-finger pocket · 25 mm'];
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

test('Workout previews wait for a settled board and repeat ten seconds after returning', () => {
  const preview = new WorkoutGripPreview();
  const phase = '0:WARM_UP';
  const pose = { grip: { label: 'Outer edge · 30 mm', x: 0.144 }, deep: true };
  preview.update(3, phase, pose, false);
  assert.equal(preview.preview, undefined);
  assert.ok(preview.holdsBoard(phase));
  preview.update(0, phase, pose, true);
  assert.deepEqual(preview.preview, { ...pose.grip, offset: 0.144, deep: true });
  preview.update(cameraTravelSeconds, phase, pose, true);
  assert.equal(preview.phase, 'hold');
  preview.update(1.9, phase, pose, true);
  assert.equal(preview.phase, 'hold');
  preview.update(0.1, phase, pose, true);
  assert.equal(preview.phase, 'pullback');
  assert.equal(preview.preview, undefined);
  preview.update(cameraTravelSeconds, phase, pose, true);
  preview.update(9.9, phase, pose, true);
  assert.ok(!preview.holdsBoard(phase));
  preview.update(0.1, phase, pose, false);
  assert.ok(preview.holdsBoard(phase));
  assert.equal(preview.phase, 'overview');
  preview.update(2, phase, pose, true);
  assert.equal(preview.phase, 'zoom');
});

test('Ending setup clears the label and pulls back even if warm-up follows immediately', () => {
  const preview = new WorkoutGripPreview();
  const pose = { grip: { label: 'Outer edge · 20 mm', x: 0.144 }, deep: false };
  preview.update(0, '0:CHANGE', pose, true);
  preview.update(cameraTravelSeconds, '0:CHANGE', pose, true);
  preview.update(0, '0:WARM_UP', pose, true);
  assert.equal(preview.phase, 'pullback');
  assert.equal(preview.preview, undefined);
  preview.update(cameraTravelSeconds, '0:WARM_UP', pose, true);
  preview.update(0, '0:WARM_UP', pose, true);
  assert.equal(preview.phase, 'zoom');
  preview.update(0, undefined, pose, true);
  preview.update(20, undefined, pose, true);
  assert.equal(preview.phase, 'overview');
  assert.equal(preview.preview, undefined);
});
