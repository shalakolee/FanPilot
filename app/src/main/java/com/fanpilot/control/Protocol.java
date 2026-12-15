package com.fanpilot.control;

import java.nio.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

// FanLamp Pro packet formats adapted from NicoIIT/ha-ble-adv (see NOTICE).
final class Protocol {
  static final int[] table = {
    0xB7, 0xFD, 0x93, 0x26, 0x36, 0x3F, 0xF7, 0xCC, 0x34, 0xA5, 0xE5, 0xF1, 0x71, 0xD8, 0x31, 0x15,
    0x04, 0xC7, 0x23, 0xC3, 0x18, 0x96, 0x05, 0x9A, 0x07, 0x12, 0x80, 0xE2, 0xEB, 0x27, 0xB2, 0x75,
    0xD0, 0xEF, 0xAA, 0xFB, 0x43, 0x4D, 0x33, 0x85, 0x45, 0xF9, 0x02, 0x7F, 0x50, 0x3C, 0x9F, 0xA8,
    0x51, 0xA3, 0x40, 0x8F, 0x92, 0x9D, 0x38, 0xF5, 0xBC, 0xB6, 0xDA, 0x21, 0x10, 0xFF, 0xF3, 0xD2,
    0xE0, 0x32, 0x3A, 0x0A, 0x49, 0x06, 0x24, 0x5C, 0xC2, 0xD3, 0xAC, 0x62, 0x91, 0x95, 0xE4, 0x79,
    0xE7, 0xC8, 0x37, 0x6D, 0x8D, 0xD5, 0x4E, 0xA9, 0x6C, 0x56, 0xF4, 0xEA, 0x65, 0x7A, 0xAE, 0x08,
    0xE1, 0xF8, 0x98, 0x11, 0x69, 0xD9, 0x8E, 0x94, 0x9B, 0x1E, 0x87, 0xE9, 0xCE, 0x55, 0x28, 0xDF,
    0x8C, 0xA1, 0x89, 0x0D, 0xBF, 0xE6, 0x42, 0x68, 0x41, 0x99, 0x2D, 0x0F, 0xB0, 0x54, 0xBB, 0x16,
  };

  static int crc(byte[] b, int off, int n, int c) {
    for (int i = off; i < off + n; i++) {
      c ^= (b[i] & 255) << 8;
      for (int j = 0; j < 8; j++) c = ((c << 1) ^ ((c & 32768) == 0 ? 0 : 0x1021)) & 65535;
    }
    return c;
  }

