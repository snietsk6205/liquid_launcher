# Status

One page, updated with every change. "Shown" is the best proof so far: written, test (unit or picture), emulator, phone.

**Newest:** 0.20.0, released 2026-12-24. **On the phone:** 0.20.0 (build 179). **Next:** 0.21.0, not released yet.

## Wanted next, in this order

| Request | State | Shown |
|---|---|---|
| The picker's bar and panels follow the Theme lab | in 0.21.0 | picture test |
| New transitions: skwd-paper's six, the video's, picture wall | in 0.21.0 | picture test |
| A better Settings | in 0.21.0 | picture test |
| "Wow" settings: Magic, Remix, the Transitions page | in 0.21.0 | picture test |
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
- **Every option in Settings**: search rows, the blur of a folder, widget padding and calendar rows have none yet.
- **The freeze when the launcher comes back** (up to 795 ms after the screen was off, 0.20.0): likely the
  wallpaper being sent to the graphics chip again; 0.21.0 keeps it there (D248). To check in the next phone log.
- **Leaving recents**: the hand-over fades in, the waits before it were not shortened.
- **From a video wallpaper to a picture**: 599 ms longest frame.
- **The keyboard's hidden pictures**: WM Keyboard needs "All files access" to read them; not confirmed.

## Waits for the phone

Built, but nobody has seen it work yet:
- 0.21.0: all of it. Above all: is the Slices picker smoother, do the new transitions run smoothly, tilt, the liquid when
  plugging in, the icons after an unlock.
- 0.19.0: hold a slice to place it; the picker's transitions list; the drawer's new speed (60 % and 350 ms); icon
  thickness and shapes; a timed restart at night.
- Med HQ: one tap opens Claude's Artifacts.
- Several board photos in a row.

## Numbers from the phone

Share of frames that came late, at 90 Hz. From the debug log and Settings › Diagnostics.

| | 0.18.0 | 0.19.0 | 0.20.0 |
|---|---|---|---|
| Home | 30–46 % | | 2.5–26 % |
| Drawer, dragging the letters | 30–37 % | | 24–33 % |
| Drawer | 7–25 % | | 12–22 % |
| Search | 5–17 % | | 7–13 % |
| Glass test: full / frosted / tint | | 12 % / 0 % / 0 % | |
| Going home, press to first frame (middle / slowest 5 %) | | 300 / 695 ms | 251 / 536 ms |
| Frame bench: drawer, search, home menu | | | 43 / 41 / 44 % |
| Frame bench: Slices picker, wallpaper switch | | | 71 / 25 % |

0.20.0 also: 61 of 61 redirects confirmed. A redirect cut into recents 84 times, and 79 of those were reopened: to look
into. A wallpaper switch's longest frame was 44–201 ms, from a video 599 ms.

## Known problems

- The start-up profile (`app/src/main/baseline-prof.txt`) is written by hand, not measured.
- About a quarter of the CI runs fail: some real bugs, some a slow emulator.
