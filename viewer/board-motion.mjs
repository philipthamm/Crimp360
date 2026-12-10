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
