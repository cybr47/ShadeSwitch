# Changelog

## v3-dual-motion — 3.1.0

- The animation choice is now a slider, **Slide – Reduced – Stock**, with one live preview.
- New **Stock** position with Samsung's own movement and fades, drawn by ShadeSwitch so the
  performance work still applies. Quick Settings' own header buttons fade with their page instead of
  slightly later.
- **Reduced** is what 3.0 called One UI. That choice is kept.
- Quick Settings is prepared again after a rotation with the shade open, not on the next swipe.

## v3-dual-motion — 3.0.0

**Smoother swipes**
- The 40.6 ms worst frame came from Quick Settings rebuilding every tile at once. Samsung's scene is
  not destroyed when the panel hides, but `isPresenting` turns false, so each tile drops its icon and
  the next swipe rebuilds them all. That value now stays true while the shade is open and unlocked.
- After the shade opens and goes still, Quick Settings is prepared for the first swipe.
- Released when the shade closes, the screen turns off, the configuration or panel mode changes, or a
  hook fails. The media waveform's 120 Hz loop is parked while its page is hidden.
- The end of a swipe writes each view once and skips Samsung's immediate repeat of the same work.
- Quick Settings no longer stores its window position, and recomposes, on every swipe frame.
- Views and setters are resolved once per swipe. Unused motion maths is gone.

**Two animations**
- Slide (default) keeps its movement, fade and finger tracking.
- One UI uses Samsung's short travel with a retimed crossfade.
- A new choice applies on the next swipe.

**Settings**
- New plain screen: true black in dark mode, dynamic colours, animated switches and live previews.
- Existing settings are kept. Unknown animation values fall back to Slide.

**Fixes**
- A swipe with no usable width now ends properly instead of leaving later events suppressed.
- A failing hook now restores the Quick Settings slide fraction as well as the views.

None of the performance changes have been measured on a phone yet.

## v2-glass-fade-eventperf — scoped QS animator callback deduplication

- Based on the 6.82% jank `v2-glass-fade-constraints` experiment, with identical fade and native pages.
- Avoid repeated per-fraction Java Stream fan-out in Samsung's QS animator manager when `state` and `enabled` are unchanged during an already-owned horizontal slide.
- Preserve initial, enabled-changing, final, disabled, and non-horizontal transitions; add regression tests and runtime skipped-event counters.
- Keep the existing layout-constraint coalescer intact; no additional drawing, Compose, or media hooks.
- Performance goal: approach GlassUI's 5.08% reference, but **not claimed or proven** until on-device measurements.


## v2-glass-fade-constraints — source-verified native layout optimization

- Based on the visually preferred `v2-glass-fade`; excludes the later `fcc6466` hot-path experiment.
- Inspect actual One UI 9 SystemUI.apk SHA-256 `81a9e975…`:
  the Samsung split helper dispatches a transition event for each drag fraction,
  and one listener posts `ConstraintSet.clone/applyTo` despite never reading the fraction.
- Add an **optional, narrowly scoped listener hook** to forward the first transition event,
  then skip duplicate transient events for that listener only while a horizontal swipe is active.
- Never drop discrete completion, vertical/normal, configuration, layout, media, notification
  blur, Compose or other event listeners.
- Log capped per-gesture skipped rebuild counts, test exact pass-through/reset semantics.
- No new animation curve, layer promotion, spring or view modification.
- Effect on FPS / first-open responsiveness is unverified until on-device trace.

## v2-glass-fade — fade without bounce

- Native full-width horizontal panel slide and GlassUI crossfade; no spring bounce.
