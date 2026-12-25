# Status

One page, updated with every change. "Shown" is the best proof so far: written, test (unit or picture), emulator, phone.

**Newest:** 0.20.0, released 2026-12-24. **On the phone:** 0.19.0 (build 176).

## Wanted next, in this order

| Request | State | Shown |
|---|---|---|
| Slices picker: better buttons, Recent, Filter | in 0.20.0 | emulator |
| The Vault's button: pause, resume, lock from the home screen (D240) | for 0.21.0, not released | emulator, with the real Liquid Vault |
| A minimal Study sheet (the complex one was refused) | not started | |
| Notification badges on icons | not started | |
| Study / Free / Night profiles | not started; layout rules and quiet blocks cover part of it | |
| Widget stacks | not started | |
| Note widget, world clock widget | not started | |
| Custom panels | not started | |

Before the large ones: more picture tests (Home, drawer, search, Study), then `feature/home` sorted into folders and
`HomeController` split one part at a time (D238).

Dropped on 2026-12-24: a cheaper glass, the clock behind the picture's subject, picking apps from search results, the
"sink" press moving its neighbours, folders inside the drawer, a wallpaper per home page and tabs that fill themselves.

## Partly done

- **Smoothness**: see the numbers below. Home and the drawer's letters are the worst places.
- **Every option in Settings**: search rows, folder corners and blur, widget padding, calendar rows and dock icon size
  have none yet.
- **The freeze when the launcher comes back** (300–430 ms): cause not found.
- **Leaving recents**: the hand-over fades in, the waits before it were not shortened.
- **From a video wallpaper to a picture**: 599 ms longest frame on the emulator; no phone number.
- **The keyboard's hidden pictures**: WM Keyboard needs "All files access" to read them; not confirmed.

## Waits for the phone

Built, but nobody has seen it work yet:
- 0.21.0 (not released): Pause Vault and Resume Vault, with Liquid Vault 0.7.0 on the phone. If the page says Android has
  not let the launcher in, note which of the two apps was installed last.
- 0.20.0: the picker's bar, Recent and Filter.
- 0.19.0: hold a slice to place it; the picker's transitions list; the drawer's new speed (60 % and 350 ms); icon
  thickness and shapes; a timed restart at night.
- Med HQ: one tap opens Claude's Artifacts.
- Several board photos in a row.

## Numbers from the phone

Share of frames that came late, at 90 Hz. From the debug log and Settings › Diagnostics.

| | 0.18.0 | 0.19.0 |
|---|---|---|
| Home | 30–46 % | |
| Drawer, dragging the letters | 30–37 % | |
| Drawer | 7–25 % | |
| Search | 5–17 % | |
| Glass test: full / frosted / tint | | 12 % / 0 % / 0 % |
| Going home, press to first frame (middle / slowest 5 %) | | 300 / 695 ms |

0.19.0 also: 841 of 842 redirects confirmed; MagicOS's recents screen is recognised. A redirect cut into recents 83
times, and 78 of those were reopened: to look into. The four empty cells need Settings › Diagnostics › Frame bench, then
the debug log.

## Known problems

- A running focus timer redraws the pill's glass every second (`LivePill.kt`).
- The pill's study circle counts study blocks, which left the calendar in 0.14.0, so it stays empty (`PillStudy.kt`).
- The start-up profile (`app/src/main/baseline-prof.txt`) is written by hand, not measured.
- About a quarter of the CI runs fail: some real bugs, some a slow emulator.
- The repository is public and its history holds personal details and the first signing key (releases use the private key
  since 0.18.0). Making it private needs a second, public place for the app files first, or updates stop.
