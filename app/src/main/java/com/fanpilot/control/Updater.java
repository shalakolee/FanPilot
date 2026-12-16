package com.fanpilot.control;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.*;

final class Updater {
  final MainActivity a;
  final android.content.SharedPreferences p;
  boolean checking;
  long installed = Long.MAX_VALUE;
  final SharedPreferences.OnSharedPreferenceChangeListener listener;

  long available() {
    long published = p.getLong("published", 0);
    return published > installed ? published : 0;
  }

  void remember(long version) {
    p.edit().putLong("lastCheck", System.currentTimeMillis()).putLong("published", version).apply();
  }

  static final String BASE =
      "https://raw.githubusercontent.com/shalakolee/FanPilot/main/downloads/";
  static final long CHECK_INTERVAL = 60 * 60 * 1000L;

  Updater(MainActivity a) {
    this.a = a;
    listener =
        (prefs, key) -> {
          if ("published".equals(key)) a.updateIndicator();
        };
    p = a.getSharedPreferences("updates_fanpilot", 0);
    try {
      installed = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).getLongVersionCode();
    } catch (PackageManager.NameNotFoundException ignored) {
    }
    // Drop both generations of stored credentials without decrypting them.
    for (SharedPreferences old :
        new SharedPreferences[] {p, a.getSharedPreferences("updates", 0)}) {
      if (old.contains("token") || old.contains("iv"))
        old.edit().remove("token").remove("iv").apply();
    }
    if (!p.getBoolean("keyRemoved", false)) {
      try {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        store.deleteEntry("fanpilot_update_token");
        p.edit().putBoolean("keyRemoved", true).apply();
      } catch (Exception ignored) {
      }
    }
  }

  boolean automatic() {
    return p.getBoolean("automatic", true);
  }

  void toggleAutomatic() {
    p.edit().putBoolean("automatic", !automatic()).remove("lastCheck").apply();
    a.render();
    if (automatic()) check(true);
  }

  static long publishedBuild(String value) throws IOException {
    String number = value.trim();
    if (!number.matches("[1-9][0-9]{0,9}")) throw new IOException("Invalid build number");
    long version = Long.parseLong(number);
    if (version > 2100000000L) throw new IOException("Invalid build number");
    return version;
  }

  static String apkUrl(long version) {
    return BASE + "FanPilot-" + version + ".apk";
  }

  void notice(String s) {
    Toast.makeText(a, s, Toast.LENGTH_LONG).show();
  }

  HttpURLConnection request(String url) throws IOException {
    URL u = new URL(url);
    if (!url.startsWith(BASE)) throw new IOException("Unexpected download location");
    HttpURLConnection c = (HttpURLConnection) u.openConnection();
    c.setInstanceFollowRedirects(false);
    c.setUseCaches(false);
    c.setConnectTimeout(15000);
    c.setReadTimeout(30000);
    try {
      int code = c.getResponseCode();
      if (code != 200)
        throw new IOException(
            code == 404 ? "Public update feed unavailable" : "GitHub HTTP " + code);
      return c;
    } catch (IOException e) {
      c.disconnect();
      throw e;
    }
  }

  String readText(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] b = new byte[4096];
    int n;
    while ((n = in.read(b)) != -1) {
      if (out.size() + n > 64) throw new IOException("Release response too large");
      out.write(b, 0, n);
    }
    return out.toString("UTF-8");
  }

  void check(boolean manual) {
    if (a.getPackageName().endsWith(".preview")) return;
    if (checking || a.isDestroyed() || a.isFinishing()) return;
    long elapsed = System.currentTimeMillis() - p.getLong("lastCheck", 0);
    if (!manual && (!automatic() || elapsed >= 0 && elapsed < CHECK_INTERVAL)) return;
    checking = true;
    new Thread(
            () -> {
              try {
                HttpURLConnection c = request(BASE + "latest.txt");
                final long ver;
                try (InputStream in = c.getInputStream()) {
                  ver = publishedBuild(readText(in));
                } finally {
                  c.disconnect();
                }
                remember(ver);
                a.runOnUiThread(
                    () -> {
                      checking = false;
                      if (!manual || a.isDestroyed() || a.isFinishing() || !a.isStarted) return;
                      if (available() == 0) notice("No newer published update");
                      else offer();
                    });
              } catch (Exception x) {
                a.runOnUiThread(
                    () -> {
                      checking = false;
                      if (manual) notice("Update check failed: " + x.getMessage());
                    });
              }
            })
        .start();
  }

  void offer() {
    long version = available();
    if (version == 0 || checking) return;
    new AlertDialog.Builder(a)
        .setTitle("FanPilot update available")
        .setMessage("Build " + version + " is available. Download and verify it now?")
        .setNegativeButton("Later", null)
        .setPositiveButton("Update", (d, w) -> download(version))
        .show();
  }

  void download(long ver) {
    if (checking || a.isDestroyed()) return;
    checking = true;
    new Thread(
            () -> {
              File tmp = new File(a.getCacheDir(), "update.part"),
                  apk = new File(a.getCacheDir(), "fanpilot-update.apk");
              try {
                HttpURLConnection c = request(apkUrl(ver));
                try (InputStream in = c.getInputStream();
                    OutputStream out = new FileOutputStream(tmp)) {
                  byte[] b = new byte[8192];
                  int n;
                  long total = 0;
                  while ((n = in.read(b)) != -1) {
                    total += n;
                    if (total > 50000000) throw new IOException("APK too large");
                    out.write(b, 0, n);
                  }
                } finally {
                  c.disconnect();
                }
                PackageManager m = a.getPackageManager();
                PackageInfo
                    old =
                        m.getPackageInfo(
                            a.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES),
                    next =
                        m.getPackageArchiveInfo(
                            tmp.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (next == null
                    || old.signingInfo == null
                    || next.signingInfo == null
                    || old.signingInfo.getApkContentsSigners().length == 0
                    || !old.packageName.equals(next.packageName)
                    || next.getLongVersionCode() != ver
                    || ver <= old.getLongVersionCode()
                    || !java.util.Arrays.equals(
                        old.signingInfo.getApkContentsSigners(),
                        next.signingInfo.getApkContentsSigners()))
                  throw new IOException("APK identity, version or signing certificate mismatch");
                if (apk.exists()) apk.delete();
                if (!tmp.renameTo(apk)) throw new IOException("Cannot stage update");
                a.runOnUiThread(
                    () -> {
                      checking = false;
                      if (!a.isDestroyed()) install();
                    });
              } catch (Exception x) {
                tmp.delete();
                a.runOnUiThread(
                    () -> {
                      checking = false;
                      notice("Update failed: " + x.getMessage());
                    });
              }
            })
        .start();
  }

  void install() {
    if (a.isDestroyed()) return;
    if (!new File(a.getCacheDir(), "fanpilot-update.apk").exists()) {
      notice("No downloaded update");
      return;
    }
    if (!a.getPackageManager().canRequestPackageInstalls()) {
      new AlertDialog.Builder(a)
          .setTitle("Allow FanPilot updates")
          .setMessage(
              "Enable Allow from this source, return to FanPilot and tap Install downloaded"
                  + " update.")
          .setPositiveButton(
              "Settings",
              (d, w) ->
                  a.startActivity(
                      new Intent(
                          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                          Uri.parse("package:" + a.getPackageName()))))
          .setNegativeButton("Cancel", null)
          .show();
      return;
    }

    Intent i = new Intent(Intent.ACTION_VIEW);
    i.setDataAndType(
        Uri.parse("content://com.fanpilot.control.preview.updates/apk"),
        "application/vnd.android.package-archive");
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try {
      a.startActivity(i);
    } catch (Exception x) {
      notice("Installer unavailable");
    }
  }
}
