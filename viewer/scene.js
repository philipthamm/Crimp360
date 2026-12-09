import {
  AnimationMixer, CapsuleGeometry, Color, DirectionalLight, Group, HemisphereLight,
  LoopOnce, MathUtils, Mesh, MeshStandardMaterial, PerspectiveCamera, Scene, SphereGeometry, Vector3, WebGLRenderer,
} from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';

const background = 0xf7f6f2;
const up = new Vector3(0, 1, 0);
const stage = new Scene();
stage.background = new Color(background);
const model = new Group();
stage.add(model);

const status = document.getElementById('status');
let renderer;
try {
  renderer = new WebGLRenderer({ antialias: true, powerPreference: 'high-performance' });
} catch (_) {
  status.textContent = '3D rendering is unavailable on this device.';
}

function light(color, intensity, x, y, z) {
  const item = new DirectionalLight(color, intensity);
  item.position.set(x, y, z);
  stage.add(item);
}

stage.add(new HemisphereLight(0xfff8ec, 0xc3b5a2, 2.3));
light(0xfff3dc, 2.6, -1.2, 1.5, 2);
light(0xe4eeff, 1.15, 1, 0.1, 0.5);

const fingerMaterial = new MeshStandardMaterial({ color: 0xbe9479, roughness: 0.76 });
const joints = new SphereGeometry(1, 14, 10);
const bones = new CapsuleGeometry(1, 1, 5, 12);
const hands = new Group();
hands.visible = false;
model.add(hands);

function joint(parent, x, y, z, width, height, depth) {
  const mesh = new Mesh(joints, fingerMaterial);
  mesh.position.set(x, y, z);
  mesh.scale.set(width, height, depth);
  parent.add(mesh);
}

function finger(parent, points, radius) {
  points.forEach(([x, y, z], index) => {
    const thickness = index === 0 ? radius * 0.86 : radius;
    joint(parent, x, y, z, thickness, thickness, thickness);
    if (index === points.length - 1) return;
    const a = new Vector3(x, y, z);
    const b = new Vector3(...points[index + 1]);
    const axis = b.clone().sub(a);
    const segment = new Mesh(bones, fingerMaterial);
    segment.position.copy(a).lerp(b, 0.5);
    segment.quaternion.setFromUnitVectors(up, axis.clone().normalize());
    segment.scale.set(thickness, (axis.length() + thickness) / 3, thickness);
    parent.add(segment);
  });
}

function hand(side, grip, y, fingers, technique) {
  const group = new Group();
  group.position.set(side * grip.x, y, 0);
  group.scale.x = side;
  const active = fingers.slice(0, 4);
  const count = active.filter(Boolean).length;
  const offsets = [-0.018, -0.006, 0.006, 0.018];
  const center = offsets.reduce((sum, offset, index) => sum + (active[index] ? offset / count : 0), 0);
  const crimp = technique !== 'OPEN';
  // The center pocket is shared, so the wrists angle outward below the contact points.
  const spread = grip.x < 0.04 ? 0.034 : 0;
  const palm = spread - center;
  joint(group, palm, -0.046, 0.056, 0.027, 0.031, 0.009);
  joint(group, palm + spread * 0.20, -0.078, 0.057, 0.016, 0.025, 0.0085);

  offsets.forEach((offset, index) => {
    const x = offset - center;
    const splay = (index - 1.5) * 0.0012;
    const radius = index === 3 ? 0.0040 : 0.0049;
    const floor = 0.03 - grip.depth;
    const tip = floor + radius * 0.86 + 0.00045;
    const base = [x + spread, -0.028 - Math.abs(index - 1) * 0.003, 0.056];
    if (active[index]) {
      finger(group, [
        [x + splay, grip.inset ? -0.001 : -0.003, tip],
        [x + splay, 0.0007, 0.036],
        [x + spread * 0.55, crimp ? 0.009 + (technique === 'FULL' ? 0.005 : 0) : -0.014, crimp ? 0.049 : 0.045],
        base,
      ], radius);
    } else {
      finger(group, [
        [x * 1.12 + spread, -0.031, 0.078],
        [x * 1.13 + spread, -0.020, 0.069],
        [x * 1.10 + spread, -0.018, 0.056],
        base,
      ], index === 3 ? 0.0040 : 0.0048);
    }
  });

  const thumbX = offsets[0] - center + spread;
  const thumbReach = spread ? 0.010 : 0.020;
  finger(group, fingers[4] ? [
    [thumbX + 0.006, 0.010, 0.046],
    [thumbX - 0.006, 0.000, 0.061],
    [thumbX - 0.016, -0.015, 0.064],
    [thumbX - 0.009, -0.047, 0.058],
  ] : [
    [thumbX - thumbReach, -0.029, 0.077],
    [thumbX - thumbReach * 0.92, -0.043, 0.073],
    [thumbX - 0.009, -0.054, 0.061],
  ], 0.006);
  return group;
}

