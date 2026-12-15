package com.fanpilot.control;

import java.security.*;
import java.util.*;

// A single fixture's diagnostic screen owns this session. No identifiers in reports.
final class RestartComparison {
  final byte[] salt = new byte[32];
  final Deque<Run> runs = new ArrayDeque<>();

  RestartComparison() {
    new SecureRandom().nextBytes(salt);
  }

  String hash(byte[] bytes) {
    try {
      MessageDigest d = MessageDigest.getInstance("SHA-256");
      d.update(salt);
      return Base64.getEncoder().encodeToString(d.digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new AssertionError(e);
    }
  }

  String id(String address) {
    return hash(address.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  static class Run {
    Set<String> off = new HashSet<>();
    Map<String, Observation> after = new HashMap<>();
    int control;
  }

  static class Observation {
    int delay, peak;
    boolean connectable;
    String data, profile;
  }

  // Compare manufacturer codes, advertised service lists and service-data UUIDs only locally.
  String profile(byte[] b) {
    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    for (int p = 0; p < b.length; ) {
      int len = b[p++] & 255;
      if (len == 0 || p + len > b.length) break;
      int type = b[p] & 255;
      int n =
          type == 255 || type == 22
              ? 2
              : type == 32 ? 4 : type == 33 ? 16 : type >= 2 && type <= 7 ? len - 1 : 0;
      if (n > 0 && n < len) {
        out.write(type);
        out.write(n);
        out.write(b, p + 1, n);
      }
      p += len;
    }
    return out.size() == 0 ? null : hash(out.toByteArray());
  }

  Set<String> common() {
    Set<String> ids = new TreeSet<>();
    if (runs.isEmpty()) return ids;
    ids.addAll(runs.getFirst().after.keySet());
    for (Run r : runs) {
      ids.retainAll(r.after.keySet());
      ids.removeAll(r.off);
    }
    return ids;
  }

  String add(FeedbackStudy s) {
    if (s.capped || s.packets == 0) return "Incomplete scan · excluded from comparison.";
    Run run = new Run();
    for (Map.Entry<String, FeedbackStudy.Source> e : s.sources.entrySet()) {
      FeedbackStudy.Source x = e.getValue();
      String key = id(e.getKey());
      if (x.idle) {
        run.off.add(key);
        if (x.control && !x.baseline) run.control++;
      } else if (x.mask != 0) {
        Observation o = new Observation();
        o.delay = x.first[0];
        o.peak = x.peak;
        o.connectable = x.connectable;
        if (x.firstData != null) {
          o.data = hash(x.firstData);
          o.profile = profile(x.firstData);
        }
        run.after.put(key, o);
      }
    }
    if (run.off.isEmpty()
        || s.sources.values().stream().noneMatch(x -> x.baseline)
        || s.sources.values().stream().noneMatch(x -> x.control))
      return "Missing quiet or control signals · excluded from comparison.";
    runs.addLast(run);
    if (runs.size() > 3) runs.removeFirst();
    StringBuilder text =
        new StringBuilder(
            "Restart comparison · " + runs.size() + " of 3\nNew while off / after tap");
    for (Run r : runs) text.append("\n").append(r.control).append(" / ").append(r.after.size());
    if (runs.size() == 1) return text + "\nRepeat with the same fixture. Stay on this screen.";
    Set<String> matches = common();
    text.append("\nSame addresses after every tap, never while off · ").append(matches.size());
    int count = 0;
    for (String key : matches) {
      if (++count > 4) {
        text.append("\nShowing first four matches");
        break;
      }
      Observation first = runs.getFirst().after.get(key);
      boolean same = first.data != null, profile = first.profile != null;
      text.append("\n\nMatch ").append(count).append(" · first signal from tap");
      for (Run r : runs) {
        Observation o = r.after.get(key);
        same &= Objects.equals(first.data, o.data);
        profile &= Objects.equals(first.profile, o.profile);
        text.append("\n")
            .append(o.delay)
            .append(" ms")
            .append(o.peak == -128 ? "" : " · " + o.peak + " dBm peak")
            .append(o.connectable ? " · connectable" : "");
      }
      text.append("\n")
          .append(
              same
                  ? "First packets identical"
                  : profile
                      ? "Manufacturer/service fields match, packets differ"
                      : "No stable packet or profile");
    }
    return text + "\n\nChanging addresses may hide repeats. A match does not identify the fixture.";
  }

  String compareCommand(FeedbackStudy s) {
    if (runs.size() < 2) return "";
    Set<String> ids = common();
    if (ids.isEmpty()) return "";
    int seen = 0, alternating = 0;
    for (Map.Entry<String, FeedbackStudy.Source> e : s.sources.entrySet()) {
      FeedbackStudy.Source x = e.getValue();
      if (x.mask != 0 && ids.contains(id(e.getKey()))) {
        seen++;
        if (x.alternating()) alternating++;
      }
    }
    return "Restart matches during commands · "
        + seen
        + " of "
        + ids.size()
        + "\nWith alternating data · "
        + alternating
        + "\n\n";
  }
}
