# Crimp360 repository instructions

- Read `PLAN.md` before implementing. It is the authoritative requirements and task checklist.
- Work through the requested tasks in dependency order. Implement working features rather than expanding specifications. Update each checkbox only after implementation and verification.
- Make reasonable technical decisions independently; document only meaningful decisions and blockers. Do not introduce a separate spec-driven workflow.
- Use English for source code, identifiers, comments, commit messages and new repository documentation. Preserve the existing German implementation plan. App language remains a product decision.
- Build Android only; keep workouts, settings and history local and usable offline.
- Reuse the referenced hangboard assets and NetworkCheck UI/update implementation where permitted. Verify rights before publishing assets from private repositories; never commit secrets or signing keys.
- Keep the UI extremely clean: no duplicate headings, redundant text, decorative symbols, unnecessary cards or explanatory blocks. Prioritize the full-screen 3D model, clear timer and essential controls. Preserve accessibility and necessary safety/error messages.
- Use symmetric hand positioning, with one shared grip, finger and technique configuration per exercise.
- Countdown audio: short pleasant tones at 3, 2 and 1 seconds, then a longer tone at zero; no shrill sounds.
- Test timer transitions, manual controls, persistence, JSON round trips and update integrity. Inspect screenshots of all affected UI states and update the README with actual screenshots when available.
- Never mark unverified work complete. Report actual test results and blockers. Do not publish APK releases without approval.
