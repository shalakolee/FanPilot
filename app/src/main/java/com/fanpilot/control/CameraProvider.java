package com.fanpilot.control;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.*;
import java.io.*;
import java.util.UUID;

/** Exposes only the current temporary camera output under an exact URI grant. */
public final class CameraProvider extends ContentProvider {
  static final int REQUEST = 17;
  static final int GRANTS =
      Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
  static final String AUTHORITY = "com.fanpilot.control.preview.camera";

  static Uri uri(String token) {
    return Uri.parse("content://" + AUTHORITY + "/" + token + ".jpg");
  }

  static File temp(Context c, String token) {
    return new File(c.getCacheDir(), "capture-" + UUID.fromString(token) + ".jpg");
  }

  static File saved(Context c, String token) {
    return new File(c.getFilesDir(), "room-" + UUID.fromString(token) + ".jpg");
  }

  static Intent capture(String token) {
    Uri output = uri(token);
    Intent intent =
        new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, output);
    intent.setClipData(ClipData.newRawUri("Room photo", output));
    return intent.addFlags(GRANTS);
  }

  public boolean onCreate() {
    return true;
  }

  File file(Uri u) throws FileNotFoundException {
    String token = getContext().getSharedPreferences("settings", 0).getString("cameraToken", null);
    if (token == null || !uri(token).equals(u))
      throw new FileNotFoundException("No active capture");
    return temp(getContext(), token);
  }

  public String getType(Uri u) {
    return "image/jpeg";
  }

  public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.parseMode(mode));
  }

  public Cursor query(Uri u, String[] projection, String where, String[] args, String order) {
    try {
      File f = file(u);
      String[] cols =
          projection == null
              ? new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
              : projection;
      MatrixCursor c = new MatrixCursor(cols);
      Object[] values = new Object[cols.length];
      for (int i = 0; i < cols.length; i++) {
        if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) values[i] = "Room.jpg";
        if (OpenableColumns.SIZE.equals(cols[i])) values[i] = f.length();
      }
      c.addRow(values);
      return c;
    } catch (FileNotFoundException ex) {
      return null;
    }
  }

  public Uri insert(Uri u, ContentValues v) {
    throw new UnsupportedOperationException();
  }

  public int update(Uri u, ContentValues v, String where, String[] args) {
    throw new UnsupportedOperationException();
  }

  public int delete(Uri u, String where, String[] args) {
    throw new UnsupportedOperationException();
  }
}
