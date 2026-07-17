# TestTiles

Two custom Quick Settings tiles for Android. No activities, no UI — the entire app is
tile services you add to the QS panel.

| Tile | What it does |
|------|--------------|
| **Sound** | Cycles ringer mode: Normal → Vibrate → Silent+DND → Normal (silent step only if the app has DND access; without it, Vibrate cycles back to Normal) |
| **Brightness** | Cycles screen brightness: Low (~10%) → Med (~50%) → High (100%), kicking the device out of auto-brightness first |

## How it's put together

```
service/
├── BaseTileService.kt               shared TileService logging boilerplate
├── QuickSettingsSoundService.kt     sound tile — decides the target mode, delegates the change
├── RingerModeService.kt             short-lived FGS that actually applies the ringer change
├── QuickSettingsBrightnessService.kt brightness tile — reads/writes SCREEN_BRIGHTNESS
└── BrightnessUtils.kt               AOSP-derived gamma ↔ linear brightness conversion
```

Required grants (no in-app flow for these yet — see TODO):

- **WRITE_SETTINGS** — brightness tile. Grant via *Settings → Apps → Special app access →
  Modify system settings*, or `adb shell appops set com.prismsoft.testtiles WRITE_SETTINGS allow`.
- **Notification policy (DND) access** — sound tile's Silent step. *Settings → Apps → Special
  app access → Do Not Disturb access*, or `adb shell cmd notification allow_dnd com.prismsoft.testtiles`.

## The two hard-won lessons (read before touching anything)

### 1. Android 17 silently ignores ringer/volume changes from tiles

Android 17's [background audio hardening](https://developer.android.com/about/versions/17/changes/bg-audio)
makes `setRingerMode()` and all volume APIs **no-ops** — no exception, no error — unless the
app has a visible activity or a running foreground service. This applies to **all** apps
regardless of targetSdk. A bound TileService counts as neither, so the sound tile just
stopped working after the OS update. Audio playback from the background is *silenced* by the
same mechanism, which is why the "ding" feedback lives in the FGS too.

**The fix (current design):** the tile's `onClick` computes the target mode and starts
`RingerModeService`, a foreground service that applies the change, plays the feedback, and
stops itself ~1.5s later. Tile taps put the app on a 15-second temp allowlist for FGS starts
(`tempAllowListReason:<tile onclick>` in the ActivityManager log), so this works with the
shade still open. Don't "simplify" this back into the tile service — it will silently break.

Debugging tips if it regresses:

- Look for `AS.HardeningEnforcer: AudioHardening ... ignored` in logcat.
  `level: partial` = no FGS was running; `level: full` = FGS running but lacks
  while-in-use capability (matters once targetSdk ≥ 37).
- `adb shell cmd audio set-enable-hardening throw` makes the silent failures throw loudly.

### 2. Screen brightness is stored linear, but perception is gamma

`Settings.System.SCREEN_BRIGHTNESS` (1–255) is roughly linear in light output, but the system
slider — and human perception — follow a gamma curve (AOSP uses the HLG transfer function).
That's why raw 22 ≈ the 50% slider position and raw 128 looks nearly maxed. The magic-number
era of this file (`in 0..3`, `12 == 50%?? makes no fucking sense`) was correct empirical
observation of this curve.

`BrightnessUtils` is the AOSP conversion, and it only works because of three subtle fixes —
each of these silently broke the math when wrong:

1. `MathUtils.norm(Int, Int, Int)` must divide as **Float** (integer division returned 0 for
   every input, flattening all conversions).
2. `MathUtils.log` must be **natural log** (`ln`), not `log10` — the HLG constants assume ln.
3. `convertGammaToLinear` must constrain HLG output to [0, 12] and **divide by 12** before
   lerping onto the setting range.

Sanity anchor for the round-trip (min=1, max=255): raw 2 ≈ 11%, raw 22 ≈ 50%, raw 255 = 100%.

## Testing from the command line

adb isn't on PATH here — use `~/Library/Android/sdk/platform-tools/adb`.

```bash
ADB=~/Library/Android/sdk/platform-tools/adb

# Build + install
./gradlew assembleDebug && $ADB install -r app/build/outputs/apk/debug/app-debug.apk

# Tap a tile without touching the phone (panel must be open for clicks to land)
$ADB shell cmd statusbar expand-settings
$ADB shell cmd statusbar click-tile com.prismsoft.testtiles/.service.QuickSettingsSoundService
$ADB shell cmd statusbar click-tile com.prismsoft.testtiles/.service.QuickSettingsBrightnessService
$ADB shell cmd statusbar collapse

# Authoritative ringer state ("settings get global mode_ringer" lags and only shows internal mode)
$ADB shell "dumpsys audio | grep -A3 '^Ringer mode:'"

# Brightness raw value
$ADB shell settings get system screen_brightness
```

Note: right after a reinstall the first tile tap can be dropped while SystemUI rebinds the
service — tap twice before concluding something is broken.

## TODO (next session)

- [ ] **Commit the current work** — the Android 17 fix, the gamma math fixes, and this README
      are uncommitted as of 2026-07-17.
- [ ] **Permission onboarding**: tapping a tile without WRITE_SETTINGS / DND access currently
      does nothing. Add a tiny transparent activity (launched via `startActivityAndCollapse`)
      that fires `ACTION_MANAGE_WRITE_SETTINGS` / `ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`.
- [ ] **Modernize dependencies**: core-ktx 1.7.0 / appcompat 1.4.1 / Java 8 target are
      2022-era; targetSdk is 33. When bumping targetSdk to 34+, declare the FGS type properly;
      at 37+ the FGS also needs while-in-use capability for the audio hardening.
- [ ] **Delete the template tests** (`ExampleUnitTest` / `ExampleInstrumentedTest`) or replace
      with real ones — `BrightnessUtils` round-trip is an easy, worthwhile unit test.
- [ ] Maybe: long-press action on tiles (`ACTION_QS_TILE_PREFERENCES`) for a settings screen.
- [ ] Check the yearly ["Behavior changes: all apps"](https://developer.android.com/about/versions)
      page when a new Android major lands — that's the class of change that broke the sound
      tile, and it won't email you about itself.
