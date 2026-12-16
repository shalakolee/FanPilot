package com.fanpilot.hatch;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.json.*;

// Notification boundaries can split both a JSON object and a UTF-8 character.
final class RestText {
  private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
  private int depth;
  private boolean quoted, escaped, discard;
  private long last;

  private void reset() {
    bytes.reset();
    depth = 0;
    quoted = escaped = discard = false;
  }

  void feed(byte[] data, long now, Consumer<JSONObject> receive) {
    if (now - last > 3000) reset();
    last = now;
    for (byte b : data) {
      if (b == '\n' || b == '\r' || b == 0) {
        reset();
        continue;
      }
      if (discard) continue;
      if (depth == 0) {
        if (b == ' ' || b == '\t') continue;
        if (b != '{') return;
      }
      if (bytes.size() >= 32768) {
        discard = true;
        continue;
      }
      bytes.write(b);
      if (escaped) {
        escaped = false;
        continue;
      }
      if (quoted && b == '\\') {
        escaped = true;
        continue;
      }
      if (b == '"') quoted = !quoted;
      if (quoted) continue;
      if (b == '{' || b == '[') {
        if (++depth > 32) discard = true;
      } else if ((b == '}' || b == ']') && --depth == 0) {
        String raw = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        reset();
        try {
          receive.accept(new JSONObject(raw));
        } catch (JSONException invalid) {
        }
      }
    }
  }
}
