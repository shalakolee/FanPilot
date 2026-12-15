# FanPilot

**Security notice** — A user reported “Harmful app blocked” for build 4. The cause remains unresolved. The Bluetooth changes in later builds do not resolve that warning. Keep Play Protect enabled and do not proceed past a security block.

[Private phone builds](https://github.com/shalakolee/FanPilot/tree/main/downloads) require Android 12 or newer. Keep FanLamp Pro installed until each fixture works. Allow Nearby devices and enable Bluetooth. Retry your first action after granting permission.

![Setup and sample group controls](preview.png)

## Room controls and groups

If you have build 1, install the latest build over it once and configure updates for this repository. The package and signing identity are unchanged. The old update token is not used. You can revoke it if no other app needs it.

* Tap **Groups** or the room name to switch targets. Choose **Create group**, enter a name, select fixtures and save. **All devices** appears with two or more fixtures and includes future additions. Edit or delete a saved group from the gear menu. A fixture can belong to several groups.
* Drag the illuminated arc to set brightness. Release to broadcast. Use the warmth slider for the color mix. Use **On** or **Off** for a specific light command. Some remotes interpret both as a toggle.
* Hold **Night**, **Relax** or **Focus** to save the current brightness and warmth and select a fan speed, stop, or leave it unchanged. Tap a scene to turn on the light and apply it. Each group and each fixture has its own scenes.
* Choose a local room photo from the gear menu. The default image is illustrative.
* A group uses six speed steps. A three-speed fan maps steps 1–2, 3–4 and 5–6 to low, medium and high. Each receiver gets its own broadcast. Keep the app open and nearby until the queue finishes. Large groups take longer. Group settings show your last selection for that group. Individual actions or external remotes can change the actual state.

## Controls and light estimates

* **Settings → Remove device** removes the selected fixture from the phone and its groups after confirmation. The same action appears below each fixture’s controls. Physical pairing stays intact.
* **Dim** and **Bright** adjust the saved brightness. **K −** makes the light warmer and **K +** makes it cooler. **Cycle** rotates among warm, neutral and cool mixes. The Night scene defaults to dim warm light.
* **F / R** chooses forward or reverse. Stop the fan and wait until the blades stop first. **Breeze** selects natural wind. **2 h timer** requests a timer on the fixture itself. **All off** targets both light and fan for the selected fixture or group. Receiver support varies.
* The Bluetooth protocol has no live state query. The light estimate starts unknown and clears when FanPilot stops. It tracks Android starting a power broadcast, which does not guarantee delivery. Tap the estimate to correct it without sending a command.
* **Listen to remote** follows recognized light, brightness, warmth and speed buttons from matching remotes while FanPilot is open. Relative steps are estimates based on existing settings. A toggle needs a known starting state. Missed presses, timers, other apps and wall switches can leave estimates inaccurate. Listening ends when the screen leaves the foreground or a setup scan starts. For a previously copied fixture use **Learn with this fixture** once to link the handset.

## Learn from a handheld remote

If you have a working fixture, select it and choose **Settings → Edit fixture → Learn with this fixture**. Tap **Listen** and use that fixture’s own remote as described below. This test uses the saved formats as hints, with the controller ID and channel from the remote. A confirmed test remembers the format locally for future scans and leaves the working profile untouched. Tap **Add another** to learn a different light. No log, power cycle or new pairing is needed for this test.

Build 7 preserves the high controller byte in long legacy frames and supports a service-data variant of the modern handset format. The phone cannot detect whether a fixture responded. If no test works, cancel and keep your working profile.

1. Tap **Learn from remote** on the first screen or open **Settings → Add fixture → Learn from remote**. Allow Nearby devices.
2. Leave your fixture powered on. Hold its working Bluetooth remote near your phone and press brightness up, release, then press brightness down within 30 seconds. Two different light buttons can also work. Repeated copies of one button are ignored.
3. Set the light to half brightness using the remote. Tap **Set low** for a fixed level or use **Down** and **Up**. For **On**, switch the light off first. The phone reports whether Android started the broadcast. Only tap **It worked** if you see the fixture respond, then name it and save. If nothing happens, tap **Next format** and test again.
4. Repeat for each independent remote or channel. Fixtures sharing a remote address may respond together.

This uses the existing Bluetooth controller identity. FanPilot listens during setup or when remote listening is enabled, stores the profile locally and never sends a pairing command through a learned remote profile. Only use your own remotes. Some remotes toggle power, and some fixtures may accept only a subset of commands. Infrared, non-Bluetooth radio, and unsupported Bluetooth protocols require another setup method. Support was tested with reference packets, and physical compatibility depends on your hardware.

## Auto detect

Choose **Auto detect** to listen for compatible commands from another phone running FanLamp Pro. Tap Finish and select only your own signals. Idle fixtures do not advertise their settings. With one phone, choose **Wall switch** in Auto detect to try automatic pairing using all three formats. Pairing may replace an existing controller. Power-cycle only the selected fixture and tap Pair within five seconds. Existing profiles remain usable after updating. File and bug report imports have been removed.

## Private updates

Open the gear menu and choose Updates to see the installed version and build. With no saved fixtures, the gear opens Updates directly. Choose Set up automatic checks. Enter a fine-grained GitHub token limited to the FanPilot repository with read-only Contents permission. The token is encrypted with Android Keystore. The app checks at launch and offers newer builds. It verifies package name, version and signing identity. Android requires installation approval. Replace expired tokens under Updates.

## Development

Use Java 17, Gradle 8.11.1 and Android SDK 35. Run `gradle :app:assembleDebug` for a test APK. To run the protocol tests from the project root:

```sh
mkdir -p build/test
javac -d build/test app/src/main/java/com/fanpilot/control/{Protocol,Remote}.java tests/Check.java
java -cp build/test com.fanpilot.control.Check
```

For releases restore key.p12 and password to ~/.fanpilot with owner-only permissions. Never commit either. Increase versionCode and versionName, commit to the main branch, then run ./publish.sh with GitHub push access. The script verifies the original certificate and adds a numbered APK to the downloads folder.

The updater is adapted from DeskPilot under GPLv3. Protocol implementation and reference vectors are based on [ha-ble-adv](https://github.com/NicoIIT/ha-ble-adv) under the MIT license in NOTICE.
