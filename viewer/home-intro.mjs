import { MathUtils } from 'three';

export const introZoomSeconds = 0.9;
export const introSeconds = 2.9;
export const homeOverviewYawRate = 0.13;

const startYaw = MathUtils.degToRad(15);
const easedTurn = 2 * Math.PI - homeOverviewYawRate * introSeconds;

export function homeIntroPose(elapsed) {
  const time = MathUtils.clamp(elapsed, 0, introSeconds);
  const turn = MathUtils.smoothstep(time, 0, introSeconds);
  return {
    pullback: 1 - MathUtils.smoothstep(time, 0, introZoomSeconds),
    yaw: startYaw + homeOverviewYawRate * time + easedTurn * turn,
    finished: time === introSeconds,
  };
}
