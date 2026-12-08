# Third-party code and libraries

Every library Liquid Launcher uses and every piece of code ported from another project, with its licence and
copyright line. Kept up to date with each change (redesign brief, 0.18.0). Ported files were checked for their own
headers: none of the files ported so far carries terms of its own beyond its project's licence.

## Ported code

| What | From | Licence | Copyright | Where in this repository |
|---|---|---|---|---|
| The Slices wallpaper strip: slice layout, camera spring (`for_duration_ms`, `set_zeta`), `wobble_bend`, `wobble_pad`, `slice_opacity`, `layout_width` / `slice_midline_width`, the slice bend of `item.wgsl`, slice order, default sizes | [liixini/skwd-wall](https://github.com/liixini/skwd-wall): `src/app/scene/core/view_slices.rs`, `src/frontend/scene/layout.rs`, `src/frontend/animation/animation.rs`, `src/infrastructure/config/picker/accessors/layout.rs`, `shaders/item.wgsl` | MIT (`LICENSE`; `LICENSING.md`: third-party parts keep their own licences, in `LICENSES/`; none of them is ported here) | Copyright (c) 2025-2026 liixini | `feature/home/.../LabSlices.kt` (0.18.0, Phase 1 preview; Phase 4 picker) |
| Settings screens' look and motion: rows, cards, page transitions, entry stagger | [wasi-master/wmkeyboard](https://github.com/wasi-master/wmkeyboard): `app/SettingsUi.kt`, `SettingsMotion.kt`, `MainActivity.kt` | MIT | © 2026 Wasi Master | `core/designsystem/.../SettingsKit.kt`, `feature/settings/.../SettingsStyle.kt`, `feature/home/.../Stagger.kt` |
| WM Keyboard theme files (import and export format) | wasi-master/wmkeyboard | MIT | © 2026 Wasi Master | `core/data/.../LiquidTheme.kt`, `feature/home/.../ThemeLab.kt` |

Credited ideas, no code copied:

- The polynomial smooth minimum (Inigo Quilez, article "smooth minimum", iquilezles.org), written from the formula in
  `core/designsystem/.../LiquidGoo.kt`.
- Snell's-law refraction through a rounded slab, written for the launcher's own glass (`LiquidShader.kt`, P4).

## Libraries

| Library | Version | Licence | Copyright |
|---|---|---|---|
| Kyant Backdrop (`io.github.kyant0:backdrop`, [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)) | 2.0.1 | Apache-2.0 | Kyant (Kyant0); the published POM names the licence and the developer but gives no copyright line |
| Jetpack Compose: runtime, ui, ui-graphics, foundation, animation | 1.12.1 | Apache-2.0 | Copyright The Android Open Source Project |
| Compose Material 3 | 1.4.0 | Apache-2.0 | Copyright The Android Open Source Project |
| AndroidX core-ktx, activity-compose, datastore-preferences | 1.19.1, 1.13.0, 1.3.0 | Apache-2.0 | Copyright The Android Open Source Project |
| AndroidX CameraX: camera2, lifecycle, view | 1.6.2 | Apache-2.0 | Copyright The Android Open Source Project |
| AndroidX Media3: exoplayer, transformer, effect | 1.11.1 | Apache-2.0 | Copyright The Android Open Source Project |
| kotlinx-coroutines-android | 1.11.0 | Apache-2.0 | Copyright JetBrains s.r.o. and Kotlin Programming Language contributors |
| kotlinx-serialization-json | 1.13.0 | Apache-2.0 | Copyright JetBrains s.r.o. and Kotlin Programming Language contributors |
| Kotlin standard library | 2.4.10 | Apache-2.0 | Copyright JetBrains s.r.o. and Kotlin Programming Language contributors |
| Material Symbols (icons, as vector drawables) | — | Apache-2.0 | Copyright Google LLC |
| JUnit (tests only, not in the APK) | 4.13.2 | EPL-1.0 | Copyright JUnit contributors |
