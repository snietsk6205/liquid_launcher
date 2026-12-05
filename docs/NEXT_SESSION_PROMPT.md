# Liquid Launcher: wallpaper library, videos and the keyboard picture (brief for the next session)

> Status: handled by the session of 2026-12-04 to 12-05 (branch `ccr-fb1692aa-5r879i`, from main at 0.16.1): all four
> steps done and released as 0.17.0 (D217 to D220). One change from the brief: Android refuses a `.nomedia` in Pictures,
> so "Hidden from galleries" is a hidden folder, Pictures/.Liquid Launcher, which WM Keyboard can read only with All
> files access (D220). 4b is a plan: `docs/KEYBOARD_PICTURES_BY_URI.md`. What was done, the step 2 timings, the phone
> tests and the questions are in `docs/OPUS_LOG.md`, Entry 21. The newest code is on that branch, not on `main`.

Continue Liquid Launcher (repo `snietsk6205/liquid_launcher`). Start from `main` at 0.16.1 (2026-12-02). Work on the
branch this session gives you. Target: **0.17.0**. New decisions start at **D217**.

My phone: HONOR 90 Lite (MagicOS, no root). I no longer use Insular: my work profile is now run by my own app,
**Liquid Vault** (`dev.liquid.vault`, repo `snietsk6205/liquid_vault`), which replaces it.

This session covers three problems I hit with 0.16.x, in the order below. Each step is a gate: finish it, typecheck,
note it in the log, then go to the next. If time runs out, stop at the end of a step, never in the middle of one.

## Read before coding (max 15 minutes)
- `docs/FABLE_LOG.md` and `docs/OPUS_LOG.md`, last sections: what exists and the known limits.
- `DECISIONS.md` D180 (keyboard picture), D198 (collections), D202 (layout's own wallpaper and collection),
  D205 (Island/Insular, linked folders, "+ Files"), D206 (saved copies), D207 (video wallpapers).
- `CHANGELOG.md` 0.16.0 and 0.16.1.
- In the Vault repo (read only): `docs/PLAN.md` "Phase 5 — Launcher integration", and the `bridge.vault` /
  `bridge.personal` providers in `app/src/main/AndroidManifest.xml` and `app/src/main/kotlin/dev/liquid/vault/bridge/`.
- `tools/typecheck/README.md`: run `fetch.sh` once, then `tc.sh` and `ut.sh` after every change.

## How we work (unchanged)
- No local Android build: every compile check is a CI run. The in-app updater reads GitHub's "latest release".
- No approvals: I am not watching. When unsure, take the most sensible choice, write it in `DECISIONS.md`, and put
  anything you need me to answer under "Questions for Med" in the log.
- Every change in `CHANGELOG.md` (Added / Changed / Removed / Fixed), in plain words.
- Log every step of the new code paths with `DebugLog` (with timings for step 2), so my next debug log shows them.
- Write in `TESTING`-style steps what I should try on the phone for each step.

---

## Step 1 — Quick fixes in the library (small, do first)

### 1a. Videos from "+ Photos"
`MainActivity.kt`, `pickImages` (around line 181) launches `PickMultipleVisualMedia` with `PickVisualMedia.ImageOnly`,
so the library's "+ Photos" can never pick a video or GIF. Only "+ Files" (`OpenMultipleDocuments`, `image/*`,
`video/*`) can, which is why I had to go through the gallery.
- Switch the library's picker to `PickVisualMedia.ImageAndVideo`.
- Route its results through `controller.importAny()` (as `addFiles()` does), not `data.wallpapers.importUri()`, so a
  video gets its `VideoSpec`, poster and the re-encode question.
- Keep `ImageOnly` for the other callers of `pickImage` (Theme Lab stickers, the pill picture, etc.): add a separate
  callback or a parameter rather than changing all of them.
- In the grid: a small ▶ badge on `LibraryThumb` when `item.video != null` (and "GIF" for `kind == "animated"`).
- In the sort/filter card: a "Videos" filter next to the shape filter.

