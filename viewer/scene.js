import {
  AnimationMixer, Color, Group, HemisphereLight, LoopOnce, MathUtils, PerspectiveCamera,
  Quaternion, Scene, SpotLight, Vector3, Vector4, WebGLRenderer,
} from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { prepareBlock } from './block-motion.mjs';
import { BoardAdjustment } from './board-motion.mjs';
import { homeIntroPose, homeOverviewYawRate } from './home-intro.mjs';
import { cameraTravelSeconds, GripShowcase, WorkoutGripPreview } from './grip-showcase.mjs';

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

function spotlight(color, intensity, x, y, z, angle, softness) {
  const item = new SpotLight(color, intensity, 1.6, angle, softness);
  item.position.set(x, y, z);
  item.target.position.set(x * 0.22, 0.105, 0);
  stage.add(item, item.target);
}

stage.add(new HemisphereLight(0xfff7ee, 0xc2c4cd, 1.9));
spotlight(0xffca8e, 3.0, -0.36, 0.50, 0.48, 0.43, 0.63);
spotlight(0xa6c9ff, 2.0, 0.43, 0.32, -0.43, 0.54, 0.79);

const gripGold = new Color(0xc69b54);
const gripRed = new Color(0xdb3442);
const suspensionPoint = new Vector3(0, 0.484, 0.006);
const cordMotion = {
  cordUp: { value: new Vector3(0, 1, 0) },
  cordSpan: { value: 0.28 },
  cordStretch: { value: 0 },
  cordSlack: { value: 0 },
};
const highlight = {
  blockPose: { value: -1 },
  gripBounds: { value: new Vector4() },
  gripFace: { value: 1 },
  pocket: { value: 0 },
  gripGlow: { value: 0 },
  gripTint: { value: gripGold.clone() },
  gripPulse: { value: 1 },
};

