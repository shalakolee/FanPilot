package com.fanpilot.control;

import android.content.*;
import android.net.*;
import android.os.*;
import java.net.*;
import java.nio.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

// One shared secret per fixture. Only absolute estimates cross the network.
final class PhoneSync extends Thread {
  static final int PORT = 43982;
  static final String[] FIELDS = {"estimate", "Brightness", "Warmth", "speed", "reverse"};
  static final int[] MAX = {1, 100, 100, 8, 1};
  static final SecureRandom RANDOM = new SecureRandom();

  static String create() {
    byte[] key = new byte[16];
    RANDOM.nextBytes(key);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(key);
  }

  static boolean valid(String code) {
    try {
      return code.length() == 22
          && Base64.getUrlEncoder()
              .withoutPadding()
              .encodeToString(Base64.getUrlDecoder().decode(code))
              .equals(code);
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  static byte[] crypt(String secret, byte[] data, boolean encode) throws Exception {
    byte[] iv = new byte[12];
    if (encode) RANDOM.nextBytes(iv);
    else System.arraycopy(data, 0, iv, 0, 12);
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(
        encode ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE,
        new SecretKeySpec(Base64.getUrlDecoder().decode(secret), "AES"),
        new GCMParameterSpec(128, iv));
    c.updateAAD(new byte[] {70, 80, 1});
    if (!encode) return c.doFinal(data, 12, data.length - 12);
    return ByteBuffer.allocate(data.length + 28).put(iv).put(c.doFinal(data)).array();
  }

  static int value(SharedPreferences p, String id, int i) {
    String k = id + FIELDS[i];
    if (i == 3 && p.contains(id + "mode"))
      return "Sleep".equals(p.getString(id + "mode", "")) ? 7 : 8;
    if (!p.contains(k)) return -1;
    return i == 0 || i == 4 ? (p.getBoolean(k, false) ? 1 : 0) : p.getInt(k, -1);
  }

  static void stamp(SharedPreferences.Editor e, String id, long time, int... fields) {
    for (int i : fields) e.putLong(id + "stamp" + i, time).remove(id + "frozen" + i);
  }

  // Freeze values after successful transmission so a pending slider edit cannot leak into a retry.
  static void freeze(SharedPreferences p, String id, int... fields) {
    SharedPreferences.Editor e = p.edit();
    for (int i : fields) e.putInt(id + "frozen" + i, value(p, id, i));
    e.apply();
  }

  static byte[] snapshot(SharedPreferences p, String id, long sender, long now) {
    ByteBuffer b = ByteBuffer.allocate(16 + 9 * FIELDS.length).putLong(sender).putLong(now);
    Map<String, ?> all = p.getAll();
    for (int i = 0; i < FIELDS.length; i++) {
      Object stamp = all.get(id + "stamp" + i), v = all.get(id + "frozen" + i);
      b.putLong(stamp == null || v == null ? 0 : (Long) stamp)
          .put(v == null ? (byte) -1 : ((Integer) v).byteValue());
    }
    return b.array();
  }

  static boolean merge(SharedPreferences p, String id, byte[] data, long self, long now) {
    if (data.length != 16 + 9 * FIELDS.length) return false;
    ByteBuffer b = ByteBuffer.wrap(data);
    if (b.getLong() == self) return false;
    long sent = b.getLong();
    if (sent < now - 60000 || sent > now + 15000) return false;
    SharedPreferences.Editor e = p.edit();
    long newest = 0;
    for (int i = 0; i < FIELDS.length; i++) {
      long time = b.getLong();
      int v = b.get();
      if (time <= 0 || time > sent + 15000 || time > now + 15000 || v < -1 || v > MAX[i]) continue;
      long old = p.getLong(id + "stamp" + i, 0);
      if (time < old || time == old && v <= value(p, id, i)) continue;
      String k = id + FIELDS[i];
      if (i <= 2) {
        LightFade.cancel(id);
        e.remove(id + "nightActive");
      }
      if (i == 1 || i == 2) e.remove(k + "8");
      if (i == 3) {
        if (v > p.getInt(id + "max", 6) && v <= 6) continue;
        e.remove(id + "normalActive").remove(id + "mode").remove(id + "ramp");
      }
      if (v < 0) e.remove(k);
      else if (i == 0 || i == 4) e.putBoolean(k, v == 1);
      else if (i == 3 && v > 6) e.remove(k).putString(id + "mode", v == 7 ? "Sleep" : "Breeze");
      else e.putInt(k, v);
      stamp(e, id, time, i);
      e.putInt(id + "frozen" + i, v);
      newest = Math.max(newest, time);
    }
    e.putLong(id + "peerSeen", now);
    if (newest > 0) {
      e.remove(id + "scene");
      if (newest >= p.getLong(id + "changed", 0))
        e.putLong(id + "changed", newest).putString(id + "origin", "Linked phone");
    }
    e.apply();
    return newest > 0;
  }

  final SyncService service;
  final SharedPreferences prefs, names;
  final long self = RANDOM.nextLong();
  volatile boolean closed, dirty = true;
  volatile String status = "Waiting for Wi-Fi";
  volatile DatagramSocket socket;

  PhoneSync(SyncService service) {
    super("FanPilot estimates");
    this.service = service;
    prefs = service.radio.state.prefs;
    names = service.radio.state.names;
  }

  void shutdown() {
    closed = true;
    interrupt();
    DatagramSocket s = socket;
    if (s != null) s.close();
  }

  Map<String, String> links() {
    Map<String, String> result = new HashMap<>();
    for (String id : names.getAll().keySet())
      if (!id.startsWith("@")) {
        String secret = prefs.getString(id + "link", "");
        if (valid(secret)) result.put(id, secret);
      }
    return result;
  }

  public void run() {
    ConnectivityManager cm = service.getSystemService(ConnectivityManager.class);
    while (!closed) {
      try {
        if (!links().isEmpty()) {
          Network net = cm.getActiveNetwork();
          NetworkCapabilities caps = cm.getNetworkCapabilities(net);
          LinkProperties props = cm.getLinkProperties(net);
          if (caps != null
              && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
              && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
              && props != null) {
            NetworkInterface nic = NetworkInterface.getByName(props.getInterfaceName());
            if (nic != null)
              for (InterfaceAddress a : nic.getInterfaceAddresses())
                if (a.getBroadcast() != null) {
                  listen(cm, net, a.getBroadcast());
                  break;
                }
          } else status = "Waiting for Wi-Fi";
        }
      } catch (Exception ex) {
        status = "Wi-Fi unavailable · retrying";
      }
      if (!closed)
        try {
          Thread.sleep(3000);
        } catch (InterruptedException ignored) {
        }
    }
  }

  void listen(ConnectivityManager cm, Network net, InetAddress broadcast) throws Exception {
    try (DatagramSocket s = new DatagramSocket(PORT)) {
      socket = s;
      s.setBroadcast(true);
      net.bindSocket(s);
      s.setSoTimeout(800);
      status = "Waiting for another phone";
      long next = 0, check = 0;
      Map<String, String> keys = links();
      byte[] buf = new byte[128];
      while (!closed) {
        long elapsed = SystemClock.elapsedRealtime();
        if (elapsed >= check) {
          if (!net.equals(cm.getActiveNetwork())) return;
          keys = links();
          if (keys.isEmpty()) return;
          check = elapsed + 3000;
        }
        if (elapsed >= next || dirty) {
          dirty = false;
          next = elapsed + 15000;
          for (Map.Entry<String, String> entry : keys.entrySet()) {
            String id = entry.getKey(), secret = entry.getValue();
            if (!secret.equals(prefs.getString(id + "link", ""))) continue;
            byte[] bytes =
                crypt(secret, snapshot(prefs, id, self, System.currentTimeMillis()), true);
            s.send(new DatagramPacket(bytes, bytes.length, broadcast, PORT));
          }
        }
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        try {
          s.receive(packet);
        } catch (SocketTimeoutException e) {
          continue;
        }
        if (packet.getLength() != 89) continue;
        for (Map.Entry<String, String> entry : keys.entrySet()) {
          String id = entry.getKey(), secret = entry.getValue();
          byte[] plain;
          try {
            plain = crypt(secret, Arrays.copyOf(buf, 89), false);
          } catch (GeneralSecurityException e) {
            continue;
          }
          if (ByteBuffer.wrap(plain).getLong() != self)
            service.handler.post(
                () -> {
                  if (!closed
                      && names.contains(id)
                      && secret.equals(prefs.getString(id + "link", ""))
                      && merge(prefs, id, plain, self, System.currentTimeMillis()))
                    HomeState.refresh();
                });
          break;
        }
      }
    } finally {
      socket = null;
    }
  }
}
