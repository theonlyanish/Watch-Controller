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

## Layout

```
wear/src/main/java/dev/anish/watchcontroller/
  hid/       descriptor, HidLink + foreground service, paired hosts
  input/     sensor and crown mapping
  feedback/  haptics
  config/    tunables
  ui/        activity and screens
```
