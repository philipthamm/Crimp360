import { MathUtils, Quaternion, Vector3 } from 'three';
import { prepareRig, rigPose } from './block-rig.mjs';

const horizontal = new Vector3(1, 0, 0);
export const transferSeconds = 3.4;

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
    this.rig = rigPose(0);
    this.spin = this.rotation.clone();
    this.target = this.destination = 0;
    this.previous = 1;
    this.elapsed = 0;
    this.duration = 1.25;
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
    if (this.moving) {
      const t = immediate ? 1 : Math.min(1, this.elapsed / this.duration);
      this.single = MathUtils.lerp(this.from.phase, goal.single, t);
      this.rig = rigPose(this.single);
      this.pivot.copy(this.rig.pivot).multiplyScalar(0.001);
      // Spin about the bore independently of its tilt, even on a mid-turn reversal.
      const tiltRange = goal.single - this.from.turn;
      const progress = tiltRange === 0 ? MathUtils.smoothstep(t, 0, 1)
        : (this.rig.turn - this.from.turn) / tiltRange;
      this.spin.slerpQuaternions(this.from.spin, this.endSpin, progress);
      this.rotation.setFromAxisAngle(horizontal, -this.rig.angle).multiply(this.spin);
      this.moving = t < 1;
    }
    if (repeat && !immediate && this.elapsed >= this.duration + 1.2) {
      this.start(this.destination === target ? this.previous : target);
    }
    return this.moving || this.destination !== target;
  }

  start(destination) {
    const goal = this.poses[destination];
    this.from = { spin: this.spin.clone(), phase: this.single, turn: this.rig.turn };
    this.endSpin = new Quaternion().setFromAxisAngle(horizontal, goal.single * Math.PI / 2)
      .multiply(goal.rotation);
    this.duration = Math.max(1.25, transferSeconds * Math.abs(goal.single - this.single));
    this.destination = destination;
    this.elapsed = 0;
    this.moving = true;
  }
}

export function prepareBlock(gltf) {
  const wood = gltf.scene.getObjectByName('GripBlock');
  const motion = new BlockMotion(blockPoses(gltf.animations[0]));
  const updateRig = prepareRig(gltf.scene);
  return {
    wood,
    get phase() { return motion.single; },
    get tilt() { return motion.rig.turn; },
    update(delta, pose, reduce) {
      const rolling = motion.update(delta, pose.blockPose, pose.loopAdjustment && !pose.hanging, reduce);
      wood.quaternion.copy(motion.rotation);
      wood.position.copy(bore).applyQuaternion(motion.rotation).negate().add(motion.pivot);
      updateRig(motion.rig, motion.single);
      return rolling;
    },
  };
}
