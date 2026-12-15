import assert from 'node:assert/strict';
import test from 'node:test';
import { homeIntroPose, introTurnSeconds, introZoomSeconds } from './home-intro.mjs';

test('the intro zooms to overview size before rotating the board once', () => {
  assert.deepEqual(homeIntroPose(0), { pullback: 1, yaw: 0, finished: false });
  assert.deepEqual(homeIntroPose(introZoomSeconds), { pullback: 0, yaw: 0, finished: false });
  const turning = homeIntroPose(introZoomSeconds + introTurnSeconds / 2);
  assert.equal(turning.pullback, 0);
  assert.ok(Math.abs(turning.yaw - Math.PI) < 1e-9);
  assert.equal(turning.finished, false);
  assert.deepEqual(homeIntroPose(introZoomSeconds + introTurnSeconds),
    { pullback: 0, yaw: Math.PI * 2, finished: true });
});
