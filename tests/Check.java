package com.fanpilot.control;

import java.io.*;
import java.util.*;
import java.util.zip.*;

public class Check {
  static void check(String profile, int tx, int seed, String bytes) throws Exception {
    byte[] expected = HexFormat.of().parseHex(bytes);
    byte[] actual = Protocol.packet(profile, tx, seed, 40, 0, 0, 0);
    if (!Arrays.equals(expected, actual) || !profile.equals(Protocol.decode(actual)))
      throw new AssertionError(HexFormat.of().formatHex(actual));
    expected[12] ^= 1;
    if (Protocol.decode(expected) != null) throw new AssertionError();
  }

  public static void main(String[] args) throws Exception {
    check(
        "3-D2135C22-02-208000",
        117,
        0x2b53,
        "f0082080b801e122c6f2d3a76744a49f67f6b678458b532bb91b");
    check("1-003D5022-02-000000", 102, 6, "77f8b65f2b5e00fc3151ccfed24c2e0a5dfcadc3f435f32baf85");
    for (int v = 1; v <= 3; v++)
      for (int s = 0; s < 256; s++) {
        String k = Protocol.profile(v, 0x1230de, 2, v == 1 ? 0 : v == 2 ? 0x108000 : 0x208000);
        if (!k.equals(Protocol.decode(Protocol.packet(k, s, s * 255, 49, 32, 3, 0))))
          throw new AssertionError();
      }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    String k = "3-D2135C22-02-208000";
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry("FS/data/misc/bluetooth/logs/btsnoop_hci.log"));
      zip.write(new byte[65530]);
      zip.write(Protocol.packet(k, 1, 987, 16, 0, 0, 0));
      zip.write(Protocol.packet(k, 2, 988, 17, 0, 0, 0));
    }
    if (!Importer.read(new ByteArrayInputStream(out.toByteArray())).equals(Set.of(k)))
      throw new AssertionError();
    System.out.println("Protocol and import OK");
  }
}