let requested = { deep: false };
window.setBoardPose = pose => { requested = pose; };

if (renderer) {
  renderer.setClearColor(background);
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.65));
  document.body.appendChild(renderer.domElement);
  const camera = new PerspectiveCamera(35, 1, 0.004, 6);
  camera.position.set(0.085, 0.24, 0.75);
  const controls = new OrbitControls(camera, renderer.domElement);
  controls.target.set(0, 0.11, 0);
  controls.enableDamping = true;
  controls.enablePan = false;
  controls.minDistance = 0.20;
  controls.maxDistance = 2.4;
  controls.update();

  let cameraGoal;
  let board;
  let action;
  let mixer;
  let animationTime;
  let lastPose;
  let handKey;
  let gripMove;
  let interaction = false;
  let resumeMotionAt = 0;
  let sway = 0;
  let lastFrame = 0;
  let time = performance.now();
  let dirty = true;
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');

  controls.addEventListener('start', () => {
    cameraGoal = undefined;
    interaction = true;
  });
  controls.addEventListener('end', () => {
    interaction = false;
    resumeMotionAt = performance.now() + 4500;
  });
  controls.addEventListener('change', () => { dirty = true; });

  function resize() {
    const { innerWidth: width, innerHeight: height } = window;
    if (!width || !height) return;
    camera.aspect = width / height;
    camera.updateProjectionMatrix();
    renderer.setSize(width, height, false);
    dirty = true;
    if (lastPose) frame(lastPose, gripMove?.fromX);
  }
  window.addEventListener('resize', resize);
  resize();

  function frame(pose, previousX = 0) {
    const targetY = pose.grip ? (pose.deep ? 0.035 : 0.105) : (pose.deep ? 0.065 : 0.125);
    const width = pose.grip ? Math.max(0.24, Math.max(pose.grip.x, previousX) * 2 + 0.19) : 0.50;
    const depth = Math.max(0.42, width / (2 * Math.tan(Math.PI * 35 / 360) * Math.min(camera.aspect, 1.18)));
    cameraGoal = {
      position: new Vector3(pose.grip ? 0 : 0.052, targetY + (pose.grip ? 0.018 : 0.068), depth),
      target: new Vector3(0, targetY, 0.005),
    };
  }

  new GLTFLoader().load('captain-fingerwood-180.glb', gltf => {
    board = gltf.scene.getObjectByName('Hangboard-180');
    if (!board || !gltf.animations.length) {
      status.textContent = 'The bundled hangboard could not be loaded.';
      return;
    }
    model.add(gltf.scene);
    mixer = new AnimationMixer(gltf.scene);
    action = mixer.clipAction(gltf.animations[0]);
    action.setLoop(LoopOnce, 1);
    action.play();
    action.paused = true;
    status.hidden = true;
    dirty = true;
  }, undefined, () => { status.textContent = 'The bundled hangboard could not be loaded.'; });

  function placeHands(pose) {
    const y = board.position.y + (pose.grip.inset ? (pose.deep ? 0.010 : 0.007) : (pose.deep ? 0.006 : 0.003));
    hands.clear();
    hands.add(hand(-1, pose.grip, y, pose.fingers, pose.technique));
    hands.add(hand(1, pose.grip, y, pose.fingers, pose.technique));
    hands.visible = true;
  }

  function updateHands(pose, rolling, delta) {
    if (rolling || !pose.grip) {
      if (hands.visible) dirty = true;
      hands.visible = false;
      handKey = undefined;
      gripMove = undefined;
      return;
    }
    const { x, depth, inset } = pose.grip;
    const key = [pose.deep, x, depth, inset, pose.technique, ...pose.fingers].join(',');
    if (key !== handKey) {
      handKey = key;
      if (reducedMotion.matches) {
        placeHands(pose);
        hands.position.z = 0;
        gripMove = undefined;
        dirty = true;
        return;
      }
      const retreat = hands.visible;
      gripMove = {
        time: retreat ? 0 : 0.22, placed: !retreat,
        fromX: retreat ? hands.children[1].position.x : x,
        fromDepth: retreat ? hands.position.z : 0,
      };
      if (!retreat) placeHands(pose);
    }
    if (!gripMove) return;

    // Let go before sliding across the board so fingers never pass through the wood.
    gripMove.time += Math.min(delta, 0.10);
    const clearance = 0.078;
    if (gripMove.time < 0.22) {
      hands.position.z = MathUtils.lerp(gripMove.fromDepth, clearance, MathUtils.smoothstep(gripMove.time, 0, 0.22));
    } else {
      if (!gripMove.placed) {
        placeHands(pose);
        gripMove.placed = true;
      }
      const slide = MathUtils.smoothstep(gripMove.time, 0.22, 0.51);
      const horizontal = MathUtils.lerp(gripMove.fromX, x, slide);
      hands.children[0].position.x = -horizontal;
      hands.children[1].position.x = horizontal;
      hands.position.z = clearance * (1 - MathUtils.smoothstep(gripMove.time, 0.51, 0.78));
      if (gripMove.time >= 0.78) {
        if (gripMove.fromX !== x && !interaction && performance.now() >= resumeMotionAt) frame(pose);
        gripMove = undefined;
      }
    }
    dirty = true;
  }

  function moveModel(pose, now, delta) {
    if (interaction || now < resumeMotionAt) return false;
    const rotation = model.rotation;
    const previousX = rotation.x;
    const previousY = rotation.y;
    const animate = !reducedMotion.matches;
    if (animate && pose.grip) sway += delta;
    const yaw = animate && pose.grip ? Math.sin(sway * 0.57) * 0.15 : 0;
    const tilt = animate && pose.grip ? Math.sin(sway * 0.57 + 0.8) * 0.035 : 0;
    const smoothing = 1 - Math.exp(-delta * 5);
    rotation.x = MathUtils.lerp(rotation.x, tilt, smoothing);
    const angle = animate && pose.autoRotate ? delta * 0.13 : (yaw - rotation.y) * smoothing;
    rotation.y = MathUtils.euclideanModulo(rotation.y + angle + Math.PI, 2 * Math.PI) - Math.PI;
    return Math.abs(rotation.x - previousX) + Math.abs(rotation.y - previousY) > 0.00001;
  }

  function render(now) {
    const delta = Math.max(0, (now - time) / 1000);
    time = now;
    let ambient = false;
    if (board) {
      const pose = requested;
      const duration = action.getClip().duration;
      const target = pose.deep ? duration : 0;
      if (pose !== lastPose) {
        if (lastPose?.autoRotate && !pose.autoRotate) resumeMotionAt = 0;
        const samePositionDemo = pose.grip && pose.demonstration > (lastPose?.demonstration ?? 0) &&
          (animationTime === undefined || animationTime === target);
        if (samePositionDemo && !reducedMotion.matches) animationTime = duration - target;
        if (animationTime === undefined) animationTime = target;
        const keepPreviousGripInFrame = animationTime === target && hands.visible && !reducedMotion.matches;
        frame(pose, keepPreviousGripInFrame ? hands.children[1].position.x : 0);
        lastPose = pose;
        action.time = animationTime;
        mixer.update(0);
        dirty = true;
      }
      const change = target - animationTime;
      if (change) {
        animationTime = Math.abs(change) <= delta ? target : animationTime + Math.sign(change) * delta;
        action.time = animationTime;
        mixer.update(0);
        dirty = true;
      }
      updateHands(pose, animationTime !== target, delta);
      ambient = moveModel(pose, now, delta);
    }
    if (cameraGoal) {
      dirty = true;
      const fraction = 1 - Math.exp(-delta * 5);
      camera.position.lerp(cameraGoal.position, fraction);
      controls.target.lerp(cameraGoal.target, fraction);
      if (camera.position.distanceToSquared(cameraGoal.position) < 0.000001) cameraGoal = undefined;
    }
    if (controls.update() || dirty || (ambient && now - lastFrame >= 32)) {
      renderer.render(stage, camera);
      lastFrame = now;
    }
    dirty = false;
  }

  renderer.setAnimationLoop(render);
  window.setBoardViewerActive = active => {
    if (active) {
      time = performance.now();
      dirty = true;
    }
    renderer.setAnimationLoop(active ? render : null);
  };
}
