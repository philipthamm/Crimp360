import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { Vector3 } from 'three';
import { BlockMotion, blockPoses } from './block-motion.mjs';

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

test('each of the 30 transitions takes a direct arc and ends at the exported pose', () => {
  for (const [from, start] of poses.entries()) for (const [to, end] of poses.entries()) {
    if (from === to) continue;
    const motion = new BlockMotion(poses);
    motion.update(0, from, false, true);
    assert.ok(motion.update(0.625, to, false, false));
    assert.ok(Math.abs(start.rotation.angleTo(motion.rotation) - start.rotation.angleTo(end.rotation) / 2) < 1e-6);
    assert.equal(motion.update(0.625, to, false, false), false);
    assert.ok(motion.rotation.angleTo(end.rotation) < 1e-6);
    assert.ok(motion.pivot.distanceTo(end.pivot) < 1e-6);
    assert.equal(motion.single, end.single);
  }
});

test('ending a demonstration or interrupting a turn returns to the requested grip', () => {
  const motion = new BlockMotion(poses);
  motion.update(2.5, 5, true, false);
  motion.update(0.6, 5, true, false);
  const interrupted = motion.rotation.clone();
  assert.ok(interrupted.angleTo(poses[5].rotation) > 0.1);
  motion.update(0, 5, false, false);
  assert.ok(interrupted.angleTo(motion.rotation) < 1e-6);
  assert.equal(motion.update(1.3, 5, false, false), false);
  assert.equal(motion.update(0, 2, false, true), false);
  assert.ok(motion.rotation.angleTo(poses[2].rotation) < 1e-6);
});
