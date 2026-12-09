import {
  AnimationMixer, CapsuleGeometry, Color, DirectionalLight, Group, HemisphereLight,
  LoopOnce, Mesh, MeshStandardMaterial, PerspectiveCamera, Scene, SphereGeometry, Vector3, WebGLRenderer,
} from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';

const background = 0xf7f6f2;
const up = new Vector3(0, 1, 0);
const stage = new Scene();
stage.background = new Color(background);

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
stage.add(hands);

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
  let animationTime = 0;
  let initialized = false;
  let lastPose;
  let lastHands;
  let time = performance.now();
  let dirty = true;

  controls.addEventListener('start', () => { cameraGoal = undefined; });
  controls.addEventListener('change', () => { dirty = true; });

  function resize() {
    const { innerWidth: width, innerHeight: height } = window;
    if (!width || !height) return;
    camera.aspect = width / height;
    camera.updateProjectionMatrix();
    renderer.setSize(width, height, false);
    dirty = true;
    if (lastPose) frame(lastPose);
  }
  window.addEventListener('resize', resize);
  resize();

  function frame(pose) {
    const targetY = pose.grip ? (pose.deep ? 0.035 : 0.105) : (pose.deep ? 0.065 : 0.125);
    const width = pose.grip ? Math.max(0.24, pose.grip.x * 2 + 0.17) : 0.50;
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
    stage.add(gltf.scene);
    mixer = new AnimationMixer(gltf.scene);
    action = mixer.clipAction(gltf.animations[0]);
    action.setLoop(LoopOnce, 1);
    action.play();
    action.paused = true;
    status.hidden = true;
    dirty = true;
  }, undefined, () => { status.textContent = 'The bundled hangboard could not be loaded.'; });

  function render(now) {
    const delta = Math.max(0, (now - time) / 1000);
    time = now;
    if (board) {
      const pose = requested;
      if (pose !== lastPose) {
        frame(pose);
        lastPose = pose;
        dirty = true;
      }
      const target = pose.deep ? action.getClip().duration : 0;
      if (!initialized) {
        animationTime = target;
        initialized = true;
      }
      const change = target - animationTime;
      animationTime += Math.sign(change) * Math.min(Math.abs(change), delta);
      if (change || dirty) {
        action.time = animationTime;
        mixer.update(0);
        dirty = true;
      }
      hands.visible = Boolean(pose.grip) && animationTime === target;
      if (hands.visible && lastHands !== pose) {
        hands.clear();
        const y = board.position.y + (pose.grip.inset ? (pose.deep ? 0.010 : 0.007) : (pose.deep ? 0.006 : 0.003));
        hands.add(hand(-1, pose.grip, y, pose.fingers, pose.technique));
        hands.add(hand(1, pose.grip, y, pose.fingers, pose.technique));
        lastHands = pose;
      }
    }
    if (cameraGoal) {
      dirty = true;
      const fraction = 1 - Math.exp(-delta * 5);
      camera.position.lerp(cameraGoal.position, fraction);
      controls.target.lerp(cameraGoal.target, fraction);
      if (camera.position.distanceToSquared(cameraGoal.position) < 0.000001) cameraGoal = undefined;
    }
    if (controls.update() || dirty) renderer.render(stage, camera);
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
