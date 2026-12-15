package com.fanpilot.control;

import java.util.*;

// Temporary, per-run observations. No addresses or payloads are written to disk.
final class FeedbackStudy {
  static final int WINDOW = 3000, BASELINE = 15000, TRIALS = 4;
  final long start;
  final boolean wall;
  final long[] events = new long[TRIALS];
  final Map<String, Source> sources = new HashMap<>();
  final List<byte[]> sent = new ArrayList<>();
  int ignored, packets;
  boolean capped;

  FeedbackStudy(long start, boolean wall) {
    this.start = start;
    this.wall = wall;
  }

  static class Source {
    boolean idle, connectable, baseline, control;
    byte[] firstData;
    int peak = -128;
    int mask;
    final int[] first = {-1, -1, -1, -1};
    final Map<Integer, byte[]> samples = new HashMap<>();
    final Map<Integer, BitSet> stable = new HashMap<>();

    void record(int trial, int latency, byte[] data, boolean connect) {
      connectable |= connect;
      if (trial < 0) {
        idle = true;
        return;
      }
      mask |= 1 << trial;
      if (first[trial] < 0 || latency < first[trial]) first[trial] = latency;
      // Match the same data layout across alternating A/B trials. Ignore volatile bytes.
      int n = data.length;
      if (n == 0 || n > 255 || (!samples.containsKey(n) && samples.size() >= 8)) return;
      byte[] sample = samples.computeIfAbsent(n, k -> new byte[n * 4]);
      BitSet flags = stable.computeIfAbsent(n, k -> new BitSet(n * 4 + 4));
      int base = trial * n;
      if (!flags.get(n * 4 + trial)) {
        flags.set(n * 4 + trial);
        flags.set(base, base + n);
        System.arraycopy(data, 0, sample, base, n);
      } else for (int i = 0; i < n; i++) if (sample[base + i] != data[i]) flags.clear(base + i);
    }

    boolean alternating() {
      if (mask != 15) return false;
      for (int n : samples.keySet()) {
        byte[] b = samples.get(n);
        BitSet ok = stable.get(n);
        for (int i = 0; i < n; i++)
          if (ok.get(i)
              && ok.get(n + i)
              && ok.get(2 * n + i)
              && ok.get(3 * n + i)
              && b[i] == b[2 * n + i]
              && b[n + i] == b[3 * n + i]
              && b[i] != b[n + i]) return true;
      }
      return false;
    }
  }

  boolean echo(byte[] data) {
    for (byte[] frame : sent) {
      outer:
      for (int pos = 0; pos + frame.length <= data.length; pos++) {
        for (int j = 0; j < frame.length; j++) if (data[pos + j] != frame[j]) continue outer;
        return true;
      }
    }
    return false;
  }

  void accept(long ms, String source, byte[] data, boolean connectable) {
    accept(ms, source, data, connectable, -128);
  }

  boolean compareRestarts;

  void accept(long ms, String source, byte[] data, boolean connectable, int rssi) {
    if (ms < start || data == null || source == null) return;
    int trial = -1;
    for (int i = 0; i < events.length; i++) {
      if (events[i] > 0 && ms >= events[i] && ms - events[i] < (wall ? 10000 : WINDOW)) trial = i;
    }
    if (trial < 0
        && ms >= start + BASELINE
        && !(compareRestarts && (events[0] == 0 || ms < events[0]))) return;
    if (echo(data)) {
      ignored++;
      return;
    }
    if (!sources.containsKey(source) && sources.size() >= 256) {
      capped = true;
      return;
    }
    packets++;
    Source x = sources.computeIfAbsent(source, k -> new Source());
    if (compareRestarts) {
      if (ms < start + BASELINE) x.baseline = true;
      else if (trial < 0 && ms < start + BASELINE + 10000) x.control = true;
      if (trial == 0) {
        if (rssi <= 20) x.peak = Math.max(x.peak, rssi);
        if ((x.first[0] < 0 || ms - events[0] < x.first[0])
            && data.length > 0
            && data.length <= 1650) x.firstData = data.clone();
      }
    }
    x.record(trial, trial < 0 ? 0 : (int) (ms - events[trial]), data, connectable);
  }

  String report() {
    int idle = 0, after = 0, near = 0, burst = 0, pattern = 0, connect = 0, linked = 0;
    int[] counts = new int[TRIALS];
    for (Source s : sources.values()) {
      if (s.idle) idle++;
      if (s.mask == 0) continue;
      after++;
      if (s.connectable) connect++;
      for (int i = 0; i < TRIALS; i++) if (s.first[i] >= 0) counts[i]++;
      boolean timed = !s.idle && Integer.bitCount(s.mask) >= 3;
      boolean alternate = s.alternating();
      if (!s.idle) near++;
      if (timed) burst++;
      if (alternate) pattern++;
      if ((timed || alternate || wall && !s.idle) && s.connectable) linked++;
    }
    String title =
        packets == 0
            ? "Inconclusive · no usable signals"
            : wall
                ? (near > 0 ? "New signals after power-up" : "No new source after power-up")
                : pattern > 0
                    ? "Possible setting pattern"
                    : burst > 0 ? "Possible response timing" : "No repeatable response detected";
    String summary =
        "Quiet period · "
            + idle
            + " sources\n"
            + (wall ? "Power-up" : "After commands")
            + " · "
            + after
            + " sources\nConnectable · "
            + connect
            + " overall, "
            + linked
            + " possible matches";
    if (wall) summary += "\nNew after power-up · " + near;
    else
      summary +=
          "\nSources per trial · "
              + counts[0]
              + " / "
              + counts[1]
              + " / "
              + counts[2]
              + " / "
              + counts[3]
              + "\nRepeated bursts · "
              + burst
              + "\nAlternating data · "
              + pattern;
    return title
        + "\n\n"
        + summary
        + "\nPackets compared · "
        + packets
        + "\nCommand echoes excluded · "
        + ignored
        + (capped ? "\nBusy area · source limit reached" : "")
        + "\n\n"
        + (packets == 0
            ? "Android may have filtered or missed broadcasts."
            : wall
                ? "A new signal could belong to another device. Repeat with only this fixture"
                    + " changing."
                : "A burst counts when a source appears in at least 3 of 4 trials and was absent"
                    + " during baseline. Alternating data means a byte followed both A/B cycles.")
        + "\n\n"
        + "Timing and data matches are clues only. They cannot confirm the source, receipt or live"
        + " status. Silence cannot rule out other feedback channels.";
  }
}
