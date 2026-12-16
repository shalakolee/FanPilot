package com.fanpilot.hatch;

import java.io.ByteArrayOutputStream;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

// Experimental HBREST2. Only light/audio fields are exposed, never arbitrary JSON.
final class Rest2 {
  static final UUID SERVICE = RestLink.uuid("02340000"),
      UART = RestLink.uuid("02340002"),
      WRITE = RestLink.uuid("02340003"),
      NOTIFY = RestLink.uuid("02340004"),
      DIS = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb"),
      FIRMWARE = UUID.fromString("00002a26-0000-1000-8000-00805f9b34fb"),
      HARDWARE = UUID.fromString("00002a27-0000-1000-8000-00805f9b34fb"),
      SOFTWARE = UUID.fromString("00002a28-0000-1000-8000-00805f9b34fb"),
      MODEL = UUID.fromString("00002a24-0000-1000-8000-00805f9b34fb"),
      CCC = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
  static final int[] IDS = {
    19998, 10142, 10137, 10143, 10138, 10141, 10139, 10140, 10148, 10192, 10193, 10194, 10200,
    10146, 10144, 10198, 10145, 10082, 10056, 10195
  };

  static String playbackReport(JSONObject reply) {
    JSONObject state = reply == null ? null : reply.optJSONObject("state");
    JSONObject reported = state == null ? null : state.optJSONObject("reported");
    JSONObject current = reported == null ? null : reported.optJSONObject("current");
    if (current == null) return null;
    String mode = current.optString("playing");
    Object paused = current.opt("paused");
    String status =
        paused instanceof Boolean ? ((Boolean) paused ? " · Paused" : " · Playing") : "";
    if ("remote".equals(mode)) return "Last device report · Manual playback" + status;
    if ("none".equals(mode)) return "Last device report · Stopped";
    if (!"routine".equals(mode)) return status.isEmpty() ? null : "Last device report" + status;
    long id = current.optLong("srId", -1);
    int step = current.optInt("step", -1);
    return "Last device report · Routine"
        + (id > 0 ? " " + id : "")
        + (step >= 0 ? " · Step " + step : "")
        + status;
  }

  static boolean matches(String name) {
    return "RIOT".equalsIgnoreCase(name.trim()) || "HBREST2".equalsIgnoreCase(name.trim());
  }

  static final String[] EXTRA = {
    "Brown noise", "Thunder", "Heartbeat", "Vacuum", "Fan", "Forest lake", "Calm sea", "Campfire"
  };

  static int trackAt(int index) {
    return index < RestState.TRACK.length ? RestState.TRACK[index] : IDS[index];
  }

  static String soundName(int track) {
    for (int i = 0; i < IDS.length; i++)
      if (trackAt(i) == track)
        return i < RestState.TRACK.length ? RestState.SOUND[i] : EXTRA[i - RestState.TRACK.length];
    throw new IllegalArgumentException();
  }

  static int soundId(int track) {
    for (int i = 0; i < IDS.length; i++) if (trackAt(i) == track) return IDS[i];
    throw new IllegalArgumentException();
  }

  static JSONObject color(int rgb, int level) throws JSONException {
    JSONObject channels =
        new JSONObject()
            .put("id", level == 0 ? 9998 : 9999)
            .put("r", ((rgb >> 16) & 255) * 257)
            .put("g", ((rgb >> 8) & 255) * 257)
            .put("b", (rgb & 255) * 257)
            .put("w", 0)
            .put("i", level * 257);
    // ShadowColor has its own timer, independent of ShadowSound.
    if (level > 0) channels.put("until", "indefinite");
    return channels;
  }

  static JSONObject change(RestState state, String control, int value) throws JSONException {
    return change(state, control, value, false);
  }

  static JSONObject change(RestState state, String control, int value, boolean adjust)
      throws JSONException {
    return change(state, control, value, adjust, true);
  }

