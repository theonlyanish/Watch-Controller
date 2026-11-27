# Watch Controller

Wear OS app that turns a Pixel Watch into a Bluetooth keyboard/mouse (HID Device profile) for a
Windows PC or Mac. Nothing is installed on the computer.

## Build and install

Open in Android Studio and run the `wear` configuration on the watch, or:

```
gradlew :wear:installRelease
```

Release is signed with the debug key and is noticeably smoother than debug on watch hardware.

## Pairing a computer (order matters)

1. Open the app on the watch and allow Bluetooth. Leave it open: the computer only sees the
   keyboard/mouse service while the app is registered.
2. Bluetooth icon → **Add computer** to make the watch visible for two minutes.
3. On the computer, add a Bluetooth device and pick the watch.
   - Windows: Settings → Bluetooth & devices → Add device → Bluetooth.
   - Mac: System Settings → Bluetooth, then Connect next to the watch.
4. Confirm the code on both screens. The status line on the watch shows the computer's name.

If the watch was paired with that computer before (or before a descriptor change), remove it on
the computer first, then pair again. Computers cache the HID descriptor at pairing.

After that, opening the app reconnects to the last computer. Switch computers from the list.

### Windows: turn off the watch's audio services

Windows also adds the watch as a Bluetooth headset (Hands-Free, A2DP, AVRCP). It then sends
volume keys from the watch to the watch's own headset volume instead of the speakers, and may
make the watch the default communications device for calls. Once per PC:

Control Panel → Devices and Printers → right-click Pixel Watch 4 → Properties → Services →
untick everything except **Drivers for keyboard, mice, etc (HID)** and **WearableBt**:
Advanced Audio Source, Handsfree Telephony, Handsfree Telephony Gateway, Remote Control and
Remotely Controllable Device. Windows names these from the watch's side.

## Away from the computer

The buttons and crown follow the connection. With a computer connected they control it. With
none (away from home, or the PC is off) they control the watch's own media: its player, or the
phone and earbuds through Wear OS media controls. The status line says which: the computer's
name, or "Watch media".

## Layout

```
wear/src/main/java/dev/anish/watchcontroller/
  hid/       descriptor, HidLink + foreground service, paired hosts
  input/     sensor and crown mapping
  feedback/  haptics
  config/    tunables
  ui/        activity and screens
```

## Controls

**Media screen** (start): play/pause and volume buttons; crown = volume; double pinch =
play/pause; hold an empty area and roll the wrist = volume knob; flick the forearm out/in =
next/previous track. Wrist turn doesn't exit.

**Pointer screen** (mouse icon): hold anywhere and move the hand to move the cursor; tap to
left-click (it waits 0.25 s for a second tap); tap twice to double-click; tap then hold and move
to drag; crown = scroll wheel. Needs a connected computer. Music-note icon or swipe back
returns to media. The "1 hand" button switches to hands-free pointing (no hold) with double
pinch to click, or with hold-still (dwell) to click.

## License

[MIT](LICENSE)
