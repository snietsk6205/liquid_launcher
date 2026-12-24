# Liquid Launcher

Android launcher (Kotlin, Compose) for one person and one phone: HONOR 90 Lite, MagicOS 9, Android 15, 90 Hz, no root.
HONOR Home stays the default launcher; an accessibility service brings this one to the front.

## Start
- Work from the newest `main`. Read `docs/STATUS.md`: open requests, phone numbers, what waits for the phone.
- `DECISIONS.md` says why things are as they are. Search it (`grep -n "slices" DECISIONS.md`); never read it whole.

## Build and test
- First, in a cloud session: `bash ci/cloud-setup.sh` (Android SDK and a Maven mirror, about 20 seconds).
- Everything: `./gradlew testDebugUnitTest :app:assembleRelease`
- One test: `./gradlew :feature:home:testDebugUnitTest --tests '*SliceFilterTest'`
- Screen pictures: the same command compares with `feature/home/src/test/pictures`. After a wanted change add
  `-Ppictures=record`, then open the new PNGs and look at them before committing.
- Module borders: `python3 ci/modlint.py`. Emulator script: `bash -n ci/smoke.sh`.

## Push
- The words `[release]`, `[smoke]` and `[android15]` anywhere in a commit message, body included, trigger that CI job.
  Never quote them in another commit.
- Never push to a branch while its release run is going: the push cancels the release.
- Release only when asked, with `/release`.
- Changes to a screen, the redirect or `ci/`: use `[smoke]`.

## Done means shown
Say which level a change reached: written, unit or picture test, emulator, phone. A look or a feel is only done on the
phone. The emulator draws in software: compare its speed between builds, never with the phone.

## Rules
- Every option is declared once in `LauncherSettings.kt`, placed in `SettingsMap.kt`, and has a default, a summary and
  keywords. Shipped keys never change; stored data is migrated, never reset.
- No live blur, and no glass per item in a list. Read animation values in layout or draw, not while composing.
- The calendar format (`docs/05-study-integration.md`) is shared with another tool: extend it, never break it.
- The app reads GitHub releases without signing in: a private repository would stop its updates.
- The repository is public: no names, school details, keys or phone logs in commits.

## Finish
- `CHANGELOG.md`: what the user will notice, in plain words (the app shows it as "What's new").
- `DECISIONS.md`: one row per choice made without asking.
- `docs/STATUS.md`: update it in the same commit. No session logs, no briefs for the next session.
