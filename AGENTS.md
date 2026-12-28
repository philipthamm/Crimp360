# Crimp360 repository instructions

- Read `PLAN.md` before implementing. It is the authoritative requirements and task checklist.
- Work through the requested tasks in dependency order. Implement working features rather than expanding specifications. Update each checkbox only after implementation and verification.
- Make reasonable technical decisions independently; document only meaningful decisions and blockers. Do not introduce a separate spec-driven workflow.
- Use English exclusively for app text, source code, identifiers, comments, commit messages, and documentation.
- Build Android only; keep workouts, settings and history local and usable offline.
- The repository owner has approved including the Training Board and Grip Block models, their materials, previews and animations in this public repository and the app. Reuse the NetworkCheck UI and update implementation where permitted. Verify rights before publishing other assets from private repositories. Never commit secrets or signing keys.
- Keep the UI extremely clean: no duplicate headings, redundant text, decorative symbols, unnecessary cards or explanatory blocks. Prioritize the full-screen 3D model, clear timer and essential controls. Preserve accessibility and necessary safety/error messages.
- Highlight symmetric grips in gold on the 3D model. Keep one shared grip, finger and technique configuration per exercise.
- Countdown audio: short pleasant tones at 3, 2 and 1 seconds, then a longer tone at zero; no shrill sounds.
- Test timer transitions, manual controls, persistence, JSON round trips and update integrity.
- Use only a Pixel 5-sized Android emulator for device tests and screenshots. Keep device checks to a short smoke test of the affected flow. Watch animations at normal speed. Capture screenshots when they help review a change or update the README.
- Never mark unverified work complete. Report actual test results and blockers. CI publishes beta APKs after successful checks on `main`. Stable APK releases require the owner's approval.
- For an explicit release request, prepare the release assets as needed and publish the release directly on GitHub. Skip emulator tests and do not wait for CI. End the release task once publication on GitHub is confirmed.
