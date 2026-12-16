# FanPilot Lab plugins

Install FanPilot Lab on Android 12 or later. Its package and settings are separate from the stable app. Stable updates are disabled in Lab. Keep Play Protect enabled and stop if Android blocks an installation.

## Connect a Hatch Rest

1. Install the separate Rest Remote APK. It has no launcher icon. Open FanPilot Lab and choose **Settings → Plugins → Rest Remote**. The plugin is also available during initial room setup.
2. Close Hatch Sleep, enable Bluetooth, tap **Find nearby Rest** and grant Nearby devices to Rest Remote. Select your device. Connecting alone sends no light or sound change.
3. On HBREST2, try **Soft light** first. Check that it stays lit for at least two minutes. Rest Remote 0.2 requests indefinite light duration independently of sound. It sends no periodic commands. Start at low volume before choosing a sound. Sound selection uses tracks stored on the device.
4. Use **Manage in Android** to remove the plugin. It owns its Bluetooth connection and requests no internet permission or Hatch login.

### Bluetooth recovery

Rest Remote 0.6 keeps a connection for up to a minute when you switch apps or lock your phone. After that it releases the connection and tries the selected Rest when the same session resumes. Android can end the process, in which case select the device again. Disconnecting or leaving with Back ends the session.

While visible, the plugin retries a dropped connection or timeout up to three times after 1.5, 3 and 6 seconds. A stable 30-second connection resets that limit. **Cancel reconnect** stops retries. Pending commands are discarded. Check the physical device before repeating a change. If drops continue, note the displayed Bluetooth status and whether the light changed at the same time.

### If the light goes out early

On a connected Rest 2nd Gen, version 0.5 adds **Light only**. It requests manual playback with a warm light at 19% and silence in one command. This stops sound and can interrupt a running routine. It omits the light timer. The observation ends after 125 seconds without sending an off command. **Light went out** records your observation and clears the estimated brightness even if the acknowledgment arrives later.


In Rest Remote 0.4 and later the **Test light for 2 minutes** button is visible at the top and enabled after connection. The original protocol uses a two-minute observation window with a warm color command and no automatic shutoff. On HBREST2 the test sends a single warm light request at 19% brightness with an explicit 120-second duration. It leaves the sound fields alone. Keep Rest Remote open and tap **Light went out** when it goes dark. The app keeps the screen awake during observation for up to 125 seconds. Changing another setting ends the observation.

The report shows elapsed time, acknowledgments and any light values seen in Bluetooth replies. Replies can include unrelated notifications or echoes. They do not prove the lamp changed. The test does not automatically turn the light off, so use **All off** afterward if needed. This also stops audio.

**Hardware status** — HBREST2 support is experimental. The plugin sends Bluetooth writes directly. Its command format is inferred and has not been verified on a physical HBREST2. Firmware may require prior setup or authorization. Sliders start at defaults. Acknowledgment does not prove a setting changed. A timeout keeps the previous estimate. Original Rest uses a separate protocol with status reads.

If discovery fails, move closer and disconnect other Bluetooth clients. An already provisioned Rest may need to be offline for Bluetooth mode. If convenient, temporarily pause Wi-Fi for just that Rest at the router, retry, then restore access. Avoid a factory reset. [Hatch describes offline use and initial setup here](https://help.hatch.co/hc/en-us/articles/26824119041303).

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
