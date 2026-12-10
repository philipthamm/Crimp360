import {
  AnimationMixer, Color, DirectionalLight, Group, HemisphereLight,
  LoopOnce, MathUtils, PerspectiveCamera, Quaternion, Scene, Vector3, Vector4, WebGLRenderer,
} from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { adjustmentLift, adjustmentPause } from './board-motion.mjs';

const background = 0x101719;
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

const gripGold = new Color(0xe9b84a);
const gripRed = new Color(0xdb3442);
const suspensionPoint = new Vector3(0, 0.484, 0.006);
const cordMotion = {
  cordUp: { value: new Vector3(0, 1, 0) },
  cordSpan: { value: 0.28 },
  cordLift: { value: 0 },
  cordSlack: { value: 0 },
};
const highlight = {
  gripBounds: { value: new Vector4() },
  gripFace: { value: 1 },
  gripDepth: { value: 0.029 },
  gripGlow: { value: 0 },
  gripTint: { value: gripGold },
  gripPulse: { value: 1 },
};

function colorGripSurfaces(board) {
  board.traverse(part => {
    if (!part.isMesh || !part.material.name.startsWith('Yellow Poplar')) return;
    part.material.onBeforeCompile = shader => {
      Object.assign(shader.uniforms, highlight);
      shader.vertexShader = shader.vertexShader
        .replace('#include <common>', '#include <common>\nvarying vec3 vGripPosition;\nvarying float vGripNormalZ;')
        .replace('#include <begin_vertex>', '#include <begin_vertex>\nvGripPosition = position;\nvGripNormalZ = normal.z;');
      shader.fragmentShader = shader.fragmentShader
        .replace('#include <common>', `#include <common>
          varying vec3 vGripPosition;
          varying float vGripNormalZ;
          uniform vec4 gripBounds;
          uniform float gripFace, gripDepth, gripGlow, gripPulse;
          uniform vec3 gripTint;`)
        .replace('#include <color_fragment>', `#include <color_fragment>
          float x = abs(vGripPosition.x);
          float y = vGripPosition.y * gripFace;
          float z = vGripPosition.z * gripFace;
          float inside = step(gripBounds.x, x) * step(x, gripBounds.y)
                       * step(gripBounds.z, y) * step(y, gripBounds.w);
          float facing = step(-0.15, vGripNormalZ * gripFace) * step(-0.004, z);
          float recess = facing * (1.0 - smoothstep(gripDepth - 0.002, gripDepth, z));
          diffuseColor.rgb = mix(diffuseColor.rgb, gripTint, gripGlow * gripPulse * inside * recess);`);
    };
  });
}

