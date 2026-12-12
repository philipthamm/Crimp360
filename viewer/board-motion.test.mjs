import assert from 'node:assert/strict';
import { test } from 'node:test';
import { BoardAdjustment, adjustmentPause } from './board-motion.mjs';

const duration = 2.833;

test('The flip to short edges lifts first and the flip to deep edges lowers last', () => {
  const board = new BoardAdjustment(duration);
  board.update(0, true, false, true);
  board.update(0.2, false, false, false);
  assert.equal(board.time, duration);
  assert.ok(board.lift > 0);
  board.update(0.3, false, false, false);
  const raised = board.lift;
  assert.ok(board.time < duration);
  board.update(1.4, false, false, false);
  assert.equal(board.lift, raised);
  board.update(3, false, false, false);
  assert.equal(board.time, 0);
  assert.equal(board.lift, raised);
  board.update(1.4, true, false, false);
  assert.ok(board.time > 0 && board.time < duration);
  assert.equal(board.lift, raised);
  board.update(duration - 1.4 + 0.2, true, false, false);
  assert.equal(board.time, duration);
  assert.ok(board.lift > 0 && board.lift < raised);
  board.update(adjustmentPause, true, false, false);
  assert.equal(board.lift, 0);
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
  board.update(0, true, true, true);
  assert.equal(board.time, duration);
  assert.equal(board.lift, 0);
  assert.equal(board.leg, undefined);
});

test('A pending preview lets a running flip finish and holds the target face', () => {
  const board = new BoardAdjustment(duration);
  board.update(duration + adjustmentPause, true, true, false);
  board.update(0.5, true, true, false);
  const turned = board.time;
  board.update(0.5, true, true, false, true);
  assert.ok(board.time < turned);
  board.update(duration, true, true, false, true);
  board.update(duration + adjustmentPause, true, true, false, true);
  assert.equal(board.time, duration);
  assert.equal(board.lift, 0);
  assert.equal(board.leg, undefined);
  board.update(0.5, true, true, false);
  assert.ok(board.time < duration);
});
