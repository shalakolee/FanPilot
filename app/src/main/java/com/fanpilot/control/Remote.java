package com.fanpilot.control;

import java.nio.*;
import java.util.*;

// FanLamp handset advertising formats, based on NicoIIT/ha-ble-adv (NOTICE).
final class Remote {
  static final int SHORT = 0xfff000, ZERO = 0xfff001;
  static final byte[] HEADER = {0x56, 0x55, 0x18, (byte) 0x87, 0x52};

  static boolean learned(String key) {
    return key.startsWith("R:") || key.startsWith("S:");
  }

  final Map<String, Integer> first = new LinkedHashMap<>();
  final Set<String> confirmed = new LinkedHashSet<>();

  // Match two different actions from the same transmitter, ignoring repeat frames.
  void accept(byte[] record) throws Exception {
    for (int pos = 0; pos < record.length; ) {
      int size = record[pos] & 255;
      if (size == 0 || pos + size >= record.length) return;
      int type = record[pos + 1] & 255;
      if ((type == 0x16 && size == 27) || (type == 255 && (size == 30 || size == 27))) {
        byte[] b = Arrays.copyOfRange(record, pos + 2, pos + size + 1);
        if (type == 0x16) {
          String key = Protocol.decode(b);
          if (key != null
              && (key.endsWith("-100056") || key.endsWith("-100055") || key.endsWith("-208000")))
            seen(
                key,
                (b[13] & 255) << 24 | (b[16] & 255) << 16 | (b[17] & 255) << 8 | (b[18] & 255));
        } else legacy(b);
      }
      pos += size + 1;
    }
  }

  void seen(String key, int button) {
    int command = button >>> 24;
    if (command == 0x28 || command == 0x45) return;
    String id = (key.endsWith("-208000") ? "S:" : "R:") + key;
    Integer previous = first.putIfAbsent(id, button);
    if (previous != null && previous != button) confirmed.add(id);
  }

  void legacy(byte[] raw) {
    boolean longFrame = raw.length == 29;
    if (longFrame) {
      if (raw[0] != 0x55 && raw[0] != 0x56) return;
      for (int i = 1; i < 5; i++) if (raw[i] != HEADER[i]) return;
    } else if (raw[0] != -16 || raw[1] != -1) return;
    byte[] b = Arrays.copyOfRange(raw, raw.length - 26, raw.length);
    for (int i = 2; i < 10; i++) if (b[i] != Protocol.legacy[i]) return;
    Protocol.whiten(b, false);
    ByteBuffer buf = ByteBuffer.wrap(b);
    int id = (b[11] & 255) | ((b[12] & 240) << 8), group = b[12] & 15;
    int prefix;
    if (longFrame) {
      int seed = buf.getShort(20) & 65535;
      if (buf.getShort(24) != (short) 0x9372
          || b[19] != (byte) (seed ^ 1)
          || buf.getShort(22) != (short) Protocol.crc(b, 10, 12, seed ^ 65535)) return;
      id |= ((b[18] ^ seed) & 255) << 16;
      prefix = raw[0];
    } else if (buf.getShort(24) == 0) {
      for (int i = 18; i < 24; i++) if (b[i] != 0) return;
      prefix = ZERO;
    } else {
      if (buf.getShort(24) != (short) Protocol.crc(b, 10, 14, 0xa5be)) return;
      prefix = SHORT;
    }
    seen(
        Protocol.profile(1, id, group, prefix),
        (b[10] & 255) << 24
            | (Protocol.rgbCommand(b[10])
                ? (b[13] & 255) << 16 | (b[14] & 255) << 8 | (b[15] & 255)
                : (b[17] & 255) << 16 | (b[13] & 255) << 8 | (b[14] & 255)));
  }

  // A controller ID can be accepted in either the app or the handheld frame.
  // Never send both on a single tap. Some receivers interpret power as a toggle.
  static List<String> testProfiles(Collection<String> remotes) {
    Set<String> keys = new LinkedHashSet<>();
    for (String k : remotes) {
      String address = k.substring(4, 16);
      int v = k.charAt(2) - '0';
      if (v == 1) keys.add("R:1-" + address + "000000");
      else {
        keys.add("R:" + v + "-" + address + (v == 3 ? "208000" : "108000"));
        keys.add("R:" + (v == 3 ? "2-" : "3-") + address + (v == 3 ? "108000" : "208000"));
      }
      keys.add(k);
    }
    return new ArrayList<>(keys);
  }

  // Keep only the generation and wire prefix as a hint for the next room.
  static String style(String k) {
    return k.substring(0, 3) + k.substring(15);
  }

