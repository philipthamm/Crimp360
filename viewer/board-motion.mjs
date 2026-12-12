import { MathUtils } from 'three';

export const adjustmentPause = 0.65;
const raisedHeight = 0.05;
const liftSeconds = 0.42;
const lowerSeconds = 0.48;

export class BoardAdjustment {
  constructor(duration) {
    this.duration = duration;
    this.time = 0;
    this.velocity = 0;
    this.lift = raisedHeight;
    this.target = 0;
    this.repeat = false;
    this.elapsed = 0;
  }

  start(target) {
    this.elapsed = 0;
    const height = target === 0 ? raisedHeight : 0;
    if (target === this.time && this.lift === height) {
      this.leg = undefined;
      this.velocity = 0;
      return;
    }
    const distance = target - this.time;
    const seconds = distance === 0 ? 0 : Math.max(0.30, Math.abs(distance));
    const slope = MathUtils.clamp(this.velocity * seconds,
      -3 * this.time, 3 * (this.duration - this.time));
    const startLift = this.lift;
    const liftTime = target === 0 && startLift < raisedHeight ? liftSeconds : 0;
    this.leg = { from: this.time, target, distance, seconds, slope, startLift, liftTime };
  }

  update(delta, deep, repeat, reduce, holdAtTarget = false) {
    const target = deep ? this.duration : 0;
    if (reduce) {
      this.time = target;
      this.target = target;
      this.repeat = false;
      this.lift = deep ? 0 : raisedHeight;
      this.start(target);
      return;
    }
    if (this.target !== target || this.repeat !== repeat) {
      if ((!repeat || this.target !== target) && this.leg?.target !== target) {
        this.start(target);
      }
      this.target = target;
      this.repeat = repeat;
    }
    if (repeat && !this.leg && (!holdAtTarget || this.time !== target)) {
      this.start(this.time === target ? this.duration - target : target);
    }
    if (!this.leg) return;
    const { from, target: end, distance, seconds, slope, startLift, liftTime } = this.leg;
    this.elapsed += delta;
    if (this.elapsed < liftTime) {
      this.lift = MathUtils.lerp(startLift, raisedHeight, MathUtils.smoothstep(this.elapsed, 0, liftTime));
      return;
    }

    // The animation clip changes cord length while the whole-assembly offset is fixed.
    const rollTime = this.elapsed - liftTime;
    const t = seconds === 0 ? 1 : Math.min(1, rollTime / seconds);
    const tail = 1 - t;
    // Keep the current clip position and velocity when a phase interrupts a turn.
    this.time = t === 1 ? end : from + distance * t * t * (3 - 2 * t) + slope * t * tail * tail;
    this.velocity = seconds === 0 ? 0 : (6 * distance * t * tail + slope * tail * (1 - 3 * t)) / seconds;
    const afterRoll = Math.max(0, rollTime - seconds);
    this.lift = end === 0 ? raisedHeight : startLift * (1 - MathUtils.smoothstep(afterRoll, 0, lowerSeconds));
    const linger = end === this.target || !repeat ? adjustmentPause : end === this.duration ? lowerSeconds : 0;
    if (t === 1 && afterRoll + 1e-9 >= linger) {
      const continueLoop = repeat && (!holdAtTarget || end !== target);
      this.start(continueLoop ? this.duration - end : end);
    }
  }
}
