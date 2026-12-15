package com.fanpilot.control;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.security.keystore.*;
import android.util.Base64;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

final class Updater {
  final MainActivity a;
  final android.content.SharedPreferences p;
  boolean checking;
  static final String API =
      "https://api.github.com/repos/shalakolee/DeskPilot/releases/tags/fanpilot-current";
  static final String KEY = "fanpilot_update_token";

  Updater(MainActivity a) {
    this.a = a;
    p = a.getSharedPreferences("updates", 0);
  }

  javax.crypto.SecretKey key() throws Exception {
    KeyStore k = KeyStore.getInstance("AndroidKeyStore");
    k.load(null);
    if (!k.containsAlias(KEY)) {
      KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
      g.init(
          new KeyGenParameterSpec.Builder(
                  KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
              .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
              .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
              .build());
      g.generateKey();
    }
    return (javax.crypto.SecretKey) k.getKey(KEY, null);
  }

  void save(String t) throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key());
    p.edit()
        .putString("token", Base64.encodeToString(c.doFinal(t.getBytes("UTF-8")), Base64.NO_WRAP))
        .putString("iv", Base64.encodeToString(c.getIV(), Base64.NO_WRAP))
        .apply();
  }

  String token() throws Exception {
    String t = p.getString("token", null);
    if (t == null) return "";
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(
        Cipher.DECRYPT_MODE,
        key(),
        new GCMParameterSpec(128, Base64.decode(p.getString("iv", ""), Base64.DEFAULT)));
    return new String(c.doFinal(Base64.decode(t, Base64.DEFAULT)), "UTF-8");
  }

  void configure() {
    if (a.isDestroyed()) return;
    EditText e = new EditText(a);
    e.setInputType(129);
    new AlertDialog.Builder(a)
        .setTitle("Private GitHub updates")
        .setMessage(
            "Enter a fine-grained GitHub token restricted to DeskPilot, with Contents: Read-only."
                + " The token is encrypted on this device.")
        .setView(e)
        .setNegativeButton("Cancel", null)
        .setNeutralButton("Forget token", (d, w) -> p.edit().clear().apply())
        .setPositiveButton(
            "Save",
            (d, w) -> {
              try {
                save(e.getText().toString().trim());
                check(true);
              } catch (Exception x) {
                notice("Could not save update credential");
              }
            })
        .show();
  }

  void notice(String s) {
    Toast.makeText(a, s, Toast.LENGTH_LONG).show();
  }

  HttpURLConnection request(String url, String token, String accept) throws Exception {
    URL u = new URL(url);
    for (int i = 0; i < 5; i++) {
      if (!u.getProtocol().equals("https")) throw new IOException("HTTPS required");
      HttpURLConnection c = (HttpURLConnection) u.openConnection();
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(15000);
      c.setReadTimeout(30000);
      c.setRequestProperty("Accept", accept);
      if (u.getHost().equals("api.github.com")) {
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
      }
      int code = c.getResponseCode();
      if (code >= 300 && code < 400) {
        String loc = c.getHeaderField("Location");
        c.disconnect();
        if (loc == null) throw new IOException("Missing redirect");
        u = new URL(u, loc);
        continue;
      }
      if (code != 200) {
        c.disconnect();
        throw new IOException(
            code == 404
                ? "No published release found, or token lacks repository Contents access"
                : "GitHub HTTP " + code);
      }
      return c;
    }
    throw new IOException("Too many redirects");
  }

  String readText(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] b = new byte[4096];
    int n;
    while ((n = in.read(b)) != -1) {
      if (out.size() + n > 2000000) throw new IOException("Release response too large");
      out.write(b, 0, n);
    }
    return out.toString("UTF-8");
  }

  void check(boolean manual) {
    if (checking || a.isDestroyed() || a.isFinishing()) return;
    if (!p.contains("token")) {
      if (manual) configure();
      return;
    }
    checking = true;
    new Thread(
            () -> {
              try {
                String t = token();
                HttpURLConnection c = request(API, t, "application/vnd.github+json");
                JSONObject release;
                try (InputStream in = c.getInputStream()) {
                  release = new JSONObject(readText(in));
                } finally {
                  c.disconnect();
                }
                JSONArray assets = release.getJSONArray("assets");
                String asset = null;
                long ver = 0;
                for (int i = 0; i < assets.length(); i++) {
                  JSONObject v = assets.getJSONObject(i);
                  String n = v.getString("name");
                  if (n.matches("FanPilot-[0-9]+\\.apk")) {
                    long x = Long.parseLong(n.substring(9, n.length() - 4));
                    if (x > ver) {
                      ver = x;
                      asset = v.getString("url");
                    }
                  }
                }
                long installed =
                    a.getPackageManager()
                        .getPackageInfo(a.getPackageName(), 0)
                        .getLongVersionCode();
                if (asset == null || ver <= installed) {
                  a.runOnUiThread(
                      () -> {
                        checking = false;
                        if (manual) notice("No newer published update");
                      });
                  return;
                }
                final String download = asset;
                final long version = ver;
                a.runOnUiThread(
                    () -> {
                      checking = false;
                      if (a.isDestroyed() || a.isFinishing()) return;
                      new AlertDialog.Builder(a)
                          .setTitle("FanPilot update available")
                          .setMessage(
                              "Build " + version + " is available. Download and verify it now?")
                          .setNegativeButton("Later", null)
                          .setPositiveButton("Update", (d, w) -> download(download, version))
                          .show();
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

  void download(String url, long ver) {
    if (checking || a.isDestroyed()) return;
    checking = true;
    new Thread(
            () -> {
              File tmp = new File(a.getCacheDir(), "update.part"),
                  apk = new File(a.getCacheDir(), "fanpilot-update.apk");
              try {
                if (!url.startsWith(
                    "https://api.github.com/repos/shalakolee/DeskPilot/releases/assets/"))
                  throw new IOException("Unexpected asset URL");
                HttpURLConnection c = request(url, token(), "application/octet-stream");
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
    if (!new File(a.getCacheDir(), "fanpilot-update.apk").exists()) {
      notice("No downloaded update");
      return;
    }
    Intent i = new Intent(Intent.ACTION_VIEW);
    i.setDataAndType(
        Uri.parse("content://com.fanpilot.control.updates/apk"),
        "application/vnd.android.package-archive");
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try {
      a.startActivity(i);
    } catch (Exception x) {
      notice("Installer unavailable");
    }
  }
}