  static List<String> guided(Collection<String> remotes, String reference, String preferred) {
    Set<String> options = new LinkedHashSet<>();
    if (reference != null) {
      for (String f : Protocol.formats(reference)) {
        String template = learned(f) ? f.substring(2) : f;
        for (String k : remotes) {
          String raw = k.substring(2);
          if (template.startsWith("1-") && !raw.startsWith("1-")) {
            int id = Integer.parseUnsignedInt(raw.substring(2, 10), 16);
            int group = Integer.parseInt(raw.substring(11, 13), 16);
            options.add("R:" + Protocol.profile(1, id & 0xfff0ff, group & 15, 0));
          } else if (template.startsWith("1-") == raw.startsWith("1-") && appFormat(template)) {
            options.add("R:" + template.charAt(0) + raw.substring(1, 14) + template.substring(14));
          }
        }
      }
    }
    options.addAll(remotes);
    options.addAll(testProfiles(remotes));
    for (String k : remotes)
      if (!k.startsWith("R:1-")) {
        // Some FanLamp handsets use service data even with the phone prefix.
        options.add("S:3-" + k.substring(4, 16) + "208000");
        if ("R:1-000000".equals(preferred)) {
          int id = Integer.parseUnsignedInt(k.substring(4, 12), 16);
          int group = Integer.parseInt(k.substring(13, 15), 16);
          options.add("R:" + Protocol.profile(1, id & 0xfff0ff, group & 15, 0));
        }
      }
    List<String> ordered = new ArrayList<>(options);
    // Generation takes priority. Stable ties retain the reference and observed signals
    // ahead of speculative alternatives. A prior success only breaks ties within a generation.
    ordered.sort(
        Comparator.comparingInt((String k) -> k.charAt(2))
            .reversed()
            .thenComparingInt(k -> style(k).equals(preferred) ? 0 : 1));
    return ordered;
  }

  static boolean appFormat(String key) {
    return !key.startsWith("S:")
        && (key.endsWith("-000000") || key.endsWith("-208000") || key.endsWith("-108000"));
  }

  static final int SET_LOW = 2, MOON = 3, WARM = 4;

  static String label(String key) {
    String kind = appFormat(key) ? "Phone" : key.startsWith("S:") ? "Service data" : "Handset";
    return "V" + key.charAt(2) + " · " + kind;
  }

  static byte[] testPacket(String key, int tx, int seed, int direction) throws Exception {
    if (learned(key) && direction == MOON) return packet(key, tx, seed, 35, 0, 0, 0);
    if (learned(key) && direction == WARM) return packet(key, tx, seed, 33, 64, 0, 255);
    if (learned(key) && direction == SET_LOW) return packet(key, tx, seed, 33, 0, 25, 25);
    if (!learned(key) || direction < -1 || direction > 1) throw new IllegalArgumentException();
    if (direction == 0) return packet(key, tx, seed, 16, 0, 0, 0);
    int step = direction > 0 ? 0x14 : 0x28;
    if (key.endsWith("-FFF000") || key.endsWith("-FFF001")) {
      return packet(key, tx, seed, direction > 0 ? 4 : 5, 0, 0, 0);
    }
    return packet(key, tx, seed, 33, step, 0, 0);
  }

  static byte[] packet(String key, int tx, int seed, int cmd, int a, int x, int y)
      throws Exception {
    if (cmd == 40 || cmd == 0x45)
      throw new IllegalArgumentException("Learned controls cannot pair");
    String profile = key.substring(2);
    byte[] b = Protocol.packet(profile, tx, seed, cmd, a, x, y);
    if (!profile.startsWith("1-")) return b;
    int prefix = Integer.parseInt(profile.substring(14), 16);
    Protocol.whiten(b, false);
    ByteBuffer buf = ByteBuffer.wrap(b);
    if (cmd == 33) b[17] = (byte) a;
    if (prefix == 0) {
      buf.putShort(22, (short) Protocol.crc(b, 10, 12, seed ^ 65535));
      buf.putShort(24, (short) Protocol.crc(b, 10, 14, 0xa5be));
      Protocol.whiten(b, true);
      return b;
    }
    if (prefix == SHORT || prefix == ZERO) {
      b[0] = -16;
      b[1] = -1;
      if (cmd == 49) b[14] = 0;
      Arrays.fill(b, Protocol.rgbCommand(cmd) ? 16 : 15, 26, (byte) 0);
      if (cmd >= 4 && cmd <= 7) {
        b[15] = (byte) 128;
        b[16] = 2;
      }
      if (prefix == SHORT) {
        b[18] = 2;
        b[22] = 1;
        buf.putShort(24, (short) Protocol.crc(b, 10, 14, 0xa5be));
      }
      Protocol.whiten(b, true);
      return b;
    }
    // Protocol.packet already encoded the high controller byte in b[18].
    b[19] = (byte) (seed ^ 1);
    buf.putShort(22, (short) Protocol.crc(b, 10, 12, seed ^ 65535));
    buf.putShort(24, (short) 0x9372);
    Protocol.whiten(b, true);
    byte[] out = new byte[29];
    System.arraycopy(HEADER, 0, out, 0, 5);
    out[0] = (byte) prefix;
    System.arraycopy(b, 2, out, 5, 24);
    return out;
  }
}
