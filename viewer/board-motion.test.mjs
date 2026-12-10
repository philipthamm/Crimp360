import assert from 'node:assert/strict';
import { test } from 'node:test';
import { adjustmentLift, adjustmentPause } from './board-motion.mjs';

const duration = 2.833;

test('Unwinding lifts the deck first and lowers it before the end of the roll', () => {
  const lift = elapsed => adjustmentLift(elapsed, duration, true);
  assert.equal(lift(0), 0);
  assert.ok(lift(0.42) > lift(0.2));
  assert.ok(lift(0.42) > lift(1.4) && lift(1.4) > 0);
  assert.equal(lift(duration), 0);
});

test('Winding lifts during the roll and settles before the loop repeats', () => {
  const lift = elapsed => adjustmentLift(elapsed, duration, false);
  assert.equal(lift(0), 0);
  assert.ok(lift(2.3) > lift(1.3));
  assert.ok(lift(2.3) > lift(duration) && lift(duration) > 0);
  assert.equal(lift(duration + adjustmentPause), 0);
});
