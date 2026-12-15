import { MathUtils } from 'three';

export const introZoomSeconds = 0.9;
export const introTurnSeconds = 2.0;

export function homeIntroPose(elapsed) {
  const turn = MathUtils.smoothstep(elapsed, introZoomSeconds, introZoomSeconds + introTurnSeconds);
  return {
    pullback: 1 - MathUtils.smoothstep(elapsed, 0, introZoomSeconds),
    yaw: turn * 2 * Math.PI,
    finished: turn === 1,
  };
}
