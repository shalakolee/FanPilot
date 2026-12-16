# Rest Remote 0.25 feature checklist

Hatch Rest 2nd Gen (HBREST2) · FanPilot Lab · Android 12 or later

Choose Bluetooth for stock devices or Community Wi-Fi for replacement firmware. Neither requires a Hatch account. This checklist describes the plugin. It does not imply every feature is supported by every Rest firmware.

## Community Wi-Fi

See [connection and verification](plugins.md#community-wi-fi). The plugin reads live device state, controls RGBW lighting, effects, brightness, local sound playback, volume, pause, mute and loop, and reads, plays, creates and edits single-step touch-ring favorites. Multi-step favorites and schedules use the device page. These features require a compatible community build and a trusted local network.

## Stock Bluetooth controls

| Area | Controls | What to verify on the Rest |
| --- | --- | --- |
| [Bluetooth log](plugins.md#share-a-bluetooth-log) | Copy, view, clear or pause recording of the last 100 events | Compare control requests, write status, replies and reconnects with what you see and hear. |
| [Device software](plugins.md#inspect-device-software) | Local firmware, hardware and software revision availability | Check Bluetooth feedback for available values. |
| Light | RGB wheel, brightness, soft light and All off | Check that the selected color stays on beyond ten seconds. Brightness is independent of hue and saturation. |
| Sound | 19 track choices, volume, Silence, track links and device-only playback | Check which tracks start, whether volume changes and whether Silence leaves the light on. |
| Personal presets | Save, edit, play or remove up to 12 mixes on this phone | A mix sends both channels together. Saving alone never starts playback. |
| Timers | Separate light and sound requests for 15, 30, 60 or 120 minutes | The Rest must implement the countdown. No phone alarm enforces it. |
| Bluetooth | Nearby discovery, named saved devices, optional direct connection on launch, 15-minute connection hold, optional Reconnect on return, firmware details and reply counts | Recovery depends on the device and Android. Interrupted commands are never replayed automatically. |

## Stock Bluetooth partial support

- **Existing favorites** — the plugin checks for reported lists and active routine IDs. You can pin a reported ID and ask to start it at step one. There is no verified way to retrieve the complete list over Bluetooth. A changed Bluetooth address can hide pins.
- **Live status** — the plugin reads recognized playback, pause, color and volume reports when available. Otherwise controls show estimates. An acknowledgment cannot prove that the speaker or light changed.
- **Adjusting a routine** — the plugin can request isolated changes without sending a new routine ID. A running routine may override them.

## Missing on stock Bluetooth

| Area | Still missing |
| --- | --- |
| Native presets | Read names and complete steps, edit the physical touch ring, reorder favorites or write them back to the Rest |
| Audio | Confirm which sounds are installed, pause, resume, seek, skip, fade and crossfade |
| Routines | Native schedules, multi-step bedtime and wake sequences, time-to-rise rules and FanPilot group automation |
| Light | Timed fades, animated color transitions and direct white-channel control |
| Device | Child lock, clock settings, firmware management and Wi-Fi setup |
| Sharing | Synchronize plugin presets across phones or control the Rest away from Bluetooth range |
| Online content | Hatch account library, subscription content and cloud synchronization are outside the account-free design |

## Quick sound check

1. Start with **Adjust current routine** off, **Track links** selected and volume at 10%. Tap **Rain**. The light should keep its current setting.
2. If silent, switch to **Device only** and tap **Rain** again. This omits the URL and uses the local playback request. A track must already be available on the Rest.
3. Try **Silence** to stop audio. **Warm rain** tests the combined preset request and changes the light, too.

Track links are enabled by default. Rest Remote sends a fixed HTTPS WAV address over Bluetooth. The Rest may contact the audio host over Wi-Fi. Only Community Wi-Fi uses the plugin’s network permissions for device control. The links came from the [community Rest catalog](https://github.com/dahlb/hatch_rest_api/blob/9fdd0b8/src/hatch_rest_api/const.py). All 19 responded to HTTP header checks during development. That check cannot establish Bluetooth playback.
