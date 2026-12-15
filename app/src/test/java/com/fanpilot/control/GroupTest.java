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
    for (byte[] bytes : radio.queue) {
      assertTrue(radio.collect(bytes));
      assertFalse(radio.collect(bytes));
    }
    List<String> fixtures = Protocol.discovered(radio.detected);
    assertEquals(1, fixtures.size());
    assertEquals(Protocol.formats(key), Protocol.formats(fixtures.get(0)));
    a.saveFixture(fixtures.get(0), "Den");
    radio.detected.clear();
    for (byte[] bytes : radio.queue) assertFalse(radio.collect(bytes));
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
    a.dial("@g", 72);
    assertEquals(2, sent.size());
    assertEquals(72, a.prefs.getInt("bBrightness", 0));
    sent.clear();
    a.power(MainActivity.ALL, false);
    assertEquals(Arrays.asList("a/17/0", "b/17/0", "c/17/0"), sent);
    a.forget("a");
    assertEquals(Collections.singletonList("b"), a.targets("@g"));
    a.forget("@g");
    assertEquals(2, a.devices().size());
    assertEquals(51, BrightnessDial.percent(0, -1));
    assertEquals(1, BrightnessDial.percent(-0.8f, 1));
    assertEquals(100, BrightnessDial.percent(0.8f, 1));
  }
}
