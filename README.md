# FanPilot

Install the highest numbered FanPilot APK from [the private phone release](https://github.com/shalakolee/DeskPilot/releases/tag/fanpilot-current) on Android 12 or newer. Keep FanLamp Pro installed until each fixture works. Allow Nearby devices and enable Bluetooth. Retry your first action after granting permission.

## Bring over fixtures

* **Two phones** — Open FanPilot on the new phone, choose Learn from another phone, and press Light on in FanLamp Pro on the original phone. Select the detected profile, test it and use Edit fixture to rename it. Repeat for each lamp. A phone generally cannot hear its own Bluetooth advertisements.
* **One phone** — Choose Import from this phone. Enable full Bluetooth HCI snoop logging in Android Developer options, restart Bluetooth and operate each fixture once in FanLamp Pro. Take a full bug report and save it locally. Turn logging off and restart Bluetooth. Choose the ZIP or its btsnoop_hci.log file in FanPilot. Keep these sensitive files private and delete them afterward. Some Android builds omit the log. The importer checks for compatible packets and may find multiple versions of one controller or nearby controllers. Only select your own. Names must be entered manually.
* **Direct pairing** — Try v3 first, then v2 or v1 if necessary. Pair only one fixture at a time, immediately after switching wall power on. Pairing may replace an existing remote. Retry via Edit fixture. Removing a profile only clears the local entry.

The main light has brightness, warmth and three presets. Set three or six fan speeds in Edit fixture. Broadcasts have no acknowledgement. Stay in range and keep the app open until commands finish. Support depends on the fixture and Android Bluetooth advertising hardware.

## Private updates

Open Updates → Set up automatic checks. Enter a fine-grained GitHub token limited to the DeskPilot repository with read-only Contents permission. The token is encrypted with Android Keystore. The app checks at launch and offers newer builds. It verifies package name, version and signing identity. Android requires installation approval. Replace expired tokens under Updates.

## Development

Use Java 17, Gradle 8.11.1 and Android SDK 35. Run `gradle :app:assembleDebug` for a test APK. To run the protocol and local import tests from the project root:

```sh
mkdir -p build/test
javac -d build/test app/src/main/java/com/fanpilot/control/{Protocol,Importer}.java tests/Check.java
java -cp build/test com.fanpilot.control.Check
```

For releases restore key.p12 and password to ~/.fanpilot with owner-only permissions. Never commit either. Increase versionCode and versionName, commit to the fanpilot branch, then run ./publish.sh with GitHub release access. The script verifies the original certificate and adds a numbered asset to the fanpilot-current prerelease. Keep DeskPilot's main branch and latest release independent.

The updater is adapted from DeskPilot under GPLv3. Protocol implementation and reference vectors are based on [ha-ble-adv](https://github.com/NicoIIT/ha-ble-adv) under the MIT license in NOTICE.
