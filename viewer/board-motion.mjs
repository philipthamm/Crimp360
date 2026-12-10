import { MathUtils } from 'three';

export const adjustmentPause = 0.65;

export function adjustmentLift(elapsed, duration, unwinding) {
  const { smoothstep } = MathUtils;
  if (unwinding) {
    return 0.044 * smoothstep(elapsed, 0, 0.42) *
      (1 - smoothstep(elapsed, 0.42, duration - 0.25));
  }
  const crest = duration - 0.47;
  return 0.038 * smoothstep(elapsed, 0.42, crest) *
    (1 - smoothstep(elapsed, crest, duration + 0.48));
}

export class BoardAdjustment {
  constructor(duration) {
    this.duration = duration;
    this.time = 0;
    this.velocity = 0;
    this.lift = 0;
    this.target = 0;
    this.repeat = false;
    this.elapsed = 0;
  }

  start(target) {
    this.elapsed = 0;
    if (target === this.time) {
      this.leg = undefined;
      this.velocity = 0;
      return;
    }
    const distance = target - this.time;
    const seconds = Math.max(0.30, Math.abs(distance));
    const slope = MathUtils.clamp(this.velocity * seconds,
      -3 * this.time, 3 * (this.duration - this.time));
    this.leg = { from: this.time, target, distance, seconds, slope };
  }

  update(delta, deep, repeat, reduce) {
    const target = deep ? this.duration : 0;
    if (reduce) {
      this.time = target;
      this.target = target;
      this.repeat = false;
      this.lift = 0;
      this.start(target);
      return;
    }
    if (this.target !== target || this.repeat !== repeat) {
      if ((!repeat || this.target !== target) && this.leg?.target !== target) {
        this.start(target);
      }
      if (repeat && !this.leg) {
        this.start(this.time === target ? this.duration - target : target);
      }
      this.target = target;
      this.repeat = repeat;
    }
    if (!this.leg) {
      this.lift = 0;
      return;
    }
    const { from, target: end, distance, seconds, slope } = this.leg;
    this.elapsed += delta;
    const t = Math.min(1, this.elapsed / seconds);
    const tail = 1 - t;
    // Keep the current clip position and velocity when a phase interrupts a turn.
    this.time = t === 1 ? end : from + distance * t * t * (3 - 2 * t) + slope * t * tail * tail;
    this.velocity = (6 * distance * t * tail + slope * tail * (1 - 3 * t)) / seconds;
    const settling = end === this.target || !repeat;
    const linger = settling ? adjustmentPause : 0;
    this.lift = adjustmentLift(t * this.duration + Math.max(0, this.elapsed - seconds),
      this.duration, distance > 0);
    if (t === 1 && this.elapsed >= seconds + linger) {
      this.time = end;
      this.start(repeat ? this.duration - end : end);
    }
  }
}
