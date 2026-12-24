# Liquid Launcher

A personal Android launcher for the HONOR 90 Lite (MagicOS 9, Android 15, no root).

HONOR Home stays the default launcher so recents stays smooth. Liquid Launcher is a normal app that its own accessibility service brings to the front whenever HONOR Home would be shown.

Kotlin, Jetpack Compose, Material 3 Expressive motion, liquid glass, everything customizable, offline-first.

## Status

What changed in each version: [CHANGELOG.md](CHANGELOG.md). What is open: [docs/STATUS.md](docs/STATUS.md).

## Install

Download the APK from the [latest release](https://github.com/snietsk6205/liquid_launcher/releases/latest) on the phone and open it. Then open Liquid Launcher and follow **Settings → Setup checklist**. New builds install over the old one.

## Build

GitHub Actions builds every push: unit tests, a signed release APK, then a test on an Android 14 emulator (Android 15 images refuse to enable the accessibility service from adb) that checks the redirect against the emulator's launcher, and finally a release. Locally: `./gradlew testDebugUnitTest :app:assembleRelease` (needs the Android SDK; `ci/cloud-setup.sh` installs it on Linux).

## Project layout

| Module | Content |
|---|---|
| `app` | Application class, home activity, manifest |
| `core/common` | Debug log, latency statistics |
| `core/settings` | The settings registry (every option declared once) and its store |
| `core/data` | Apps, home layout with undo, launch counts, actions, pill items, search (fuzzy, calculator, bangs) |
| `core/designsystem` | Theme, liquid glass surfaces, launcher-managed wallpaper, icons |
| `feature/redirect` | Accessibility service, redirect state machine, recents detection, calibration, Quick Settings tile |
| `feature/home` | Home screen, pill, drawer, long-press menu, search, settings previews |
| `feature/settings` | Settings screens, setup checklist, diagnostics, glass benchmark, debug log |
| `ci` | Emulator test script and helpers |

## Documents

| Document | Content |
|---|---|
| [Status](docs/STATUS.md) | Open requests, the phone's numbers, what waits for the phone |
| [Decisions](DECISIONS.md) | Why things are as they are |
| [Feasibility](docs/01-feasibility.md) | What works without root, what is risky, what is cut |
| [Widgets](docs/04-widgets.md) | Built-in widgets, AppWidgets, placing, resizing, theming |
| [Study integration](docs/05-study-integration.md) | The calendar format |
| [Keyboard pictures](docs/KEYBOARD_PICTURES_BY_URI.md) | A plan for sending the keyboard's pictures without files |
| [Archive](docs/archive/README.md) | The first plan and the session logs up to 0.19.0 |

## Credits

- [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) (Apache-2.0): glass effects
- [Chethan616/Artefact](https://github.com/Chethan616/Artefact) (MIT or Apache-2.0): reference for glass surfaces and motion
- [wasi-master/wmkeyboard](https://github.com/wasi-master/wmkeyboard) (MIT): reference for the customization system and module structure
