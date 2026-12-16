# FanPilot Lab plugins

Install FanPilot Lab on Android 12 or later. Its package and settings are separate from the stable app. Stable updates are disabled in Lab. Keep Play Protect enabled and stop if Android blocks an installation.

## Community Wi-Fi

Rest Remote 0.25 adds a native local remote for the [community firmware](https://github.com/redi2001/hatch-rest-esphome/tree/home). This APK only updates the phone plugin. The stock Rest continues to use **Bluetooth**. FanPilot Lab itself needs no update.

1. **Check compatibility first.** Use the [community install guide](https://github.com/redi2001/hatch-rest-esphome/blob/home/docs/install.md) on a Bluetooth-equipped computer on the same Wi-Fi. Its Find step identifies the model without flashing. HBREST2 firmware 7.1.651 meets the documented minimum of 7.1.503. The guide lists 7.1.650 as tested on this model. Replacing firmware stops Hatch Sleep integration and [returning to the original app is not guaranteed](https://github.com/redi2001/hatch-rest-esphome/blob/home/docs/faq.md). Skip installation if the Rest already runs the community release.
2. **Connect.** Finish local setup in the device’s own page. Open **FanPilot Lab → Settings → Plugins → Rest Remote → Community Wi-Fi**. Enter its private IPv4 address or .local name and the local device password if enabled. If the name fails, use the IP address shown by the installer. The plugin remembers the last successful address and selected mode. Switching modes disconnects the other transport and stops Bluetooth return mode.
3. **Verify.** Set volume low. Change brightness from the physical controls and check the plugin updates. Choose a color, select a sound from an installed folder and try pause and resume. The plugin reads state about every two seconds while open and after commands. Wi-Fi reads pause in the background and during edits.
4. **Save favorites.** Set light and sound, then use **Save current mix**. Choose **Edit** on an existing single-step favorite to adjust its settings without starting playback. To replace its audio, play a local track first and select **Use playing sound**. A changed device revision prevents stale edits. Reconnect and review before retrying. Use **Device page** for multi-step routines, schedules and importing supported Hatch favorites.
5. **Network and privacy.** Android requires INTERNET and ACCESS_NETWORK_STATE for local HTTP. Use trusted Wi-Fi and a unique device password. HTTP is unencrypted. The plugin resolves a private IPv4 address on Wi-Fi and disables HTTP redirects. The password is held in activity memory only. The device page opens in your browser. No cloud account or Home Assistant connection is required.

The integration targets the [2026.12.71 device API](https://github.com/redi2001/hatch-rest-esphome/tree/2026.12.71/esphome/components/hatch_web). It reads `/api/state`, `/api/items` and `/api/library` and posts control requests to `/api/do`. Simulated responses have been tested. Physical hardware verification is pending.

## Connect a stock Hatch Rest

1. Install the separate Rest Remote APK. It has no launcher icon. Open FanPilot Lab and choose **Settings → Plugins → Rest Remote**. The plugin is also available during initial room setup.
2. Close Hatch Sleep, enable Bluetooth, tap **Find nearby Rest** and grant Nearby devices to Rest Remote. Select your device. Connecting alone sends no light or sound change.
3. On HBREST2, check **On this Rest** for routine IDs after connecting. No touch ring interaction is needed for this check. Start at low volume before choosing a sound. See the [feature checklist and sound test](rest-features.md).
4. Use **Manage in Android** to remove the plugin. Rest Remote owns both connections and requires no Hatch account.

### Share a Bluetooth log

Open Rest Remote and tap **View log** at the top. Recording starts automatically. For a short trace, tap **Clear log**, try the control once, wait at least three seconds, then tap **Copy log** and paste it into your support conversation. If the light goes out later, wait until that happens before copying. For a reconnect issue, leave recording on while away and copy after returning. The buttons are available while disconnected.

The log keeps the latest 100 events on this phone across sessions. Use **Record diagnostics** to stop recording and **Clear log** to erase the saved events. Copying also includes the current connection state and session counters. Nothing is uploaded automatically. Review the log before sharing. It includes relative timing, sound choices, color, volume and playback settings. It omits Bluetooth addresses, room and preset names, routine identifiers, URLs and raw packet data.

Follow the command number from **Action** to **TX queued** for the outgoing settings and packet count. Android write status 0 means the Bluetooth write completed. **RX JSON** and **RX text** summarize recognized reply fields. A result received while waiting is associated with the pending request by timing. An acknowledgment alone cannot verify the audible or visible effect. Unsolicited state reports can arrive separately. **No reply in 2s** means the acknowledgment window expired. The plugin can only record physical ring changes the Rest reports.

### Can Rest Remote control an HBREST2 directly over home Wi-Fi?

No account-free local Wi-Fi control path was identified in Hatch Sleep 6.49.1 (Android build 10141). For stock firmware Rest Remote uses Bluetooth for commands. The Rest itself may still use Wi-Fi for audio downloads. In addition to Bluetooth scan and connect permissions, the plugin declares a connected-device foreground service and notification permission. The network permissions are for community firmware control.

Rea and DEX inspection found the following paths.

| Operation | Evidence |
| --- | --- |
| Send device state | `IoTDeviceManagerImpl.writeShadowSuspend` queues the device state for the outbound shadow observer. The app constructs AWS IoT shadow update topics and handles accepted and delta messages. |
| Connect and publish | `RHBAWSIoTClient` connects the AWS IoT MQTT manager using a Cognito credentials provider. Its `publishStringTo` path sends through that manager. |
| Discover local controls | No Android NSD, mDNS, SSDP or typical local service identifiers were found for Rest control in the five DEX files. UDP use included SIP audio monitoring and ExoPlayer media. Neither establishes a light or routine control interface. |
| Work offline | [Hatch's Rest 2nd Gen offline guide](https://help.hatch.co/hc/en-us/articles/26824119041303) describes switching to Bluetooth when the Rest loses Wi-Fi. It lists routine editing and creation as unavailable offline. |

This was a static review of the Android app. No physical Rest or home network was available for verification. The review cannot rule out an undocumented interface on a specific firmware version. Adding a Wi-Fi transport requires evidence of a local command protocol and a way to verify the selected device. If a future transport loses its connection after a write, avoid automatically replaying the command over Bluetooth when delivery is uncertain.

### Inspect device software

After connecting to a Rest 2nd Gen, open **Bluetooth feedback → Device software**. The plugin checks the standard Bluetooth Device Information service (180A) for firmware (2A26), hardware (2A27) and software (2A28) revision strings. Missing fields and failed reads are labeled separately. Only availability is included in **Copy log**. Revision strings identify builds when provided. This service does not deliver executable code, source code or the current light settings.

### What the nightlight test established

On a Rest 2nd Gen with hardware 7.0.0 and firmware 7.1.651, all four amber and three off requests in a v0.23 test returned `OK`. No shadow deltas or playback reports followed and the user saw no change. The test controls were removed in v0.24. The connection report now separates OK and non-OK results and updates as replies arrive.

Rea and DEX inspection of Hatch Sleep 6.49.1 traced `CustomizeNightlightColorViewModel$saveNightlight$1` through `UpdateNightlightColor` to the shared nightlight color sender. The hardware type table maps major version 7 to RIOT. The color customization check for RIOT requires firmware 7.1.594 or newer. The observed 7.1.651 passes that check. The inspected sender sets `nightlightIntensity` and `nightlightColor`. It does not send the experimental `nightlightOn` switch. This path is for customization and does not establish direct Bluetooth power control. The test cannot determine whether an underlying preference changed.

The app's Bluetooth connection and reconnection listeners both reference `SHADOW_GOT_DELTA`. The observed event has no RGB, intensity or command identifier. It cannot establish whether a particular write took effect, whether the cloud overrode it, or why the light went out.

### Check for saved routines (Rest Remote 0.25)

Connect and leave the touch ring alone. The plugin listens for lists in Bluetooth reports and attempts one read if the Rest advertises read support on its JSON channel. **Read preset list** repeats that check when available. No command starts or changes playback during discovery.

**On this Rest** shows the number of unique IDs received in the lists. Ring entries follow the order of `button0`, saved entries are additional IDs in `srIds`, and observed entries come from active playback. The list alone does not supply names, step definitions, schedules or a completeness guarantee. If the Rest sends no list, the plugin says so and keeps listening. It clears unpinned IDs on disconnect.

Use **Pin** beside a reported routine to keep its numeric ID on this phone. **Unpin** forgets the shortcut. Entries marked **Pinned earlier** have not been reported during this connection. They may be stale and never count toward the current list. Shortcuts are keyed by a hash of the Rest’s Bluetooth address. A changed address can hide earlier pins. Starting a routine always asks for confirmation. Pinning does not change the Rest.

Direct reads can also update playback details even when no list is present. The plugin reassembles compact JSON text split across UART notifications, discarding partial messages on disconnect or after a three-second gap. Only reported state contributes to routine discovery. A text message cannot acknowledge a pending write.

Rea confirmed two lists of long integers in the shared state model of Hatch Sleep 6.49.1. Its getThingShadow method uses an online API. Rea also traced the BLE JSON command builder to the TXCommand enumeration. Its seven entries cover Wi-Fi, registration and reboot. None requests a preset list. Other firmware paths remain possible. Reading the JSON characteristic and checking `state.reported` for these lists is experimental. A missing list does not mean there are no presets.

### Check which data the Rest sends

After connecting, leave the ring alone. If available, tap **Read preset list** once. Scroll down to **Bluetooth feedback → Connection report** and tap **Copy counts** before disconnecting. The report contains counts only. Refresh redraws counts without sending commands. Reconnecting clears the counters.

* **Other objects** counts decoded messages without a `state.reported` object or a `result` field. Open **View log → Other messages → Show messages** to inspect new messages. Tap **Refresh** for the latest snapshot. The preview keeps up to 30 messages in memory while recording, newest first, and truncates each at 8,192 characters. The preview can span reconnects. Turning recording off or clearing the log discards it. The original JSON may include personal data. Use **Copy log** to share summaries. Earlier counts cannot recover message contents.
* **Shadow deltas** are included in Other objects. The Rest sent `iotStatus.status=SHADOW_GOT_DELTA` after six acknowledged light commands in a 0.20 test where the light did not change. These messages contain no brightness or RGB values. They cannot establish which settings changed or whether a routine or cloud update intervened.
* **Result replies** can include simple acknowledgments. These do not identify any favorite.
* **ID lists** count messages with recognized ID lists. **Listed IDs** counts unique routine IDs in the current lists, including stored definitions.
* **Routine lists** count recognized lists of stored definitions. **Readable steps** counts supported static mixes in the most recent list. **Edit a phone copy** opens a local draft and never sends a write.
* **Complete live steps** counts complete playback reports, including repeats. These can enable the playback editor even without a list of definitions.

The experimental decoder also recognizes `controls.button_0` and an array named `routines` under `state.reported`. The [community firmware notes](https://github.com/redi2001/hatch-rest-esphome) describe a stored step with `color.series`, 16-bit RGB and intensity and volume up to 32767. The Bluetooth envelope and scale have not been verified on an HBREST2. Review volume before playing a copy. Multiple colors, a separate white channel, muted tracks and unknown sound IDs are unsupported. Copies include the static light and sound settings only. No remote URLs are imported.

### Read and edit an active step

Under **On this Rest**, check for **Edit current playback**. It appears only when a single device report identifies the active routine, step, RGB, intensity, a recognized track and volume. A paused, muted or separate white-channel mix cannot be reproduced by this editor. IDs alone are insufficient. The plugin keeps the latest complete reading per routine for up to 32 routines during this connection.

* **Apply to playback** requests changes to the current light or sound settings over Bluetooth. It leaves out the routine ID, step, schedule and timers. Check the device after applying. A later step or restart may restore the original mix.
* **Edit a phone copy** opens a local draft of the light and sound settings in an available slot. Save it to reuse the mix. This does not copy the schedule or timers.
* **View last settings** shows a previous reading. A change to the reported playback, disconnect or two minutes without a fresh complete reading blocks applying the old settings.

#### Why permanent touch-ring editing is unavailable

Rea and DEX inspection of Hatch Sleep 6.49.1 traced GetTouchRingRoutines to ScheduledRoutinesRepositoryImpl. Its refresh path uses RoutineService.fetchScheduledRoutinesByType and fetchScheduledRoutine. Create, update and reorder use the online routine service, with a separate data-version confirmation path. The Bluetooth command set examined did not expose equivalent storage operations. The plugin never sends speculative writes to button0 or srIds. An acknowledgment of a playback request does not establish that a favorite was saved.

### Adjust an existing routine

Connect first, then use the touch ring on the Rest to start or change a routine at a comfortable volume. **Adjust current routine** turns on automatically when the device explicitly reports routine playback. You can also enable it by hand when the device is silent. In this mode, brightness changes send intensity alone. Volume changes send volume alone. While adjusting, color selection omits brightness and sound selection omits volume. Neither selection includes a new routine ID or step. **My presets**, **Light only** and **All off** are separate playback commands and can interrupt a routine.

With **Adjust current routine** off, the slider sends only intensity for a light estimated to be on. Starting from off or selecting a color sends RGB and intensity together. These commands omit light timers and sound settings. They use local estimates when the device supplies no playback report. Hatch Sleep’s shared brightness method F sends intensity alone. Its Bluetooth behavior on HBREST2 remains unverified.

### Light-only mode on Rest 2nd Gen

Tap **Start light without sound** under the wheel once. This interrupts existing playback and requests silence. In this mode every new color or brightness selection sends a complete manual playback request with the selected RGB, intensity and silence. **Reapply** sends the same selection again. **Exit mode** returns to normal controls and leaves playback alone.

Edits during the 2.2 seconds after an acknowledgment are combined into one pending selection. The interval comes from observed shadow event timing and is experimental. The controls show **Queued** while waiting. There is no automatic retry or continuous transmission. Zero brightness requests all off. Exiting the mode, backgrounding the plugin, disconnecting or starting another playback command cancels pending changes. When returning to the plugin, start this mode again if needed.

Choosing an ID asks to start at step 1 and may play at the routine's own volume. No routine starts on connection.

Under **Bluetooth feedback**, tap **Refresh counts** after changing a routine. JSON replies include acknowledgments. Text counts incoming UART notifications. Playback reports count messages with recognized playback fields under `state.reported.current`. Counts reset on reconnect. Light and audio are still estimates when the device supplies no readings. No raw messages are logged. The stock Bluetooth controls use no Hatch account, UART writes or setup commands.

### Presets for Rest 2nd Gen

Rest Remote supports up to 12 local presets and preserves earlier mixes. **Warm rain** requests amber light at 19% and rain at 10% volume. **Night light** requests amber at 7% and silence. Edit either or choose **Create from current settings**. Review the sliders before saving because they may reflect estimates. An unrecognized track starts as Silence in the editor. Save stores the name, color, brightness, sound and volume on this phone. Tap a preset to send it to the connected Rest. Applying a mix may interrupt an active routine. The preset name stays on the phone. Local presets do not change the Hatch touch ring or import its favorites.

Drag the RGB wheel toward the center for white or toward the rim for saturated color. Release to apply the selection once. In the editor this changes only your draft. Use the brightness slider for intensity.

The light and sound each have an optional 15, 30, 60 or 120 minute timer. For example, set Light timer to 15m and Sound timer to None for a short night light with continuous rain. Saving sends nothing. Playing sends the durations in seconds for enabled channels. The Rest handles timing if supported. The phone does not schedule a fallback stop or assume a timer has elapsed.

For sound only, set brightness to zero. For light only, select Silence. With both off the plugin sends All off. **Track links** includes a WAV URL in each sound request by default. The Rest may fetch audio over Wi-Fi. **Device only** omits the URL and requires a locally available track. The choice applies to direct playback and saved mixes. The expanded sound choices use IDs from the community Rest catalog and have not been verified on every firmware.

#### What the comparison established

Rea 7.1.0 with JADX 0.8.0 was used for static inspection of Hatch Sleep 6.49.1 (10141). This did not capture Bluetooth traffic from an actual device.

| Action | Hatch Sleep shared device implementation | Rest Remote |
| --- | --- | --- |
| Stop | Clears light channels and supplies explicit sound and color states with zero durations | All off requests stopped playback with black, silence and cleared timers. |
| Pause and resume | Uses separate requests and tracks local playback position and pause state | Displays a reported pause flag if received. Sending pause or seek over Bluetooth remains unverified. |
| Timers | Sound and color models each carry `until` and `duration` | Presets can request independent durations. Support over Bluetooth is experimental. |
| Start a routine | Selects routine playback with a routine ID and step | Playback is limited to reported IDs and IDs previously pinned for this Bluetooth address. |
| Manual playback | Can supply color and sound together with remote mode, zero routine ID and zero step | Preset playback sends these fields together over the existing experimental Bluetooth transport. |
| Adjust light or sound | Includes dedicated adjustments as well as playback requests | Separate controls remain available. A preset sends both settings in one request. |

The Bluetooth connection manager reads firmware and hardware revisions and subscribes to text (UART) and framed JSON replies. The plugin attempts both, with JSON-only fallback. The examined UART handling decodes text. No specific UART playback command was verified.

The comparison used the shared IoT device manager (methods B, F, L and C0 in class com.hatchbaby.lib.connectivity.iot.device.h), color dispatch and Bluetooth JSON writing. The shared implementation does not establish that an HBREST2 uses identical Bluetooth payloads. Acknowledgment is insufficient to confirm persistence. The three-second shutoff remains unexplained.

### Bluetooth recovery

**Reconnect on return** is optional for Rest 2nd Gen. Connect once, then turn it on near the top of the remote. Allow notifications to see the shortcut and Disconnect action. You can leave the plugin or lock your phone. A foreground service keeps the Bluetooth session active, which can use extra battery. It does not use GPS, geofencing or Wi-Fi.

If you leave Bluetooth range, the plugin releases the broken connection, discards pending commands and asks Android to wait for that same Bluetooth device using BLE autoConnect. The wait has no 15-minute cutoff. Once the Rest is reachable again, the plugin checks its services, model and notifications before enabling controls. If Android reports another connection failure, the plugin backs off for a minute. It never sends a light or sound command to keep a connection alive.

**Disconnect** in the app or notification stops the service and cancels the wait. Turning off **Reconnect on return** while connected switches back to normal behavior. The service does not restart after a reboot or process kill. Reconnection depends on Android and the Rest accepting Bluetooth connections. A changed Bluetooth address or a closed pairing window may still require manual discovery.

With the option off, Rest Remote keeps an established Rest 2nd Gen connection for up to 15 minutes when you switch apps or lock your phone. The original Rest and unfinished connection attempts keep the one-minute limit. Android or the Rest can still end the link sooner. After release the plugin retries the selected Rest when you return to the same session. Back and Disconnect end the session.

### Saved devices

Rest Remote saves each verified Rest 2nd Gen or original Rest on this phone. An existing single shortcut is retained on upgrade. Tap a saved device for a direct connection without scanning. **Add another Rest** starts a scan. One device can be connected at a time.

Switch on **Connect when plugin opens** under the saved device or near the top of its connected remote. The change saves immediately. Use **Edit** to rename a device. Only one device can have this setting. It applies on a fresh launch with Nearby devices permission. It skips an existing background session. **Reconnect on return** is separate and handles going out of range during a session.

**Disconnect & manage devices** returns to the list. **Edit → Forget → Tap to forget** removes the saved Bluetooth address, name and automatic selection for that device. It leaves phone presets and pinned routine IDs alone. If a Bluetooth address changes, scan again and remove the old entry. A saved address cannot make an unavailable device accept connections.

[Hatch’s discovery guide](https://help.hatch.co/hc/en-us/articles/43404560784151) says holding the two-arrow button underneath Rest 2nd Gen for two seconds makes it accessible over Bluetooth. The clock briefly reads ON. [Hatch’s offline guide](https://help.hatch.co/hc/en-us/articles/26824119041303) describes automatic Bluetooth fallback when Wi-Fi drops. Rest Remote uses Bluetooth even when Wi-Fi works. The connection code inspected with Rea did not establish a way to reopen a closed Bluetooth window from the phone.

With the option off and the app visible, the plugin retries a dropped connection or timeout up to three times after 1.5, 3 and 6 seconds. A stable 30-second connection resets that limit. **Cancel reconnect** stops retries. Pending commands are discarded. Check the physical device before repeating a change. If drops continue, note the displayed Bluetooth status and whether the light changed at the same time.

### If the light goes out early

On a connected Rest 2nd Gen, version 0.5 adds **Light only**. It requests manual playback with a warm light at 19% and silence in one command. This stops sound and can interrupt a running routine. It omits the light timer. The observation ends after 125 seconds without sending an off command. **Light went out** records your observation and clears the estimated brightness even if the acknowledgment arrives later.


In version 0.7 **Test light for 2 minutes** is visible before connection and moves below the controls when connected. The original protocol uses a two-minute observation window with a warm color command and no automatic shutoff. On HBREST2 the test sends a single warm light request at 19% brightness with an explicit 120-second duration. It leaves the sound fields alone. Keep Rest Remote open and tap **Light went out** when it goes dark. The app keeps the screen awake during observation for up to 125 seconds. Changing another setting ends the observation.

The report shows elapsed time, acknowledgments and any light values seen in Bluetooth replies. Replies can include unrelated notifications or echoes. They do not prove the lamp changed. The test does not automatically turn the light off, so use **All off** afterward if needed. This also stops audio.

**Hardware status** — HBREST2 support is experimental. The plugin sends Bluetooth writes directly. Its command format is inferred and has not been verified on a physical HBREST2. Firmware may require prior setup or authorization. Sliders start at defaults. Acknowledgment does not prove a setting changed. A timeout keeps the previous estimate. Original Rest uses a separate protocol with status reads.

If discovery fails, move closer and disconnect other Bluetooth clients. Try the two-arrow button as described above. Avoid a factory reset. [Hatch describes offline use and initial setup here](https://help.hatch.co/hc/en-us/articles/26824119041303).

## Create a room remote

Under **Settings → Plugins**, choose **Create** or **Import JSON** and review the buttons before installing. Try [Bedtime](../examples/bedtime.json). A file can combine night, relax, focus, fanOff and allOff actions for FanPilot fixtures and groups. It cannot run code or add a radio protocol.

## Add a device integration

Build an independent Android application with its own package name. Use [Rest Remote](../hatch/src/main/AndroidManifest.xml) as an example. Declare the following inside its application element.

```xml
<activity android:name=".RemoteActivity" android:exported="true" android:label="My remote">
  <intent-filter>
    <action android:name="com.fanpilot.plugin.OPEN"/>
    <category android:name="android.intent.category.DEFAULT"/>
  </intent-filter>
  <meta-data android:name="com.fanpilot.plugin.VERSION" android:value="1"/>
  <meta-data android:name="com.fanpilot.plugin.DESCRIPTION" android:value="Local room controls"/>
</activity>
```

Lab lists exported version 1 activities and launches the selected component explicitly. No credentials, fixture data or permissions are passed. Any app can declare this interface, so check the package and install only trusted APKs. Any caller can open an exported activity. Require user interaction before sending commands. Version 1 supports opening a remote. It has no background routines API.

Build with JDK 17, Android SDK 35 and Gradle 8.11.1 from the repository root.

```sh
gradle :app:assembleDebug :hatch:assembleDebug :app:testDebugUnitTest :hatch:testDebugUnitTest
```

Protocol references include [pyhatchbabyrest](https://pypi.org/project/pyhatchbabyrest/), [homebridge-hatch-baby-rest](https://github.com/dgreif/homebridge-hatch-baby-rest), [Hatch state fields](https://github.com/dahlb/hatch_rest_api) and [Bluetooth framing](https://github.com/redi2001/hatch-rest-esphome/blob/home/flasher/stock_protocol.py). State fields used over Wi-Fi may differ from accepted Bluetooth commands.