function animateCords(board) {
  board.traverse(part => {
    if (!part.isMesh || !part.material.name.startsWith('Reepschnur')) return;
    part.material.onBeforeCompile = shader => {
      Object.assign(shader.uniforms, cordMotion);
      shader.vertexShader = shader.vertexShader
        .replace('#include <common>', `#include <common>
          uniform vec3 cordUp;
          uniform float cordSpan, cordLift, cordSlack;`)
        .replace('#include <morphtarget_vertex>', `#include <morphtarget_vertex>
          // Keep the lower end with the deck and cancel deck lift at the anchor.
          float along = clamp((dot(transformed, cordUp) - 0.07) / cordSpan, 0.0, 1.0);
          transformed -= cordUp * (cordLift * along);
          transformed.x += sign(transformed.x) * cordSlack * sin(PI * along);`);
    };
  });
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
  let workoutInset = 0;
  let board;
  let action;
  let mixer;
  let animationTime;
  let stockBoardY;
  let rollTime = 0;
  let wasLooping = false;
  let pulseTime = 0;
  let tension = 0;
  let lift = 0;
  const inverseBoardRotation = new Quaternion();
  const pivotOffset = new Vector3();
  let lastPose;
  let litGrip;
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
    renderer.setSize(width, height, false);
    fitViewport();
  }

  function fitViewport() {
    const { innerWidth: width, innerHeight: height } = window;
    if (!width || !height) return;
    const bottom = requested.workout ? Math.round(height * workoutInset) : 0;
    camera.aspect = width / (height - bottom);
    camera.updateProjectionMatrix();
    renderer.setViewport(0, bottom, width, height - bottom);
    frame(requested);
    dirty = true;
  }

  window.setWorkoutBoardInset = fraction => {
    workoutInset = MathUtils.clamp(fraction, 0, 0.85);
    if (requested.workout) fitViewport();
  };
  window.addEventListener('resize', resize);
  resize();

  function frame(pose) {
    const width = pose.grip ? Math.max(0.24, pose.grip.x * 2 + 0.19) : 0.50;
    const field = 2 * Math.tan(Math.PI * 35 / 360);
    const aboveControls = pose.workout && workoutInset > 0;
    const depth = Math.max(aboveControls ? 0.51 / field : 0.42, width / (field * Math.min(camera.aspect, 1.18)));
    const focusY = pose.grip ? (pose.deep ? 0.035 : 0.105) : (pose.autoRotate ? 0.138 : pose.deep ? 0.065 : 0.125);
    const targetY = aboveControls ? 0.244 : focusY;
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
    colorGripSurfaces(board);
    animateCords(board);
    model.add(gltf.scene);
    mixer = new AnimationMixer(gltf.scene);
    action = mixer.clipAction(gltf.animations[0]);
    action.setLoop(LoopOnce, 1);
    action.play();
    action.paused = true;
    status.hidden = true;
    dirty = true;
  }, undefined, () => { status.textContent = 'The bundled hangboard could not be loaded.'; });

  function updateHighlight(pose, rolling, delta, reduce) {
    const grip = rolling ? null : pose.grip;
    const key = grip ? `${pose.deep},${grip.x},${grip.inset}` : null;
    const strength = highlight.gripGlow;
    const fade = reduce ? 1 : delta * 5;
    const before = strength.value;
    if (key !== litGrip) {
      strength.value = rolling ? 0 : Math.max(0, strength.value - fade);
      if (strength.value === 0) {
        litGrip = key;
        if (grip) {
          // Absolute X covers the mirrored pockets. Y and Z follow the active board face.
          const [left, right] = grip.inset ? [0.049, 0.072] : grip.x < 0.04 ? [0, 0.048]
            : grip.x < 0.10 ? [0.048, 0.098] : [0.100, 0.184];
          highlight.gripBounds.value.set(left, right, pose.deep ? -0.007 : -0.010, pose.deep ? 0.021 : 0.018);
          highlight.gripFace.value = pose.deep ? -1 : 1;
          highlight.gripDepth.value = grip.inset ? 0.003 : 0.029;
        }
      }
    }
    if (key && key === litGrip) strength.value = Math.min(1, strength.value + fade);
    if (before !== strength.value) dirty = true;

    const tint = pose.hanging ? gripRed : gripGold;
    if (pose.hanging) pulseTime += delta;
    const pulse = pose.hanging && !reduce ? 0.78 + 0.22 * Math.cos(pulseTime * Math.PI * 1.5) : 1;
    if (highlight.gripTint.value !== tint || highlight.gripPulse.value !== pulse) {
      highlight.gripTint.value = tint;
      highlight.gripPulse.value = pulse;
      dirty = true;
    }
  }

  function moveModel(pose, now, delta, reduce) {
    const rotation = model.rotation;
    const previousX = rotation.x;
    const previousY = rotation.y;
    if (!interaction && now >= resumeMotionAt) {
      const animate = !reduce;
      if (animate && pose.grip) sway += delta;
      const yaw = animate && pose.grip ? Math.sin(sway * 0.57) * (pose.workout ? 0.37 : 0.15) : 0;
      const tilt = animate && pose.grip ? Math.sin(sway * 0.57 + 0.8) * 0.035 : 0;
      const smoothing = 1 - Math.exp(-delta * 5);
      rotation.x = MathUtils.lerp(rotation.x, tilt, smoothing);
      const angle = animate && pose.autoRotate ? delta * 0.13 : (yaw - rotation.y) * smoothing;
      rotation.y = MathUtils.euclideanModulo(rotation.y + angle + Math.PI, 2 * Math.PI) - Math.PI;
    }
    if (pose.workout) {
      pivotOffset.copy(suspensionPoint).applyEuler(rotation);
      model.position.copy(suspensionPoint).sub(pivotOffset);
    } else {
      model.position.set(0, 0, 0);
    }
    return Math.abs(rotation.x - previousX) + Math.abs(rotation.y - previousY) > 0.00001;
  }

  function sampleBoard() {
    if (stockBoardY !== undefined) board.position.y = stockBoardY;
    action.time = animationTime;
    mixer.update(0);
    stockBoardY = board.position.y;
    cordMotion.cordUp.value.set(0, 1, 0).applyQuaternion(inverseBoardRotation.copy(board.quaternion).invert());
    cordMotion.cordSpan.value = suspensionPoint.y - stockBoardY - 0.07;
    dirty = true;
  }

  function updateCordMotion(pose, delta, reduce, rolling, rollLift) {
    const load = pose.hanging && !rolling ? 1 : 0;
    tension = reduce ? load : MathUtils.damp(tension, load, 10, delta);
    const target = rollLift - 0.022 * tension;
    lift = reduce ? target : MathUtils.damp(lift, target, 18, delta);
    const slackTarget = pose.workout && !rolling ? 0.026 * (1 - tension) : 0;
    const slack = reduce ? slackTarget : MathUtils.damp(cordMotion.cordSlack.value, slackTarget, 14, delta);
    if (Math.abs(lift - cordMotion.cordLift.value) > 0.00001 ||
        Math.abs(slack - cordMotion.cordSlack.value) > 0.00001) dirty = true;
    board.position.y = stockBoardY + lift;
    cordMotion.cordLift.value = lift;
    cordMotion.cordSlack.value = slack;
  }

  function render(now) {
    const delta = Math.max(0, (now - time) / 1000);
    time = now;
    let ambient = false;
    if (board) {
      const pose = requested;
      const duration = action.getClip().duration;
      const target = pose.deep ? duration : 0;
      const reduce = pose.reducedMotion || reducedMotion.matches;
      const looping = pose.loopAdjustment && !reduce;
      if (pose !== lastPose) {
        if (lastPose?.autoRotate && !pose.autoRotate) resumeMotionAt = 0;
        const samePositionDemo = pose.grip && pose.demonstration > (lastPose?.demonstration ?? 0) &&
          (animationTime === undefined || animationTime === target);
        if (samePositionDemo && !reduce) animationTime = duration - target;
        if (animationTime === undefined) animationTime = target;
        if (pose.hanging && !lastPose?.hanging) pulseTime = 0;
        if (pose.deep !== lastPose?.deep) rollTime = 0;
        if (pose.workout !== lastPose?.workout) fitViewport();
        else if (!lastPose || pose.deep !== lastPose.deep || pose.autoRotate !== lastPose.autoRotate ||
            pose.grip?.x !== lastPose.grip?.x || pose.grip?.inset !== lastPose.grip?.inset) frame(pose);
        lastPose = pose;
        sampleBoard();
      }
      const change = target - animationTime;
      let nextTime = animationTime;
      let rollLift = 0;
      if (looping) {
        if (!wasLooping) rollTime = 0;
        nextTime = MathUtils.lerp(duration - target, target, Math.min(1, rollTime / duration));
        rollLift = adjustmentLift(rollTime, duration, pose.deep);
        rollTime = (rollTime + delta) % (duration + adjustmentPause);
      } else if (reduce || wasLooping || Math.abs(change) <= delta) {
        nextTime = target;
      } else {
        nextTime += Math.sign(change) * delta;
      }
      wasLooping = looping;
      if (animationTime !== nextTime) {
        animationTime = nextTime;
        sampleBoard();
      }
      const rolling = animationTime !== target;
      updateHighlight(pose, rolling, delta, reduce);
      updateCordMotion(pose, delta, reduce, rolling, rollLift);
      ambient = moveModel(pose, now, delta, reduce);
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
