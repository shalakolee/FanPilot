package com.fanpilot.control;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class GroupTest {
  @Test
  @Config(packageName = "com.fanpilot.control.preview")
  public void previewDoesNotUpdateFromStable() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.go(MainActivity.SETTINGS);
    assertNull(find(a.root, "Check for updates"));
    assertNotNull(find(a.root, "Plugin preview"));
    a.updater.check(true);
    assertFalse(a.updater.checking);
  }

  @Test
  public void createExportImportAndRemoveRoomPlugin() throws Exception {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.go(MainActivity.SETTINGS);
    find(a.root, "Plugins").performClick();
    find(a.root, "Create").performClick();
    a.plugins.draft.controls.remove("night");
    find(a.root, "Review plugin").performClick();
    assertEquals(0, a.plugins.installed().size());
    find(a.root, "Install plugin").performClick();
    Plugin p = a.plugins.installed().get(0);
    assertFalse(p.controls.contains("night"));
    Plugin copy = PluginPage.load(new java.io.ByteArrayInputStream(p.encode().getBytes("UTF-8")));
    assertEquals(p.controls, copy.controls);
    a.plugins.inspect(copy);
    assertNotNull(find(a.root, "Replace plugin"));
    a.plugins.show(null);
    find(a.root, "Remove").performClick();
    org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();
    org.robolectric.shadows.ShadowLooper.idleMainLooper();
    assertTrue(a.plugins.installed().isEmpty());
  }

  @Test
  public void rejectUnrecognizedPluginContent() {
    String json = Plugin.template().encode();
    for (String bad :
        new String[] {
          json + "1",
          json.replace("fanpilot", "javascript"),
          json.replace("night", "unknown"),
          json.replace("night", "relax"),
          json.replace("night", "http://example.com"),
          new String(new char[4097])
        }) {
      assertThrows(
          Exception.class,
          () -> PluginPage.load(new java.io.ByteArrayInputStream(bad.getBytes("UTF-8"))));
    }
  }

  @Test
  public void androidPluginsAreExplicitAndIsolated() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    android.content.Intent query =
        new android.content.Intent("com.fanpilot.plugin.OPEN")
            .addCategory(android.content.Intent.CATEGORY_DEFAULT);
    android.content.pm.ResolveInfo ri = new android.content.pm.ResolveInfo();
    android.content.pm.ActivityInfo activity =
        ri.activityInfo = new android.content.pm.ActivityInfo();
    activity.name = "example.Remote";
    activity.packageName = "example";
    activity.applicationInfo = new android.content.pm.ApplicationInfo();
    activity.exported = true;
    activity.nonLocalizedLabel = "Example device";
    activity.metaData = new android.os.Bundle();
    activity.metaData.putInt("com.fanpilot.plugin.VERSION", 1);
    org.robolectric.Shadows.shadowOf(a.getPackageManager()).addResolveInfoForIntent(query, ri);
    a.plugins.show(null);
    find(a.root, "Example device").performClick();
    android.content.Intent sent = org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
    assertEquals("example", sent.getComponent().getPackageName());
    assertNull(sent.getExtras());
    assertNull(sent.getData());
  }

  @Test
  public void sceneFadesToExactMixAndZeroKeepsMemory() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("a", "Office");
    a.prefs.edit().putBoolean("aestimate", true).apply();
    new Tone(201, 1).store(a.prefs, "a");
    new Tone(101, 255).save(a.prefs.edit(), "aRelaxb", "aRelaxw").apply();
    List<String> events = new ArrayList<>();
    a.radio =
        new Radio(a) {
          boolean ready(boolean scan) {
            return true;
          }

          boolean preview(String id, int pass, int x, int y) {
            events.add("preview");
            return true;
          }

          void send(String id, int cmd, int arg, int x, int y) {
            events.add(cmd + "/" + x + "/" + y);
          }
        };
    a.applyScene("a", "Relax");
    org.robolectric.shadows.ShadowLooper.idleMainLooper(
        1300, java.util.concurrent.TimeUnit.MILLISECONDS);
    assertTrue(events.contains("preview"));
    assertEquals("33/0/101", events.get(events.size() - 1));
    a.dial("a", 0);
    assertEquals("17/0/0", events.get(events.size() - 1));
    assertEquals(101, Tone.read(a.prefs, "a").b);
  }

  @Test
  public void preciseMixAndPersistence() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    for (int b = 0; b <= 255; b++)
      for (int w = 0; w <= 255; w++) {
        Tone t = new Tone(b, w);
        assertEquals(b, t.cool() + t.warm());
        if (b == 255) assertEquals(w, t.warm());
      }
    for (int n = 0; n <= 100; n++) assertEquals(n, Tone.percent(Tone.raw(n)));
    a.saveFixture("a", "Office");
    new Tone(127, 129).store(a.prefs, "a");
    a.render();
    assertEquals(127, a.dialView.raw());
    assertEquals(129, a.warmthView.getProgress());
    a.saveScene("a", "Focus", -1);
    new Tone(128, 128).store(a.prefs, "a");
    assertEquals(127, Tone.read(a.prefs, "aFocusb", "aFocusw", 0, 0).b);
    a.radio.state.apply("a", 33, 0, 128, 1, true);
    assertEquals(129, Tone.read(a.prefs, "a").b);
    assertEquals(1, Tone.read(a.prefs, "a").warm());
    a.radio.state.apply("a", 35, 0, 0, 0, true);
    assertEquals(26, Tone.read(a.prefs, "a").b);
  }

  @Test
  public void routineFadeEndsOnceAndCanBeInterrupted() throws Exception {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("a", "Office");
    a.prefs.edit().putBoolean("aestimate", true).apply();
    List<Integer> steps = new ArrayList<>(), finals = new ArrayList<>();
    Radio r =
        new Radio(a) {
          boolean ready(boolean listen) {
            return true;
          }

          boolean preview(String id, int pass, int x, int y) {
            steps.add(x + y);
            return true;
          }

          void send(String id, int cmd, int arg, int x, int y) {
            finals.add(cmd);
          }
        };
    Routine plan = new Routine();
    Routine.Step step = new Routine.Step("a");
    step.light = 2;
    plan.steps.add(step);
    plan.fadeSeconds = 2;
    org.json.JSONArray old = new org.json.JSONArray(plan.encode());
    old.remove(7);
    assertEquals(0, Routine.decode(old.toString()).fadeSeconds);
    assertTrue(Routine.decode(plan.encode()).run(r));
    org.robolectric.shadows.ShadowLooper.idleMainLooper(
        1100, java.util.concurrent.TimeUnit.MILLISECONDS);
    assertTrue(steps.size() > 3);
    assertTrue(steps.get(0) > steps.get(steps.size() - 1));
    assertTrue(finals.isEmpty());
    org.robolectric.shadows.ShadowLooper.idleMainLooper(
        1100, java.util.concurrent.TimeUnit.MILLISECONDS);
    assertEquals(Arrays.asList(17), finals);
    plan.run(r);
    r.state.apply("a", 16, 0, 0, 0, true);
    org.robolectric.shadows.ShadowLooper.idleMainLooper(
        2500, java.util.concurrent.TimeUnit.MILLISECONDS);
    assertEquals(Arrays.asList(17), finals);
  }

  static class DragRadio extends Radio {
    List<String> previews = new ArrayList<>(), commits = new ArrayList<>();

    DragRadio(MainActivity a) {
      super(a);
    }

    boolean ready(boolean scan) {
      return true;
    }

    boolean preview(String id, int pass, int x, int y) {
      previews.add(id + "/" + x + "/" + y);
      return true;
    }

    void send(String id, int cmd, int arg, int x, int y) {
      assertEquals(33, cmd);
      commits.add(id + "/" + x + "/" + y);
    }
  }

  @Test
  public void dragBrightnessAndReturnToStart() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    DragRadio r = new DragRadio(a);
    a.radio = r;
    a.prefs.edit().putInt("aBrightness", 50).putInt("aWarmth", 100).apply();
    a.saveFixture("a", "Office");
    BrightnessDial dial = a.dialView;
    dial.layout(0, 0, 400, 400);
    touch(dial, 0, 200, 30);
    touch(dial, 2, 370, 200);
    touch(dial, 2, 370, 200);
    assertEquals(1, r.previews.size());
    assertEquals("a/0/" + dial.raw(), r.previews.get(0));
    assertEquals(50, a.prefs.getInt("aBrightness", 0));
    assertTrue(r.commits.isEmpty());
    touch(dial, 1, 200, 30);
    assertEquals(50, dial.displayed());
    assertEquals(Arrays.asList("a/0/128"), r.commits);
  }

  @Test
  public void warmthPreviewsCancelAndRelease() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    DragRadio r = new DragRadio(a);
    a.radio = r;
    a.prefs.edit().putInt("aBrightness", 100).putInt("aWarmth", 0).apply();
    a.saveFixture("a", "Office");
    WarmthSlider bar = a.warmthView;
    bar.layout(0, 0, 480, 96);
    touch(bar, 0, 90, 48);
    touch(bar, 2, 390, 48);
    assertFalse(r.previews.isEmpty());
    assertTrue(r.commits.isEmpty());
    touch(bar, 3, 390, 48);
    assertEquals(Arrays.asList("a/255/0"), r.commits);
    touch(bar, 0, 90, 48);
    touch(bar, 2, 390, 48);
    touch(bar, 1, 479, 48);
    assertEquals(Arrays.asList("a/255/0", "a/0/255"), r.commits);
  }

  @Test
  public void busyPreviewsNeverQueueAndGroupGetsFinal() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    DragRadio r = new DragRadio(a);
    a.radio = r;
    a.names.edit().putString("a", "A").putString("b", "B").apply();
    a.prefs.edit().putInt(MainActivity.ALL + "Warmth", 0).apply();
    ToneDrag drag = new ToneDrag(a, MainActivity.ALL, true);
    drag.move(20);
    r.current = new android.bluetooth.le.AdvertiseCallback() {};
    for (int n = 21; n < 99; n++) drag.move(n);
    assertTrue(r.queue.isEmpty());
    assertEquals(1, r.previews.size());
    r.current = null;
    drag.move(99);
    assertEquals(2, r.previews.size());
    assertNotEquals(r.previews.get(0).charAt(0), r.previews.get(1).charAt(0));
    assertTrue(drag.finish());
    a.dial(MainActivity.ALL, 255);
    assertTrue(r.commits.containsAll(Arrays.asList("a/255/0", "b/255/0")));
  }

  @Test
  public void bedtimeAcrossRooms() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.names
        .edit()
        .putString("kids", "Kids")
        .putString("master", "Master")
        .putString("small", "Nursery")
        .putString("@bed", "Bedrooms")
        .apply();
    a.prefs
        .edit()
        .putStringSet("@bedmembers", new HashSet<>(Arrays.asList("kids", "small")))
        .putInt("smallmax", 3)
        .apply();
    List<String> sent = new ArrayList<>();
    Radio r =
        new Radio(a) {
          boolean ready(boolean scan) {
            return true;
          }

          void send(String key, int cmd, int arg, int x, int y) {
            sent.add(key + "/" + cmd + "/" + arg + "/" + x);
          }
        };
    Routine bedtime = new Routine();
    bedtime.name = "Bedtime";
    bedtime.advanced = true;
    Routine.Step group = new Routine.Step("@bed");
    group.light = 3;
    group.fan = 3;
    Routine.Step master = new Routine.Step("master");
    master.fan = 5;
    bedtime.steps.add(group);
    bedtime.steps.add(master);
    Calendar clock = Calendar.getInstance();
    clock.set(2026, Calendar.MARCH, 20, 19, 59, 0);
    bedtime.save(a.prefs, clock.getTimeInMillis());
    Routines.tick(r, clock.getTimeInMillis());
    assertTrue(sent.isEmpty());
    clock.add(Calendar.MINUTE, 1);
    Routines.tick(r, clock.getTimeInMillis());
    Routines.tick(r, clock.getTimeInMillis() + 15000);
    assertEquals(
        Arrays.asList(
            "kids/35/0/0", "kids/49/32/3", "small/35/0/0", "small/49/0/2", "master/49/32/5"),
        sent);
    sent.clear();
    a.prefs
        .edit()
        .putStringSet("@bedmembers", new HashSet<>(Arrays.asList("kids", "master")))
        .apply();
    clock.add(Calendar.DATE, 1);
    Routines.tick(r, clock.getTimeInMillis());
    assertEquals(
        Arrays.asList("kids/35/0/0", "kids/49/32/3", "master/35/0/0", "master/49/32/5"), sent);
    sent.clear();
    bedtime.enabled = false;
    bedtime.save(a.prefs, clock.getTimeInMillis());
    clock.add(Calendar.DATE, 1);
    Routines.tick(r, clock.getTimeInMillis());
    assertTrue(sent.isEmpty());
    bedtime.enabled = true;
    bedtime.days = 1;
    bedtime.save(a.prefs, clock.getTimeInMillis());
    Routines.tick(r, clock.getTimeInMillis());
    assertTrue(sent.isEmpty());
    clock.add(Calendar.DATE, 1);
    Routines.tick(r, clock.getTimeInMillis());
    assertEquals(4, sent.size());
    bedtime.delete(a.prefs);
    assertTrue(Routine.all(a.prefs).isEmpty());
  }

  @Test
  public void midnightRoutineRetriesUntilReady() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.names.edit().putString("bed", "Bedroom").apply();
    List<Integer> sent = new ArrayList<>();
    boolean[] ok = {false};
    Radio radio =
        new Radio(a) {
          boolean ready(boolean scan) {
            return ok[0];
          }

          void send(String id, int command, int arg, int x, int y) {
            sent.add(command);
          }
        };
    Calendar clock = Calendar.getInstance();
    clock.set(2026, Calendar.MARCH, 20, 23, 58, 0);
    Routine r = new Routine();
    r.minute = 1439;
    r.days = 16;
    Routine.Step step = new Routine.Step("bed");
    step.light = 3;
    r.steps.add(step);
    r.save(a.prefs, clock.getTimeInMillis());
    clock.add(Calendar.MINUTE, 1);
    Routines.tick(radio, clock.getTimeInMillis());
    assertTrue(sent.isEmpty());
    ok[0] = true;
    clock.add(Calendar.MINUTE, 2);
    Routines.tick(radio, clock.getTimeInMillis());
    Routines.tick(radio, clock.getTimeInMillis() + 15000);
    assertEquals(Collections.singletonList(35), sent);
    clock.add(Calendar.DATE, 7);
    clock.add(Calendar.MINUTE, 9);
    Routines.tick(radio, clock.getTimeInMillis());
    assertEquals(1, sent.size());
  }

  @Test
  public void routineEditorPreservesDraft() {
    org.robolectric.android.controller.ActivityController<MainActivity> c =
        Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a = c.get();
    a.names
        .edit()
        .putString("kids", "Kids")
        .putString("master", "Master")
        .putString("@bed", "Bedrooms")
        .apply();
    a.prefs.edit().putStringSet("@bedmembers", Collections.singleton("kids")).apply();
    a.selected = "@bed";
    a.go(MainActivity.SCENES);
    find(a.root, "Basic").performClick();
    assertEquals("@bed", a.draft.steps.get(0).target);
    find(a.root, "Night").performClick();
    find(a.root, "3").performClick();
    find(a.root, "Switch to advanced").performClick();
    find(a.root, "+ Add room or group").performClick();
    find(a.root, "Master").performClick();
    ((android.widget.EditText) find(a.root, "Routine name")).setText("Bedtime");
    c.recreate();
    a = c.get();
    assertEquals("Bedtime", a.draft.name);
    assertEquals(2, a.draft.steps.size());
    assertEquals(3, a.draft.steps.get(0).light);
    assertEquals(3, a.draft.steps.get(0).fan);
    assertEquals(0, a.draft.steps.get(1).light);
    a.draft.steps.get(1).fan = 5;
    find(a.root, "Save routine").performClick();
    assertNull(a.draft);
    assertEquals("Bedtime", Routine.all(a.prefs).get(0).name);
    assertNotNull(find(a.root, "Bedrooms · Night light · Fan 3"));
    assertNotNull(find(a.root, "Master · Fan 5"));
    a.forget("master");
    assertEquals(1, Routine.all(a.prefs).get(0).steps.size());
    a.forget("@bed");
    assertTrue(Routine.all(a.prefs).isEmpty());
  }

  @Test
  public void launcherIconHasThemedLayer() {
    android.app.Application app = RuntimeEnvironment.getApplication();
    android.graphics.drawable.Drawable logo =
        app.getApplicationInfo().loadIcon(app.getPackageManager());
    assertTrue(logo instanceof android.graphics.drawable.AdaptiveIconDrawable);
    android.graphics.drawable.AdaptiveIconDrawable adaptive =
        (android.graphics.drawable.AdaptiveIconDrawable) logo;
    assertNotNull(adaptive.getBackground());
    assertNotNull(adaptive.getForeground());
    assertNotNull(adaptive.getMonochrome());
  }

  @Test
  @Config(qualifiers = "w600dp-h760dp-xhdpi")
  public void extraControlsScrollWithoutMovingRoom() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("a", "Office");
    a.saveFixture("b", "Bedroom");
    a.prefs
        .edit()
        .putBoolean("b" + "rgbEnabled", true)
        .putBoolean("b" + "oscEnabled", true)
        .putBoolean("b" + "auxEnabled", true)
        .apply();
    a.render();
    resizeWindow(a, 600, 760);
    assertEquals(
        a.scroll.getHeight() - a.scroll.getPaddingTop() - a.scroll.getPaddingBottom(),
        a.roomHeader.getHeight());
    android.view.View right = a.root.getChildAt(1);
    assertEquals(a.scroll.getPaddingTop(), right.getLeft() - a.roomHeader.getRight());
    assertTrue(a.scroll.getPaddingTop() > 0);
    assertEquals(a.roomHeader.getWidth(), right.getWidth(), 1);
    a.scroll.scrollTo(0, 10000);
    assertTrue(a.scroll.getScrollY() > 0);
    assertEquals(a.scroll.getScrollY(), a.roomHeader.getTranslationY(), .5f);
    assertEquals(a.rgb.bars[0].getWidth(), a.rgb.bars[2].getWidth());
    assertEquals(a.rgb.bars[0].getLeft(), a.rgb.bars[1].getLeft());
    // The buttons live in a nested row. Compare edges in window coordinates.
    int[] rail = new int[2], edge = new int[2];
    a.fanSlider.getLocationInWindow(rail);
    find(a.root, "Fan modes").getLocationInWindow(edge);
    assertEquals(rail[0], edge[0]);
    android.view.View timer = find(a.root, "Off timer");
    timer.getLocationInWindow(edge);
    assertEquals(rail[0] + a.fanSlider.getWidth(), edge[0] + timer.getWidth());
  }

  @Test
  @Config(qualifiers = "w390dp-h844dp-notnight-xhdpi")
  public void photoControlsFollowTheme() {
    org.robolectric.android.controller.ActivityController<MainActivity> c =
        Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a = c.get();
    a.saveFixture("a", "Office");
    a.saveFixture("b", "Bedroom");
    for (boolean dark : new boolean[] {false, true}) {
      if (dark) {
        android.content.res.Configuration cfg =
            new android.content.res.Configuration(a.getResources().getConfiguration());
        cfg.uiMode =
            (cfg.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                | android.content.res.Configuration.UI_MODE_NIGHT_YES;
        c.configurationChange(cfg);
        a = c.get();
      }
      assertEquals(dark, a.dark);
      if (!dark) {
        assertEquals(a.GOLD, a.MINT);
        assertEquals(a.GOLD, a.fanSlider.accent);
        assertEquals(a.GOLD, a.warmthView.outline);
        assertEquals(a.CHIP, a.fanSlider.track);
      }
      for (String control : new String[] {"Bedroom", "Brighten", "Dim", "Next room", "Sync off"}) {
        android.widget.TextView label = (android.widget.TextView) find(a.roomHeader, control);
        assertEquals(control, a.INK, label.getCurrentTextColor());
      }
    }
  }

  @Test
  public void updateBadgePersistsUntilInstalled() {
    org.robolectric.android.controller.ActivityController<MainActivity> controller =
        Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a = controller.get();
    a.go(MainActivity.SETTINGS);
    long newer = a.updater.installed + 1;
    assertEquals(android.view.View.GONE, a.updateNotice.getVisibility());
    a.updater.remember(newer);
    assertEquals(android.view.View.VISIBLE, a.updateNotice.getVisibility());
    assertTrue(a.updateNotice.getText().toString().contains("Build " + newer));
    a.updateNotice.performClick();
    android.app.AlertDialog dialog =
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    dialog.dismiss();
    controller.recreate();
    a = controller.get();
    assertEquals(newer, a.updater.available());
    assertEquals("Settings, update available", a.nav.getChildAt(3).getContentDescription());
    a.updater.installed = newer;
    a.updateIndicator();
    assertEquals(android.view.View.GONE, a.updateNotice.getVisibility());
    assertEquals("Settings", a.nav.getChildAt(3).getContentDescription());
  }

  @Test
  @Config(qualifiers = "w390dp-h840dp-notnight-xhdpi")
  public void followSystemTheme() {
    org.robolectric.android.controller.ActivityController<MainActivity> c =
        Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a = c.get();
    a.saveFixture("a", "Bedroom");
    find(a.root, "Off timer").performClick();
    assertFalse(a.dark);
    int lightBg = a.BG;
    int lightText = a.INK;
    for (boolean night : new boolean[] {true, false}) {
      android.content.res.Configuration cfg =
          new android.content.res.Configuration(a.getResources().getConfiguration());
      cfg.uiMode =
          (cfg.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
              | (night
                  ? android.content.res.Configuration.UI_MODE_NIGHT_YES
                  : android.content.res.Configuration.UI_MODE_NIGHT_NO);
      c.configurationChange(cfg);
      a = c.get();
      assertEquals(night, a.dark);
      assertEquals(!night, lightBg == a.BG);
      assertEquals(!night, lightText == a.INK);
      assertEquals("a", a.selected);
      assertNotNull(find(a.root, "Cancel timer"));
    }
  }

  @Test
  public void rgbFrames() throws Exception {
    assertArrayEquals(
        bytes("77F8B65F2B5E00FC31519CFED2F724CB8CFC7C12F4E4D738217F"),
        Protocol.packet("1-003D5022-02-000000", 237, 0x8d, 34, 255, 0, 0));
    assertArrayEquals(
        bytes("F0082080B809E122C6F2D3A7674EA49F98F6B65C748B532B1AC6"),
        Protocol.packet("3-D2135C22-02-208000", 125, 0x2b53, 34, 255, 0, 0));
    assertArrayEquals(
        bytes("F0081080B809E122C6F2D3A7674EA49F98F6B6A2228B532BADB3"),
        Protocol.packet("2-D2135C22-02-108000", 125, 0x2b53, 34, 255, 0, 0));
    assertArrayEquals(
        bytes("77F8B65F2B5E00FC3151A0FED20824CB8BFC2648F4BEF3069260"),
        Protocol.packet("1-003D5022-02-000000", 13, 0xd7, 30, 0, 0, 0));
  }

  @Test
  public void rgbIsOptInAndIndependent() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    String k = "R:3-02227574-00-100056";
    a.names.edit().putString(k, "Study").apply();
    a.selected = k;
    a.go(0);
    assertNull(a.rgb);
    a.prefs
        .edit()
        .putBoolean(k + "rgbEnabled", true)
        .putBoolean(k + "estimate", false)
        .putInt(k + "speed", 4)
        .apply();
    HomeState state = new HomeState(a);
    state.observe(k, 0x2211cc55, 12345);
    a.render();
    assertNotNull(a.rgb);
    assertEquals(0xff11cc55, a.prefs.getInt(k + "rgb", 0));
    assertFalse(a.prefs.getBoolean(k + "estimate", true));
    assertEquals(4, a.prefs.getInt(k + "speed", 0));
    state.apply(k, 28, 1, 0, 0, false);
    state.apply(k, 30, 0, 0, 0, false);
    assertTrue(a.prefs.getBoolean(k + "rgbCycle", false));
    List<Integer> commands = new ArrayList<>();
    a.radio =
        new Radio(a) {
          @Override
          void send(String key, int cmd, int red, int green, int blue) {
            commands.add(cmd);
            state.apply(key, cmd, red, green, blue, false);
          }
        };
    a.render();
    a.rgb.bars[0].setProgress(212);
    a.rgb.bars[1].setProgress(74);
    a.rgb.bars[2].setProgress(0);
    assertTrue(commands.isEmpty());
    a.rgb.commit();
    assertEquals(Arrays.asList(31, 34), commands);
    a.render();
    assertEquals(212, a.rgb.bars[0].getProgress());
    assertEquals(74, a.rgb.bars[1].getProgress());
    assertEquals(0, a.rgb.bars[2].getProgress());
    state.apply(k, 111, 0, 0, 0, false);
    assertFalse(a.prefs.getBoolean(k + "rgbCycle", true));
    assertFalse(a.prefs.getBoolean(k + "rgbOn", true));
  }

  @Test
  public void discoverWithoutVersionPicker() throws Exception {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    Radio radio =
        new Radio(a) {
          boolean ready(boolean listen) {
            return true;
          }

          void next() {}
        };
    a.radio = radio;
    String key = Protocol.automatic(0xd2135c22);
    radio.send(key, 40, 0, 0, 0);
    assertEquals(3, radio.queue.size());
    for (Radio.Frame frame : radio.queue) {
      assertTrue(radio.collect(frame.bytes));
      assertFalse(radio.collect(frame.bytes));
    }
    List<String> fixtures = Protocol.discovered(radio.detected);
    assertEquals(1, fixtures.size());
    assertEquals(Protocol.formats(key), Protocol.formats(fixtures.get(0)));
    a.saveFixture(fixtures.get(0), "Den");
    radio.detected.clear();
    for (Radio.Frame frame : radio.queue) assertFalse(radio.collect(frame.bytes));
    String another = Protocol.profile(2, 0xd2135c22, 2, 0x108000);
    assertTrue(radio.collect(Protocol.packet(another, 11, 21, 16, 0, 0, 0)));
    assertEquals(Collections.singletonList(another), Protocol.discovered(radio.detected));
    radio.queue.clear();
    radio.send(another, 16, 0, 0, 0);
    assertEquals(1, radio.queue.size());
  }

  @Test
  public void groupsAndScenes() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    List<String> sent = new ArrayList<>();
    a.radio =
        new Radio(a) {
          boolean ready(boolean listen) {
            return true;
          }

          void send(String key, int cmd, int arg, int x, int y) {
            sent.add(key + "/" + cmd + "/" + x);
          }
        };
    a.names.edit().putString("a", "Bed").putString("b", "Den").putString("@g", "Both").apply();
    a.prefs
        .edit()
        .putStringSet("@gmembers", new HashSet<>(Arrays.asList("a", "b")))
        .putInt("amax", 3)
        .putInt("@gRelaxf", 5)
        .apply();
    a.selected = "@g";
    a.render();
    a.names.edit().putString("c", "Office").apply();
    assertEquals(Arrays.asList("a", "b", "c"), a.targets(MainActivity.ALL));
    a.applyScene("@g", "Relax");
    assertEquals(Arrays.asList("a/16/0", "b/16/0", "a/33/24", "b/33/24", "a/49/3", "b/49/5"), sent);
    sent.clear();
    a.dial("@g", Tone.raw(72));
    assertEquals(2, sent.size());
    assertEquals(72, a.prefs.getInt("bBrightness", 0));
    sent.clear();
    a.power(MainActivity.ALL, false);
    assertEquals(Arrays.asList("a/17/0", "b/17/0", "c/17/0"), sent);
    a.forget("a");
    assertEquals(Collections.singletonList("b"), a.targets("@g"));
    a.forget("@g");
    assertEquals(2, a.devices().size());
    assertEquals(128, BrightnessDial.position(0, -1));
    assertEquals(0, BrightnessDial.position(-0.8f, 1));
    assertEquals(255, BrightnessDial.position(0.8f, 1));
  }

  static byte[] bytes(String hex) {
    byte[] data = new byte[hex.length() / 2];
    for (int i = 0; i < data.length; i++)
      data[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
    return data;
  }

  @Test
  public void handsetLearning() throws Exception {
    // Published handset samples from NicoIIT/ha-ble-adv, tests/codecs/test_fanlamp.py.
    String[][] pairs = {
      {
        "R:3-02227574-00-100056",
        "0201021B16F00810006491725233F142825BF446D95051C39BCF6443B7A9A6",
        "0201021B16F008100051CC024C52E6A188425881107844C4B1F2A0B569EDB5"
      },
      {
        "R:1-00014057-00-000056",
        "1EFF5655188752B65F2B5E00FC31515C509A08240AABD4E735AC43D3F46057",
        "1EFF5655188752B65F2B5E00FC31515C509A08240A0BE8C715F06365AF6057"
      },
      {
        "R:1-00008023-00-FFF000",
        "0201191BFFF0FFB65F2B5E00FC3151D07E990824CB3BFC31A3F455E8CFA752",
        "0201191BFFF0FFB65F2B5E00FC3151507E990824CB3BFC31A3F455E8CF79D4"
      },
      {
        "R:1-00008089-00-FFF001",
        "0201001BFFF0FFB65F2B5E00FC3151782B990824CA7BFC71A3F45568CFA919",
        "0201001BFFF0FFB65F2B5E00FC3151B82B990824CA7BFC71A3F45568CFA919"
      }
    };
    for (String[] pair : pairs) {
      Remote r = new Remote();
      byte[] first = bytes(pair[1]);
      r.accept(first);
      r.accept(first);
      assertTrue(r.confirmed.isEmpty());
      r.accept(bytes(pair[2]));
      assertEquals(Collections.singleton(pair[0]), r.confirmed);
      Remote repeat = new Remote();
      for (int cmd : new int[] {16, 17}) {
        byte[] packet = Protocol.packet(pair[0], cmd, 888, cmd, 0, 0, 0);
        android.bluetooth.le.AdvertiseData ad = Radio.advertisement(packet);
        if (pair[0].startsWith("R:3")) assertEquals(1, ad.getServiceData().size());
        else assertEquals(1, ad.getManufacturerSpecificData().size());
        byte[] frame = Arrays.copyOf(first, first.length);
        System.arraycopy(packet, 0, frame, frame.length - packet.length, packet.length);
        repeat.accept(frame);
      }
      assertEquals(r.confirmed, repeat.confirmed);
      assertThrows(
          IllegalArgumentException.class, () -> Protocol.packet(pair[0], 1, 1, 40, 0, 0, 0));
    }
    byte[] raw = bytes(pairs[0][1]);
    assertArrayEquals(
        Arrays.copyOfRange(raw, 5, 31), Protocol.packet(pairs[0][0], 10, 0xb743, 33, 20, 0, 0));
    byte[] legacy = bytes(pairs[2][1]);
    assertArrayEquals(
        Arrays.copyOfRange(legacy, 5, 31), Protocol.packet(pairs[2][0], 5, 55, 16, 0, 0, 0));
    Remote mixed = new Remote();
    mixed.accept(raw);
    mixed.accept(bytes(pairs[2][2]));
    mixed.accept(new byte[] {27, 22, 1});
    assertTrue(mixed.confirmed.isEmpty());
  }

  @Test
  public void brightnessMatchesHandsetAndPreservesAddress() throws Exception {
    String key = "R:3-02227574-00-100056";
    assertEquals(
        Arrays.asList("R:3-02227574-00-208000", "R:2-02227574-00-108000", key),
        Remote.testProfiles(Collections.singleton(key)));
    assertArrayEquals(
        bytes("F00810006491725233F142825BF446D95051C39BCF6443B7A9A6"),
        Remote.testPacket(key, 10, 0xb743, 1));
    assertArrayEquals(
        bytes("F008100051CC024C52E6A188425881107844C4B1F2A0B569EDB5"),
        Remote.testPacket(key, 12, 0x69b5, -1));
    String old = "R:1-00014057-00-000056";
    assertArrayEquals(
        bytes("5655188752B65F2B5E00FC31515C509A08240AABD4E735AC43D3F46057"),
        Remote.testPacket(old, 9, 0x1a68, 1));
    assertArrayEquals(
        bytes("5655188752B65F2B5E00FC31515C509A08240A0BE8C715F06365AF6057"),
        Remote.testPacket(old, 12, 0x206c, -1));
    assertArrayEquals(
        bytes("F0FFB65F2B5E00FC3151782B990824CA7BFC71A3F45568CFA919"),
        Remote.testPacket("R:1-00008089-00-FFF001", 1, 2, -1));
    for (String input : Arrays.asList(key, old)) {
      for (String profile : Remote.testProfiles(Collections.singleton(input))) {
        assertThrows(
            IllegalArgumentException.class, () -> Protocol.packet(profile, 1, 1, 40, 0, 0, 0));
        if (Remote.appFormat(profile)) {
          byte[] data = Remote.testPacket(profile, 1, 23, -1);
          assertEquals(profile.substring(2), Protocol.decode(data));
          assertEquals(40, data[profile.startsWith("R:1") ? 17 : 16]);
        }
      }
    }
  }

  @Test
  public void testNeedsBluetoothCompletion() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    List<Boolean> flags = new ArrayList<>();
    Radio radio =
        new Radio(a) {
          boolean ready(boolean scan) {
            return true;
          }

          void start(
              android.bluetooth.le.AdvertiseSettings settings,
              android.bluetooth.le.AdvertiseData data,
              android.bluetooth.le.AdvertiseCallback cb) {
            flags.add(settings.isConnectable());
          }
        };
    String key = "R:3-02227574-00-100056";
    List<String> results = new ArrayList<>();
    radio.test(key, 1, results::add);
    assertTrue(results.isEmpty());
    radio.current.onStartFailure(1);
    assertTrue(results.isEmpty());
    assertEquals(Arrays.asList(true, false), flags);
    radio.current.onStartFailure(1);
    assertNotNull(results.get(0));
    radio.test(key, -1, results::add);
    radio.current.onStartSuccess(null);
    assertEquals(1, results.size());
    Shadows.shadowOf(android.os.Looper.getMainLooper())
        .idleFor(500, java.util.concurrent.TimeUnit.MILLISECONDS);
    assertEquals(2, results.size());
    assertNull(results.get(1));
    radio.test(key, 1, results::add);
    radio.stop();
    assertNotNull(results.get(2));
  }

  @Test
  public void guidedLearningKeepsRoomsSeparate() throws Exception {
    String ref = "M:3-D2135C22-02-208000:1-00135022-02-000000";
    String remote = "R:3-02227574-00-100056";
    List<String> keys = Remote.guided(Collections.singleton(remote), ref, "");
    assertEquals("R:3-02227574-00-208000", keys.get(0));
    assertEquals("R:1-00227074-00-000000", keys.get(keys.size() - 1));
    assertEquals(keys.size(), new HashSet<>(keys).size());
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.names.edit().putString(ref, "Office").apply();
    Map<String, ?> before = a.names.getAll();
    a.confirmRemote(keys.get(0), ref);
    assertEquals(before, a.names.getAll());
    String next = "R:3-AABBCCDD-03-100056";
    assertEquals(
        "R:3-AABBCCDD-03-208000",
        Remote.guided(Collections.singleton(next), null, a.prefs.getString("remoteStyle", ""))
            .get(0));
    for (String key : keys)
      assertThrows(IllegalArgumentException.class, () -> Protocol.packet(key, 2, 3, 40, 0, 0, 0));
  }

  @Test
  public void legacyHighByteSurvivesTransmission() throws Exception {
    Remote r = new Remote();
    String key = "R:1-00AC4057-00-000056";
    for (int direction : new int[] {1, -1}) {
      byte[] frame = new byte[31];
      frame[0] = 30;
      frame[1] = -1;
      System.arraycopy(Remote.testPacket(key, 19, 0x2345, direction), 0, frame, 2, 29);
      r.accept(frame);
    }
    assertEquals(Collections.singleton(key), r.confirmed);
  }

  @Test
  public void serviceAndPhoneUseDifferentAdvertisingTypes() throws Exception {
    String k = "S:3-02227574-00-208000";
    Remote r = new Remote();
    for (int dir : new int[] {1, -1}) {
      byte[] b = Remote.testPacket(k, 4, 17, dir);
      assertEquals(1, Radio.advertisement(b, true).getServiceData().size());
      assertEquals(13, Radio.advertisement(b, false).getServiceUuids().size());
      byte[] frame = new byte[28];
      frame[0] = 27;
      frame[1] = 22;
      System.arraycopy(b, 0, frame, 2, 26);
      r.accept(frame);
    }
    assertEquals(Collections.singleton(k), r.confirmed);
    assertTrue(Remote.guided(r.confirmed, null, "").contains("R:3-02227574-00-208000"));
    List<String> ranked = Remote.guided(r.confirmed, null, "R:1-000000");
    assertEquals("R:1-00227074-00-000000", ranked.get(ranked.size() - 1));
    assertThrows(IllegalArgumentException.class, () -> Protocol.packet(k, 2, 3, 40, 0, 0, 0));
  }

  @Test
  public void extraHandsetCommands() throws Exception {
    String v1 = "1-003D5022-02-000000", v3 = "3-D2135C22-02-208000";
    assertArrayEquals(
        bytes("77F8B65F2B5E00FC315152FED216240AC5FC422CF4DAA0DBD7A0"),
        Protocol.packet(v1, 127, 241, 65, 120, 0, 0));
    assertArrayEquals(
        bytes("F0082080B8FAE122C6F2D3A7672DA49F1FF6B6FDE08B532BD797"),
        Protocol.packet(v3, 142, 0x2b53, 65, 120, 0, 0));
    assertArrayEquals(
        bytes("77F8B65F2B5E00FC315170FED288240AE5FC731DF4EB32FD0A4A"),
        Protocol.packet(v1, 123, 125, 21, 1, 0, 0));
    assertArrayEquals(
        bytes("77F8B65F2B5E00FC315114FED248240A63FCC9A7F451FFF3EA45"),
        Protocol.packet(v1, 26, 32, 51, 2, 0, 0));
    assertArrayEquals(
        bytes("F0082080B8E6E122C6F2D3A76703A49F67F6B662B98B532B42ED"),
        Protocol.packet(v3, 146, 0x2b53, 111, 0, 0, 0));
  }

  @Test
  public void estimatesStayScopedAndIgnoreRepeats() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    String id = "R:3-02227574-00-208000",
        source = "R:3-02227574-00-100056",
        other = "R:1-00008023-00-FFF000";
    a.saveFixture(id, "Office");
    a.saveFixture(other, "Bedroom");
    a.radio.observe(source, 9 << 24, 10);
    a.radio.observe(source, 0x21140000, 20);
    a.radio.observe(source, 0x21140000, 40);
    assertEquals(95, a.prefs.getInt(id + "Brightness", 0));
    assertTrue(a.lightSummary(id).endsWith("Unknown"));
    a.mark(id, false);
    a.radio.observe(source, 16 << 24, 1000);
    a.radio.observe(source, 16 << 24, 1200);
    assertEquals(Boolean.TRUE, a.lights.get(id));
    assertNull(a.lights.get(other));
    a.radio.observe(other, 17 << 24, 1500);
    assertTrue(a.lightSummary(MainActivity.ALL).contains("1 on · 1 off"));
    a.radio.observe(other, (50 << 24) | (5 << 8), 1600);
    assertEquals(5, a.prefs.getInt(other + "speed", 0));
    a.radio.observe(id, 111 << 24, 1800);
    assertTrue(a.lightSummary(MainActivity.ALL).endsWith("Off"));
    a.forget(id);
    assertFalse(a.lights.containsKey(id));
    a.onStop();
    assertTrue(a.lights.isEmpty());
  }

  @Test
  public void nativeRemoteFrames() throws Exception {
    String key = "R:3-02227574-00-100056";
    assertArrayEquals(
        bytes("F0081000FE1BAABB593A64881FFB1A503E8B9BAF7161ADA4523A"),
        Protocol.packet(key, 44, 0xA4AD, 35, 0, 0, 0));
    assertArrayEquals(
        bytes("F00810000C4956CFAA390C25EB5FB97B71A015071F3BCC7CF4B6"),
        Protocol.packet(key, 128, 0x7ccc, 33, 64, 255, 255));
    assertArrayEquals(
        bytes("5655188752B65F2B5E00FC31515C509AF7DB0A3AFE0AD813AE7B8B6057"),
        Protocol.packet("R:1-00014057-00-000056", 128, 0xe7df, 33, 64, 255, 255));
  }

  @Test
  public void backgroundAndDashboard() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    String source = "R:3-02227574-00-100056";
    a.saveFixture(source, "Desk");
    a.showHouse(true);
    HomeState bg = new HomeState(a.getApplicationContext());
    bg.observe(source, 35 << 24, 100);
    assertEquals(Boolean.TRUE, a.lights.get(source));
    assertTrue(a.house);
    a.onStop();
    bg.observe(source, 0x33020000, 500);
    bg.observe(source, 0x410f0000, 800);
    assertTrue(a.lights.isEmpty());
    a.onStart();
    assertTrue(a.detail(source).contains("Breeze"));
    assertTrue(a.detail(source).contains("min left"));
    assertEquals(Boolean.TRUE, a.lights.get(source));
    bg.observe(source, 111 << 24, 1100);
    assertEquals(Boolean.FALSE, a.lights.get(source));
    a.showHouse(false);
    assertFalse(a.house);
  }

  @Test
  public void routinesRunOnce() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    String key = "3-D2135C22-02-208000";
    a.saveFixture(key, "Office");
    List<Integer> sent = new ArrayList<>();
    Radio r =
        new Radio(a) {
          void send(String k, int cmd, int arg, int x, int y) {
            sent.add(cmd);
          }
        };
    Calendar now = Calendar.getInstance();
    now.set(2026, 2, 20, 20, 0, 0);
    a.prefs
        .edit()
        .putStringSet(key + "rules", Collections.singleton("1200/2"))
        .putLong(key + "phoneTimer", now.getTimeInMillis() - 5000)
        .apply();
    Routines.tick(r, now.getTimeInMillis());
    Routines.tick(r, now.getTimeInMillis() + 30000);
    assertEquals(Arrays.asList(111, 35), sent);
    now.setTimeZone(TimeZone.getTimeZone("UTC"));
    assertEquals(365, Routines.solar(now, 0, 0, false), 10);
    assertEquals(1090, Routines.solar(now, 0, 0, true), 10);
  }

  @Test
  public void accessoryPackets() throws Exception {
    assertArrayEquals(
        bytes("77F8B65F2B5E00FC3151B0FED288240A45FC254BF4BD6231656E"),
        Protocol.packet("1-003D5022-02-000000", 126, 0x17, 22, 1, 0, 0));
    assertArrayEquals(
        bytes("F0081080B8F9E122C6F2D3A7677AA49F66F6B6A2228B532B6BCD"),
        Protocol.packet("2-D2135C22-02-108000", 141, 0x2b53, 22, 1, 0, 0));
    assertArrayEquals(
        bytes("F0082080B8F9E122C6F2D3A7677AA49F66F6B672288B532BC945"),
        Protocol.packet("3-D2135C22-02-208000", 141, 0x2b53, 22, 1, 0, 0));
    assertArrayEquals(
        bytes("77F8B65F2B5E00FC315190FED20824CBA5FCAAC4F432CCA9EC9D"),
        Protocol.packet("1-003D5022-02-000000", 121, 0xe6, 18, 0, 0, 0));
    assertArrayEquals(
        bytes("F0081080B8FCE122C6F2D3A7677EA49F67F6B6A2228B532BFF4D"),
        Protocol.packet("2-D2135C22-02-108000", 136, 0x2b53, 18, 0, 0, 0));
  }

  @Test
  public void accessoryEstimates() {
    HomeState state = new HomeState(RuntimeEnvironment.getApplication());
    String k = "R:3-02227574-00-100056";
    state.names.edit().putString(k, "Office").apply();
    state.observe(k, 18 << 24, 100);
    assertFalse(state.prefs.contains(k + "auxOn"));
    state
        .prefs
        .edit()
        .putBoolean(k + "auxEnabled", true)
        .putBoolean(k + "oscEnabled", true)
        .putInt(k + "speed", 3)
        .putBoolean(k + "estimate", false)
        .apply();
    state.observe(k, 18 << 24, 1000);
    state.observe(k, 0x16010000, 1100);
    assertTrue(state.prefs.getBoolean(k + "oscOn", false));
    assertTrue(state.prefs.getBoolean(k + "auxOn", false));
    assertFalse(state.prefs.getBoolean(k + "estimate", true));
    assertEquals(3, state.prefs.getInt(k + "speed", 0));
    state.apply(k, 19, 0, 0, 0, false);
    assertFalse(state.prefs.getBoolean(k + "auxOn", true));
    assertTrue(state.prefs.getBoolean(k + "oscOn", false));
    state.apply(k, 22, 0, 0, 0, false);
    assertFalse(state.prefs.getBoolean(k + "oscOn", true));
  }

  @Test
  public void serviceLifecycle() {
    android.app.Application c = RuntimeEnvironment.getApplication();
    Shadows.shadowOf(c)
        .grantPermissions(
            android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.BLUETOOTH_CONNECT,
            android.Manifest.permission.BLUETOOTH_ADVERTISE,
            android.Manifest.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE,
            android.Manifest.permission.FOREGROUND_SERVICE);
    Shadows.shadowOf(c).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.names.edit().putString("room", "Study").apply();
    assertFalse(SyncRestore.resume(c));
    a.startSync();
    assertTrue(SyncRestore.enabled(c));
    assertNotNull(Shadows.shadowOf(c).getNextStartedService());
    org.robolectric.android.controller.ServiceController<SyncService> controller =
        Robolectric.buildService(SyncService.class).create();
    SyncService s = controller.get();
    s.onStartCommand(null, 0, 1);
    assertSame(s, SyncService.active);
    controller.destroy();
    assertNull(SyncService.active);
    assertTrue(SyncRestore.enabled(c));
    for (String action :
        new String[] {
          android.content.Intent.ACTION_BOOT_COMPLETED,
          android.content.Intent.ACTION_MY_PACKAGE_REPLACED
        }) {
      new SyncRestore().onReceive(c, new android.content.Intent(action));
      assertEquals(
          SyncService.class.getName(),
          Shadows.shadowOf(c).getNextStartedService().getComponent().getClassName());
    }
    controller = Robolectric.buildService(SyncService.class).create();
    controller.get().onStartCommand(new android.content.Intent("stop"), 0, 1);
    controller.destroy();
    assertFalse(SyncRestore.enabled(c));
    assertFalse(SyncRestore.resume(c));
    a.startSync();
    a.stopSync();
    assertFalse(SyncRestore.enabled(c));
    assertFalse(SyncRestore.resume(c));
  }

  @Test
  public void newestFirstEvenWithOlderPreferredAndReference() throws Exception {
    String old = "R:1-00014057-00-000056",
        v2 = "R:2-02227574-00-100056",
        v3 = "R:3-02227574-00-100056";
    for (String preferred : Arrays.asList("", Remote.style(old), Remote.style(v2), "S:3-208000")) {
      for (List<String> heard :
          Arrays.asList(
              Arrays.asList(old, v2, v3), Arrays.asList(v3, v2, old), Arrays.asList(old, v2))) {
        List<String> ranked = Remote.guided(heard, "1-00014057-00-000000", preferred);
        assertEquals('3', ranked.get(0).charAt(2));
        assertTrue(ranked.contains(v2));
        assertTrue(ranked.contains(old));
        for (int i = 1; i < ranked.size(); i++)
          assertTrue(ranked.get(i - 1).charAt(2) >= ranked.get(i).charAt(2));
        if (preferred.startsWith("S:3")) assertEquals(preferred, Remote.style(ranked.get(0)));
      }
    }
    for (String key : Remote.guided(Collections.singleton(old), null, "R:3-208000"))
      assertEquals('1', key.charAt(2));
    assertArrayEquals(
        Protocol.packet(v3, 2, 233, 35, 0, 0, 0), Remote.testPacket(v3, 2, 233, Remote.MOON));
    assertArrayEquals(
        Protocol.packet(old, 2, 233, 33, 64, 0, 255), Remote.testPacket(old, 2, 233, Remote.WARM));
  }

  static android.view.View find(android.view.View v, String name) {
    if (v instanceof android.widget.TextView
            && name.contentEquals(((android.widget.TextView) v).getText())
        || name.equals(v.getContentDescription())) return v;
    if (v instanceof android.view.ViewGroup) {
      android.view.ViewGroup g = (android.view.ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        android.view.View item = find(g.getChildAt(i), name);
        if (item != null) return item;
      }
    }
    return null;
  }

  @Test
  public void controlsAndNavigation() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    List<Integer> calls = new ArrayList<>();
    a.radio =
        new Radio(a) {
          boolean ready(boolean scan) {
            return true;
          }

          void send(String key, int cmd, int arg, int x, int y) {
            calls.add(cmd);
          }
        };
    a.saveFixture("a", "Desk");
    assertNull(find(a.root, "Moon"));
    find(a.root, "Night light").performClick();
    find(a.root, "Fan + light off").performClick();
    a.mark("a", true);
    find(a.root, "Light for Desk").performClick();
    a.mark("a", false);
    find(a.root, "Light for Desk").performClick();
    assertEquals(Arrays.asList(35, 111, 17, 16), calls);
    find(a.nav, "Settings").performClick();
    assertNotNull(find(a.root, "Rename"));
    assertNotNull(find(a.root, "Plugins"));
    assertNotNull(
        find(
            a.root,
            a.getPackageName().endsWith(".preview") ? "Plugin preview" : "Check for updates"));
    find(a.nav, "House").performClick();
    assertNotNull(find(a.root, "Create group"));
    find(a.nav, "Scenes").performClick();
    assertNotNull(find(a.root, "Daily routines"));
    find(a.nav, "Remote").performClick();
    find(a.root, "Off timer").performClick();
    assertNotNull(find(a.root, "Cancel timer"));
    find(a.root, "Fan modes").performClick();
    assertNull(find(a.root, "Cancel timer"));
    assertNotNull(find(a.root, "Reverse"));
  }

  @Test
  public void feedbackSeparatesEchoIdleAndRepeat() {
    FeedbackStudy s = new FeedbackStudy(100, false);
    s.sent.add(new byte[] {55, 22});
    s.accept(110, "idle", new byte[] {3}, false);
    for (int i = 0; i < 4; i++) {
      long t = s.events[i] = 16000 + i * 4500;
      s.accept(t + 50, "own", new byte[] {2, 55, 22}, false);
      s.accept(t + 80, "idle", new byte[] {3}, false);
      s.accept(t + 250, "fixture", new byte[] {(byte) (i % 2), 4}, true);
      s.accept(t + 350, "fixture", new byte[] {(byte) (i % 2), 7}, true);
      s.accept(t + 3000, "late", new byte[] {1}, false);
    }
    String r = s.report();
    assertTrue(r.contains("Repeated bursts · 1"));
    assertTrue(r.contains("Alternating data · 1"));
    assertTrue(r.contains("Command echoes excluded · 4"));
    assertEquals(2, s.sources.size());
    assertFalse(r.contains("fixture"));
  }

  @Test
  public void incompleteSignalsDoNotConfirmFeedback() {
    FeedbackStudy s = new FeedbackStudy(100, false);
    assertTrue(s.report().contains("Inconclusive"));
    for (int i = 0; i < 4; i++) {
      long t = s.events[i] = 16000 + i * 4500;
      s.accept(t + 1, "random" + i, new byte[] {0}, false);
      if (i < 2) s.accept(t + 50, "short", new byte[] {1}, true);
    }
    assertTrue(s.report().contains("No repeatable"));
  }

  @Test
  public void powerUpSeparatesQuietSources() {
    FeedbackStudy s = new FeedbackStudy(100, true);
    s.accept(105, "old", new byte[] {1}, false);
    s.events[0] = 20000;
    s.accept(19500, "new", new byte[] {1}, false);
    s.accept(20005, "old", new byte[] {1}, false);
    s.accept(29999, "new", new byte[] {1}, true);
    s.accept(30000, "late", new byte[] {1}, true);
    assertTrue(s.report().contains("New after power-up · 1"));
    assertEquals(3, s.packets);
  }

  @Test
  public void feedbackNavigation() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.names.edit().putString("3-02227574-00-100056", "Office").apply();
    a.go(MainActivity.SETTINGS);
    find(a.root, "Test device feedback").performClick();
    assertNotNull(find(a.root, "Listen for power-up"));
    assertNotNull(find(a.root, "Light · Off / On"));
    a.onBackPressed();
    assertNull(a.feedback);
    assertNotNull(find(a.root, "Rename"));
  }

  FeedbackStudy restart(int n) {
    FeedbackStudy s = new FeedbackStudy(100, true);
    s.compareRestarts = true;
    s.events[0] = 27000;
    byte[] payload = {4, -1, 1, 2, (byte) n};
    s.accept(400, "quiet", payload, false);
    s.accept(18000, "control", payload, false);
    s.accept(26999, "waiting", payload, false);
    s.accept(27001, "control", payload, true);
    s.accept(27002, "waiting", payload, false);
    s.accept(27250, "private-source", payload, true, -63);
    s.accept(27300, "private-source", payload, true, -57);
    s.accept(27400, "random-" + n, payload, false);
    return s;
  }

  @Test
  public void restartControlAndPrivacy() {
    RestartComparison c = new RestartComparison();
    c.add(restart(1));
    c.add(restart(2));
    String text = c.add(restart(3));
    assertTrue(text.contains("3 of 3"));
    assertEquals(1, c.common().size());
    assertTrue(text.contains("1 / 2"));
    assertTrue(text.contains("250 ms · -57 dBm"));
    assertTrue(text.contains("fields match"));
    assertFalse(text.contains("private-source"));
    FeedbackStudy commands = new FeedbackStudy(5, false);
    for (int i = 0; i < 4; i++) {
      commands.events[i] = 16000 + i * 4000;
      commands.accept(commands.events[i] + 1, "private-source", new byte[] {(byte) (i % 2)}, false);
    }
    assertTrue(c.compareCommand(commands).contains("With alternating data · 1"));
  }

  @Test
  public void restartWindowAndNoisyRuns() {
    RestartComparison c = new RestartComparison();
    FeedbackStudy s = restart(1);
    s.accept(200, "private-source", new byte[] {0}, true);
    c.add(s);
    c.add(restart(2));
    c.add(restart(3));
    assertTrue(c.common().isEmpty());
    c.add(new FeedbackStudy(10, true));
    assertTrue(c.common().isEmpty());
    c.add(restart(4));
    assertEquals(1, c.common().size());
    assertEquals(3, c.runs.size());
  }

  @Test
  public void linkedPhonesMergeIndependentlyAndRejectOldUpdates() throws Exception {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    String x = "desk", y = "studio";
    a.names.edit().putString(x, "Desk").putString(y, "Studio").apply();
    HomeState h = a.radio.state;
    h.apply(x, 35, 0, 0, 0, true);
    h.apply(y, 49, 32, 5, 0, false);
    long now = System.currentTimeMillis();
    byte[] one = PhoneSync.snapshot(a.prefs, x, 1, now),
        two = PhoneSync.snapshot(a.prefs, y, 2, now);
    assertFalse(PhoneSync.merge(a.prefs, y, one, 1, now));
    assertFalse(PhoneSync.merge(a.prefs, y, one, 2, now + 61000));
    assertTrue(PhoneSync.merge(a.prefs, y, one, 2, now));
    assertTrue(PhoneSync.merge(a.prefs, x, two, 1, now));
    assertEquals(5, a.prefs.getInt(x + "speed", 0));
    assertEquals(5, a.prefs.getInt(y + "speed", 0));
    assertTrue(a.prefs.getBoolean(y + "estimate", false));
    assertEquals(10, a.prefs.getInt(y + "Brightness", 0));
    assertFalse(PhoneSync.merge(a.prefs, y, one, 2, now));
    a.prefs.edit().putLong(y + "stamp0", now + 50).putBoolean(y + "estimate", false).apply();
    assertFalse(PhoneSync.merge(a.prefs, y, one, 2, now + 60));
    assertFalse(a.prefs.getBoolean(y + "estimate", true));
  }

  @Test
  public void encryptedEstimatesRoundTripOverUdp() throws Exception {
    String code = PhoneSync.create();
    assertTrue(PhoneSync.valid(code));
    assertFalse(PhoneSync.valid("test"));
    byte[] data = new byte[61];
    data[6] = 71;
    byte[] wire = PhoneSync.crypt(code, data, true);
    assertEquals(89, wire.length);
    java.net.InetAddress host = java.net.InetAddress.getLoopbackAddress();
    try (java.net.DatagramSocket rx = new java.net.DatagramSocket(0, host);
        java.net.DatagramSocket tx = new java.net.DatagramSocket(0, host)) {
      rx.setSoTimeout(2500);
      tx.send(new java.net.DatagramPacket(wire, wire.length, host, rx.getLocalPort()));
      java.net.DatagramPacket packet = new java.net.DatagramPacket(new byte[89], 89);
      rx.receive(packet);
      assertArrayEquals(data, PhoneSync.crypt(code, packet.getData(), false));
    }
    try {
      PhoneSync.crypt(PhoneSync.create(), wire, false);
      fail();
    } catch (java.security.GeneralSecurityException expected) {
    }
    wire[42] ^= 1;
    try {
      PhoneSync.crypt(code, wire, false);
      fail();
    } catch (java.security.GeneralSecurityException expected) {
    }
  }

  @Test
  public void timerRespectsNewerCorrections() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    String id = "desk";
    a.saveFixture(id, "Desk");
    HomeState h = a.radio.state;
    h.apply(id, 49, 32, 3, 0, false);
    long end = System.currentTimeMillis() + 500;
    a.prefs
        .edit()
        .putLong(id + "deadline", end)
        .putLong(id + "stamp0", end + 1)
        .putBoolean(id + "estimate", true)
        .apply();
    assertFalse(h.expire(end - 1));
    assertTrue(h.expire(end));
    assertFalse(a.prefs.contains(id + "speed"));
    assertTrue(a.prefs.getBoolean(id + "estimate", false));
    assertFalse(h.expire(end + 2));
  }

  @Test
  public void linkUiAndRemoteRetention() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    String id = "3-02227574-00-208000", src = "R:3-02227574-00-100056";
    a.saveFixture(id, "Desk");
    a.prefs.edit().putStringSet(id + "handsets", Collections.singleton("prior")).apply();
    a.heardKeys = Collections.singleton(src);
    a.confirmRemote(src, id);
    assertEquals(2, a.prefs.getStringSet(id + "handsets", Collections.emptySet()).size());
    a.go(MainActivity.SETTINGS);
    find(a.root, "Create link code").performClick();
    assertTrue(PhoneSync.valid(a.prefs.getString(id + "link", "")));
    find(a.root, "Unlink this phone").performClick();
    assertFalse(a.prefs.contains(id + "link"));
  }

  @Test
  public void roomCameraRequestAndCancel() throws Exception {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("office", "Office");
    a.prefs.edit().putString("officephoto", "content://previous").apply();
    a.go(MainActivity.SETTINGS);
    assertNotNull(find(a.root, "Choose photo"));
    find(a.root, "Take photo").performClick();
    String token = a.prefs.getString("cameraToken", null);
    assertNotNull(token);
    android.content.Intent intent = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
    assertEquals(android.provider.MediaStore.ACTION_IMAGE_CAPTURE, intent.getAction());
    assertEquals(CameraProvider.uri(token), intent.getClipData().getItemAt(0).getUri());
    assertEquals(
        CameraProvider.uri(token),
        intent.getExtras().get(android.provider.MediaStore.EXTRA_OUTPUT));
    assertEquals(CameraProvider.GRANTS, intent.getFlags() & CameraProvider.GRANTS);
    assertTrue(CameraProvider.temp(a, token).exists());
    a.onActivityResult(CameraProvider.REQUEST, android.app.Activity.RESULT_CANCELED, null);
    assertEquals("content://previous", a.prefs.getString("officephoto", null));
    assertFalse(CameraProvider.temp(a, token).exists());
    assertFalse(a.prefs.contains("cameraToken"));
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  public void capturePersistsAndResets() throws Exception {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("office", "Office");
    a.go(MainActivity.SETTINGS);
    a.takePhoto("office");
    String token = a.prefs.getString("cameraToken", null);
    java.io.File output = CameraProvider.temp(a, token);
    android.graphics.Bitmap b =
        android.graphics.Bitmap.createBitmap(2000, 1000, android.graphics.Bitmap.Config.ARGB_8888);
    try (java.io.FileOutputStream out = new java.io.FileOutputStream(output)) {
      assertTrue(b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, out));
    }
    a.onActivityResult(CameraProvider.REQUEST, android.app.Activity.RESULT_OK, null);
    for (int i = 0; i < 200 && a.cachedPhoto == null; i++) {
      Thread.sleep(20);
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    java.io.File saved = CameraProvider.saved(a, token);
    assertNotNull(a.cachedPhoto);
    assertEquals(
        android.net.Uri.fromFile(saved).toString(), a.prefs.getString("officephoto", null));
    assertEquals(MainActivity.REMOTE, a.page);
    assertFalse(output.exists());
    assertTrue(android.graphics.BitmapFactory.decodeFile(saved.getPath()).getWidth() <= 1600);
    a.go(MainActivity.SETTINGS);
    find(a.root, "Reset photo").performClick();
    assertFalse(saved.exists());
    assertFalse(a.prefs.contains("officephoto"));
  }

  @Test
  public void groupHasBothPhotoOptions() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("desk", "Desk");
    a.saveFixture("room", "Room");
    a.selected = MainActivity.ALL;
    a.go(MainActivity.SETTINGS);
    assertTrue(a.group(a.selected));
    assertNotNull(find(a.root, "Take photo"));
    assertNotNull(find(a.root, "Choose photo"));
  }

  static void resizeWindow(MainActivity a, int width, int height) {
    android.view.View shell = a.shell;
    android.view.ViewGroup.LayoutParams params = shell.getLayoutParams();
    params.width = a.dp(width);
    params.height = a.dp(height);
    shell.setLayoutParams(params);
    shell.measure(
        android.view.View.MeasureSpec.makeMeasureSpec(
            params.width, android.view.View.MeasureSpec.EXACTLY),
        android.view.View.MeasureSpec.makeMeasureSpec(
            params.height, android.view.View.MeasureSpec.EXACTLY));
    shell.layout(0, 0, params.width, params.height);
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
  }

  @Test
  @Config(qualifiers = "w350dp-h800dp-xhdpi")
  public void liveFoldWithoutChangingRooms() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("a", "Bedroom");
    a.saveFixture("b", "Office");
    resizeWindow(a, 350, 800);
    assertEquals(android.widget.LinearLayout.VERTICAL, a.root.getOrientation());
    find(a.root, "Off timer").performClick();
    resizeWindow(a, 768, 880);
    assertEquals(android.widget.LinearLayout.HORIZONTAL, a.root.getOrientation());
    assertNotNull(find(a.root.getChildAt(1), "Cancel timer"));
    assertEquals("b", a.selected);
    resizeWindow(a, 350, 800);
    assertEquals(android.widget.LinearLayout.VERTICAL, a.root.getOrientation());
    assertNotNull(find(a.root, "Cancel timer"));
    assertEquals("b", a.selected);
    a.go(MainActivity.HOUSE);
    resizeWindow(a, 768, 880);
    assertTrue(a.wide);
    assertEquals(MainActivity.HOUSE, a.page);
    resizeWindow(a, 350, 800);
    assertFalse(a.wide);
  }

  @Test
  @Config(qualifiers = "w768dp-h880dp-xhdpi")
  public void unfoldedRemoteAndDashboard() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("a", "Bedroom");
    a.saveFixture("b", "Living room");
    assertEquals(android.widget.LinearLayout.HORIZONTAL, a.root.getOrientation());
    assertNotNull(find(a.root.getChildAt(0), "Brightness"));
    assertNotNull(find(a.root.getChildAt(1), "Reverse"));
    find(a.root, "Off timer").performClick();
    assertNotNull(find(a.root, "Cancel timer"));
    assertNull(find(a.root, "Reverse"));
    a.go(MainActivity.HOUSE);
    assertNotSame(
        find(a.root, "Bedroom").getParent().getParent().getParent(),
        find(a.root, "Living room").getParent().getParent().getParent());
    a.go(MainActivity.SETTINGS);
    assertNotNull(find(a.root, "Take photo"));
    assertNotNull(find(a.root, "Plugins"));
    assertNotNull(
        find(
            a.root,
            a.getPackageName().endsWith(".preview") ? "Plugin preview" : "Check for updates"));
    a.go(MainActivity.SCENES);
    assertNotNull(find(a.root, "Daily routines"));
  }

  @Test
  @Config(qualifiers = "w350dp-h800dp-xhdpi")
  public void coverLayoutAndRecreation() {
    org.robolectric.android.controller.ActivityController<MainActivity> controller =
        Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a = controller.get();
    a.saveFixture("a", "Bedroom");
    a.saveFixture("b", "Office");
    assertEquals(android.widget.LinearLayout.VERTICAL, a.root.getOrientation());
    assertNull(find(a.root, "Reverse"));
    find(a.root, "Off timer").performClick();
    controller.recreate();
    a = controller.get();
    assertEquals("b", a.selected);
    assertNotNull(find(a.root, "Cancel timer"));
    a.go(MainActivity.SETTINGS);
    controller.recreate();
    a = controller.get();
    assertEquals(MainActivity.SETTINGS, a.page);
    assertNotNull(find(a.root, "Take photo"));
  }

  void finger(FanSpeedSlider v, int action, float x) {
    android.view.MotionEvent e = android.view.MotionEvent.obtain(0, 10, action, x, 20, 0);
    v.onTouchEvent(e);
    e.recycle();
  }

  @Test
  public void speedDragOnlyCommitsOnRelease() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    List<Integer> speeds = new ArrayList<>();
    a.radio =
        new Radio(a) {
          boolean ready(boolean scan) {
            return true;
          }

          void send(String key, int cmd, int arg, int x, int y) {
            assertEquals(49, cmd);
            speeds.add(x);
          }
        };
    a.saveFixture("a", "Desk");
    FanSpeedSlider v = a.fanSlider;
    v.layout(0, 0, 700, 98);
    finger(v, 0, 350);
    finger(v, 2, 489);
    finger(v, 2, 517);
    assertTrue(speeds.isEmpty());
    assertEquals("Speed 5", a.countdown.getText().toString());
    a.refreshHome.run();
    assertSame(v, a.fanSlider);
    finger(v, 1, 517);
    assertEquals(Arrays.asList(5), speeds);
    assertEquals(5, v.level);
    if (v.motion != null) v.motion.end();
    v = a.fanSlider;
    v.layout(0, 0, 700, 98);
    finger(v, 0, 630);
    finger(v, 3, 630);
    assertEquals(Arrays.asList(5), speeds);
    finger(v, 0, 20);
    finger(v, 1, 20);
    assertEquals(Arrays.asList(5, 0), speeds);
    a.prefs.edit().putInt("amax", 3).apply();
    a.render();
    v = a.fanSlider;
    v.layout(0, 0, 400, 98);
    finger(v, 0, 55);
    finger(v, 2, 480);
    finger(v, 1, 480);
    assertEquals(Arrays.asList(5, 0, 3), speeds);
  }

  @Test
  public void modesAndPowerButtons() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("a", "Desk");
    a.advanced = true;
    a.radio.state.apply("a", 35, 0, 0, 0, true);
    assertTrue(find(a.root, "Night light").isSelected());
    a.radio.state.apply("a", 51, 2, 0, 0, true);
    assertEquals("Breeze", a.countdown.getText().toString());
    android.view.View modes = (android.view.View) find(a.root, "Normal").getParent();
    assertTrue(find(modes, "Breeze").isSelected());
    assertTrue(find(a.root, "Close modes").isSelected());
    assertTrue(find(a.root, "Night light").isSelected());
    assertEquals(-1, a.fanSlider.level);
    a.radio.state.apply("a", 49, 32, 4, 0, true);
    assertTrue(find(a.root, "Normal").isSelected());
    assertFalse(find(a.root, "Breeze").isSelected());
    assertEquals(4, a.fanSlider.level);
    a.radio.state.apply("a", 111, 0, 0, 0, true);
    assertFalse(find(a.root, "Night light").isSelected());
    assertFalse(find(a.root, "Normal").isSelected());
    assertTrue(find(a.root, "Fan + light off") instanceof android.widget.ImageButton);
    a.go(MainActivity.HOUSE);
    assertTrue(find(a.root, "All off") instanceof android.widget.ImageButton);
    assertTrue(find(a.root, "Fan + light off · Desk") instanceof android.widget.ImageButton);
  }

  void touch(android.view.View view, int action, float x, float y) {
    android.view.MotionEvent e = android.view.MotionEvent.obtain(0, 10, action, x, y, 0);
    view.dispatchTouchEvent(e);
    e.recycle();
  }

  @Test
  @Config(qualifiers = "w390dp-h840dp-xhdpi")
  public void swipeThroughDialCenterAndKeepArcSeparate() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.saveFixture("b", "Office");
    a.saveFixture("a", "Bedroom");
    for (int dir : new int[] {-1, 1}) {
      RoomHeader h = a.roomHeader;
      h.measure(
          android.view.View.MeasureSpec.makeMeasureSpec(780, 1073741824),
          android.view.View.MeasureSpec.makeMeasureSpec(680, 1073741824));
      h.layout(0, 0, 780, 680);
      touch(h, 0, 390, 335);
      touch(h, 2, 390 + dir * 140, 335);
      touch(h, 1, 390 + dir * 200, 335);
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      assertEquals(dir == -1 ? "b" : "a", a.selected);
    }
    RoomHeader h = a.roomHeader;
    h.measure(
        android.view.View.MeasureSpec.makeMeasureSpec(780, 1073741824),
        android.view.View.MeasureSpec.makeMeasureSpec(680, 1073741824));
    h.layout(0, 0, 780, 680);
    BrightnessDial dial = a.dialView;
    float x = dial.getLeft() + dial.getWidth() * .5f, y = dial.getTop() + dial.getHeight() * .1f;
    touch(h, 0, x, y);
    assertTrue(dial.lift.active);
    touch(h, 2, x + 170, y);
    touch(h, 3, x + 170, y);
    assertFalse(dial.lift.active);
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertEquals("a", a.selected);
    touch(h, 0, 125, 120);
    touch(h, 2, 220, 420);
    touch(h, 1, 240, 470);
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertEquals("a", a.selected);
  }

  @Test
  public void warmthAnimationAndPresetStrokes() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    List<Integer> calls = new ArrayList<>();
    a.radio =
        new Radio(a) {
          boolean ready(boolean scan) {
            return true;
          }

          void send(String key, int cmd, int arg, int x, int y) {
            calls.add(cmd);
          }
        };
    a.saveFixture("a", "Office");
    a.radio.state.apply("a", 35, 0, 0, 0, true);
    android.widget.TextView night = (android.widget.TextView) find(a.root, "Night light");
    assertTrue(night.isSelected());
    assertNull(night.getBackground());
    assertEquals(
        ((android.widget.TextView) find(a.root, "Focus")).getCurrentTextColor(),
        night.getCurrentTextColor());
    WarmthSlider bar = a.warmthView;
    bar.layout(0, 0, 480, 96);
    int start = bar.getProgress();
    touch(bar, 0, 250, 48);
    touch(bar, 2, 380, 48);
    assertTrue(bar.lift.busy());
    touch(bar, 3, 380, 48);
    assertEquals(start, bar.getProgress());
    assertTrue(calls.isEmpty());
    touch(bar, 0, 245, 48);
    touch(bar, 2, 390, 48);
    assertTrue(calls.isEmpty());
    touch(bar, 1, 390, 48);
    assertEquals(Arrays.asList(33), calls);
    assertTrue(a.prefs.getInt("aWarmth", 0) > 60);
  }

  @Test
  public void incomingMotionNeverTransmits() {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    a.radio =
        new Radio(a) {
          boolean ready(boolean scan) {
            return true;
          }

          void send(String key, int cmd, int arg, int x, int y) {
            fail("Received commands must not be retransmitted");
          }
        };
    String key = "R:3-02227574-00-100056";
    a.prefs
        .edit()
        .putInt(key + "speed", 1)
        .putInt(key + "Brightness", 75)
        .putInt(key + "Warmth", 30)
        .apply();
    a.saveFixture(key, "Bedroom");
    a.radio.observe(key, 49 << 24 | 5 << 8, 500);
    FanSpeedSlider f = a.fanSlider;
    assertEquals(5, f.level);
    assertTrue(f.incoming.following);
    f.incoming.animation.setCurrentPlayTime(170);
    assertTrue(f.position > 1 && f.position < 5 && f.lift > .7f);
    f.incoming.animation.end();
    assertEquals(5, f.position, .001);
    a.radio.observe(key, 35 << 24, 950);
    BrightnessDial d = a.dialView;
    WarmthSlider w = a.warmthView;
    assertTrue(d.lift.following);
    assertTrue(w.lift.following);
    d.lift.animation.setCurrentPlayTime(175);
    w.lift.animation.setCurrentPlayTime(175);
    assertTrue(d.displayed() > 10 && d.displayed() < 75 && d.lift.amount > .7f);
    assertTrue(
        w.getProgress() > Tone.raw(30) && w.getProgress() < Tone.raw(50) && w.lift.amount > .7f);
    d.lift.animation.end();
    w.lift.animation.end();
    assertEquals(10, d.displayed());
    assertEquals(Tone.raw(50), w.getProgress());
  }

  @Test
  public void publicUpdateFeedIsStrict() throws Exception {
    assertEquals(19, Updater.publishedBuild("19\n"));
    assertEquals(
        "https://raw.githubusercontent.com/shalakolee/FanPilot/main/downloads/FanPilot-19.apk",
        Updater.apkUrl(19));
    for (String value :
        Arrays.asList(
            "", "0", "-1", "https://example.org/x.apk", "19/../../bad", "19\n20", "9999999999")) {
      try {
        Updater.publishedBuild(value);
        fail(value);
      } catch (java.io.IOException expected) {
      }
    }
  }

  @Test
  public void publicUpdatesRemoveLegacyCredentialsAndAllowOptOut() {
    android.app.Application app = RuntimeEnvironment.getApplication();
    for (String name : new String[] {"updates", "updates_fanpilot"})
      app.getSharedPreferences(name, 0)
          .edit()
          .putString("token", "dummy")
          .putString("iv", "dummy")
          .apply();
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    for (String name : new String[] {"updates", "updates_fanpilot"}) {
      assertFalse(a.getSharedPreferences(name, 0).contains("token"));
      assertFalse(a.getSharedPreferences(name, 0).contains("iv"));
    }
    a.go(MainActivity.SETTINGS);
    assertTrue(a.updater.automatic());
    boolean lab = a.getPackageName().endsWith(".preview");
    if (lab) a.updater.toggleAutomatic();
    else find(a.root, "Automatic checks · On").performClick();
    assertFalse(a.updater.automatic());
    if (lab) assertNull(find(a.root, "Automatic checks · Off"));
    else assertNotNull(find(a.root, "Automatic checks · Off"));
    a.updater.check(false);
    assertFalse(a.updater.checking);
  }
}
