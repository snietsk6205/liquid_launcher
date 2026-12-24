# Keyboard pictures without the gallery: a plan (0.17.0, step 4b)

Status: plan only, nothing built. Written for the session that builds it, and for WM Keyboard's side.

## Today (D180, D189, D220)

At every wallpaper change the launcher cuts the part of the wallpaper behind the keys and writes it as
`keyboard-wallpaper-1.jpg` / `-2.jpg` through MediaStore (`KeyboardWallpaper.write`). Each of WM Keyboard's two
themes ("Liquid wallpaper 1" and "2") holds the picture's **file path** in `backgroundImage`; WM Keyboard opens that
path with its Photos permission. Because the file is a photo in shared storage, galleries show it. 0.17.0 lets Med
choose the folder, or hide it in Pictures/.Liquid Launcher (D220). Hiding cannot be done for galleries alone: Android
lists only photos to apps, galleries and WM Keyboard alike, and a picture in a hidden folder (or next to a `.nomedia`,
which Android does not even let an app make in Pictures) is no photo any more. So the hidden folder works only while
WM Keyboard has All files access. Sharing by URI removes the problem at its root: no photo, no gallery, no Photos
permission, no All files access.

## By URI (the launcher's side is small)

1. Write the two pictures in the launcher's own storage, e.g. `files/keyboard/keyboard-wallpaper-1.jpg` (no
   MediaStore row at all).
2. Serve them through the launcher's FileProvider. One exists (`${applicationId}.updates`, used for updates and for
   handing theme files to WM Keyboard); add a path for `files/keyboard/` in its paths XML, or a second provider
   (`${applicationId}.keyboard`) so the grant covers nothing else.
3. Give WM Keyboard read access to each URI, before switching themes:
   `context.grantUriPermission(WmKeyboard.PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)`. Such a grant lasts
   until the launcher revokes it or the phone restarts, so the launcher grants again at every hand-over and once after
   boot (cheap, idempotent). Alternatively the SET_THEME broadcast carries the URI in its `ClipData` with
   `FLAG_GRANT_READ_URI_PERMISSION`, which grants it to the receiver.
4. The theme's `backgroundImage` holds the `content://` URI (`KeyboardTheme.withPicture`), and the two-theme switch
   stays as it is (WM Keyboard reads a theme's picture once per load).

What changes for Med: the pictures leave Pictures/ for good; step 1 of the setup ("let WM Keyboard read photos") goes
away; the two themes are added once more (their background becomes a URI).

## What WM Keyboard would need to accept

WM Keyboard's code decides it (it is open source, MIT; the changes are small):

- `ThemeBackgroundImage` (or wherever a theme's picture is loaded) opens a `content://` value with
  `ContentResolver.openInputStream(Uri.parse(value))` and keeps `File` for a path, as today.
- Its picture cache is keyed on the file's modification time today; a URI has none. Key it on the URI plus a version
  the launcher sends: a `?v=<time>` query on the URI (ignored by the FileProvider), or an extra on SET_THEME.
- On a failed load, SET_THEME's answer says so in words ("background picture could not be loaded: …"): the launcher
  already reads that answer (`KeyboardWallpaperThemes.backgroundFailed`) and would show it.
- Better still, one automation command that sets a theme's background without importing a theme:
  `com.wasimaster.wmkeyboard.action.SET_BACKGROUND` with extras `theme` and `uri` (granted as above). Then a single
  theme would do: the command makes WM Keyboard reload the picture, and the two-theme switch could go.

Until WM Keyboard reads a URI, the launcher cannot use one: a theme holding a URI would show no picture.

## Through Liquid Vault (Phase 5)

Liquid Vault could hold the keyboard's pictures in its own storage and serve them to WM Keyboard through its bridge
(`dev.liquid.vault.bridge.personal`), under an access rule for WM Keyboard (read-only, one folder). That keeps the
pictures out of shared storage too, but WM Keyboard would still need to read a `content://` URI (above), and the
launcher would need Phase 5's write API to put them there. Noted in the session log as an option, not planned.

## Order, when built

1. Ask WM Keyboard's side for `content://` backgrounds (and ideally SET_BACKGROUND).
2. Launcher: FileProvider path, grants, a fourth choice under "Where the keyboard's pictures go": "Shared with WM
   Keyboard only (no photo)", offered once WM Keyboard's version says it reads URIs (its answer to an automation
   command such as LIST_CAPABILITIES, or a version check).
3. Emulator check: the pictures leave Pictures/, the grant is held (`dumpsys activity permissions` lists it).
