import { MathUtils, Quaternion, Vector3 } from 'three';

// The bore is 1 mm above the centre of the wooden block. The GLB keys are
// independent configurations, so sampling intermediate times would show unrelated grips.
const bore = new Vector3(0, 0.586, 0);

export function blockPoses(clip) {
  const values = property => clip.tracks.find(track => track.name === 'GripBlock.' + property).values;
  const rotations = values('quaternion');
  const translations = values('position');
  return Array.from({ length: 6 }, (_, index) => {
    const rotation = new Quaternion().fromArray(rotations, index * 4).normalize();
    const pivot = bore.clone().applyQuaternion(rotation).add(new Vector3().fromArray(translations, index * 3));
    return { rotation, pivot, single: index >= 4 ? 1 : 0 };
  });
}

export class BlockMotion {
  constructor(poses) {
    this.poses = poses;
    this.rotation = poses[0].rotation.clone();
    this.pivot = poses[0].pivot.clone();
    this.single = 0;
    this.target = this.destination = 0;
    this.previous = 1;
    this.elapsed = 0;
    this.moving = false;
  }

  update(delta, target, repeat, immediate) {
    if (immediate) repeat = false;
    if (target !== this.target) {
      this.previous = this.target;
      this.target = target;
      this.start(target);
    } else if (!repeat && this.destination !== target) {
      this.start(target);
    }
    this.elapsed += delta;
    const goal = this.poses[this.destination];
    const t = immediate ? 1 : MathUtils.smoothstep(this.elapsed, 0, 1.25);
    if (this.moving) {
      this.rotation.slerpQuaternions(this.from.rotation, goal.rotation, t);
      this.pivot.lerpVectors(this.from.pivot, goal.pivot, t);
      this.single = MathUtils.lerp(this.from.single, goal.single, t);
      this.moving = t < 1;
    }
    if (repeat && !immediate && this.elapsed >= 2.45) {
      this.start(this.destination === target ? this.previous : target);
    }
    return this.moving || this.destination !== target;
  }

  start(destination) {
    this.from = { rotation: this.rotation.clone(), pivot: this.pivot.clone(), single: this.single };
    this.destination = destination;
    this.elapsed = 0;
    this.moving = true;
  }
}

export function prepareBlock(gltf) {
  const wood = gltf.scene.getObjectByName('GripBlock');
  const motion = new BlockMotion(blockPoses(gltf.animations[0]));
  const loops = ['Doppelschlaufe', 'Einzelschlaufe'].map(name => {
    const group = gltf.scene.getObjectByName(name);
    const materials = new Map();
    group.traverse(part => {
      part.scale.setScalar(1);
      if (!part.isMesh) return;
      if (!materials.has(part.material)) materials.set(part.material, part.material.clone());
      part.material = materials.get(part.material);
    });
    return opacity => {
      group.visible = opacity > 0;
      for (const material of materials.values()) {
        material.transparent = opacity < 1;
        material.opacity = opacity;
        material.depthWrite = opacity === 1;
      }
    };
  });
  return {
    wood,
    update(delta, pose, reduce) {
      const rolling = motion.update(delta, pose.blockPose, pose.loopAdjustment && !reduce && !pose.hanging,
        reduce || pose.hanging);
      wood.quaternion.copy(motion.rotation);
      wood.position.copy(bore).applyQuaternion(motion.rotation).negate().add(motion.pivot);
      // Release one rig before the other takes the load.
      loops[0](1 - MathUtils.smoothstep(motion.single, 0, 0.5));
      loops[1](MathUtils.smoothstep(motion.single, 0.5, 1));
      return rolling;
    },
  };
}
