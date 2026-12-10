import assert from 'node:assert/strict';
import { test } from 'node:test';
import { BoardAdjustment, adjustmentLift, adjustmentPause } from './board-motion.mjs';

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

test('A repeated adjustment turns back from the endpoint without jumping', () => {
  const board = new BoardAdjustment(duration);
  board.update(0, true, true, false);
  assert.equal(board.time, 0);
  board.update(duration + adjustmentPause, true, true, false);
  assert.equal(board.time, duration);
  board.update(0.5, true, true, false);
  assert.ok(board.time > 0 && board.time < duration);

  const { time, velocity } = board;
  board.update(0, true, false, false);
  assert.equal(board.time, time);
  assert.ok(Math.abs(board.velocity - velocity) < 0.000001);
  board.update(duration + adjustmentPause, true, false, false);
  assert.equal(board.time, duration);
  assert.equal(board.leg, undefined);
});

test('Reduced motion settles an adjustment immediately', () => {
  const board = new BoardAdjustment(duration);
  board.update(0.4, true, true, false);
  board.update(0, false, true, true);
  assert.equal(board.time, 0);
  assert.equal(board.lift, 0);
  assert.equal(board.leg, undefined);
});
