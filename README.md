# Bluetooth+

A modern Bluetooth app for Topway (Allwinner T3L) Android car head units: music, phones, calls,
contacts, and the unit's Bluetooth name and PIN.

![Music](screenshots/music.png)

**Status: 0.5, early.** Pairing and song titles work on a real unit (Android 8.1, TW2-X). Calls and
contacts have only been confirmed against a simulated unit so far.

## Install

1. Copy [bluetooth-plus-0.5.apk](releases/bluetooth-plus-0.5.apk) to a FAT32 USB stick.
2. Install it on the unit. Keep the original Bluetooth app.
3. On a phone or simulator, use **Start demo**: real Bluetooth needs a Topway unit.

## Log

With a USB stick plugged in, the app writes
`Android/data/app.btplus.car/files/bluetooth-plus-log.txt`. It holds commands, reply codes and
errors, but no names, phone numbers, songs or PIN.

## Turning the original app off

Bluetooth+ takes over the original app's background work, such as call pop-ups, when that app
(`com.tw.bt`) is off. **Setup > Turn original app off** does that, without Wi-Fi or a computer, if
the unit's debugging service listens on port 5555. The same button turns it back on. Restart the
unit after each change. This is untested on a real unit.

The button works only when Setup says "Safe to turn the original off: yes". On other units the sound
may run through the original app. From a computer, the same is
`adb shell pm disable-user --user 0 com.tw.bt`, and `adb shell pm enable com.tw.bt` to undo it.

## Build

Needs a JDK and the Ubuntu packages `aapt apksigner zipalign libandroid-23-java dalvik-exchange`.

    ./build.sh <keystore> <password-file>

The signing key is not in this repository. An APK signed with another key can't update an installed
copy: uninstall the old one first. `test/run.sh` explains how to run the tests.
