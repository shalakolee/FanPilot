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
        assertEquals("indefinite", color.getString("until"));
        assertFalse(color.has("duration"));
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
      if (c.equals("light")) assertEquals(65535, cur.getJSONObject("color").getInt("g"));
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
}
