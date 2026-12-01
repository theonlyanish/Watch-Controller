# Watch Controller

[![Tests](https://github.com/theonlyanish/Watch-Controller/actions/workflows/test.yml/badge.svg)](https://github.com/theonlyanish/Watch-Controller/actions/workflows/test.yml)

A Wear OS app that turns a Pixel Watch into a Bluetooth mouse and media remote for a Windows PC
or Mac. Point at the screen by moving your hand, click with a tap or a pinch, skip tracks with a
flick of the wrist, and switch between computers by pointing your arm at the one you want.
Nothing is installed on the computer: the watch shows up as an ordinary Bluetooth HID device.

<!-- Demo: add a short clip or GIF of the watch and the screen together here. -->

## What it does

- **Cursor flow between computers.** In pointer mode, swing your arm off the edge of one screen
  toward another computer and the cursor carries on there, entering from the edge you crossed.
  Like a multi-computer mouse, but nothing is installed and your arm decides where it goes.
- **Point to switch.** Aim your arm at another computer and the watch offers it with a tick and
  a "Tap: → Laptop" chip; tap to switch. Each computer's direction is saved once, from the
  compass.
- **Air pointer.** Hold the screen and move your hand to move the cursor. Tap to click, double-tap
  to double-click, tap-and-hold to drag, turn the crown to scroll.
- **One-handed mode.** The cursor follows the wrist with no hold, and clicks come from a double
  pinch or from holding the cursor still.
- **Media remote.** Crown for volume with a haptic tick per step, double pinch for play/pause,
  hold and roll the wrist like a volume knob, flick the forearm for next/previous track.
- **Works away from the computer.** With no computer connected, the same controls drive the
  watch's own media (its player, or the phone and earbuds through Wear OS media controls).

## How it works

The watch registers as a composite HID device (a mouse plus a consumer-control collection for
media keys) through Android's `BluetoothHidDevice` API, and sends relative reports from a
foreground service. The interesting work is turning noisy wrist sensors into controls that feel
precise.

**Carrying the cursor between computers.** HID reports are relative, so the watch never knows
where the cursor is. It doesn't need to: each screen is saved as a span of compass headings, and
once the arm is 8° past the current screen's edge and inside another's span, the cursor is
already pinned against that edge by the host. The watch switches to the other computer, then
sends a burst of full-speed reports toward the edge it entered from, so the cursor appears there
and follows on. Requiring the arm to be inside the target span gives hysteresis for free, and a
short cooldown stops a hop bouncing straight back ([`CursorFlow`](wear/src/main/java/dev/anish/watchcontroller/input/CursorFlow.kt)).

**Pointing at a computer to pick it.** The rotation vector (gyro, accelerometer and
magnetometer) gives the forearm's compass heading. Each computer gets a saved heading, and the
nearest one within 25° is the target ([`Aim`](wear/src/main/java/dev/anish/watchcontroller/input/Aim.kt)).
Indoors, steel and electronics bend the magnetic field, so the heading isn't true north, but it
repeats from the same spot, which is all matching needs. Headings are smoothed as unit vectors
so passing through north doesn't swing the average the long way round. The compass only runs
while the app is in front and at least one direction is saved.

**Room-frame motion, not watch-frame.** A gyroscope reports rotation about the watch's own axes,
so a cursor driven by them goes diagonal as soon as the wrist is rolled. [`WorldRates`](wear/src/main/java/dev/anish/watchcontroller/input/WorldRates.kt)
projects each gyro sample onto true vertical (from gravity) and onto the level axis across the
forearm, so left/right and up/down mean the same thing however the wrist is turned.

**Rate-based, clutched control.** Nothing is integrated into an absolute position, so there is no
drift, and releasing and re-engaging never makes the cursor jump. Touch-down starts the gyro so it
is warm, but the cursor only follows once the touch outlasts a tap; the jolt of the finger
landing is discarded ([`AirPointer`](wear/src/main/java/dev/anish/watchcontroller/input/AirPointer.kt)).

**Smoothing without lag.** Each axis runs through a [One Euro filter](wear/src/main/java/dev/anish/watchcontroller/input/OneEuro.kt)
(Casiez et al., 2012): heavy smoothing when the hand is slow, to remove tremor, and almost none
when it is fast, to avoid lag. [`PointerMapper`](wear/src/main/java/dev/anish/watchcontroller/input/PointerMapper.kt)
then applies a soft deadband (a resting hand holds the cursor still, with no speed jump where
motion starts) and a smoothstep acceleration curve, so small moves are precise and large ones
cross the screen. Sub-pixel remainders and anything past one report's ±127 carry into the next
report instead of being lost.

**Clicking without moving the cursor.** A double pinch moves the wrist, and the system reports the
gesture a moment later, by which time the cursor has drifted off target. The pointer keeps a short
history of what it sent, rewinds the last 300 ms of motion, freezes briefly, then clicks
([`OneHandClick`](wear/src/main/java/dev/anish/watchcontroller/input/OneHandClick.kt)).

**Ordering on the sensor thread.** Moves are sent from the sensor thread. Drag start, release and
the final button-up are posted to that same thread, so a late move report can never arrive after
the button is released and turn a drag into a stray click.

**Gestures that don't misfire.** The flick detector requires the yaw rate to cross a threshold,
dominate the other axes, and sweep a minimum angle within a short window, then locks out the
opposite direction so the return stroke doesn't fire too
([`FlickDetector`](wear/src/main/java/dev/anish/watchcontroller/input/FlickDetector.kt)).

The detection and mapping logic is plain Kotlin with no Android dependencies, and is covered by
unit tests in [`wear/src/test`](wear/src/test/java/dev/anish/watchcontroller).

## Build and install

Requires Android Studio (or a JDK) and a Wear OS 3+ watch with developer mode on.

```
./gradlew :wear:installRelease
```

Use the release build: it is noticeably smoother than debug on watch hardware. It is signed with
the debug key so it installs straight from the build.

Run the unit tests with:

```
./gradlew :wear:testDebugUnitTest
```

## Pairing a computer (order matters)

1. Open the app on the watch and allow Bluetooth. Leave it open: the computer only sees the
   mouse service while the app is registered.
2. Bluetooth icon → **Add computer** to make the watch visible for two minutes.
3. On the computer, add a Bluetooth device and pick the watch.
   - Windows: Settings → Bluetooth & devices → Add device → Bluetooth.
   - Mac: System Settings → Bluetooth, then Connect next to the watch.
4. Confirm the code on both screens. The status line on the watch shows the computer's name.

If the watch was paired with that computer before, remove it on the computer first, then pair
again. Computers cache the HID descriptor at pairing.

After that, opening the app reconnects to the last computer. Pair each computer you want to
switch between the same way.

### Windows: turn off the watch's audio services

Windows also adds the watch as a Bluetooth headset (Hands-Free, A2DP, AVRCP). It then sends
volume keys from the watch to the watch's own headset volume instead of the speakers, and may
make the watch the default communications device for calls. Once per PC:

Control Panel → Devices and Printers → right-click the watch → Properties → Services → untick
everything except **Drivers for keyboard, mice, etc (HID)** and **WearableBt**: Advanced Audio
Source, Handsfree Telephony, Handsfree Telephony Gateway, Remote Control and Remotely
Controllable Device. Windows names these from the watch's side.

## Cursor flow and point to switch

**Set up once**, with two or more computers paired: Bluetooth icon → **Set directions**. Standing
where you usually use the watch, tap a computer, point your forearm at the left edge of its
screen and tap **Save left edge**, then do the same for the right edge. Repeat for each
computer, then tap **Done**.

**Cursor flow** in pointer mode: while the cursor is following your arm, keep swinging past the
edge of the screen toward the next computer. The watch clicks, switches to that computer, and
pins the cursor to the edge you came in from, so it carries on from there. Swing back to return.
It pauses while dragging, since the held button can't follow.

**Switch** from the media screen: aim your arm at another computer and the status line at the
top turns into a **Tap: → its name** chip, with a light tick. Tap it to connect. Aim away and it
goes back to the connected computer's name.

The Bluetooth list has a **Point to switch** button that does the same, with a live readout of
what you are aiming at. If it says to wave the watch in a figure 8, the compass needs
calibrating.

## Controls

**Media screen** (start): play/pause and volume buttons; crown = volume; double pinch =
play/pause; hold an empty area and roll the wrist = volume knob; flick the forearm out/in =
next/previous track. Wrist turn doesn't exit. The status line shows whether the controls are
driving the computer (its name) or the watch ("Watch media"); aimed at another computer it
shows a "Tap: → name" chip, and tapping it switches.

**Pointer screen** (mouse icon): hold anywhere and move the hand to move the cursor; tap to
left-click (it waits 0.25 s for a second tap); tap twice to double-click; tap then hold and move
to drag; crown = scroll wheel. Needs a connected computer. The music-note icon or a swipe back
returns to media. The "1 hand" button switches to hands-free pointing with double pinch to
click, or with hold-still (dwell) to click.

**Tuning** (Computers → Tuning): live-edit crown step, knob roll per step, flick strength,
pointer still zone and speeds, and dwell time; changes apply to the next gesture. A short
calibration wizard (first launch, or Tuning → Calibrate again) sets the knob, flick and still
zone from your own movements.

**Tile**: add "Watch Controller" from the watch's tile list. It shows the connected computer
and opens Media or Pointer; the mode used last is highlighted, and the launcher also reopens it.

**Only while in use**: the link to the computer exists only while the app is open, plus 30
seconds after it closes, and stops 15 seconds after the watch leaves the wrist (including on the
charger). Nothing stays on the watch face. Opening the app or tapping the tile reconnects in a
second or two. Hands-free pointing keeps the screen on. The Computers screen shows battery used
this session.

## Project layout

```
wear/src/main/java/dev/anish/watchcontroller/
  hid/       HID descriptor, Bluetooth link and foreground service, paired hosts
  input/     sensors, filtering, pointer and gesture mapping
  output/    routes media keys to the computer or the watch
  feedback/  haptics
  config/    tunables and per-wearer settings
  ui/        activity and screens
tools/
  fitts/          pointing test page (Fitts' law throughput)
  hop-stats.ps1   cursor-flow hop timing from the watch's log
```

## Measuring it

**Pointing throughput.** [`tools/fitts/index.html`](tools/fitts/index.html) is a standard
ISO 9241-9 ring test: click the highlighted circle as it alternates around a ring, over four
distance and size combinations. It reports throughput in bits/s (effective-width method,
Soukoreff & MacKenzie 2004), movement time and error rate, keeps every run for comparison, and
exports CSVs. Serve it locally so the browser can keep results, e.g.
`npx http-server tools/fitts`, then run it full screen once per device (watch, trackpad, mouse)
on the same screen. On the watch, a tap click waits 0.25 s for a possible double tap, which
counts against it; one-handed pinch mode avoids that.

**Cursor-flow hop time.** Each hop logs, under the `Flow` tag, how long after the arm crossed the
edge the new computer connected and the cursor was pinned. Clear the log, do about 20 hops, then
summarise:

```
adb logcat -c
.\tools\hop-stats.ps1
```

The watch's default log buffer is small and its system services fill it within minutes, so
for a long run stream the lines to a file as they arrive (`adb logcat -s Flow:I > flow.txt`)
and pass it with `-LogFile flow.txt`.

Measured on a Pixel Watch 4 switching between a Windows desktop and a MacBook Air, 20 hops:

| Arm crosses the edge → | Median | p90 | Range |
|---|---|---|---|
| new computer connected | 2.5 s | 4.7 s | 1.6–5.3 s |
| cursor pinned and usable | 3.0 s | 5.2 s | 2.1–5.8 s |

19 of 20 hops succeeded (one timed out at 6 s). Reconnecting the Bluetooth host is the whole
cost: arm detection is immediate, and pinning adds a steady 0.5 s. Connecting to the Mac
(median 2.9 s) was slower than to the desktop (2.2 s).

**Battery.** The Computers screen shows the session's battery use, also logged under `Battery`
every 5 minutes (`adb logcat -s Battery`).

## Limitations

- Developed and tested on a Pixel Watch 4. Other watches should work
  (Wear OS 3+, HID Device profile support), but gesture thresholds may need retuning.
- Default thresholds and gains in [`Tunables`](wear/src/main/java/dev/anish/watchcontroller/config/Tunables.kt)
  were tuned by hand on the device; the calibration wizard adjusts the knob, flick and still zone
  per wearer from a few seconds of movement, not from a large recorded dataset.
- One-handed gestures (double pinch, wrist turn) need Wear OS 7 or later; on older watches the
  on-screen buttons still work.
- Point to switch uses the magnetometer, so directions are only repeatable from roughly where
  they were saved, and computers need to be at least about 50° apart as seen from there.
- Cursor flow waits for a Bluetooth reconnect, about 3 s at the median (see Measuring it), and
  enters the new screen at the right edge but not at the same height, since the watch can't see
  the cursor.
- The release build is signed with the debug key; it is not set up for Play Store distribution.

## License

[MIT](LICENSE)
