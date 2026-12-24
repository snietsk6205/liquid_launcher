# Liquid Launcher 0.19.0: smoothness, the Slices picker done right, settings for everything (brief for the next session)

Continue Liquid Launcher (repo `snietsk6205/liquid_launcher`). Start from branch **`redesign/liquid` at 0.18.0**
(released 2026-12-17, build 172, commit `3e0d1b9`; `main` is older). Target: **0.19.0**, shipped as **one version**
with a report at the end. New decisions start at **D230**.

My phone: HONOR 90 Lite (CRT-NX1), MagicOS, Android 15 (API 35), 1080 × 2388, 60/90 Hz, no root.

**Before you write any code, ask me your questions** (one batch). After that I am not watching: when unsure, take the
most sensible choice, write it in `DECISIONS.md`, and list it in the report.

## Read first (max 15 minutes)
- `docs/OPUS_LOG.md` Entries 23–24, `DECISIONS.md` D221–D229, `CHANGELOG.md` 0.18.0, `THIRD_PARTY.md`.
- The settings system: `core/settings/.../LauncherSettings.kt` (every setting declared once, in `all` and a
  section), `SettingsMap.kt` (which page and tab: Layout / Look / Behaviour / More), `feature/settings/.../Pages.kt`
  (editors and live previews), `SettingsPreviews` hooks set in `app/.../LauncherApp.kt`.
- The Slices picker: `feature/home/.../SlicesPicker.kt`, `SliceStrip.kt`, the Design lab's size sliders in
  `LabSlices.kt` (`SliceSizes`).
- Animations: `AnimationPoses.kt`, `Animations.kt` (`drawerArrivalMs`, `MotionClock`), `AnimationTiles.kt`,
  `feature/settings/.../AnimationsEditor.kt`.
- Icons: `core/data/.../IconPacks.kt` (appfilter, iconback/iconmask/iconupon/scale), `IconShapes`, `AppsRepository.kt`.
- The frame meter: `app/.../FrameMeter.kt` ("Frames:" lines in the debug log, per screen).
- WM Keyboard's settings, to match their depth: github.com/wasi-master/wmkeyboard (MIT), its settings screens and
  `AnimationSettings.kt`.

## Rules that still hold (from the redesign brief)
- Don't break what works: the hidden widget trick (Med HQ), the Liquid Vault integration, existing settings and data
  sources, and what each Study-sheet action does today.
- Leave my data alone: no new network permissions; never write to my Google Calendar, Drive or Gmail.
- Every library and every piece of ported code goes in `THIRD_PARTY.md` with its licence and copyright line; check
  each ported file's header.
- Accessibility: touch targets of at least 48 dp; content descriptions on icon-only buttons; text contrast of at least
  4.5:1 over glass, with a darker tint behind text when the wallpaper is bright.
- Springs and motion that follow the finger; every new choice is a setting with a live preview, declared once.

## How we work
- A local build works in the cloud container: `./gradlew -q --continue testDebugUnitTest :app:assembleRelease`.
  CI runs the emulator tests: put `[smoke]` in a commit message to run them, `[release]` to publish. Never push while
  a release run is going (it cancels it). The 11b library check is flaky on a slow emulator; re-run only the failed
  job (`gh api -X POST repos/snietsk6205/liquid_launcher/actions/runs/<id>/rerun-failed-jobs`).
- Signing is set up: the four `SIGNING_*` secrets are in the repo (checked with keytool); CI signs with my Liquid Vault
  key through key rotation.
- Measure before and after. The emulator's frame numbers only compare builds with each other, never with the phone.
- Update `CHANGELOG.md`, `DECISIONS.md`, `docs/OPUS_LOG.md` and `THIRD_PARTY.md` as you go.

## The work, in this order
Each step is a gate: finish it, build, test, note it in the log, then go on. If time runs out, stop between steps.

### 1. Smoothness first (measure, then fix)
My debug log from 0.18.0 (material LETTERPRESS (PAPER), frost blur 5, 90 Hz):

| Screen | Late frames | Average frame | Notes |
|---|---|---|---|
| Home | 30–46 % | 42–65 ms | `sync` 13–19 ms, GPU 9–20 ms, worst 325 ms |
| Drawer, letter area | 30–37 % | 42–51 ms | input and composing 3.5–6 ms |
| Drawer | 7–25 % | 32–45 ms | |
| Search | 5–17 % | 23–36 ms | |
| Wallpaper switch | | | longest frame 67–156 ms "getting the new picture ready"; 257 ms in the transition once |
| Sand transition | | 18–23 ms | thinned itself to one grain in four |