### 1b. Importing must not jump to All
`WallpaperStudio.kt`, `addPhotos()` (≈ line 612) and `addFiles()` (≈ line 628) both set `state.tab = "all"`.
- Stay on the tab I was on.
- If that tab is a collection (`col:<id>`), add the imported pictures to it (`data.wallpapers.addToCollection`).
- If it is Recent or Favourites and the current layout has its own collection (`LayoutsOwnCollection`), add them to
  the layout's collection; for Favourites, also make them favourites.
- Notice: "3 pictures added to "test"" (not only a toast for more than one).

**Gate:** typecheck, CI green, changelog lines written.

---

## Step 2 — The lag going from a video to a picture

What I see: with a video wallpaper on, picking a still picture freezes the screen for a moment before it changes.

Likely cause (check it with timings in the log before fixing): `VideoLayer.kt` builds the `ExoPlayer` inside the
composable (`remember(file) { ExoPlayer.Builder(context).build() }`, ≈ line 146) and releases it in
`DisposableEffect(player) { onDispose { player.release() } }` on the main thread. `release()` waits for the decoder to
shut down, at exactly the moment the new picture should appear. The `TextureView` is torn down in the same frame.

What to do:
1. **Measure first:** log the time of the pick, of `player.release()` start/end, of the new picture's decode, and of
   the first frame drawn with it. Also log the switch away from `LiquidVideoWallpaperService` when the video was in
   "system" mode (the phone's own wallpaper changing can be the slow part; make sure nothing of it runs on the main
   thread).
2. **Give the player its own thread:** build it with `setLooper()` on a `HandlerThread` owned by the video layer, so
   `release()` blocks that thread, not the screen.
3. **Change the order of the switch:** decode the new picture first → fade it in over the video (use the existing
   transition in `WallpaperTransitions.kt`) → pause the video → release the player only after the fade ends.
4. If one player can be kept and re-used (`setMediaItem` on the next video, `stop()` + `clearVideoSurface()` on a
   still picture), prefer that over build/release each time. Write the choice as a decision.
5. Same check for GIF / animated WebP (`AnimatedWallpaper`, `AnimatedImageDrawable`): stop it before the swap.

**Gate:** in the log, the time from pick to new picture on screen, before and after. Target: no frame longer than
~100 ms on my phone; say in the log what you measured if you could (and what I should measure if not).

---

## Step 3 — A clearer wallpaper library, Insular out, the Vault in

### What is wrong now (see my screenshot of 0.16.1)
- One scrolling chip row holds everything: collections, then linked folders, then "+ Collection", "+ Folder", then
  "Insular's pictures?" (`WallpaperStudio.kt` ≈ lines 1170–1190). My collections "test", "p", "t", "colourize",
  "blue"… and my folders look the same; I cannot tell which is which, nor which one belongs to the layout I am in.
- "+ Photos" and "+ Files" take half of the first row of the grid.
- Island/Insular things I no longer need.

### The new structure
1. **Row 1, sources (segmented control, same style as the Pictures / Blur and dim / Automatic tabs):**
   `Library · Folders · Vault`.
2. **Row 2, the lists of that source:**
   - Library: Recent, Favourites, All, then my collections (the sort and Select buttons stay at the end).
   - Folders: my linked phone folders, then "+ Folder".
   - Vault: the Vault folders I linked, then "+ Vault folder".
3. **The current layout's set comes first, marked:** whatever the layout uses (a collection, a folder or a Vault
   folder) is the first chip of its row with a distinct mark (an icon such as a small layout icon, or an outline) and
   its name, e.g. "test · this layout". The library opens on it when it has pictures (as D202 does today).
4. **One "+" tile** in the grid instead of two, opening a small menu: *Photos & videos · Files · Link a folder ·
   Vault folder*. "+ Collection" moves into that menu too, or into the collections row's end.
5. **Hold a chip** (collection, folder or Vault folder) → its menu, which now always has "Use for the layout
   "<name>"" (and "Stop using for this layout").

### A layout's wallpaper source
- A layout can take its pictures from **one source**: a collection, a phone folder, or a Vault folder. Today
  `Layout` has both `collection` and `folders` (`core/data/.../Layouts.kt` ≈ lines 33–35); fold them into one clear
  "source" (keep reading the old fields for my existing layouts: migrate, never lose them).
