import assert from 'node:assert/strict';
import test from 'node:test';
import { homeIntroPose, homeOverviewYawRate, introSeconds, introZoomSeconds } from './home-intro.mjs';

test('the board starts at 15 degrees and turns while zooming in', () => {
  const start = homeIntroPose(0);
  assert.equal(start.pullback, 1);
  assert.ok(Math.abs(start.yaw - Math.PI / 12) < 1e-9);

  const zooming = homeIntroPose(introZoomSeconds / 2);
  assert.ok(zooming.pullback > 0 && zooming.pullback < 1);
  assert.ok(zooming.yaw > start.yaw);
  assert.equal(zooming.finished, false);
  assert.equal(homeIntroPose(introZoomSeconds).pullback, 0);
});

test('the intro completes one turn and matches the overview rotation speed', () => {
  const end = homeIntroPose(introSeconds);
  assert.equal(end.finished, true);
  assert.ok(Math.abs(end.yaw - homeIntroPose(0).yaw - 2 * Math.PI) < 1e-9);

  const interval = 0.00001;
  const preceding = homeIntroPose(introSeconds - interval);
  assert.equal(preceding.finished, false);
  const endSpeed = (end.yaw - preceding.yaw) / interval;
  assert.ok(Math.abs(endSpeed - homeOverviewYawRate) < 0.001);
});
