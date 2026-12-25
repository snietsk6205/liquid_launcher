#!/usr/bin/env bash
# End-to-end check on an emulator: installs the release APK, enables the accessibility
# service and verifies the redirect against the emulator's launcher (same QuickStep base as
# HONOR Home): home redirects, recents is left alone, leaving recents redirects.
#
# Usage: smoke.sh [all|redirect|drawer|study]. D187: CI runs the three parts at the same time, each on its own
# emulator (about 4 minutes each instead of 12 in a row); "all" (the default) runs every check in one go, in the order
# they always ran. Each part starts the same way (install, accessibility, first start, the redirect's warm-up) and
# then runs its blocks:
#   redirect  1 to 7b (redirect, recents, screen off, Settings, glass benchmark), 14c letter index, 12b another app's
#             widget and the updates screen, 15 and 16 (shaders), 20 the restart timer's restart (0.19.0)
#   drawer    8b What's new, the drawer, 9c thirty tags, 9d picking (uses 9c's tags), search, the home menu, the
#             wallpaper screen, edit mode, the Today panel on a fresh install; 11b the wallpaper library (0.16.0);
#             19 the frame bench with Med's theme (0.19.0); 21 Liquid Vault's door, with the real Liquid Vault (0.21.0)
#   study     14b to 14g (each uses the test calendar 14b makes), 14h the board camera, 18 the calendar from the
#             clock's date (0.16.0; shows 14b's events), 17 speed check (its study hub step needs the study companion
#             14b switches on)
set -u

PART=${1:-all}
case "$PART" in
  all)      BLOCKS="redirect settings drawer library bench study calendar index widget shaders restart speed vault" ;;
  redirect) BLOCKS="redirect settings index widget shaders restart" ;;
  drawer)   BLOCKS="drawer library bench vault" ;;
  study)    BLOCKS="study calendar speed" ;;
  restart15) BLOCKS="restart" ;;
  *) echo "smoke.sh: unknown part '$PART' (all, redirect, drawer, study or restart15)"; exit 2 ;;
esac

PKG=dev.liquid.launcher
HOME_ACTIVITY="$PKG/.MainActivity"
SETTINGS_ACTIVITY="$PKG/dev.liquid.launcher.feature.settings.SettingsActivity"
SERVICE="$PKG/dev.liquid.launcher.feature.redirect.LauncherAccessibilityService"
OUT=out/smoke
LOG="$OUT/launcher.log"
FAILS=0
mkdir -p "$OUT"

# 0.11.2: how long each section took, printed at the end next to the result (where CI's minutes go).
SECTION_NAME=""
SECTION_START=$SECONDS
SECTION_TIMES=""
section() {
  if [ -n "$SECTION_NAME" ]; then
    SECTION_TIMES="$SECTION_TIMES
$(printf '%5d s  %s' $((SECONDS - SECTION_START)) "$SECTION_NAME")"
  fi
  SECTION_NAME=$1
  SECTION_START=$SECONDS
  [ "$1" = "-" ] || echo "== $1"
}

APK=$(ls out/*.apk | head -1)

# 0.11.2: a phone still busy with its first-boot work starves the launcher into "not responding" (run 101); wait until
# it is calm (at most 3 minutes, never a failure).
section "Waiting for a calm phone"
bash ci/settle.sh 180
section "Installing $APK"
# Android 15 refuses accessibility for apps with no installer ("restricted settings"), so
# install as if from a store and allow restricted settings, like the user does by hand.
adb install -r -i com.android.vending "$APK" || adb install -r "$APK" || { echo "FAIL: install"; exit 1; }
adb shell appops set "$PKG" ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null || true

# The launcher's own log lines, captured as a stream so nothing is lost to buffer rotation.
adb logcat -c
adb logcat -v time -s LiquidLauncher:I > "$LOG" 2>/dev/null &
LOGCAT_PID=$!

top_activity() {
  adb shell dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity|mResumedActivity' | head -1
}

# 0.11.2: every wait that took 5 s or more, or gave up, is listed at the end ("SLOW WAITS"), next to each section's
# time. Listing them changes no wait: each succeeds and gives up exactly as before.
WAIT_NOTES=""
note_wait() { # <started at> <status> <what> : returns <status>
  local took=$((SECONDS - $1)) how=""
  [ "$2" -ne 0 ] && how=", gave up"
  if [ "$2" -ne 0 ] || [ "$took" -ge 5 ]; then
    WAIT_NOTES="$WAIT_NOTES
$(printf '%5d s  %s%s  (%s)' "$took" "$3" "$how" "${SECTION_NAME:-start}")"
  fi
  return "$2"
}

# wait_top <pattern> <seconds> : succeeds once the resumed activity matches.
wait_top() {
  local pattern=$1 seconds=$2 i start=$SECONDS
  for i in $(seq 1 $((seconds * 4))); do
    if top_activity | grep -q "$pattern"; then note_wait "$start" 0 "top: $pattern"; return; fi
    sleep 0.25
  done
  note_wait "$start" 1 "top: $pattern"
}

# wait_until <seconds> <command…> : succeeds as soon as the command does (checked every 0.25 s); fails after <seconds>.
# 0.11.2: the fixed sleeps that waited for something to happen wait for it instead, up to a timeout at least as long.
wait_until() {
  local seconds=$1 i start=$SECONDS
  shift
  for i in $(seq 1 $((seconds * 4))); do
    if "$@" >/dev/null 2>&1; then note_wait "$start" 0 "until: $*"; return; fi
    sleep 0.25
  done
  note_wait "$start" 1 "until: $*"
}

# wait_screen <name> <text> <seconds> [exact] : dumps the screen until the text is on it; the last dump stays as <name>.
# A screen that is still moving cannot be dumped (uiautomator: "could not get idle state"): it is tried again.
wait_screen() {
  local name=$1 text=$2 end=$((SECONDS + $3)) mode=${4:-} start=$SECONDS
  while :; do
    dump "$name"
    if on_screen "$name" "$text" $mode; then note_wait "$start" 0 "screen: $text"; return; fi
    if [ "$SECONDS" -ge "$end" ]; then note_wait "$start" 1 "screen: $text"; return; fi
    sleep 0.4
  done
}

# wait_log <pattern> <seconds> : succeeds once the launcher log contains the pattern.
wait_log() {
  local pattern=$1 seconds=$2 i start=$SECONDS
  for i in $(seq 1 $((seconds * 2))); do
    if grep -q "$pattern" "$LOG"; then note_wait "$start" 0 "log: $pattern"; return; fi
    sleep 0.5
  done
  note_wait "$start" 1 "log: $pattern"
}

ANR_DIALOGS=0

# The reason the system gave for the last "not responding", and the launcher's main thread at that moment (from the
# newest trace in /data/anr, which needs root: the emulator image has it).
anr_trace() {
  echo "      -- why: the system's ANR report"
  adb logcat -d -b system,main 2>/dev/null | grep -A6 "ANR in dev.liquid.launcher" | tail -14 | sed 's/^/        /'
  local f
  f=$(adb shell su 0 sh -c 'ls -t /data/anr/ 2>/dev/null | head -1' 2>/dev/null | tr -d '\r')
  if [ -n "$f" ]; then
    echo "      -- the launcher's main thread in /data/anr/$f"
    adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | awk '/^"main"/{p=1} p{print; n++} p&&/^$/{exit} n>45{exit}' | sed 's/^/        /'
  else
    echo "      (no trace file readable)"
  fi
}

# A slow emulator (software GPU on a busy runner) can miss the system's 5-second input
# timeout, and the "isn't responding" dialog then covers the screen for every later step.
# Dismiss it with "Wait", as a user would, and count it; crashes are still checked strictly.
# D187: the window list says whether such a dialog is up (its window is titled "Application Not Responding: …", as
# close_dialogs below reads it); only then is the screen dumped to find "Wait". Before, every call dumped the screen,
# about 3 s each and some 25 calls a run. A window list that cannot be read falls back to the dump.
anr_window() {
  local windows
  windows=$(adb shell dumpsys window windows 2>/dev/null)
  [ -z "$windows" ] || printf '%s\n' "$windows" | grep -q "Application Not Responding"
}
clear_anr() {
  local i pos
  for i in 1 2 3; do
    anr_window || return 0
    adb shell rm -f /sdcard/anr.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/anr.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/anr.xml > "$OUT/anr-check.xml" 2>/dev/null || return 0
    if grep -q "isn&apos;t responding\|isn't responding" "$OUT/anr-check.xml"; then
      pos=$(python3 ci/find_text.py "$OUT/anr-check.xml" "Wait" exact) || return 0
      echo "      (dismissed a 'not responding' dialog: the emulator is running slowly)"
      ANR_DIALOGS=$((ANR_DIALOGS + 1))
      # 0.10.4: the first time, show why: the system's reason and where the launcher's main thread was stuck.
      if [ "$ANR_DIALOGS" = 1 ]; then anr_trace; fi
      adb shell input tap $pos
      sleep 2
    else
      return 0
    fi
  done
}

pass() { echo "PASS: $1"; }
note() { echo "NOTE: $1"; }
FAILED_CHECKS=""
fail() { echo "FAIL: $1"; echo "      top: $(top_activity)"; FAILS=$((FAILS + 1)); FAILED_CHECKS="$FAILED_CHECKS
  - $1"; }
redirect_count() { grep -c 'REDIRECT (' "$LOG" || true; }

# redirect_trace : what the redirect engine said last, without the service's reconnect noise
# (every screen dump suspends accessibility services), to tell a slow emulator from a real miss.
redirect_trace() {
  echo "      last redirect lines:"
  sed -E 's/^([0-9-]+ )?([0-9:.]+) .*LiquidLauncher[^:]*: /\2 /' "$LOG" | grep 'Redirect:' \
    | grep -vE 'service (dis)?connected|system launcher:' | tail -12 | sed 's/^/        /'
}

service_up() {
  [ "$(grep -c 'service connected' "$LOG")" -gt "$(grep -c 'service disconnected' "$LOG")" ]
}

# service_ready : connected, and the system launcher resolved after the last (re)connection, which is when the
# service subscribes to its events again (a screen dump disconnects it; runs 74 and 75 pressed Home in between).
service_ready() {
  service_up && [ "$(grep -c 'Redirect: system launcher:' "$LOG")" -ge "$(grep -c 'service connected' "$LOG")" ]
}

# peek <name> : screenshot and a rough character thumbnail.
peek() {
  adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true
  echo "-- screen: $1"
  python3 -W ignore ci/ascii_shot.py "$OUT/$1.png"
}

# texts <name> [lines] : the texts on screen. Dumping the screen makes Android suspend every
# accessibility service for a moment, so wait until ours is back.
texts() {
  adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml > "$OUT/$1.xml" 2>/dev/null || true
  python3 ci/describe_ui.py "$OUT/$1.xml" "${2:-40}"
  local i
  for i in $(seq 1 40); do service_up && return 0; sleep 0.5; done
  echo "NOTE: accessibility service did not come back after the screen dump"
}

# look <name> [lines] : thumbnail and texts.
look() {
  peek "$1"
  texts "$1" "${2:-40}"
}

# dump <name>: save the screen tree (quietly) so find_text can look things up.
dump() {
  adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml > "$OUT/$1.xml" 2>/dev/null || true
}
# dump_ok <name> : the last dump is a screen tree (a screen still moving cannot be dumped: the file is then empty).
dump_ok() { grep -q '<hierarchy' "$OUT/$1.xml" 2>/dev/null; }
on_screen() { python3 ci/find_text.py "$OUT/$1.xml" "$2" ${3:-} >/dev/null; }
tap_text() {
  local pos
  pos=$(python3 ci/find_text.py "$OUT/$1.xml" "$2" ${3:-}) || return 1
  adb shell input tap $pos
}

# D187: a fixed sleep before a dump is replaced by wait_screen (above) for a text the new screen has and the one
# before it had not, or by wait_gone for a text that leaves. A dump itself takes 2 to 3 s and waits until the screen
# has been still for 1 s, so the first one is nearly always late enough; one too early only means one more dump.
# Sleeps that stay: before typing or a key press, measuring windows (idle frames, recents left alone, screen off), the
# redirect checks' own timings, the glass benchmark, pictures taken mid-swipe, and dumps whose positions are measured.

# wait_gone <name> <text> <seconds> [exact] : dumps the screen until the text is no longer on it; the last dump stays
# as <name>. Only a real screen tree counts: a dump that failed (a moving screen) is not "gone", it is tried again.
wait_gone() {
  local name=$1 text=$2 end=$((SECONDS + $3)) mode=${4:-} start=$SECONDS
  while :; do
    dump "$name"
    if dump_ok "$name" && ! on_screen "$name" "$text" $mode; then note_wait "$start" 0 "gone: $text"; return; fi
    if [ "$SECONDS" -ge "$end" ]; then note_wait "$start" 1 "gone: $text"; return; fi
    sleep 0.4
  done
}

# home_and_settle : Home, then wait until the launcher is back in front (the redirect's "launcher drawn" line) and its
# window transition is over, so the next swipe lands on it. 0.13.0: run 120 swiped while the window was still coming
# (InputDispatcher: "No new touched window"), and the swipe went to the system's gesture service instead.
home_and_settle() {
  local before i
  before=$(grep -c "launcher drawn" "$LOG" || true)
  adb shell input keyevent KEYCODE_HOME
  for i in $(seq 1 16); do
    [ "$(grep -c "launcher drawn" "$LOG" || true)" -gt "$before" ] && break
    sleep 0.5
  done
  sleep 1.5
}

# open_search : a swipe down the home screen, which opens search. 0.15.2: like the drawer's (06), a fast `input swipe`
# can reach the launcher as two or three points, short and slow, the lift's own move dropped: run 137's arrived as
# "released at 0.40, 710 px/s", under both the distance and the speed that open search, and 14g failed with search shut.
# When the launcher's log says the swipe left search shut, a second, slower one. The caller waits for the screen after.
search_released_since() { [ "$(grep -c "search: released at" "$LOG" || true)" -gt "$1" ]; }
open_search() {
  local before
  before=$(grep -c "search: released at" "$LOG" || true)
  adb shell input swipe 540 900 540 1700 250
  wait_until 3 search_released_since "$before" || true
  if search_released_since "$before" && grep "search: released at" "$LOG" | tail -1 | grep -q ": closes"; then
    echo "      the swipe left search shut ($(grep -o 'search: released at .*' "$LOG" | tail -1)): a second, slower one"
    sleep 1
    adb shell input swipe 540 900 540 1700 450
  fi
}

# D187: a fresh install shows "What's new" above the pill until Got it. The drawer part checks it (8b); the other
# parts put it away first, so their checks see the home screen they always saw (8b ran before them).
put_away_whats_new() {
  wait_screen 00-whatsnew "What's new in" 10 || { note "no What's new card to put away"; return 0; }
  tap_text 00-whatsnew "Got it" exact || true
  wait_log "what's new in .*: seen" 6 || note "the What's new card did not say it was seen"
}

focus() { adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus' | head -1 | sed 's/^ *//'; }

# 0.10.4: frames drawn while a screen sits still, from dumpsys gfxinfo's running total. A still screen draws next to
# nothing; one that keeps drawing has an animation that never ends (Med's log: the study hub area drew 600 frames in
# 30 s at 85-100 ms each). Printed for every screen measured, and once more at the end.
IDLE_REPORT=""
gfx_frames() { adb shell dumpsys gfxinfo "$PKG" 2>/dev/null | tr -d '\r' | grep -m1 'Total frames rendered' | grep -oE '[0-9]+' | head -1; }
idle_frames() {
  local label=$1 limit=${2:-20} a b n
  a=$(gfx_frames); sleep 3; b=$(gfx_frames)
  if [ -z "$a" ] || [ -z "$b" ]; then note "idle frames on the $label: gfxinfo unreadable"; return; fi
  n=$((b - a))
  IDLE_REPORT="$IDLE_REPORT
      $label: $n frames in 3 s"
  if [ "$n" -le "$limit" ]; then pass "the $label sits still when idle ($n frames in 3 s)"; else note "the $label keeps drawing while idle: $n frames in 3 s"; fi
}

section "Default launcher"
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1
adb shell wm dismiss-keyguard || true
adb shell input keyevent KEYCODE_HOME
sleep 2

section "Enabling the accessibility service"
adb shell settings put secure enabled_accessibility_services "$SERVICE"
adb shell settings put secure accessibility_enabled 1
if wait_log 'service connected' 60; then
  pass "accessibility service connected"
else
  fail "accessibility service connected"
  echo "      enabled services: $(adb shell settings get secure enabled_accessibility_services)"
  adb logcat -d 2>/dev/null | grep -iE "accessib|restricted|EnhancedConfirmation" | tail -25 | sed 's/^/        /'
fi
sleep 2

section "1. App starts"
adb shell am start -n "$HOME_ACTIVITY" >/dev/null
if wait_top "$HOME_ACTIVITY" 15; then pass "launcher activity starts"; else fail "launcher activity starts"; fi
# In every part, before the warm-up (D187): run 131 had it after, and two of its three warm-ups then waited the whole
# 20 s for the redirect engine's first window event (run 130, in this order: 1 s).
sleep 4
look 01-home 30
idle_frames "home screen"

# Warm-up (0.10.2): run 85 failed checks 2 and 3 twice right after the first start, when the redirect engine had not yet
# handled a window of the system launcher (its first event after start can come late). Press Home once here and wait
# until the engine logs its first window event, then bring the launcher back; the checks below press Home after that.
section "Warm-up: the redirect engine's first window event"
for i in $(seq 1 30); do service_ready && break; sleep 0.5; done
adb shell am start -n "$HOME_ACTIVITY" >/dev/null
wait_top "$HOME_ACTIVITY" 8 || true
sleep 1
WINDOWS=$(grep -c 'Redirect: window: ' "$LOG" || true)
adb shell input keyevent KEYCODE_HOME
SEEN=0
for i in $(seq 1 40); do
  if [ "$(grep -c 'Redirect: window: ' "$LOG" || true)" -gt "$WINDOWS" ]; then SEEN=1; break; fi
  sleep 0.5
done
if [ "$SEEN" = 1 ]; then note "the redirect engine saw its first window after $((i / 2)) s"; else note "no window event within 20 s of the first Home press"; redirect_trace; fi
wait_top "$HOME_ACTIVITY" 6 || adb shell am start -n "$HOME_ACTIVITY" >/dev/null
wait_top "$HOME_ACTIVITY" 6 || true
sleep 2

case " $BLOCKS " in
  *" drawer "*) ;;
  *) section "What's new card put away (8b checks it, in the drawer part)"; put_away_whats_new ;;
