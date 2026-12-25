# Bluetooth+

A modern Bluetooth app for Topway (Allwinner T3L) Android car head units: music, phones, calls,
contacts, and the unit's Bluetooth name and PIN.

![Music](screenshots/music.png)

**Status: 0.4, early.** Connecting to a phone has worked on a real unit (Android 8.1, TW2-X). Calls,
contacts, name and PIN have only been tested against a simulated unit so far.

## Install

1. Copy [bluetooth-plus-0.4.apk](releases/bluetooth-plus-0.4.apk) to a FAT32 USB stick.
2. Install it on the unit. Keep the original Bluetooth app.
3. On a phone or simulator, use **Start demo**: real Bluetooth needs a Topway unit.

## Log

With a USB stick plugged in, the app writes
`Android/data/app.btplus.car/files/bluetooth-plus-log.txt`. It holds commands, reply codes and
errors, but no names, phone numbers, songs or PIN.

## Turning the original app off

Bluetooth+ takes over the original app's background work, such as call pop-ups, when that app
(`com.tw.bt`) is off. This is untested on a real unit. Do it only when **Setup** says
"Safe to turn the original off: yes". On other units the sound may run through the original app.

    adb connect <unit address>:5555
    adb shell pm disable-user --user 0 com.tw.bt   # then restart the unit
    adb shell pm enable com.tw.bt                  # undo, then restart again

## Build

Needs a JDK and the Ubuntu packages `aapt apksigner zipalign libandroid-23-java dalvik-exchange`.

    ./build.sh <keystore> <password-file>

The signing key is not in this repository. An APK signed with another key can't update an installed
copy: uninstall the old one first. `test/run.sh` explains how to run the tests.
