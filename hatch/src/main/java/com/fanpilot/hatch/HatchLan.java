package com.fanpilot.hatch;

import android.content.Context;
import android.net.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

// Community firmware's local HTTP API. Resolve once per session and pin requests to that
// private IPv4 address and Wi-Fi network. Never follow redirects or use a system proxy.
final class HatchLan {
  interface Transport {
    HttpURLConnection open(String path) throws IOException;
  }

  final Transport transport;
  final String auth;
  boolean challenged;

  HatchLan(Transport t, String password) {
    transport = t;
    auth =
        password.isEmpty()
            ? null
            : "Basic "
                + Base64.getEncoder()
                    .encodeToString(("hatch:" + password).getBytes(StandardCharsets.UTF_8));
  }

  static String host(String input) {
    String s = input.trim().toLowerCase(Locale.ROOT);
    if (s.startsWith("http://")) s = s.substring(7);
    if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
    if (s.matches("[a-z0-9][a-z0-9-]{0,62}\\.local")) return s;
    if (!s.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return null;
    String[] p = s.split("\\.");
    for (String v : p)
      if (Integer.parseInt(v) > 255 || (v.length() > 1 && v.startsWith("0"))) return null;
    int b = Integer.parseInt(p[1]);
    return p[0].equals("10")
            || (p[0].equals("172") && b >= 16 && b <= 31)
            || (p[0].equals("192") && b == 168)
        ? s
        : null;
  }

  static HatchLan connect(Context ctx, String address, String password) throws IOException {
    if (host(address) == null) throw new IOException();
    ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
    for (Network net : cm.getAllNetworks()) {
      NetworkCapabilities cap = cm.getNetworkCapabilities(net);
      if (cap == null
          || !cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
          || cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
      for (InetAddress ip : net.getAllByName(host(address))) {
        if (!(ip instanceof Inet4Address) || !ip.isSiteLocalAddress()) continue;
        String base = "http://" + ip.getHostAddress();
        return new HatchLan(
            path ->
                (HttpURLConnection)
                    net.openConnection(new URL(base + path), java.net.Proxy.NO_PROXY),
            password);
      }
    }
    throw new IOException();
  }

  static class Failure extends IOException {
    Failure(String reason) {
      super(reason);
    }
  }

  JSONObject call(String path, JSONObject body) throws Exception {
    HttpURLConnection c = transport.open(path);
    try {
      c.setConnectTimeout(3500);
      c.setReadTimeout(4500);
      c.setUseCaches(false);
      c.setInstanceFollowRedirects(false);
      c.setRequestProperty("Connection", "close");
      if (challenged && auth != null) c.setRequestProperty("Authorization", auth);
      if (body != null) {
        byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(data.length);
        c.setRequestProperty("Content-Type", "application/json");
        try (OutputStream o = c.getOutputStream()) {
          o.write(data);
        }
      }
      int code = c.getResponseCode();
      if (code == 401) {
        if (!challenged && auth != null && body == null && path.equals("/api/state")) {
          challenged = true;
          c.disconnect();
          return call(path, null);
        }
        throw new Failure("Check the local device password.");
      }
      if (code == 403) throw new Failure("Finish setup on the device page or check access.");
      if (code == 409) throw new Failure("Settings changed. Refresh before trying again.");
      if (code != 200) throw new Failure("Device returned HTTP " + code + ".");
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      try (InputStream in = c.getInputStream()) {
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
          if (out.size() + n > 262144) throw new IOException();
          out.write(buf, 0, n);
        }
      }
      JSONObject obj = new JSONObject(out.toString("UTF-8"));
      if (body != null && !obj.optBoolean("ok"))
        throw new Failure("The device declined that change.");
      return obj;
    } finally {
      c.disconnect();
    }
  }

  JSONObject state() throws Exception {
    JSONObject s = call("/api/state", null);
    if (s.optBoolean("first_login") || s.optBoolean("needs_button"))
      throw new Failure("Finish setup or unlock controls on the device page.");
    JSONObject light = s.getJSONObject("light"), sound = s.getJSONObject("sound");
    if (s.getString("name").isEmpty()
        || !s.has("fw")
        || light.getJSONArray("rgbw").length() != 4
        || !s.has("rev")) throw new JSONException("state");
    light.getBoolean("on");
    light.getInt("b");
    sound.getString("state");
    sound.getInt("vol");
    return s;
  }

  static JSONObject json(Object... pairs) {
    try {
      JSONObject o = new JSONObject();
      for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
      return o;
    } catch (JSONException ex) {
      throw new IllegalArgumentException(ex);
    }
  }

  static JSONObject light(int rgb, boolean white) {
    JSONArray channels =
        new JSONArray()
            .put((rgb >> 16) & 255)
            .put((rgb >> 8) & 255)
            .put(rgb & 255)
            .put(white ? 255 : 0);
    return json("op", "light", "on", true, "rgbw", channels, "effect", "none");
  }

  static JSONObject draft(
      JSONObject snapshot, JSONObject existing, int rgb, int level, String uri, int volume)
      throws JSONException {
    JSONObject light = existing == null ? snapshot.getJSONObject("light") : existing;
    JSONObject sound = existing == null ? snapshot.getJSONObject("sound") : existing;
    JSONArray channels =
        rgb < 0 ? light.getJSONArray("rgbw") : light(rgb, false).getJSONArray("rgbw");
    if (level > 0
        && (channels.optInt(0) | channels.optInt(1) | channels.optInt(2) | channels.optInt(3)) == 0)
      channels = light(0xff9933, false).getJSONArray("rgbw");
    JSONObject mix =
        json(
            "rev",
            snapshot.getLong("rev"),
            "light",
            json(
                "on",
                level > 0,
                "b",
                level > 0 ? level : light.optInt("b", 50),
                "rgbw",
                channels,
                "effect",
                rgb < 0 ? light.optString("effect", "none") : "none"),
            "sound",
            json(
                "state",
                uri.isEmpty() ? "idle" : "playing",
                "uri",
                uri,
                "vol",
                volume,
                "loop",
                sound.optBoolean("loop", true)));
    if (existing != null && existing.has("clock"))
      mix.put("clock", json("b", existing.getInt("clock")));
    else if (snapshot.has("clock")) mix.put("clock", snapshot.getJSONObject("clock"));
    return mix;
  }

  static JSONObject save(JSONObject state, JSONObject items, int index, String name)
      throws JSONException {
    if (items.getLong("rev") != state.getLong("rev")) throw new JSONException("stale");
    JSONArray ring = items.getJSONArray("ring");
    if (index < -1
        || index >= ring.length()
        || (index >= 0 && ring.getJSONObject(index).has("plan"))) throw new JSONException("plan");
    JSONObject l = state.getJSONObject("light"), s = state.getJSONObject("sound");
    boolean playing = "playing".equals(s.getString("state"));
    String uri = playing ? s.optString("uri") : "";
    if ((playing && !uri.startsWith("hatch-library:///")) || (!l.getBoolean("on") && !playing))
      throw new JSONException("empty");
    JSONObject step =
        json(
            "on",
            l.getBoolean("on"),
            "b",
            Math.max(1, l.getInt("b")),
            "rgbw",
            l.getJSONArray("rgbw"),
            "effect",
            l.optString("effect", "none"),
            "vol",
            s.getInt("vol"),
            "loop",
            s.optBoolean("loop", true),
            "uri",
            uri);
    if (state.optJSONObject("clock") != null)
      step.put("clock", state.getJSONObject("clock").optInt("b"));
    JSONObject cmd =
        json("op", "ring_save", "rev", items.getLong("rev"), "name", name, "step", step);
    if (index >= 0) cmd.put("i", index);
    return cmd;
  }
}