At 90 Hz a frame has 11 ms. `sync` that high usually means textures uploaded every frame (a bitmap redrawn or
re-created per frame, a layer invalidated, the letterpress/paper material, the frost blur). Find the real causes with
the frame meter's breakdown and the `FrameCost` labels, fix the biggest ones, and report before/after per screen.

### 2. Restart timer (my point 8)
A setting to restart the launcher regularly: off (default) / every 6, 12 or 24 h / every night at a time I choose.
Only while the screen is off and the launcher is not in front, never during a transition or while something is open.
Nothing must be lost (state is saved), and the redirect's accessibility service must come back by itself: check it
does on Android 15 and say so in the log. Log each restart ("restart: …").

### 3. The Slices picker, done right (my points 1–4)
What I see now (screenshots):
- The colour chips (All, Red, Orange, Yellow, Green…) sit at the top, with their names.
- Tapping the middle wallpaper opens a sheet: Apply to (Home / Lock / Both), Transition (Random, Liquid, Ripple, …),
  Speed (Fast / Standard / Slow), Apply. The sheet's dark purple text over light blurred glass is hard to read: it
  fails the 4.5:1 rule.
- Behind the slices there is a large blurred copy of the wallpaper.
- The Design lab (Settings › Diagnostics) has sliders for Slice height (55 % of the screen), Collapsed width (64 dp),
  Open width (70 %), Skew (24 dp), Spacing (0 dp), but the real picker has none.

What I want:
1. **Colour filter at the bottom**, as colour dots only (no "Orange", "Red" names), styled like every other button
   by the Theme lab (same glass, shape, accent).
2. **A round settings button at the bottom right** (a round glass button with a gear, like Obsidian's floating
   button). It opens the picker's controls: everything the Design lab has, plus the strip's position (x and y),
   curve and wobble, and what the apply sheet had (Home/Lock/Both, transition, speed). These are real settings: they
   are saved, also shown in Settings › Wallpaper, with a live preview.
3. **Tap a wallpaper = it changes at once, with a transition.** Which transition comes from a setting (in the gear
   panel and in Settings): one fixed transition / my own list played in order / my list shuffled / random from all.
   I pick the list's transitions myself. **Long press = adjust and position it** (the existing Place step: move,
   zoom), then apply.
4. **The blur behind the picker is off by default** (a setting, with its strength and dim, if I want it back).

### 4. Settings for everything (my point 7)
I told you before: everything must be controllable in Settings, as detailed as WM Keyboard's. Today Settings ›
Wallpaper › Look has one setting. For each area below, turn every number that the code fixes (sizes, positions, speeds,
curves, colours, blur, thickness, spacing) into a setting with a live preview, grouped like WM Keyboard's pages. Keep
the current look as the default.

- **Wallpaper picker**: covered in step 3.
- **Drawer and animations** (my point 6): the drawer's app animations are far too fast: today the whole motion is
  done by the time the drawer is 94 % open (`drawerArrivalMs`). Make the default slower, and add how much of the swipe
  the motion takes, the stagger between apps, the curve, and the same for tab changes. Also the grid: columns,
  spacing, label size and lines.
- **Icons**: thin line packs (Arcticons) are nearly invisible on my wallpaper: add line thickness (thicken the icon's
  shape, not just scale it), colour/tint, shadow or outline, and size. Packs whose icons have a background look like
  hard squares with no way to change them: apply the launcher's icon shape (and corner radius) to icon-pack icons
  too, with a background plate option (none / shape / glass). Per-app overrides keep working.
- **Home screen and glass**: clock (size, font weight, colour, position), date line, the event line, the pill, the
  dock/grid, and the glass (thickness, tint, blur, edge light).

If one area can't be finished, finish the others and say what is left.

## Not in this session
- The minimal Study sheet: a separate session.
- Settings depth for search, folders, widgets and the calendar: list what they would need in the report, for later.

## At the end
Release **0.19.0** (`[release]` commit, all checks green), send me the APK, and write a report:
- dropped frames per screen, before (the table above) and after, on the emulator, with what I should measure on the
  phone;
- APK size change;
- every setting added (key, default, where it is);
- what was not done and why, and the questions for me.
