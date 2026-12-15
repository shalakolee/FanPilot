package com.fanpilot.control;

import java.io.*;
import java.util.*;
import java.util.zip.*;

final class Importer {
  static Set<String> read(InputStream stream) throws Exception {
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
            scan(zip, found);
            break;
          }
          int n;
          while ((n = zip.read(buf)) != -1)
            if ((budget -= n) < 0)
              throw new IOException("Large report. Select btsnoop_hci.log directly.");
        }
      }
    } else scan(in, found);
    return found;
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
}
