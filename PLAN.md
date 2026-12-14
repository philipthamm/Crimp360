# Crimp360 Implementation Plan

## Goal

Develop **Crimp360**, a standalone Android app for guided hangboard training. The centerpiece is an interactive 3D model of the Captain Fingerfood 180° made by Captain Fingerfood GmbH. The app automatically guides users through configurable training plans and highlights the selected grips in gold on the board. Training data and settings stay on the device. The project is Android-only and excludes user accounts, cloud services, and web apps.

## Existing References

- Reuse the existing model, geometry, materials, and animation for both board positions. Bundle the model locally with the app so it works without runtime access to the private repository. The repository owner has approved including the model, materials, and animations in the public Crimp360 repository and app. [Captain Fingerfood 180° model](https://github.com/philipthamm/vehicle-models-3d/tree/main/models/captain-fingerwood-180)
- Use NetworkCheck as the Android UI and update reference. [NetworkCheck repository](https://github.com/philipthamm/NetworkCheck)
- Review `AppUpdates.kt`, `ReleaseUpdate.kt`, `MainActivity.kt`, `HomeScreen.kt`, and the README. Match the top-right menu bar as closely as possible, including the Settings icon to the left of the GitHub icon, the version display, the update indicator, and the update function. Adapt links, package name, signing, and release configuration for Crimp360.

## User Experience

### Main View

- Give the freely rotatable and zoomable 3D model as much of the screen as possible. Rotate the board in the overview for five seconds before easing into each close-up. Center each grip for four seconds while the board keeps turning gently. Label the grip with a callout anchored to its recess and fade it out as the camera pulls back. Shuffle the grips and show at least three different grips before repeating the same name and depth. Show the board adjustment before featuring a grip on the other face. Pause automatic motion during interaction and respect reduced motion.
- Center the plan selector above a large Play button styled like the timer ring, with easy access to the last-used plan.
- Place circular Plans and History icon buttons in the bottom-left and bottom-right corners. Match the white plan selector and navigation icons to the title. Use the orange UI accent for Play.
- Use the NetworkCheck typography, toolbar, and button styling. Place Settings and GitHub in the top-right corner.
- Use **Crimp360** as the app name. Use a centered black carabiner with a black locking sleeve on the orange accent background for the launcher and splash screen.

### 3D Visualization

- Show natural wood grain and woven cord fibers in close-ups. Use warm and cool spotlights with soft fill to reveal the surface as the model rotates.
- Highlight the selected recesses in gold during setup and rest. Pulse them red during an active hang and use steady red with reduced motion. Both sides share the selected pocket type or depth, finger combination, and grip technique.
- Clearly identify the grips on the physical board and group them into symmetrical pairs by pocket type or depth. Define suitable contact points, board positions, and camera angles for each pair. Treat each pocket inset as part of its parent pocket for selection and previews. Update old plans to the matching pocket and preserve the original grip in recorded workouts.
- Support both board positions in the model where they affect the available grips. Demonstrate the required adjustment during the first exercise's warm-up or the default 20-second setup countdown. For changes between exercises, show the required position and repeat the board adjustment animation during the next exercise's countdown. In setup and warm-up, preview the highlighted grip with the Dashboard camerawork and a two-second callout. Wait ten seconds after returning before the next preview, letting any ongoing board adjustment finish first.
- Frame the wooden board nearly full width above the timer in portrait workouts, keeping it and the selected recesses visible even if the upper cord is cropped.
- Raise the assembly before unwinding to the short edges and lower it after winding to the deep edges. During the flip, keep the upper suspension point fixed as the board descends and the cord lengthens, or as the board rises and the cord shortens. Keep the exposed length during assembly shifts. Allow the suspension point to leave the frame in any view. Ease through reversals and interruptions from the current pose. Move the model farther from side to side during workouts and show the cord pull taut during hangs and relax at rest. Fade the gold highlight between grips.
- Use the same 3D model and grip definitions in the training plan editor and workout view.
- Structure the model and grip definitions to support additional hangboards later. Version 1 supports only the Captain Fingerfood 180°.

### Training Plan Editor

- List existing training plans and let users create, name, duplicate, edit, and delete them. Put Import and New plan icons in the toolbar. Open the editor from the plan row or from Edit in the pencil button's actions menu.
- A plan consists of an ordered list of exercises. Use a checkmark to save and a plus to add an exercise. Open the exercise editor from the row or Edit in the pencil menu. Offer reorder, duplicate, and delete in the same menu.
- Each exercise specifies the pocket type or depth, active fingers (thumb, index, middle, ring, and little finger), grip technique (such as open hand, half crimp, or full crimp), added weight in whole kg (0 means body weight, with optional negative values for assistance), optional warm-up, hang duration, rest duration, and repetitions. Convert older plans to continuous repetitions and retain custom breaks. Both hands share all grip and finger settings. Version 1 supports only symmetrical two-handed exercises.
- Let users select the pocket type or depth once, either on the 3D model or from a compact selector. Let users select the finger combination and grip technique once as well. Highlight the matching grips and show changes immediately on the model. In new exercises, selecting a two-finger pocket preselects the index and middle fingers on deep edges and the middle and ring fingers on short edges.
- Detect invalid combinations and time values. Display only anatomically plausible finger combinations. Calculate the total duration before the workout starts. Tap a number wheel to activate it, then adjust the value inline without a keyboard. Scrolling over inactive wheels must leave values unchanged. Apply exercise changes with a checkmark. Preserve existing fractional weights until the weight spinner is adjusted.
- Include at least one editable example plan to demonstrate the app. The example is not an individualized training recommendation.
- Added weight and grip technique are mandatory editor fields. An exercise description is optional for version 1.

### Guided Workout

- Let users choose and start a plan. Use the first exercise's configured warm-up for board setup, or 20 seconds if the plan has no initial warm-up. Start the first hang automatically when this countdown ends. Run subsequent warm-ups, hangs, rests, and transitions automatically.
- Show the current phase and remaining time directly below the visible board, with the time and phase progress in a large tappable ring. Name the required position above the ring during initial board setup. Show repetitions and completed hangs in two centered rings. Drag the endpoint of the main ring to change the current countdown without altering the plan or recorded time. Use small, muted elapsed and remaining workout times beside the playback controls. Include setup, warm-ups, rests, hangs and timed transitions. Place the values below the edge, finger, technique and load icons, with full values available on tap.
- Use a red timer ring for active hangs, gray during board setup, and the orange accent for warm-up, rest and pause. Show the planned sequence as a duration-proportional orange and red timeline and dim the elapsed portion.
- During rest, show the next grip and any required board adjustment.
- Play full, gently fading 500 ms cues at three, two and one seconds and a higher one-second cue at zero. Give the countdown priority over the midpoint cue, including at the start of short intervals. Play three short, bright tones at the midpoint when the final countdown is more than one second away or the timer has no final countdown cues. Hold the display at zero for 500 ms, then start the next phase while the cue fades. Run cue playback independently of the timer. Include the shared warm-up in recorded training time and exclude the zero hold. Let users mute the tones. Vibration is optional.
- Support pause and resume, previous and next step, and skipping. Place a circular Stop button at the top left with a burgundy square with softly rounded corners. End the workout on one tap. Keep the timer, 3D view, and progress consistent across navigation actions.
- Keep the display on during a workout. If Android interrupts an active hang, prevent it from resuming unnoticed and show a clear state when the user returns.
- Show a two-second celebration when the plan reaches its end, including when users skip steps. Use static confetti with reduced motion and open the summary automatically. After an early end, save the workout as interrupted and return to the home screen. Count only successfully completed intervals as complete, excluding aborted and skipped intervals.

### History and Statistics

- Record workouts locally with their date, plan name, actual duration, completed exercises, repetitions, hang times, pocket type or depth, finger combination, grip technique, and added weight.
- Keep interrupted workouts in local data and show only completed workouts in History, the calendar, and statistics. Record skipped steps and preserve history even if a plan changes or is deleted.
- Provide a training calendar, chronological history, and a detail view for each workout. Leave date backgrounds transparent and distinguish selected dates and days with completed workouts.
- Show training frequency, cumulative hang time, workout duration, and trends in added weight by plan, pocket type or depth, and grip technique. Compare only equivalent grip and finger combinations. Time data does not directly measure strength.
- Preserve local data across restarts and app updates. Support JSON import and export for individual plans and for the complete collection of plans and training history. Use Android to pick, save, and share local files. Validate the format version and contents on import, require confirmation before overwriting existing data, and handle duplicates transparently. Import and export must work offline without an account or cloud service.

### Settings and Updates

- Use the NetworkCheck style for Settings and GitHub. Open About Crimp360 from the GitHub icon with version, author, license and repository link. Use shared dark dialogs with icons for app-owned prompts and menus.
- Give each Settings menu item a leading icon that matches its action.
- Show the current app version. Support launch checks, an update indicator on the GitHub icon, manual checks, and configurable automatic background updates over unmetered Wi-Fi.
- Verify the APK checksum and signing certificate before installing it. Ask for the install permission or confirmation when Android requires it. Defer background updates during workouts.
- Store the Stable or Beta update channel in Settings. Default to Stable. Beta also offers newer stable releases.
- Require Android CI for pull requests to `main` and automatically merge passing pull requests from this repository. Retest each resulting `main` commit before publishing a signed GitHub beta prerelease.
- Training and history work offline. Limit network access to designated features such as release checks and the GitHub link.

## Design

Use the NetworkCheck dark surfaces with an orange UI accent sampled from the model's suspension cord. Keep the 3D view prominent and the branding restrained. Use a neutral background, subdued colors, clear typography, and discreet overlaid controls. During workouts, show a large timer and make key controls easy to reach. Support phones and tablets in portrait and landscape. Avoid dashboards or animations that distract from the grip position.

### Mandatory UI Rules for Visual Simplicity

- Show only the text needed for the current task. Omit greetings, subtitles, introductions, promotional text, feature descriptions, and decorative text blocks.
- Use the **Crimp360** name and the carabiner logo sparingly. Keep branding subordinate to the content and omit embellishments.
- Avoid duplicate headings and labels. Use at most one screen title and only when it helps users orient themselves. Avoid repeating information across the header, cards, and content.
- Use familiar icons for functional actions such as play, pause, back, next, Settings, and GitHub in the NetworkCheck style. Use a short label when an icon is ambiguous. Omit visible labels for self-explanatory icons and retain accessibility labels. Omit decorative icons, emoji, illustrations, badges, and arbitrary symbols.
- Make the 3D model the main content and maximize the space for the model. Show controls where they are needed. Limit the workout view to the countdown, necessary status and grip information, progress, and controls, with each item shown once.
- Avoid unnecessary cards, nested containers, dividers, shadows, gradients, and other decoration. Use whitespace, subdued typography, and a clear visual hierarchy.
- Use compact fields with short labels and a live 3D preview in the editor. Show statistics with clear values, units, and necessary chart labels.
- Include explanations only for safety, errors, required decisions, or essential clarity, such as a required board adjustment. Keep them brief and contextual. Use additional help only when it is needed and avoid showing it permanently.
- Apply these rules to all screens and states, including settings, dialogs, empty states, history, and workout completion. Remove any text, icon, or container that users can do without while retaining orientation, usability, safety, and accessibility.

## Task Checklist

Work through the following tasks in order. Update each checkbox after completing and verifying the task. Make technical decisions independently, document meaningful decisions briefly, and keep specification work within this plan.

### 1 – Project Foundation

- [x] Review the reference repositories and identify reusable model and Android components.
- [x] Create a standalone Android project with its own app ID, build setup, and test structure.
- [x] Implement the base layout, navigation, and restrained branding.
- [x] Define and integrate the **Crimp360** app name and black carabiner icon on orange for the launcher and splash assets.
- [x] Transfer the Settings and GitHub menu bar from NetworkCheck.
- [x] Transfer automatic and manual release checks and secure APK installation, using a separate release configuration.

### 2 – 3D Model and Grips

- [x] Bundle the existing hangboard model locally and verify its rendering and existing animation on Android.
- [x] Implement an interactive 3D viewer with rotation, zoom, and suitable lighting.
- [x] Record and visually verify symmetrical grip pairs by pocket type or depth and required board position.
- [x] Highlight the selected grip surfaces in gold in the workout and editor.
- [x] Implement automatic camera moves and suitable views for two-handed exercises.
- [x] Structure the model and grip definitions to support additional hangboards later.

### 3 – Training Plans

- [x] Implement local storage and management of training plans.
- [x] Build an editor for exercise order, durations, repetitions, and added weight.
- [x] Provide simple shared controls for pocket type or depth, finger combination, and grip technique. Apply the selections automatically to both hands and update the 3D preview.
- [x] Add a preview, input validation, duration calculation, and an example plan.

### 4 – Workout Mode

- [x] Automate all workout phases with a reliable countdown.
- [x] Connect the 3D view, camera moves, and upcoming grip previews to the workout flow.
- [x] Implement pause, resume, back, next, skip, and end controls.
- [x] Implement the specified audio cues, with one short soft tone per second starting at three seconds and a longer tone at zero. Keep the display on and handle Android interruptions.
- [x] Implement workout completion and summarize the intervals actually completed.

### 5 – History

- [x] Persist workout results locally, including aborted workouts and skipped intervals.
- [x] Build the calendar, history list, and workout detail view.
- [x] Build progress statistics from recorded training data, including added weight and grip technique.
- [x] Implement JSON import and export for individual plans and for all plans and training history, including format validation and duplicate handling.
- [x] Test persistence after plan changes, app restarts, and app updates.

### 6 – Integration and Quality

- [x] Test the full flow from creating a plan to viewing its results in history.
- [x] Test the timer and controls when pausing, skipping, stepping back, and during app interruptions.
- [x] Verify the highlighted grip surfaces in both board positions.
- [x] Test JSON round trips, invalid files, duplicate handling, and preservation of existing data.
- [x] Verify rendering and performance on Android phones and tablets.
- [x] Check the affected flows for visual simplicity with a short Pixel 5 smoke test. Watch animations at normal speed and capture Pixel 5 screenshots where useful.
- [x] Verify that the logo, app name, and audio cues fit the restrained design.
- [x] Test offline operation and update integrity. Verify that updates preserve training data.
- [x] Present the app features with screenshots in the README and put build instructions in [the development guide](docs/DEVELOPMENT.md).
- [x] Prepare an installable APK and release build. Publish stable releases only after approval.

## Acceptance Criteria

A user can start **Crimp360** offline, create a custom plan, select the pocket type or depth, finger combination, grip technique, and added weight once per exercise, and save the plan. The model highlights the selected grips in gold. The user can run the entire plan automatically, read all grip positions, weights, and times clearly, and control the workout manually. The actual workout results appear in history. Users can export and import plans and history as JSON while offline. Plans and results persist after a restart. Updates follow the NetworkCheck reference. Additional hangboard models can be added without reimplementing the workout flow. All views use minimal text and avoid duplicate headings, decorative symbols, and unnecessary containers. The 3D view dominates the main and workout screens, with necessary information and controls easy to find.

## Assumptions and Open Details

- Version 1 requires shared symmetrical grip and finger settings, added weight, grip technique, and JSON import and export.
- The app name is **Crimp360**. Use English exclusively for app text, source code, comments, and documentation. Choose reasonable defaults for the minimum Android version, 3D technology, and navigation layout. The app is Android-only.
- Negative weight values for assistance and vibration are optional. Cloud sync, social features, and AI workout planning are outside the scope of version 1.