esac

# D187: the checks, in blocks; the list for this part (BLOCKS, at the top) runs after their definitions, at the end.
# A block may rely on an earlier block of the same part only (APP_LABEL from the drawer, EVENT_ID from 14b).

blk_redirect() {
section "2. Home button while on the launcher returns to the launcher"
# A freshly booted emulator sometimes shows "Pixel Launcher isn't responding"; that dialog
# is the emulator's, not ours, so close system dialogs and allow one retry.
close_dialogs() {
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
  adb shell dumpsys window 2>/dev/null | grep -q "Application Not Responding" && adb shell input keyevent KEYCODE_ENTER
  true
}
home_press_check() {
  close_dialogs
  adb shell am start -n "$HOME_ACTIVITY" >/dev/null
  wait_top "$HOME_ACTIVITY" 8 || true
  for i in $(seq 1 30); do service_ready && break; sleep 0.5; done
  sleep 2
  BEFORE=$(redirect_count)
  adb shell input keyevent KEYCODE_HOME
  # Wait for the redirect itself (a slow emulator can take several seconds to show its launcher).
  for i in $(seq 1 20); do
    sleep 0.5
    AFTER=$(redirect_count)
    [ "$AFTER" -gt "$BEFORE" ] && break
  done
  wait_top "$HOME_ACTIVITY" 6 && [ "$AFTER" -gt "$BEFORE" ]
}
if home_press_check; then
  pass "home press redirected ($BEFORE -> $AFTER)"
elif echo "      retrying once after closing system dialogs" && home_press_check; then
  pass "home press redirected on retry ($BEFORE -> $AFTER)"
else
  fail "home press redirected ($BEFORE -> $AFTER)"
  redirect_trace
fi

section "3. Going home from another app redirects"
adb shell am start -a android.settings.SETTINGS >/dev/null
wait_top "com.android.settings" 10 || echo "note: system settings did not open"
sleep 2
BEFORE=$(redirect_count)
adb shell input keyevent KEYCODE_HOME
if wait_top "$HOME_ACTIVITY" 6; then pass "app -> home redirected"; else fail "app -> home redirected"; fi
sleep 1
AFTER=$(redirect_count)
[ "$AFTER" -gt "$BEFORE" ] || { fail "redirect was logged ($BEFORE -> $AFTER)"; redirect_trace; }

section "4. Recents opened from an app is not interrupted"
adb shell am start -a android.settings.SETTINGS >/dev/null
wait_top "com.android.settings" 10 || true
sleep 1
adb shell am start -a android.intent.action.DIAL >/dev/null 2>&1
sleep 3
echo "      front app: $(top_activity)"
BEFORE=$(redirect_count)
adb shell input keyevent KEYCODE_APP_SWITCH
sleep 5
AFTER=$(redirect_count)
if top_activity | grep -q "$HOME_ACTIVITY"; then
  fail "recents stayed open (launcher came to the front)"
elif [ "$AFTER" -ne "$BEFORE" ]; then
  fail "no redirect while recents is open ($BEFORE -> $AFTER)"
else
  pass "recents stayed open"
fi

section "4b. Scrolling inside recents"
# Scroll to the previous card: the app that was shown live is replaced by a snapshot.
adb shell input swipe 250 1200 850 1200 400
sleep 5
AFTER=$(redirect_count)
echo "      top:   $(top_activity)"
echo "      focus: $(focus)"
if top_activity | grep -q "$HOME_ACTIVITY"; then
  fail "recents stayed open after scrolling (launcher came to the front)"
elif [ "$AFTER" -ne "$BEFORE" ]; then
  fail "no redirect while scrolling recents ($BEFORE -> $AFTER)"
else
  pass "recents stayed open after scrolling"
fi

section "5. Leaving recents to home redirects"
adb shell input keyevent KEYCODE_HOME
if wait_top "$HOME_ACTIVITY" 8; then pass "recents -> home redirected"; else fail "recents -> home redirected"; fi
sleep 2

section "5b. Recents opened from the launcher's own home screen"
# The everyday case. If recents were not recognised here, the redirect would close it at once.
BEFORE=$(redirect_count)
RECENTS_BEFORE=$(grep -c 'recents open' "$LOG" || true)
adb shell input keyevent KEYCODE_APP_SWITCH
sleep 6
AFTER=$(redirect_count)
RECENTS_AFTER=$(grep -c 'recents open' "$LOG" || true)
echo "      top:   $(top_activity)"
echo "      focus: $(focus)"
peek 02-recents-from-launcher
if [ "$AFTER" -ne "$BEFORE" ]; then
  fail "no redirect while recents is open ($BEFORE -> $AFTER)"
else
  pass "no redirect while recents is open"
fi
if [ "$RECENTS_AFTER" -gt "$RECENTS_BEFORE" ]; then
  pass "recents was recognised by view id"
else
  echo "NOTE: the system launcher was not the active window, so the view-id check was not exercised"
fi
# Android 13 shows the launcher itself as the live card here, so recents is confirmed by the
# thumbnail above (a scaled card with margins), not by a view id.

clear_anr
section "5c. Leaving those recents to home redirects"
adb shell input keyevent KEYCODE_HOME
if wait_top "$HOME_ACTIVITY" 8; then pass "recents -> home redirected"; else fail "recents -> home redirected"; fi
sleep 1

clear_anr
section "6. Screen off places the launcher in front"
adb shell am start -a android.settings.SETTINGS >/dev/null
wait_top "com.android.settings" 10 || true
sleep 1
adb shell input keyevent KEYCODE_SLEEP
sleep 4
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard || true
sleep 2
if wait_top "$HOME_ACTIVITY" 10; then pass "launcher in front after screen off/on"; else
  fail "launcher in front after screen off/on"
  grep -E "screen off|REDIRECT \(screen off\)|launcher drawn" "$LOG" | tail -4 | sed 's/^/        /'
fi
}

blk_settings() {
clear_anr
section "7. Settings screens open"
for screen in "" setup diagnostics log updates; do
  # --activity-clear-task recreates the activity so the new start screen is used.
  if [ -z "$screen" ]; then
    adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" >/dev/null
  else
    adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" --es screen "$screen" >/dev/null
  fi
  if wait_top "SettingsActivity" 8; then pass "settings screen '${screen:-main}'"; else fail "settings screen '${screen:-main}'"; fi
  sleep 1.5
  clear_anr
  adb exec-out screencap -p > "$OUT/04-settings-${screen:-main}.png" 2>/dev/null || true
  case "$screen" in
    "") texts 04-settings-main 12 ;;
    diagnostics) texts 04-settings-diagnostics 40 ;;
  esac
done

clear_anr
section "7.0 Transition shaders compile (0.18.0: the gl-transitions ports and shatter)"
if wait_log "transition shaders ready" 10; then
  line=$(grep -o "transition shaders ready: .*" "$LOG" | tail -1)
  case "$line" in
    *failed*) fail "every transition shader compiles: $line" ;;
    *) pass "every transition shader compiles: $line" ;;
  esac
else
  note "no transition shader line in the log yet"
fi

clear_anr
section "7b. Glass benchmark runs through all three quality tiers"
adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" --es screen glass >/dev/null
wait_top "SettingsActivity" 8 || fail "glass benchmark opens"
sleep 6
peek 05-glass-running
# A fixed wait on purpose: the benchmark runs a fixed time (three tiers of 0.7 s warm-up and 4 s measuring, longer on
# the emulator) and a moving screen cannot be read, so polling it only adds failed dumps of ~10 s each (runs 102 and
# 103: 20 to 30 s more than this wait). The dump below reads the finished screen.
sleep 12
texts 05-glass-finished 12
if top_activity | grep -q "SettingsActivity"; then pass "glass benchmark finished without leaving the screen"; else fail "glass benchmark finished without leaving the screen"; fi
# 0.9.12 (P4): once measured, the same screen tunes the real glass live, with its presets.
if python3 ci/find_text.py "$OUT/05-glass-finished.xml" "Tune the glass" >/dev/null && python3 ci/find_text.py "$OUT/05-glass-finished.xml" "Real glass" >/dev/null; then
  pass "after measuring, the glass can be tuned live with presets"
else
  fail "after measuring, the glass can be tuned live with presets"
fi
}

