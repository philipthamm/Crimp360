import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { BufferAttribute, BufferGeometry, Mesh, Raycaster, Vector3 } from 'three';

test('both board faces have full-height finger-pocket insets', () => {
  const asset = new URL('../app/src/main/assets/board/captain-fingerwood-180.glb', import.meta.url);
  const glb = readFileSync(asset);
  const jsonEnd = 20 + glb.readUInt32LE(12);
  const { meshes, accessors, bufferViews } = JSON.parse(glb.toString('utf8', 20, jsonEnd));
  const wood = meshes[0].primitives[0];
  const geometry = new BufferGeometry();

  function attribute(index, itemSize, ArrayType) {
    const accessor = accessors[index];
    const offset = glb.byteOffset + jsonEnd + 8 + (bufferViews[accessor.bufferView].byteOffset ?? 0)
      + (accessor.byteOffset ?? 0);
    return new BufferAttribute(new ArrayType(glb.buffer, offset, accessor.count * itemSize), itemSize);
  }

  geometry.setAttribute('position', attribute(wood.attributes.POSITION, 3, Float32Array));
  geometry.setIndex(attribute(wood.indices, 1, Uint16Array));
  const deck = new Mesh(geometry);
  const ray = new Raycaster();
  for (const [face, center] of [[1, 0.003], [-1, -0.006]]) {
    for (const x of [-0.061, 0.061]) {
      for (const height of [-0.009, 0, 0.009]) {
        ray.set(new Vector3(x, center + height, face * 0.030), new Vector3(0, 0, -face));
        const [surface] = ray.intersectObject(deck);
        assert.ok(surface, `Missing inset surface on face ${face} at ${x}, ${height}`);
        assert.ok(surface.distance > 0.028 && surface.distance < 0.030,
          `Expected a full-depth inset and an intact floor on face ${face} at ${x}, ${height}`);
      }
    }
  }
});
