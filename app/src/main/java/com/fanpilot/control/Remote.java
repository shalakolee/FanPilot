package com.fanpilot.control;

import java.nio.*;
import java.util.*;

// FanLamp handset advertising formats, based on NicoIIT/ha-ble-adv (NOTICE).
final class Remote {
  static final int SHORT = 0xfff000, ZERO = 0xfff001;
  static final byte[] HEADER = {0x56, 0x55, 0x18, (byte) 0x87, 0x52};

  static boolean learned(String key) {
    return key.startsWith("R:");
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
          if (key != null && (key.endsWith("-100056") || key.endsWith("-100055")))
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
    String id = "R:" + key;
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
        (b[10] & 255) << 24 | (b[17] & 255) << 16 | (b[13] & 255) << 8 | (b[14] & 255));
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
    if (prefix == SHORT || prefix == ZERO) {
      b[0] = -16;
      b[1] = -1;
      if (cmd == 49) b[14] = 0;
      Arrays.fill(b, 15, 26, (byte) 0);
      if (prefix == SHORT) {
        b[18] = 2;
        b[22] = 1;
        buf.putShort(24, (short) Protocol.crc(b, 10, 14, 0xa5be));
      }
      Protocol.whiten(b, true);
      return b;
    }
    b[18] = (byte) (seed ^ 1);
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
