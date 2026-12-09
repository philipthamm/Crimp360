# Crimp360

Android hangboard training with interactive 3D grip visualization.

<p>
  <img src="docs/screenshots/home.png" width="230" alt="Home screen with the rotating Captain Fingerwood 180, plan selector, and icon buttons">
  <img src="docs/screenshots/exercise.png" width="230" alt="Exercise editor with matching finger positions for both hands">
  <img src="docs/screenshots/workout.png" width="230" alt="Guided workout with the grip, countdown, and playback controls">
</p>

<img src="docs/screenshots/tablet.png" width="700" alt="Landscape tablet workout showing the deep-edge grip and countdown">

## Train

The hangboard turns slowly on the home screen. Drag to orbit and pinch to zoom. Automatic movement pauses briefly after you interact with the model.

Choose a plan on the home screen and tap play. Set the physical board to the position shown before confirming. The walkthrough advances through timed hangs and rests. Pause, step back or forward, skip a hang, or end the workout using the controls below the model. An Android interruption pauses training. If it interrupts a hang, the app restarts that hang after a countdown when you resume.

The workout preview demonstrates which way to roll the board when it needs adjusting. During a grip change, the hands release, move to the next grip, and take hold while the board gently turns from side to side.

<img src="docs/screenshots/board-setup.png" width="230" alt="The hangboard rolling toward its short-edge position during workout setup">

Open **Plans** to edit the example, create a plan, or reorder and duplicate exercises. Each exercise has one board position, grip, finger combination, technique, and weight for both hands. A negative weight represents assistance. The example plan demonstrates the controls.

Open **History** to find sessions by date and review completed, skipped, or interrupted hangs. Statistics compare weight only within the same plan, board position, grip, technique, and finger combination. Training duration counts timed phases and excludes paused time and board confirmation. Cumulative hang time counts completed hangs.

<p>
  <img src="docs/screenshots/history.png" width="230" alt="History calendar and recent training sessions">
  <img src="docs/screenshots/statistics.png" width="230" alt="Training totals and added-weight trends by grip">
</p>

## Data

Crimp360 stores plans, workouts, and settings on the device. Share or save one plan from the **Plans** menu, or export plans and history together in **Settings**. Import either JSON format from **Plans** or **Settings**. Import ignores identical records and asks how to handle changed records with matching IDs.

## Build and install

Crimp360 runs on Android 13 and later. [Download the signed APK](https://github.com/philipthamm/Crimp360/releases/latest/download/Crimp360.apk).

To build from source, use Android SDK 35 and JDK 17 or 21.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The app bundles the viewer and model. To rebuild the viewer after changing its source, run these commands from the repository root.

```sh
npm --prefix viewer ci
npm --prefix viewer run build
```

The example finished offline on Android 14 phone and tablet emulators. A new plan created on the tablet ran to completion and appeared in workout details. On the phone, training data survived a restart, a JSON backup round trip through Android Files, and an APK upgrade signed with the same test key. Android rejected the APK signed with a different key.

## App updates

A signed release checks GitHub for updates at launch. A dot on the GitHub icon indicates an available version. **Settings → App updates** offers a manual check and a switch for automatic downloads over unmetered Wi-Fi. Updates verify the published size and SHA-256, the app ID, the new version, and the signing certificate. Android asks for installation permission and confirmation. A workout pauses update installation until it ends.

Choose **Stable** or **Beta** under **Settings → Update channel**. Stable is the default and offers published stable builds. Beta offers the newest version across both channels. The setting is saved on the device. If you switch from an installed beta to Stable, wait for a stable version newer than the installed build. To opt in from 0.1.0, install the signed beta APK from [GitHub Releases](https://github.com/philipthamm/Crimp360/releases) over the existing installation, then select Beta.

<img src="docs/screenshots/update-channel.png" width="230" alt="Update channel settings showing Stable selected and Beta available">

## Continuous integration and releases

[Android CI](https://github.com/philipthamm/Crimp360/actions/workflows/android.yml) verifies the bundled viewer, runs JVM tests and Android lint, and builds the debug APK. The check is required for `main`. Same-repository pull requests are squash-merged automatically after a successful check. Fork pull requests run the same checks and require a maintainer to merge them.

After each merge, CI tests the resulting `main` commit. If the checks pass, it builds, signs, and publishes a GitHub prerelease with `Crimp360.apk` and `SHA256SUMS`. A beta uses the base version in `gradle.properties` and the commit's first-parent sequence number `N` as its `-beta.N` suffix. Its Android version code is `2 × N`. The signing secrets are scoped to the `beta-release` GitHub Actions environment for `main`.

For a manual stable release, use a full clone and a tested commit on `main`. Set `crimp360VersionName` to its stable base version, and set `crimp360VersionCode` to `2 × N + 1`, where `N` is `git rev-list --first-parent --count HEAD`. Assemble with those Gradle properties and run `tools/sign-release.sh`. Set `ANDROID_HOME`, `CRIMP360_KEYSTORE`, and `CRIMP360_SIGNING_PASSWORD_FILE` for the private signing key with alias `crimp360`. Publish the resulting APK and checksum under the stable tag `v<versionName>`. Keep the signing key across releases and advance the base version for subsequent betas.

## References

The bundled Captain Fingerwood 180 GLB is the approved lightweight model and retains its two-position animation. Grip definitions use the original model geometry and the manufacturer's documented depths. [Model source](https://github.com/philipthamm/vehicle-models-3d/tree/main/models/captain-fingerwood-180) · [Manufacturer's guide](https://m.media-amazon.com/images/I/B1qHcoYUfLL.pdf#page=2)

The PT wordmark uses the original pixels from the NetworkCheck Android launcher. The settings and GitHub controls and the update implementation are also based on NetworkCheck. The 3D viewer uses Three.js. Their MIT notices are included in the repository and APK. [Original PT wordmark](https://github.com/philipthamm/NetworkCheck/blob/950f5ddb481451b297d1f3080d983666c0ab49aa/app/src/main/res/drawable-nodpi/pt_launcher_foreground.png) · [NetworkCheck notice](licenses/NetworkCheck-MIT.txt) · [Three.js notice](licenses/Three-MIT.txt)

## License

Crimp360's original source code and documentation are licensed under the [GNU General Public License, version 3 only](LICENSE) (`GPL-3.0-only`). Third-party components and assets follow their applicable license terms.

A separate paid license is available by agreement with the copyright holder for proprietary redistribution of Crimp360 code outside the GPL. To request a private licensing conversation, open a public issue. [Start a licensing inquiry](https://github.com/philipthamm/Crimp360/issues/new?title=Commercial%20licensing%20inquiry)
