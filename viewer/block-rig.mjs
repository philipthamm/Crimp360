import {
  CatmullRomCurve3, Group, MathUtils, Mesh, TubeGeometry, Vector3,
} from 'three';

const point = (x, y, z) => new Vector3(x, y, z);
const up = point(0, 1, 0);
const { smoothstep } = MathUtils;

// Dimensions in millimetres. Run the same mechanism backwards for clipping in.
export function rigPose(phase) {
  const lower = smoothstep(phase, 0, 0.26);
  const exit = smoothstep(phase, 0.26, 0.44);
  const lift = smoothstep(phase, 0.44, 0.82);
  const turn = smoothstep(phase, 0.55, 0.95);
  const slide = smoothstep(phase, 0.69, 1);
  const gate = smoothstep(phase, 0.04, 0.22) - smoothstep(phase, 0.44, 0.58);
  const angle = turn * Math.PI / 2;
  const normal = point(0, Math.sin(angle), Math.cos(angle));
  const tangent = point(0, Math.cos(angle), -Math.sin(angle));
  const pivot = point(0, 586 - 38 * lower + 38 * lift + 20 * slide, 0);
  const atBore = (side, distance, drop) => pivot.clone()
    .addScaledVector(normal, side * distance).addScaledVector(tangent, -drop);

  // As the face tips up, feed the slack through the 35 mm bore. The top
  // stopper catches the rising block with its centre 7 mm above the face.
  const feed = 12 * (turn - slide);
  const stops = [-1, 1].map(side => atBore(side, 26 - side * 1.5 * slide + (side > 0 ? feed : 0), 17 * (1 - turn)));
  const through = [-1, 1].map(side => atBore(side, 17.5, 0));
  const fixed = point(-5 + 2 * lift, 461, -6);
  const guide = smoothstep(phase, 0.10, 0.26);
  const free = point(5 + 23 * guide + 12 * exit, 461 - 36 * guide + 5 * exit, 6 + 10 * (guide - exit));
  // Pull the knot over the nose first. The bight stays inside until the gate is open.
  const bight = point(2 + 8 * smoothstep(phase, 0.18, 0.26) + 30 * exit, 436 - 31 * guide, 0);
  // Guide the released strand around the front of the block, then let its
  // end drop over the outer edge, clear of either pinch orientation.
  const fall = smoothstep(phase, 0.80, 1);
  const reach = 40 + 48 * lift;
  const side = stops[1].clone().add(point(reach, 0, 0))
    .addScaledVector(tangent, -Math.sqrt(108 ** 2 - reach ** 2) + 52 * fall)
    .addScaledVector(normal, 9 - 44 * fall);
  free.lerp(side, smoothstep(phase, 0.44, 0.69));
  bight.lerp(free.clone().add(point(0, -24, -6)), smoothstep(phase, 0.40, 0.44));
  return { pivot, angle, gate, bight, stops, through, fixed, free, normal, tangent, turn, fall };
}

// Bow an unloaded span under gravity. Solve the sag for the cord's rest
// length, keeping the bend on the outside of the wooden face.
function span(start, end, outward, restLength, pose, side) {
  const axis = end.clone().sub(start);
  const length = axis.length();
  axis.normalize();
  const bend = outward.clone().addScaledVector(up, -0.5);
  bend.addScaledVector(axis, -axis.dot(bend)).normalize();
  const points = Array.from({ length: 13 }, (_, i) => start.clone().lerp(end, i / 12));
  const segment = restLength / 12;
  const slack = Math.sqrt(Math.max(0, restLength ** 2 - length ** 2));
  points.forEach((p, i) => p.addScaledVector(bend, 0.44 * slack * Math.sin(Math.PI * i / 12)));

  // Relax equal-length links under gravity. Both knots are pinned. Starting
  // from the guided bend makes the solution independent of playback direction.
  const offset = new Vector3();
  const correction = new Vector3();
  for (let iteration = 0; iteration < 32; iteration++) {
    for (let i = 1; i < 12; i++) points[i].y -= 9810 * (1 / 120) ** 2 * (1 - iteration / 32);
    for (let j = 0; j < 12; j++) {
      const i = iteration % 2 ? 11 - j : j;
      correction.subVectors(points[i + 1], points[i]);
      const distance = correction.length();
      correction.multiplyScalar((distance - segment) / Math.max(distance, 1e-6));
      if (i > 0 && i < 11) correction.multiplyScalar(0.5);
      if (i > 0) points[i].add(correction);
      if (i < 11) points[i + 1].sub(correction);
    }
    for (let i = 1; i < 12; i++) {
      offset.subVectors(points[i], pose.pivot);
      const edge = Math.max(Math.abs(offset.x), Math.abs(offset.dot(pose.tangent)));
      const contact = 1 - smoothstep(edge, 72, 81);
      const clearance = side * offset.dot(pose.normal);
      if (clearance < 21) points[i].addScaledVector(pose.normal, side * contact * (21 - clearance));
    }
  }
  return points;
}

