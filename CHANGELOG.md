# Changelog

What changed in each version of Liquid Launcher, newest first, in four parts: **Added**, **Changed**,
**Removed** (or replaced) and **Fixed**. The GitHub release of a version shows its part of this file, the
Updates screen shows it before you install, and the launcher shows it once after an update.

Versions marked *not published on its own* were built but came to the phone inside the next release.

## 0.21.0 — 2026-12-25

### Added
- **Settings › Motion and feel › Magic**, four things the home screen does by itself, each shown moving at the top of the
  page:
  - **Your wallpaper follows the sun**: rosy at dawn, as it is by day, golden before sunset, blue at dusk, cool and dim
    at night. It needs no location. Off until you switch it on.
  - **Depth when you tilt the phone**: the wallpaper slides behind the icons like a view through a window. Off until you
    move its slider.
  - **When you plug in**: the home screen fills with liquid up to your battery level, or a ring of light runs round the
    edge. On, with the liquid.
  - **When you unlock**: the icons fly in, in one of seven ways or a different one each time. Off until you pick one.
- **Remix**, on the first screen of Settings: one tap rolls a whole look (glass, touch effects, wallpaper transition, and how
  apps, menus and folders move), made of parts that suit each other. Again rolls another, Undo brings back everything as
  it was, Keep keeps it. Your wallpaper, colours, fonts and theme are not touched.
- **Eight new wallpaper transitions.** From skwd-wall: Inkwell drop, Slat turn, Sunlit arcade, Photo cutout, Crop relay and
  Paper heart. Guide lines is the one from your video. Picture wall flies across a wall of your own wallpapers. A tap
  skips a long one.
- **Surprise me**: a different transition each time.
- **Settings › Wallpaper and layouts › Transitions**: every transition as a small picture made of your own wallpapers.
  Tap one and it plays at the top; "Play it full screen" shows it on your home screen.
- Two options that were missing: the size of the icons in the dock, and the corners of an open folder.

### Changed
- **Settings has a new first screen**: your home screen live, with Remix, Theme lab, Wallpaper, Transitions and Magic beside
  it; the redirect in one line (tap it for the details); what you changed last; and eight tiles that say how each part
  is set now.
- Long pages of options are sorted under headings. Long choices open in a sheet from the bottom, with each option's name and
  what it does under it. A page's row says how many options you changed on it. The "i" on every option is gone: hold an
  option to read more about it.
- The Slices picker's bar, Filter and Adjust follow the Theme lab: its colours, corners, fonts and chips.
- The Slices picker, and the sand transition, are drawn in a lighter way that should be smoother.

### Fixed
- The Shatter transition could stand still for more than a second.
- The freeze when you come back after the screen was off should be shorter: the wallpaper now stays in the graphics chip's
  memory.
- Folders and colours in the Slices picker's Filter could be empty.
- "Restart now" did nothing when the home screen was being edited; it now closes the editing first.
- A folder the launcher may not read was tried and written to the debug log again and again.
- The study circle in the pill was always empty; it now fills as the day's study time passes.
- A running focus timer redrew the pill's glass every second.
- The debug log reported the clock as late when the screen had been off.

## 0.20.0 — 2026-12-24

### Added
- **Recent** in the Slices wallpaper picker: one tap shows the pictures you used last, newest first (the layout's own when
  each layout has its own recents). Tap again for all pictures.
- **Filter** in the Slices picker: all, recent, favourites, pictures, videos or folders, each with its number, together
  with a colour. The line at the top says what is shown.

### Changed
- The Slices picker's buttons are one bar with names (Recent, Filter, Shuffle, Library, Adjust), close under the slices.
  The pill makes room for it. With a panel open the bar goes down, so more of the slices stays visible.

### Removed
- The row of colour dots at the bottom of the picker, and its switch: the colours are in Filter.
- The Design lab (Settings › Diagnostics): its sliders are in the picker's Adjust and in Settings since 0.19.0.

## 0.19.0 — 2026-12-18

### Added
- **Restart timer** (Settings › System › Restart timer): off (the default), every 6, 12 or 24 hours, or every night at
  a time you choose. The launcher only restarts with the screen off and another app in front, never during a
  transition or while something is open, and saves everything first. The debug log keeps its lines across the
  restart and notes each one ("restart: …"), with how long the redirect's accessibility service took to come back.
  "Restart now" on the same page tries it at once.
- **Slices picker settings** (Settings › Wallpaper › Slices picker, with the real picker as its live preview, and the
  round gear button in the picker itself): slice height, the width of the middle and of the other slices, slant,
  spacing, position across and up and down, curve, wobble, the blur and dim behind, the colour dots, and what a tap
  does: where the picture goes (Home, Lock, Both, or as the wallpaper settings say), the transition (one fixed, my
  list in order, my list shuffled, or any at random; "My transitions" picks the list) and its length.
- **Drawer and tab timing** (Settings › Motion › Animations › Behaviour): how far the drawer's apps come in while you
  swipe (60 %), how long they take to finish once the drawer is open (350 ms), how much one comes after another, and
  the curve; the same stagger and curve for tab changes. The preview tiles play with these settings.
- **Drawer grid**: label size, label lines (1 or 2) and the space between rows. Home screen: label lines.
- **Icon finish** (Settings › Look › Icons) for icon-pack icons: line thickness (thicker lines without a bigger icon,
  for Arcticons and other thin line packs), one colour for the whole pack, a soft shadow or a thin outline, the
  launcher's icon shape (or a rounded square with its corner radius) and a plate behind them (in the shape, or a
  glass pane). Icons you picked for one app keep working.
- A **frame bench** (Settings › Diagnostics › Frame bench) that plays the drawer, search, the home menu, the Slices
  picker and a wallpaper switch with your theme and logs the frames of each, for comparing builds.

### Changed
- **Slices picker**: a tap on the picture in the middle closes the picker and puts the picture on at once with its
  transition (no sheet in between). A long press opens it in the wallpaper screen's Place step (move, zoom), then
  applies it. The colour filter moved to the bottom as round dots only, next to round glass buttons for shuffle, the
  library and the gear. Nothing is blurred behind the slices by default.
- The drawer's apps now finish their arrival after the drawer is open instead of being done at 94 % of the swipe
  (Med: too quick). Set "how far while you swipe" to 100 % for the old feel.

### Fixed
- Smoother screens with a heavy theme (Letterpress paper, frost blur): the picker no longer blurs the whole screen
  live on every frame; a new wallpaper's colours are worked out off the main thread (the long frame while "getting
  the new picture ready"); icons, the wallpaper, its blurred copies and the slices' pictures are handed to the GPU
  before the frame that first shows them; the paper material's texture is made once instead of on every draw.
- The frame log now names the Slices picker, the wallpaper strip, a wallpaper transition and a drawer or search that
  is still moving, instead of counting them all as "home".

## 0.18.0 — 2026-12-17

### Added
- **Animations** (Settings › Motion › Animations), after WM Keyboard 0.6.9's animations page, with a looping preview
  tile for each choice and a speed for each motion (50–200 %):
  - Drawer apps (off by default): spring, domino, shockwave, rows, curtain, origami, rain, zoom, slide or fade. They
    follow the drawer as your finger pulls it, stop when it stops, and go back the same way when it closes.
  - Changing drawer tab: wave, wave and zoom, from the centre, curtain, flip, rows, sweep, zoom, slide or fade.
  - Search results and suggestions: wave, bounce, shrink and pop, zoom and pop, wobble or slide wave.
  - The long-press menu: drop (as before), bounce, zoom, slide or fade.
  - Folders: grow (as before), slide, zoom, flip or fade; and how their apps arrive.
- **Slices wallpaper picker** (home menu › Wallpaper, or Settings › Wallpaper › Open the Slices picker), ported from
  skwd-wall: your library and the newest pictures of your linked folders as tilted slices you swipe through, colour
  chips to filter by hue, a blurred live preview behind, Shuffle, and an apply sheet: Home, Lock or Both, the
  transition (or Random) and its speed. "Library and more" opens the full wallpaper screen. Settings › Wallpaper ›
  Picker chooses between Slices and the old strip.
- Eleven new wallpaper transitions: burn, glitch, cross warp, pixelate, iris, slats, wipe, Perlin, zoom blur, shatter
  and **sand**. Sand breaks the old wallpaper into grains that blow away in a pattern of your choice (tornado, galaxy,
  Möbius, helix, bloom, donut, maelstrom, murmuration, or random) and thins its grains by itself if the phone can't
  keep up.