- Automatic changes (the Automatic tab) for that layout rotate through its source.
- The same choice is in Settings › Wallpaper and layouts, on the layout's page: "Wallpapers from: …".

### Vault folders
- Today, without any API: the Vault's providers already show "Liquid Vault" places in Android's file picker. "+ Vault
  folder" opens the folder picker (`OpenDocumentTree`) and links the folder with a flag `vault = true` (in place of
  `island`). Take the persistable permission as linked folders do now.
- When the Vault is paused or locked, its folders cannot be read: show the saved copies (D206) as today, and a short
  line "Vault paused" on the chip instead of "(Island)".
- Leave a clear seam for Vault Phase 5 (signature-permission API: list Vault folders and read them without the
  picker); do not build the API in this session. Write in the log what the launcher will need from it.

### Remove Island / Insular
Remove: `IslandEditor.kt`, the "Island and Insular" entries in `SettingsMap.kt` (≈ lines 272, 370), the
"<app>'s pictures?" chip and the Island help dialog in `WallpaperStudio.kt` (≈ lines 1085, 1188), the "(Island)"
labels, Island mentions in `LauncherSettings.kt` keywords, and `IslandProfile.kt` if nothing else needs it.
Keep `ProfileUris.kt` (work-profile URIs) if the Vault's folders need it; rename "island" to "work profile" /
"vault" in code where it stays. My existing linked folders marked `island` must keep working (become `vault`).

**Gate:** typecheck, CI green, changelog, and the TESTING steps: my layouts keep their wallpapers and collections
after the update; linking a Vault folder works; giving a layout a Vault folder works; pausing the Vault falls back
to the saved copies.

---

## Step 4 — The keyboard pictures in my gallery

What I see: every wallpaper change puts `keyboard-wallpaper-1.jpg` / `-2.jpg` in my gallery.

Why (D180, `feature/settings/.../KeyboardWallpaper.kt`): the picture is written through MediaStore to
**Pictures/Liquid Launcher**, because WM Keyboard reads its theme background from a file path and on Android 13+ it
may only read pictures MediaStore has indexed as images. Gallery apps read the same index.

### 4a. Now (in this release)
- A setting under Settings › Keyboard: **"Where the keyboard's pictures go"**: `Pictures/Liquid Launcher` (as now,
  shown in galleries) / `Hidden from galleries` (same folder with a `.nomedia` file) / `Another folder…` (a sub-folder
  name of Pictures I type).
- **Test before trusting `.nomedia`:** on some Android versions it also hides the files from apps holding "Photos"
  (WM Keyboard). After writing, keep the existing check (`actual` path vs `path(slot)`) and add one: ask WM Keyboard
  for its answer to SET_THEME, and if it could not load the background, log it, tell me in a notice, and fall back to
  the visible folder. Write the result on my phone as a question for me to check in the TESTING steps.
- Moving folders: delete the old pictures (the launcher's own MediaStore rows) so no copies stay behind.

### 4b. Later (write the plan, do not build)
- **By URI instead of path:** the theme file already carries the key textures inside it; only the background is a
  path. If WM Keyboard's SET_THEME could take a `content://` URI with a read grant (`FileProvider` +
  `FLAG_GRANT_READ_URI_PERMISSION`, or `grantUriPermission` to `WmKeyboard.PACKAGE`), the picture could stay in the
  launcher's private files: nothing in Pictures, and WM Keyboard no longer needs "Photos". Write what WM Keyboard
  would need to accept, as a short spec in `docs/` (I may change WM Keyboard or ask for it).
- **Through the Vault (Phase 5):** a private folder the Vault shares only with WM Keyboard. Note it as an option
  in the log; it depends on 4b's answer too.

**Gate:** typecheck, CI green, changelog, TESTING steps (change the wallpaper three times with each choice; check the
gallery and the keyboard each time).

---

## At the end
- Release 0.17.0 if all four steps are done; otherwise release what is done, as 0.16.2 if only steps 1–2.
- Update `docs/FABLE_LOG.md` (or `OPUS_LOG.md`, whichever you are) with: what was done, what was not and why,
  timings from step 2, and "Questions for Med".
- Update this file's top with a short status line, like the earlier briefs.
