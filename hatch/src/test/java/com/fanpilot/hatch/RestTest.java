package com.fanpilot.hatch;

import static org.junit.Assert.*;

import java.util.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RestTest {
  private static JSONObject deviceList(JSONObject fields) throws Exception {
    return new JSONObject().put("state", new JSONObject().put("reported", fields));
  }

  @Test
  public void allListedRoutinesWithoutPlayback() throws Exception {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.second = new Rest2();
    l.state = new RestState();
    JSONObject list =
        deviceList(
            new JSONObject()
                .put("button0", new org.json.JSONArray("[71,80,71,0]"))
                .put("srIds", new org.json.JSONArray("[80,51,9000000001]")));
    for (byte[] p : Rest2.packets(list)) l.receiveJson(p);
    assertEquals(Arrays.asList(71L, 80L, 51L, 9000000001L), new ArrayList<>(l.reports.routines));
    assertEquals("Ring 2 · Routine 80", l.reports.label(80L));
    assertEquals(4, l.reports.listed());
    assertEquals(0, l.reports.count);
    assertFalse(l.state.on);
    assertNull(l.pending);
    assertTrue(l.writes.isEmpty());
    l.close();
    assertFalse(l.reports.inventorySeen);
    assertEquals(0, l.reports.listed());
  }

  @Test
  public void inventoryDoesNotTrustEchoesOrCorruptLists() throws Exception {
    RestReports r = new RestReports();
    JSONObject base = new JSONObject().put("srIds", new org.json.JSONArray("[70,72]"));
    assertFalse(r.inventory(new JSONObject().put("state", new JSONObject().put("desired", base))));
    assertTrue(r.inventory(deviceList(base)));
    assertFalse(
        r.inventory(deviceList(new JSONObject().put("srIds", new org.json.JSONArray("[1,2.4]")))));
    assertEquals(2, r.listed());
    assertTrue(r.inventory(deviceList(new JSONObject().put("srIds", new org.json.JSONArray()))));
    assertTrue(r.inventorySeen);
    assertEquals(0, r.listed());
    assertThrows(IllegalArgumentException.class, () -> r.play(70));
  }

  @Test
  public void inventoryReadDoesNotStartACommandOrConsumeNotifications() throws Exception {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.connect(device());
    l.second = new Rest2();
    l.state = new RestState();
    l.feedback = new android.bluetooth.BluetoothGattCharacteristic(Rest2.NOTIFY, 18, 0);
    for (int n : new int[] {14, 23}) {
      l.readPending = true;
      l.busy = true;
      byte[] data =
          deviceList(new JSONObject().put("srIds", new org.json.JSONArray().put(n)))
              .toString()
              .getBytes("UTF-8");
      l.callbacks.onCharacteristicRead(l.gatt, l.feedback, data, 0);
      advance(100);
      assertFalse(l.busy);
      assertFalse(l.readPending);
      assertEquals(Collections.singleton((long) n), l.reports.routines);
      assertTrue(l.writes.isEmpty());
    }
    assertFalse(l.snapshot(new byte[] {1, 2}));
    assertFalse(l.snapshot("{\"result\":\"OK\"}".getBytes("UTF-8")));
    l.close();
  }

  @Test
  public void descriptorResultsAndStaleConnectionIsolation() {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    for (int status : new int[] {0, 5}) {
      l.connect(device());
      android.bluetooth.BluetoothGatt old = l.gatt;
      l.second = new Rest2();
      l.uartPending = true;
      l.uart = new android.bluetooth.BluetoothGattCharacteristic(Rest2.UART, 16, 0);
      android.bluetooth.BluetoothGattDescriptor d =
          new android.bluetooth.BluetoothGattDescriptor(Rest2.CCC, 16);
      l.uart.addDescriptor(d);
      l.callbacks.onDescriptorWrite(old, d, status);
      advance(50);
      assertNotNull(l.state);
      assertEquals(status == 0, l.uartEnabled);
      l.callbacks.onCharacteristicChanged(old, l.uart, new byte[] {65});
      advance(50);
      assertEquals(status == 0 ? 1 : 0, l.uartCount);
      l.close();
      l.callbacks.onCharacteristicChanged(old, d.getCharacteristic(), new byte[] {65});
      advance(50);
      assertEquals(0, l.uartCount);
    }
    assertEquals("1.2.3", RestLink.revision("1.2.3".getBytes()));
    assertNull(RestLink.revision(new byte[120]));
  }

  private JSONObject report(JSONObject current) throws Exception {
    return new JSONObject()
        .put("state", new JSONObject().put("reported", new JSONObject().put("current", current)));
  }

  @Test
  public void adjustRoutineDoesNotRestartPlaybackOrResetOtherChannels() throws Exception {
    RestState state = new RestState();
    for (String button : Arrays.asList("color", "sound", "light", "volume")) {
      JSONObject current =
          Rest2.change(state, button, button.equals("sound") ? 7 : 22, true)
              .getJSONObject("state")
              .getJSONObject("current");
      assertEquals(1, current.length());
      if (button.equals("color")) {
        assertFalse(current.getJSONObject("color").has("i"));
        assertFalse(current.getJSONObject("color").has("until"));
      }
      if (button.equals("sound")) assertFalse(current.getJSONObject("sound").has("v"));
      if (button.equals("light")) assertEquals(1, current.getJSONObject("color").length());
      if (button.equals("volume")) assertEquals(1, current.getJSONObject("sound").length());
    }
  }

  @Test
  public void onlyReportedRoutineIdsAreEligible() throws Exception {
    RestReports reports = new RestReports();
    RestState state = new RestState();
    JSONObject routine =
        new JSONObject().put("srId", 9000000000L).put("playing", "routine").put("step", 2);
    assertFalse(
        reports.accept(
            new JSONObject().put("state", new JSONObject().put("current", routine)), state));
    assertThrows(IllegalArgumentException.class, () -> reports.play(9000000000L));
    assertTrue(reports.accept(report(routine), state));
    assertTrue(state.on);
    JSONObject play = reports.play(9000000000L).getJSONObject("state").getJSONObject("current");
    assertEquals("routine", play.getString("playing"));
    assertEquals(9000000000L, play.getLong("srId"));
    assertEquals(1, play.getInt("step"));
    assertEquals(3, play.length());
  }

  @Test
  public void feedbackWinsOverLateAck() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink l = a.rest;
    l.second = new Rest2();
    l.state = new RestState();
    l.pending = "light";
    l.pendingValue = 48;
    l.busy = true;
    JSONObject current =
        new JSONObject()
            .put("playing", "routine")
            .put("srId", 71)
            .put("color", new JSONObject().put("i", 65535).put("r", 65535))
            .put("sound", new JSONObject().put("v", 2570).put("id", 10139));
    for (byte[] bytes : Rest2.packets(report(current))) l.receiveJson(bytes);
    assertNull(l.reply);
    l.complete("OK");
    assertTrue(l.adjust);
    assertEquals(255, l.state.level);
    assertEquals(10, l.state.volume);
    assertEquals(7, l.state.track);
    assertEquals(0xff0000, l.state.color);
    l.close();
    assertTrue(l.reports.routines.isEmpty());
  }

  @Test
  public void uartCannotAcknowledgeOrInjectArbitraryControls() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink l = a.rest;
    l.state = new RestState();
    l.pending = "volume";
    l.sentLast = true;
    l.receiveText("OK".getBytes("UTF-8"));
    l.receiveText(new JSONObject().put("result", "OK").toString().getBytes("UTF-8"));
    assertNull(l.reply);
    assertEquals(0, l.reports.count);
    assertEquals("volume", l.pending);
    l.receiveText(report(new JSONObject().put("playing", "remote")).toString().getBytes("UTF-8"));
    assertEquals(3, l.uartCount);
    assertEquals(1, l.reports.count);
    assertTrue(l.state.on);
    assertTrue(l.writes.isEmpty());
  }

  @Test
  public void missingOptionalUartStillEnablesControls() {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.connect(device());
    l.second = new Rest2();
    l.feedback = new android.bluetooth.BluetoothGattCharacteristic(Rest2.NOTIFY, 16, 0);
    android.bluetooth.BluetoothGattDescriptor ccc =
        new android.bluetooth.BluetoothGattDescriptor(Rest2.CCC, 16);
    l.feedback.addDescriptor(ccc);
    l.callbacks.onDescriptorWrite(l.gatt, ccc, 0);
    advance(100);
    assertFalse(l.uartEnabled);
    assertNotNull(l.state);
    assertFalse(l.busy);
    l.close();
  }

  @Test
  public void ignoresDesiredAndEchoedPresets() throws Exception {
    JSONObject routine =
        new JSONObject()
            .put(
                "current",
                new JSONObject().put("playing", "routine").put("srId", 42).put("step", 1));
    assertNull(Rest2.playbackReport(new JSONObject().put("state", routine)));
    assertNull(
        Rest2.playbackReport(
            new JSONObject().put("state", new JSONObject().put("desired", routine))));
    assertTrue(
        Rest2.playbackReport(
                new JSONObject().put("state", new JSONObject().put("reported", routine)))
            .contains("Routine 42 · Step 1"));
  }

  @Test
  public void combinedPresetIsOneManualRequest() throws Exception {
    RestPreset preset = new RestPreset("Bedtime", 0x123456, 70, 7, 26);
    Rest2 decoder = new Rest2();
    JSONObject request = null;
    for (byte[] bytes : Rest2.packets(preset.request())) {
      assertNull(request);
      request = decoder.receive(bytes);
    }
    JSONObject current = request.getJSONObject("state").getJSONObject("current");
    assertEquals("remote", current.getString("playing"));
    assertEquals(0, current.getInt("srId"));
    assertEquals(0, current.getInt("step"));
    JSONObject light = current.getJSONObject("color");
    assertFalse(light.has("duration"));
    assertFalse(light.has("until"));
    assertEquals(70 * 257, light.getInt("i"));
    assertEquals(0x56 * 257, light.getInt("b"));
    JSONObject audio = current.getJSONObject("sound");
    assertEquals(10139, audio.getInt("id"));
    assertEquals(26 * 257, audio.getInt("v"));
    assertEquals("indefinite", audio.getString("until"));
    assertFalse(request.toString().contains("Bedtime"));
  }

  @Test
  public void presetStorageAndAudioChoices() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    assertEquals(7, RestPreset.load(a.mixes(), 0).track);
    assertNull(RestPreset.load(a.mixes(), 2));
    Set<Integer> ids = new HashSet<>();
    for (int i = 0; i < Rest2.IDS.length; i++) {
      int track = Rest2.trackAt(i);
      assertTrue(ids.add(Rest2.soundId(track)));
      assertFalse(Rest2.soundName(track).isEmpty());
      RestPreset mix = new RestPreset("Saved", 0xffffff, 0, track, 12);
      RestPreset.save(a.mixes(), 2, mix);
      RestPreset loaded = RestPreset.load(a.mixes(), 2);
      assertEquals(mix.summary(), loaded.summary());
      assertEquals(track, loaded.track);
      JSONObject current = loaded.request().getJSONObject("state").getJSONObject("current");
      if (track == 0) assertEquals("none", current.getString("playing"));
      else assertEquals(0, current.getJSONObject("color").getInt("i"));
    }
    RestPreset.save(a.mixes(), 0, null);
    assertNull(RestPreset.load(a.mixes(), 0));
    assertThrows(IllegalArgumentException.class, () -> new RestPreset("Invalid", 0, 0, 1, 5));
  }

  @Test
  public void editingDoesNotChangeLiveStateOrWrite() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    a.rest.state = RestPreset.load(a.mixes(), 0).state();
    a.draft = RestPreset.load(a.mixes(), 1).state();
    a.draftName = "Sleep";
    a.set("sound", 10145);
    a.set("color", 0xff0000);
    assertEquals(7, a.rest.state.track);
    assertEquals(0xffaa55, a.rest.state.color);
    assertEquals(10145, a.draft.track);
    assertNull(a.rest.pending);
    assertTrue(a.rest.writes.isEmpty());
  }

  @Test
  public void presetRequiresAcknowledgmentAndCannotReplay() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink l = a.rest;
    l.state = RestPreset.load(a.mixes(), 1).state();
    for (String result : new String[] {null, "declined", "OK"}) {
      l.pending = "preset";
      l.pendingPreset = RestPreset.load(a.mixes(), 0);
      l.complete(result);
      assertEquals("OK".equals(result) ? 7 : 0, l.state.track);
      assertNull(l.pendingPreset);
    }
    l.pendingPreset = RestPreset.load(a.mixes(), 1);
    l.close();
    assertNull(l.pendingPreset);
  }

  private static android.bluetooth.BluetoothDevice device() {
    return android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        .getRemoteDevice("00:11:22:33:44:55");
  }

  private static void advance(int ms) {
    org.robolectric.shadows.ShadowLooper.idleMainLooper(
        ms, java.util.concurrent.TimeUnit.MILLISECONDS);
  }

  @Test
  public void briefStopKeepsLinkAndLongStopResumes() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink link = a.rest;
    link.connect(device());
    assertNotNull(link.gatt);
    android.bluetooth.BluetoothGatt original = link.gatt;
    link.h.removeCallbacks(link.timeout);
    link.pause();
    advance(30000);
    link.resume();
    assertSame(original, link.gatt);
    link.pause();
    advance(61000);
    assertNull(link.gatt);
    assertTrue(link.retrying);
    link.resume();
    assertNotNull(link.gatt);
    assertNotSame(original, link.gatt);
    link.close();
  }

  @Test
  public void retryClearsCommandsAndIgnoresStaleDisconnect() {
    RestLink link = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    link.connect(device());
    android.bluetooth.BluetoothGatt old = link.gatt;
    link.pending = "sound";
    link.writes.add(new byte[] {1});
    link.callbacks.onConnectionStateChange(old, 133, 0);
    advance(100);
    assertTrue(link.retrying);
    assertNull(link.pending);
    assertTrue(link.writes.isEmpty());
    advance(1500);
    assertNotNull(link.gatt);
    assertEquals(1, link.retries);
    link.callbacks.onConnectionStateChange(old, 8, 0);
    advance(100);
    assertFalse(link.retrying);
    assertTrue(link.lastDrop.contains("133"));
    link.lost("lost");
    link.close();
    advance(10000);
    assertNull(link.gatt);
    assertNull(link.target);
  }

  @Test
  public void boundedRetriesAndNoBackgroundRedial() {
    RestLink link = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    link.target = device();
    link.pause();
    link.lost("timeout");
    advance(5000);
    assertNull(link.gatt);
    link.resume();
    assertNotNull(link.gatt);
    for (int i = 1; i <= 3; i++) {
      link.lost("timeout");
      advance(1500 << (i - 1));
      assertEquals(i, link.retries);
    }
    link.lost("timeout");
    assertFalse(link.retrying);
    assertNull(link.target);
    assertNull(link.gatt);
    link.close();
  }

  @Test
  public void testButtonVisibleBeforeConnectionAndOnBothProtocols() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    String name = "Test light for 2 minutes";
    android.view.View button = a.root.findViewWithTag(name);
    assertNotNull(button);
    assertTrue(button.isShown());
    assertFalse(button.isEnabled());
    a.rest.state = new RestState();
    for (Rest2 protocol : new Rest2[] {null, new Rest2()}) {
      a.rest.second = protocol;
      a.render();
      button = a.root.findViewWithTag(name);
      assertTrue(button.isShown());
      assertTrue(button.isEnabled());
    }
    assertEquals("SCFFAA5530", a.rest.state.command("timed", 48));
  }

  @Test
  public void trialClockRunsBeyondTenSecondsWithoutWrites() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    a.rest.trial = new LightTrial(android.os.SystemClock.elapsedRealtime());
    a.render();
    assertTrue(a.report.getKeepScreenOn());
    org.robolectric.shadows.ShadowLooper.idleMainLooper(15, java.util.concurrent.TimeUnit.SECONDS);
    assertTrue(a.report.getText().toString().contains("15s elapsed"));
    assertTrue(a.rest.writes.isEmpty());
    org.robolectric.shadows.ShadowLooper.idleMainLooper(111, java.util.concurrent.TimeUnit.SECONDS);
    assertFalse(a.report.getKeepScreenOn());
    assertTrue(a.rest.writes.isEmpty());
  }

  @Test
  public void silentManualModeUsesFullStateEvenWhenAlreadyOn() throws Exception {
    RestState s = new RestState();
    s.on = true;
    s.track = 7;
    JSONObject cmd = Rest2.change(s, "power", 1).getJSONObject("state").getJSONObject("current");
    assertEquals("remote", cmd.getString("playing"));
    assertEquals(0, cmd.getInt("srId"));
    assertEquals(0, cmd.getInt("step"));
    JSONObject color = cmd.getJSONObject("color");
    assertFalse(color.has("duration"));
    assertFalse(color.has("until"));
    assertEquals(48 * 257, color.getInt("i"));
    assertEquals(19998, cmd.getJSONObject("sound").getInt("id"));
    assertEquals("indefinite", cmd.getJSONObject("sound").getString("until"));
    s.change("power", 1);
    assertEquals(0, s.track);
    s.change("power", 0);
    assertEquals(0, s.level);
  }

  @Test
  public void markedOffOverridesAcknowledgmentInEitherOrder() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink link = a.rest;
    link.second = new Rest2();
    for (boolean late : new boolean[] {false, true}) {
      link.state = new RestState();
      link.state.track = 7;
      link.trial = new LightTrial(android.os.SystemClock.elapsedRealtime());
      link.pending = "timed";
      link.pendingValue = 48;
      if (!late) link.complete("OK");
      link.markOff(link.trial.start + 3000);
      if (late) link.complete("OK");
      assertEquals("Off at 3s", link.trial.ended);
      assertEquals(0, link.state.level);
      assertEquals(7, link.state.track);
      assertTrue(link.state.on);
      assertTrue(link.writes.isEmpty());
    }
  }

  @Test
  public void timedTrialLeavesAudioAlone() throws Exception {
    RestState s = new RestState();
    s.on = true;
    s.track = 7;
    JSONObject current =
        Rest2.change(s, "timed", 48).getJSONObject("state").getJSONObject("current");
    assertEquals(1, current.length());
    JSONObject color = current.getJSONObject("color");
    assertEquals(120, color.getInt("duration"));
    assertEquals("duration", color.getString("until"));
    assertEquals(48 * 257, color.getInt("i"));
    s.change("timed", 48);
    assertEquals(7, s.track);
    assertEquals(48, s.level);
    assertEquals(0xffaa55, s.color);
    assertEquals(
        0,
        Rest2.change(s, "power", 0)
            .getJSONObject("state")
            .getJSONObject("current")
            .getJSONObject("color")
            .getInt("duration"));
  }

  @Test
  public void lateLightReportHasTimingAndNoRawData() throws Exception {
    LightTrial trial = new LightTrial(3000);
    trial.observe(new JSONObject().put("result", "OK"), 3100);
    JSONObject current =
        new JSONObject().put("color", new JSONObject().put("i", 0).put("duration", 10));
    trial.observe(new JSONObject().put("current", current).put("name", "private"), 13500);
    String summary = trial.summary(14000);
    assertTrue(summary.contains("Reply at 10s"));
    assertTrue(summary.contains("brightness 0%"));
    assertTrue(summary.contains("duration 10s"));
    assertFalse(summary.contains("private"));
    assertEquals(2, trial.replies);
  }

  @Test
  public void lightTimerIsIndependentOfAudio() throws Exception {
    RestState s = new RestState();
    s.color = 0xffaa55;
    s.level = 48;
    s.track = 7;
    for (boolean wasOn : new boolean[] {false, true}) {
      s.on = wasOn;
      for (String button : Arrays.asList("color", "light")) {
        int value = button.equals("color") ? 0xffaa55 : 80;
        Rest2 receiver = new Rest2();
        JSONObject result = null;
        for (byte[] packet : Rest2.packets(Rest2.change(s, button, value))) {
          assertNull(result);
          result = receiver.receive(packet);
        }
        JSONObject current = result.getJSONObject("state").getJSONObject("current");
        JSONObject color = current.getJSONObject("color");
        assertFalse(color.has("until"));
        assertFalse(color.has("duration"));
        if (wasOn && button.equals("light")) assertEquals(1, color.length());
        else {
          assertEquals(9999, color.getInt("id"));
          assertEquals(255 * 257, color.getInt("r"));
        }
        assertEquals((button.equals("light") ? 80 : 48) * 257, color.getInt("i"));
        if (!wasOn) assertEquals("remote", current.getString("playing"));
        assertFalse(current.has("sound"));
        if (wasOn) assertEquals(1, current.length());
      }
    }
    assertFalse(Rest2.color(0, 0).has("until"));
    assertEquals(7, s.track);
  }

  @Test
  public void rest2CommandsRoundTrip() throws Exception {
    assertTrue(Rest2.matches("RIOT\0"));
    assertTrue(Rest2.matches("HBREST2"));
    assertFalse(Rest2.matches("RIOT Plus"));
    RestState s = new RestState();
    s.color = 0x01ff00;
    s.level = 35;
    s.volume = 26;
    for (String c : Arrays.asList("volume", "light", "color", "sound", "power")) {
      JSONObject request = Rest2.change(s, c, c.equals("sound") ? 7 : c.equals("power") ? 0 : 50);
      Rest2 receiver = new Rest2();
      JSONObject got = null;
      for (byte[] p : Rest2.packets(request)) {
        assertNull(got);
        assertTrue(p.length <= 20);
        got = receiver.receive(p);
      }
      assertEquals(request.toString(), got.toString());
      JSONObject cur = got.getJSONObject("state").getJSONObject("current");
      if (c.equals("volume")) {
        assertFalse(cur.has("color"));
        assertEquals(12850, cur.getJSONObject("sound").getInt("v"));
      }
      if (c.equals("sound")) assertEquals(10139, cur.getJSONObject("sound").getInt("id"));
      if (c.equals("power")) assertEquals("none", cur.getString("playing"));
      if (c.equals("light")) assertEquals(12850, cur.getJSONObject("color").getInt("i"));
    }
    assertThrows(IllegalArgumentException.class, () -> Rest2.change(s, "unknown", 0));
    assertThrows(IllegalArgumentException.class, () -> Rest2.change(s, "sound", 250));
  }

  @Test
  public void feedbackIsValidated() {
    RestState s = RestState.read(new byte[] {84, 0, 0, 0, 0, 67, -1, 0, 0, 33, 83, 7, 26, 80, 1});
    assertTrue(s.on);
    assertEquals(26, s.volume);
    assertEquals(7, s.track);
    assertEquals("SCFF000080", s.command("light", 128));
    assertEquals("SV0A", s.command("volume", 10));
    assertNull(RestState.read(new byte[15]));
    assertNull(new Rest2().receive(new byte[] {1, 0, 0, -128, 123, 125}));
  }

  @Test
  public void disconnectedAndTimeout() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    assertNull(a.rest.gatt);
    a.set("volume", 44);
    assertNull(a.rest.state);
    assertNull(a.rest.pending);
    a.rest.state = new RestState();
    a.rest.pending = "light";
    a.rest.pendingValue = 42;
    a.rest.complete(null);
    assertEquals(0, a.rest.state.level);
    assertTrue(a.rest.message.contains("No confirmation"));
    a.rest.pending = "light";
    a.rest.complete("OK");
    assertEquals(42, a.rest.state.level);
  }

  @Test
  public void independentPresetTimers() throws Exception {
    for (int light : new int[] {0, 15})
      for (int sound : new int[] {0, 120}) {
        RestPreset p = new RestPreset("Rain", 0x123456, 80, 7, 30, light, sound);
        JSONObject cur = p.request().getJSONObject("state").getJSONObject("current");
        JSONObject c = cur.getJSONObject("color"), s = cur.getJSONObject("sound");
        assertEquals(light * 60, c.optInt("duration", 0));
        assertEquals(sound * 60, s.optInt("duration", 0));
        assertEquals(sound > 0 ? "duration" : "indefinite", s.getString("until"));
        assertEquals(light > 0, c.has("until"));
        assertEquals(30 * 257, s.getInt("v"));
      }
    assertThrows(IllegalArgumentException.class, () -> new RestPreset("X", 0, 0, 7, 20, 0, -1));
    JSONObject cur =
        new RestPreset("X", 0, 0, 7, 20, 30, 15)
            .request()
            .getJSONObject("state")
            .getJSONObject("current");
    assertFalse(cur.getJSONObject("color").has("duration"));
  }

  @Test
  public void stopClearsBothOutputs() throws Exception {
    JSONObject cur =
        Rest2.change(new RestState(), "power", 0).getJSONObject("state").getJSONObject("current");
    assertEquals(9998, cur.getJSONObject("color").getInt("id"));
    assertEquals(19998, cur.getJSONObject("sound").getInt("id"));
    for (String k : new String[] {"color", "sound"}) {
      assertEquals("indefinite", cur.getJSONObject(k).getString("until"));
      assertEquals(0, cur.getJSONObject(k).getInt("duration"));
    }
  }

  @Test
  public void pauseReportLeavesRoutineAndControlsIntact() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink l = a.rest;
    l.state = RestPreset.load(a.mixes(), 0).state();
    l.adjust = true;
    JSONObject pause = new JSONObject().put("current", new JSONObject().put("paused", true));
    l.observe(new JSONObject().put("state", pause));
    assertNull(l.lastPlayback);
    l.observe(deviceList(pause));
    assertTrue(l.lastPlayback.contains("Paused"));
    assertTrue(l.adjust);
    assertEquals(7, l.state.track);
    assertTrue(l.writes.isEmpty());
  }

  @Test
  public void newSlotsReuseGapsAndReadOldMixes() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    android.content.SharedPreferences prefs = a.mixes();
    prefs
        .edit()
        .clear()
        .putString("mix2", "{name:'Old',rgb:123,level:50,volume:30,track:7}")
        .commit();
    assertEquals(0, RestPreset.load(prefs, 2).lightMinutes);
    assertEquals(3, RestPreset.freeSlot(prefs));
    for (int i = 3; i < 12; i++)
      RestPreset.save(prefs, i, new RestPreset("Rain", 123, 70, 7, 30, 15, 60));
    assertEquals(-1, RestPreset.freeSlot(prefs));
    RestPreset.save(prefs, 4, null);
    assertEquals(4, RestPreset.freeSlot(prefs));
    a.editMix(11, RestPreset.load(prefs, 11));
    assertEquals(15, a.lightMinutes);
    assertEquals(60, a.soundMinutes);
    assertTrue(a.rest.writes.isEmpty());
    prefs.edit().clear().commit();
  }

  @Test
  public void fragmentedReportsDoNotAcknowledgeOrCrossSessions() throws Exception {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.state = new RestState();
    l.pending = "volume";
    JSONObject packet =
        deviceList(new JSONObject().put("srIds", new org.json.JSONArray("[57]")))
            .put("note", "☀ } \" {")
            .put("result", "OK");
    byte[] bytes = packet.toString().getBytes("UTF-8");
    for (byte b : bytes) l.receiveText(new byte[] {b});
    assertEquals(Collections.singleton(57L), l.reports.routines);
    assertEquals("volume", l.pending);
    l.receiveText(Arrays.copyOf(bytes, 12));
    l.close();
    l.receiveText(Arrays.copyOfRange(bytes, 12, bytes.length));
    assertTrue(l.reports.routines.isEmpty());
  }

  @Test
  public void staleAndExcessivelyNestedTextIsDiscarded() throws Exception {
    RestText stream = new RestText();
    List<JSONObject> messages = new ArrayList<>();
    stream.feed("{".getBytes(), 0, messages::add);
    stream.feed("}".getBytes(), 4000, messages::add);
    stream.feed(
        (new String(new char[65]).replace((char) 0, '{') + "{}\n").getBytes(), 4010, messages::add);
    assertTrue(messages.isEmpty());
    stream.feed("{}{}\r\n{}".getBytes(), 4020, messages::add);
    assertEquals(3, messages.size());
  }

  @Test
  public void snapshotCanReportPlaybackWithoutInventory() throws Exception {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.state = new RestState();
    assertFalse(
        l.snapshot(
            report(new JSONObject().put("playing", "routine").put("srId", 89))
                .toString()
                .getBytes("UTF-8")));
    assertTrue(l.adjust);
    assertEquals(89, l.reports.routine);
    assertFalse(l.reports.inventorySeen);
    assertTrue(l.writes.isEmpty());
  }

  @Test
  public void pinsAreExplicitDeviceScopedAndRemovable() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    android.content.SharedPreferences prefs = a.getSharedPreferences("testPins", 0);
    prefs.edit().clear().commit();
    RestReports r = new RestReports();
    r.loadPins(prefs, "A");
    r.inventory(deviceList(new JSONObject().put("button0", new org.json.JSONArray("[99,123]"))));
    r.togglePin(99);
    r.togglePin(100);
    RestReports next = new RestReports();
    next.loadPins(prefs, "B");
    assertTrue(next.routines.isEmpty());
    next.loadPins(prefs, "A");
    assertEquals(Collections.singleton(99L), next.routines);
    assertEquals(0, next.listed());
    assertFalse(next.inventorySeen);
    assertTrue(next.label(99).contains("earlier"));
    next.togglePin(99);
    assertThrows(IllegalArgumentException.class, () -> next.play(99));
    assertTrue(prefs.getAll().isEmpty());
    assertTrue(a.rest.writes.isEmpty());
  }

  @Test
  public void manualAudioStartsEvenIfLightIsOn() throws Exception {
    RestState state = new RestState();
    state.on = true;
    state.level = 48;
    state.volume = 26;
    Set<String> urls = new HashSet<>();
    for (int i = 1; i < Rest2.IDS.length; i++) {
      int track = Rest2.trackAt(i);
      JSONObject request = Rest2.change(state, "sound", track, false, true);
      Rest2 receiver = new Rest2();
      JSONObject reply = null;
      for (byte[] part : Rest2.packets(request)) reply = receiver.receive(part);
      JSONObject current = reply.getJSONObject("state").getJSONObject("current");
      assertEquals("remote", current.getString("playing"));
      assertFalse(current.getBoolean("paused"));
      assertEquals(1, current.getInt("step"));
      assertFalse(current.has("color"));
      JSONObject sound = current.getJSONObject("sound");
      assertEquals(Rest2.IDS[i], sound.getInt("id"));
      assertEquals(26 * 257, sound.getInt("v"));
      assertFalse(sound.getBoolean("mute"));
      String url = sound.getString("url");
      assertTrue(url.startsWith("https://") && url.endsWith(".wav"));
      assertTrue(urls.add(url));
      RestPreset preset = new RestPreset("Mix", 0xffaa55, 48, track, 26);
      assertEquals(
          url,
          preset
              .request(true)
              .getJSONObject("state")
              .getJSONObject("current")
              .getJSONObject("sound")
              .getString("url"));
      assertFalse(preset.request(false).toString().contains("url"));
      assertFalse(Rest2.change(state, "sound", track, false, false).toString().contains("url"));
    }
    assertEquals(19, urls.size());
    assertFalse(Rest2.change(state, "sound", 0, false, true).toString().contains("url"));
  }

  @Test
  public void wheelCommitsOnlyOnReleaseAndCancelsSafely() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    List<Integer> colors = new ArrayList<>();
    ColorWheel wheel = new ColorWheel(a, 0x00ff00, colors::add);
    a.root.addView(wheel);
    wheel.layout(0, 0, 400, 400);
    for (int action : new int[] {0, 2, 3}) {
      wheel.onTouchEvent(android.view.MotionEvent.obtain(0, 1, action, 200, 200, 0));
    }
    assertTrue(colors.isEmpty());
    assertEquals(0x00ff00, wheel.rgb());
    for (int action : new int[] {0, 2, 1})
      wheel.onTouchEvent(android.view.MotionEvent.obtain(0, 1, action, 200, 200, 0));
    assertEquals(Collections.singletonList(0xffffff), colors);
    for (int action : new int[] {0, 2, 1})
      wheel.onTouchEvent(
          android.view.MotionEvent.obtain(0, 1, action, action == 0 ? 200 : 399, 200, 0));
    assertEquals(Integer.valueOf(0xff0000), colors.get(1));
    assertEquals(2, colors.size());
  }

  private JSONObject playingStep() throws Exception {
    return new JSONObject()
        .put("playing", "routine")
        .put("srId", 71)
        .put("step", 2)
        .put("color", Rest2.color(0xffaa55, 48))
        .put("sound", new JSONObject().put("v", 26 * 257).put("id", 10139));
  }

  @Test
  public void snapshotsRequireCoherentDeviceReadings() throws Exception {
    RestReports r = new RestReports();
    assertFalse(
        r.accept(
            new JSONObject().put("state", new JSONObject().put("current", playingStep())), null));
    assertNull(r.active);
    JSONObject missing = playingStep();
    missing.getJSONObject("color").remove("i");
    r.accept(report(missing), new RestState());
    assertTrue(r.snapshots.isEmpty());
    r.accept(report(playingStep()), new RestState());
    RestStep s = r.active;
    assertEquals(2, s.step);
    assertEquals(71L, s.id);
    assertEquals(7, s.mix.track);
    assertEquals(26, s.mix.volume);
    assertEquals(48, s.mix.level);
    assertEquals(0xffaa55, s.mix.color);
    r.accept(report(new JSONObject().put("sound", new JSONObject().put("v", 0))), null);
    assertNull(r.active);
    assertSame(s, r.snapshots.get(71L));
    JSONObject unknown = playingStep();
    unknown.getJSONObject("sound").put("id", 7777);
    r.accept(report(unknown), null);
    assertNull(r.active);
    r.accept(report(playingStep().put("paused", true)), null);
    assertNull(r.active);
  }

  @Test
  public void editsOnlyChangeRequestedChannels() throws Exception {
    RestStep s = RestStep.read(playingStep(), 71);
    RestState draft = s.mix.state();
    draft.volume = 15;
    JSONObject c =
        s.changes(RestPreset.from("Copy", draft), true)
            .getJSONObject("state")
            .getJSONObject("current");
    assertEquals(1, c.length());
    assertEquals(1, c.getJSONObject("sound").length());
    assertEquals(15 * 257, c.getJSONObject("sound").getInt("v"));
    draft.level = 100;
    draft.track = 10145;
    c =
        s.changes(RestPreset.from("Copy", draft), false)
            .getJSONObject("state")
            .getJSONObject("current");
    assertEquals(2, c.length());
    assertEquals(1, c.getJSONObject("color").length());
    assertEquals(10145, c.getJSONObject("sound").getInt("id"));
    for (String k : new String[] {"url", "until", "duration"})
      assertFalse(c.getJSONObject("sound").has(k));
    assertThrows(IllegalArgumentException.class, () -> s.changes(s.mix, true));
  }

  @Test
  public void editingCannotReplayAfterRoutineChangesOrDisconnects() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink l = a.rest;
    l.connect(device());
    l.busy = false;
    l.second = new Rest2();
    l.state = new RestState();
    l.observe(report(playingStep()));
    RestReports session = l.reports;
    RestStep base = session.active;
    assertTrue(l.canEdit(session, base));
    a.editReported(base);
    a.set("sound", 10145);
    assertEquals(7, l.state.track);
    assertEquals(10145, a.draft.track);
    RestPreset edited = RestPreset.from("Edited", a.draft);
    l.observe(report(playingStep().put("step", 3)));
    assertFalse(l.editCurrent(session, base, edited));
    assertTrue(l.writes.isEmpty());
    l.observe(report(playingStep()));
    l.close();
    assertTrue(l.reports.snapshots.isEmpty());
    assertFalse(l.editCurrent(session, base, edited));
    assertNull(l.pending);
  }

  private JSONObject catalog() throws Exception {
    return new JSONObject(
        "{controls:{button_0:[983012,51]},routines:[{id:983012,steps:[{color:{id:2,i:16384,series:[{r:65535,g:0,b:0,w:0}]},sound:{id:10146,v:3277,url:'private'}},{color:{series:[]},sound:{id:7777}}]}]}");
  }

  @Test
  public void deviceCatalogIsSeparateFromPlayback() throws Exception {
    RestLink link = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    link.second = new Rest2();
    link.state = new RestState();
    for (byte[] b : Rest2.packets(deviceList(catalog()))) link.receiveJson(b);
    RestReports r = link.reports;
    assertEquals("Ring 1 · Routine 983012", r.label(983012));
    assertEquals(2, r.listed());
    assertEquals(2, r.library.steps);
    assertEquals(1, r.library.readable);
    RestPreset p = r.library.routines.get(983012L).get(0);
    assertEquals(0xff0000, p.color);
    assertEquals(128, p.level);
    assertEquals(26, p.volume);
    assertEquals(10146, p.track);
    assertNull(r.library.routines.get(983012L).get(1));
    assertNull(r.active);
    assertFalse(link.state.on);
    assertTrue(link.writes.isEmpty());
    String report = link.presetReport();
    assertTrue(report.contains("Readable steps 1/2"));
    assertFalse(report.contains("private"));
    assertFalse(report.contains("983012"));
    link.close();
    assertEquals(0, link.reports.library.steps);
  }

  @Test
  public void catalogRejectsEchoesAndInvalidReplacements() throws Exception {
    RestReports r = new RestReports();
    assertFalse(
        r.inventory(new JSONObject().put("state", new JSONObject().put("desired", catalog()))));
    assertEquals(0, r.listed());
    assertTrue(r.inventory(deviceList(catalog())));
    assertFalse(r.inventory(deviceList(new JSONObject("{routines:[{id:5,steps:[]}]}"))));
    assertEquals(1, r.library.readable);
    assertTrue(r.inventory(deviceList(new JSONObject("{controls:{button_0:[]},routines:[]}"))));
    assertEquals(0, r.listed());
    assertEquals(0, r.library.readable);
  }

  @Test
  public void resultOnlyIsNotAPreset() throws Exception {
    RestLink link = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    assertFalse(link.snapshot("{result:'OK'}".getBytes("UTF-8")));
    assertFalse(link.snapshot(new byte[] {1, 2, 3}));
    assertEquals(1, link.reports.acknowledgments);
    assertEquals(2, link.directReads);
    assertEquals(1, link.unparsedReads);
    assertEquals(0, link.reports.reported);
    assertFalse(link.reports.inventorySeen);
    assertNull(link.reports.active);
  }

  @Test
  public void verifiedRestSurvivesSeveralMinutesAndReleasesWhenAway() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink l = a.rest;
    l.connect(device());
    l.h.removeCallbacks(l.timeout);
    l.second = new Rest2();
    l.state = new RestState();
    l.busy = false;
    l.ready();
    android.bluetooth.BluetoothGatt current = l.gatt;
    l.pause();
    advance(5 * 60000);
    l.resume();
    assertSame(current, l.gatt);
    l.pause();
    advance(RestLink.HOLD_MS - 1);
    assertSame(current, l.gatt);
    advance(2);
    assertNull(l.gatt);
    assertTrue(l.retrying);
    assertTrue(l.writes.isEmpty());
    l.resume();
    assertNotNull(l.gatt);
    assertNotSame(current, l.gatt);
    assertNull(l.pending);
    l.close();
    l.forget(device().getAddress());
  }

  @Test
  public void shortcutRequiresVerifiedLinkAndCanBeForgotten() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink l = a.rest;
    l.forget(device().getAddress());
    l.connect(device());
    assertNull(l.lastAddress());
    l.ready();
    assertNull(l.lastAddress());
    l.second = new Rest2();
    l.ready();
    l.close();
    HatchActivity b = Robolectric.buildActivity(HatchActivity.class).setup().get();
    assertEquals(device().getAddress(), b.rest.lastAddress());
    assertNull(b.rest.gatt);
    assertNull(b.rest.target);
    b.rest.forget(device().getAddress());
    assertNull(l.lastAddress());
  }

  private RestLink returnLink(HatchActivity a) {
    RestLink link = a.rest;
    link.connect(device());
    link.h.removeCallbacks(link.timeout);
    link.second = new Rest2();
    link.state = new RestState();
    link.busy = false;
    link.ready();
    RestSession.enable(link);
    assertSame(link, RestSession.current);
    return link;
  }

  @Test
  public void leavingForHoursWaitsForSameRestWithoutReplaying() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink link = returnLink(a);
    try {
      android.bluetooth.BluetoothGatt original = link.gatt;
      link.pause();
      advance(16 * 60000);
      assertSame(original, link.gatt);
      link.pending = "sound";
      link.writes.add(new byte[] {1});
      link.callbacks.onConnectionStateChange(original, 8, 0);
      advance(1600);
      assertTrue(link.awaitingRange);
      assertNotNull(link.gatt);
      android.bluetooth.BluetoothGatt waiting = link.gatt;
      assertNotSame(original, waiting);
      advance(3 * 60 * 60000);
      assertSame(waiting, link.gatt);
      assertEquals(device(), link.target);
      assertFalse(link.h.hasCallbacks(link.timeout));
      assertNull(link.pending);
      assertTrue(link.writes.isEmpty());
      link.callbacks.onConnectionStateChange(original, 0, 2);
      advance(10);
      assertTrue(link.awaitingRange);
      link.callbacks.onConnectionStateChange(waiting, 0, 2);
      advance(10);
      assertFalse(link.awaitingRange);
      assertNull(link.state);
      assertTrue(link.writes.isEmpty());
    } finally {
      link.close();
    }
    assertNull(RestSession.current);
  }

  @Test
  public void reopeningSharesConnectionAndNotificationStopsIt() {
    org.robolectric.android.controller.ActivityController<HatchActivity> c =
        Robolectric.buildActivity(HatchActivity.class).setup();
    RestLink link = returnLink(c.get());
    try {
      android.bluetooth.BluetoothGatt original = link.gatt;
      RestSession svc = Robolectric.buildService(RestSession.class).create().get();
      svc.onStartCommand(new android.content.Intent(), 0, 1);
      assertSame(link, RestSession.current);
      c.get().finish();
      c.pause().stop().destroy();
      assertNull(link.screen);
      assertSame(original, link.gatt);
      HatchActivity b = Robolectric.buildActivity(HatchActivity.class).setup().get();
      assertSame(link, b.rest);
      assertSame(original, b.rest.gatt);
      link.lost("out of range");
      svc.onStartCommand(new android.content.Intent("com.fanpilot.hatch.DISCONNECT"), 0, 2);
      advance(90000);
      assertNull(link.target);
      assertNull(link.gatt);
      assertNull(RestSession.current);
    } finally {
      link.close();
    }
  }

  @Test
  public void returnModeRequiresConnectedSecondGen() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestSession.enable(a.rest);
    assertNull(RestSession.current);
    a.rest.connect(device());
    RestSession.enable(a.rest);
    assertNull(RestSession.current);
    a.rest.close();
  }

  @Test
  public void legacyAndNewRestSavedTogetherAfterRestart() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    android.content.SharedPreferences p = a.getSharedPreferences("lastRest", 0);
    String x = device().getAddress(), y = "00:11:22:33:44:66";
    p.edit().clear().putString("address", x).commit();
    RestLink l = a.rest;
    assertEquals(Collections.singletonList(x), l.savedDevices());
    l.configure(x, " Nursery ", true);
    l.connect(android.bluetooth.BluetoothAdapter.getDefaultAdapter().getRemoteDevice(y));
    assertFalse(l.savedDevices().contains(y));
    l.state = new RestState();
    l.ready();
    l.ready();
    l.close();
    assertEquals(Arrays.asList(y, x), l.savedDevices());
    l.configure(y, "Kids bedroom", false);
    assertEquals(x, l.preferred());
    l.configure(y, "Kids bedroom", true);
    assertEquals(y, l.preferred());
    l.forget(y);
    assertNull(l.preferred());
    assertEquals("Nursery", l.deviceLabel(x));
    assertFalse(l.deviceLabel(y).contains("Kids"));
    RestLink next = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    assertEquals(Collections.singletonList(x), next.savedDevices());
    assertEquals("Nursery", next.deviceLabel(x));
    assertNull(next.gatt);
    p.edit().clear().commit();
  }

  @Test
  public void preferredRestConnectsOnceWithoutScanning() {
    android.app.Application app = RuntimeEnvironment.getApplication();
    org.robolectric.Shadows.shadowOf(app)
        .grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT);
    org.robolectric.Shadows.shadowOf(android.bluetooth.BluetoothAdapter.getDefaultAdapter())
        .setEnabled(true);
    String x = device().getAddress();
    android.content.SharedPreferences prefs = app.getSharedPreferences("lastRest", 0);
    prefs.edit().clear().putString("address", x).putString("preferred", x).commit();
    org.robolectric.android.controller.ActivityController<HatchActivity> c =
        Robolectric.buildActivity(HatchActivity.class).setup();
    RestLink link = c.get().rest;
    assertEquals(device(), link.target);
    assertNotNull(link.gatt);
    assertNull(link.scan);
    assertTrue(link.writes.isEmpty());
    assertNull(link.pending);
    link.close();
    c.pause().stop().restart().start().resume();
    assertNull(link.gatt);
    assertNull(link.target);
    prefs.edit().clear().commit();
  }

  @Test
  public void startupSwitchIsVisibleWithoutEditAndWhileConnected() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink l = a.rest;
    String address = device().getAddress(),
        startup = "Connect when plugin opens",
        back = "Reconnect on return";
    l.connect(device());
    l.h.removeCallbacks(l.timeout);
    l.second = new Rest2();
    l.state = new RestState();
    l.busy = false;
    l.ready();
    l.configure(address, "Nursery", false);
    android.widget.Switch launch = a.root.findViewWithTag(startup);
    assertTrue(launch.isShown());
    assertTrue(a.root.findViewWithTag(back).isShown());
    android.bluetooth.BluetoothGatt existing = l.gatt;
    launch.performClick();
    assertEquals(address, l.preferred());
    assertSame(existing, l.gatt);
    assertEquals("Nursery", l.deviceLabel(address));
    assertTrue(l.writes.isEmpty());
    l.close();
    a.render();
    launch = a.root.findViewWithTag(startup);
    assertTrue(launch.isShown());
    assertTrue(launch.isChecked());
    assertNull(a.root.findViewWithTag(back));
    launch.performClick();
    assertNull(l.preferred());
    assertNull(l.gatt);
    l.forget(address);
  }

  @Test
  public void logHidesPrivateFields() throws Exception {
    JSONObject request = new RestPreset("Private", 0xffaa55, 48, 7, 26).request(true);
    String tx = RestLog.summary(request);
    assertTrue(tx, tx.contains("sound.id=10139"));
    assertTrue(tx, tx.contains("sound.v=6682"));
    assertTrue(tx, tx.contains("color.i=12336"));
    assertFalse(tx.contains("http"));
    assertFalse(tx.contains("Private"));
    JSONObject current =
        new JSONObject()
            .put("srId", 7777777)
            .put("playing", "routine")
            .put("sound", new JSONObject().put("url", "private").put("v", "private"));
    String rx =
        RestLog.summary(
            deviceList(new JSONObject().put("current", current))
                .put("result", "private")
                .put("wifiStatus", "private"));
    assertTrue(rx.contains("playing=routine"));
    assertFalse(rx.contains("private"));
    assertFalse(rx.contains("7777777"));
  }

  @Test
  public void clipboardHasRecentEventsAcrossSessions() {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLog log = a.rest.log;
    log.clear();
    for (int i = 0; i < 105; i++) log.add("event-" + i + "!");
    log.enable(false);
    log.add("ignored");
    String history = new RestLog(a).report();
    assertEquals(101, history.split("\n").length);
    assertFalse(history.contains("event-4!"));
    assertFalse(history.contains("ignored"));
    assertTrue(history.contains("event-5!"));
    a.root.findViewWithTag("Copy log").performClick();
    String copied =
        a.getSystemService(android.content.ClipboardManager.class)
            .getPrimaryClip()
            .getItemAt(0)
            .getText()
            .toString();
    assertTrue(copied.contains("event-104!"));
    log.clear();
    assertFalse(new RestLog(a).report().contains("event-"));
    log.enable(true);
  }

  @Test
  public void commandAndReplyHistory() throws Exception {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.connect(device());
    l.h.removeCallbacks(l.timeout);
    l.second = new Rest2();
    l.state = new RestState();
    l.state.volume = 26;
    l.busy = true;
    l.tx = new android.bluetooth.BluetoothGattCharacteristic(Rest2.WRITE, 8, 0);
    l.pending = "sound";
    l.pendingValue = 7;
    l.command = "#1 ";
    l.sentLast = true;
    l.parts = 1;
    l.callbacks.onCharacteristicWrite(l.gatt, l.tx, 0);
    advance(20);
    for (byte[] p : Rest2.packets(new JSONObject().put("result", "OK"))) l.receiveJson(p);
    l.pending = "volume";
    l.command = "#2 ";
    l.reply = null;
    l.busy = true;
    l.callbacks.onCharacteristicWrite(l.gatt, l.tx, 0);
    advance(2200);
    String history = l.logReport();
    assertTrue(history, history.contains("#1 Android write status=0"));
    assertTrue(history, history.contains("#1 RX JSON · result=OK"));
    assertTrue(history, history.contains("#1 Acknowledged"));
    assertTrue(history, history.contains("#2 No reply in 2s"));
    l.write("sound", 7);
    assertTrue(l.logReport(), l.logReport().contains("TX queued"));
    assertTrue(l.logReport().contains("sound.id=10139"));
    l.close();
  }

  @Test
  public void writeFailureIsNotAcknowledged() {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.connect(device());
    l.tx = new android.bluetooth.BluetoothGattCharacteristic(Rest2.WRITE, 8, 0);
    l.command = "#3 ";
    l.pending = "volume";
    l.busy = true;
    l.callbacks.onCharacteristicWrite(l.gatt, l.tx, 133);
    advance(20);
    assertTrue(l.logReport().contains("#3 Android write status=133"));
    assertFalse(l.logReport().contains("Acknowledged"));
  }

  @Test
  public void otherMessagesPrivatePreviewAndSafeClipboard() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    RestLink link = a.rest;
    link.second = new Rest2();
    for (JSONObject obj :
        Arrays.asList(
            new JSONObject().put("result", "OK"),
            report(new JSONObject()),
            new JSONObject()
                .put("wifiStatus", new JSONObject().put("ssid", "PrivateName"))
                .put("PrivateKey", "PrivateValue"))) {
      for (byte[] packet : Rest2.packets(obj)) link.receiveJson(packet);
    }
    assertEquals(1, link.reports.other);
    assertEquals(1, link.messages.recent.size());
    a.root.findViewWithTag("View log").performClick();
    assertNull(a.root.findViewWithTag("Message preview"));
    a.root.findViewWithTag("Other messages").performClick();
    android.widget.TextView preview = a.root.findViewWithTag("Message preview");
    assertTrue(preview.getText().toString().contains("PrivateName"));
    assertTrue(link.logReport().contains("Other · wifiStatus=object"));
    assertFalse(link.logReport().contains("Private"));
    link.messages.clear();
    link.log.enable(false);
    link.incoming(new JSONObject().put("x", true), "Text");
    assertTrue(link.messages.recent.isEmpty());
    link.log.enable(true);
  }

  @Test
  public void limitedMessageHistory() throws Exception {
    RestMessages m = new RestMessages();
    for (int n = 0; n < 31; n++) m.capture(new JSONObject().put("counter", n), "JSON");
    assertEquals(30, m.recent.size());
    assertTrue(m.recent.getFirst().startsWith("#31 "));
    assertTrue(m.recent.getLast().startsWith("#2 "));
  }

  @Test
  public void brightnessRestoresColorAndLeavesAudioAlone() throws Exception {
    RestState s = new RestState();
    s.track = 7;
    s.on = true;
    s.color = 0x225588;
    for (int n : new int[] {0, 200}) {
      JSONObject current =
          Rest2.change(s, "light", n).getJSONObject("state").getJSONObject("current");
      assertEquals(1, current.length());
      JSONObject color = current.getJSONObject("color");
      assertEquals(n == 0 ? 9998 : 9999, color.getInt("id"));
      assertEquals(n == 0 ? 0 : 0x88 * 257, color.getInt("b"));
      s.change("light", n);
      assertTrue(s.on);
    }
    JSONObject color =
        Rest2.change(s, "color", 0x33ff66)
            .getJSONObject("state")
            .getJSONObject("current")
            .getJSONObject("color");
    assertEquals(200 * 257, color.getInt("i"));
    assertEquals(0x33 * 257, color.getInt("r"));
  }

  @Test
  public void sixShadowDeltasNeverConfirmPlayback() throws Exception {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.second = new Rest2();
    l.state = new RestState();
    l.pending = "light";
    l.sentLast = true;
    l.busy = true;
    JSONObject status =
        new JSONObject()
            .put(
                "iotStatus",
                new JSONObject().put("status", "SHADOW_GOT_DELTA").put("name", "private"));
    for (int i = 0; i < 6; i++) for (byte[] packet : Rest2.packets(status)) l.receiveJson(packet);
    assertEquals(6, l.reports.shadowDeltas);
    assertEquals(6, l.reports.other);
    assertEquals(0, l.reports.count);
    assertEquals(0, l.reports.reported);
    assertFalse(l.state.on);
    assertNull(l.reply);
    assertTrue(l.logReport().contains("iotStatus=SHADOW_GOT_DELTA"));
    assertFalse(l.logReport().contains("private"));
    for (byte[] packet : Rest2.packets(status.put("result", "OK"))) l.receiveJson(packet);
    assertNull(l.reply);
    l.close();
  }

  @Test
  public void selectedLightStartsManualPlaybackWithSilence() throws Exception {
    RestState s = new RestState();
    s.color = 0x2f74ff;
    s.level = 202;
    s.track = 7;
    s.volume = 26;
    RestPreset solo = RestPreset.lightOnly(s);
    JSONObject current = solo.request().getJSONObject("state").getJSONObject("current");
    assertEquals("remote", current.getString("playing"));
    assertEquals(Rest2.soundId(0), current.getJSONObject("sound").getInt("id"));
    assertEquals(202 * 257, current.getJSONObject("color").getInt("i"));
    assertEquals(47 * 257, current.getJSONObject("color").getInt("r"));
    assertFalse(current.getJSONObject("color").has("duration"));
    assertEquals(7, s.track);
  }

  private RestLink activeSolo() {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.connect(device());
    l.h.removeCallbacks(l.timeout);
    l.second = new Rest2();
    l.state = new RestState();
    l.tx = new android.bluetooth.BluetoothGattCharacteristic(Rest2.WRITE, 8, 0);
    l.pending = "solo";
    l.pendingPreset = new RestPreset("Light only", 0xffaa55, 48, 0, 26);
    l.soloMode = true;
    l.complete("OK");
    return l;
  }

  @Test
  public void soloCombinesQuickEditsAndSendsOneFullPlayback() {
    RestLink l = activeSolo();
    l.write("color", 0x123456);
    l.write("light", 193);
    l.write("color", 0x4448ff);
    assertEquals(193, l.queuedLight.level);
    assertEquals(0x4448ff, l.queuedLight.color);
    assertEquals(48, l.state.level);
    advance(1800);
    assertFalse(l.logReport().contains("TX queued"));
    advance(500);
    String history = l.logReport();
    assertTrue(history, history.contains("playing=remote"));
    assertTrue(history, history.contains("color.i=49601"));
    assertTrue(history, history.contains("color.r=17476"));
    assertTrue(history, history.contains("sound.id=19998"));
    assertEquals(history.indexOf("TX queued"), history.lastIndexOf("TX queued"));
    l.close();
  }

  @Test
  public void soloCancelPreventsDelayedRestarts() throws Exception {
    for (int n = 0; n < 4; n++) {
      RestLink l = activeSolo();
      l.log.clear();
      l.write("light", 70);
      assertNotNull(l.queuedLight);
      if (n == 0) l.pause();
      if (n == 1) l.close();
      if (n == 2) l.exitSolo();
      if (n == 3) l.observe(report(new JSONObject().put("playing", "routine").put("srId", 71)));
      advance(2500);
      assertFalse(l.soloMode);
      assertNull(l.queuedLight);
      assertFalse(l.logReport().contains("TX queued"));
      l.close();
    }
  }

  @Test
  public void soloOffNeverRestarts() {
    RestLink l = activeSolo();
    l.write("light", 70);
    l.write("light", 0);
    advance(2600);
    assertFalse(l.soloMode);
    assertNull(l.queuedLight);
    assertTrue(l.logReport().contains("playing=none"));
    assertFalse(l.logReport().contains("playing=remote"));
    l.close();
  }

  @Test
  public void softwareVersionIsLocalAndClearedOnDisconnect() {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.second = new Rest2();
    assertEquals("00002a28-0000-1000-8000-00805f9b34fb", Rest2.SOFTWARE.toString());
    l.acceptRevision(Rest2.FIRMWARE, "FW-3.45".getBytes(), 0);
    l.acceptRevision(Rest2.SOFTWARE, "SW-9.8.7".getBytes(), 0);
    l.acceptRevision(Rest2.HARDWARE, "HW-5".getBytes(), 5);
    assertTrue(l.versionReport(true).contains("Software · SW-9.8.7"));
    assertTrue(l.versionReport(true).contains("Firmware · FW-3.45"));
    assertTrue(l.versionReport(true).contains("Hardware · Read failed (5)"));
    assertFalse(l.logReport().contains("SW-9.8.7"));
    assertFalse(l.logReport().contains("FW-3.45"));
    assertTrue(l.logReport().contains("Software · Available on phone"));
    l.acceptRevision(Rest2.SOFTWARE, "bad\nvalue".getBytes(), 0);
    assertTrue(l.versionReport(true).contains("Unrecognized format"));
    l.close();
    assertFalse(l.versionReport(true).contains("FW-3.45"));
    assertEquals(0, l.nextRevision);
  }

  @Test
  public void sevenResultsDoNotImplyPlayback() throws Exception {
    RestLink l = Robolectric.buildActivity(HatchActivity.class).setup().get().rest;
    l.second = new Rest2();
    l.state = new RestPreset("Test", 0x774422, 74, 7, 26).state();
    for (int i = 0; i < 7; i++)
      for (byte[] packet : Rest2.packets(new JSONObject().put("result", "OK")))
        l.receiveJson(packet);
    assertTrue(l.presetCounts().contains("Result replies · 7 · OK 7 · Non-OK 0"));
    assertEquals(0, l.reports.shadowDeltas);
    assertEquals(0, l.reports.count);
    assertEquals(74, l.state.level);
    assertThrows(IllegalArgumentException.class, () -> Rest2.change(l.state, "nightlight", 1));
    l.observe(new JSONObject().put("result", "ERROR"));
    assertTrue(l.presetCounts().contains("Result replies · 8 · OK 7 · Non-OK 1"));
    l.close();
    assertEquals(0, l.reports.resultReplies);
  }

  private JSONObject wifiState() throws Exception {
    return new JSONObject(
        "{name:'hatch-aabbcc',fw:'2026.12.71',rev:9,light:{on:true,b:38,rgbw:[255,88,31,0],effect:'none'},sound:{state:'playing',uri:'hatch-library:///Sleep_Sounds/Rain.wav',vol:16,loop:true}}");
  }

  @Test
  public void acceptsOnlyLocalWifiHosts() {
    for (String host :
        new String[] {
          "8.8.8.8",
          "0.0.0.0",
          "172.32.0.2",
          "localhost",
          "127.0.0.1",
          "10.0.0.256",
          "192.168.1.1:80",
          "https://example.org",
          "hatch.local@evil.org",
          "10.0.00.4",
          "10.0.0.1/x",
          "10.0.0.1?key=xx"
        }) assertNull(host, HatchLan.host(host));
    assertEquals("hatch-aabbcc.local", HatchLan.host("http://Hatch-aabbcc.local/"));
    assertEquals("192.168.1.90", HatchLan.host("192.168.1.90"));
    assertEquals("172.31.4.9", HatchLan.host("172.31.4.9"));
  }

  @Test
  public void touchRingSaveGuardsRevisionAndPlans() throws Exception {
    JSONObject state = wifiState(),
        items = new JSONObject("{rev:9,ring:[{name:'Test'},{name:'Morning',plan:{extra:[]}}]}");
    JSONObject add = HatchLan.save(state, items, -1, "Reading");
    assertFalse(add.has("i"));
    assertEquals("ring_save", add.getString("op"));
    JSONObject replace = HatchLan.save(state, items, 0, "Quiet");
    assertEquals(0, replace.getInt("i"));
    assertEquals(9, replace.getInt("rev"));
    JSONObject step = replace.getJSONObject("step");
    assertEquals("hatch-library:///Sleep_Sounds/Rain.wav", step.getString("uri"));
    assertEquals(38, step.getInt("b"));
    assertEquals(88, step.getJSONArray("rgbw").getInt(1));
    assertThrows(org.json.JSONException.class, () -> HatchLan.save(state, items, 1, "No"));
    items.put("rev", 10);
    assertThrows(org.json.JSONException.class, () -> HatchLan.save(state, items, 0, "No"));
  }

  static class LanReply extends java.net.HttpURLConnection {
    final String payload;
    final java.io.ByteArrayOutputStream sent = new java.io.ByteArrayOutputStream();

    LanReply(int status, String json) throws Exception {
      super(new java.net.URL("http://192.168.1.2/"));
      responseCode = status;
      payload = json;
    }

    public void connect() {}

    public void disconnect() {}

    public boolean usingProxy() {
      return false;
    }

    public int getResponseCode() {
      return responseCode;
    }

    public java.io.OutputStream getOutputStream() {
      return sent;
    }

    public java.io.InputStream getInputStream() {
      return new java.io.ByteArrayInputStream(
          payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
  }

  @Test
  public void wifiReadsWritesAndRefusesStaleSaveWithoutRetry() throws Exception {
    LanReply challenge = new LanReply(401, ""),
        state = new LanReply(200, wifiState().toString()),
        ack = new LanReply(200, "{ok:true}"),
        conflict = new LanReply(409, "{}");
    ArrayDeque<LanReply> replies = new ArrayDeque<>(Arrays.asList(challenge, state, ack, conflict));
    List<String> paths = new ArrayList<>();
    HatchLan lan =
        new HatchLan(
            path -> {
              paths.add(path);
              return replies.remove();
            },
            "testpass");
    assertEquals(38, lan.state().getJSONObject("light").getInt("b"));
    assertFalse(challenge.getInstanceFollowRedirects());
    assertNull(challenge.getRequestProperty("Authorization"));
    assertTrue(state.getRequestProperty("Authorization").startsWith("Basic "));
    lan.call("/api/do", HatchLan.light(0x3456ef, false));
    assertEquals("POST", ack.getRequestMethod());
    assertEquals("application/json", ack.getRequestProperty("Content-Type"));
    assertEquals(
        "[52,86,239,0]",
        new JSONObject(ack.sent.toString("UTF-8")).getJSONArray("rgbw").toString());
    assertThrows(
        HatchLan.Failure.class, () -> lan.call("/api/do", HatchLan.json("op", "ring_save")));
    assertEquals(Arrays.asList("/api/state", "/api/state", "/api/do", "/api/do"), paths);
  }

  @Test
  public void wifiModeDoesNotLeakIntoStockBluetooth() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    a.root.findViewWithTag("Community Wi-Fi").performClick();
    assertTrue(a.lan.active);
    assertNull(a.rest.gatt);
    a.lan.state = wifiState();
    a.lan.password = "private";
    a.lan.items = new JSONObject("{rev:9,ring:[]}");
    a.render();
    String before = a.lan.signature();
    a.lan.state.getJSONObject("light").put("b", 71);
    assertNotEquals(before, a.lan.signature());
    assertFalse(a.lan.report().contains("private"));
    a.lan.running = true;
    a.lan.send(HatchLan.light(0, true));
    a.lan.ui.postDelayed(a.lan.poll, 2000);
    a.lan.select(false);
    assertNull(a.lan.state);
    assertFalse(a.lan.ui.hasCallbacks(a.lan.poll));
    assertTrue(a.lan.pending.isEmpty());
    assertEquals("", a.lan.password);
  }

  @Test
  public void wifiFavoriteEditPreservesUntouchedFields() throws Exception {
    JSONObject state = wifiState();
    JSONObject old =
        new JSONObject(
            "{name:'Original',rgbw:[0,0,0,255],on:true,b:22,clock:17,vol:14,loop:false,uri:'hatch-library:///Sleep_Sounds/Ocean.wav',effect:'candle'}");
    JSONObject list = HatchLan.json("rev", 9, "ring", new org.json.JSONArray().put(old));
    JSONObject draft = HatchLan.draft(state, old, -1, 42, old.getString("uri"), 16);
    JSONObject step = HatchLan.save(draft, list, 0, "Renamed").getJSONObject("step");
    assertEquals(42, step.getInt("b"));
    assertEquals(17, step.getInt("clock"));
    assertEquals("candle", step.getString("effect"));
    assertFalse(step.getBoolean("loop"));
    assertEquals(255, step.getJSONArray("rgbw").getInt(3));
    assertEquals(22, old.getInt("b"));
    assertEquals(
        "none",
        HatchLan.draft(state, old, 0xff22aa, 41, "", 16)
            .getJSONObject("light")
            .getString("effect"));
  }

  @Test
  public void communityPageRefreshesAfterChange() throws Exception {
    HatchActivity a = Robolectric.buildActivity(HatchActivity.class).setup().get();
    LanPage page = a.lan;
    page.select(true);
    page.address = "192.168.0.10";
    JSONObject initial = wifiState();
    page.state = initial;
    JSONObject changed = wifiState();
    changed.getJSONObject("light").put("b", 60);
    LanReply write = new LanReply(200, "{ok:true}"),
        read = new LanReply(200, changed.toString()),
        ring = new LanReply(200, "{rev:9,ring:[]}");
    List<String> paths = new ArrayList<>();
    page.api =
        new HatchLan(
            path -> {
              paths.add(path);
              return path.equals("/api/do") ? write : path.equals("/api/state") ? read : ring;
            },
            "");
    page.send(HatchLan.json("op", "light", "on", true, "b", 60));
    page.io.submit(() -> {}).get(4, java.util.concurrent.TimeUnit.SECONDS);
    advance(30);
    assertEquals(Arrays.asList("/api/do", "/api/state", "/api/items"), paths);
    assertEquals(60, page.state.getJSONObject("light").getInt("b"));
    assertTrue(page.ui.hasCallbacks(page.poll));
    page.select(false);
    page.io.shutdownNow();
  }
}
