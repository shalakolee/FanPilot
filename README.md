# <img src="docs/icon.png" width="48" alt=""> FanPilot

> **Plugin branch** · [Install plugins or create your own](docs/plugins.md). FanPilot Lab installs alongside FanPilot. The stable download below does not include plugin support.

FanPilot is an open-source Android remote for compatible Bluetooth ceiling fans and lights. It supports handheld remotes, room groups, local schedules, and optional phone sync over Wi-Fi. FanPilot is licensed under [GPLv3](LICENSE).

[Download FanPilot for Android](https://raw.githubusercontent.com/shalakolee/FanPilot/main/downloads/FanPilot-29.apk) · [Release notes](https://github.com/shalakolee/FanPilot/releases)

**Security notice** — A user reported “Harmful app blocked” for build 4. The cause remains unresolved. The Bluetooth changes in later builds do not resolve that warning. Keep Play Protect enabled and do not proceed past a security block.

[Signed Android builds](https://github.com/shalakolee/FanPilot/tree/main/downloads) require Android 12 or newer. Keep FanLamp Pro installed until each fixture works. Allow Nearby devices and enable Bluetooth. Retry your first action after granting permission.

## Supported fans and lights

Start here if your fixture works with [FanLamp Pro](https://play.google.com/store/apps/details?id=com.jingyuan.fan_lamp). FanPilot speaks the V3, V2 and V1 Bluetooth advertising formats. The receiver inside the fixture determines which controls work.

| Fixture | Controls to try | Evidence |
| --- | --- | --- |
| [**LigHee KDSXB20**](https://www.fanlampshop.com/products/KDSXB20) · Six-speed ceiling fan with a dimmable white light | Light power, dimming, white temperature, night light, fan speed and combined power off | An owner confirmed that **Learn from remote** worked and the fixture responded to FanPilot. Individual controls still need verification. |
| Six-speed or three-speed fan | Speed, stop, direction, breeze, sleep and timer | Protocol support. Choose the speed count in Settings. Some receivers lack reverse or modes. |
| Dimmable or tunable-white ceiling lamp | Power, brightness, warm through cool white and night light | Protocol support. A fixed-white lamp may only respond to power or brightness. |
| RGB light or RGB accent channel on a fan | Color, intensity, RGB power and automatic cycling | Experimental. Color packets match V1, V2 and V3 reference examples. Physical RGB testing is still needed. |

**Identifying the KDSXB20** — The product page lists SKU `ZMF20SXBK01`. The tested remote has `KDSXB20` above the QR code and [FCC ID 2A9WC-BT002](https://fccid.io/2A9WC-BT002) along the bottom edge. The FCC ID identifies the Bitop BT002 remote. Other fans that use this remote may have different receivers.

**Check your fixture** with **Learn from remote** using two different button presses, or use **Auto detect** while another phone sends commands from FanLamp Pro. Keep the profile only after you see a physical change. A Bluetooth broadcast alone cannot confirm compatibility or the current light state. Infrared-only and Wi-Fi-only devices need a different controller.

## Screenshots

FanPilot 2.17 follows Android’s light and dark appearance automatically. These screenshots use sample rooms rendered with Robolectric on Android 14. The same remote adapts to a wider screen when you unfold the phone.

<p>
  <img src="docs/screenshots/remote.png" width="30%" alt="Room remote with glass brightness dial, white temperature and fan controls">
  <img src="docs/screenshots/light.png" width="30%" alt="Light mode with teal accents and neutral controls">
  <img src="docs/screenshots/house.png" width="30%" alt="Whole-house dashboard with room power and fan controls">

</p>

<p>
  <img src="docs/screenshots/unfolded-light.png" width="48%" alt="Unfolded light theme with matching rounded panels">
  <img src="docs/screenshots/unfolded-dark.png" width="48%" alt="Unfolded dark theme with matching rounded panels">
</p>

<img src="docs/screenshots/foldable-rgb.png" width="75%" alt="Unfolded layout with room photo and RGB color sliders side by side">

## Optional controls

<img src="docs/screenshots/settings.png" width="30%" alt="Room settings for RGB lighting, fan speeds and custom photos">

Select a single fixture and open **Settings → Optional controls**. Each feature is hidden by default. Showing a control sends no command. You can enable any combination of the three.

* **Auxiliary light** adds independent On and Off buttons below the white light controls for a secondary lamp.
* **Fan oscillation** adds On and Off below fan speed. Use this for a fan that swings side to side. The blade direction controls are separate.
* **RGB lighting** adds the color picker described below.

<img src="docs/screenshots/optional.png" width="65%" alt="Auxiliary light and oscillation controls enabled for one room">

The auxiliary and oscillation buttons show estimates based on commands from this phone or a recognized remote. An unselected pair means the state is unknown. These controls apply to one fixture at a time and do not sync over Wi-Fi. Packets match published examples, but both features still need physical testing on compatible fixtures.

### RGB lighting

Select a single room and turn on **Settings → RGB lighting** to show the color controls. This setting sends nothing to the fixture. Leave it off for white-only lights.

On **Remote**, tap **On** in the RGB section, then drag **Hue**, **Saturation** or **Intensity**. The swatch previews your choice. Release to send the color. **Cycle** starts the fixture's automatic color sequence. **Stop cycle** ends it. Picking a fixed color also requests a stop when FanPilot thinks cycling is active. **Cycle temp** adjusts the separate white light.

RGB settings are local to the individual room on this phone. Groups, saved scenes, schedules and linked-phone sync do not carry RGB values. The swatch shows the selected color, including during a cycle. It cannot show the actual color currently playing on the lamp.

### Feature comparison with FanLamp Pro

A static review of FanLamp Pro 1.4.7 with Rea found Bluetooth advertising commands for RGB color (`0x22` with red, green and blue bytes), automatic cycling (`0x1E` and `0x1F`) and a separate RGB power method (`0x1C` with a power flag). The power method appears in the Android bridge, but its use by the original interface is unconfirmed. [Reference packets](https://github.com/NicoIIT/ha-ble-adv/blob/aa900ec303760c15b0fa2b9b0ff83c4f16897a34/tests/codecs/test_fanlamp.py#L468-L532) cover fixed color and cycling.

* FanPilot 2.9 adds the auxiliary light (`0x12` and `0x13`) and oscillation (`0x16` with a power flag) commands found in the same review.
* FanLamp Pro includes QR transfer of pairing data and receiver unpairing. FanPilot can sync estimates between phones. Removing a room deletes its local record and leaves the physical receiver paired.
* The Android bridge also names heating, temperature, ventilation and swing functions. The review found no evidence that a standard fan exposes those options or reports live state.

## Device feedback test (2.2)

Select a single fixture, then open Settings → Test device feedback. Stay close, leave other remotes idle and avoid scheduled changes. Choose Light first. FanPilot listens for 15 seconds, then requests off and on twice. Watch the actual lamp. Brightness alternates 25% and 75% with the light already on. The separate fan test starts speed 1 twice and requests off after each start. Check that it stops. Leaving the test stops further transmissions and does not restore earlier settings.

For a passive test, switch off the fixture at the wall before tapping Listen for power-up. Keep it off for 15 seconds plus a 10-second control window. When prompted, tap Ready to switch on just before restoring power. FanPilot listens for 10 seconds without sending a command.

Switch off again before tapping Repeat power-up. Complete three runs without leaving diagnostics. The last three usable runs are compared using session-only salted hashes. A match requires the same address after every tap and no sightings while off. For up to four matches, compare time from tap, peak signal strength, connectability, first packet and manufacturer or service fields when available. Address rotation can hide matches. After copying the restart report, use Choose another test to run Brightness in the same session and see whether a repeating source also tracks the commands. Leaving diagnostics clears this comparison.

Copy the report before leaving the screen. Include what physically changed. The report omits device addresses and raw broadcasts. Scan data stays in memory during the test. Command tests compare three-second samples after Android reports each broadcast started, excluding packets containing the transmitted payloads. A new source in at least three trials or a stable byte varying with both cycles is a clue. Unrelated devices can match by chance, and Android may miss broadcasts. No scan result is used to update room estimates.

## Adaptive layouts

FanPilot 2.10 responds to changes in the measured window size as you fold, unfold or resize the app. You can stay in the same room. Remote stacks the photo and controls on a phone or cover screen. At 600 dp and above it places the glass dial beside the controls. On wide screens the photo and controls sit in matching rounded panels. The room photo and dial stay in view while you scroll the controls. A tall split layout opens fan modes by default, with Off timer beside it. House, Settings and individual-room Scenes use two columns starting at 640 dp. Single-purpose screens stay centered. Folding or rotating restores the current tab, saved room and open timer or mode controls. This layout follows window size and does not detect a physical hinge.

## Room controls and groups

Existing installations can update in place. Keep the app installed to retain saved rooms and local settings.

* Tap the room name to switch targets. Choose **Create group**, enter a name, select fixtures and save. **All devices** appears with two or more fixtures and includes future additions. Edit or delete a saved group in House. A fixture can belong to several groups.
* Swipe left or right across the room photo or dial center to switch rooms. Drag the illuminated arc for brightness or the warmth slider for the color mix. Both controls use 256 positions and display rounded percentages. Release the dial at zero to turn off the light and retain the last nonzero setting. FanPilot sends short Bluetooth previews as you drag and broadcasts the final setting on release. Group previews rotate through rooms. The final setting goes to every member. Smoothness depends on the phone and receiver. Tap the switch for light power. Some remotes interpret both as a toggle.
* **Relax**, **Focus** and saved scenes fade over about a second when the starting level is known. Night light fades from an estimated on state and finishes with the fixture’s night command. Keep the remote open until the change finishes. Local scenes retain fine values. Linked phones exchange whole percentages.
* Hold **Relax** or **Focus** to save the current brightness and warmth and select a fan speed, stop, or leave it unchanged. Tap a scene to turn on the light and apply it. Each group and each fixture has its own scenes.
* Select a room or group and open Settings → Room photo. Take photo opens the system camera. Confirm the shot to see the new background on Remote. Choose photo opens your existing images. Cancel keeps your previous background. Reset photo restores the default. FanPilot keeps a resized camera copy in private app storage and removes it when replaced or reset. The camera app may keep its own copy.
* A group uses six speed steps. A three-speed fan maps steps 1–2, 3–4 and 5–6 to low, medium and high. Each receiver gets its own broadcast. Keep the app open and nearby until the queue finishes. Large groups take longer. Group settings show your last selection for that group. Individual actions or external remotes can change the actual state.

## FanPilot controls

Use the bottom tabs to switch between **Remote**, **House**, **Scenes** and **Settings**. Tap a room in House to open its remote. The light switch uses the last estimate. When the estimate is mixed or unknown, the first tap requests On. Tap **Light** to correct the estimate or send light off directly. The round power icon turns off the selected fan and light together. The power icon at the top of House asks for confirmation before turning off the whole home. Scroll to the end of Settings to remove the selected fixture.

### Remote controls

* Tap a speed or drag the glass selector. Release to snap to the nearest step and request that speed. Sliding through other values sends no commands. Off stops the fan alone. Selecting a manual speed ends gradual slowdown. An empty track means no single speed is known.
* The brightness dial, warmth thumb and fan selector lift and settle when you adjust them. Incoming changes from a linked phone or a recognized remote animate on the visible fixture with background sync enabled. The animation never sends a command back. A gesture in progress takes priority.
* Peach icon strokes indicate the active light preset. Outlines indicate estimated fan modes, direction and active timers. A filled Fan modes or Off timer tab shows which panel is open. An outline can remain visible when that panel is closed.

* **Night light** sends the remote’s native night command. Customized Night presets from earlier versions appear under **Scenes** as **Saved Night**. Hold the minus and plus controls beside the dial or warmth slider for repeated adjustments. **Cycle temp** sends the remote’s warm, cool or neutral command.
* Stop the fan and wait for the blades to stop before changing direction in **Fan modes**. A direction toggle may start the fan. **Breeze** selects natural wind. **Fan modes** also offers sleep mode, gradual slowdown to speed 1 and normal mode. The experimental beep toggle is in Settings. Choose speed 2 or higher before gradual slowdown.
* **Off timer** offers fixture presets from 15 minutes through four hours, including two hours. Cancellation requests a zero-minute timer. Verify the result on the fixture. **Custom**, six and eight hours are phone timers that send All off to the chosen targets. The countdown is an estimate. The power icon controls both light and fan.
* With sync active choose **Settings → Learn a button** on an individual fixture. Press a supported button on the linked remote and name it. Find it under **Saved buttons** on the remote. Setup and unpair commands are excluded. Use Auto detect for wall-switch pairing.
* Choose **Settings → Use for home screen widget**, then add FanPilot from Android’s widget picker. All widget instances share one room or group. Tap its title to open House. Add the FanPilot tile using Android’s Quick Settings editor to open House.

### Background sync and routines

Choose **House → Enable sync**, allow Nearby devices and notifications, and keep Bluetooth on. A connected-device foreground service listens for matching Bluetooth remote commands even after leaving the app. Stop from the notification or the sync button. Starting with 2.9, enable sync once after upgrading from an older build. FanPilot saves the choice and tries to resume after a phone restart, an app update or reopening the app. Stop in the app or notification to keep it off. Removing the last fixture also turns it off.

Android can block a background start or suspend an app. After a force stop, reopen FanPilot. If **Sync paused** appears, check Nearby devices, notifications and battery restrictions, then choose **Resume sync**. **Reconnecting** means the service is running and waiting for Bluetooth. A previously copied fixture may need **Learn with this fixture** once.

With 2.3, learning another remote keeps earlier links. Settings → Clear extra remotes removes the additional links for that fixture. The listener retries after Bluetooth restarts and drops delayed and repeated packets. House shows the last change source and time. Tap the Light label on Remote to correct light power or a single fan speed without transmitting a command. Changing a fan estimate stops its local slowdown ramp. When an on-fixture timer elapses, older light and speed estimates become unknown. A newer command or correction wins.

Estimates persist locally. They reflect phone broadcasts and observed remote presses. This protocol has no live state query or delivery confirmation. A toggle needs a known starting state. Missed presses, other apps, timers and wall switches can leave estimates stale. Hardware support varies.

#### Link two phones on home Wi-Fi

1. Set up the same fixture on both phones and select it individually. The saved names and Bluetooth profiles can differ. Enable background sync on both phones.
2. Under Settings → Phone sync, choose Create link code on one phone. Enter the 22-character code on the second and tap Use code. Use a different code for each fixture. Keep it private. Anyone with the code on the network can read and change those estimates.
3. Look for Linked phone nearby on both phones. Allow about 30 seconds. Tap Light and correct its estimate on one phone, then check House on the other. Pre-2.3 values have no timestamps and need a fresh command or correction to sync.
4. Unlink this phone stops participation for that fixture. To replace a shared secret, unlink all remaining phones and create a new code.

The app exchanges AES-GCM authenticated estimates over local IPv4 Wi-Fi broadcasts (UDP 43982) on changes and approximately every 15 seconds. It shares light power, brightness, warmth, fan speed or mode and direction, each with its own timestamp. Use automatic clock settings. The newest field wins when both phones reconnect. Changes from another phone clear the selected scene and a changed fan speed or mode cancels local slowdown. Receiving estimates does not transmit Bluetooth commands. Room names, controller IDs, photos, schedules, and timers are not sent. Set schedules on one phone to avoid duplicate commands. There is no cloud relay. Guest networks, client isolation, VPNs, background restrictions and Wi-Fi power saving may interrupt delivery. Network state access is used to select Wi-Fi.

### Basic and advanced routines

Open **Scenes → Daily routines**. Pick **Basic** for one room or a saved group. Pick **Advanced** to combine different actions at the same time. The first card uses your selected room or group. Tap **Change** to pick another target.

Under **Light fade**, choose **Instant**, **2 s**, **10 s** or **30 s**. Existing routines use Instant. A fade applies to light actions across the routine. **On** fades toward the remembered brightness, **Off** dims before switching off, and **Night** finishes with the built-in night command. **Keep** leaves the light alone. Fan changes use their usual commands. A newer light command can interrupt a fade.

For a nightly bedtime routine, choose **Advanced**, enter **Bedtime**, set **8 PM**, select **Every day** and choose **10 s**.

| Target | Light | Fan |
| --- | --- | --- |
| Kids bedroom | Night | 3 |
| Master bedroom | Keep | 5 |

Use **+ Add room or group** for the second row, then **Save routine**. **Keep** sends no new command for that setting. **Run now** lets you try the saved routine without changing its schedule. You can pause, resume, edit or delete a routine from Scenes. Older single-action schedules still run and appear under **Earlier schedules** on the original fixture.

<img src="docs/screenshots/routine.png" width="75%" alt="Advanced Bedtime routine with a 10-second light fade and independent settings for two bedrooms">

* Choose a clock time, sunrise or sunset and select the days of the week. Solar schedules share manually entered coordinates on this phone.
* Membership is checked when the routine runs. Within one routine, **All devices** applies first, followed by saved groups in list order, then individual rooms. A more specific assignment overrides only the settings it changes. On three-speed fans, group levels 1–2, 3–4 and 5–6 select low, medium and high.
* Enable background sync on the scheduling phone and keep it in Bluetooth range. Commands are sent in sequence. The scheduler checks roughly every 15 seconds and can start up to ten minutes late. Android can delay or skip a run while asleep. Use one phone for scheduling and avoid relying on routines for time-critical shutoff.

## Learn from a handheld remote

Tests run in descending protocol version order (V3, V2, V1) among candidates available for your remote. Earlier successes take priority within the same version. Phone, Handset and Service data describe how the phone sends each command. A higher version cannot guarantee feature support. Try **Night light** and **Warm** as well as brightness before choosing a format.

If you have a working fixture, select it and choose **Settings → Learn with this fixture**. Tap **Listen** and use that fixture’s own remote as described below. This test uses the saved formats as hints, with the controller ID and channel from the remote. A confirmed test remembers the format locally for future scans and leaves the working profile untouched. Tap **Add another** to learn a different light. No log, power cycle or new pairing is needed for this test.

Build 7 preserves the high controller byte in long legacy frames and supports a service-data variant of the modern handset format. The phone cannot detect whether a fixture responded. If no test works, cancel and keep your working profile.

1. Tap **Learn from remote** on the first screen or open **Settings → Learn from remote**. Allow Nearby devices.
2. Leave your fixture powered on. Hold its working Bluetooth remote near your phone and press brightness up, release, then press brightness down within 30 seconds. Two different light buttons can also work. Repeated copies of one button are ignored.
3. Set the light to half brightness using the remote. Tap **Set low** for a fixed level or use **Down** and **Up**. For **On**, switch the light off first. The phone reports whether Android started the broadcast. Only tap **It worked** if you see the fixture respond, then name it and save. If nothing happens, tap **Next format** and test again.
4. Repeat for each independent remote or channel. Fixtures sharing a remote address may respond together.

This uses the existing Bluetooth controller identity. FanPilot listens during setup or when remote listening is enabled, stores the profile locally and never sends a pairing command through a learned remote profile. Only use your own remotes. Some remotes toggle power, and some fixtures may accept only a subset of commands. Infrared, non-Bluetooth radio, and unsupported Bluetooth protocols require another setup method. Support was tested with reference packets, and physical compatibility depends on your hardware.

## Auto detect

Choose **Auto detect** to listen for compatible commands from another phone running FanLamp Pro. Tap Finish and select only your own signals. Idle fixtures do not advertise their settings. With one phone, choose **Wall switch** in Auto detect to try automatic pairing using all three formats. Pairing may replace an existing controller. Power-cycle only the selected fixture and tap Pair within five seconds. Existing profiles remain usable after updating. File and bug report imports have been removed.

## Updates without a GitHub account

Starting with FanPilot 2.7 (build 19), Settings → Updates offers automatic checks and a manual check. When you open or return to FanPilot, the app reads a public build number from GitHub, with a one-hour interval after a successful check. The manual check skips that wait. A newer build adds a dot to the Settings gear and an **Update available** button at the top of Settings. Tap the button to review the download. Choosing **Later** keeps the badge visible across restarts. Installing the current build clears it. When you select Update, FanPilot downloads the numbered APK and verifies its package name, version and signing certificate before opening the Android installer. Android still requires installation approval.

If an older build asks for a token, install build 19 or later over the old version once. The app removes its saved update credentials on startup. This does not revoke the token on GitHub. Revoke the old token in [GitHub settings](https://github.com/settings/personal-access-tokens) if nothing else uses it.

## Development

Use Java 17, Gradle 8.11.1 and Android SDK 35. Run `gradle :app:assembleDebug` for a test APK. To run the protocol tests from the project root:

```sh
mkdir -p build/test
javac -d build/test app/src/main/java/com/fanpilot/control/{Protocol,Remote}.java tests/Check.java
java -cp build/test com.fanpilot.control.Check
```

For releases restore key.p12 and password to ~/.fanpilot with owner-only permissions. Never commit either. Increase versionCode and versionName, commit to the main branch, then run ./publish.sh with GitHub push access. The script verifies the original certificate and publishes the numbered APK and downloads/latest.txt together. Only the signing key owner can publish compatible official updates.

The updater is adapted from DeskPilot under GPLv3. Protocol implementation and reference vectors are based on [ha-ble-adv](https://github.com/NicoIIT/ha-ble-adv) under the MIT license in NOTICE.