function colorGripSurfaces(board, entireGroup = false) {
  board.traverse(part => {
    if (!part.isMesh || (!entireGroup && !part.material.name.startsWith('Yellow Poplar'))) return;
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
          uniform float blockPose, gripFace, gripGlow, gripPulse, pocket;
          uniform vec3 gripTint;`)
        .replace('#include <color_fragment>', `#include <color_fragment>
          float x = abs(vGripPosition.x);
          float y = vGripPosition.y * gripFace;
          float z = vGripPosition.z * gripFace;
          float inside = step(gripBounds.x, x) * step(x, gripBounds.y)
                       * step(gripBounds.z, y) * step(y, gripBounds.w);
          float facing = step(-0.15, vGripNormalZ * gripFace) * step(-0.004, z);
          float recess = facing * (1.0 - smoothstep(0.027, 0.029, z));
          // The pocket has a rounded lip and near-vertical walls. Its capsule in
          // board space covers the walls and the inset regardless of their normals.
          float lip = 0.0068;
          float lipDepth = clamp(lip - (0.030 - z), 0.0, lip);
          float radius = 0.011 + lip - sqrt(lip * lip - lipDepth * lipDepth);
          float pocketY = gripFace > 0.0 ? 0.003 : 0.006;
          vec2 offset = vec2(max(abs(x - 0.072) - 0.0115, 0.0), y - pocketY);
          float pocketMask = (1.0 - smoothstep(radius + 0.0005, radius + 0.0015, length(offset)))
                           * step(-0.001, z) * (1.0 - smoothstep(0.029, 0.030, z));
          float gripMask = gripGlow * gripPulse * mix(inside * recess, pocketMask, pocket);
          if (blockPose >= 0.0) {
            // Local millimetres, relative to the blank centre. Keep the rear face,
            // rope bore and uncut wood outside the capsule even on rotated grips.
            vec3 mm = vGripPosition * 1000.0 - vec3(0., 585., 0.);
            float mask;
            if (blockPose >= 4.) {
              float edge = blockPose == 4. ? abs(mm.x) - 50.5 : abs(mm.y) - 69.;
              // Include the rounded shoulder so both pinch contacts are visible from above.
              mask = smoothstep(-8., -4., edge);
            } else {
              vec2 center = blockPose == 0. ? vec2(0., 42.) : blockPose == 1. ? vec2(0., -41.)
                          : blockPose == 2. ? vec2(-26., 1.) : vec2(26., 1.);
              vec2 halfLine = blockPose < 2. ? vec2(28., 0.) : vec2(0., blockPose == 3. ? 9. : 0.);
              float radial = length(max(abs(mm.xy - center) - halfLine, vec2(0.)));
              float lip = clamp(mm.z - 14.3, 0., 3.2);
              float radius = 14.2 - sqrt(max(0., 10.24 - lip * lip));
              mask = (1. - smoothstep(radius + 0.4, radius + 1.2, radial))
                   * step(-12., mm.z) * (1. - smoothstep(17.2, 17.5, mm.z));
            }
            gripMask = mask * gripGlow * gripPulse;
          }
          vec3 tintedGrain = diffuseColor.rgb * (0.66 + 1.2 * gripTint) + 0.23 * gripTint;
          diffuseColor.rgb = mix(diffuseColor.rgb, tintedGrain, gripMask);
          // The block's baked cavity occlusion otherwise obscures the tint at the floor.
          if (blockPose >= 0.) totalEmissiveRadiance += 0.30 * gripTint * gripMask;`)
        .replace('#include <roughnessmap_fragment>', `#include <roughnessmap_fragment>
          roughnessFactor = mix(roughnessFactor, 0.34, gripMask);`)
        .replace('#include <metalnessmap_fragment>', `#include <metalnessmap_fragment>
          metalnessFactor = mix(metalnessFactor, 0.38, gripMask);`);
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
          uniform float cordSpan, cordStretch, cordSlack;`)
        .replace('#include <morphtarget_vertex>', `#include <morphtarget_vertex>
          // Hanging tension leaves the anchor in place. Board adjustments move the entire assembly.
          float along = clamp((dot(transformed, cordUp) - 0.07) / cordSpan, 0.0, 1.0);
          transformed -= cordUp * (cordStretch * along);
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
  let viewportHeight = 0;
  let board;
  let block;
  let trainingScene;
  let blockScene;
  let action;
  let mixer;
  let adjustment;
  let animationTime;
  let clipBoardY;
  let clipEndpointSum;
  let showcase;
  let introElapsed;
  const workoutPreview = new WorkoutGripPreview();
  let resumeShowcase = false;
  let pulseTime = 0;
  let tension = 0;
  let adjustmentOffset = 0;
  const inverseBoardRotation = new Quaternion();
  const cameraTurn = new Quaternion();
  const anchor = new Vector3();
  const pivotOffset = new Vector3();
  const previewFocus = new Vector3();
  const callout = document.getElementById('grip-callout');
  const calloutLabel = document.getElementById('grip-label');
  const calloutLeader = document.getElementById('grip-leader');
  const projectedGrip = new Vector3();
  let annotatedGrip;
  let calloutWidth = 0;
  let calloutVisible = false;
  let lastPose;
  let litGrip;
  let interaction = false;
  let resumeMotionAt = 0;
  let sway = 0;
  let homeYawRate = homeOverviewYawRate;
  let lastFrame = 0;
  let time = performance.now();
  let dirty = true;
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');

  controls.addEventListener('start', () => {
    introElapsed = undefined;
    cameraGoal = undefined;
    interaction = true;
    workoutPreview.reset();
    if (showcase) {
      showcase.overview();
      resumeShowcase = true;
    }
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

  function fitViewport(pose = lastPose ?? requested, immediate = false) {
    const { innerWidth: width, innerHeight: height } = window;
    if (!width || !height) return;
    const bottom = pose.workout ? Math.round(height * workoutInset) : 0;
    viewportHeight = height - bottom;
    camera.aspect = width / viewportHeight;
    controls.minDistance = pose.home ? 0.15 : 0.20;
    camera.updateProjectionMatrix();
    renderer.setViewport(0, bottom, width, viewportHeight);
    if (!interaction) frame(pose, 0, immediate);
    dirty = true;
  }

  window.setWorkoutBoardInset = fraction => {
    workoutInset = MathUtils.clamp(fraction, 0, 0.85);
    if (requested.workout) fitViewport(lastPose?.workout ? lastPose : requested, true);
  };
  window.addEventListener('resize', resize);
  resize();

  function frame(pose, travel = 0, immediate = false, pullback = 0) {
    const preview = pose.preview;
    const width = pose.grip ? Math.max(0.24, pose.grip.x * 2 + 0.19) : 0.50;
    const field = 2 * Math.tan(Math.PI * 35 / 360);
    const aboveControls = pose.workout && workoutInset > 0;
    const depth = aboveControls ? Math.max(0.29, 0.57 / (field * camera.aspect))
      : Math.max(pose.home ? 0.49 / field : 0.42, width / (field * Math.min(camera.aspect, 1.18)));
    const focusY = pose.home ? 0.238 : pose.grip ? 0.08 : 0.10;
    const targetY = aboveControls ? workoutTargetY(depth) : focusY;
    const target = new Vector3(0, targetY, 0.005);
    const position = new Vector3(pose.grip ? 0 : 0.052, targetY + (pose.grip ? 0.018 : 0.068), depth);
    if (pose.blockPose != null && block) {
      const tilt = block.tilt;
      // Frame the grip and the raised plates together, including above workout controls.
      const close = MathUtils.smoothstep(block.phase, 0, 0.18) - MathUtils.smoothstep(block.phase, 0.52, 0.9);
      const distance = Math.max((0.60 - 0.25 * close) / field, 0.28 / (field * camera.aspect));
      target.set(0, 0.425 + 0.045 * close, 0);
      position.set(0.45 * tilt, 0.12 + 0.73 * tilt, 1).normalize().multiplyScalar(distance).add(target);
    } else if (preview && board) {
      const face = pose.deep ? -1 : 1;
      const distance = Math.max(pose.workout ? 0.20 : 0.15, 0.123 / (field * Math.min(1, camera.aspect)));
      target.copy(focusGrip(preview, face));
      position.copy(board.localToWorld(new Vector3(preview.offset, 0.014 * face, (0.019 + distance) * face)));
    }
    if (pullback > 0) {
      // Start at up to twice the overview distance, within the orbit controls' range.
      const distance = position.distanceTo(target);
      const farScale = MathUtils.clamp(controls.maxDistance / distance, 1, 2);
      position.sub(target).multiplyScalar(MathUtils.lerp(1, farScale, pullback)).add(target);
    }
    if (immediate) {
      camera.position.copy(position);
      controls.target.copy(target);
      cameraGoal = undefined;
      return;
    }
    cameraGoal = {
      position, target, travel, elapsed: 0,
    };
    if (travel) {
      const start = camera.position.clone().sub(controls.target);
      const end = position.clone().sub(target);
      cameraGoal.startTarget = controls.target.clone();
      cameraGoal.startDistance = start.length();
      cameraGoal.endDistance = end.length();
      cameraGoal.direction = start.normalize();
      cameraGoal.turn = new Quaternion().setFromUnitVectors(cameraGoal.direction, end.normalize());
    }
  }

  function focusGrip(grip, face) {
    return board.localToWorld(previewFocus.set(grip.offset, 0.005 * face, 0.019 * face));
  }

  function updateGripCallout(pose, automatic) {
    const phase = pose.home ? showcase?.phase : workoutPreview.phase;
    const show = Boolean(pose.preview && automatic && phase === 'hold');
    if (show !== calloutVisible) {
      calloutVisible = show;
      callout.classList.toggle('visible', show);
      callout.setAttribute('aria-hidden', String(!show));
    }
    if (show && annotatedGrip !== pose.preview) {
      annotatedGrip = pose.preview;
      calloutLabel.textContent = annotatedGrip.label;
      calloutWidth = calloutLabel.offsetWidth;
    }
    if (!show && phase !== 'pullback') return;
    if (!annotatedGrip) return;

    camera.updateMatrixWorld();
    const width = window.innerWidth;
    const height = viewportHeight;
    projectedGrip.copy(focusGrip(annotatedGrip, annotatedGrip.deep ? -1 : 1)).project(camera);
    const x = (projectedGrip.x + 1) * width / 2;
    const y = (1 - projectedGrip.y) * height / 2;
    const center = MathUtils.clamp(x + (annotatedGrip.offset < 0 ? -64 : 64), 12 + calloutWidth / 2,
      width - 12 - calloutWidth / 2);
    const labelY = MathUtils.clamp(y + MathUtils.clamp(height * 0.23, 74, 124), 12, height - 46);
    const dx = center - x;
    const dy = labelY - y;
    calloutLeader.style.width = `${Math.hypot(dx, dy)}px`;
    calloutLeader.style.transform = `translate(${x}px,${y}px) rotate(${Math.atan2(dy, dx)}rad)`;
    calloutLabel.style.transform = `translate(${center - calloutWidth / 2}px,${labelY}px)`;
  }

  function workoutTargetY(depth) {
    const halfHeight = depth * Math.tan(Math.PI * 35 / 360);
    // Let the framing follow part of the deck's travel and keep the lower edge in view.
    const deckY = clipBoardY === undefined ? 0.12 : clipEndpointSum - clipBoardY + adjustmentOffset;
    return halfHeight + MathUtils.lerp(0.065, deckY, 0.65) - 0.105;
  }

  const loader = new GLTFLoader();
  loader.load('grip-block.glb', gltf => {
    block = prepareBlock(gltf);
    colorGripSurfaces(block.wood, true);
    blockScene = gltf.scene;
    blockScene.visible = false;
    model.add(blockScene);
    dirty = true;
  }, undefined, () => { block = null; });

  loader.load('training-board.glb', gltf => {
    const deck = gltf.scene.getObjectByName('TrainingBoard');
    const clip = gltf.animations[0];
    const deckPositions = clip?.tracks.find(track => track.name === `${deck?.name}.position`)?.values;
    if (!deck || !deckPositions) {
      status.textContent = 'The bundled hangboard could not be loaded.';
      return;
    }
    board = deck;
    colorGripSurfaces(board);
    animateCords(board);
    trainingScene = gltf.scene;
    model.add(trainingScene);
    mixer = new AnimationMixer(gltf.scene);
    action = mixer.clipAction(clip);
    clipEndpointSum = deckPositions[1] + deckPositions.at(-2);
    action.setLoop(LoopOnce, 1);
    action.play();
    action.paused = true;
    adjustment = new BoardAdjustment(action.getClip().duration);
    status.hidden = true;
    dirty = true;
  }, undefined, () => { status.textContent = 'The bundled hangboard could not be loaded.'; });

  function updateHighlight(pose, rolling, delta, reduce) {
    const grip = rolling ? null : pose.preview ?? pose.grip;
    const key = grip ? `${pose.blockPose},${pose.deep},${grip.x}` : null;
    const strength = highlight.gripGlow;
    const fade = reduce ? 1 : delta * 5;
    const before = strength.value;
    if (key !== litGrip) {
      strength.value = Math.max(0, strength.value - fade);
      if (strength.value === 0) {
        litGrip = key;
        if (grip) {
          highlight.blockPose.value = pose.blockPose ?? -1;
          // Absolute X covers the mirrored pockets. Y and Z follow the active board face.
          const [left, right] = grip.x < 0.04 ? [0, 0.048]
            : grip.x < 0.10 ? [0.048, 0.098] : [0.100, 0.184];
          highlight.gripBounds.value.set(left, right, pose.deep ? -0.007 : -0.010, pose.deep ? 0.021 : 0.018);
          highlight.gripFace.value = pose.deep ? -1 : 1;
          highlight.pocket.value = grip.x >= 0.04 && grip.x < 0.10 ? 1 : 0;
        }
      }
    }
    if (key && key === litGrip) strength.value = Math.min(1, strength.value + fade);
    if (before !== strength.value) dirty = true;

    const tint = pose.hanging ? gripRed : gripGold;
    if (pose.hanging) pulseTime += delta;
    const pulse = pose.hanging && !reduce ? 0.78 + 0.22 * Math.cos(pulseTime * Math.PI * 1.5) : 1;
    const color = highlight.gripTint.value;
    if (Math.abs(color.r - tint.r) + Math.abs(color.g - tint.g) + Math.abs(color.b - tint.b) > 0.0001) {
      color.lerp(tint, reduce ? 1 : 1 - Math.exp(-delta * 16));
      dirty = true;
    }
    if (highlight.gripPulse.value !== pulse) {
      highlight.gripPulse.value = pulse;
      dirty = true;
    }
  }

  function moveModel(pose, now, delta, reduce, introYaw) {
    const rotation = model.rotation;
    const previousX = rotation.x;
    const previousY = rotation.y;
    if (introYaw !== undefined) {
      rotation.x = 0;
      rotation.y = introYaw;
      homeYawRate = homeOverviewYawRate;
    } else if (!interaction && now >= resumeMotionAt) {
      const animate = !reduce;
      if (animate && pose.grip) sway += delta;
      const yawRange = pose.workout && !(pose.blockPose >= 4) ? 0.37 : 0.15;
      const yaw = animate && pose.grip ? Math.sin(sway * 0.57) * yawRange : 0;
      const tilt = animate && pose.grip ? Math.sin(sway * 0.57 + 0.8) * 0.035 : 0;
      const smoothing = 1 - Math.exp(-delta * 5);
      rotation.x = MathUtils.lerp(rotation.x, tilt, smoothing);
      const direction = MathUtils.euclideanModulo(yaw - rotation.y + Math.PI, 2 * Math.PI) - Math.PI;
      homeYawRate = MathUtils.lerp(homeYawRate, pose.preview ? 0.075 : homeOverviewYawRate, smoothing);
      const angle = animate && pose.home ? delta * homeYawRate : direction * smoothing;
      rotation.y = MathUtils.euclideanModulo(rotation.y + angle + Math.PI, 2 * Math.PI) - Math.PI;
    }
    anchor.copy(suspensionPoint);
    if (pose.blockPose != null) anchor.set(0, 0.586, 0);
    else anchor.y += adjustmentOffset;
    pivotOffset.copy(anchor).applyEuler(rotation);
    model.position.copy(anchor).sub(pivotOffset);
    return Math.abs(rotation.x - previousX) + Math.abs(rotation.y - previousY) > 0.00001;
  }

  function sampleBoard() {
    if (clipBoardY !== undefined) board.position.y = clipBoardY;
    action.time = animationTime;
    mixer.update(0);
    clipBoardY = board.position.y;
    cordMotion.cordUp.value.set(0, 1, 0).applyQuaternion(inverseBoardRotation.copy(board.quaternion).invert());
    cordMotion.cordSpan.value = suspensionPoint.y - clipBoardY - 0.07;
    dirty = true;
  }

  function updateCordMotion(pose, delta, reduce, rolling, rollLift) {
    const load = pose.hanging && !rolling ? 1 : 0;
    tension = reduce ? load : MathUtils.damp(tension, load, 10, delta);
    const offset = rollLift;
    // Flip the authored deck height without swapping the faces or the cord wraps.
    const deckDelta = clipEndpointSum - 2 * clipBoardY - 0.022 * tension;
    const slackTarget = pose.workout ? 0.026 * (1 - tension) : 0;
    const slack = reduce ? slackTarget : MathUtils.damp(cordMotion.cordSlack.value, slackTarget, 14, delta);
    if (Math.abs(offset - adjustmentOffset) > 0.00001 ||
        Math.abs(deckDelta - cordMotion.cordStretch.value) > 0.00001 ||
        Math.abs(slack - cordMotion.cordSlack.value) > 0.00001) dirty = true;
    adjustmentOffset = offset;
    board.position.y = clipBoardY + adjustmentOffset + deckDelta;
    cordMotion.cordStretch.value = deckDelta;
    cordMotion.cordSlack.value = slack;
  }

  function homePose(delta, automatic) {
    if (!showcase && requested.grips?.length) {
      const grips = requested.grips.flatMap(grip => [-grip.x, grip.x].map(offset => ({ ...grip, offset })));
      showcase = new GripShowcase(grips, adjustment.time > adjustment.duration / 2);
    }
    if (!showcase) return requested;
    const ready = !adjustment.leg && adjustment.time === (showcase.deep ? adjustment.duration : 0);
    if (automatic) showcase.update(delta, ready);
    return { ...requested, deep: showcase.deep, preview: showcase.preview };
  }

  function render(now) {
    const delta = Math.max(0, (now - time) / 1000);
    const motionDelta = Math.min(delta, 0.1);
    time = now;
    let ambient = false;
    let updateCallout = false;
    const usingBlock = requested.blockPose != null;
    if (trainingScene) trainingScene.visible = !usingBlock;
    if (blockScene) blockScene.visible = usingBlock;
    if (usingBlock && !block) {
      status.hidden = false;
      status.textContent = block === null ? 'The grip block could not be loaded.' : 'Loading 3D model…';
      dirty = true;
    } else if (board) {
      status.hidden = true;
      if (lastPose?.home !== requested.home || lastPose?.workout !== requested.workout) {
        resumeMotionAt = 0;
        resumeShowcase = false;
        workoutPreview.reset();
      }
      const automatic = !interaction && now >= resumeMotionAt;
      updateCallout = automatic;
      const reduce = requested.reducedMotion || reducedMotion.matches;
      const skipIntro = requested.home && reduce && introElapsed !== undefined;
      if (!requested.home || reduce) {
        showcase = undefined;
        introElapsed = undefined;
      }
      const intro = introElapsed === undefined ? undefined : homeIntroPose(introElapsed);
      if (intro) introElapsed = intro.finished ? undefined : introElapsed + motionDelta;
      let pose = requested.home && !reduce ? homePose(delta, automatic && !intro) : requested;
      const previewKey = pose.workout && automatic && !reduce && pose.grip ? pose.previewPhase : undefined;
      let rolling;
      if (usingBlock) {
        const phase = block.phase;
        rolling = block.update(motionDelta, pose, reduce);
        if (automatic && phase !== block.phase) frame(pose, 0, reduce);
        dirty ||= rolling || pose !== lastPose;
      } else {
        adjustment.update(pose.home && !automatic ? 0 : delta, pose.deep, pose.loopAdjustment ?? false, reduce,
          workoutPreview.holdsBoard(previewKey));
        if (animationTime !== adjustment.time) {
          animationTime = adjustment.time;
          sampleBoard();
        }
        rolling = animationTime !== (pose.deep ? adjustment.duration : 0);
      }
      if (pose.hanging && !lastPose?.hanging) pulseTime = 0;
      updateHighlight(pose, rolling, motionDelta, reduce);
      if (!usingBlock) updateCordMotion(pose, motionDelta, reduce, rolling, adjustment.lift);
      if (pose.workout && !usingBlock) {
        const ready = !adjustment.leg && highlight.gripGlow.value === 1;
        workoutPreview.update(delta, previewKey, pose, ready);
        if (workoutPreview.preview) pose = { ...pose, preview: workoutPreview.preview };
      }
      ambient = moveModel(pose, now, motionDelta, reduce, intro?.yaw);

      if (pose.blockPose !== lastPose?.blockPose) {
        workoutPreview.reset();
        fitViewport(pose, reduce || usingBlock !== (lastPose?.blockPose != null));
      } else if (intro || skipIntro) {
        if (pose.workout !== lastPose?.workout) fitViewport(pose);
        frame(pose, 0, true, intro?.pullback);
        dirty = true;
      } else if (pose.workout !== lastPose?.workout) fitViewport(pose, pose.workout);
      else if (automatic && (pose.preview !== lastPose?.preview || pose.home && resumeShowcase)) {
        frame(pose, reduce ? 0 : cameraTravelSeconds, reduce);
        resumeShowcase = false;
      } else if (pose.home !== lastPose?.home || (!pose.home && (pose.deep !== lastPose?.deep ||
          pose.grip?.x !== lastPose?.grip?.x))) frame(pose);
      if (pose.preview && automatic) {
        const focus = focusGrip(pose.preview, pose.deep ? -1 : 1);
        if (cameraGoal) cameraGoal.target.copy(focus);
        else {
          camera.position.add(focus.sub(controls.target));
          controls.target.add(focus);
        }
      }
      if (!usingBlock && pose.workout && !pose.preview && workoutInset > 0 && automatic && (cameraGoal || adjustment.leg)) {
        if (!cameraGoal) frame(pose);
        const targetY = workoutTargetY(cameraGoal.position.z);
        cameraGoal.target.y = targetY;
        cameraGoal.position.y = targetY + 0.018;
      }
      lastPose = pose;
    }
    if (cameraGoal) {
      dirty = true;
      if (cameraGoal.travel) {
        cameraGoal.elapsed += delta;
        const blend = MathUtils.smoothstep(cameraGoal.elapsed, 0, cameraGoal.travel);
        controls.target.lerpVectors(cameraGoal.startTarget, cameraGoal.target, blend);
        // Orbit the board when the close-up lies on the other side of the current view.
        camera.position.copy(cameraGoal.direction).applyQuaternion(cameraTurn.identity().slerp(cameraGoal.turn, blend))
          .multiplyScalar(MathUtils.lerp(cameraGoal.startDistance, cameraGoal.endDistance, blend)).add(controls.target);
        if (blend === 1) cameraGoal = undefined;
      } else {
        const fraction = 1 - Math.exp(-delta * 5);
        camera.position.lerp(cameraGoal.position, fraction);
        controls.target.lerp(cameraGoal.target, fraction);
        if (camera.position.distanceToSquared(cameraGoal.position) < 0.000001 &&
            controls.target.distanceToSquared(cameraGoal.target) < 0.000001) cameraGoal = undefined;
      }
    }
    const cameraChanged = controls.update();
    if (lastPose) updateGripCallout(lastPose, updateCallout);
    if (cameraChanged || dirty || (ambient && now - lastFrame >= 32)) {
      renderer.render(stage, camera);
      lastFrame = now;
    }
    dirty = false;
  }

  renderer.setAnimationLoop(render);
  window.setBoardViewerActive = (active, playHomeIntro) => {
    if (active && playHomeIntro && requested.home) {
      introElapsed = 0;
      showcase?.overview();
      resumeShowcase = false;
      resumeMotionAt = 0;
    }
    if (!active) introElapsed = undefined;
    if (active) {
      time = performance.now();
      dirty = true;
    }
    renderer.setAnimationLoop(active ? render : null);
  };
}