blk_drawer() {
clear_anr
section "9. Launcher UI: drawer, search, long-press menu, edit mode"
adb shell am start -n "$HOME_ACTIVITY" >/dev/null
wait_top "$HOME_ACTIVITY" 8 || true

# 0.10.0 (W1): a fresh install of a version with a changelog entry shows "What's new" once, above the pill.
section "8b. What's new card"
adb shell am start -n "$HOME_ACTIVITY" >/dev/null
wait_top "$HOME_ACTIVITY" 8 || true
wait_screen 08-whatsnew "What's new in" 10 || true
if on_screen 08-whatsnew "What's new in"; then
  pass "the What's new card shows after an update"
  tap_text 08-whatsnew "Got it" exact || true
  wait_gone 08-whatsnew-after "What's new in" 8 || true
  if on_screen 08-whatsnew-after "What's new in"; then fail "Got it closes the What's new card"; else pass "Got it closes the What's new card"; fi
else
  fail "the What's new card shows after an update"
fi

clear_anr
# Drawer: swipe up on the home screen (a second, slower try if the first does not open it).
show_drawer_log() { grep -E "Home: (swipe|drawer)" "$LOG" | tail -6 | sed 's/^/        /'; }
# 450 ms: on a slow emulator a faster swipe arrives as two or three points.
adb shell input swipe 540 1500 540 400 450
wait_screen 06-drawer "Search apps" 5 || true
if ! on_screen 06-drawer "Search apps"; then
  echo "      first swipe did not open the drawer; log so far:"
  show_drawer_log
  adb shell input swipe 540 1700 540 600 600
  wait_screen 06-drawer "Search apps" 6 || true
fi
peek 06-drawer
echo "      bottom of the screen (search pill area):"
python3 -W ignore ci/ascii_shot.py "$OUT/06-drawer.png" 0.85
python3 ci/describe_ui.py "$OUT/06-drawer.xml" 8 bottom
if on_screen 06-drawer "Search apps"; then pass "swipe up opens the drawer"; else fail "swipe up opens the drawer"; fi
show_drawer_log
idle_frames "drawer"
if on_screen 06-drawer "Settings" exact || on_screen 06-drawer "Chrome" exact; then pass "drawer lists apps"; else fail "drawer lists apps"; fi

# Long-press an app in the drawer: the glass menu, then add it to the home screen.
APP_LABEL=""
for candidate in Chrome Settings Clock Contacts; do
  if on_screen 06-drawer "$candidate" exact; then APP_LABEL=$candidate; break; fi
done
if [ -n "$APP_LABEL" ]; then
  POS=$(python3 ci/find_text.py "$OUT/06-drawer.xml" "$APP_LABEL" exact)
  adb shell input swipe $POS $POS 900
  wait_screen 07-menu "Add to home" 6 || true
  peek 07-menu
  if on_screen 07-menu "App info" && on_screen 07-menu "Add to home"; then pass "long press opens the app menu"; else fail "long press opens the app menu"; fi
  if on_screen 07-menu "Tags" exact && on_screen 07-menu "Change icon" exact; then pass "menu offers tags and icon change"; else fail "menu offers tags and icon change"; fi
  tap_text 07-menu "Add to home" || true
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  # A fixed wait still: the app's name is on the menu too, so waiting for it would pass at once.
  sleep 1.5
  dump 08-home-with-app
  if on_screen 08-home-with-app "$APP_LABEL" exact; then pass "Add to home places the app on the home screen"; else fail "Add to home places the app on the home screen"; fi
else
  fail "found an app to long-press in the drawer"
fi

# Back closes the drawer.
adb shell input keyevent KEYCODE_BACK
wait_gone 09-after-back "Search apps" 6 || true
if on_screen 09-after-back "Search apps"; then fail "back closes the drawer"; else pass "back closes the drawer"; fi
wait_top "$HOME_ACTIVITY" 3 || fail "launcher still in front after back"

# 0.10.0 (W2): with 30 tags, the per-app tag sheet still shows its "New tag" field and its button (before, from
# about nine tags the field fell out of the dialog), and the drawer's tag list keeps its buttons in sight.
if [ -n "$APP_LABEL" ]; then
  section "9c. Thirty tags"
  # From the drawer's long-press menu, which check 9 found offering "Tags".
  adb shell input swipe 540 1500 540 400 450
  wait_screen 09c-drawer-open "Search apps" 6 || true
  POS=$(python3 ci/find_text.py "$OUT/09c-drawer-open.xml" "$APP_LABEL" exact) || POS=""
  if [ -n "$POS" ]; then
    adb shell input swipe $POS $POS 1000
    wait_screen 09c-menu "Tags" 6 exact || true
    tap_text 09c-menu "Tags" exact || note "no Tags row in the menu"
    wait_screen 09c-sheet "New tag, for example Study" 6 || true
    if tap_text 09c-sheet "New tag, for example Study"; then
      sleep 1.5
      # The "Add tag" button shows beside the field once something is typed, always in the same place.
      adb shell input text "tag1"
      wait_screen 09c-typed "Add tag" 5 exact || true
      ADD=$(python3 ci/find_text.py "$OUT/09c-typed.xml" "Add tag" exact) || ADD=""
      for i in $(seq 1 30); do
        [ "$i" -gt 1 ] && adb shell input text "tag$i"
        if [ -n "$ADD" ]; then adb shell input tap $ADD; else adb shell input keyevent KEYCODE_ENTER; fi
        sleep 0.3
      done
      sleep 1.5
      peek 09c-thirty
      dump 09c-thirty
      if on_screen 09c-thirty "New tag, for example Study" && on_screen 09c-thirty "Done" exact; then
        pass "30 tags: the new-tag field and Done stay on screen"
      else
        fail "30 tags: the new-tag field and Done stay on screen"
        python3 ci/describe_ui.py "$OUT/09c-thirty.xml" 20
      fi
      on_screen 09c-thirty "Also add it as a drawer tab" || note "the drawer-tab switch is not in sight with 30 tags"
    else
      fail "the per-app tag sheet opens with its new-tag field"
      python3 ci/describe_ui.py "$OUT/09c-sheet.xml" 25
    fi
    adb shell input keyevent KEYCODE_BACK
    sleep 0.6
    adb shell input keyevent KEYCODE_BACK
    sleep 0.6
    adb shell input keyevent KEYCODE_BACK
    sleep 1
    # The drawer's tag list with those tags: its buttons are on screen (not under the drawer's pill).
    adb shell input swipe 540 1500 540 400 450
    wait_screen 09c-drawer "All tags" 6 exact || true
    if tap_text 09c-drawer "All tags" exact; then
      # Positions are measured below: a fixed wait first, so the list has finished growing.
      sleep 1.5
      wait_screen 09c-tag-list "Find a tag" 6 || true
      peek 09c-tag-list
      if on_screen 09c-tag-list "Done" exact && on_screen 09c-tag-list "Clear" exact; then
        pass "the drawer's tag list keeps Clear and Done in sight with 30 tags"
      else
        fail "the drawer's tag list keeps Clear and Done in sight with 30 tags"
      fi
      # 0.10.2: its search field sits at the bottom, just above Clear and Done (the list grows upwards from it).
      FIND_Y=$(python3 ci/find_text.py "$OUT/09c-tag-list.xml" "Find a tag" | cut -d' ' -f2) || FIND_Y=""
      DONE_Y=$(python3 ci/find_text.py "$OUT/09c-tag-list.xml" "Done" exact | cut -d' ' -f2) || DONE_Y=""
      if [ -n "$FIND_Y" ] && [ -n "$DONE_Y" ] && [ "$FIND_Y" -lt "$DONE_Y" ] && [ "$FIND_Y" -gt $((DONE_Y - 320)) ]; then
        pass "the tag list's search sits at the bottom, above Clear and Done"
      else
        fail "the tag list's search sits at the bottom, above Clear and Done (field ${FIND_Y:-?}, Done ${DONE_Y:-?})"
      fi
      adb shell input keyevent KEYCODE_BACK
      sleep 0.8
    else
      note "no tag button in the drawer (tag strip hidden?)"
    fi
    adb shell input keyevent KEYCODE_BACK
    sleep 1
  else
    note "the app was not found in the drawer for the tag check"
    adb shell input keyevent KEYCODE_BACK
    sleep 1
  fi
fi

# 0.10.1 (W6): picking apps in the drawer. Select in an app's menu shows the bar; Tag puts a tag on every picked app.
if [ -n "$APP_LABEL" ]; then
  section "9d. Picking apps in the drawer"
  adb shell input swipe 540 1500 540 400 450
  wait_screen 09d-drawer "Search apps" 6 || true
  POS=$(python3 ci/find_text.py "$OUT/09d-drawer.xml" "$APP_LABEL" exact) || POS=""
  if [ -n "$POS" ]; then
    adb shell input swipe $POS $POS 1000
    wait_screen 09d-menu "Select" 6 exact || true
    if tap_text 09d-menu "Select" exact; then
      wait_screen 09d-bar "1 app picked" 6 || true
      if on_screen 09d-bar "1 app picked"; then
        pass "Select in the drawer starts picking apps"
        if tap_text 09d-bar "Tag" exact; then
          # A fixed wait still: "tag1" is on the picking bar too, so waiting for it would pass at once.
          sleep 1.5
          dump 09d-sheet
          # Sorted by name, so the first row with "tag1" is tag1 itself.
          if tap_text 09d-sheet "tag1"; then
            wait_gone 09d-after "1 app picked" 6 || true
            if on_screen 09d-after "1 app picked"; then fail "tagging the picked apps ends picking"; else pass "a tag goes onto the picked apps at once"; fi
          else
            fail "the tag sheet for picked apps lists the tags"
            python3 ci/describe_ui.py "$OUT/09d-sheet.xml" 20
          fi
        else
          fail "the picking bar offers Tag"
        fi
      else
        fail "Select in the drawer starts picking apps"
        python3 ci/describe_ui.py "$OUT/09d-bar.xml" 20
      fi
    else
      note "no Select row in the drawer's menu"
    fi
  else
    note "the app was not found in the drawer for the picking check"
  fi
  adb shell input keyevent KEYCODE_BACK
  sleep 0.6
  adb shell input keyevent KEYCODE_BACK
  sleep 1
fi

# Search: swipe down, type a calculation.
clear_anr
open_search
sleep 1.5
adb shell input text "12+30"
wait_screen 10-search "= 42" 8 || true
peek 10-search
if on_screen 10-search "= 42"; then pass "swipe down opens search and the calculator answers"; else fail "swipe down opens search and the calculator answers"; fi
# The field's cursor blinks (two frames a second), hence the higher limit.
idle_frames "search screen" 30
# 0.7.1: with nothing typed, the search screen (the pill turned into its field at the bottom) offers widgets.
for i in 1 2 3 4 5; do adb shell input keyevent KEYCODE_DEL; done
# 0.10.2: the page is calm with nothing typed; its "Today · …" line opens the widgets (with Add widget) and the exams.
wait_screen 10b-search-empty "Today · " 6 || true
peek 10b-search-empty
if on_screen 10b-search-empty "Add widget" exact; then
  pass "the search screen offers widgets"
elif tap_text 10b-search-empty "Today · "; then
  wait_screen 10b-search-glance "Add widget" 6 exact || true
  peek 10b-search-glance
  if on_screen 10b-search-glance "Add widget" exact; then pass "the search page's Today line opens its widgets"; else fail "the search page's Today line opens its widgets"; fi
  tap_text 10b-search-glance "Today · " || true
  sleep 0.8
else
  fail "the search screen shows its Today line"
  python3 ci/describe_ui.py "$OUT/10b-search-empty.xml" 25 | sed 's/^/        /'
fi
# 0.10.2: "!" offers the study commands as you type.
adb shell input text "!"
wait_screen 10b-search-bang "!next" 6 exact || true
if on_screen 10b-search-bang "!next" exact; then pass "typing ! offers the study commands"; else fail "typing ! offers the study commands"; fi
adb shell input keyevent KEYCODE_DEL
sleep 0.8
# 0.7.2: a question offers Ask Claude, and the field sits just above the keyboard (its height is in the log).
adb shell input text "how%sdo%smagnets%swork"
wait_screen 10c-search-claude "Ask Claude" 6 exact || true
peek 10c-search-claude
if on_screen 10c-search-claude "Ask Claude" exact; then pass "a question offers Ask Claude"; else fail "a question offers Ask Claude"; fi
# 0.11.2: each opening is logged as "search: keyboard opened at N px (the field waited at M px…)".
KB=$(grep -o "keyboard opened at [0-9]* px" "$LOG" | tail -1 | grep -o "[0-9][0-9]*")
SCREEN_H=$(adb shell wm size | grep -o "[0-9]*x[0-9]*" | tail -1 | cut -dx -f2)
FIELD=$(python3 ci/find_text.py "$OUT/10c-search-claude.xml" "Search" exact | cut -d' ' -f2)
if [ -n "$KB" ] && [ -n "$FIELD" ] && [ -n "$SCREEN_H" ]; then
  KB_TOP=$((SCREEN_H - KB))
  echo "      keyboard top $KB_TOP px, search field centre $FIELD px"
  if [ "$FIELD" -lt "$KB_TOP" ] && [ "$FIELD" -gt $((KB_TOP - 260)) ]; then pass "the search field sits above the keyboard"; else fail "the search field sits above the keyboard"; fi
else
  echo "NOTE: no keyboard height in the log or no field found (keyboard '$KB', field '$FIELD'); field position not checked"
fi
# 0.11.3 (Med chose "Keyboard slides with the pill"): the launcher asks for the keyboard as search starts opening and
# slides it in itself; when the keyboard or the system refuses, it is shown the usual way and the field rides on it.
# Either way the field is never above the keyboard (checked above); which way it came depends on the keyboard.
grep "search: keyboard opened at\|search: the keyboard slides\|search: the keyboard is shown the usual way" "$LOG" | tail -6 | sed 's/^/        /'
if grep -q "search: keyboard opened at [0-9]* px (slid in with the pill)" "$LOG"; then
  pass "the keyboard slid in with the pill"
elif grep -q "search: the keyboard is shown the usual way" "$LOG"; then
  note "the emulator's keyboard was shown the usual way: $(grep -o 'shown the usual way ([^,]*' "$LOG" | tail -1)"
else
  note "no keyboard opening logged"
fi
adb shell input keyevent KEYCODE_BACK
sleep 0.5
adb shell input keyevent KEYCODE_BACK
sleep 1

clear_anr
# Home menu: long press on empty space shows the two glass pills.
adb shell input swipe 540 1250 540 1250 1000
wait_screen 11-menu "Layouts" 6 exact || true
peek 11-menu
if on_screen 11-menu "Wallpaper" exact && on_screen 11-menu "Layouts" exact; then pass "long press on empty space opens the home menu"; else fail "long press on empty space opens the home menu"; fi
if tap_text 11-menu "Wallpaper" exact; then
  wait_screen 11-strip "Library and more" 6 exact || true
  peek 11-strip
  if on_screen 11-strip "Library and more" exact && on_screen 11-strip "Shuffle" exact; then pass "home menu opens the wallpaper picker"; else fail "home menu opens the wallpaper picker"; fi
  # 0.18.0 (Phase 4): the picker is Slices by default.
  if grep -q "Slices picker:" "$LOG"; then pass "the picker is Slices: $(grep -o 'Slices picker: [^)]*)' "$LOG" | tail -1)"; else fail "the home menu's Wallpaper opens the Slices picker"; fi
  # 0.20.0 (D237): the bar's Recent and Filter. The library is empty here, so Recent has nothing to show and says so.
  if tap_text 11-strip "Recent pictures" exact; then
    wait_screen 11-recent "Recent, showing; tap for all pictures" 6 exact || true
    if on_screen 11-recent "Recent, showing; tap for all pictures" exact && on_screen 11-recent "Show all pictures" exact; then pass "the picker's Recent shows the used pictures, or a way back"; else fail "the picker's Recent shows the used pictures, or a way back"; fi
    tap_text 11-recent "Recent, showing; tap for all pictures" exact || true
    wait_screen 11-strip "Recent pictures" 6 exact || true
  else
    fail "the picker's bar has Recent"
  fi
  if tap_text 11-strip "Filter by kind or colour" exact; then
    wait_screen 11-filter "Show" 6 exact || true
    if on_screen 11-filter "Show" exact && on_screen 11-filter "All, 0" exact; then pass "the picker's Filter opens its panel"; else fail "the picker's Filter opens its panel"; fi
    tap_text 11-filter "Filter by kind or colour" exact || true
    wait_gone 11-strip "All, 0" 6 exact || true
  else
    fail "the picker's bar has Filter"
  fi
  if tap_text 11-strip "Library and more" exact; then
    wait_screen 11-wallpaper "Recent" 6 exact || true
    peek 11-wallpaper
    if on_screen 11-wallpaper "Apply" exact && on_screen 11-wallpaper "Recent" exact; then pass "the strip opens the wallpaper screen"; else fail "the strip opens the wallpaper screen"; fi
    idle_frames "wallpaper screen"
    if on_screen 11-wallpaper "Wallpaper sheet handle"; then pass "the wallpaper sheet has a handle to pull it up"; else fail "the wallpaper sheet has a handle to pull it up"; fi
    if tap_text 11-wallpaper "Blur and dim" exact; then
      wait_screen 11-look "Drawer" 6 exact || true
      if on_screen 11-look "Drawer" exact; then pass "wallpaper screen has blur and dim per screen"; else fail "wallpaper screen has blur and dim per screen"; fi
      tap_text 11-look "Cancel" exact || adb shell input keyevent KEYCODE_BACK
    else
      fail "wallpaper screen has a Blur and dim page"
      tap_text 11-wallpaper "Cancel" exact || adb shell input keyevent KEYCODE_BACK
    fi
  else
    fail "wallpaper strip has a way to the wallpaper screen"
    adb shell input keyevent KEYCODE_BACK
  fi
  sleep 1
else
  fail "home menu has a Wallpaper item"
fi

clear_anr
# Edit mode from the home menu shows the edit toolbar.
adb shell input swipe 540 1250 540 1250 1000
wait_screen 11-menu2 "Edit" 6 exact || true
tap_text 11-menu2 "Edit" exact || true
wait_screen 11-edit "Done" 6 exact || true
peek 11-edit
if on_screen 11-edit "Done" exact; then pass "home menu opens edit mode"; else fail "home menu opens edit mode"; fi
if tap_text 11-edit "Pages" exact; then
  wait_screen 12-pages "Add page" 6 exact || true
  if on_screen 12-pages "Add page" exact && on_screen 12-pages "Home page" exact; then pass "edit mode shows the pages overview"; else fail "edit mode shows the pages overview"; fi
  tap_text 12-pages "Pages" exact || true
  wait_gone 11-edit "Add page" 6 exact || true
else
  fail "edit mode has a Pages button"
fi
# The widget list (clock, Now card, Today). Only opened and closed: adding a study widget asks for the calendar.
if tap_text 11-edit "Widgets" exact; then
  wait_screen 12-widgets "Tap one to add it to this page" 6 exact || true
  if on_screen 12-widgets "Tap one to add it to this page" exact; then pass "edit mode lists the widgets"; else fail "edit mode lists the widgets"; fi
  adb shell input keyevent KEYCODE_BACK
  wait_gone 11-edit "Tap one to add it to this page" 6 exact || true
else
  fail "edit mode has a Widgets button"
fi
# 0.10.2: the clock's gallery offers the two new designs; a look at each. In edit mode a widget shows its Customise
# button once it is tapped (selected): find the clock by its digits and tap it first.
clock_pos() {
  python3 - "$OUT/$1.xml" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(1)
for n in root.iter("node"):
    text = (n.get("text") or "").strip()
    if re.fullmatch(r"\d{1,2}(:\d{2})?", text):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if m:
            l, t, r, b = map(int, m.groups())
            if r > l and b > t:
                print((l + r) // 2, (t + b) // 2)
                sys.exit(0)
sys.exit(1)
PY
}
if CLOCK=$(clock_pos 11-edit); then
  adb shell input tap $CLOCK
  wait_screen 11-edit "Customise" 6 exact || true
fi
if tap_text 11-edit "Customise" exact; then
  wait_screen 12-clock "Stacked" 6 exact || true
  if on_screen 12-clock "Tall" exact && on_screen 12-clock "Stacked" exact; then
    pass "the clock gallery offers Tall and Stacked"
    for design in Tall Stacked; do
      if tap_text 12-clock "$design" exact; then sleep 1.2; peek "12-clock-$design"; fi
    done
  else
    fail "the clock gallery offers Tall and Stacked"
    python3 ci/describe_ui.py "$OUT/12-clock.xml" 25 | sed 's/^/        /'
  fi
  dump 12-clock2
  tap_text 12-clock2 "Cancel" exact || adb shell input keyevent KEYCODE_BACK
  wait_gone 11-edit "Stacked" 6 exact || true
else
  note "no Customise button on a widget in edit mode"
fi
tap_text 11-edit "Done" exact || adb shell input keyevent KEYCODE_BACK
sleep 1


clear_anr
# Study companion: the home menu's Today item opens the panel; on a fresh install it offers to switch on.
adb shell input swipe 540 1250 540 1250 1000
wait_screen 14-menu "Today" 6 exact || true
if tap_text 14-menu "Today" exact; then
  wait_screen 14-today "Switch it on" 6 exact || true
  peek 14-today
  if on_screen 14-today "Switch it on" exact; then pass "home menu opens the Today panel"; else fail "home menu opens the Today panel"; fi
  adb shell input keyevent KEYCODE_BACK
  sleep 1
else
  fail "home menu has a Today item"
  adb shell input keyevent KEYCODE_BACK
fi
}

blk_study() {
clear_anr
# Study companion against the emulator's own calendar provider (0.6.3): a local calendar named "Study" with one block
# running now, written the way the assistant writes them. The line under the clock must show it, a tap must open Today,
# and a tick and "Done" must be written back into the event. Creating the calendar needs root (userdebug image);
# without it the checks are skipped, not failed. The device's "content" tool refuses a bound value that contains a
# colon, so the test block's title has no "Subject: topic" colon and the line shows the whole title.
section "14b. Study block from a real calendar: clock line, Today, ticks written back"
NOW_S=$(adb shell date +%s | tr -d '\r')
cat > "$OUT/cal.sh" <<CALEOF
content insert --uri 'content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=smoke&account_type=LOCAL' \
  --bind account_name:s:smoke --bind account_type:s:LOCAL --bind name:s:Study --bind calendar_displayName:s:Study \
  --bind calendar_color:i:-14575885 --bind calendar_access_level:i:700 --bind ownerAccount:s:smoke --bind visible:i:1 --bind sync_events:i:1
CAL=\$(content query --uri content://com.android.calendar/calendars --projection _id:calendar_displayName | grep 'calendar_displayName=Study' | sed -E 's/.*_id=([0-9]+).*/\1/' | head -1)
D=\$(printf '[ ] Recall the theorems\n[ ] Serie 1, ex. 1-2\n\nWHAT smoke test block.\nP2-BLOCK 2026-11-15 smoke-1')
content insert --uri content://com.android.calendar/events --bind calendar_id:i:\$CAL --bind 'title:s:Proba 2 smoke block' \
  --bind description:s:"\$D" --bind dtstart:l:$(( (NOW_S - 1800) * 1000 )) --bind dtend:l:$(( (NOW_S + 3600) * 1000 )) --bind eventTimezone:s:UTC
T=\$(printf '[ ] Refaire le TD 3\n[ ] Corriger\n\nWHAT tomorrow smoke block, read only today.')
content insert --uri content://com.android.calendar/events --bind calendar_id:i:\$CAL --bind 'title:s:Micro smoke tomorrow' \
  --bind description:s:"\$T" --bind dtstart:l:$(( (NOW_S + 86400) * 1000 )) --bind dtend:l:$(( (NOW_S + 86400 + 3600) * 1000 )) --bind eventTimezone:s:UTC
content query --uri content://com.android.calendar/events --projection _id:title --where "calendar_id=\$CAL"
CALEOF
adb push "$OUT/cal.sh" /data/local/tmp/cal.sh >/dev/null 2>&1
adb shell su 0 sh /data/local/tmp/cal.sh > "$OUT/cal.txt" 2>&1 || adb shell sh /data/local/tmp/cal.sh > "$OUT/cal.txt" 2>&1
cat "$OUT/cal.txt" | tail -3
EVENT_ID=$(grep 'title=Proba 2 smoke block' "$OUT/cal.txt" | sed -E 's/.*_id=([0-9]+).*/\1/' | head -1)
event_text() { adb shell su 0 content query --uri content://com.android.calendar/events --projection title:description --where "_id=$EVENT_ID" 2>/dev/null | tr -d '\r'; }
event_has() { event_text | grep -q "$1"; }
if [ -z "$EVENT_ID" ]; then
  echo "SKIP: could not create a test calendar on this emulator (no root); study calendar checks not run"
else
  adb shell pm grant "$PKG" android.permission.READ_CALENDAR 2>/dev/null
  adb shell pm grant "$PKG" android.permission.WRITE_CALENDAR 2>/dev/null
  adb shell input swipe 540 1250 540 1250 1000
  wait_screen 14b-menu "Today" 6 exact || true
  tap_text 14b-menu "Today" exact || true
  wait_screen 14b-today "Switch it on" 6 exact || true
  tap_text 14b-today "Switch it on" exact || true
  sleep 3
  adb shell input keyevent KEYCODE_BACK
  # The panel hides the home screen from the screen tree, so the clock line shows only once it has closed.
  wait_screen 14b-home "min left" 10 || true
  peek 14b-home
  if on_screen 14b-home "Proba 2 smoke block · " && on_screen 14b-home "min left"; then pass "the clock line shows the running block"; else fail "the clock line shows the running block"; fi
  if tap_text 14b-home "min left"; then
    wait_screen 14b-panel "What would you like to study today?" 6 exact || true
    peek 14b-panel
    # 0.14.0 (D186): Today is the kick-off: one question with today's classes, Study with Claude, Quiz me and the note;
    # no timeline, block cards or tasks any more (study blocks no longer go into the calendar).
    if on_screen 14b-panel "What would you like to study today?" exact && on_screen 14b-panel "Study with Claude" exact; then
      pass "the clock line opens Today, the kick-off screen"
    else
      fail "the clock line opens Today, the kick-off screen"
      python3 ci/describe_ui.py "$OUT/14b-panel.xml" 25 | sed 's/^/        /'
    fi
    if on_screen 14b-panel "Quiz me" exact; then pass "Today keeps Quiz me"; else fail "Today keeps Quiz me"; fi
    if on_screen 14b-panel "Recall the theorems" exact || on_screen 14b-panel "Timeline" exact || on_screen 14b-panel "Evening check-in" exact; then
      fail "Today shows no blocks, timeline or extra chips any more"
    else
      pass "Today shows no blocks, timeline or extra chips any more"
    fi
    idle_frames "study hub"
    adb shell input keyevent KEYCODE_BACK
    # 0.13.1 (D181): the block's steps from the line under the clock: the focus timer, then a ✓ per step, written back
    # into the event, then Done.
    wait_screen 14b-home3 "Start the focus timer" 8 exact || true
    if tap_text 14b-home3 "Start the focus timer" exact; then
      wait_screen 14b-step "Step 1 of 2 · Recall the theorems" 8 || true
      peek 14b-step
      if on_screen 14b-step "Step 1 of 2 · Recall the theorems"; then pass "while the pill counts the focus, the line shows the block's next step"; else fail "while the pill counts the focus, the line shows the block's next step"; fi
      tap_text 14b-step "Tick the step: Recall the theorems" exact || true
      wait_until 10 event_has '\[x\] Recall the theorems' || true
      if event_text | grep -q '\[x\] Recall the theorems'; then pass "a step's tick is written into the event's description"; else fail "a step's tick is written into the event's description"; event_text | head -8; fi
      wait_screen 14b-step2 "Tick the step: Serie 1, ex. 1-2" 8 exact || true
      tap_text 14b-step2 "Tick the step: Serie 1, ex. 1-2" exact || true
      wait_until 10 event_has '\[x\] Serie 1' || true
      wait_screen 14b-step3 "All 2 steps done" 8 || true
      peek 14b-step3
      if on_screen 14b-step3 "All 2 steps done"; then pass "with every step ticked the line offers to mark the block done"; else fail "with every step ticked the line offers to mark the block done"; fi
      tap_text 14b-step3 "Mark the block done" exact || true
      wait_until 10 event_has 'title=✓ Proba 2 smoke block' || true
      if event_text | grep -q 'title=✓ Proba 2 smoke block'; then pass "Done puts ✓ in front of the event's title"; else fail "Done puts ✓ in front of the event's title"; event_text | head -8; fi
      if event_text | grep -q '— launcher: done .* · 2/2 tasks'; then pass "the status line counts the ticked steps"; else fail "the status line counts the ticked steps"; event_text | tail -2; fi
    else
      fail "the line under the clock offers the focus timer for the running block"
      python3 ci/describe_ui.py "$OUT/14b-home3.xml" 25 | sed 's/^/        /'
    fi
    # With the block done and no task left, the clock line moves on to tomorrow instead of vanishing.
    # From 22:30 to 5:00 (the default wind-down) the line offers the evening check-in first, by design (run 75
    # ran at 22:46 and failed here), so what is expected depends on the emulator's clock.
    NOW=$(adb shell date +%H%M | tr -d '\r')
    if [ "$((10#$NOW))" -ge 2230 ] || [ "$((10#$NOW))" -lt 500 ]; then NEXT_LINE="Evening check-in"; else NEXT_LINE="· Micro smoke tomorrow"; fi
    wait_screen 14b-home2 "$NEXT_LINE" 8 || true
    peek 14b-home2
    if [ "$((10#$NOW))" -ge 2230 ] || [ "$((10#$NOW))" -lt 500 ]; then
      if on_screen 14b-home2 "Evening check-in"; then pass "after 22:30 the clock line offers the evening check-in"; else fail "after 22:30 the clock line offers the evening check-in"; fi
    elif on_screen 14b-home2 "· Micro smoke tomorrow"; then pass "with today done the clock line shows tomorrow's first block"; else fail "with today done the clock line shows tomorrow's first block"; fi
  else
    fail "the clock line can be tapped"
  fi
fi

clear_anr
# 0.9.21 (C5, entry 22): "Quiet during blocks" holds a notification while a block runs. A second block running now
# goes into the test calendar, notification access is given with adb, the setting is switched on in Settings →
# Study companion, and a test notification is posted from the shell. Set-up problems print a NOTE (the emulator's
# fault, not the launcher's); a notification that was not held fails.
section "14d. Quiet during blocks holds a notification"
if [ -n "$EVENT_ID" ]; then
  cat > "$OUT/cal2.sh" <<CAL2EOF
CAL=\$(content query --uri content://com.android.calendar/calendars --projection _id:calendar_displayName | grep 'calendar_displayName=Study' | sed -E 's/.*_id=([0-9]+).*/\1/' | head -1)
content insert --uri content://com.android.calendar/events --bind calendar_id:i:\$CAL --bind 'title:s:Stat Des quiet smoke' \
  --bind dtstart:l:$(( ($(adb shell date +%s | tr -d '\r') - 600) * 1000 )) --bind dtend:l:$(( ($(adb shell date +%s | tr -d '\r') + 3000) * 1000 )) --bind eventTimezone:s:UTC
CAL2EOF
  adb push "$OUT/cal2.sh" /data/local/tmp/cal2.sh >/dev/null 2>&1
  adb shell su 0 sh /data/local/tmp/cal2.sh >/dev/null 2>&1 || adb shell sh /data/local/tmp/cal2.sh >/dev/null 2>&1
  adb shell cmd notification allow_listener "$PKG/dev.liquid.launcher.QuietService" >/dev/null 2>&1
  adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" >/dev/null
  wait_top "SettingsActivity" 8 || true
  QUIET_ON=0
  # W4 (0.10.1): search finds the option, and its result opens the Study page on the Behaviour tab with the row
  # in view. The row's text is its title and summary together, so the title is matched as a part.
  wait_screen 14d-main "Search settings" 8 exact || true
  if tap_text 14d-main "Search settings" exact; then
    sleep 1
    adb shell input text "quiet%sduring"
    wait_screen 14d-results "Quiet during blocks" 8 || true
    if tap_text 14d-results "Quiet during blocks"; then
      # A fixed wait still: the result itself says "… › Behaviour", so waiting for that would pass at once.
      sleep 2.5
      dump 14d-page
      if on_screen 14d-page "Behaviour" && on_screen 14d-page "Quiet during blocks"; then
        pass "a search result opens the option's page on its tab"
        tap_text 14d-page "Quiet during blocks" && QUIET_ON=1
      else
        fail "a search result opens the option's page on its tab"
        python3 ci/describe_ui.py "$OUT/14d-page.xml" 20 | sed 's/^/        /'
      fi
    else
      note "no search result for quiet during"
    fi
  fi
  if [ "$QUIET_ON" = 0 ]; then
    # A page link that names its tab.
    adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" --es screen page:study:behaviour >/dev/null
    wait_top "SettingsActivity" 8 || true
    sleep 2
    for i in $(seq 1 18); do
      dump 14d-settings
      if tap_text 14d-settings "Quiet during blocks"; then QUIET_ON=1; break; fi
      adb shell input swipe 540 1700 540 800 350
      sleep 0.8
    done
  fi
  sleep 1
  adb shell am start -n "$HOME_ACTIVITY" >/dev/null
  wait_top "$HOME_ACTIVITY" 8 || true
  [ "$QUIET_ON" = 1 ] && wait_log "Quiet: notification access on" 10
  if [ "$QUIET_ON" = 1 ] && grep -q "Quiet: notification access on" "$LOG"; then
    adb shell cmd notification post -t "Quiet smoke" quietsmoke "This should wait until the block ends" >/dev/null 2>&1
    wait_log "Quiet: held a notification" 10 || true
    if grep -q "Quiet: held a notification" "$LOG"; then
      pass "a notification posted during a block waits until it ends"
    else
      fail "a notification posted during a block waits until it ends"
      grep -E "Quiet:|Study:" "$LOG" | tail -8 | sed 's/^/        /'
    fi
  else
    echo "NOTE: quiet during blocks not checked (setting found: $QUIET_ON; access: $(grep -c 'Quiet: notification access on' "$LOG"))"
  fi
else
  echo "NOTE: quiet during blocks not checked (no test calendar)"
fi

clear_anr
# 0.12.0 (D173, D174): launcher-data's flashcards become a deck with repeats, and their LaTeX is drawn. A "Launcher"
# calendar gets today's launcher-data with two cards (formulas inline and on their own line); the Flashcards card is
# added to the search page in Settings; search shows the first card due and how many more, a tap turns it over to the
# question (the screenshots show the formulas), another to the answer, and Right brings the second card.
section "14e. Flashcard deck with formulas"
if [ -n "$EVENT_ID" ]; then
  cat > "$OUT/feed.json" <<'FEEDEOF'
{"v":1,"flashcards":[{"id":"smoke-fatou","module":"Proba 2","q":"Lemme de Fatou : pour $f_n \\ge 0$ mesurables,\n$$\\int \\liminf_{n\\to\\infty} f_n \\, d\\mu \\le \\liminf_{n\\to\\infty} \\int f_n \\, d\\mu$$","a":"Vrai : aucune domination, seulement $f_n \\ge 0$ et $\\mu$ une mesure."},{"id":"smoke-sum","module":"Proba 2","q":"Que vaut $\\sum_{k=1}^{\\infty} \\frac{1}{k^2}$ ?","a":"$$\\sum_{k=1}^{\\infty} \\frac{1}{k^2} = \\frac{\\pi^2}{6}, \\quad \\sqrt{x^2+y^2} \\in \\mathbb{R}$$"}]}
FEEDEOF
  adb push "$OUT/feed.json" /data/local/tmp/feed.json >/dev/null 2>&1
  DAY_MS=$(( (NOW_S / 86400) * 86400 * 1000 ))
  cat > "$OUT/cal3.sh" <<CAL3EOF
content insert --uri 'content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=smoke&account_type=LOCAL' \
  --bind account_name:s:smoke --bind account_type:s:LOCAL --bind name:s:Launcher --bind calendar_displayName:s:Launcher \
  --bind calendar_color:i:-7617718 --bind calendar_access_level:i:700 --bind ownerAccount:s:smoke --bind visible:i:1 --bind sync_events:i:1
LCAL=\$(content query --uri content://com.android.calendar/calendars --projection _id:calendar_displayName | grep 'calendar_displayName=Launcher' | sed -E 's/.*_id=([0-9]+).*/\1/' | head -1)
# content's --bind cuts a value at its colons and halves its backslashes: the JSON goes in as the HTML a description
# edited on Google Calendar's web page is, colons written &#58; (the launcher decodes them), backslashes doubled.
F="<p>\$(sed -e 's/\\\\/\\\\\\\\/g' -e 's/:/\\&#58;/g' /data/local/tmp/feed.json)</p>"
content insert --uri content://com.android.calendar/events --bind calendar_id:i:\$LCAL --bind 'title:s:launcher-data' \
  --bind description:s:"\$F" --bind dtstart:l:$DAY_MS --bind dtend:l:$(( DAY_MS + 86400000 )) --bind allDay:i:1 --bind eventTimezone:s:UTC
content query --uri content://com.android.calendar/events --projection _id:title --where "calendar_id=\$LCAL"
CAL3EOF
  adb push "$OUT/cal3.sh" /data/local/tmp/cal3.sh >/dev/null 2>&1
  adb shell su 0 sh /data/local/tmp/cal3.sh > "$OUT/cal3.txt" 2>&1 || adb shell sh /data/local/tmp/cal3.sh > "$OUT/cal3.txt" 2>&1
  tail -2 "$OUT/cal3.txt" | sed 's/^/        /'
  # The Flashcards card on the search page (Settings → Search → Layout → Cards on the search page).
  # A fresh Settings (14d left one open on Study companion, which would come back without reading the page asked for).
  adb shell am start --activity-clear-task -n "$PKG/dev.liquid.launcher.feature.settings.SettingsActivity" --es screen page:search >/dev/null 2>&1
  # D187: the page's tabs, near its top (run 130 waited the whole 10 s for "Reset the cards", out of sight below).
  wait_screen 14e-settings "Layout" 10 exact || true
  for i in 1 2 3 4 5 6 7 8; do
    on_screen 14e-settings "Add Flashcards" && break
    adb shell input swipe 540 1700 540 700 400
    sleep 1
    dump 14e-settings
  done
  if tap_text 14e-settings "Add Flashcards"; then sleep 1; else note "the Flashcards card could not be added in Settings"; fi
  home_and_settle
  for i in 1 2 3 4 5 6 7 8; do grep -q "flashcards: 2 new in the deck" "$LOG" && break; sleep 1; done
  grep "flashcards: \|launcher-data" "$LOG" | tail -3 | sed 's/^/        /'
  if grep -q "flashcards: 2 new in the deck" "$LOG"; then
    pass "launcher-data's two flashcards joined the deck"
  else
    fail "launcher-data's two flashcards joined the deck"
    adb shell su 0 content query --uri content://com.android.calendar/events --projection description --where "title='launcher-data'" 2>/dev/null | cut -c1-260 | sed 's/^/        stored: /'
  fi
  open_search
  sleep 2
  # 0.15.2 (D194): this Back can come while the launcher still moves the keyboard up (run 138); either way it puts the
  # keyboard away and search stays open (up to 0.15.1 the keyboard came straight back, and the Back closing search at
  # the end of this part only hid it: 14f then found search still open).
  adb shell input keyevent KEYCODE_BACK
  wait_screen 14e-search "Proba 2 · 1 more due today" 6 || true
  grep "search: as it rose" "$LOG" | tail -1 | sed 's/^/        /'
  if on_screen 14e-search "Proba 2 · 1 more due today"; then pass "search shows the first card due and how many more"; else fail "search shows the first card due and how many more"; fi
  if tap_text 14e-search "Tap to turn it over" exact; then
    wait_screen 14e-question "Lemme de Fatou" 6 || true
    peek 14e-question
    if on_screen 14e-question "Lemme de Fatou"; then pass "the card turns over to its question"; else fail "the card turns over to its question"; fi
    tap_text 14e-question "Lemme de Fatou" || true
    wait_screen 14e-answer "Right" 6 exact || true
    peek 14e-answer
    if tap_text 14e-answer "Right" exact; then
      wait_screen 14e-next "the last one today" 6 || true
      if on_screen 14e-next "the last one today"; then pass "Right brings the next card due"; else fail "Right brings the next card due"; fi
      grep "flashcard right" "$LOG" | tail -1 | sed 's/^/        /'
    else
      fail "the answer offers Right and Wrong"
    fi
  else
    fail "the flashcard can be turned over"
  fi
  adb shell input keyevent KEYCODE_BACK
  sleep 1
else
  echo "NOTE: the flashcard deck not checked (no test calendar)"
fi

clear_anr
# 0.13.0 (D178): the pill's live item counts the flashcards still due (one, after 14e); a long press on the count
# opens the quick review over the home screen, without search; Back closes it.
section "14f. Flashcards on the pill: the count and the quick review"
if [ -n "$EVENT_ID" ]; then
  home_and_settle
  peek 14f-home
  dump 14f-home
  POS=$(python3 ci/find_text.py "$OUT/14f-home.xml" "flashcards due") || POS=$(python3 ci/find_text.py "$OUT/14f-home.xml" "1 card" exact) || POS=""
  if [ -n "$POS" ]; then
    pass "the pill shows the card still due"
    adb shell input swipe $POS $POS 800
    wait_screen 14f-review "Tap to turn it over" 6 exact || true
    peek 14f-review
    if on_screen 14f-review "Tap to turn it over" exact; then pass "a long press on the count opens the quick review"; else fail "a long press on the count opens the quick review"; texts 14f-review 25; fi
    adb shell input keyevent KEYCODE_BACK
    wait_gone 14f-closed "Tap to turn it over" 6 exact || true
    if on_screen 14f-closed "Tap to turn it over" exact; then fail "Back closes the quick review"; else pass "Back closes the quick review"; fi
  else
    fail "the pill shows the card still due"
    texts 14f-home 30
  fi
else
  echo "NOTE: the pill's flashcards not checked (no test calendar)"
fi

clear_anr
# 0.13.0 (D179): search finds options of Settings (a tap opens the page with the option lit up) and flashcards
# (a tap opens the card in the quick review).
section "14g. Search finds Settings and flashcards"
home_and_settle
open_search
sleep 1.5
adb shell input text "liquid%sstretch"
wait_screen 14g-search "Settings › " 8 || true
peek 14g-search
if on_screen 14g-search "Settings › "; then
  pass "search finds an option of Settings"
  tap_text 14g-search "Settings › " || true
  # Its page, on its tab ("Behaviour"), even with another Settings page left open in the background by 14e.
  wait_screen 14g-settings "Liquid stretch" 10 || true
  if top_activity | grep -q "SettingsActivity" && on_screen 14g-settings "Liquid stretch" exact; then
    pass "the option opens its page in Settings"
  else
    fail "the option opens its page in Settings"
    texts 14g-settings 20
  fi
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  home_and_settle
else
  fail "search finds an option of Settings"
  texts 14g-search 30
  adb shell input keyevent KEYCODE_BACK
  sleep 0.6
  adb shell input keyevent KEYCODE_BACK
  sleep 1
fi
if [ -n "$EVENT_ID" ]; then
  open_search
  sleep 1.5
  adb shell input text "fatou"
  wait_screen 14g-card "Flashcard · Proba 2" 8 exact || true
  if tap_text 14g-card "Flashcard · Proba 2" exact; then
    wait_screen 14g-review "A card you looked for" 6 exact || true
    peek 14g-review
    if on_screen 14g-review "A card you looked for" exact; then pass "a flashcard found by search opens in the quick review"; else fail "a flashcard found by search opens in the quick review"; texts 14g-review 25; fi
    adb shell input keyevent KEYCODE_BACK
    sleep 1.2
  else
    fail "search finds a flashcard"
    texts 14g-card 30
    adb shell input keyevent KEYCODE_BACK
    sleep 0.6
    adb shell input keyevent KEYCODE_BACK
    sleep 1
  fi
fi

clear_anr
# 0.15.3 (D196): Board opens the launcher's own camera, several photos in a row. The emulator has none
# (-camera-back none): the screen opens on the camera's own words for that, and Back closes it.
section "14h. The board camera"
adb shell pm grant "$PKG" android.permission.CAMERA 2>/dev/null
adb shell su 0 am start -n "$PKG/dev.liquid.launcher.feature.home.BoardCameraActivity" --es dev.liquid.launcher.extra.MODULE "Smoke" >/dev/null 2>&1 || true
wait_screen 14h-camera "with a camera app instead" 12 || true
peek 14h-camera
grep "board camera" "$LOG" | tail -3 | sed 's/^/        /'
if top_activity | grep -q "BoardCameraActivity" && on_screen 14h-camera "with a camera app instead"; then
  pass "the board camera opens and says there is no camera to use"
else
  fail "the board camera opens and says there is no camera to use"
  texts 14h-camera 20
fi
adb shell input keyevent KEYCODE_BACK
# Started from the shell, the camera opens in the task of a Settings page left by 14g, which Back then shows (from
# Board it opens over the home screen): what counts is that it is gone.
camera_gone() { ! top_activity | grep -q "BoardCameraActivity"; }
wait_until 6 camera_gone || true
if camera_gone; then pass "Back closes the board camera"; else fail "Back closes the board camera"; fi
home_and_settle
}

blk_index() {
clear_anr
# 0.6.4: the letter index bends out from under the finger and the bubble sits past the letters. A picture only:
# the screenshot is taken while a slow swipe holds the right edge of the drawer.
section "14c. Letter index while held"
home_and_settle
adb shell input swipe 540 1500 540 400 450
wait_screen 14c-drawer "Search apps" 5 || true
if ! on_screen 14c-drawer "Search apps"; then
  adb shell input swipe 540 1700 540 600 600
  wait_screen 14c-drawer "Search apps" 6 || true
fi
on_screen 14c-drawer "Search apps" || echo "NOTE: the drawer did not open; the picture below shows the home screen"
# 0.9.6: the index is a short rail low on the right (Rail position 26 % from the bottom); drag along it slowly.
adb shell input swipe 1060 1720 1060 1360 3000 &
SWIPE_PID=$!
sleep 1.6
peek 14c-index
wait "$SWIPE_PID" 2>/dev/null
sleep 1
# D187: Home goes through the system launcher and comes back by the redirect, which can land seconds later (run 132:
# 2.6 s); a Settings page opened before it lands ends up under the launcher (run 132 found the drawer instead of the
# Letter index page). clear_anr used to take 3 s here and hid this; wait for the launcher instead.
home_and_settle

# 0.11.1: the letter areas (on by default with the String letters: one area on the right, 84 % across and 45 % down
# the apps, 120 dp). Settings → Letter index → String; then, in the drawer, a slow swipe that starts inside the area
# is the finger on the letters: they come out at the right edge and follow it (the frame meter writes "letter area"),
# its picture is taken mid-swipe, and the log says which letters it went from and to. A tap there still opens the app
# (the apps' own checks above cover taps; here only the swipe).
clear_anr
adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" --es screen page:index >/dev/null
wait_top "SettingsActivity" 8 || true
# The page's preview runs its demo twice (about 9 s for the rail) and then rests: a screen that keeps moving
# cannot be read by uiautomator ("could not get idle state"), which is why run 92 found no row here.
wait_screen 14c-settings "Rail: short" 25 || true
if tap_text 14c-settings "Rail: short"; then
  wait_screen 14c-style "String: letters" 6 || true
  tap_text 14c-style "String: letters" || note "the String choice was not found in the style dialog"
  sleep 1
else
  note "the Letter index style row was not found; the areas check may not see the areas"
fi
adb shell input keyevent KEYCODE_BACK
sleep 0.5
adb shell am start -n "$HOME_ACTIVITY" >/dev/null
wait_top "$HOME_ACTIVITY" 6 || true
sleep 1.5
adb shell input swipe 540 1500 540 400 450
sleep 2
dump 14c-areas
if AREAS=$(python3 ci/find_text.py "$OUT/14c-areas.xml" "Letter areas" exact bounds); then
  pass "the drawer shows the letter areas"
  read -r AL AT AR AB <<< "$AREAS"
  # The default area's middle, where LetterAreaViews puts it: 84 % across and 45 % down the box the areas live in.
  AX=$((AL + (AR - AL) * 84 / 100))
  AY=$((AT + (AB - AT) * 45 / 100))
  AREA_LINES=$(grep -c "letter area: swiped from" "$LOG" || true)
  adb shell input swipe "$AX" "$AY" "$AX" $((AY - 420)) 2600 &
  SWIPE_PID=$!
  sleep 1.5
  peek 14c-area-swiping
  wait "$SWIPE_PID" 2>/dev/null
  sleep 1.5
  if [ "$(grep -c "letter area: swiped from" "$LOG" || true)" -gt "$AREA_LINES" ]; then
    pass "a swipe from a letter area drives the letters"
    grep "letter area: swiped from" "$LOG" | tail -1 | sed 's/^/        /'
    # 0.19.0 (D230): what the swipe cost, to compare two builds (the emulator's numbers, never the phone's).
    sleep 1
    grep "Frames:.*letter area" "$LOG" | tail -1 | sed 's/^.*Frames: /        FRAMES /'
  else
    fail "a swipe from a letter area drives the letters"
  fi
  adb shell input keyevent KEYCODE_BACK
  sleep 1
else
  fail "the drawer shows the letter areas"
fi
home_and_settle
}

blk_widget() {
clear_anr
# 0.7.0: another app's widget (last, so the widget it places cannot be under a later check's long press). The picker lists the apps that offer widgets; searching "clock" opens the Clock app's
# widgets; the system asks once whether the launcher may add widgets ("Create"); the clock widget then runs on the home
# screen as the app's own views (a TextClock or an AnalogClock in the screen tree).
section "12b. Another app's widget"
# The launcher must be in front: on a slow emulator a redirect can be lost while the accessibility service reconnects
# (run 57: the long press below reached the system launcher and opened its own widget list).
if ! wait_top "$HOME_ACTIVITY" 2; then
  echo "NOTE: the launcher was not in front before 12b; starting it"
  adb shell am start -n "$HOME_ACTIVITY" >/dev/null
  wait_top "$HOME_ACTIVITY" 6 || echo "NOTE: the launcher is still not in front"
  sleep 1.5
fi
# 14c ends with Home over the open drawer. On a slow emulator the trip through the system launcher can take longer
# than the launcher's 1.5 s "Home press" window (run 59: an 829 ms window check), so the drawer stays open and the
# long press below would land on an app. Close it first.
dump 12b-before
if on_screen 12b-before "Search apps"; then
  echo "NOTE: the drawer was still open before 12b (a slow Home press); closing it"
  adb shell input keyevent KEYCODE_BACK
  sleep 1.5
fi
adb shell input swipe 540 1250 540 1250 1000
wait_screen 12b-menu "Widgets" 6 exact || true
if tap_text 12b-menu "Widgets" exact; then
  wait_screen 12b-picker "Search widgets and apps" 8 exact || true
  peek 12b-picker
  if tap_text 12b-picker "Search widgets and apps" exact; then
    sleep 0.5
    adb shell input text clock
    wait_screen 12b-search "Analog" 8 || true
    peek 12b-search
    WIDGET=""
    # The Clock app calls them "Digital" and "Analog" on the emulator's image (run 51), "… clock" on others.
    for name in "Digital clock" "Analog clock" "Digital" "Analog"; do
      if on_screen 12b-search "$name" exact; then WIDGET="$name"; break; fi
    done
    if [ -n "$WIDGET" ]; then
      tap_text 12b-search "$WIDGET" exact
      wait_screen 12b-bind "Create" 8 exact || true
      peek 12b-bind
      tap_text 12b-bind "Create" exact || tap_text 12b-bind "Allow" exact || true
      sleep 3
      # A widget with a set-up screen opens it now (the Clock app's Analog asks for a clock face): pick the first choice.
      peek 12b-after
      echo "      top: $(top_activity)"
      if ! top_activity | grep -q "$PKG"; then
        dump 12b-setup
        for choice in Scallop Numeral Done Save OK; do
          if tap_text 12b-setup "$choice" exact; then echo "      set-up screen: picked \"$choice\""; break; fi
        done
        sleep 3
      fi
      dump 12b-home
      peek 12b-home
      # The launcher logs each step; "added" means the widget's item is on the page with the app's views in it.
      if grep -q "Widgets: added \"" "$LOG"; then
        pass "another app's widget ($WIDGET) is placed on the home screen"
      else
        fail "another app's widget ($WIDGET) is placed on the home screen"
        grep -o 'class="[^"]*"' "$OUT/12b-home.xml" | sort | uniq -c | sort -rn | head -12
      fi
      grep "Widgets:" "$LOG" | tail -6 | sed 's/^/        /'
    else
      echo "SKIP: no Clock app widget on this emulator; another app's widget not placed"
    fi
  else
    fail "the widget picker has a search field"
  fi
else
  fail "the home menu has a Widgets item"
fi
# Before a Settings page: wait for the launcher's redirect to land first (see the end of 14c).
home_and_settle

clear_anr
# The updates screen (in-app updater) opens and offers a check; no network is used here.
adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" --es screen updates >/dev/null
wait_top "SettingsActivity" 8 || true
wait_screen 13-updates "Check for updates" 10 exact || true
if on_screen 13-updates "Check for updates" exact; then pass "updates screen shows the check button"; else fail "updates screen shows the check button"; fi
adb shell input keyevent KEYCODE_BACK
sleep 1
}

blk_library() {
clear_anr
# 0.16.0 (D197, D198, D200): the wallpaper library. Pictures shared in ("Set as" in a gallery), selecting several, the
# peek, and the flow Med saw break in 0.15.3: pick, Place, Done, Apply. The list must keep its place while the picture is
# placed, a picked favourite must keep its heart, the placed picture stays until Apply, and Apply offers Undo.
section "11b. Wallpaper library: shared pictures, select, peek, pick, Place, Done, Apply, Undo"
home_and_settle
PICS="$OUT/pictures"
python3 ci/make_pictures.py "$PICS" 16 >/dev/null
# Shared from the launcher's own file provider (cache/share, as root): run 144 shared media-store pictures through
# `am start --grant-read-uri-permission`, a grant the launcher could not pass on (it crashed then; it no longer does).
adb shell rm -rf /data/local/tmp/lltest >/dev/null 2>&1
adb push "$PICS" /data/local/tmp/lltest >/dev/null 2>&1
cat > "$OUT/share.sh" <<'SH'
APP=/data/data/dev.liquid.launcher
mkdir -p $APP/cache/share
cp /data/local/tmp/lltest/lltest-*.png $APP/cache/share/
chown -R $(stat -c %u:%g $APP) $APP/cache/share
chmod 700 $APP/cache/share
restorecon -R $APP/cache/share >/dev/null 2>&1
ls $APP/cache/share | grep -c lltest
SH
adb push "$OUT/share.sh" /data/local/tmp/share.sh >/dev/null 2>&1
COUNT_IDS=$(adb shell su 0 sh /data/local/tmp/share.sh 2>/dev/null | tr -d '\r' | tail -1)
echo "      ${COUNT_IDS:-0} test pictures in the launcher's share folder"
SHARED0=$(grep -c "shared: 1 of 1 picture" "$LOG" || true)
N=0
shared_reached() { [ "$(grep -c "shared: 1 of 1 picture" "$LOG" || true)" -ge "$1" ]; }
for i in $(seq -w 1 16); do
  adb shell am start -a android.intent.action.ATTACH_DATA -t image/png -d "content://dev.liquid.launcher.updates/share/lltest-$i.png" \
    -n "$PKG/.LiquidEntryActivity" >/dev/null 2>&1
  N=$((N + 1))
  wait_until 10 shared_reached $((SHARED0 + N)) || true
done
SHARED=$(( $(grep -c "shared: 1 of 1 picture" "$LOG" || true) - SHARED0 ))
if [ "${COUNT_IDS:-0}" -ge 16 ] 2>/dev/null && [ "$SHARED" -ge 16 ]; then
  pass "16 pictures shared to \"Set as Liquid wallpaper\" reach the library"
else
  fail "16 pictures shared to \"Set as Liquid wallpaper\" reach the library (${COUNT_IDS:-0} in the share folder, $SHARED added)"
  grep -E "Wallpaper.*(shared|import failed)" "$LOG" | tail -5 | sed 's/^/        /'
fi
wait_screen 11b-shared "Wallpaper 1" 8 || true
# The last shared picture is picked: Apply it, so there is a wallpaper to go back to with Undo later.
wait_gone 11b-shared "Working" 8 || true
APPLY0=$(grep -c "apply: " "$LOG" || true)
if tap_text 11b-shared "Apply" exact; then
  applied() { [ "$(grep -c "apply: " "$LOG" || true)" -gt "$APPLY0" ]; }
  wait_until 10 applied || true
fi
wait_gone 11b-shared "Apply" 8 exact || true
sleep 1
# Back into the library from the home menu's strip.
adb shell am start -n "$HOME_ACTIVITY" --es dev.liquid.launcher.OPEN wallpaper >/dev/null 2>&1
wait_screen 11b-strip "Library and more" 8 exact || true
# Run 151 (284 ms a frame): the tap landed where the button was in the dump while the strip was still rising, and
# missed. Let it settle, tap again from a fresh dump if the wallpaper screen did not come.
sleep 1.5
for try in 1 2; do
  dump 11b-strip
  tap_text 11b-strip "Library and more" exact || true
  wait_screen 11b-lib "Apply" 8 exact || true
  if on_screen 11b-lib "Apply" exact; then break; fi
  note "the wallpaper screen did not open from the strip (try $try)"
done
tap_text 11b-lib "All" exact || true
wait_screen 11b-all "Wallpaper 16" 6 || true
# Down to the end of the list: two slow drags, so it moves as far as the finger and no further.
POS=$(python3 ci/find_text.py "$OUT/11b-all.xml" "Wallpaper 5" bounds) || POS=""
if [ -n "$POS" ]; then
  set -- $POS
  X=$(( ($1 + $3) / 2 )); Y1=$(( $4 - 10 )); Y0=$(( $2 - ($4 - $2) - 40 ))
  [ "$Y0" -lt 100 ] && Y0=100
  adb shell input swipe "$X" "$Y1" "$X" "$Y0" 900
  sleep 0.6
  adb shell input swipe "$X" "$Y1" "$X" "$Y0" 900
fi
wait_screen 11b-down "Wallpaper 16" 6 || true
peek 11b-down
# Several at once: Select, one picture, Favourite, Done.
if tap_text 11b-down "Select" exact; then
  wait_screen 11b-select "Tap pictures to select them" 6 || true
  tap_text 11b-select "Wallpaper 14" || true
  wait_screen 11b-selected "1 picture selected" 6 || true
  tap_text 11b-selected "Favourite" exact || true
  sleep 0.6
  dump 11b-faved
  tap_text 11b-faved "Done" exact || true
fi
wait_screen 11b-fav "Wallpaper 14, favourite" 6 || true
if on_screen 11b-fav "Wallpaper 14, favourite"; then pass "Select: several pictures at once (one made a favourite)"; else fail "Select: several pictures at once (one made a favourite)"; look 11b-fav 30; fi
# The peek: a long press shows the picture full screen, the sheet steps aside; Back brings it back.
PEEK0=$(grep -c "peek at a picture" "$LOG" || true)
POS=$(python3 ci/find_text.py "$OUT/11b-fav.xml" "Wallpaper 13") || POS=""
if [ -n "$POS" ]; then adb shell input swipe $POS $POS 900; fi
wait_screen 11b-peek "Pick" 6 exact || true
if on_screen 11b-peek "Pick" exact && ! on_screen 11b-peek "Apply" exact && [ "$(grep -c "peek at a picture" "$LOG" || true)" -gt "$PEEK0" ]; then
  pass "a long press peeks at a picture full screen"
else
  fail "a long press peeks at a picture full screen"
  look 11b-peek 20
fi
tap_text 11b-peek "Back" exact || adb shell input keyevent KEYCODE_BACK
wait_screen 11b-back "Apply" 6 exact || true
# Pick the favourite: its heart stays (0.15.3: it vanished under the ring).
tap_text 11b-back "Wallpaper 14" || true
wait_screen 11b-picked "Wallpaper 14, favourite, picked" 6 || true
if on_screen 11b-picked "Wallpaper 14, favourite, picked"; then pass "a picked favourite keeps its heart"; else fail "a picked favourite keeps its heart"; look 11b-picked 30; fi
wait_gone 11b-picked "Working" 8 || true
# Place, move it a little, Done: the list is where it was and the placed picture stays on the screen.
if tap_text 11b-picked "Place" exact; then
  wait_screen 11b-place "Pinch and drag to place the picture" 6 || true
  adb shell input swipe 540 900 700 900 500
  sleep 0.5
  dump 11b-place
  tap_text 11b-place "Done" exact || true
  wait_log "placed: the picture stays on the screen" 6
  wait_screen 11b-done "Apply" 6 exact || true
  if on_screen 11b-done "Wallpaper 14, favourite, picked"; then
    pass "after Place and Done the library is where it was, the picture still picked"
  else
    fail "after Place and Done the library is where it was, the picture still picked"
    look 11b-done 30
  fi
  if grep -q "placed: the picture stays on the screen" "$LOG"; then pass "Done keeps the placed picture on the screen"; else fail "Done keeps the placed picture on the screen"; fi
  # Apply: the placed picture, with Undo offered for 10 s.
  APPLY0=$(grep -c "apply: the placed picture" "$LOG" || true)
  tap_text 11b-done "Apply" exact || true
  wait_screen 11b-applied "Undo" 8 exact || true
  if [ "$(grep -c "apply: the placed picture" "$LOG" || true)" -gt "$APPLY0" ] && on_screen 11b-applied "Undo" exact; then
    pass "Apply sets the placed picture and offers Undo"
    tap_text 11b-applied "Undo" exact || true
    wait_log "undo: back to the wallpaper before" 8
    if grep -q "undo: back to the wallpaper before" "$LOG"; then pass "Undo brings the wallpaper before back"; else fail "Undo brings the wallpaper before back"; fi
  else
    fail "Apply sets the placed picture and offers Undo"
    look 11b-applied 20
    grep -E "Wallpaper" "$LOG" | tail -8 | sed 's/^/        /'
  fi
else
  fail "the wallpaper screen has Place"
fi
adb shell input keyevent KEYCODE_HOME
sleep 1

clear_anr
# 0.16.0 (D207): a video wallpaper. A 3-second H.264 video (ci/media) is shared in, applied, and must play over its
# poster; the glass's cost over it is measured as it plays (the emulator draws in software: the numbers say nothing about
# the phone, only that the measure runs).
section "11c. Video wallpaper: shared, applied, playing"
adb push ci/media/test-wallpaper.mp4 /data/local/tmp/lltest/test-wallpaper.mp4 >/dev/null 2>&1
adb shell su 0 sh -c "'cp /data/local/tmp/lltest/test-wallpaper.mp4 /data/data/dev.liquid.launcher/cache/share/ && chown \$(stat -c %u:%g /data/data/dev.liquid.launcher) /data/data/dev.liquid.launcher/cache/share/test-wallpaper.mp4'" >/dev/null 2>&1
adb shell am start -a android.intent.action.SEND -t video/mp4 --eu android.intent.extra.STREAM "content://dev.liquid.launcher.updates/share/test-wallpaper.mp4" \
  -n "$PKG/.LiquidEntryActivity" >/dev/null 2>&1
wait_log "video added to the library" 15
if grep -q "video added to the library" "$LOG"; then pass "a shared video becomes a video wallpaper (with its poster)"; else fail "a shared video becomes a video wallpaper (with its poster)"; grep -E "Wallpaper.*(video|shared|import)" "$LOG" | tail -5 | sed 's/^/        /'; fi
wait_screen 11c-ask "Re-encode this video for the phone?" 8 || true
if on_screen 11c-ask "Re-encode this video for the phone?"; then
  pass "adding a video asks whether to re-encode it"
  tap_text 11c-ask "Not now" exact || adb shell input keyevent KEYCODE_BACK
else
  fail "adding a video asks whether to re-encode it"
fi
wait_gone 11c-ask "Working" 8 || true
# Run 149: one dump taken while the question was still closing had no "Apply" in it, and the tap never happened. Wait
# for the button itself, and say what was on the screen when it is not there.
wait_screen 11c-studio "Apply" 10 exact || true
APPLY0=$(grep -c "apply: " "$LOG" || true)
if ! tap_text 11c-studio "Apply" exact; then
  note "no Apply button in the wallpaper screen after the video was shared"
  peek 11c-studio
  python3 ci/describe_ui.py "$OUT/11c-studio.xml" 30 | sed 's/^/        /'
fi
wait_log "video wallpaper: first frame drawn" 20
if grep -q "video wallpaper: first frame drawn" "$LOG" && grep -q "video wallpaper: playing" "$LOG"; then
  pass "the video wallpaper plays on the home screen"
else
  fail "the video wallpaper plays on the home screen"
  grep -E "video wallpaper|Wallpaper: (apply|shared|picked)" "$LOG" | tail -8 | sed 's/^/        /'
fi
wait_log "Frames: video wallpaper" 20
if grep -q "Frames: video wallpaper" "$LOG"; then
  pass "the glass's cost over the video is measured"
  grep "Frames: video wallpaper" "$LOG" | tail -2 | sed 's/^/        /'
else
  fail "the glass's cost over the video is measured"
fi
RESTING0=$(grep -c "video wallpaper: resting" "$LOG" || true)
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1
resting() { [ "$(grep -c "video wallpaper: resting" "$LOG" || true)" -gt "$RESTING0" ]; }
wait_until 8 resting || true
if resting; then pass "the video rests while the home screen is away"; else fail "the video rests while the home screen is away"; fi
adb shell input keyevent KEYCODE_HOME
sleep 1

# 0.18.0: the home menu opens the Slices picker by default; "strip" asks for the strip whatever the setting says.
# 0.17.0 (D218): from the video wallpaper to a still picture of the wallpaper strip, the switch Med saw freeze. It is
# timed in the debug log ("Wallpaper switch (strip, from a video): ... longest frame ..."). The emulator draws and
# decodes in software, so its numbers only compare one build with another, never with the phone.
section "11d. From a video to a picture: the switch timed"
SWITCH0=$(grep -c "Wallpaper switch (strip, from a video)" "$LOG" || true)
switched() { [ "$(grep -c "Wallpaper switch (strip, from a video)" "$LOG" || true)" -gt "$SWITCH0" ]; }
wait_log "video wallpaper: playing" 10 || true
adb shell am start -n "$HOME_ACTIVITY" --es dev.liquid.launcher.OPEN strip >/dev/null 2>&1
wait_screen 11d-strip "Strip picture" 8 || true
# Let the strip settle before tapping (run 151: a tap on a strip still rising missed).
sleep 1.5
dump 11d-strip
if tap_text 11d-strip "Strip picture"; then
  wait_until 15 switched || true
  if switched; then
    pass "a still picture after a video wallpaper: the switch is timed"
    grep "Wallpaper switch (strip, from a video)" "$LOG" | tail -1 | sed 's/^/        /'
    grep -E "video wallpaper: (player|stopped)|live wallpaper: told" "$LOG" | tail -3 | sed 's/^/        /'
  else
    fail "a still picture after a video wallpaper: the switch is timed"
    grep -E "Wallpaper" "$LOG" | tail -8 | sed 's/^/        /'
  fi
else
  fail "the wallpaper strip shows its still pictures (Strip picture)"
  python3 ci/describe_ui.py "$OUT/11d-strip.xml" 30 | sed 's/^/        /'
fi
adb shell input keyevent KEYCODE_HOME
sleep 1
# 0.17.0 (D219): the library's three sources and its one "+". Library, Folders and Vault head the Pictures tab; the "+"
# tile opens a small menu with the four ways in; Folders and Vault offer to link one. Nothing is linked here (the folder
# picker is a system screen, and Liquid Vault is not on the emulator): linking is tested on the phone.
section "11e. The library's sources and its one +"
# Run 160: 11d ends with Home, and the redirect brings the launcher back a second later, as a Home press that closes
# whatever was just opened (the strip, there). The home screen is brought forward and left to settle first, and the
# strip asked for again on a second try.
settle_home() {
  adb shell am start -n "$HOME_ACTIVITY" >/dev/null 2>&1
  wait_screen "$1" "Search" 8 exact || true
  sleep 2
}
settle_home 11e-home
for try in 1 2; do
  adb shell am start -n "$HOME_ACTIVITY" --es dev.liquid.launcher.OPEN wallpaper >/dev/null 2>&1
  wait_screen 11e-strip "Library and more" 8 exact || true
  sleep 1.5
  dump 11e-strip
  tap_text 11e-strip "Library and more" exact || true
  wait_screen 11e-lib "Apply" 8 exact || true
  if on_screen 11e-lib "Apply" exact; then break; fi
  note "the wallpaper screen did not open from the strip (try $try)"
done
if on_screen 11e-lib "Library" exact && on_screen 11e-lib "Folders" exact && on_screen 11e-lib "Vault" exact; then
  pass "the library shows its three sources: Library, Folders, Vault"
else
  fail "the library shows its three sources: Library, Folders, Vault"
  python3 ci/describe_ui.py "$OUT/11e-lib.xml" 30 | sed 's/^/        /'
fi
if tap_text 11e-lib "Add" exact; then
  wait_screen 11e-add "Vault folder" 6 exact || true
  if on_screen 11e-add "Photos & videos" exact && on_screen 11e-add "Files" exact && on_screen 11e-add "Link a folder" exact && on_screen 11e-add "Vault folder" exact; then
    pass "one + opens the four ways in: Photos & videos, Files, Link a folder, Vault folder"
  else
    fail "one + opens the four ways in: Photos & videos, Files, Link a folder, Vault folder"
    python3 ci/describe_ui.py "$OUT/11e-add.xml" 30 | sed 's/^/        /'
  fi
  # Back closes the menu only.
  adb shell input keyevent KEYCODE_BACK
  wait_gone 11e-add "Link a folder" 6 exact || true
else
  fail "the library's + tile (Add)"
  python3 ci/describe_ui.py "$OUT/11e-lib.xml" 30 | sed 's/^/        /'
fi
dump 11e-back
tap_text 11e-back "Vault" exact || true
wait_screen 11e-vault "+ Vault folder" 6 exact || true
if on_screen 11e-vault "+ Vault folder" exact; then
  pass "Vault lists the Vault's folders and offers + Vault folder"
else
  fail "Vault lists the Vault's folders and offers + Vault folder"
  python3 ci/describe_ui.py "$OUT/11e-vault.xml" 30 | sed 's/^/        /'
fi
tap_text 11e-vault "Folders" exact || true
wait_screen 11e-folders "+ Folder" 6 exact || true
if on_screen 11e-folders "+ Folder" exact; then
  pass "Folders lists the phone's folders and offers + Folder"
else
  fail "Folders lists the phone's folders and offers + Folder"
  python3 ci/describe_ui.py "$OUT/11e-folders.xml" 30 | sed 's/^/        /'
fi
grep -E "Wallpaper.*(\+ Vault folder|\+ Folder|0\.17\.0: where each layout)" "$LOG" | tail -2 | sed 's/^/        /'
adb shell input keyevent KEYCODE_HOME
sleep 1
# 0.17.0 (D220): where the keyboard's pictures go. WM Keyboard is not on the emulator, but Settings writes both pictures
# as soon as "Your wallpaper behind the keys" is on, so the moves are real: Pictures/Liquid Launcher, hidden from
# galleries (a .nomedia; what Android then lists as photos is noted: the phone repeats the test with WM Keyboard),
# another folder of Pictures (the old pictures deleted), and back.
section "11f. Where the keyboard's pictures go"
# As in 11e: the redirect's late return after Home must not land on Settings.
settle_home 11f-home
KB_DIR="/sdcard/Pictures/Liquid Launcher"
KB_HIDDEN="/sdcard/Pictures/.Liquid Launcher"
KB_OTHER="/sdcard/Pictures/Keyboard"
# kb_files <dir> : the keyboard's pictures in <dir>, on one line.
kb_files() { adb shell "ls -a '$1' 2>/dev/null" | tr -d '\r' | grep -E "^keyboard-wallpaper-[12]\.jpg$" | sort | tr '\n' ' '; }
# kb_photos <relative path> : how many of the keyboard's pictures there Android lists as photos (what galleries read).
kb_photos() {
  adb shell "content query --uri content://media/external/images/media --projection _display_name --where \"relative_path='$1' AND _display_name LIKE 'keyboard-wallpaper-%'\"" 2>/dev/null | grep -c "Row:" || true
}
# kb_rows <relative path> : the keyboard pictures' rows among all files there, with their media type (1: a photo, 0: none).
kb_rows() {
  adb shell "content query --uri content://media/external/file --projection _display_name:media_type --where \"relative_path='$1' AND _display_name LIKE 'keyboard-wallpaper-%'\"" 2>/dev/null | tr -d '\r' | sed 's/^Row: [0-9]* //' | tr '\n' ';'
}
# kb_page <name> <key> : Settings › Keyboard › Look, at the row of <key>.
kb_page() {
  adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" --es screen "page:keyboard:look:$2" >/dev/null 2>&1
  wait_screen "$1" "Where the keyboard's pictures go" 10 exact || true
}
# kb_place <name> <option> <log pattern> : chooses <option> under "Where the keyboard's pictures go", waits for the move.
kb_place() {
  kb_page "$1" keyboard.wallpaperPlace
  if tap_text "$1" "Where the keyboard's pictures go" exact; then
    wait_screen "$1-dlg" "$2" 6 exact || true
    tap_text "$1-dlg" "$2" exact || note "the option \"$2\" could not be tapped"
    wait_log "$3" 15
  else
    note "the row \"Where the keyboard's pictures go\" could not be tapped"
    python3 ci/describe_ui.py "$OUT/$1.xml" 30 | sed 's/^/        /'
  fi
}
kb_page 11f-page keyboard.wallpaper
if tap_text 11f-page "Your wallpaper behind the keys" exact; then
  wait_log "both pictures written in Pictures/Liquid Launcher" 15
else
  note "the switch \"Your wallpaper behind the keys\" could not be tapped"
fi
NOW=$(kb_files "$KB_DIR")
if echo "$NOW" | grep -q "keyboard-wallpaper-1.jpg keyboard-wallpaper-2.jpg"; then
  pass "the keyboard's two pictures are written in Pictures/Liquid Launcher"
else
  fail "the keyboard's two pictures are written in Pictures/Liquid Launcher (found: ${NOW:-nothing})"
fi
note "Android lists $(kb_photos 'Pictures/Liquid Launcher/') of them as photos (galleries show them)"
# Hidden (D220): Pictures/.Liquid Launcher, made through the file system. WM Keyboard is not on the emulator, so nothing
# refuses the move; what is checked is what galleries see.
kb_place 11f-hide "Hidden from galleries" "test of the hidden folder"
NOW=$(kb_files "$KB_HIDDEN")
OLD=$(kb_files "$KB_DIR")
if echo "$NOW" | grep -q "keyboard-wallpaper-1.jpg keyboard-wallpaper-2.jpg" && [ -z "$OLD" ]; then
  pass "hidden from galleries: the pictures move to Pictures/.Liquid Launcher, the visible ones are deleted"
else
  fail "hidden from galleries: the pictures move to Pictures/.Liquid Launcher, the visible ones are deleted (hidden: ${NOW:-nothing}; visible: ${OLD:-nothing})"
fi
PHOTOS=$(kb_photos 'Pictures/.Liquid Launcher/')
if [ "$PHOTOS" = "0" ]; then
  pass "hidden from galleries: Android lists none of the hidden pictures as photos, so no gallery shows them"
else
  fail "hidden from galleries: Android lists none of the hidden pictures as photos (it lists $PHOTOS)"
fi
note "the hidden pictures among all files: $(kb_rows 'Pictures/.Liquid Launcher/')"
kb_place 11f-move "Another folder…" "pictures' place: now Pictures/Keyboard"
NOW=$(kb_files "$KB_OTHER")
OLD=$(kb_files "$KB_HIDDEN")
if echo "$NOW" | grep -q "keyboard-wallpaper-1.jpg keyboard-wallpaper-2.jpg" && [ -z "$OLD" ]; then
  pass "another folder: the pictures move to Pictures/Keyboard, the hidden ones are deleted"
else
  fail "another folder: the pictures move to Pictures/Keyboard, the hidden ones are deleted (new: ${NOW:-nothing}; hidden: ${OLD:-nothing})"
fi
adb shell "ls -d '$KB_HIDDEN' 2>/dev/null" | grep -q "Liquid" && note "the empty hidden folder is still there" || note "the empty hidden folder is gone"
kb_place 11f-back "Pictures/Liquid Launcher" "pictures' place: now Pictures/Liquid Launcher in"
NOW=$(kb_files "$KB_DIR")
OLD=$(kb_files "$KB_OTHER")
if echo "$NOW" | grep -q "keyboard-wallpaper-1.jpg keyboard-wallpaper-2.jpg" && [ -z "$OLD" ]; then
  pass "back to Pictures/Liquid Launcher: the pictures follow, Pictures/Keyboard is emptied"
else
  fail "back to Pictures/Liquid Launcher: the pictures follow, Pictures/Keyboard is emptied (now: ${NOW:-nothing}; old: ${OLD:-nothing})"
fi
grep -E "Keyboard: (pictures' place|wallpaper behind the keys: both)" "$LOG" | tail -10 | sed 's/^/        /'
# The switch off again, as it was.
kb_page 11f-off keyboard.wallpaper
tap_text 11f-off "Your wallpaper behind the keys" exact || true
adb shell input keyevent KEYCODE_HOME
sleep 1
}

# 0.21.0 (D240): Liquid Vault's door, with the released Liquid Vault beside the launcher. Both APKs carry the private key,
# so this is the real signature permission. Last in its part: it adds a work profile, and takes it away again.
VAULT=dev.liquid.vault
VAULT_APK_URL="https://github.com/snietsk6205/liquid_vault/releases/download/v0.7.0/LiquidVault-0.7.0-build36.apk"
# vault_page <name> <text> : Settings › Wallpaper and layouts › Folders and Vault › More, until <text> shows.
vault_page() {
  adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" --es screen "page:wallpaperFolders:more" >/dev/null 2>&1
  wait_screen "$1" "$2" 15 exact || true
}
blk_vault() {
section "21. Liquid Vault's door"
clear_anr
if [ ! -s "$OUT/vault.apk" ] && ! curl -fsSL --retry 3 --max-time 90 -o "$OUT/vault.apk" "$VAULT_APK_URL"; then
  rm -f "$OUT/vault.apk"
  fail "Liquid Vault's release could be downloaded"
  return
fi
vault_page 21-none "Liquid Vault is not on this phone."
if on_screen 21-none "Liquid Vault is not on this phone." exact; then pass "without Liquid Vault its page says so"; else fail "without Liquid Vault its page says so"; texts 21-none 30; fi
# Installed after the launcher on purpose: that is the order on the phone when only Liquid Vault is new.
adb install -r "$OUT/vault.apk" | tr -d '\r' | tail -1
rm -f "$OUT/vault.apk"
adb shell pm grant "$VAULT" android.permission.MODIFY_QUIET_MODE
adb shell am start -W -n "$VAULT/.ui.LauncherAlias" >/dev/null 2>&1
sleep 3
adb shell dumpsys package "$PKG" | tr -d '\r' | grep "$VAULT.permission.CONTROL" | head -3 | sed 's/^/        /'
vault_page 21-novault "Liquid Vault has made no Vault yet."
if on_screen 21-novault "Liquid Vault has made no Vault yet." exact; then
  pass "Android lets the launcher in at Liquid Vault's door (same private key)"
else
  fail "Android lets the launcher in at Liquid Vault's door (same private key)"
  texts 21-novault 30
fi
# The Vault, made as Liquid Vault's own emulator test makes it.
adb shell pm create-user --profileOf 0 --managed Vault | tr -d '\r'
VAULT_USER=$(adb shell pm list users | tr -d '\r' | grep -oE '\{[0-9]+:Vault' | grep -oE '[0-9]+' | tail -1)
if [ -z "$VAULT_USER" ]; then fail "the emulator makes a work profile for the Vault"; return; fi
adb shell pm install-existing --user "$VAULT_USER" "$VAULT" >/dev/null
adb shell dpm set-profile-owner --user "$VAULT_USER" "$VAULT/.admin.VaultAdminReceiver" | tr -d '\r'
adb shell am start-user -w "$VAULT_USER" | tr -d '\r'
adb shell am start --user "$VAULT_USER" -n "$VAULT/.ui.MainActivity" -a dev.liquid.vault.action.FINISH_SETUP >/dev/null 2>&1
sleep 5
vault_page 21-running "Running."
if on_screen 21-running "Running." exact && on_screen 21-running "Pause" exact && on_screen 21-running "Lock" exact; then pass "the page shows the Vault running, with Pause and Lock"; else fail "the page shows the Vault running, with Pause and Lock"; texts 21-running 30; fi
adb exec-out screencap -p > "$OUT/21-running.png" 2>/dev/null || true
# Its button for the home menu, then the home menu itself: hold empty space, tap Pause Vault, then Resume Vault.
if tap_text 21-running "Add to the home menu" exact; then
  wait_screen 21-added "Its button is in the home menu. The pill and any gesture can have it too." 6 exact || true
fi
# vault_button <name> <label> : opens the home menu and taps <label>.
vault_button() {
  settle_home "$1-home"
  local try
  for try in 1 2; do
    adb shell input swipe 540 1250 540 1250 1000
    wait_screen "$1" "$2" 6 exact || true
    on_screen "$1" "$2" exact && break
  done
  adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true
  tap_text "$1" "$2" exact
}
# vault_quiet : true while Android says the Vault is paused. vault_is <true|false> <seconds> : waits until Android itself says the Vault is paused, or not.
vault_quiet() { adb shell dumpsys user | tr -d '\r' | grep -A3 "UserInfo{$VAULT_USER:" | grep -q "QUIET_MODE" && echo true || echo false; }
vault_is() {
  local end=$((SECONDS + $2))
  while [ $SECONDS -lt $end ]; do [ "$(vault_quiet)" = "$1" ] && return 0; sleep 1; done
  return 1
}
if vault_button 21-menu "Pause Vault" && vault_is true 20; then pass "Pause Vault in the home menu pauses the Vault"; else fail "Pause Vault in the home menu pauses the Vault"; texts 21-menu 30; adb shell dumpsys user | grep "UserInfo{" | sed 's/^/        /'; fi
sleep 3
if vault_button 21-menu2 "Resume Vault" && vault_is false 40; then pass "the same button says Resume Vault, and resumes it"; else fail "the same button says Resume Vault, and resumes it"; texts 21-menu2 30; fi
# Right after a resume Liquid Vault does not see its Vault for a moment: the page must not stay on "no Vault yet".
vault_page 21-back "Running."
if on_screen 21-back "Running." exact; then pass "after Resume the page shows the Vault running again"; else fail "after Resume the page shows the Vault running again"; texts 21-back 30; fi
grep -E "Vault: (state|pause|resume|lock):" "$LOG" | tail -8 | sed 's/^/        /'
adb shell pm remove-user "$VAULT_USER" | tr -d '\r'
adb uninstall "$VAULT" | tr -d '\r' | tail -1
adb shell input keyevent KEYCODE_HOME
sleep 1
}

# date_pos <dump> : the centre of the clock's date ("Tuesday 24 November", the clock's default format).
date_pos() {
  python3 - "$OUT/$1.xml" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(1)
days = "Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday"
for n in root.iter("node"):
    text = (n.get("text") or "").strip()
    if re.fullmatch(r"(%s) \d{1,2} [A-Z][a-z]+" % days, text):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if m:
            l, t, r, b = map(int, m.groups())
            if r > l and b > t:
                print((l + r) // 2, (t + b) // 2)
                sys.exit(0)
sys.exit(1)
PY
}

blk_calendar() {
clear_anr
# 0.16.0 (D209–D212): the liquid calendar grows out of the clock's date. The date is off on a fresh install: switch it on
# (Settings › Home › Clock), tap the date on the home screen, look at the four views and close it with Back. In the study
# part 14b's test calendar is there, so today's agenda shows its block.
section "18. The calendar from the clock's date: views, the school year, Back"
adb shell pm grant "$PKG" android.permission.READ_CALENDAR 2>/dev/null
switch_date() {
  adb shell am start --activity-clear-task -n "$SETTINGS_ACTIVITY" --es screen page:clock:layout >/dev/null
  wait_top "SettingsActivity" 8 || true
  wait_screen 18-settings "Show the date" 8 exact || true
  tap_text 18-settings "Show the date" exact || note "no \"Show the date\" switch on the clock's page"
  sleep 1
  adb shell am start -n "$HOME_ACTIVITY" >/dev/null
  wait_top "$HOME_ACTIVITY" 8 || true
  sleep 2
  dump 18-home
}
switch_date
# A tap switches it: if an earlier block had it on already, this one switched it off.
date_pos 18-home >/dev/null || switch_date
OPENED0=$(grep -c "Calendar: opened from the clock's date" "$LOG" || true)
calendar_opened() { [ "$(grep -c "Calendar: opened from the clock's date" "$LOG" || true)" -gt "$OPENED0" ]; }
if DATE=$(date_pos 18-home); then
  adb shell input tap $DATE
  wait_until 8 calendar_opened || true
  wait_screen 18-month "Agenda view" 8 || true
  peek 18-month
  if calendar_opened && on_screen 18-month "Month view, shown"; then pass "a tap on the clock's date opens the calendar on the month"; else fail "a tap on the clock's date opens the calendar on the month"; python3 ci/describe_ui.py "$OUT/18-month.xml" 30 | sed 's/^/        /'; fi
  # The Islamic holidays come from Android's own Hijri tables (java.time's HijrahDate): they must be there.
  if grep -qE "Calendar: Hijri today: [0-9]+ .* 14[0-9][0-9]" "$LOG"; then pass "Android has the Hijri tables ($(grep -oE 'Hijri today: .*' "$LOG" | tail -1))"; else fail "Android has the Hijri tables"; grep "Calendar:" "$LOG" | tail -4 | sed 's/^/        /'; fi
  if [ -n "${EVENT_ID:-}" ]; then
    if on_screen 18-month "Proba 2 smoke block"; then pass "today's agenda shows the phone's events"; else fail "today's agenda shows the phone's events"; fi
  else
    note "no test calendar (no root): the events in the agenda are not checked"
  fi
  idle_frames "calendar"
  tap_text 18-month "Agenda view" exact || tap_text 18-month "Agenda view" || true
  wait_screen 18-agenda "Agenda view, shown" 8 || true
  peek 18-agenda
  # The countdowns scroll sideways: the first ones on screen depend on the day (the winter break, a revision, DS P2).
  if on_screen 18-agenda "Winter break in" || on_screen 18-agenda "Révision in" || on_screen 18-agenda "DS P2 in"; then
    pass "the agenda counts down to the built-in school dates"
  else
    fail "the agenda counts down to the built-in school dates"
    python3 ci/describe_ui.py "$OUT/18-agenda.xml" 30 | sed 's/^/        /'
  fi
  YEAR0=$(grep -c "Calendar: year " "$LOG" || true)
  tap_text 18-agenda "Year view" exact || tap_text 18-agenda "Year view" || true
  wait_screen 18-year "Previous year" 8 || true
  peek 18-year
  year_read() { [ "$(grep -c "Calendar: year " "$LOG" || true)" -gt "$YEAR0" ]; }
  wait_until 6 year_read || true
  if on_screen 18-year "more events" && year_read; then
    pass "the year view draws the heatmap from the phone's events"
    grep "Calendar: year " "$LOG" | tail -1 | sed 's/^/        /'
  else
    fail "the year view draws the heatmap from the phone's events"
    python3 ci/describe_ui.py "$OUT/18-year.xml" 30 | sed 's/^/        /'
  fi
  tap_text 18-year "Week view" exact || tap_text 18-year "Week view" || true
  wait_screen 18-week "Previous week" 8 || true
  if on_screen 18-week "Previous week"; then pass "the week strip shows"; else fail "the week strip shows"; fi
  CLOSED0=$(grep -c "Calendar: closed" "$LOG" || true)
  adb shell input keyevent KEYCODE_BACK
  calendar_closed() { [ "$(grep -c "Calendar: closed" "$LOG" || true)" -gt "$CLOSED0" ]; }
  wait_until 6 calendar_closed || true
  wait_gone 18-closed "Agenda view" 6 || true
  if calendar_closed && ! on_screen 18-closed "Agenda view"; then pass "Back shrinks the calendar back into the date"; else fail "Back shrinks the calendar back into the date"; fi
else
  fail "the clock shows its date once \"Show the date\" is on"
  python3 ci/describe_ui.py "$OUT/18-home.xml" 30 | sed 's/^/        /'
fi
}

blk_shaders() {
section "15. Wallpaper transition shaders"
# 0.7.0: ripple, ink, shine and melt are AGSL shaders compiled when the home screen starts; a shader that does not
# compile falls back to the liquid fade, so it would never show as a crash. The launcher logs which compiled.
# 0.16.0: and the liquid wipe out of the pill.
if grep -q "transition shaders ready: ripple, pill, ink, shine, melt" "$LOG" && ! grep -q "transition shader.*unavailable" "$LOG"; then
  pass "the five transition shaders compile"
else
  fail "the five transition shaders compile"
  grep -E "transition shader" "$LOG" | tail -6
fi

section "16. Real glass shader"
# 0.9.12 (P4): the glass's AGSL shader compiles when the home screen starts; if it did not, the glass would quietly
# fall back to the simple lens, so the launcher logs which it got.
if grep -q "liquid glass shader ready" "$LOG"; then
  pass "the real glass shader compiles"
else
  fail "the real glass shader compiles"
  grep -E "liquid glass shader" "$LOG" | tail -4
fi
}

blk_restart() {
clear_anr
# 0.19.0 (D232): the restart timer's restart (Settings › System › Restart timer › Restart now): the launcher saves its
# data and log and ends its process; the system must bring the redirect's accessibility service back by itself (it
# is a bound service), the log of before the restart must still be there, and Home from another app must redirect.
section "20. Restart timer: the redirect comes back by itself"
adb shell input keyevent KEYCODE_HOME
sleep 1.5
PID_BEFORE=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')
BACK0=$(grep -c "restart: back" "$LOG" || true)
adb shell am start -n "$HOME_ACTIVITY" --es dev.liquid.launcher.OPEN restartNow >/dev/null
restarted() { [ "$(grep -c "restart: back" "$LOG" || true)" -gt "$BACK0" ]; }
wait_until 60 restarted || true
PID_AFTER=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')
if restarted; then
  pass "the launcher restarted (process $PID_BEFORE -> $PID_AFTER)"
  grep "restart: " "$LOG" | tail -2 | sed 's/^.*Restart: /        /'
else
  fail "the launcher restarted (process $PID_BEFORE -> ${PID_AFTER:-none})"
  grep -E "restart: |Restart" "$LOG" | tail -4 | sed 's/^/        /'
fi
if grep "restart: back" "$LOG" | tail -1 | grep -q "connected by itself"; then
  pass "the redirect's accessibility service connected again by itself"
else
  fail "the redirect's accessibility service connected again by itself"
fi
wait_until 20 service_ready || true
adb shell am start -a android.settings.SETTINGS >/dev/null
wait_top "com.android.settings" 10 || echo "note: system settings did not open"
sleep 2
adb shell input keyevent KEYCODE_HOME
if wait_top "$HOME_ACTIVITY" 8; then pass "after the restart, app -> home redirected"; else fail "after the restart, app -> home redirected"; redirect_trace; fi
}

blk_bench() {
clear_anr
# 0.19.0 (D230): the frame bench (Settings → Diagnostics → Frame bench) with Med's keyboard theme (Letterpress, frost):
# the drawer, search, the home menu, the Slices picker and a wallpaper switch, each a "Frames: … bench: <step>" line.
# The emulator draws in software: these numbers only compare two builds with each other (before and after a change),
# never with the phone. Run last in the drawer part, after 11b has filled the library.
section "19. Frame bench (Med's theme)"
adb shell input keyevent KEYCODE_HOME
sleep 1.5
BENCH_DONE=$(grep -c "frame bench: done" "$LOG" || true)
adb shell am start -n "$HOME_ACTIVITY" --es dev.liquid.launcher.OPEN frameBenchMedTheme >/dev/null
bench_done() { [ "$(grep -c "frame bench: done" "$LOG" || true)" -gt "$BENCH_DONE" ]; }
wait_until 150 bench_done || true
if bench_done; then
  pass "the frame bench runs to its end"
else
  fail "the frame bench runs to its end"
  grep "frame bench" "$LOG" | tail -4 | sed 's/^/        /'
fi
echo "      FRAME BENCH (compare with another build's run, never with the phone):"
grep -E "Frames:.*(bench: |Wallpaper switch)|Wallpaper switch \(" "$LOG" | sed 's/^.*Frames: /        /; s/^.*Wallpaper: /        /' | tail -12
adb shell input keyevent KEYCODE_HOME
sleep 1
}

blk_speed() {
clear_anr
# 0.11.2: the speed check (Settings → Diagnostics → Speed check) plays the drawer, search, the home menu and the study
# hub with each way of drawing the glass, each step a "Frames:" line of its own. It must run to its end: every way of
# drawing the glass (no blur, frosted, liquid, no shadows, no material, a flat tint) is drawn on the way.
section "17. Speed check"
adb shell input keyevent KEYCODE_HOME
sleep 1.5
SPEED_DONE=$(grep -c "speed check: done" "$LOG" || true)
adb shell am start -n "$HOME_ACTIVITY" --es dev.liquid.launcher.OPEN speedCheck >/dev/null
speed_done() { [ "$(grep -c "speed check: done" "$LOG" || true)" -gt "$SPEED_DONE" ]; }
wait_until 180 speed_done || true
if [ "$(grep -c "speed check: done" "$LOG" || true)" -gt "$SPEED_DONE" ]; then
  pass "the speed check runs to its end"
  echo "      $(grep -c "Frames:.*speed check:" "$LOG" || true) measured steps; the first and the last:"
  grep "Frames:.*speed check:" "$LOG" | head -1 | sed 's/^/        /'
  grep "Frames:.*speed check:" "$LOG" | tail -1 | sed 's/^/        /'
else
  fail "the speed check runs to its end"
  grep "speed check" "$LOG" | tail -6 | sed 's/^/        /'
fi
adb shell input keyevent KEYCODE_HOME
sleep 1
}

for block in $BLOCKS; do "blk_$block"; done

# Wait for the service to be back after the screen dumps before the crash check.
for i in $(seq 1 40); do service_up && break; sleep 0.5; done
if [ "$ANR_DIALOGS" -gt 0 ]; then echo "NOTE: dismissed $ANR_DIALOGS 'not responding' dialog(s); the emulator was slow (see logcat for ANR reasons)"; fi

section "8. No crashes"
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null
if grep -A3 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "$PKG"; then
  fail "no crash in logcat"
  grep -A25 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -80
else
  pass "no crash in logcat"
fi

kill "$LOGCAT_PID" 2>/dev/null
section "Launcher log"
sed -E 's/^([0-9-]+ )?([0-9:.]+) .*LiquidLauncher[^:]*: /\2 /' "$LOG" | tail -220

echo
echo "IDLE FRAMES (a still screen draws next to nothing):$IDLE_REPORT"
echo
section "-"
echo "TIME PER SECTION, part '$PART' ($SECONDS s in all):$SECTION_TIMES"
echo
echo "SLOW WAITS (5 s or more, or gave up):${WAIT_NOTES:-
  none}"
echo
if [ "$FAILS" -eq 0 ]; then
  echo "SMOKE RESULT ($PART): all checks passed"
else
  echo "SMOKE RESULT ($PART): $FAILS check(s) failed:$FAILED_CHECKS"
fi
exit "$FAILS"
