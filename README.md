# ShadeSwitch

An LSPosed module (libxposed API 102) that improves switching between Notifications and Quick Settings
on One UI 9. Samsung's own panels, media player, clock and buttons stay in place.

## Settings

Open ShadeSwitch from LSPosed.

| Setting | What it does | Applies |
| --- | --- | --- |
| **Page overlap** | How much the two pages show through each other in a sideways swipe | Next swipe |
| **Vertical swipe** | Swipe down on the header to switch panels instead of sideways | After restarting SystemUI |
| **Hide Quick Settings row** | Removes the small tile row in Together style | After restarting SystemUI |

Page overlap has three positions and is disabled while Vertical swipe is on:

- **Slide** (default): no overlap. Full-width pages move side by side.
- **Reduced**: Samsung's short movement, with the fades timed so only one page is readable.
- **Stock**: Samsung's own movement and fades.

## Install

1. Disable the separate GlassUI module if you use it.
2. Install the signed `app-release.apk` from the branch's latest **Build APKs** run.
3. Enable ShadeSwitch for SystemUI in LSPosed and restart SystemUI.

To roll back, install an earlier signed build. Android needs the newer one uninstalled first, which
also clears the module's settings.

## How it works

- Samsung handles the gesture, the release decision, timing and panel state. ShadeSwitch draws each
  frame directly from Samsung's progress, with no springs or extra frame loop.
- `HorizontalPanelTransitionHooks` runs one swipe session. `PanelStyle` holds the three animations.
- `QsSceneKeeper` keeps Quick Settings built while the shade is open.
  See [docs/SCENE-RETENTION.md](docs/SCENE-RETENTION.md).
- Every hook is resolved once. A mismatch is logged and Samsung's behaviour stays. The optimisations
  are independent, so one can be unavailable without losing the animation.

Checked against the SystemUI recorded in `docs/systemui-hook-contracts.json`; other firmware is
unverified.

## Checking it works

The LSPosed log should show, after restarting SystemUI:

- `Horizontal panel animation hooks installed`
- `Quick Settings scene keeper installed`
- `Quick Settings position coalescer installed`
- `Native transition constraint coalescer installed`
- `Native QS animator fan-out coalescer installed`
- `Animation style: slide` (`one_ui` is Reduced, `stock` is Stock)

Perfetto traces that include SystemUI's app trace sections show `ShadeSwitch:start`,
`ShadeSwitch:frame`, `ShadeSwitch:settle` and `ShadeSwitch:prepareQs`.

## Build

```
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
python3 scripts/verify-dex-contracts.py classes*.dex   # dex files from your SystemUI.apk
```
