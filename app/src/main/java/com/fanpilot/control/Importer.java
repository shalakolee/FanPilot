package com.fanpilot.control;

import java.io.*;
import java.util.*;
import java.util.zip.*;

final class Importer {
  static Set<String> read(InputStream stream) throws Exception {
    return read(stream, false);
  }

  static Set<String> read(InputStream stream, boolean matchOnly) throws Exception {
    Match match = new Match();
    BufferedInputStream in = new BufferedInputStream(stream);
    in.mark(4);
    int first = in.read();
    in.reset();
    Set<String> found = new LinkedHashSet<>();
    if (first == 'P') {
      try (ZipInputStream zip = new ZipInputStream(in)) {
        ZipEntry e;
        long budget = 512L * 1024 * 1024;
        byte[] buf = new byte[32768];
        while ((e = zip.getNextEntry()) != null) {
          if (e.getName().endsWith("btsnoop_hci.log")) {
            if (matchOnly) match.scan(zip);
            else scan(zip, found);
            break;
          }
          int n;
          while ((n = zip.read(buf)) != -1)
            if ((budget -= n) < 0)
              throw new IOException("Large report. Select btsnoop_hci.log directly.");
        }
      }
    } else if (matchOnly) match.scan(in);
    else scan(in, found);
    return matchOnly ? match.recent() : found;
  }

  static void scan(InputStream in, Set<String> found) throws Exception {
    byte[] data = new byte[65536 + 25];
    int keep = 0, n;
    long budget = 128 * 1024 * 1024;
    while ((n = in.read(data, keep, 65536)) > 0) {
      if ((budget -= n) < 0) throw new IOException("Bluetooth log exceeds 128 MB");
      int end = keep + n;
      for (int i = 0; i <= end - 26; i++) {
        if ((data[i] == -16 && data[i + 1] == 8) || (data[i] == 119 && data[i + 1] == -8)) {
          String k = Protocol.decode(Arrays.copyOfRange(data, i, i + 26));
          if (k != null && !k.endsWith("-100056") && !k.endsWith("-100055")) found.add(k);
          if (found.size() >= 128) return;
        }
      }
      keep = Math.min(25, end);
      System.arraycopy(data, end - keep, data, 0, keep);
    }
  }

  // Read only host-to-controller BLE advertising commands from an Android H4
  // snoop file. Received ads, ACL payloads and other HCI traffic are ignored.
  static final class Match {
    final Map<String, Long> off = new HashMap<>();
    final Map<String, Long> completed = new LinkedHashMap<>();
    long newest;

    void record(byte[] data, long time) throws Exception {
      if (data.length < 5 || data[0] != 1 || data.length != 4 + (data[3] & 255)) return;
      int opcode = (data[1] & 255) | ((data[2] & 255) << 8);
      int start;
      if (opcode == 0x2008) start = 5;
      else if (opcode == 0x2037 && data.length >= 8 && data[5] == 3) start = 8;
      else return;
      int end = start + (data[start - 1] & 255);
      if (end > data.length) return;
      for (int i = start; i < end; ) {
        int size = data[i] & 255;
        if (size == 0 || i + size >= end) return;
        if (size == 27 && data[i + 1] == 3) {
          byte[] payload = Arrays.copyOfRange(data, i + 2, i + 28);
          String key = Protocol.decode(payload);
          if (key != null && !key.endsWith("-100056") && !key.endsWith("-100055")) {
            int cmd = payload[key.startsWith("1-") ? 10 : 13] & 255;
            if (cmd == 17) {
              if (off.size() >= 512) off.clear();
              off.put(key, time);
            }
            if (cmd == 16 && off.containsKey(key)) {
              long elapsed = time - off.get(key);
              if (elapsed >= 0 && elapsed <= 30000000L) {
                newest = Math.max(newest, time);
                completed.put(key, time);
              }
            }
          }
        }
        i += size + 1;
      }
    }

    void scan(InputStream stream) throws Exception {
      DataInputStream d = new DataInputStream(new BufferedInputStream(stream));
      if (d.readLong() != 0x6274736e6f6f7000L || d.readInt() != 1 || d.readInt() != 1002)
        throw new IOException("Not an Android HCI log");
      long budget = 128L * 1024 * 1024;
      while (d.read() != -1) {
        skip(d, 3);
        int n = d.readInt(), flags = d.readInt();
        d.readInt();
        long time = d.readLong();
        if (n < 0 || n > 65540 || (budget -= 24L + n) < 0)
          throw new IOException("Invalid or oversized log");
        if ((flags & 1) == 0 && n <= 259) {
          byte[] packet = new byte[n];
          d.readFully(packet);
          record(packet, time);
        } else skip(d, n);
      }
    }

    private void skip(DataInputStream in, int bytes) throws IOException {
      while (bytes > 0) {
        int n = in.skipBytes(bytes);
        if (n == 0) {
          in.readByte();
          n = 1;
        }
        bytes -= n;
      }
    }

    Set<String> recent() {
      Set<String> keys = new LinkedHashSet<>();
      for (Map.Entry<String, Long> e : completed.entrySet())
        if (newest - e.getValue() <= 1800000L) keys.add(e.getKey());
      return keys;
    }
  }
}
