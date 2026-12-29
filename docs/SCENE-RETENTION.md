# Keeping Quick Settings built

## Cause

In the 3.0 baseline trace, frames over 16 ms came from the frame where Quick Settings appears. The
scene is not disposed when Notifications settles. Samsung's `QuickSettingSceneViewModel` computes

    isPresenting = (!collapsed && slideFraction < 1) || debug

and settling writes `slideFraction = 1`. Every tile then releases its icon and recomposes to an empty
slot. The next swipe turns the value back on, and all tiles rebuild in one frame.

## Why not hold the slide fraction

The same fraction drives media seek-bar polling, the back gesture, shade touch interception and the
audio eraser. Keeping it below 1 while Notifications is showing would make those behave as if Quick
Settings were on screen. Only the `isPresenting` result is overridden, and never while the shade is
collapsed.

## What still runs while hidden

Samsung makes the Quick Settings root invisible on the Notifications panel, so it takes no touches and
TalkBack does not read it. `isPresenting` also starts:

- **the media waveform**, which re-posts itself every frame while music plays. ShadeSwitch parks it
  while the page is hidden and resumes it when a swipe starts. Without this hook, the scene is not
  held;
- **long tile labels**, which scroll at most three times and then stop.

## First swipe

Once the shade is fully open, unlocked, untouched and has stopped drawing, the scene is prepared
once. If something keeps drawing, such as a media animation, it waits up to 1.5 s without touches.

## Released when

The shade collapses, the screen turns off, the configuration changes, the split panel is disabled, or
a hook fails.

## Not verified on a phone

- That the `EditableContainer` position callback is what recomposes on each swipe frame. This is
  inferred from the trace and the code.
- All timings.