  static short signature(byte[] b, int seed) throws Exception {
    byte[] k = {
      (byte) seed,
      (byte) (seed >> 8),
      b[5],
      13,
      -65,
      -26,
      66,
      104,
      65,
      -103,
      45,
      15,
      -80,
      84,
      -69,
      22
    };
    Cipher cipher = Cipher.getInstance("AES/ECB/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k, "AES"));
    byte[] s = cipher.doFinal(b, 3, 16);
    short result = ByteBuffer.wrap(s).order(ByteOrder.LITTLE_ENDIAN).getShort();
    return result == 0 ? -1 : result;
  }

  static void mask(byte[] b, int seed) {
    for (int i = 4; i < 22; i++) b[i] ^= seed ^ table[((seed + i + 5) & 31) + ((b[3] & 3) << 5)];
  }

  static final byte[] legacy = {0x77, -8, -74, 95, 43, 94, 0, -4, 49, 81};

  static void whiten(byte[] b, boolean encode) {
    int r = 12;
    for (int i = 10; i < 26; i++) {
      int v = b[i];
      if (encode) v = Integer.reverse(v) >>> 24;
      for (int j = 0; j < 8; j++) {
        r <<= 1;
        if ((r & 128) != 0) {
          r ^= 17;
          v ^= 1 << j;
        }
        r &= 127;
      }
      b[i] = (byte) (encode ? v : Integer.reverse(v) >>> 24);
    }
  }

  // Profiles store generation, controller ID, group, and on-air prefix.
  static String profile(int v, int id, int group, int prefix) {
    return String.format(Locale.ROOT, "%d-%08X-%02X-%06X", v, id, group, prefix);
  }

  // A receiving fixture does not acknowledge a broadcast. Use a common controller
  // identity in every supported format when no command was available to learn.
  static List<String> formats(String key) {
    if (key.startsWith("M:")) return Arrays.asList(key.substring(2).split(":"));
    if (!key.startsWith("A-")) return Collections.singletonList(key);
    int id = Integer.parseUnsignedInt(key.substring(2), 16);
    return Arrays.asList(
        profile(3, id, 1, 0x208000), profile(2, id, 1, 0x108000), profile(1, id & 0xfff0ff, 1, 0));
  }

  // Match full IDs and room indexes first. A v1 packet carries a shortened ID.
  // Keep ambiguous legacy signals separate instead of assigning them to a room.
  static List<String> discovered(Collection<String> signals) {
    Map<String, List<String>> full = new LinkedHashMap<>();
    for (String key : signals)
      if (!key.startsWith("1-"))
        full.computeIfAbsent(key.substring(2, 13), unused -> new ArrayList<>()).add(key);
    Map<String, String> alias = new HashMap<>();
    for (String address : full.keySet()) {
      String legacy =
          profile(
              1,
              Integer.parseUnsignedInt(address.substring(0, 8), 16) & 0xfff0ff,
              Integer.parseInt(address.substring(9), 16) & 15,
              0);
      alias.put(legacy, alias.containsKey(legacy) ? "" : address);
    }
    Map<String, List<String>> groups = new LinkedHashMap<>();
    for (String key : signals) {
      String address = key.startsWith("1-") ? alias.get(key) : key.substring(2, 13);
      if (address == null || address.isEmpty()) address = key;
      groups.computeIfAbsent(address, unused -> new ArrayList<>()).add(key);
    }
    List<String> result = new ArrayList<>();
    for (List<String> list : groups.values()) {
      list.sort(Collections.reverseOrder());
      if (list.size() > 3) result.addAll(list);
      else result.add(list.size() == 1 ? list.get(0) : "M:" + String.join(":", list));
    }
    return result;
  }

  static String automatic(int id) {
    return String.format(Locale.ROOT, "A-%08X", id);
  }

  static final int AUX_ON = 0x12, AUX_OFF = 0x13, OSCILLATE = 0x16;

  static boolean auxiliary(int cmd) {
    return cmd == AUX_ON || cmd == AUX_OFF;
  }

  static final int RGB_POWER = 0x1c, RGB_START = 0x1e, RGB_STOP = 0x1f, RGB_COLOR = 0x22;

  static boolean rgbCommand(int cmd) {
    return cmd == RGB_POWER || cmd == RGB_START || cmd == RGB_STOP || cmd == RGB_COLOR;
  }

  static byte[] packet(String key, int tx, int seed, int cmd, int a, int x, int y)
      throws Exception {
    if (Remote.learned(key)) return Remote.packet(key, tx, seed, cmd, a, x, y);
    String[] fields = key.split("-");
    int v = Integer.parseInt(fields[0]),
        id = Integer.parseUnsignedInt(fields[1], 16),
        g = Integer.parseInt(fields[2], 16),
        prefix = Integer.parseInt(fields[3], 16);
    ByteBuffer buf = ByteBuffer.allocate(26);
    byte[] b = buf.array();
    if (v == 1) {
      if (cmd == OSCILLATE || cmd == 21 || cmd == 51 || cmd == 65) {
        if (cmd == 65 && prefix != Remote.SHORT && prefix != Remote.ZERO) cmd = 81;
        x = a;
      }
      if (cmd == 40) {
        x = id;
        y = (id >> 8) & 240;
      }
      if (cmd == 49) {
        x = y;
        y = a == 32 && x > 0 ? 6 : 0;
        if (y == 6) cmd = 50;
      }
      // V1 carries the RGB triplet in place of the usual two arguments and marker.
      int last = auxiliary(cmd) ? 0 : 0x83;
      if (rgbCommand(cmd)) {
        last = y;
        y = x;
        x = a;
      }
      buf.put(legacy)
          .put((byte) cmd)
          .put((byte) id)
          .put((byte) (((id >> 8) & 240) | (g & 15)))
          .put((byte) x)
          .put((byte) y)
          .put((byte) last)
          .put((byte) tx)
          .put((byte) (cmd == 33 ? a : 0))
          .put((byte) (seed ^ (id >> 16)))
          .put((byte) seed)
          .putShort((short) seed);
      buf.putShort((short) crc(b, 10, 12, seed ^ 65535)).putShort((short) crc(b, 10, 14, 0xa5be));
      whiten(b, true);
      return b;
    }
    buf.order(ByteOrder.LITTLE_ENDIAN)
        .putShort((short) 0x08f0)
        .put((byte) (prefix >> 16))
        .put((byte) (prefix >> 8))
        .put((byte) prefix)
        .put((byte) tx)
        .putShort((short) 1024)
        .putInt(id)
        .put((byte) g)
        .put((byte) cmd)
        .putShort((short) 0)
        .put((byte) a)
        .put((byte) x)
        .put((byte) y);
    buf.putShort(v == 3 ? signature(b, seed) : 0).put((byte) 0).putShort((short) seed);
    mask(b, seed);
    buf.putShort((short) crc(b, 2, 22, seed ^ 65535));
    return b;
  }

  static String decode(byte[] b) throws Exception {
    if (b.length != 26) return null;
    ByteBuffer buf = ByteBuffer.wrap(b);
    if (Arrays.equals(Arrays.copyOf(b, 10), legacy)) {
      whiten(b, false);
      if ((short) crc(b, 10, 14, 0xa5be) != buf.getShort(24)
          || (short) crc(b, 10, 12, (buf.getShort(20) & 65535) ^ 65535) != buf.getShort(22)
          || (!rgbCommand(b[10]) && b[15] != (auxiliary(b[10]) ? 0 : -125))
          || b[19] != b[21]) return null;
      return profile(
          1, ((b[18] ^ b[19]) & 255) << 16 | (b[12] & 240) << 8 | (b[11] & 255), b[12] & 15, 0);
    }
    buf.order(ByteOrder.LITTLE_ENDIAN);
    int seed = buf.getShort(22) & 65535;
    if (buf.getShort() != 0x08f0 || (short) crc(b, 2, 22, seed ^ 65535) != buf.getShort(24))
      return null;
    mask(b, seed);
    short sig = buf.getShort(19);
    if (buf.getShort(6) != 1024 || (sig != 0 && signature(b, seed) != sig)) return null;
    return profile(
        sig == 0 ? 2 : 3,
        buf.getInt(8),
        b[12] & 255,
        ((b[2] & 255) << 16) | ((b[3] & 255) << 8) | (b[4] & 255));
  }
}
