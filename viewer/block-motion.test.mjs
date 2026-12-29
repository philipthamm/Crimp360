import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { Vector3 } from 'three';
import { BlockMotion, blockPoses, transferSeconds } from './block-motion.mjs';

import { cordPath, rigPose } from './block-rig.mjs';

// Read the bundled animation, so a change to the export cannot silently swap grips.
const glb = readFileSync(new URL('../app/src/main/assets/board/grip-block.glb', import.meta.url));
const end = 20 + glb.readUInt32LE(12);
const { nodes, animations, bufferViews, accessors } = JSON.parse(glb.toString('utf8', 20, end));
const clip = animations[0];
const tracks = clip.channels.map(({ target, sampler }) => {
  const accessor = accessors[clip.samplers[sampler].output];
  const view = bufferViews[accessor.bufferView];
  const offset = glb.byteOffset + end + 8 + (view.byteOffset ?? 0) + (accessor.byteOffset ?? 0);
  const property = { rotation: 'quaternion', translation: 'position', scale: 'scale' }[target.path];
  return { name: nodes[target.node].name + '.' + property,
    values: new Float32Array(glb.buffer, offset, accessor.count * (property === 'quaternion' ? 4 : 3)) };
});
const poses = blockPoses({ tracks });

test('all six openings or pinch faces point up with the correct rig', () => {
  const axes = [[0, 1, 0], [0, -1, 0], [-1, 0, 0], [1, 0, 0], [0, 0, 1], [0, 0, 1]];
  poses.forEach(({ pivot, rotation, single }, i) => {
    assert.ok(new Vector3(...axes[i]).applyQuaternion(rotation).y > 0.999);
    assert.ok(pivot.distanceTo(new Vector3(0, i < 4 ? 0.586 : 0.606, 0)) < 1e-6);
    assert.equal(single, tracks.find(t => t.name === 'Einzelschlaufe.scale').values[3 * i]);
  });
});

test('each of the 30 transitions keeps the bore threaded and ends at the exported pose', () => {
  for (const [from, start] of poses.entries()) for (const [to, end] of poses.entries()) {
    if (from === to) continue;
    const motion = new BlockMotion(poses);
    motion.update(0, from, false, true);
    const half = start.single === end.single ? 0.625 : transferSeconds / 2;
    assert.ok(motion.update(half, to, false, false));
    if (start.single === end.single) {
      assert.ok(Math.abs(start.rotation.angleTo(motion.rotation) - start.rotation.angleTo(end.rotation) / 2) < 1e-6);
    }
    const axis = new Vector3(0, 0, 1).applyQuaternion(motion.rotation);
    assert.ok(axis.distanceTo(motion.rig.normal) < 1e-6);
    assert.equal(motion.update(half, to, false, false), false);
    assert.ok(motion.rotation.angleTo(end.rotation) < 1e-6);
    assert.ok(motion.pivot.distanceTo(end.pivot) < 1e-6);
    assert.equal(motion.single, end.single);
  }
});

test('ending a demonstration or interrupting a turn returns to the requested grip', () => {
  const motion = new BlockMotion(poses);
  motion.update(transferSeconds + 1.3, 5, true, false);
  motion.update(0.6, 5, true, false);
  const interrupted = motion.rotation.clone();
  assert.ok(interrupted.angleTo(poses[5].rotation) > 0.1);
  motion.update(0, 5, false, false);
  assert.ok(interrupted.angleTo(motion.rotation) < 1e-6);
  assert.equal(motion.update(1.3, 5, false, false), false);
  assert.equal(motion.update(0, 2, false, true), false);
  assert.ok(motion.rotation.angleTo(poses[2].rotation) < 1e-6);
});

test('the free eye crosses an open gate before the block tips, then retraces its path', () => {
  const forward = new BlockMotion(poses);
  const reverse = new BlockMotion(poses);
  reverse.update(0, 4, false, true);
  let previous = cordPath(rigPose(0));
  for (let frame = 0; frame <= 204; frame++) {
    const time = frame * transferSeconds / 204;
    forward.update(frame ? transferSeconds / 204 : 0, 4, false, false);
    reverse.update(0, 4, false, true);
    reverse.update(transferSeconds - time, 0, false, false);
    const rig = forward.rig;
    if (rig.bight.x > 12 && rig.bight.x < 25) {
      assert.equal(rig.gate, 1);
      assert.ok(rig.bight.y < 412 && rig.bight.y > 375);
      assert.equal(rig.turn, 0);
    }
    if (rig.turn > 0) assert.ok(rig.free.x > 40);
    assert.ok(rig.fixed.x < 0);
    const path = cordPath(rig);
    const back = cordPath(reverse.rig);
    path.forEach((v, i) => {
      assert.ok(v.distanceTo(previous[i]) < 6);
      assert.ok(v.distanceTo(back[i]) < 1e-6);
    });
    previous = path;
  }
});

test('reversing mid-release keeps the gate, knots and wood continuous', () => {
  const motion = new BlockMotion(poses);
  motion.update(transferSeconds * 0.34, 5, false, false);
  const before = cordPath(motion.rig);
  const rotation = motion.rotation.clone();
  motion.update(0, 0, false, false);
  assert.deepEqual(cordPath(motion.rig), before);
  assert.ok(motion.rotation.angleTo(rotation) < 1e-6);
  assert.equal(motion.rig.gate, 1);
  motion.update(transferSeconds, 0, false, false);
  assert.equal(motion.rig.gate, 0);
  assert.equal(motion.single, 0);
});