  static JSONObject change(
      RestState state, String control, int value, boolean adjust, boolean links)
      throws JSONException {
    if (value < 0
        || (!"sound".equals(control) && value > (control.equals("color") ? 0xffffff : 255)))
      throw new IllegalArgumentException();
    JSONObject current = new JSONObject();
    switch (control) {
      case "nightlight":
        // Shared Hatch nightlight fields, independent of state.current playback.
        if (value != 0 && value != 1) throw new IllegalArgumentException();
        JSONObject night = new JSONObject().put("nightlightOn", value == 1);
        if (value == 1) {
          JSONObject amber = color(0xff8800, 48);
          amber.remove("i");
          amber.remove("until");
          night.put("nightlightIntensity", 48 * 257).put("nightlightColor", amber);
        }
        return new JSONObject().put("state", night);
      case "volume":
        current.put("sound", new JSONObject().put("v", value * 257));
        break;
      case "power":
        if (value != 0 && value != 1) throw new IllegalArgumentException();
        current.put("playing", value == 0 ? "none" : "remote").put("srId", 0).put("step", 0);
        if (value == 0) {
          current
              .put("color", color(0, 0).put("until", "indefinite").put("duration", 0))
              .put(
                  "sound",
                  new JSONObject()
                      .put("id", soundId(0))
                      .put("until", "indefinite")
                      .put("duration", 0));
        } else {
          // Full manual light-only state. No color timer or prior routine step.
          JSONObject warm = color(0xffaa55, 48);
          warm.remove("until");
          current
              .put("color", warm)
              .put(
                  "sound",
                  new JSONObject()
                      .put("id", soundId(0))
                      .put("mute", false)
                      .put("until", "indefinite"));
        }
        break;
      case "timed":
        if (value != 48) throw new IllegalArgumentException();
        current.put("color", color(0xffaa55, value).put("until", "duration").put("duration", 120));
        if (!adjust && !state.on)
          current.put("playing", "remote").put("paused", false).put("step", 0).put("srId", 0);
        break;
      case "light":
      case "color":
        boolean brightness = "light".equals(control);
        int level = brightness ? value : state.level == 0 ? 48 : state.level;
        int rgb = brightness ? state.color : value;
        if (adjust) {
          // A routine owns its timer and the channel the user didn't touch.
          JSONObject delta =
              brightness ? new JSONObject().put("i", level * 257) : color(rgb, level);
          if (!brightness) {
            delta.remove("until");
            delta.remove("i");
          }
          current.put("color", delta);
        } else {
          // Hatch Sleep's brightness adjustment only changes ShadowColor.i.
          // An unlit channel also needs an actual color to start.
          if (brightness && level > 0 && state.on && state.level > 0 && rgb != 0) {
            current.put("color", new JSONObject().put("i", level * 257));
            break;
          }
          if (brightness && rgb == 0 && level > 0) rgb = 0xffaa55;
          JSONObject manual = color(level == 0 ? 0 : rgb, level);
          manual.remove("until");
          current.put("color", manual);
          if (level > 0 && !state.on)
            current.put("playing", "remote").put("paused", false).put("step", 0).put("srId", 0);
        }
        break;
      case "sound":
        JSONObject sound =
            new JSONObject()
                .put("id", soundId(value))
                .put("mute", false)
                .put("until", "indefinite");
        if (value != 0 && links) sound.put("url", RestAudio.url(soundId(value)));
        if (!adjust && value != 0) sound.put("v", Math.min(65535, state.volume * 257));
        current.put("sound", sound);
        if (!adjust && value != 0)
          current
              .put("playing", "remote")
              .put("paused", false)
              .put("step", links ? 1 : 0)
              .put("srId", 0);
        break;
      default:
        throw new IllegalArgumentException();
    }
    return new JSONObject().put("state", new JSONObject().put("current", current));
  }

  static ArrayDeque<byte[]> packets(JSONObject request) {
    byte[] bytes = request.toString().getBytes(StandardCharsets.UTF_8);
    ArrayDeque<byte[]> result = new ArrayDeque<>();
    for (int i = 0; i < bytes.length; i += 16) {
      int count = Math.min(16, bytes.length - i);
      int header = i / 16 | (i + count == bytes.length ? Integer.MIN_VALUE : 0);
      result.add(
          ByteBuffer.allocate(4 + count)
              .order(ByteOrder.LITTLE_ENDIAN)
              .putInt(header)
              .put(bytes, i, count)
              .array());
    }
    return result;
  }

  private final ByteArrayOutputStream input = new ByteArrayOutputStream();
  private int expected;

  JSONObject receive(byte[] packet) {
    if (packet == null || packet.length < 5) return null;
    int tag = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN).getInt();
    int index = tag & Integer.MAX_VALUE;
    if (index == 0) {
      input.reset();
      expected = 0;
    }
    if (index != expected || input.size() + packet.length - 4 > 65536) {
      input.reset();
      expected = 0;
      return null;
    }
    input.write(packet, 4, packet.length - 4);
    expected++;
    if (tag >= 0) return null;
    String json = new String(input.toByteArray(), StandardCharsets.UTF_8).trim();
    input.reset();
    expected = 0;
    try {
      return new JSONObject(json);
    } catch (JSONException bad) {
      return null;
    }
  }
}