function eye(knot, side, fall, center) {
  const path = [knot.clone().lerp(center, 0.42).add(point(0, 0, side * 6))];
  for (let i = 0; i <= 12; i++) {
    const angle = Math.PI * i / 12;
    path.push(center.clone().add(point(0, -8 * Math.sin(angle), side * 8 * Math.cos(angle))));
  }
  path.push(knot.clone().lerp(center, 0.30).setZ(center.z - side * 10), knot.clone());
  // Turn the loose eye so that both legs can be seen as it settles.
  const yaw = fall * 1.2;
  return path.map(p => p.sub(knot).applyAxisAngle(up, yaw).add(knot));
}

export function cordPath(pose) {
  const { fixed, free, stops, through, normal, tangent, turn, fall } = pose;
  const elbows = through.map((p, i) => p.clone()
    .addScaledVector(normal, (i ? 1 : -1) * 6)
    .addScaledVector(tangent, -3 * (1 - turn)));
  return [
    fixed.clone().add(point(-10, 13, -10)), fixed, ...eye(fixed, -1, 0, point(fixed.x, 437, 0)),
    ...span(fixed, stops[0], point(0, 0, -1), 121, pose, -1).slice(1),
    elbows[0], through[0], pose.pivot, through[1], elbows[1],
    ...span(stops[1], free, normal, 116, pose, 1),
    ...eye(free, 1, fall, pose.bight).reverse().slice(1), free.clone().add(point(10, 15, 7)),
  ];
}

export function prepareRig(scene) {
  const original = scene.getObjectByName('Doppelschlaufe');
  const knots = original.children.filter(child => child.name.startsWith('Knoten'));
  const material = scene.getObjectByName('Reepschnur').material;
  scene.remove(original, scene.getObjectByName('Einzelschlaufe'));
  const rig = new Group();
  rig.scale.setScalar(0.001);
  scene.add(rig);
  for (const knot of knots) {
    knot.geometry.center();
    knot.scale.setScalar(1000);
    rig.add(knot);
  }
  const hinge = new Group();
  hinge.position.set(0.020, 0.375, 0);
  scene.add(hinge);
  for (const name of ['Schnapper', 'Verschluss']) hinge.attach(scene.getObjectByName(name));

  const curve = new CatmullRomCurve3(cordPath(rigPose(0)));
  curve.arcLengthDivisions = 640;
  const tube = new TubeGeometry(curve, 160, 2.5, 8);
  const cord = new Mesh(tube, material);
  cord.frustumCulled = false;
  rig.add(cord);
  const { position, normal, uv } = tube.attributes;
  for (let i = 0; i < uv.count; i++) uv.setX(i, uv.getX(i) * 24);
  let previous;
  return (pose, phase) => {
    if (previous === phase) return;
    previous = phase;
    hinge.rotation.z = pose.gate * 0.76;
    const anchors = [pose.fixed, pose.stops[0], pose.free, pose.stops[1]];
    knots.forEach((knot, i) => knot.position.copy(anchors[i]));

    curve.points = cordPath(pose);
    curve.updateArcLengths();
    const frames = curve.computeFrenetFrames(160, false);
    const center = new Vector3(), radial = new Vector3();
    for (let i = 0; i <= 160; i++) {
      curve.getPointAt(i / 160, center);
      for (let j = 0; j <= 8; j++) {
        const angle = Math.PI * j / 4;
        radial.copy(frames.normals[i]).multiplyScalar(-Math.cos(angle))
          .addScaledVector(frames.binormals[i], Math.sin(angle));
        const index = i * 9 + j;
        normal.setXYZ(index, radial.x, radial.y, radial.z);
        radial.multiplyScalar(2.5).add(center);
        position.setXYZ(index, radial.x, radial.y, radial.z);
      }
    }
    position.needsUpdate = normal.needsUpdate = true;
  };
}
