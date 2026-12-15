# FanPilot

**Security notice** — A user reported “Harmful app blocked” for build 4. The cause remains unresolved. The Bluetooth changes in later builds do not resolve that warning. Keep Play Protect enabled and do not proceed past a security block.

[Private phone builds](https://github.com/shalakolee/FanPilot/tree/main/downloads) require Android 12 or newer. Keep FanLamp Pro installed until each fixture works. Allow Nearby devices and enable Bluetooth. Retry your first action after granting permission.

![Setup and sample group controls](preview.png)

## Room controls and groups

If you have build 1, install the latest build over it once and configure updates for this repository. The package and signing identity are unchanged. The old update token is not used. You can revoke it if no other app needs it.

* Tap **Groups** or the room name to switch targets. Choose **Create group**, enter a name, select fixtures and save. **All devices** appears with two or more fixtures and includes future additions. Edit or delete a saved group from the gear menu. A fixture can belong to several groups.
* Drag the illuminated arc to set brightness. Release to broadcast. Use the warmth slider for the color mix. Tap the word **Light** to send an explicit on or off command even when the switch is out of sync.
* Hold **Night**, **Relax** or **Focus** to save the current brightness and warmth and select a fan speed, stop, or leave it unchanged. Tap a scene to turn on the light and apply it. Each group and each fixture has its own scenes.
* Choose a local room photo from the gear menu. The default image is illustrative.
* A group uses six speed steps. A three-speed fan maps steps 1–2, 3–4 and 5–6 to low, medium and high. Each receiver gets its own broadcast. Keep the app open and nearby until the queue finishes. Large groups take longer. Group settings show your last selection for that group. Individual actions or external remotes can change the actual state.

## Copy from FanLamp Pro

When FanLamp Pro works on this phone, **Copy from FanLamp Pro** looks for the most recent outgoing off/on sequence in an Android HCI snoop log. It cannot access the original app’s private data. It does not issue a pairing command.

1. In Android Developer options enable full Bluetooth HCI snoop logging and restart Bluetooth.
2. Use FanLamp Pro alone to turn one light off, wait three seconds and turn it back on. Confirm that the light actually responded.
3. Capture a full Android bug report locally. Turn logging off and restart Bluetooth. Keep the report private. Prefer selecting only the extracted btsnoop_hci.log. Some phones omit the log.
4. Choose **Copy from FanLamp Pro** on the setup screen or under **Add fixture**. Select the log or local report ZIP. Check the result before saving. Delete the sensitive files after import.

The matcher reads outgoing legacy and extended Bluetooth advertising commands, ignores incoming packets and looks for a matching controller address and channel within 30 seconds. The log does not identify the sending app or prove the lamp responded. Other apps can also generate matching packets. Android controls the exact flags of each broadcast. Build 6 requests connectable advertising for the short frames that normally carry flags, with a nonconnectable fallback for oversized packets. It does not start a GATT server.

## Learn from a handheld remote

If you have a working fixture, select it and choose **Settings → Edit fixture → Learn with this fixture**. Tap **Listen** and use that fixture’s own remote as described below. This test uses the saved formats as hints, with the controller ID and channel from the remote. A confirmed test remembers the format locally for future scans and leaves the working profile untouched. Tap **Add another** to learn a different light. No log, power cycle or new pairing is needed for this test.

Build 7 preserves the high controller byte in long legacy frames and supports a service-data variant of the modern handset format. The phone cannot detect whether a fixture responded. If no test works, cancel and keep your working profile.

1. Tap **Learn from remote** on the first screen or open **Settings → Add fixture → Learn from remote**. Allow Nearby devices.
2. Leave your fixture powered on. Hold its working Bluetooth remote near your phone and press brightness up, release, then press brightness down within 30 seconds. Two different light buttons can also work. Repeated copies of one button are ignored.
3. Set the light to half brightness using the remote. Tap **Set low** for a fixed level or use **Down** and **Up**. For **On**, switch the light off first. The phone reports whether Android started the broadcast. Only tap **It worked** if you see the fixture respond, then name it and save. If nothing happens, tap **Next format** and test again.
4. Repeat for each independent remote or channel. Fixtures sharing a remote address may respond together.

This uses the existing Bluetooth controller identity. FanPilot listens only during setup, stores the profile locally and never sends a pairing command through a learned remote profile. Only use your own remotes. Some remotes toggle power, and some fixtures may accept only a subset of commands. Infrared, non-Bluetooth radio, and unsupported Bluetooth protocols require another setup method. Support was tested with reference packets, and physical compatibility depends on your hardware.

## Bring over fixtures

* **Two phones** — Open FanPilot on the new phone, choose Discover from another phone, and press Light on for each fixture in FanLamp Pro on your original phone within 30 seconds. Tap Finish and select your signals in discovery order. FanPilot reads the protocol from the broadcasts and groups matching formats. Test each imported profile and use Edit fixture to rename it. A phone generally cannot hear its own Bluetooth advertisements.
* **One phone** — Choose Import from this phone. Enable full Bluetooth HCI snoop logging in Android Developer options, restart Bluetooth and operate each fixture once in FanLamp Pro. Take a full bug report and save it locally. Turn logging off and restart Bluetooth. Choose the ZIP or its btsnoop_hci.log file in FanPilot. Keep these sensitive files private and delete them afterward. Some Android builds omit the log. The importer checks for compatible packets and may find multiple versions of one controller or nearby controllers. Only select your own. Names must be entered manually.
* **Direct pairing** — Choose Pair automatically and name the fixture. Restore wall power to only that fixture and tap Pair within five seconds. FanPilot sends all three supported formats and uses them for future commands. Watch for a response, then tap Save & test. This can take longer than a learned single-format command. The fixture does not report which version worked. Pairing may replace an existing remote. Retry via Edit fixture. Removing a profile only clears the local entry.

The main light has brightness, warmth and three presets. Set three or six fan speeds in Edit fixture. Broadcasts have no acknowledgement. Stay in range and keep the app open until commands finish. Support depends on the fixture and Android Bluetooth advertising hardware.

## Private updates

Open the gear menu and choose Updates to see the installed version and build. With no saved fixtures, the gear opens Updates directly. Choose Set up automatic checks. Enter a fine-grained GitHub token limited to the FanPilot repository with read-only Contents permission. The token is encrypted with Android Keystore. The app checks at launch and offers newer builds. It verifies package name, version and signing identity. Android requires installation approval. Replace expired tokens under Updates.

## Development

Use Java 17, Gradle 8.11.1 and Android SDK 35. Run `gradle :app:assembleDebug` for a test APK. To run the protocol and local import tests from the project root:

```sh
mkdir -p build/test
javac -d build/test app/src/main/java/com/fanpilot/control/{Protocol,Remote,Importer}.java tests/Check.java
java -cp build/test com.fanpilot.control.Check
```

For releases restore key.p12 and password to ~/.fanpilot with owner-only permissions. Never commit either. Increase versionCode and versionName, commit to the main branch, then run ./publish.sh with GitHub push access. The script verifies the original certificate and adds a numbered APK to the downloads folder.

The updater is adapted from DeskPilot under GPLv3. Protocol implementation and reference vectors are based on [ha-ble-adv](https://github.com/NicoIIT/ha-ble-adv) under the MIT license in NOTICE.