- **Med HQ** is now also an icon in the app drawer and in the system's app list. It opens Claude's Artifacts the same
  way as the Med HQ widget: through Claude's own widget, kept invisible on the home screen. If Claude changes that
  widget, it opens the Claude app instead and the debug log says why.
- Med HQ as a home-screen widget (from the widget list, under Liquid Launcher) and as an action for gestures, the pill
  and the home menu. The first time, Android may ask to let Liquid Launcher add Claude's widget: tick "Always allow".
- Design lab (Settings › Diagnostics › Open the Design lab): the Slices strip with its sizes to try, and the glass
  parts alone, over your wallpaper.

### Changed
- The launcher's code is compiled ahead of time after an update (a baseline profile), so the first opens of the
  drawer, search and the wallpaper screens are smoother.
- Release APKs are signed with the private key (the same as Liquid Vault's) through Android's key rotation, so the
  launcher updates in place and keeps everything. Once a rotated build is installed, builds signed only with the old,
  public key cannot replace it.

### Removed
- The Design lab's Study tab: the Study sheet will get a simpler, minimal redesign later.

### Fixed
- A crash when the drawer's letter index was laid out with no height (build 168).

## 0.17.0 — 2026-12-05

### Added
- The wallpaper library has three sources at its top: **Library** (Recent, Favourites, All and your collections),
  **Folders** (the phone folders you linked) and **Vault** (folders of Liquid Vault).
- Vault folders: "+ Vault folder" opens the folder picker on Liquid Vault's place. Liquid Vault must let the launcher
  read them: in Liquid Vault › Access rules › Liquid Launcher, set "Vault files" to Folders or All. While the Vault is
  paused, its folders show the pictures you used from them, and their chips say "Vault paused". When Liquid Vault says
  no, the folder says which rule to add.
- Each layout takes its pictures from one place: a collection, a phone folder or a Vault folder. Hold its chip in the
  library and choose "Use for the layout" (or "Stop using for this layout"), or choose under Settings › Wallpaper and
  layouts › Layouts, "Wallpapers from". The layout's automatic changes then go through those pictures.
- Settings › Wallpaper and layouts › Folders and Vault › More: whether Liquid Vault is there and paused, your Vault
  folders and the layouts using them, the access rule it needs, and a button to link a Vault folder.
- "Photos & videos" (the library's "+") also picks videos and GIFs. A video gets its poster, its settings and the
  re-encode question, as it did from "Files".
- In the library, a video shows ▶ in its corner and a GIF or animated WebP shows "GIF". "Order and filter" has a
  "Videos" filter: any, pictures only, or videos only.
- Settings › Keyboard: "Where the keyboard's pictures go", for the two pictures WM Keyboard reads behind its keys:
  Pictures/Liquid Launcher (as before, your gallery shows them), Hidden from galleries, or Another folder… of Pictures
  that you name. Moving them writes the pictures in the new place first, then deletes the old ones. Each place has its
  own two themes to add once in WM Keyboard ("Liquid wallpaper 1 (Keyboard)"…); the Keyboard page says which it has.
- Hidden from galleries puts the pictures in Pictures/.Liquid Launcher, a hidden folder no gallery lists. Android hides
  it from apps that read photos too, so WM Keyboard can read it only with All files access: without it, the launcher
  says so and leaves the pictures where they are (the Keyboard page has a button to WM Keyboard's All files access when
  WM Keyboard asks for it). With it, the launcher tests it: it hands a picture over from the hidden folder and asks you
  on the Keyboard page whether the keys show your wallpaper. If WM Keyboard says it could not read it, or you answer No,
  the pictures go back to Pictures/Liquid Launcher and a notice says why.

### Changed
- The pictures of the layout you are in come first in their row, with a small layout mark and "· this layout". The
  library opens on them when they have pictures.
- One "+" tile instead of "+ Photos" and "+ Files". It opens a small menu: Photos & videos, Files, Link a folder, Vault
  folder. "+ Collection" is at the end of the collections.
- Automatic changes, "Between": "This layout" comes first (the layout's own pictures). "Folders" is every linked
  folder, the phone's and the Vault's.
- Your layouts keep what they had. A layout's collection becomes its pictures. A layout whose automatic changes went
  through the folders it chose now takes its pictures from the first of them. The debug log lists each layout once.
- Folders linked from the work profile before (Island's, Insular's) are Vault folders now.
- Adding pictures no longer jumps to All: the library stays on the list you were on. In a collection, they join that
  collection. In Recent or Favourites, they join your layout's collection (and, in Favourites, become favourites). A
  notice says how many went where, for example "3 pictures added to "test"".
- The debug log times every wallpaper or layout change, from the tap to the files written, with its longest frame
  ("Wallpaper switch (strip, from a video): …").

### Removed
- Island and Insular: the "Insular's pictures?" chip and its help, the "(Island)" labels, and the "Island and Insular"
  settings page (Liquid Vault's page replaces it).
- Choosing several folders for one layout: a layout takes its pictures from one place now. What a layout had chosen
  stays in its file.

### Fixed
- Going from a video wallpaper to a picture (the wallpaper strip, Shuffle, a layout, Undo, Apply) no longer freezes the
  screen before the picture shows. The video leaves as the transition starts, and its player stops and lets go of its
  decoder on a thread of its own, so the screen never waits for it. The transition starts from the frame you saw, not
  from the video's poster. One player is kept for the next video.
- A video or GIF wallpaper now slides with the pages, like a picture. It stayed at the left edge of the wallpaper before.

## 0.16.1 — 2026-12-02

### Fixed
- A change made a moment before Android closed the launcher in the background (a moved icon, a new tag, a layout or
  a wallpaper saved in Settings, the count of the apps you open) could be lost: it waited up to two seconds to be
  written. It is now written as soon as the home screen or Settings leaves the screen.

### Changed
- The debug log says once per start how long the launcher took to read its files, to see whether the start needs to
  be faster before changing it.

## 0.16.0 — 2026-11-24

### Added
- The wallpaper library sorts and filters. "Order and filter" (the arrows next to Recent, Favourites and All) puts the
  pictures newest first, most used first or by colour, and filters them by colour (nine swatches) and by shape
  (portrait, landscape, square). The order is remembered; uses are counted from this version on.
- Collections of wallpapers: "+ Collection" in the library makes one, Select adds pictures to it, its chip opens it, and
  holding its chip renames it or takes it away (its pictures stay). Favourites counts as one.
- Select (the check button next to the order): tap several pictures, then make them favourites, add them to a
  collection, take them out of Recent, or delete them. A delete can be undone for 10 seconds.
- A long press on a picture shows it full screen with your home screen over it. Pick picks it; Back or a tap goes back.
- Undo after a new wallpaper: for 10 seconds a glass notice offers Undo (after Apply in the wallpaper screen, a picture
  from the wallpaper strip, or Shuffle) and brings back the wallpaper before, with its placement. The phone gets the new
  wallpaper only once the Undo has gone, so an Undo costs nothing.
- "Set as Liquid wallpaper" in the share menu (one picture or several), and "Liquid wallpaper" in a gallery's "Set as":
  the pictures go into the library and the wallpaper screen opens with the first one picked.
- Each layout has its own wallpaper (on by default): a new wallpaper goes to the layout you are in, and switching
  brings each layout's own back, placed as you placed it there. Your layouts without one got the wallpaper on screen;
  those with their own kept it.
- Each layout has its own recent wallpapers (Recent in the library and in the wallpaper strip) and its own collection,
  named after it: the library opens on it when it has pictures, and All is one tap away. Hold a collection's chip to
  give it to the layout you are in.
- Each layout has its own look: colour (less or more than the picture has) and a tint, next to blur and dim, in the
  wallpaper screen's Blur and dim › Home. A picture's own look still comes first.
- Automatic wallpaper changes are now per layout and can also come every few minutes or at set times of day, and take
  their pictures from the layout's collection. They never happen while you look: when the screen turns off, or a
  moment after you open an app, so the new one is there when you come back.
- A transition of its own when the layout switches (Settings › Wallpaper and layouts › Per layout; by default the
  wallpaper's), and a new style for both: Liquid wipe, which grows out of the pill.
- The lock screen: left alone, the same as the home screen, or a picture of its own (Blur and dim › Lock screen › Its
  own, then "Use the picture picked for the lock screen").
- Pictures from Island or Insular: "+ Files" (next to "+ Photos") and "+ Folder" open Android's file picker; where
  Insular has File Shuttle and it is on, its Work tab reaches the work profile's pictures. Folders from there show
  "(Island)". If the Work tab never shows, keep the wallpapers in an ordinary folder or one synced from Insular with
  Syncthing: Settings › Wallpaper and layouts › Folders and Island explains it, and the library's "Insular's pictures?"
  chip too.
- Each layout can use its own linked folders: hold a folder's chip in the library to choose (none chosen: every
  layout uses all of them, as before). Automatic changes "from folders" use the layout's folders.
- The wallpaper strip shows the newest pictures of your folders after your favourites and recent ones (Island's too),
  at once, from what was last seen there (Settings › Wallpaper and layouts › Folders and Island).
- Video wallpapers: a video, a GIF or an animated WebP (from "+ Files" or the share menu) plays on the home screen,
  over its still frame, and the liquid glass bends it. The wallpaper screen's Video tab sets how it plays: loop,
  Boomerang (forward then back) or once; speed from 0.25× to 2×; a cross-fade where the loop starts again; filling the
  screen (where it is cropped) or fitted whole; always, once per unlock, or for a few seconds; the part played; the
  still frame (what shows while it rests, and the colours); a re-encode for this phone (H.264, at most 1080p or 720p
  and 24, 30 or 60 frames a second, an optional blur made once); and "Lock screen and recents too", which makes it the
  phone's live wallpaper as well (Android asks you to confirm). It rests whenever the home screen is away, the screen
  is off, or the battery rules say so (battery saver, below 15 %, or only while charging: Settings › Wallpaper and
  layouts › Video). Adding a video asks whether to re-encode it.
- The glass over a video: by default the launcher measures the first seconds a video plays and, when the phone cannot
  keep up, the pill and the dock bend a still of the home screen refreshed every few seconds instead (Settings ›
  Wallpaper and layouts › Video; the debug log gives the numbers).
- Every picture applied is kept in the launcher: one an automatic change takes from a folder is kept as a saved copy
  (not in All, not in backups, deleted once no recent list needs it), so the wallpaper, recents and Undo keep working
  while Island is frozen, paused or locked. Then a folder of it says "Island is paused, showing saved copies" and shows
  them, and it is read again as soon as Island is back.
- The liquid calendar: tap the date on a clock and the calendar grows out of it on liquid glass. Pull it down anywhere
  (it follows your finger) or press Back, and it shrinks back into the date. The clock's date is off by default: turn it
  on in Settings › Home › Clock, or in a clock's own Customise sheet.
- Four views, one tap apart at its top: the month, a week strip, the agenda (the coming days, with the school year's
  countdowns above) and the year as a heatmap (a day darker with more events; a tap opens it in the month). The day you
  tap wears a liquid blob that flows from day to day, and its agenda shows under the month or the week.
- Your phone's events, as dots or colour bars. The calendar asks once, the first time it opens, to read your calendars
  (only to read them). Choose which calendars it shows and the colour of each in Settings › Calendar › Calendar › More.
  Quick add (+) opens your calendar app's new event screen on the day picked; tapping an event opens it there; the
  calendar is still open when you come back.
- The school year: ESSAI 2026–27 is built in, from the winter break (about 26 December) to Délib SC on 25 June, and
  marked as indicative. In the calendar, a school date moves a day earlier or later, is deleted (with Undo) or pinned;
  in Settings › Calendar › Holidays and school year › More you edit, add or delete them, and bring back the built-in
  ones. A pinned date's countdown ("DS P2 in 5 days") shows on the line under the clock, even with the study line off;
  on the day of the exam already shown there, the two become one ("DS P2 · Analyse in 5 d"). School dates are never
  counted as exams (the exam-week layout and the search page's exam card are unchanged).
- Holidays in Tunisia on their days, in the agenda and in the year. The Islamic ones follow the moon, so they show with
  ≈: when Tunisia announces the day, tap the holiday and move it a day earlier or later (or hide it), or move them all
  (Islamic dates moved by). An optional Hijri date line (off) shows the Islamic date of the day picked.
- Its options (Settings › Calendar): size (a compact card under the date, a half sheet or the whole screen), the view it
  opens on, the week from Monday, week numbers, density, the glass tier, corners, how today stands out (filled, a ring,
  the number in the accent colour or a glow), the dim behind it and its bounce. The page's preview is the calendar
  itself, opening over your home screen.
- The Calendar widget can use the calendar's settings (Settings › Calendar › Calendar widget): its marks, today, week
  numbers, holidays, school year and chosen calendars. It keeps its own card, corners and colour, and a tap on one of its
  days still opens your calendar app. Off (as it comes), the widget has its own options on that page.

### Changed
- After Place and Done, the picture stays on the screen behind the sheet, with its blur and dim, until you Apply, Cancel
  or pick another one (it used to fade back to the old wallpaper at Done). Cancel fades it back.
- A long press on a picture in the library now shows it full screen; its old menu (favourite, remove from recent,
  delete) is in Select.
- The library's first row is Recent, Favourites and All, with your collections and linked folders on the row below.
- Back in the wallpaper screen goes one step back (the full-screen picture, selecting, placing) before closing it.
- Tapping the picture already picked keeps it as it is (its placement used to be lost).
- With a wallpaper per layout, the wallpaper screen's "Only for the layout" switch and the layouts' "Stop switching the
  wallpaper with it" are gone (every layout keeps its own); turn "Each layout has its own wallpaper" off to share one
  wallpaper and get both back.
- "Also on the lock screen" became Lock screen › Same (it was on for you if you had it on).
- Settings › Wallpaper and layouts has four new pages: Library (the order of the pictures, and Recent wallpapers to
  show, which moved there from Wallpaper › More), Per layout, Folders and Island, and Video. Lock screen is in
  Wallpaper › More.
- "+ Files" also takes videos; the share menu's "Set as Liquid wallpaper" takes videos too.
- A tap on a clock's date opens the calendar at once. A double tap on the rest of the clock still opens Today with the
  note ready, and the pill's date still opens your phone's calendar app.
- The Calendar widget starts the week on Monday (Settings › Calendar › Week starts on Monday; off for your phone
  language's first day). Its month is drawn by the calendar's own component now; with its own options left as they
  come it looks as before.
- Settings has an eighth entry, Calendar, after Study, with three pages: Calendar, Holidays and school year, and
  Calendar widget.

### Fixed
- Picking a favourite hid its heart: the heart is now on a small dark badge, above the ring.
- After Place and Done, the library jumped back to the top: each list now keeps its place.

## 0.15.3 — 2026-11-23

### Added
- Board photos with the launcher's own camera, several in a row. Board (a class's chip in Today, or the pill's and the
  home menu's) opens a camera inside the launcher on the class of the moment. Take as many photos as you like: each one
  is saved at once in Pictures/ESSAI/<the class> and flies into the corner while it saves, with the count on it, so the
  next can be taken straight away. Done (or Back) closes it once every photo is saved, and the home screen says how many
  there are. The volume keys take photos too; a tap focuses there; two fingers or the presets under the shutter zoom
  (1×, 2×, 5×, and the wide lens when the phone has one); photos come out upright however you hold the phone. The first
  time, Android asks for the camera. A camera app, one photo at a time, is still a choice: Settings › Study companion ›
  More, where the test photo tries the camera you chose.

### Removed
- The unlock animation (0.15.0 to 0.15.2): it played only once the phone was already open. The home screen no longer
  plays a wallpaper transition when you unlock, and its two settings (When you unlock, Unlock animation length) are gone.

## 0.15.2 — 2026-11-22

### Changed
- When you unlock: the home screen now wakes the way a wallpaper change looks, and at once. A picture of the home screen
  asleep (softer, paler and darker, taken as the screen turns off) leaves over the live screen in your transition's style,
  from a random point, while the screen settles under it, exactly as when you change the wallpaper (0.15.1 used a blurred
  wallpaper, where the ripple's bend could not be seen). It starts the moment the home screen is in front with the phone
  unlocked (0.15.1 could wait for the unlock's broadcast), takes its own short length, 380 ms (Settings › Wallpaper ›
  Behaviour › Unlock animation length; 0.15.1 used the transition's 800 ms × 1.35), and the launcher's arrival fade after
  a redirect no longer plays on top of it.
- The Theme lab in the new Settings look: its heading with the breadcrumbs, the preview on a card, the four views as one
  segmented control, the groups and pills as chips, every option on grouped cards with the thick slider and the chips.
  "Tune the glass" takes the same chips and sliders on a panel in the theme's colours, and the last stock chips and
  sliders in Settings (letter areas, looks, colours) are the kit's now.

### Fixed
- Search: 0.15.1's fix for a keyboard taller than expected was only partial (the keyboard could still be handed back
  while the pill was gliding up to it, for a moment over the pill). The keyboard is now handed back only once that glide
  has ended, and that glide ends a little sooner (its last fraction of a pixel took about 170 ms).
- Search: Back pressed while the keyboard is still rising now puts it away, as it does once the keyboard is up. It used
  to come straight back, so the next Back only hid it again instead of closing search.

## 0.15.1 — 2026-11-22

### Fixed
- Search: when the keyboard turned out taller than the launcher expected (the first time, before it has a picture of the
  keyboard, or after the keyboard's size changed), the keyboard could stand at its full height over the pill for a moment
  while the pill was still gliding up to it. The keyboard is now handed back to the system only once the pill has reached
  it.

## 0.15.0 — 2026-11-22

### Changed
- Search opens in one motion that lands: the pill and the keyboard rise together and stop together at the top. With
  Bounce, the pill no longer floats above the keyboard and falls back onto it (your log: search reached 1.13 to 1.15 of
  open, the pill 25 to 30 dp above the keyboard); it squashes onto the keyboard like a drop instead. The keyboard is
  handed back to the system as soon as it is fully up, so a swipe that closes search soon after never meets it still held
  (that collision made the keyboard jump up before going down). A finger pushing search away takes the keyboard down with
  it from the first movement. A keyboard that says it is taller for a moment while search is open (WM Keyboard rebuilding
  itself after a wallpaper change) no longer throws the pill up and down; one that stays taller is followed after a
  moment, on a glide. Search's cards come in one after the other as it opens, rising into place, so the first frame of
  the swipe no longer builds the whole page at once.
- Settings in WM Keyboard's style, in your wallpaper's colours: each place has its own hue (Home blue, Drawer and search
  indigo, Study green, Look pink, Wallpaper cyan, Motion purple, System orange) on its icon tiles and, faintly, on its
  heading; a page opens with its name large beside its icon, under breadcrumbs you can tap to go back, and the name
  moves into the bar as you scroll; rows sit on cards stacked into groups; pages slide in from the right while the one
  behind drifts left, and a row's icon flies into the heading of the page it opens; a page's rows come in one after the
  other. Tabs are one segmented control with a sliding highlight, short choices are chips (one tap), sliders are thick
  with a tall handle, switches and values take the place's hue, every option has a "?" that explains it, search shows
  the words that matched in bold and where each option lives. Nothing moved and nothing was removed; the live previews
  appear once the page has slid in.

### Added
- When you unlock (Settings › Wallpaper and layouts › Wallpaper › Behaviour): the home screen comes out from under
  frosted glass as you unlock, with the wallpaper's transition (Ripple for you), starting from a different place each
  time; Ink, Melt and Shine vary each time too. Its own style can be chosen, or Off.

### Fixed
- Your wallpaper behind the keys did nothing: WM Keyboard answered "no theme is called "Liquid wallpaper 2"" at every
  change. Settings › Keyboard now shows which of the two themes WM Keyboard has (step 3 is ticked once both are there),
  says on the home screen when a hand-over fails because a theme is missing (a tap opens the page), and also tells you
  when WM Keyboard's automatic light and dark theme hides the one the launcher picked. The theme that is there gets the
  new picture too.
- The pill could jump up as search (or the drawer) finished closing while the keyboard was still on its way down: it
  rested 116 dp (your distance from the edge) above the keyboard instead of on its own place.

## 0.14.0 — 2026-11-22

### Changed
- Today is simple now: one question, "What would you like to study today?", with today's classes as chips (tap what
  you'll study) or a field to type it, and one big button, **Study with Claude**. It starts a 45-minute study session
  on the pill and opens Claude with your day as context: today's classes, what you picked, the minutes you studied,
  your notes, what is recommended and the next exam. Claude then asks what you covered in class and a few questions
  to see where you are, asks for today's lesson, and you study together. Below it: **Recommended** (up to four), your
  absences as plain numbers, **Quiz me** and the **note for tonight**. Gone: the timeline, the block cards, the task
  list, the sync row, the buttons at the top, the other chips and the block button. The header shows the date, the
  minutes studied today and the next exam counted down.
- Study sessions: while one runs, the pill counts it down, the line under the clock says "Studying <what>" with a ✓ to
  finish, and apps tagged distracting wait behind the speed bump, as during a block. It ends by itself after 45 minutes.
- The check-in is the start of a study chat now: the evening line and the search page's check-in open Claude with the
  same context. New instructions for Claude are in the repository (docs/checkin-prompt.md): no more study blocks or
  errands in your calendar, no questions about absences, no five-minute steps.
- Absences are numbers only, in Today and on the search page: each module's count from your "present?" answers, no
  meter and no limit.
- Prompt templates: Quiz me alone by default (Explain, Stuck, Reschedule and Résumé are gone unless you had changed
  them).

### Added
- Recommended tasks in Today: Claude writes up to three at the end of each study chat (launcher-data `recommended`),
  and the launcher adds what it knows itself: the flashcards due and a deadline within two weeks (red within three
  days). Tick one when it is done (kept for the day); tap one to pick it as what to study; tap the flashcards for the
  quick review.

### Removed
- Settings that only shaped the old Today: Blocks in Today, Done and Skip buttons, Tomorrow in Today and Study hub
  opens. Today always opens at its full height.

## 0.13.1 — 2026-11-22

### Added
- Your wallpaper behind the keys (Settings → Drawer and search → Keyboard → Look): WM Keyboard's background becomes the
  part of your wallpaper the keyboard covers, and changes with every wallpaper you set in the launcher. Android does
  not let a keyboard read the wallpaper's picture (WM Keyboard only gets its colours), so the launcher hands it the
  picture, either blurred and dimmed the way search shows the wallpaper (the keyboard carries search's background on),
  or sharp like the home screen. Set it up once on that page: let WM Keyboard read your photos, let other apps control
  it, and add the two themes "Liquid wallpaper 1" and "2"; the launcher switches between them so WM Keyboard reads each
  new picture at once. "Try it now" does a change on the spot and says what WM Keyboard answered.
- A second line under the clock, smaller: what comes after, the tasks left, and an exam within two weeks (amber, red
  from three days, in hours). Settings → Study companion → Second line.

### Changed
- The line under the clock, reimagined: it no longer repeats the pill. While the pill counts a focus down, the line
  shows the block's next step with a ✓ that ticks it in your calendar (then the next step, then "mark it done"); a
  block without steps shows what comes after it. In a class it says until when and in which room; before a class, in
  how long and where; with more than an hour free, "Free until 14:00" and what comes then. Leaving in the morning,
  "present?", the rest after getting home, the evening check-in, a block to mark, the tasks and tomorrow stay. The
  "Study block" widget shows the same.

### Fixed
- Search after a wallpaper change: the first time, the pill went up too high and stayed there (WM Keyboard, rebuilt
  with its new colours, says it is taller for a moment, then comes down). The pill now keeps to the keyboard's usual
  height, and comes down onto the keyboard whenever the keyboard settles lower while search is open.
- The study hub was redrawn every second while a focus ran (the pill's countdown behind it), at about a tenth of a
  second per frame: the countdown now waits while the hub, search or the drawer covers it. Sheets with a picture on
  their board no longer blur it again on every frame.

## 0.13.0 — 2026-11-21

### Added
- The live pill: a new item in the pill shows what is happening now, and changes as it does. The focus timer counts
  down to the end of its block; a class or block starting soon counts down ("Analyse in 12 min"), the one running
  shows a small ring and the minutes left; what is playing shows its cover and title with its own play/pause (a tap
  opens the app playing it); and when nothing else is on, the flashcards due today. When something changes, its
  capsule takes the new content and the pill swells and settles like a drop. It takes no room while nothing is
  happening. It is in the pill already (search, live, date); Settings → Pill → Layout sets what it shows, how long
  before a class it counts down, and the change of shape. What is playing needs notification access (the switch "Quiet
  during blocks" uses); the Pill page offers it when it is off.
- Flashcards one tap away: while cards are due, a small count rides on the live item. A tap or a long press on it
  opens a quick review over the home screen, without search: the cards one after the other, turned over and answered
  as in search (wrong comes back tomorrow, right waits longer), closing by itself after the last one. Drag it down or
  go back to close it sooner.
- Search everything: besides apps, search finds people from your contacts, events of your calendars (a month back to
  six months ahead), your notes for the evening check-in, your flashcards and options of Settings. A person opens
  their card, an event opens in your calendar app, a flashcard opens in the quick review, an option opens its page in
  Settings with the option lit up. Accents do not matter ("revision" finds "Révision"). Contacts are read only after
  you allow them, from a row search offers once; each kind can be turned off in Settings → Search → More.

### Changed
- Search opens in one motion: the pill only rises, straight to just above the keyboard, and the keyboard rises with it
  from the first frame (a picture of it stands in until the real one is ready, which takes a moment on some phones).
  Closing takes the keyboard down with the pill. The liquid stretch follows the pill's own speed, and settles without
  a wobble when Bounce is 0; Speed and Bounce stay in Settings → Search → Behaviour. The picture of the keyboard is
  taken through the redirect service: if it never shows, switch that service off and on once in Android's
  accessibility settings.
- Closing is smoother everywhere: folders, menus and sheets leave as a picture of themselves, shrinking back into what
  opened them (a folder into its icon, a menu into the app it came from) or sinking away, on a spring without bounce.
  Sheets follow your finger when you drag them down, and Android's back gesture shrinks them as your thumb moves.
- The keyboard theme (Settings → Drawer and search → Keyboard) is now built on your own WM Keyboard theme file, so its
  board, toolbar and chips stay yours and only the keys and popups take the launcher's colours. No picture is put
  inside it any more, so the toolbar is sharp, and "Follow wallpaper colors" is on: after one import, WM Keyboard
  recolours it by itself at every wallpaper change. "Use another file" takes another theme as the base.
- Board photos: every camera app on the phone can be chosen, also those that cannot hand a photo back to another app;
  those open as they are, and when you come back the photo picker opens on your newest photos and saves the one you
  pick in its class's folder.

### Removed
- "WM Keyboard layout while searching" and the Liquid plugin for WM Keyboard: the layout switch redrew the keyboard
  while it slid in, and the plugin could only pass text through the share sheet. Settings → Drawer and search →
  Keyboard → Behaviour now shows how to bind a WM Keyboard mode to the launcher instead, which applies before the
  keyboard is drawn.

### Fixed
- Opening Settings at a page from the launcher (Customise, a gesture or button set to open a page, the drawer's menu,
  an option found by search) always shows that page now. When Settings had been left open in the background on
  another page, it used to come back on that page instead.

## 0.12.0 — 2026-11-21

### Added
- Flashcards with repeats: launcher-data can now carry several cards (`flashcards`), and the launcher keeps every card
  it reads in a deck on the phone. Wrong brings a card back tomorrow; right waits longer each time (1, 3, 7, 14, then
  30 days). Search's Flashcards card shows the card that has waited longest, how many more are due today, then "All
  done for today" and when the next ones come. A wrong answer still writes its note for the evening check-in. The
  single card of before still works, and the deck with its progress goes into your backups.
- Formulas on flashcards: LaTeX between `$…$` (inside a sentence) or `$$…$$` (on its own line) is drawn on the phone,
  without the internet: subscripts and superscripts, fractions, roots, integrals, sums and limits with their bounds,
  Greek letters, arrows, ∞, ℝ and text.
- Settings → Drawer and search → Keyboard, for WM Keyboard:
  - "WM Keyboard layout while searching": while search is open the keyboard switches to the layout you pick from its
    list, and back to yours afterwards (WM Keyboard › Privacy › Let other apps control the keyboard must be on).
  - "A keyboard theme in your colours": a WM Keyboard theme made from your launcher theme with today's wallpaper
    colours (and the wallpaper behind the keys if you like), with a preview; open it in WM Keyboard, save it or share it.
  - "Install the Liquid plugin": a plugin for WM Keyboard's Plugins tool that hands what you type to Liquid's search,
    or gets it ready to ask Claude.
- "Liquid" in the text selection menu of any app, and "Search in Liquid" in the share sheet: search opens with the
  text. Other apps (Tasker and the like) can open search with `dev.liquid.launcher.action.SEARCH`.

### Changed
- Search and the drawer's field no longer get autocorrection or an automatic capital (app names stay as you type
  them), and the keyboard shows a Search key; in Ask Claude mode it is ordinary text with a Send key.
- Search's "Daily flashcard" card is now "Flashcards" (Settings → Search → Layout → Cards).

### Fixed
- 0.11.3: with search open and its keyboard up, opening recents or a dialog over the launcher could drop the search
  field under the keyboard until you came back. The launcher now lays itself out without the keyboard only when an
  app was just started from it.
- Calendar descriptions edited on Google Calendar's web page: characters it writes as numeric codes (such as `&#58;`
  for a colon) are read as those characters, in launcher-data and in study blocks.

## 0.11.3 — 2026-11-21

### Added
- Settings → Drawer and search → Search → Layout: the search pill's height, its width and its gap above the keyboard,
  each shown in the page's preview.
- Settings → System → Redirect → Look: "Try the arrival" shows the system's home screen, so you see the launcher come
  back the way it is set.

### Changed
- Search: the launcher slides the keyboard in itself, in step with the pill, from the moment you start swiping towards
  search. The field rides on the keyboard: never above it, never above an empty gap. If the keyboard will not be moved
  (or is not ready within 1.5 s) it comes up the usual way and the field rides on it. The debug log says which way
  each opening went, when the keyboard was ready and where the field and the keyboard were.
- Arriving after a redirect ("Arrival after a redirect", was "Content animation on return"): fading in now covers the
  whole screen, wallpaper included, over the system's home screen instead of cutting to it. "At once" arrives on the
  launcher's last picture when it is up to date, and the icons no longer disappear and come back.
- The launcher's last picture stays usable after you open an app from search: the keyboard on its way out no longer
  makes it out of date.

### Fixed
- The clock and every timer showed the old time for some seconds after unlocking. They now read the phone's clock
  when the screen turns on, at unlock, when the launcher comes back and on the system's minute tick; the debug log
  says when a minute on screen was late, and by how much.

## 0.11.2 — 2026-11-20

### Added
- Settings → Study companion → More → "Camera for board photos": choose the camera app the "Board" chip of a class
  uses (any camera on the phone, or the phone's default), and "Take a test photo" to try the whole way outside a
  class (the photo is saved in Pictures/ESSAI/Test).
- Settings → Diagnostics → "Speed check": plays the drawer, search, the home menu and the study hub on your home
  screen, with the glass as you set it and then without its blur, frosted, liquid, without shadows, without the
  theme's material and as a flat tint. Each step's cost goes to the debug log; it takes about a minute.
- The debug log's "Frames:" lines say at what refresh rate the screen ran, and each search opening says at what
  height the keyboard opened and where the field waited for it.

### Changed
- Search: the field waits at the lowest height your keyboard opened at lately, and only the keyboard pushes it up
  from there, so it no longer goes above the keyboard and comes back down. A keyboard already sliding in is no
  longer asked for a second time (that could restart it).
- Liquid glass is the default ("Kind of glass: Liquid" in the theme): the edge bends the light. A theme you saved
  keeps its own glass.
- Closing a sheet, a folder, the wallpaper screen, the speed bump card, the bulk tag sheet or the bar while picking
  apps is a quick fade (0.1 s) again: in 0.11.1 they sank back, which drew their glass anew on every frame.
- The shapes of themed buttons, pills and materials (Letterpress, wood, metal…) are worked out once per size instead
  of on every frame; the study hub spent most of each frame on them.
- The halo on the pill for a block left unmarked breathes every 5 minutes instead of every 14 seconds (each breath
  redrew the pill's glass: 600 frames a minute with nothing moving).

### Fixed
- Board photos: the camera now writes into a private file and the launcher saves it in Pictures/ESSAI/<class>.
  The photo being taken is written down, so it is still saved if the launcher is restarted while the camera is
  open, and it is kept whenever the camera wrote it, whatever the camera answers. Before, the folder appeared but
  the photo could be lost. Every step goes to the debug log.

## 0.11.1 — 2026-11-20

### Added
- Letter areas, in place of 0.11.0's letter circle: plain circles over the drawer's apps. Start a swipe inside
  one and the letters come out at its edge with the bubble, as if your finger were on them there, and follow
  your finger wherever it goes; the list follows. A tap or a long press inside an area still opens the app under
  it (or its menu): only a swipe starts the letters. Add as many areas as you like in Settings → Drawer and
  search → Letter index ("Letter areas", on the first tab): for each one the edge the letters come out of (left
  or right), where it is (across and down the apps) and its size, with Remove and Reset; colour, opacity (0 %:
  invisible, still working) and opacity while the apps scroll as before, with a live preview.
- "Letters only from the areas" (on by default): the screen's edge is left to Back; switch it off for the edge
  to pull the letters too.
- The debug log's "Frames:" lines split each frame into input and composing, layout, drawing and sync, next to
  the GPU, so a slow screen shows where its time goes.

### Changed
- Wallpaper screen: tapping a picture only picks it. It is ringed, with a check, in the sheet; your screen keeps
  its wallpaper (you see the picture full screen while you place it, and it fades back after). Apply plays your
  wallpaper transition from the Apply button, from the old wallpaper to the new one, with its icon colours and
  looks; the files and the system wallpaper are written once the transition is over.
- Smoother letter scrolling: the list glides to the letter at up to about 100 rows a second instead of jumping a
  long way at once, which built a whole screen of apps in one frame (the letters froze, bent); short moves are
  scrolled by pixels, so the list builds the next row ahead, between frames.
- Sheets, folders, the speed bump card, the "Customise" chip, the bar while picking apps, the bulk tag sheet,
  the wallpaper screen's sheet, its placing bar and "Show controls" now leave the way they came: sheets sink
  back, a folder shrinks into its icon, the chip back to your finger. Several of them vanished in one frame.
- The drawer's tag list no longer rebuilds the whole drawer on every frame while it grows, and the wallpaper
  screen no longer rebuilds itself on every frame while its sheet rises; thumbnails fade in as they load.

### Removed
- The letter circle (turned like a knob or a clock face, held to move): the letter areas replace it. A circle
  you had moved becomes the first area, where it was; "The edge pulls the letters too" becomes "Letters only
  from the areas" off.

### Fixed
- Wallpaper screen: Apply without a new picture no longer wipes the current picture's own look (blur, dim,
  saturation and vignette from "This picture"), and opening the screen shows that look rather than the one for
  all pictures.

## 0.11.0 — 2026-11-20

### Added
- The letter circle: a ring of arcs in three shades of your wallpaper's colour floats over the drawer's apps,
  by default on the right, a little above the middle, in reach of one thumb. Slide round it and the
  letters come out at the edge with the bubble, exactly as when you pull them, and the list follows. It turns
  like a knob (clockwise goes on through the alphabet, one turn for A to Z) or, if you choose, like a clock
  face (A at twelve; touching a spot jumps to its letter). It fades while you scroll the apps and comes back
  when the list stops. Hold it still to lift it, then drag it where you want it. Settings → Drawer and search →
  Letter index: on or off, how it turns, size, place, colour (wallpaper, accent or yours), opacity, opacity
  while scrolling, and how far to turn for A to Z, with a live preview.
- The wallpaper screen has a handle at the top of the sheet: pull it up for about three and a half rows of
  pictures, down for two; it stays where you leave it.
- The debug log's "Frames:" lines name the screen that was open (home, drawer, search, study hub, wallpaper
  screen…), and the system's own icon colours are logged next to the launcher's guess when they arrive.

### Changed
- The letters at the edge hide until you use them (the new default for "Show the letters"); with the circle
  on, the edge is left to Back. If you had "Always", it becomes "Hidden until you use them" once; "The edge
  pulls the letters too" gives the edge back. "Show the letters" moved to the Letter index's first tab, and
  settings search finds it by "fade" or "hide".
- Opening search: the field goes to the height your keyboard opens at, not the height it grew to while you
  typed (a suggestion strip, emoji); if it still lands elsewhere, the field eases there. A keyboard request
  the phone dropped is made again after 200 ms (it was 350).
- Picking a picture in the wallpaper screen plays your wallpaper transition (the ripple starts from the
  picture you tapped), as in the wallpaper strip; Apply then only closes the sheet. The pictures show two
  rows and a bit (one and a half before).
- Icons in "System colours": right after a new wallpaper or layout they take the colours Android will work
  out (Material You's tonal spot, computed the same way), so they no longer change a second time when MagicOS
  reports its colours seconds later; if MagicOS still differs, the icons fade over in 0.6 s instead of jumping.
  The launcher waits up to 45 s for the system's colours (20 s before).
- Faster redirects: MagicOS draws its home screen smaller while going home, and the launcher now sees that
  against the screen (it compared it with its window, which MagicOS shrinks too), so most redirects skip the
  quarter-second wait that keeps a recents swipe from being taken for going home.
- Study hub: the buttons and chips that scroll with the day are drawn without sampling the glass behind them,
  and the ones that stay put no longer redraw their glass on every frame of a scroll, so scrolling the day is
  lighter. Dragging the letters: a long way is jumped and only its last rows glide.
- The Letter index page's preview runs through the letters twice and then rests (it ran for as long as the
  page was open); changing an option plays it again.

### Fixed
- Drawer: "Side margins" works on both sides again (0.10.3's room for the letters overruled it on their side).
- The wallpaper screen's "Blur and dim" tab was cut to "Blur and".
- The drawer motion preview in Settings no longer writes "drawer: open/close" to the debug log every 1.7 s.

## 0.10.3 — 2026-11-18

### Added
- Two clock designs in the clock's gallery (edit mode → Customise on the clock). Tall: tall condensed digits
  with a soft bevel, the colon as two round dots and a small bold date above. Stacked: hours over minutes in
  big, heavy, rounded digits in a light tint of the wallpaper's colour, with the date and the study line
  above them. Both follow the clock's colour, size, weight, font, fill and shadow.
- Settings search also finds what a page edits with its own editor: the search page's cards, the pill's
  items and study item, the home and app menus, the drawer's tabs and tags, and the Theme lab.

### Changed
- The stacked clock design of before is called "Two lines" (hours and minutes in two colours); clocks that
  use it look as before.
- Study → Study companion: the line under the clock and its colour, how the hub opens and how its blocks
  show are on the first tab (Layout), where you look first.

### Fixed
- With individual pills, the glass (blur, rim, bend) now flows from the home pill's to the drawer pill's as the
  drawer opens, like their colours; it used to switch at the end.

## 0.10.2 — 2026-11-18

### Added
- "Customise the pill" is an action of its own: choose it for the pill's long press (or tap or swipe) to
  get the chip that opens the pill's settings page.
- The letter index (String) can sit lower and shorter: "String: top end" and "String: bottom end" in
  Settings → Drawer and search → Letter index → Layout. Only that stretch of the edge takes your finger;
  the rest of the edge keeps Back.
- "Letter colour" for the index (Look tab): from the wallpaper by default, or the theme's text, the
  accent, your own colour, or white and dark as before.
- In the Theme lab: "Search bar tint" and "Material on the pills" (Colours → Pills), the preset
  "Before 0.10.2", and Blueberry (the fixed blue) one tap away for the accent.
- On the search page, typing "!" lists the study commands and typing "?" lists your Claude prompts.
- The frame meter also measures dragging the letter index: "Frames: … letter index" lines in the
  debug log.

### Changed
- The pills are liquid glass again: the home and drawer pills have no dark fill, only the theme's own
  frost and its see-through colour. The search bar keeps a tint, a third as strong as before.
- Your WM Keyboard theme "wallpaper stoped" is the default theme, for every button, chip, round button,
  sheet, menu, card and the pills. Every colour follows the wallpaper and keeps its own transparency:
  buttons, menus, sheets and cards take its dark colour, chips its muted one, the main button, the
  accent and pressed buttons its vibrant one, text its light one. Text turns dark where light text
  would not read. Your phone switched to it once; the look you had is the preset "Before 0.10.2".
- A long press on the pill runs its own action again (Settings by default) instead of showing
  "Customise the pill". The Customise chip stays on the dock, folders, the search page and the hub.
- The study hub opens at full height with the whole day: the block now or next, the timeline, tasks,
  tomorrow. Collapsed is still a choice ("Study hub opens").
- Block cards in the hub follow "Blocks in Today": in compact mode a block shows its title, time and
  step count, and a tap shows its steps and buttons (the block now or next too).
- The line under the clock, its ring and its ✓ take the clock's own colour (from the wallpaper when
  the clock takes it there), with the clock's own soft shadow instead of a halo.
- The search page is calmer: the field, your apps, one study card (the block now or next with today's
  progress) and one Ask Claude chip. "Today · 24 days to …" opens the calendar month and the exam
  countdown. Every other card can be added back in the search page's settings.
- The drawer's tag list works from the bottom: Clear and Done, the search field above them and your
  pinned tags right above it, with the list growing upwards. The pin is on the left of each tag, the
  tick on the right.
- The letter index follows the finger more smoothly: each edge's string has its own spring, the
  letters fade across between edges instead of jumping, and the letters near the finger grow and turn
  bold gradually.

### Fixed
- The block now or next appeared twice in the hub (its card and the timeline).
- The hub's header ("0/3 …") and its row of chips ("Quiz m…") were cut; the chips now wrap.
- On the search page the calendar was cut under the status bar and the chip rows ran off the edge.
- The index letters touched the last column's labels in the drawer; the list now keeps a lane clear.
- "Like the clock" for the line under the clock used the screen's text colour, not the clock's.
- "Export for AI" listed options as changed when their stored value was the default (for example
  Press motion "squishy"); Settings showed a dot on them too. Only real changes count now.

## 0.10.1 — 2026-11-18

### Added
- The Theme lab (Settings → Look): every option of a WM Keyboard theme, in nine groups (Glass, Material,
  Textures, Colours, Shape and size, Press effect, Moving background, Background image, Extras) and Pills. A large
  live preview shows a sample, the home screen, the drawer or search, and every change is applied at once. Undo
  and redo, reset per group, and a long press on an option to reset it, explain it or copy its id. Options that
  only matter with another one are greyed, with the reason.
- Presets in the lab: your keyboard backup, the look you had before this version, the default. Import and export
  of `.wmtheme.json` files, and "Export my tuning" (only what you changed).
- Any colour of the theme can follow the wallpaper: its dominant, vibrant, muted, dark or light colour.
- The three pills (home, drawer, search) share one look, or each has its own; "Copy from" copies one to another.
- The theme reaches every surface: sheets, menus, cards, fields, checkboxes, the pills, the hub. Buttons take the
  keyboard's material (caps, metal, wood, leather, paper, neon…) with its edge and label effect, textures, the 11
  shapes, sizes, gaps, fonts, the press motion, the light under the finger and particle bursts. The moving
  background moves over the home wallpaper; the background picture and stickers sit behind sheets; the blur
  behind sheets blurs the home screen while one is open.
- A frame meter: while the home screen keeps drawing (a moving background), the debug log says every ten seconds
  how many frames were late and what was on screen, so the cost of an effect is known on the phone itself.
- "Customise …" on the home screen: a long press on the dock, an open folder, the search page or the hub (and on
  the pill, while its long press is left on Settings) shows one glass chip that opens that surface's settings page.
- Every option can be held for Reset, Explain (what it does, where it lives, its default, range, what it needs,
  whether layouts keep it, its id) or Copy id.
- Backup and Claude (Settings → System): "Back up now", with or without wallpapers. A backup every day into a
  folder you choose (on the phone or a cloud drive), keeping the newest seven copies. Restoring first shows what
  the backup holds and every option it would change (now → then); a backup without wallpapers keeps only the
  library pictures the phone has.
- Tune with Claude: "Send to Claude" shares every option (what it does, its range, default and value now) with your
  question and the rules for answering (only a JSON list of changes) to the Claude app; "Export for AI" saves the
  same as a Markdown file. Paste Claude's answer back: every change is listed before anything happens, entries that
  are not valid (an unknown option, a wrong kind of value, out of range) are shown in red and left out, and "Undo"
  puts everything back in one tap. The launcher makes no network call for this.
- Picking many apps in the drawer: hold an app and choose Select, then tap the others. A bar offers Tag, Untag,
  Hide and Add to home for all of them at once.
- The Now card and the Today widget have their own "Customise" sheet in edit mode, like the date and battery
  widgets: a glass card or none, corners, text or accent colour, and which parts show (the block's tasks and its
  buttons; tasks and times).
- With the drawer's tabs at the top, their pill rises out of the home pill as the drawer opens and sinks back into
  it as it closes, following the finger.
- The layouts sheet shows real previews: each layout's home page with its own wallpaper (or the one on screen) and
  the apps' real icons, instead of dots.
- A layout's wallpaper can be any picture of the library: hold the layout in the layouts sheet → "Choose its
  wallpaper…", then tap a picture.
- A layout for a time of day: choose it on the Layouts page, with its hours (from, until, over midnight too) and
  days (Monday to Friday, the weekend, every day). It comes in and goes by itself like the trip-home and exam-week
  layouts, which come first; the layout from before comes back unless you switched by hand.
- Each wallpaper can keep its own look: in the wallpaper screen, "Blur and dim" → "This picture": blur, dim,
  saturation and a vignette, used whenever that picture is the wallpaper.
- "Tint colour" of the glass can be "The wallpaper's colour": every glass surface takes the wallpaper's muted tone
  and follows it when the wallpaper changes.
- A tag's own list: in the drawer's tag list, the apps button beside a tag opens every app with a check, and a
  search, to tag or untag many apps in one place.

### Changed
- The study hub opens collapsed: the block now or next, with "The whole day" one tap away (or push the list up,
  or tap the handle); it springs between the two heights and any spring can be caught by the finger. "Study hub
  opens" in Settings → Study brings back the whole day at once.
- The hub reads over any wallpaper: "Dim behind the hub", "Blur behind the hub" (the home screen blurs as the hub
  grows), and "Text in the hub" (automatic: light over a dark hub or a strong dim; or always light or dark).
- The line under the clock picks its colour for the wallpaper behind it (dark over a light picture, light over a
  dark one) with a soft halo; it can also follow the clock, or be always white or always black.
- Settings in seven entries: Home, Drawer and search, Study, Look, Wallpaper and layouts, Motion and feel, System.
  Each holds pages, one per surface (Pill, Dock, App drawer, Letter index, Liquid glass…); a page keeps its live
  preview at the top and shows its options in tabs: Layout, Look, Behaviour, More. A dot marks what you changed,
  the tabs count it, and "Reset" resets one tab.
- Search shows where each option lives (Home › Pill › Behaviour) and opens its page on its tab with the option lit
  up; "Recently changed" does the same. Search also matches page and entry names.
- An option that only matters when another one is on stays in its place, greyed, and says why ("Only when
  “Haptic feedback” is on") instead of disappearing.
- Merged pages: Drawer motion into App drawer (Behaviour), Hand-over into Redirect, Detection with Exclusions and
  safety, Home menu with Long-press menu (Menus). Effects and touch is split into Press and touch and Moving
  wallpaper. Renamed: Theme → Colours and fonts, Scroll index → Letter index, Saved layouts and backup → Layouts
  (backup moved to System → Backup and Claude). Setup checklist, Diagnostics, Calibration, Debug log, Updates and
  About are in System; the Theme lab is in Look. No option was removed and none was reset: their stored names are
  unchanged, and links to the old sections open the page that has their options.
- The accent is a fixed blue (Blueberry, #5484ED) unless you had chosen your own colour. The main button keeps
  its block colour.
- The search bar and the other pills are dark by default when a theme does not say otherwise.
- A theme's moving background and press splash take the place of the launcher's own while the theme has one.
- Backups now include the theme's pictures (its background, textures and stickers).

### Removed
- The theme editor of 0.9.14 (Settings → Buttons → Edit the theme): the Theme lab replaces it, with every option
  it had.
- Keyboard options that mean nothing in a launcher are kept in the theme file but not shown: the suggestion bar,
  toolbar, one-handed panel and navigation bar colours, landscape and animated backgrounds, popup placement,
  gesture trail width, sounds, key lighting, per-key overrides, and the "meld" splash (letters merging between
  keys).

## 0.10.0 — 2026-11-17

### Added
- This changelog. The Updates screen shows what a new version brings before you install it, and lists every
  version under "All changes". After an update, a "What's new" card appears once above the pill ("Read all" shows
  everything, "Got it" hides it).

### Changed
- Sheets can no longer run off the screen: at most 85 % of the space above the keyboard, the title and the
  buttons stay in place and the middle scrolls. The keyboard lifts the whole sheet, so the field you type in stays
  in sight.
- An app's Tags (from its long-press menu) open as a sheet: the list of tags scrolls, and the "New tag" field stays
  at the bottom with a + button, however many tags you have. With more than eight tags, a search narrows the list.
- The drawer's tag list uses the whole height left and ends above the drawer's pill, so Clear and Done are always
  visible.
- The layouts sheet and a widget's Customise sheet use the same sheet.
- Long menus (an app's long press, a tab's menu) and big folders scroll inside their card.
- Lists in dialogs (choices in Settings, colour pickers, list editors) scroll.
- A new version is published only when it is meant to be: two releases at most per working session, each with
  its changelog entry. Builds in between are only tested.

### Fixed
- With nine tags or more, the "New tag" field of an app's Tags could not be reached.
- The drawer's tag list hid its Clear and Done buttons behind the drawer's pill.
- 0.9.22 and 0.9.23 were never published: their build was fine but the emulator test failed on a Home-button check
  that ran while the accessibility service was reconnecting, and on a clock-line check that did not expect the
  evening check-in after 22:30. Both checks were wrong, not the launcher; they arrive with this version.

## 0.9.23 — 2026-11-17

*Not published on its own: it came in 0.10.0.*

### Added
- The calendar widget has its own "Customise" sheet in edit mode: a glass card or none, corner size,
  colour (text or accent), the month grid or a compact week, and the next events under it. It changes as
  you choose.

## 0.9.22 — 2026-11-17

*Not published on its own: it came in 0.10.0.*

### Added
- The date and battery widgets have a "Customise" sheet in edit mode, like the clock: size, weight,
  colour, font, and which parts show (weekday, month, year; ring, percentage, "charging").

## 0.9.21 — 2026-11-17

### Added
- Layouts for a while: hold a layout in the layouts sheet and switch to it for 30 minutes, 1 hour or
  2 hours. When the time is up the previous layout comes back, unless you changed layout by hand. "Keep it"
  stays on the new one.

## 0.9.20 — 2026-11-17

*Not published on its own: it came in 0.9.21.*

### Changed
- Every animation follows the motion speed setting (26 of them used a fixed speed before).
- Every vibration follows the haptics switch and strength (the letter index and the tag strip had their own).

## 0.9.19 — 2026-11-17

*Not published on its own: it came in 0.9.21.*

### Added
- Past papers for exam week: choose a folder with one sub-folder per module. In the week before an exam
  the search page shows a "Past papers" card, the next exam's module first; a tap opens a paper in your PDF
  app.

## 0.9.18 — 2026-11-17

### Added
- Battery saving on the trip home: under 30 % and not charging, the glass is frosted, other apps' widgets
  rest and the moving wallpaper stops, until you are home or charging.

## 0.9.17 — 2026-11-17

*Not published on its own: it came in 0.9.18.*

### Added
- Other apps' widgets take the launcher's look: their solid backgrounds give way to the wallpaper or the
  glass, and their text takes the launcher's colour, after every update they send. A switch for all of
  them and one per widget.

## 0.9.16 — 2026-11-17

*Not published on its own: it came in 0.9.18.*

### Added
- Quiet during study blocks (off by default): notifications wait until the block ends, then a summary says
  what came. Calls, alarms, ongoing ones, chosen people, school mail and apps tagged "important" get
  through. Nothing is lost: Android gives the held ones back at the end of the block.

## 0.9.15 — 2026-11-17

*Not published on its own: it came in 0.9.18.*

### Changed
- Switching tags in the drawer glides: one selection slides from chip to chip, and apps glide to their new
  places instead of jumping.
- Typing `!` or `?` first in the drawer's field hands over to the search page, where the study commands and
  questions to Claude run.

## 0.9.14 — 2026-11-17

### Added
- A theme editor (Settings → Buttons → Edit the theme): every colour and its opacity, border, shape,
  corners, sheen, glass, shadow and glow of buttons, the main button, chips and round buttons, the frost
  under them, the accent and the glass tint, with a live preview.

### Fixed
- A sheen on a button now covers the whole button at any size.

## 0.9.13 — 2026-11-17

*Not published on its own: it came in 0.9.14.*

### Added
- Your WM Keyboard theme styles every button, chip and round button by default. Themes can be imported
  (WM Keyboard themes and backups) and exported.

### Changed
- The theme's accent and glass colour were applied once where you had not chosen your own.
- "Tune the glass" stays still unless you press Move.

### Removed
- The launcher's own button style is no longer the default; it stays available as an option.

## 0.9.12 — 2026-11-17

*Not published on its own: it came in 0.9.14.*

### Added
- Real liquid glass: light is bent through the rounded edge of each glass surface, split into colours,
  caught on one edge and shaded on the other.
- "Tune the glass": live sliders and presets (Real glass, Clear, Frosted, Thick, Subtle, Your keyboard).

### Removed
- The glass library's lens effect is replaced by the new glass. It stays as the fallback when a phone
  cannot run the new one, and as a setting.

## 0.9.11 — 2026-11-17

### Added
- Layouts that switch by themselves: one for the trip home (after the last class until you are home) and
  one for exam week; the previous layout comes back afterwards unless you changed it by hand.
- The hub's "On the way home?" card shows what the check-in planned for the trip.

## 0.9.10 — 2026-11-17

*Not published on its own: it came in 0.9.11.*

### Removed
- The glass box behind the calendar, Now card and Today widgets. They now sit on the wallpaper; the card
  is an option.

## 0.9.9 — 2026-11-17

### Added
- Sunday review card on the search page: the week's blocks, focus time, absences and days to the next
  exam; a tap reviews the week with Claude.

## 0.9.8 — 2026-11-17

*Not published on its own: it came in 0.9.9.*

### Added
- The drawer's search field shows the study glance and has a one-tap Ask Claude.
- A size setting for the tag button (bigger by default, 50 dp).

## 0.9.7 — 2026-11-17

*Not published on its own: it came in 0.9.9.*

### Added
- Glass takes on the colour of the current study block's module.
- "Photo of the board": the camera saves the photo straight into a folder named after the class.

## 0.9.6 — 2026-11-17

*Not published on its own: it came in 0.9.9.*

### Changed
- The drawer's letter index is now a short rail within thumb reach, with a magnifier while you drag. It no
  longer triggers Back by accident.

### Removed
- The full-height letter strip on the edge is no longer the default; it stays as an option.

## 0.9.5 — 2026-11-17

*Not published on its own: it came in 0.9.9.*

### Added
- Data from the evening check-in: confirmed exam dates (≈ until confirmed), an absence meter per module
  (marked unverified), the grade average once every coefficient is known, and a daily flashcard that turns
  over.

## 0.9.4 — 2026-11-17

### Added
- Rest after getting home: a rest ring, then a Start button for the evening's first block.
- Wind-down: from 22:30 the wallpaper loses colour and the evening check-in comes first.
- Speed bump: during a study block, apps tagged "distracting" wait behind a card for 5 seconds.
- Icon motion: press speed, an optional wobble while editing, and icons that land when you come back.

### Removed
- Nine of the eleven press motions. Squish (crisper), Tilt and Off remain.

## 0.9.3 — 2026-11-17

*Not published on its own: it came in 0.9.4.*

### Added
- A study-first search page: cards you put in your order (widgets, timeline, exam countdown, next block,
  study commands, Ask Claude, apps).
- Commands `!next`, `!exam`, `!plan`, `!abs`, and `?question` for Claude.
- "Leave by" before the first class, "present?" after each class, a pulse when a block ended without a
  mark, and "Reschedule".

### Fixed
- The calendar on the search page is no longer cut off at the bottom.

## 0.9.2 — 2026-11-17

### Added
- The pill's study item is yours: an icon, an app's icon, your picture or a liquid circle; frame, size,
  colour and day ring. Every pill item can have its own tap, long press and swipes.
- A long press on the study item writes a note for tonight's check-in.

## 0.9.1 — 2026-11-17

### Added
- The study hub ("Today"): grows out of the pill on a spring and shrinks back under your finger, with the
  timeline, the block now or next, tasks, notes, tomorrow, quick notes and Claude prompts.
- Arrival home (home Wi-Fi, the charger or "I'm home") and "Shift tonight", which moves the evening's
  blocks.
- A double tap on the clock opens the hub with the note field ready.

### Removed
- The old Today panel: the hub replaces it.

## 0.9.0 — 2026-11-17

### Changed
- Going home during a call now redirects as usual. The old switch "Do not redirect during calls" is
  replaced by "During calls" with three choices.

### Fixed
- Going home during a phone or Messenger call stayed on HONOR Home.
- The drawer and keyboard no longer flash on the way home after opening an app from the drawer.
