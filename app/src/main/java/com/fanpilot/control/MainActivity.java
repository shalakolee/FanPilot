package com.fanpilot.control;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
  PluginPage plugins;
  boolean dark;
  int BG = 0xff1c0e19,
      PANEL = 0xff361e2f,
      CHIP = 0xff51374f,
      INK = 0xfffffbff,
      MUTED = 0xffd2bdd0,
      MINT = 0xffd7b8e3,
      GOLD = 0xffffb68f;
  SharedPreferences names, prefs;
  LinearLayout root;
  TextView status;
  Radio radio;
  Feedback feedback;
  boolean isStarted;
  Updater updater;
  String selected;

  int dp(int v) {
    return Math.round(getResources().getDisplayMetrics().density * v);
  }

  GradientDrawable fill(int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  LinearLayout box(LinearLayout parent, boolean row) {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(row ? 0 : 1);
    l.setBaselineAligned(false);
    l.setGravity(Gravity.CENTER_VERTICAL);
    if (parent != null) parent.addView(l, new LinearLayout.LayoutParams(-1, -2));
    return l;
  }

  TextView label(LinearLayout parent, String s, int size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextColor(color);
    t.setTextSize(size);
    t.setPadding(dp(4), dp(6), dp(4), dp(6));
    if (size >= 20) t.setTypeface(Typeface.DEFAULT_BOLD);
    parent.addView(t);
    return t;
  }

  TextView action(LinearLayout parent, String s, int color, Runnable r) {
    TextView t = label(parent, s, 15, color == CHIP ? INK : BG);
    t.setGravity(Gravity.CENTER);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setMinHeight(dp(48));
    t.setMinWidth(dp(44));
    t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), fill(color, 16), null));
    LinearLayout.LayoutParams p =
        parent.getOrientation() == 0
            ? new LinearLayout.LayoutParams(0, -2, 1)
            : new LinearLayout.LayoutParams(-1, -2);
    p.setMargins(dp(3), dp(4), dp(3), dp(4));
    t.setLayoutParams(p);
    t.setOnClickListener(v -> r.run());
    return t;
  }

  // The configuration can still describe the cover display when the inner screen
  // first appears. Use actual bounds as soon as Android has laid out the viewport.
  int renderedWidth, renderedHeight;

  int windowWidth() {
    if (scroll.getWidth() > 0) return scroll.getWidth();
    int w = getResources().getConfiguration().screenWidthDp;
    return w > 0 ? dp(w) : getResources().getDisplayMetrics().widthPixels;
  }

  int windowHeight() {
    int h = shell.getHeight() - shell.getPaddingTop() - shell.getPaddingBottom();
    return h > 0 ? h : dp(getResources().getConfiguration().screenHeightDp);
  }

  final Runnable resizeLayout =
      () -> {
        if (!isStarted || this.scroll.getWidth() == 0 || this.scroll.getHeight() == 0) return;
        if (windowWidth() == renderedWidth
            && (this.page != REMOTE || windowHeight() == renderedHeight)) return;
        // Keep the existing tab, room and expanded panels. Navigation resets them.
        render();
      };

  boolean wide;
  LinearLayout panelParent;

  LinearLayout columns() {
    if (!wide) return root;
    LinearLayout row = box(root, true);
    row.setGravity(Gravity.TOP);
    for (int i = 0; i < 2; i++) {
      LinearLayout col = box(null, false);
      col.setGravity(Gravity.TOP);
      LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
      if (i == 0) params.setMarginEnd(dp(8));
      else params.setMarginStart(dp(8));
      row.addView(col, params);
    }
    panelParent = (LinearLayout) row.getChildAt(0);
    return (LinearLayout) row.getChildAt(1);
  }

  LinearLayout panel() {
    LinearLayout l = box(panelParent, false);
    l.setPadding(dp(12), dp(12), dp(12), dp(14));
    l.setBackground(fill(PANEL, 26));
    ((LinearLayout.LayoutParams) l.getLayoutParams()).topMargin = dp(14);
    return l;
  }

  void note(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  public void onCreate(Bundle state) {
    super.onCreate(state);
    dark =
        (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    if (!dark) {
      BG = 0xfff1f5f5;
      PANEL = 0xffffffff;
      CHIP = 0xffe6eeed;
      INK = 0xff162c2e;
      MUTED = 0xff506365;
      GOLD = 0xff006e68;
      MINT = GOLD;
    }
    names = getSharedPreferences("names", 0);
    prefs = getSharedPreferences("settings", 0);
    plugins = new PluginPage(this);
    radio = new Radio(this);
    updater = new Updater(this);
    selected = prefs.getString("room", null);
    house = "house".equals(getIntent().getAction());
    page = house ? HOUSE : REMOTE;
    if (state != null) {
      plugins.restore(state);
      page = state.getInt("tab", page);
      house = page == HOUSE;
      advanced = state.getBoolean("modes");
      timers = state.getBoolean("timers");
      correcting = state.getBoolean("correcting");
      editingGroup = state.getString("groupEditor");
      sceneEdit = state.getString("sceneEditor");
      draft = Routine.decode(state.getString("draft"));
    }
    shell = box(null, false);
    shell.setBackgroundColor(BG);
    scroll =
        new ScrollView(this) {
          @Override
          protected void onMeasure(int width, int height) {
            // Keep the photo and dial within the visible pane even when extra controls
            // make the other column much taller than the window.
            if (roomHeader != null
                && root.getOrientation() == LinearLayout.HORIZONTAL
                && MeasureSpec.getMode(height) == MeasureSpec.EXACTLY) {
              int viewport =
                  Math.max(
                      dp(266), MeasureSpec.getSize(height) - getPaddingTop() - getPaddingBottom());
              roomHeader.getLayoutParams().height = viewport;
              View controls = root.getChildAt(1);
              if (controls != null && controls.getMinimumHeight() != viewport)
                controls.setMinimumHeight(viewport);
            }
            super.onMeasure(width, height);
          }
        };
    scroll.setOnScrollChangeListener(
        (v, x, y, oldX, oldY) -> {
          if (roomHeader != null && root.getOrientation() == LinearLayout.HORIZONTAL) {
            roomHeader.setTranslationY(y);
            root.invalidate();
          }
        });
    shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    nav = box(shell, true);
    nav.setBackgroundColor((dark ? 0xff281521 : 0xffffffff));
    nav.setPadding(dp(8), dp(3), dp(8), dp(4));
    scroll.setBackgroundColor(BG);
    shell.setOnApplyWindowInsetsListener(
        (v, in) -> {
          Insets i =
              in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          v.setPadding(i.left, i.top, i.right, i.bottom);
          return in;
        });
    root =
        new LinearLayout(this) {
          final Path paneClip = new Path();

          @Override
          protected void dispatchDraw(Canvas canvas) {
            if (getOrientation() != HORIZONTAL || roomHeader == null || getChildCount() != 2) {
              super.dispatchDraw(canvas);
              return;
            }
            // Clip the visible part of each pane, even when the controls extend
            // below the viewport. Both pairs of corners stay round while scrolling.
            int top = scroll.getScrollY();
            int bottom = top + roomHeader.getHeight();
            paneClip.rewind();
            for (int i = 0; i < 2; i++) {
              View pane = getChildAt(i);
              paneClip.addRoundRect(
                  pane.getLeft(), top, pane.getRight(), bottom, dp(24), dp(24), Path.Direction.CW);
            }
            int save = canvas.save();
            canvas.clipPath(paneClip);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
          }
        };
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBaselineAligned(false);
    root.setPadding(dp(14), dp(12), dp(14), dp(30));
    scroll.addView(root);
    scroll.addOnLayoutChangeListener(
        (v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
          // Rebuild outside the layout pass and combine consecutive resize events.
          v.removeCallbacks(resizeLayout);
          v.post(resizeLayout);
        });
    setContentView(shell);
    render();
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    plugins.save(out);
    out.putInt("tab", page);
    out.putBoolean("modes", advanced);
    out.putBoolean("timers", timers);
    out.putBoolean("correcting", correcting);
    out.putString("groupEditor", editingGroup);
    out.putString("sceneEditor", sceneEdit);
    if (draft != null) out.putString("draft", draft.encode());
  }

  public void onStop() {
    visibleCode = null;
    isStarted = false;
    scroll.removeCallbacks(resizeLayout);
    updater.p.unregisterOnSharedPreferenceChangeListener(updater.listener);
    root.removeCallbacks(checkUpdates);
    if (feedback != null) feedback.cancel();
    if (HomeState.listener == refreshHome) HomeState.listener = null;
    SyncService.learning = null;
    holding = false;
    root.removeCallbacks(tick);
    radio.stop();
    lights.clear();
    super.onStop();
  }

  public void onRequestPermissionsResult(int code, String[] p, int[] results) {
    super.onRequestPermissionsResult(code, p, results);
    if (code == 93) {
      if (results.length > 0 && results[0] == 0) startSync();
      else note("Enable notifications for visible sync controls.");
      return;
    }
    Runnable pending = resumeSetup;
    resumeSetup = null;
    if (results.length == 0) return;
    for (int result : results)
      if (result != 0) {
        note("Nearby devices permission is required");
        return;
      }
    if (code == 2 && pending != null) pending.run();
    else note("Bluetooth ready. Tap the control again.");
  }

  FanSpeedSlider fanSlider;
  BrightnessDial dialView;
  RgbControls rgb;
  WarmthSlider warmthView;
  RoomHeader roomHeader;

  void finishSlide() {
    if (!sliding() && refreshAfterSlide) render();
  }

  boolean refreshAfterSlide;

  boolean sliding() {
    return rgb != null && rgb.busy()
        || fanSlider != null && fanSlider.busy()
        || dialView != null && dialView.lift.busy()
        || warmthView != null && warmthView.lift.busy();
  }

  void powerIcon(LinearLayout row, String description, Runnable run) {
    ImageButton b = new ImageButton(this);
    b.setContentDescription(description);
    b.setTooltipText(description);
    b.setImageDrawable(icon("power", 25, BG));
    b.setScaleType(ImageView.ScaleType.CENTER);
    b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55ffffff), fill(GOLD, 26), null));
    b.setPadding(0, 0, 0, 0);
    b.setOnClickListener(v -> run.run());
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(49), dp(49));
    p.setMargins(dp(8), dp(4), dp(3), dp(4));
    row.addView(b, p);
  }

  boolean every(String k, java.util.function.Predicate<String> test) {
    List<String> ids = targets(k);
    return !ids.isEmpty() && ids.stream().allMatch(test);
  }

  boolean hasTimer(String k) {
    long now = System.currentTimeMillis();
    for (String id : targets(k))
      if (Math.max(prefs.getLong(id + "deadline", 0), prefs.getLong(id + "phoneTimer", 0)) > now)
        return true;
    return false;
  }

  void highlight(TextView b, boolean active, int accent) {
    b.setSelected(active);
    if (!active) return;
    GradientDrawable d = fill((dark ? 0xff493043 : 0xffe5f6f3), 16);
    d.setStroke(dp(2), accent);
    b.setTextColor(accent);
    b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), d, null));
  }

  int estimatedSpeed(String k) {
    if (!group(k)) return prefs.contains(k + "mode") ? -1 : prefs.getInt(k + "speed", -1);
    int last = prefs.getInt(k + "speed", -1);
    for (int i = -1; i <= 6; i++) {
      int n = i == -1 ? last : i;
      if (n >= 0
          && every(
              k,
              id ->
                  !prefs.contains(id + "mode")
                      && prefs.getInt(id + "speed", -1) == (maxSpeed(id) == 3 ? (n + 1) / 2 : n)))
        return n;
    }
    return -1;
  }

  String displayedRoom;

  void render() {
    String lastRoom = displayedRoom;
    int beforeBrightness = dialView == null ? -1 : dialView.raw();
    int beforeWarmth = warmthView == null ? -1 : warmthView.getProgress();
    float beforeSpeed = fanSlider == null ? -1 : fanSlider.position;
    displayedRoom = null;
    dialView = null;
    RgbControls previousRgb = rgb;
    rgb = null;
    warmthView = null;
    roomHeader = null;
    fanSlider = null;
    refreshAfterSlide = false;
    root.removeAllViews();
    root.setPadding(0, 0, 0, dp(20));
    List<String> keys = rooms();
    if (!keys.contains(selected)) selected = keys.isEmpty() ? null : keys.get(0);
    String k = selected;
    boolean empty = k == null;
    if (!empty) prefs.edit().putString("room", k).apply();
    linkLabel = null;
    estimate = null;
    countdown = null;
    if (empty) editingGroup = null;
    if (empty && page != SETTINGS) {
      page = REMOTE;
      house = false;
    }
    if (house) page = HOUSE;
    int width = renderedWidth = windowWidth();
    int height = renderedHeight = windowHeight();
    wide = width >= dp(640);
    boolean split = width >= dp(600) && page == REMOTE && feedback == null;
    boolean paired =
        split
            || wide
                && feedback == null
                && discovered == null
                && editingGroup == null
                && sceneEdit == null
                && (page == HOUSE || page == SETTINGS || page == SCENES);
    int gutter = Math.max(0, (width - dp(paired ? 1120 : 600)) / 2);
    int inset = split ? dp(width >= dp(720) ? 14 : 8) : 0;
    gutter += inset;
    scroll.setPadding(gutter, inset, gutter, inset);
    scroll.setScrollBarStyle(
        split ? View.SCROLLBARS_OUTSIDE_OVERLAY : View.SCROLLBARS_INSIDE_OVERLAY);
    int navInset = Math.max(dp(8), (width - dp(780)) / 2);
    nav.setPadding(navInset, dp(3), navInset, dp(4));
    scroll.setFillViewport(split);
    panelParent = root;
    root.setOrientation(split ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    root.setGravity(split ? Gravity.CENTER_VERTICAL : Gravity.TOP);
    updateNotice = null;
    navigation(empty);
    if (feedback != null) {
      feedback.show();
      return;
    }
    if (page == SETTINGS) {
      if (plugins.open) {
        plugins.render();
        return;
      }
      if (discovered != null) discoveryPage();
      else settingsPage(k);
      return;
    }
    if (page == SCENES) {
      scenePage(k);
      return;
    }
    if (house) {
      dashboard();
      return;
    }
    int paneWidth = (width - 2 * gutter - inset) / (split ? 2 : 1);
    boolean compact = height < dp(735);
    int h =
        empty
            ? Math.min(dp(340), Math.max(dp(176), height - dp(445)))
            : Math.min(dp(358), Math.max(dp(202), height - dp(493)));
    RoomHeader header = roomHeader = new RoomHeader(this);
    if (split) {
      root.setPadding(0, 0, 0, 0);
      header.setMinimumHeight(dp(266));
      LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(0, -1, 1);
      bounds.gravity = Gravity.TOP;
      bounds.setMarginEnd(inset);
      header.setTranslationY(scroll.getScrollY());
      root.addView(header, bounds);
    } else root.addView(header, -1, h);
    ImageView photo = new ImageView(this);
    photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
    photo.setImageResource(res("dusk"));
    header.addView(photo, -1, -1);
    if (!empty) loadPhoto(k, photo);
    View shade = new View(this);
    shade.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x99140812, 0x16140812, 0, 0x24140812, 0x99140812}));
    header.addView(shade, -1, -1);
    LinearLayout top = box(null, true);
    top.setPadding(dp(12), dp(4), dp(12), 0);
    header.addView(top, -1, dp(58));
    TextView brand = label(top, "FanPilot", 20, Color.WHITE);
    brand.setTypeface(Typeface.DEFAULT);
    brand.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
    brand.setCompoundDrawablePadding(dp(8));
    brand.setSingleLine();
    brand.setEllipsize(android.text.TextUtils.TruncateAt.END);
    Drawable logo = getDrawable(res("icon"));
    logo.setBounds(0, 0, dp(32), dp(32));
    brand.setCompoundDrawables(logo, null, null, null);
    brand.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    if (!empty) {
      TextView link =
          label(
              top,
              SyncService.active == null
                  ? (SyncRestore.enabled(this) ? "Sync paused" : "Sync off")
                  : SyncService.active.scan == null ? "Reconnecting" : "Sync on",
              14,
              INK);
      link.setBackground(fill(dark ? 0xd9211121 : 0xe6f1f5f5, 24));
      link.setMinHeight(dp(48));
      link.setGravity(17);
      link.setPadding(dp(14), 0, dp(14), 0);
      link.setOnClickListener(v -> sync());
      int size =
          Math.min(
              Math.max(dp(88), paneWidth - dp(124)),
              split
                  ? Math.min(dp(360), Math.max(dp(132), height - dp(212)))
                  : h - dp(compact ? 110 : 136));
      BrightnessDial dial =
          new BrightnessDial(
              this,
              Boolean.FALSE.equals(powerState(k)) ? 0 : Tone.read(prefs, k).b,
              n -> dial(k, n));
      FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(size, size, Gravity.CENTER);
      pos.topMargin = -dp(6);
      dial.drag = new ToneDrag(this, k, true);
      dialView = dial;
      header.addView(dial, pos);
      for (boolean plus : new boolean[] {false, true}) {
        LinearLayout side = box(null, true);
        TextView b = hold(side, plus ? "+" : "−", k, plus ? 20 : 40);
        b.setTextSize(26);
        b.setTextColor(INK);
        b.setTypeface(Typeface.DEFAULT);
        b.setPadding(0, 0, 0, 0);
        b.setContentDescription(plus ? "Brighten" : "Dim");
        b.setBackground(fill(dark ? 0xca311c2d : 0xe6f1f5f5, 24));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        FrameLayout.LayoutParams param =
            new FrameLayout.LayoutParams(
                dp(48), dp(48), Gravity.CENTER_VERTICAL | (plus ? Gravity.END : Gravity.START));
        param.setMargins(dp(12), -dp(6), dp(12), 0);
        header.addView(side, param);
      }
    }
    LinearLayout bottom = box(null, false);
    header.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    bottom.setPadding(dp(6), dp(compact ? 4 : 10), dp(6), dp(compact ? 2 : 6));
    int caption = split ? PANEL : BG;
    bottom.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {caption & 0xffffff, (caption & 0xffffff) | 0xe6000000, caption, caption}));
    LinearLayout rooms = box(bottom, true);
    int index = keys.indexOf(k);
    if (keys.size() > 1) arrow(rooms, "‹", keys, index, -1);
    TextView name = label(rooms, empty ? "Your home" : title(k), compact ? 21 : 25, INK);
    name.setTypeface(Typeface.DEFAULT);
    name.setGravity(17);
    name.setMaxLines(1);
    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
    name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    if (!empty) name.setOnClickListener(v -> go(HOUSE));
    if (keys.size() > 1) {
      arrow(rooms, "›", keys, index, 1);
      LinearLayout dots = box(bottom, true);
      if (compact) dots.setVisibility(View.GONE);
      dots.setGravity(17);
      for (int i = 0; i < keys.size() && keys.size() <= 14; i++) {
        View dot = new View(this);
        dot.setBackground(fill(index == i ? GOLD : (dark ? 0x66ffffff : 0x55425f60), 4));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(7), dp(7));
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        dots.addView(dot, p);
      }
      header.page = dir -> changeRoom(keys, index, dir);
    }
    LinearLayout l = box(root, false);
    if (split) {
      l.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
      l.setMinimumHeight(dp(266));
    }
    int sidePadding = dp(paneWidth < dp(310) ? 9 : 14);
    l.setPadding(sidePadding, dp(split ? 20 : 9), sidePadding, dp(split ? 20 : 14));
    GradientDrawable panel =
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            dark
                ? new int[] {PANEL, 0xff23101e, 0xff301927}
                : new int[] {PANEL, 0xfffcfefe, 0xfff7fbfa});
    l.setBackground(panel);
    if (empty) {
      label(l, "Add your first fixture", 24, INK);
      label(
          l,
          "Use your handheld remote, or detect signals from another phone. Auto detect also offers"
              + " wall-switch pairing.",
          16,
          MUTED);
      action(l, "Learn from remote", GOLD, this::learnRemote);
      action(l, "Auto detect", CHIP, this::learn);
      action(l, "Plugins", CHIP, () -> plugins.show(null));
      plugins.shortcuts(l);
      status = label(l, "Profiles and room photos stay on this phone.", 14, MUTED);
      return;
    }
    LinearLayout scenes = box(l, true);
    for (String s : new String[] {"Night", "Relax", "Focus"}) {
      boolean on =
          s.equals("Night")
              ? every(k, id -> prefs.getBoolean(id + "nightActive", false))
              : s.equals(prefs.getString(k + "scene", ""));
      TextView t =
          action(
              scenes,
              s.equals("Night") ? "Night light" : s,
              on ? GOLD : CHIP,
              () -> {
                if (s.equals("Night")) extra(k, 35, 0);
                else applyScene(k, s);
              });
      t.setBackground(null);
      t.setTypeface(Typeface.DEFAULT);
      t.setTextSize(compact ? 14 : 16);
      t.setTextColor(INK);
      t.setCompoundDrawablePadding(dp(4));
      t.setCompoundDrawables(
          null,
          icon(s.toLowerCase(Locale.ROOT), compact ? 23 : 29, on ? GOLD : (dark ? MINT : MUTED)),
          null,
          null);
      t.setSelected(on);
      if (!s.equals("Night"))
        t.setOnLongClickListener(
            v -> {
              editScene(s);
              return true;
            });
    }
    LinearLayout light = box(l, true);
    LinearLayout desc = box(null, false);
    light.addView(desc, new LinearLayout.LayoutParams(0, -2, 1));
    TextView powerName = heading(desc, "Light", "lamp");
    powerName.setPadding(dp(4), dp(8), 0, 0);
    Boolean current = powerState(k);
    estimate =
        label(
            desc,
            current == null
                ? (group(k) ? "Mixed / ?" : "Unknown")
                : current ? "Est. on" : "Est. off",
            12,
            MUTED);
    estimate.setPadding(dp(42), 0, 0, dp(8));
    desc.setContentDescription("Correct light estimate");
    desc.setOnClickListener(v -> correct(k));
    lightSwitch(light, k);
    light.addView(new View(this), dp(4), dp(1));
    powerIcon(light, "Fan + light off", () -> extra(k, 111, 0));
    if (correcting) correction(l, k);
    slider(l, k, "Warmth", 50, 0);
    optionalControl(l, k, "aux", "Auxiliary light");
    if (!group(k) && prefs.getBoolean(k + "rgbEnabled", false)) {
      rgb = new RgbControls(this, l, k);
      if (k.equals(lastRoom)
          && previousRgb != null
          && "Remote".equals(prefs.getString(k + "rgbOrigin", ""))) rgb.follow(previousRgb);
    }
    View divider = new View(this);
    divider.setBackgroundColor((dark ? 0x55efdbed : 0x33425f60));
    l.addView(divider, -1, dp(1));
    LinearLayout speedTitle = box(l, true);
    heading(speedTitle, "Fan speed", "fan")
        .setLayoutParams(new LinearLayout.LayoutParams(0, dp(49), 1));
    countdown = label(speedTitle, fanDetail(k), 13, MINT);
    countdown.setMaxWidth(Math.min(dp(152), Math.max(dp(96), paneWidth - dp(180))));
    countdown.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    int max = maxSpeed(k);
    TextView readout = countdown;
    fanSlider =
        new FanSpeedSlider(
            this,
            max,
            estimatedSpeed(k),
            n -> {
              if (n >= 0) readout.setText(n == 0 ? "Off" : "Speed " + n);
              else {
                readout.setText(fanDetail(k));
                if (readout == countdown) finishSlide();
              }
            },
            n -> {
              if (!radio.ready(false)) {
                refreshAfterSlide = true;
                return;
              }
              speed(k, n);
              SharedPreferences.Editor edit = prefs.edit().remove(k + "scene");
              if (group(k)) edit.putInt(k + "speed", n);
              for (String id : targets(k)) edit.remove(id + "ramp");
              edit.apply();
            });
    LinearLayout.LayoutParams rail = new LinearLayout.LayoutParams(-1, dp(49));
    rail.setMargins(dp(3), 0, dp(3), dp(4));
    l.addView(fanSlider, rail);
    optionalControl(l, k, "osc", "Oscillation");
    boolean showModes = split && height >= dp(740);
    LinearLayout pair = box(l, true);
    TextView modesButton =
        action(
            pair,
            advanced && !showModes ? "Close modes" : "Fan modes",
            (showModes ? !timers : advanced) ? MINT : CHIP,
            () -> {
              advanced = !showModes && !advanced;
              timers = false;
              render();
              reveal();
            });
    TextView timerButton =
        action(
            pair,
            timers && !showModes ? "Close timer" : "Off timer",
            timers ? MINT : CHIP,
            () -> {
              timers = showModes || !timers;
              advanced = false;
              render();
              reveal();
            });
    highlight(
        modesButton,
        targets(k).stream()
            .anyMatch(id -> prefs.contains(id + "mode") || prefs.getLong(id + "ramp", 0) > 0),
        GOLD);
    timerButtonView = timerButton;
    highlight(timerButton, hasTimer(k), GOLD);
    if (!timers && (advanced || showModes)) fanPanel(l, k);
    if (timers) timerPanel(l, k);
    if (!group(k)) savedButtons(l, k);
    displayedRoom = k;
    String origin = prefs.getString(k + "origin", "");
    if (k.equals(lastRoom) && ("Remote".equals(origin) || "Linked phone".equals(origin))) {
      dialView.follow(beforeBrightness);
      warmthView.follow(beforeWarmth);
      fanSlider.follow(beforeSpeed);
    }
    status = hint(l, "Tap Light to correct its estimate.");
    status.setGravity(17);
  }

  void reveal() {
    if (advanced || timers) scroll.post(() -> scroll.smoothScrollBy(0, dp(270)));
  }

  void removeDevice(String k) {
    confirm(
        "Remove " + title(k) + "?",
        "This removes the device from FanPilot and its groups. The physical remote stays paired.",
        "Remove",
        () -> forget(k));
  }

  void cycle(String k) {
    if (!radio.ready(false)) return;
    int w = prefs.getInt(k + "Warmth", 50);
    int next = w < 25 ? 50 : w < 75 ? 100 : 0;
    for (String id : targets(k)) radio.send(id, 33, 64, next == 100 ? 0 : 255, next == 0 ? 0 : 255);
    if (group(k)) prefs.edit().remove(k + "Warmth8").putInt(k + "Warmth", next).apply();
  }

  void extra(String k, int command, int arg) {
    if (!radio.ready(false)) return;
    for (String id : targets(k)) {
      if (command == 35 && prefs.getBoolean(id + "estimate", false))
        LightFade.routine(radio, id, 35, 1);
      else radio.send(id, command, arg, 0, 0);
    }
    if (command == 35) prefs.edit().remove(k + "scene").apply();
    if (command == 111 || command == 51) {
      SharedPreferences.Editor e = prefs.edit();
      List<String> ids = new ArrayList<>(targets(k));
      ids.add(k);
      for (String id : ids) {
        e.remove(id + "scene");
        if (command == 111) e.putInt(id + "speed", 0).putBoolean(id + "power", false);
        else e.remove(id + "speed");
      }
      e.apply();
      render();
    }
  }

  TextView estimate;
  final Map<String, Boolean> lights = new HashMap<>();

  String lightSummary(String key) {
    int on = 0, off = 0;
    List<String> ids = targets(key);
    for (String id : ids) {
      Boolean v = lights.get(id);
      if (v != null) {
        if (v) on++;
        else off++;
      }
    }
    return "Estimated light  ·  "
        + (on + off == 0
            ? "Unknown"
            : on == ids.size()
                ? "On"
                : off == ids.size()
                    ? "Off"
                    : on + " on · " + off + " off · " + (ids.size() - on - off) + " unknown");
  }

  void updateLight(String id, Boolean value) {
    if (!names.contains(id)) return;
    if (value == null) prefs.edit().remove(id + "estimate").apply();
    else prefs.edit().putBoolean(id + "estimate", value).apply();
    if (value == null) lights.remove(id);
    else lights.put(id, value);
  }

  void correct(String key) {
    correcting = !correcting;
    render();
  }

  void mark(String key, Boolean value) {
    for (String id : targets(key)) {
      updateLight(id, value);
      long now = System.currentTimeMillis();
      SharedPreferences.Editor e =
          prefs
              .edit()
              .putString(id + "origin", "Corrected")
              .putLong(id + "changed", now)
              .remove(id + "scene");
      e.remove(id + "nightActive");
      PhoneSync.stamp(e, id, now, 0);
      e.apply();
      PhoneSync.freeze(prefs, id, 0);
    }
    HomeState.publish(false);
    correcting = false;
    render();
  }

  int res(String id) {
    return getResources().getIdentifier(id, "drawable", getPackageName());
  }

  Drawable icon(String id, int size, int color) {
    Drawable d = getDrawable(res(id)).mutate();
    d.setTint(color);
    d.setBounds(0, 0, dp(size), dp(size));
    return d;
  }

  TextView heading(LinearLayout row, String s, String id) {
    TextView t = label(row, s, 20, INK);
    t.setTypeface(Typeface.DEFAULT);
    t.setGravity(16);
    t.setCompoundDrawables(icon(id, 26, INK), null, null, null);
    t.setCompoundDrawablePadding(dp(12));
    return t;
  }

  void changeRoom(List<String> keys, int i, int dir) {
    advanced = timers = correcting = false;
    selected = keys.get((i + dir + keys.size()) % keys.size());
    render();
    if (roomHeader != null) {
      roomHeader.setTranslationX(dir * dp(42));
      roomHeader.setAlpha(.68f);
      roomHeader
          .animate()
          .translationX(0)
          .alpha(1)
          .setDuration(210)
          .setInterpolator(new android.view.animation.DecelerateInterpolator())
          .start();
    }
  }

  void arrow(LinearLayout row, String s, List<String> keys, int i, int dir) {
    TextView t = label(row, s, 30, INK);
    t.setPadding(0, 0, 0, dp(3));
    t.setGravity(17);
    t.setWidth(dp(48));
    t.setHeight(dp(48));
    t.setContentDescription(dir < 0 ? "Previous room" : "Next room");
    t.setOnClickListener(v -> changeRoom(keys, i, dir));
  }

  String cachedUri;
  Bitmap cachedPhoto;

  void loadPhoto(String k, ImageView view) {
    String uri = prefs.getString(k + "photo", null);
    if (uri == null) return;
    if (uri.equals(cachedUri)) {
      view.setImageBitmap(cachedPhoto);
      return;
    }
    new Thread(
            () -> {
              try {
                Bitmap b =
                    ImageDecoder.decodeBitmap(
                        uri.startsWith("file:///")
                            ? ImageDecoder.createSource(
                                new File(android.net.Uri.parse(uri).getPath()))
                            : ImageDecoder.createSource(
                                getContentResolver(), android.net.Uri.parse(uri)),
                        (decoder, info, src) -> {
                          int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                          decoder.setTargetSampleSize(Math.max(1, Math.max(w, h) / 1024));
                          decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
                runOnUiThread(
                    () -> {
                      if (isDestroyed()
                          || !k.equals(selected)
                          || !uri.equals(prefs.getString(k + "photo", null))) return;
                      cachedUri = uri;
                      cachedPhoto = b;
                      view.setImageBitmap(b);
                    });
              } catch (Exception e) {
                runOnUiThread(
                    () -> {
                      if (uri.equals(prefs.getString(k + "photo", null))) {
                        replacePhoto(k, null);
                        note("Photo unavailable. Choose a local image.");
                      }
                    });
              }
            })
        .start();
  }

  void saveScene(String k, String s, int fan) {
    Tone saved = Tone.read(prefs, k);
    sceneEdit = null;
    if (s.startsWith("#")) {
      Set<String> list = new HashSet<>(prefs.getStringSet(k + "library", Collections.emptySet()));
      list.add(s.substring(1));
      prefs.edit().putStringSet(k + "library", list).apply();
    }
    saved
        .save(prefs.edit(), k + s + "b", k + s + "w")
        .putInt(k + s + "f", fan)
        .remove(k + "scene")
        .apply();
    render();
    note("Scene saved for " + title(k));
  }

  void applyScene(String k, String s) {
    if (!radio.ready(false)) return;
    Tone target =
        Tone.read(
            prefs,
            k + s + "b",
            k + s + "w",
            s.equals("Night") ? 8 : s.equals("Relax") ? 48 : 100,
            s.equals("Night") ? 95 : s.equals("Relax") ? 80 : 15);
    int f = prefs.getInt(k + s + "f", -1);
    int before = dialView == null ? -1 : dialView.raw();
    int mix = warmthView == null ? -1 : warmthView.getProgress();
    for (String id : targets(k))
      if (!prefs.getBoolean(id + "estimate", false)) radio.send(id, 16, 0, 0, 0);
    for (String id : targets(k)) {
      Tone old = Tone.read(prefs, id);
      boolean known = prefs.contains(id + "Brightness") || prefs.contains(id + "estimate");
      if (!prefs.getBoolean(id + "estimate", true)) old = new Tone(1, target.w);
      if (!id.equals(k)) prefs.edit().remove(id + "scene").putBoolean(id + "power", true).apply();
      target.store(prefs, id);
      if (known) LightFade.start(radio, id, old, target, 1000, 33);
      else target.send(radio, id);
    }
    target.store(prefs, k);
    prefs.edit().putString(k + "scene", s).putBoolean(k + "power", true).apply();
    if (f >= 0 && f <= maxSpeed(k)) {
      speed(k, f);
      prefs.edit().putInt(k + "speed", f).apply();
    }
    render();
    if (dialView != null && before >= 0 && !dialView.lift.following) {
      dialView.follow(before);
      warmthView.follow(mix);
    }
  }

  void slider(LinearLayout l, String k, String title, int def, int min) {
    int v = prefs.getInt(k + title, def);
    LinearLayout row = box(l, true);
    label(row, title, 16, INK);
    TextView t = label(row, v + "%", 14, MUTED);
    t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    TextView cycle = label(row, "Cycle temp", 14, GOLD);
    cycle.setGravity(17);
    cycle.setMinHeight(dp(38));
    cycle.setOnClickListener(vw -> cycle(k));
    WarmthSlider bar = warmthView = new WarmthSlider(this);
    bar.drag = new ToneDrag(this, k, false);
    bar.setMin(min);
    bar.setMax(255);
    bar.setProgress(Tone.read(prefs, k).w);
    bar.setContentDescription(title);
    bar.setPadding(dp(16), 0, dp(16), 0);
    bar.setSplitTrack(false);
    GradientDrawable track =
        new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            min == 0
                ? dark
                    ? new int[] {0xffb5d8ff, 0xffffe5aa, 0xfff39965}
                    : new int[] {0xff729fcc, 0xffedc279, 0xffcb5a24}
                : new int[] {0xff50394e, 0xff50394e});
    track.setCornerRadius(dp(8));
    LayerDrawable layers =
        new LayerDrawable(
            new Drawable[] {
              track,
              new ClipDrawable(fill(min == 0 ? 0 : GOLD, 6), Gravity.LEFT, ClipDrawable.HORIZONTAL)
            });
    layers.setId(1, android.R.id.progress);
    bar.setProgressDrawable(layers);
    layers.getDrawable(1).setLevel((v - min) * 10000 / (100 - min));
    bar.setMaxHeight(dp(11));
    bar.setMinHeight(dp(11));
    GradientDrawable thumb = fill(Color.TRANSPARENT, 10);
    thumb.setSize(dp(20), dp(20));
    bar.setThumb(thumb);
    LinearLayout trackRow = box(l, true);
    TextView cooler = hold(trackRow, "−", k, 36);
    trackRow.addView(bar, new LinearLayout.LayoutParams(0, dp(48), 1));
    TextView warmer = hold(trackRow, "+", k, 24);
    for (TextView button : new TextView[] {cooler, warmer}) {
      button.setContentDescription(button == cooler ? "Cooler" : "Warmer");
      button.setPadding(0, 0, 0, 0);
      button.setTextSize(22);
      button.setTextColor(button == cooler ? (dark ? 0xffc5e1ff : 0xff385b86) : GOLD);
      button.setBackgroundColor(0);
      button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
    }

    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          boolean dragging;

          public void onStartTrackingTouch(SeekBar s) {
            dragging = true;
          }

          public void onProgressChanged(SeekBar s, int n, boolean user) {
            t.setText(Tone.percent(n) + "%");
            if (user && dragging && !bar.cancelled) bar.drag.move(n);
            else if (user && !dragging) onStopTrackingTouch(s);
          }

          public void onStopTrackingTouch(SeekBar s) {
            dragging = false;
            if (bar.cancelled && bar.lift.active) {
              bar.drag.cancel();
              return;
            }
            bar.drag.finish();
            if (radio.ready(false)) {
              prefs
                  .edit()
                  .putInt(k + title + "8", s.getProgress())
                  .putInt(k + title, Tone.percent(s.getProgress()))
                  .remove(k + "scene")
                  .apply();
              tone(k);
            }
            if (sliding()) refreshAfterSlide = true;
            else render();
          }
        });
  }

  void tone(String k) {
    Tone t = Tone.read(prefs, k);
    for (String id : targets(k)) {
      if (!id.equals(k)) {
        t.store(prefs, id);
        prefs.edit().remove(id + "scene").apply();
      }
      t.send(radio, id);
    }
  }

  void power(String k, boolean on) {
    if (radio.ready(false)) {
      send(k, on ? 16 : 17);
      prefs.edit().putBoolean(k + "power", on).remove(k + "scene").apply();
    }
    render();
  }

  void speed(String k, int n) {
    for (String id : targets(k)) {
      int max = maxSpeed(id);
      int level = group(k) && max == 3 ? (n + 1) / 2 : n;
      radio.send(id, 49, max == 6 ? 32 : 0, level, 0);
      if (!id.equals(k)) prefs.edit().putInt(id + "speed", level).remove(id + "scene").apply();
    }
  }

  void send(String k, int cmd) {
    for (String id : targets(k)) {
      radio.send(id, cmd, 0, 0, 0);
      if (!id.equals(k))
        prefs.edit().putBoolean(id + "power", cmd == 16).remove(id + "scene").apply();
    }
  }

  static final String ALL = "@all";

  boolean group(String k) {
    return k.startsWith("@");
  }

  List<String> devices() {
    List<String> d = new ArrayList<>(names.getAll().keySet());
    d.removeIf(this::group);
    d.sort(Comparator.comparing(k -> names.getString(k, "")));
    return d;
  }

  List<String> targets(String k) {
    if (!group(k)) return Collections.singletonList(k);
    List<String> d = devices();
    if (!k.equals(ALL)) d.retainAll(prefs.getStringSet(k + "members", Collections.emptySet()));
    return d;
  }

  String title(String k) {
    return ALL.equals(k) ? "All devices" : names.getString(k, "");
  }

  List<String> rooms() {
    List<String> d = devices();
    if (d.isEmpty()) return d;
    List<String> groups = new ArrayList<>();
    for (String k : names.getAll().keySet()) if (group(k) && !targets(k).isEmpty()) groups.add(k);
    groups.sort(Comparator.comparing(this::title));
    d.addAll(groups);
    if (devices().size() > 1) d.add(ALL);
    return d;
  }

  void groupEditor(String key) {
    if (!house) {
      go(HOUSE);
      editingGroup = key == null ? "" : key;
      render();
      return;
    }
    List<String> ids = devices();
    String[] labels = new String[ids.size()];
    boolean[] chosen = new boolean[ids.size()];
    List<String> existing = key == null ? Collections.emptyList() : targets(key);
    for (int i = 0; i < ids.size(); i++) {
      labels[i] = title(ids.get(i));
      chosen[i] = existing.contains(ids.get(i));
    }
    EditText input = new EditText(this);
    input.setHint("Group name");
    input.setSingleLine();
    if (key != null) input.setText(title(key));
    editingGroup = key == null ? "" : key;
    LinearLayout card = panel();
    section(card, key == null ? "Create group" : "Edit group");
    card.addView(input, -1, dp(52));
    for (int i = 0; i < ids.size(); i++) {
      int index = i;
      CheckBox check = new CheckBox(this);
      check.setText(labels[i]);
      check.setTextColor(INK);
      check.setMinHeight(dp(48));
      check.setChecked(chosen[i]);
      check.setOnCheckedChangeListener((v, on) -> chosen[index] = on);
      card.addView(check);
    }
    if (key != null)
      small(
          card,
          "Delete group",
          () ->
              confirm(
                  "Delete group?",
                  "Your fixtures will stay paired.",
                  "Delete",
                  () -> {
                    editingGroup = null;
                    forget(key);
                  }));
    LinearLayout actions = box(card, true);
    action(actions, "Cancel", CHIP, () -> go(HOUSE));
    action(
        actions,
        "Save group",
        GOLD,
        () -> {
          String label = input.getText().toString().trim();
          Set<String> picked = new HashSet<>();
          for (int i = 0; i < ids.size(); i++) if (chosen[i]) picked.add(ids.get(i));
          if (label.isEmpty() || label.equalsIgnoreCase("All devices") || picked.isEmpty()) {
            note("Name the group and select at least one fixture");
            return;
          }
          String id = key == null ? "@" + UUID.randomUUID() : key;
          names.edit().putString(id, label).apply();
          prefs.edit().putStringSet(id + "members", picked).remove(id + "scene").apply();
          selected = id;
          go(REMOTE);
        });
  }

  void forget(String key) {
    LightFade.cancel(key);
    replacePhoto(key, null);
    lights.remove(key);
    names.edit().remove(key).apply();
    SharedPreferences.Editor e = prefs.edit();
    for (String f : prefs.getAll().keySet()) if (f.startsWith(key)) e.remove(f);
    if (!group(key))
      for (String g : names.getAll().keySet())
        if (group(g)) {
          Set<String> members =
              new HashSet<>(prefs.getStringSet(g + "members", Collections.emptySet()));
          if (members.remove(key)) {
            e.putStringSet(g + "members", members);
            if (members.isEmpty()) {
              replacePhoto(g, null);
              names.edit().remove(g).apply();
              for (String f : prefs.getAll().keySet()) if (f.startsWith(g)) e.remove(f);
            }
          }
        }
    e.apply();
    Panel.update(this);
    Routine.prune(radio.state);
    if (devices().isEmpty()) stopSync();
    render();
  }

  int maxSpeed(String k) {
    return group(k) ? 6 : prefs.getInt(k + "max", 6);
  }

  void dial(String k, int n) {
    if (radio.ready(false)) {
      if (n == 0) {
        power(k, false);
        return;
      }
      for (String id : targets(k))
        if (!prefs.getBoolean(id + "estimate", true)) radio.send(id, 16, 0, 0, 0);
      prefs
          .edit()
          .putInt(k + "Brightness8", n)
          .putInt(k + "Brightness", Tone.brightness(n))
          .remove(k + "scene")
          .apply();
      tone(k);
    }
    if (sliding()) refreshAfterSlide = true;
    else render();
  }

  void confirm(String title, String body, String ok, Runnable run) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(body)
        .setNegativeButton("Cancel", null)
        .setPositiveButton(ok, (d, i) -> run.run())
        .show();
  }

  Runnable resumeSetup;

  void withBluetooth(boolean scan, Runnable action) {
    String permission =
        scan
            ? android.Manifest.permission.BLUETOOTH_SCAN
            : android.Manifest.permission.BLUETOOTH_ADVERTISE;
    if (checkSelfPermission(permission) != 0
        || checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != 0) {
      resumeSetup =
          () -> {
            if (radio.ready(scan)) action.run();
          };
      requestPermissions(
          new String[] {android.Manifest.permission.BLUETOOTH_CONNECT, permission}, 2);
    } else if (radio.ready(scan)) action.run();
  }

  void learnRemote() {
    scanRemote(null);
  }

  void calibrate(String key) {
    confirm(
        "Learn with " + title(key),
        "Use this fixture’s own remote. FanPilot will try its saved phone formats with the remote’s"
            + " ID. Confirm only if this light responds. Your saved controls stay unchanged.",
        "Listen",
        () -> scanRemote(key));
  }

  void scanRemote(String reference) {
    withBluetooth(true, () -> radio.listen(true, reference));
  }

  void beginTests(Set<String> heard, String reference) {
    heardKeys = new LinkedHashSet<>(heard);
    remoteTest(Remote.guided(heard, reference, prefs.getString("remoteStyle", "")), 0, reference);
  }

  Set<String> heardKeys = Collections.emptySet();

  void confirmRemote(String key, String reference) {
    Set<String> matched = new HashSet<>();
    for (String h : heardKeys)
      if (Remote.guided(Collections.singleton(h), reference, Remote.style(key)).contains(key))
        matched.add(h);
    if (!matched.isEmpty() && reference != null) {
      matched.addAll(prefs.getStringSet(reference + "handsets", Collections.emptySet()));
      prefs.edit().putStringSet(reference + "handsets", matched).apply();
    }

    prefs.edit().putString("remoteStyle", Remote.style(key)).apply();
    if (reference == null) name(key, false);
    else
      confirm(
          "Remote format learned",
          "Your controls for "
              + title(reference)
              + " are unchanged. For each new remote, newer versions go first. This format gets"
              + " priority within its version.",
          "Add another",
          this::learnRemote);
  }

  void remoteTest(List<String> candidates, int index, String reference) {
    String k = candidates.get(index);
    if (reference == null && names.contains(k)) {
      selected = k;
      go(REMOTE);
      note("Already saved as " + title(k));
      return;
    }
    boolean more = index + 1 < candidates.size();
    String format = Remote.label(k);
    LinearLayout controls = box(null, false);
    controls.setPadding(dp(18), dp(12), dp(18), 0);
    TextView feedback =
        label(
            controls,
            (reference == null ? "" : "Testing " + title(reference) + ". ")
                + "Newest versions first. Start at half brightness. Try Night light and Warm to"
                + " check extra controls. Use On only with the light off.",
            15,
            INK);
    LinearLayout row = box(controls, true);
    LinearLayout features = box(controls, true);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle("Test " + (index + 1) + " of " + candidates.size() + " · " + format)
            .setView(controls)
            .setPositiveButton("It worked", null)
            .setNegativeButton("Cancel", null)
            .setNeutralButton(
                more ? "Next format" : "Listen again",
                (d, w) -> {
                  if (more) remoteTest(candidates, index + 1, reference);
                  else scanRemote(reference);
                })
            .show();
    dialog.getButton(-1).setEnabled(false);
    for (int step : new int[] {-1, 1, Remote.SET_LOW, 0, Remote.MOON, Remote.WARM}) {
      action(
          step == 0 || step >= Remote.MOON ? features : row,
          step == Remote.MOON
              ? "Night light"
              : step == Remote.WARM
                  ? "Warm"
                  : step == Remote.SET_LOW
                      ? "Set low"
                      : step == 0 ? "On" : step > 0 ? "Up" : "Down",
          CHIP,
          () -> {
            if (radio.testResult != null) return;
            dialog.getButton(-1).setEnabled(false);
            withBluetooth(
                false,
                () -> {
                  if (!dialog.isShowing()) return;
                  dialog.getButton(-3).setEnabled(false);
                  feedback.setText("Waiting for Android to send the test…");
                  radio.test(
                      k,
                      step,
                      error -> {
                        if (!dialog.isShowing()) return;
                        dialog.getButton(-3).setEnabled(true);
                        dialog.getButton(-1).setEnabled(error == null);
                        feedback.setText(
                            error != null
                                ? error
                                : "Phone sent the test. Only tap It worked if the lamp responded. "
                                    + (more
                                        ? "No change? Try Next format."
                                        : "No change? Keep using your original remote."));
                      });
                });
          });
    }
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              dialog.dismiss();
              confirmRemote(k, reference);
            });
  }

  void learn() {
    withBluetooth(true, radio::listen);
  }

  String versionLabel() {
    try {
      android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
      return "FanPilot " + info.versionName + "  ·  Build " + info.getLongVersionCode();
    } catch (android.content.pm.PackageManager.NameNotFoundException e) {
      return "FanPilot";
    }
  }

  protected void onActivityResult(int req, int code, Intent data) {
    super.onActivityResult(req, code, data);
    if (req == PluginPage.IMPORT || req == PluginPage.EXPORT) {
      plugins.result(req, code, data);
      return;
    }
    if (req == CameraProvider.REQUEST) {
      cameraResult(code);
      return;
    }
    if (req == 8) {
      String key = prefs.getString("photoTarget", null);
      prefs.edit().remove("photoTarget").apply();
      if (code != RESULT_OK || data == null || data.getData() == null) return;
      if (key == null || !rooms().contains(key)) return;
      try {
        getContentResolver()
            .takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        replacePhoto(key, data.getData().toString());
        if (key.equals(selected)) go(REMOTE);
      } catch (SecurityException e) {
        note("Please choose a local image");
      }
      return;
    }
  }

  Set<String> knownSignals() {
    Set<String> known = new HashSet<>();
    for (String k : devices()) known.addAll(Protocol.formats(k));
    return known;
  }

  void choose(Set<String> found) {
    List<String> unseen = new ArrayList<>(found);
    unseen.removeAll(knownSignals());
    List<String> keys = Protocol.discovered(unseen);
    if (keys.isEmpty()) {
      note("No new profiles. Try learning or pairing directly.");
      return;
    }
    go(SETTINGS);
    discovered = keys;
    render();
  }

  List<String> discovered;

  void discoveryPage() {
    pageTitle(
        "Detected devices", "Select the signals you recognize in the order you activated them.");
    LinearLayout card = panel();
    Set<String> choices = new LinkedHashSet<>();
    for (String key : discovered) {
      String signal = Protocol.formats(key).get(0);
      CheckBox check = new CheckBox(this);
      check.setText(
          "Signal "
              + (discovered.indexOf(key) + 1)
              + "  ·  "
              + signal.substring(2, 10)
              + " / "
              + signal.substring(11, 13));
      check.setTextColor(INK);
      check.setMinHeight(dp(52));
      check.setOnCheckedChangeListener(
          (v, on) -> {
            if (on) choices.add(key);
            else choices.remove(key);
          });
      card.addView(check);
    }
    action(
        card,
        "Add selected devices",
        GOLD,
        () -> {
          if (choices.isEmpty()) {
            note("Choose at least one device");
            return;
          }
          for (String key : discovered)
            if (choices.contains(key)) {
              selected = key;
              names.edit().putString(key, "Fixture " + (devices().size() + 1)).apply();
            }
          go(REMOTE);
        });
    small(card, "Cancel", () -> go(SETTINGS));
    status = hint(root, "");
  }

  void add() {
    withBluetooth(
        false,
        () -> {
          String auto;
          do {
            auto = Protocol.automatic(radio.rng.nextInt());
          } while (names.contains(auto));
          name(auto, true);
        });
  }

  void name(String k, boolean fresh) {
    EditText e = new EditText(this);
    e.setSingleLine();
    e.setHint("Living room");
    e.setText(names.getString(k, ""));
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(fresh ? "Automatic pairing" : "Fixture name")
            .setView(e)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(fresh ? "Next" : "Save", null)
            .show();
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              String s = e.getText().toString().trim();
              if (s.isEmpty()) {
                e.setError("Enter a name");
                return;
              }
              dialog.dismiss();
              if (fresh) pairPrompt(k, s);
              else saveFixture(k, s);
            });
  }

  void saveFixture(String k, String s) {
    names.edit().putString(k, s).apply();
    selected = k;
    go(REMOTE);
  }

  void pair(String k) {
    withBluetooth(false, () -> pairPrompt(k, title(k)));
  }

  void pairPrompt(String k, String label) {
    String message =
        (k.startsWith("A-") ? "FanPilot will try all three formats automatically.\n\n" : "")
            + "Switch off power to just this fixture, then switch it back on. Tap Pair within 5"
            + " seconds. Pairing may replace an existing remote.";
    confirm(
        "Pair " + label,
        message,
        "Pair",
        () -> {
          if (!radio.ready(false)) return;
          if (radio.current != null || !radio.queue.isEmpty()) {
            note("Wait for pending commands and try again.");
            return;
          }
          radio.pair(
              k,
              () -> {
                new AlertDialog.Builder(this)
                    .setTitle("Did " + label + " respond?")
                    .setMessage(
                        "Look for a flash or listen for a beep. If the fixture gives no signal,"
                            + " save and try the light controls. You can retry pairing from Edit"
                            + " fixture.")
                    .setPositiveButton("Save & test", (d, w) -> saveFixture(k, label))
                    .setNeutralButton("Retry", (d, w) -> pairPrompt(k, label))
                    .setNegativeButton("Cancel", null)
                    .show();
              });
        });
  }

  boolean house, holding;
  final Runnable refreshHome =
      () -> {
        readEstimates();
        if (plugins.open) return;
        if (sliding()) {
          refreshAfterSlide = true;
          return;
        }
        if (this.draft != null && root.getChildCount() > 0) return;
        if (feedback == null && !holding && this.editingGroup == null && discovered == null)
          render();
      };

  void readEstimates() {
    lights.clear();
    for (String id : devices())
      if (prefs.contains(id + "estimate")) lights.put(id, prefs.getBoolean(id + "estimate", false));
  }

  final Runnable tick =
      new Runnable() {
        public void run() {
          radio.state.expire(System.currentTimeMillis());
          if (linkLabel != null && selected != null) linkLabel.setText(linkStatus(selected));
          if (house && editingGroup == null) render();
          else if (countdown != null && selected != null && !sliding()) {
            if (timerButtonView != null && timerButtonView.isSelected() != hasTimer(selected))
              render();
            else countdown.setText(fanDetail(selected));
          }
          root.postDelayed(this, 15000);
        }
      };
  TextView countdown, timerButtonView;

  final Runnable checkUpdates = () -> updater.check(false);

  public void onStart() {
    isStarted = true;
    super.onStart();
    if (plugins.open && !plugins.editing) render();
    radio.state.expire(System.currentTimeMillis());
    HomeState.listener = refreshHome;
    updater.p.registerOnSharedPreferenceChangeListener(updater.listener);
    root.postDelayed(checkUpdates, 1200);
    SyncRestore.resume(this);
    refreshHome.run();
    root.postDelayed(tick, 15000);
  }

  public void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if ("house".equals(i.getAction())) showHouse(true);
  }

  public void onBackPressed() {
    if (plugins.open) plugins.back();
    else if (feedback != null || discovered != null) go(SETTINGS);
    else if (editingGroup != null) go(HOUSE);
    else if (draft != null && picking >= 0) {
      picking = -1;
      render();
    } else if (sceneEdit != null || draft != null) go(SCENES);
    else if (page != REMOTE) go(REMOTE);
    else super.onBackPressed();
  }

  void showHouse(boolean enabled) {
    go(enabled ? HOUSE : REMOTE);
  }

  String syncTitle() {
    return SyncService.active == null
        ? (SyncRestore.enabled(this) ? "Resume sync" : "Enable background sync")
        : SyncService.active.scan == null ? "Sync · reconnecting" : "Sync · listening";
  }

  void sync() {
    if (SyncService.active != null) {
      confirm(
          "Stop remote sync?",
          "Listening, phone timers, sleep ramps and routines will pause. Fixture timers run"
              + " independently.",
          "Stop",
          this::stopSync);
      return;
    }
    confirm(
        "Background sync",
        "Listen for saved remotes, sync linked phones on Wi-Fi and run routines while FanPilot is"
            + " closed. Sync resumes after restarts and app updates. This uses Bluetooth and"
            + " battery. Android may delay or stop the service. Stop it here or from the"
            + " notification.",
        "Enable",
        () ->
            withBluetooth(
                false,
                () ->
                    withBluetooth(
                        true,
                        () -> {
                          if (Build.VERSION.SDK_INT >= 33
                              && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                                  != 0)
                            requestPermissions(
                                new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 93);
                          else startSync();
                        })));
  }

  void stopSync() {
    prefs.edit().putBoolean(SyncRestore.ENABLED, false).apply();
    stopService(new Intent(this, SyncService.class));
    render();
  }

  void startSync() {
    prefs.edit().putBoolean(SyncRestore.ENABLED, true).apply();
    boolean started = SyncRestore.resume(this);
    render();
    if (!started) note("Sync paused. Check Nearby devices, notifications and battery settings.");
  }

  String fanDetail(String k) {
    String d = detail(k);
    if (d.startsWith("Fan ")) {
      int dot = d.indexOf(" · ");
      return dot == -1 ? "" : d.substring(dot + 3);
    }
    return d;
  }

  String detail(String id) {
    if (group(id)) {
      int timers = 0;
      long soon = Long.MAX_VALUE;
      for (String member : targets(id)) {
        long end =
            Math.max(
                prefs.getLong(member + "deadline", 0), prefs.getLong(member + "phoneTimer", 0));
        if (end > System.currentTimeMillis()) {
          timers++;
          soon = Math.min(end, soon);
        }
      }
      if (timers > 0)
        return timers
            + (timers == 1 ? " timer · " : " timers · next in ")
            + ((soon - System.currentTimeMillis() + 59999) / 60000)
            + " min";
    }

    int speed = prefs.getInt(id + "speed", -1);
    String label =
        prefs.getString(
            id + "mode", speed < 0 ? "Fan unknown" : speed == 0 ? "Fan off" : "Fan " + speed);
    if (prefs.contains(id + "reverse"))
      label += prefs.getBoolean(id + "reverse", false) ? " · Reverse" : " · Forward";
    long end = Math.max(prefs.getLong(id + "deadline", 0), prefs.getLong(id + "phoneTimer", 0));
    if (end > 0)
      label +=
          end <= System.currentTimeMillis()
              ? " · Timer elapsed"
              : " · " + ((end - System.currentTimeMillis() + 59999) / 60000) + " min left";
    if (prefs.getLong(id + "ramp", 0) > 0) label += " · Slowing";
    return label;
  }

  void dashboard() {
    root.setPadding(dp(16), dp(16), dp(16), dp(30));
    label(root, "Whole house", 27, INK);
    if (editingGroup != null) {
      groupEditor(editingGroup.isEmpty() ? null : editingGroup);
      status = hint(root, "");
      return;
    }
    plugins.shortcuts(root);
    label(root, lightSummary(ALL), 14, MUTED);
    LinearLayout actions = box(root, true);
    action(
        actions,
        SyncService.active == null && !SyncRestore.enabled(this) ? "Enable sync" : syncTitle(),
        SyncService.active == null ? GOLD : MINT,
        this::sync);
    powerIcon(
        actions,
        "All off",
        () ->
            confirm(
                "All devices",
                "Turn off every saved light and fan?",
                "All off",
                () -> extra(ALL, 111, 0)));
    status = label(root, "Last commands only · tap a room for controls", 13, MUTED);
    if (prefs.contains("lastError")) {
      TextView warning = label(root, prefs.getString("lastError", "") + " · Dismiss", 14, GOLD);
      warning.setOnClickListener(
          v -> {
            prefs.edit().remove("lastError").apply();
            render();
          });
    }
    LinearLayout right = columns(), left = panelParent;
    int index = 0;
    for (String id : devices()) {
      panelParent = index++ % 2 == 0 ? left : right;
      LinearLayout card = panel(), row = box(card, true);
      TextView name = heading(row, title(id), "lamp");
      name.setMaxLines(1);
      name.setEllipsize(android.text.TextUtils.TruncateAt.END);
      name.setLayoutParams(new LinearLayout.LayoutParams(0, dp(50), 1));
      lightSwitch(row, id);
      Boolean light = lights.get(id);
      String bright =
          prefs.contains(id + "Brightness")
              ? prefs.getInt(id + "Brightness", 0) + "% light · "
              : "";
      label(
          card,
          (light == null ? "Unknown" : light ? "On" : "Off") + "  ·  " + bright + detail(id),
          15,
          INK);
      long changed = prefs.getLong(id + "changed", 0);
      if (changed != 0)
        label(
            card,
            prefs.getString(
                    id + "origin", prefs.getBoolean(id + "heard", false) ? "Remote" : "This phone")
                + " · "
                + android.text.format.DateUtils.getRelativeTimeSpanString(
                    changed, System.currentTimeMillis(), 60000),
            13,
            MUTED);
      card.setOnClickListener(
          v -> {
            selected = id;
            showHouse(false);
          });
      LinearLayout buttons = box(card, true);
      action(
          buttons,
          "Fan off",
          CHIP,
          () -> {
            if (radio.ready(false)) speed(id, 0);
          });
      powerIcon(buttons, "Fan + light off · " + title(id), () -> extra(id, 111, 0));
    }
    panelParent = index++ % 2 == 0 ? left : right;
    LinearLayout groups = panel();
    section(groups, "Groups");
    for (String g : rooms())
      if (group(g)) {
        LinearLayout row = box(groups, true);
        action(
            row,
            title(g),
            CHIP,
            () -> {
              selected = g;
              go(REMOTE);
            });
        if (!ALL.equals(g))
          small(
              row,
              "Edit",
              () -> {
                editingGroup = g;
                render();
                scroll.scrollTo(0, 0);
              });
      }
    small(
        groups,
        "Create group",
        () -> {
          editingGroup = "";
          render();
          scroll.scrollTo(0, 0);
        });
    panelParent = index % 2 == 0 ? left : right;
    LinearLayout home = panel();
    section(home, "House controls");
    action(home, "Lights off only", CHIP, () -> power(ALL, false));
    action(
        home,
        "Add a device",
        GOLD,
        () -> {
          go(SETTINGS);
          scroll.post(
              () -> {
                if (addPanel != null && addPanel.isAttachedToWindow()) {
                  Rect rect = new Rect();
                  addPanel.getDrawingRect(rect);
                  scroll.offsetDescendantRectToMyCoords(addPanel, rect);
                  scroll.scrollTo(0, rect.top);
                }
              });
        });
  }

  TextView hold(LinearLayout row, String text, String k, int direction) {
    Runnable step =
        () -> {
          if (!radio.ready(false) || radio.current != null || !radio.queue.isEmpty()) return;
          for (String id : targets(k)) {
            boolean old = id.endsWith("-FFF000") || id.endsWith("-FFF001");
            int cmd = direction == 20 ? 4 : direction == 40 ? 5 : direction == 24 ? 6 : 7;
            radio.send(id, old ? cmd : 33, old ? 0 : direction, 0, 0);
          }
        };
    TextView b = action(row, text, CHIP, step);
    Runnable repeat =
        new Runnable() {
          public void run() {
            if (holding && b.isAttachedToWindow()) {
              step.run();
              b.postDelayed(this, 480);
            }
          }
        };
    b.setOnLongClickListener(
        v -> {
          holding = true;
          repeat.run();
          return true;
        });
    b.setOnTouchListener(
        (v, e) -> {
          if (e.getActionMasked() == MotionEvent.ACTION_UP
              || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            if (holding) {
              holding = false;
              b.removeCallbacks(repeat);
              root.post(refreshHome);
            }
          }
          return false;
        });
    return b;
  }

  void setTimer(String k, int minutes, boolean phone) {
    if (phone && SyncService.active == null) {
      note("Enable sync first, then choose your timer again.");
      sync();
      return;
    }
    if (minutes == 0) {
      for (String id : targets(k)) prefs.edit().remove(id + "phoneTimer").apply();
      render();
    }
    if (!radio.ready(false)) return;
    for (String id : targets(k)) {
      if (phone && prefs.getLong(id + "deadline", 0) > System.currentTimeMillis()) {
        note("Cancel the fixture timer first.");
        return;
      }
    }
    for (String id : targets(k)) {
      if (phone)
        prefs
            .edit()
            .putLong(id + "phoneTimer", System.currentTimeMillis() + minutes * 60000L)
            .apply();
      else {
        prefs.edit().remove(id + "phoneTimer").apply();
        radio.send(id, 65, minutes, 0, 0);
      }
    }
    render();
    note(
        phone
            ? "Phone will request All off. Keep sync on."
            : minutes == 0
                ? "Cancel requested · verify on fixture"
                : "Timer requested · verify on fixture");
  }

  void ramp(String k) {
    if (SyncService.active == null) {
      note("Enable sync first, then choose slow down.");
      sync();
      return;
    }
    boolean any = false;
    for (String id : targets(k))
      if (prefs.getInt(id + "speed", 0) > 1) {
        prefs.edit().putLong(id + "ramp", System.currentTimeMillis() + 900000).apply();
        any = true;
      }
    note(any ? "Slowing to speed 1 · keep sync on" : "Select speed 2 or higher first.");
    render();
  }

  void pin(String k) {
    prefs.edit().putString("widgetTarget", k).apply();
    Panel.update(this);
    note("Widget controls " + title(k));
  }

  void learnButton(String k) {
    if (SyncService.active == null) {
      note("Enable sync, then choose Learn a button again.");
      sync();
      return;
    }
    AlertDialog listen =
        new AlertDialog.Builder(this)
            .setTitle("Press one button")
            .setMessage(
                "Use the remote linked to "
                    + title(k)
                    + ". Setup and unpair commands are excluded.")
            .setNegativeButton("Cancel", null)
            .show();
    listen.setOnDismissListener(d -> SyncService.learning = null);
    SyncService.learning =
        (source, b) -> {
          if (!listen.isShowing() || !HomeState.matches(prefs, k, source)) return;
          int c = b >>> 24;
          if (!Arrays.asList(
                  4, 5, 6, 7, 9, 16, 17, 18, 19, 21, 22, 33, 35, 49, 50, 51, 65, 71, 72, 81, 111)
              .contains(c)) {
            note("Unsupported button");
            return;
          }
          listen.dismiss();
          EditText input = new EditText(this);
          input.setHint("Button name");
          input.setSingleLine();
          new AlertDialog.Builder(this)
              .setTitle("Save remote button")
              .setView(input)
              .setPositiveButton(
                  "Save",
                  (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (n.isEmpty()) return;
                    Set<String> list =
                        new HashSet<>(prefs.getStringSet(k + "buttons", Collections.emptySet()));
                    list.add(n);
                    prefs
                        .edit()
                        .putStringSet(k + "buttons", list)
                        .putString(k + "btn/" + n, source + "/" + b)
                        .apply();
                    note("Available under Saved buttons");
                  })
              .setNegativeButton("Cancel", null)
              .show();
        };
    root.postDelayed(
        () -> {
          if (listen.isShowing()) listen.dismiss();
        },
        30000);
  }

  void sendButton(String k, String key) {
    String[] parts = prefs.getString(key, "").split("/");
    String source = parts[0];
    int b = Integer.parseInt(parts[1]);
    int c = b >>> 24, a = (b >>> 16) & 255, x = (b >>> 8) & 255, y = b & 255;
    if (source.startsWith("R:1-") && c != 33) {
      if (c == 49 || c == 50) {
        a = c == 50 ? 32 : 0;
        c = 49;
      } else if (c == 21 || c == 51 || c == 65 || c == 81) {
        a = x;
        if (c == 81) c = 65;
      }
    }
    if (radio.ready(false)) radio.sendAs(source, k, c, a, x, y);
  }

  static final int REMOTE = 0, HOUSE = 1, SCENES = 2, SETTINGS = 3;
  int page = REMOTE;
  boolean correcting, advanced, timers;
  String sceneEdit, editingGroup;
  Routine draft;
  int picking = -1;
  LinearLayout shell, nav;
  ScrollView scroll;

  void go(int p) {
    plugins.close();
    visibleCode = null;
    if (feedback != null) {
      feedback.cancel();
      feedback = null;
    }
    discovered = null;
    page = p;
    house = p == HOUSE;
    correcting = false;
    advanced = false;
    timers = false;
    sceneEdit = null;
    editingGroup = null;
    draft = null;
    picking = -1;
    render();
    scroll.scrollTo(0, 0);
  }

  void navigation(boolean empty) {
    nav.removeAllViews();
    String[] text = {"Remote", "House", "Scenes", "Settings"},
        icons = {"fan", "home", "scenes", "gear"};
    for (int i = 0; i < 4; i++) {
      int n = i;
      boolean active = page == i;
      TextView t = action(nav, text[i], CHIP, () -> go(n));
      t.setTextSize(12);
      t.setPadding(0, dp(6), 0, dp(6));
      t.setMinWidth(0);
      t.setSelected(active);
      t.setEnabled(!empty || n == 0 || n == 3);
      int c = active ? GOLD : MUTED;
      t.setTextColor(c);
      t.setAlpha(t.isEnabled() ? 1 : .4f);
      t.setBackground(active ? fill(dark ? 0xff452835 : 0xffd3f1ec, 16) : null);
      t.setCompoundDrawables(null, icon(icons[i], 22, c), null, null);
      t.setCompoundDrawablePadding(dp(3));
    }
    updateIndicator();
  }

  TextView updateNotice;

  void updateIndicator() {
    long version = updater.available();
    if (nav.getChildCount() == 4) {
      TextView gear = (TextView) nav.getChildAt(SETTINGS);
      Drawable image = icon("gear", 22, gear.getCurrentTextColor());
      if (version > 0) {
        GradientDrawable dot = fill(dark ? 0xffff896f : 0xff006e68, 6);
        dot.setStroke(dp(1), dark ? 0xff281521 : 0xffffffff);
        LayerDrawable badge = new LayerDrawable(new Drawable[] {image, dot});
        badge.setLayerInset(0, dp(3), 0, dp(3), 0);
        badge.setLayerInset(1, dp(18), 0, 0, dp(12));
        badge.setBounds(0, 0, dp(28), dp(22));
        image = badge;
      }
      gear.setCompoundDrawables(null, image, null, null);
      gear.setContentDescription(version > 0 ? "Settings, update available" : "Settings");
    }
    if (updateNotice != null) {
      updateNotice.setVisibility(version > 0 ? View.VISIBLE : View.GONE);
      updateNotice.setText("Update available · Build " + version + "  ›");
    }
  }

  TextView section(LinearLayout l, String text) {
    TextView t = label(l, text, 18, INK);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setPadding(dp(4), dp(8), dp(4), dp(8));
    return t;
  }

  TextView hint(LinearLayout l, String text) {
    return label(l, text, 14, MUTED);
  }

  void pageTitle(String title, String subtitle) {
    root.setPadding(dp(16), dp(16), dp(16), dp(24));
    label(root, title, 28, INK);
    if (subtitle != null) hint(root, subtitle);
  }

  void small(LinearLayout l, String text, Runnable run) {
    TextView t = action(l, text, CHIP, run);
    t.setTextColor(GOLD);
    t.setBackgroundColor(0);
    t.setTextSize(14);
    if (l.getOrientation() == LinearLayout.HORIZONTAL) {
      t.setMinWidth(dp(56));
      t.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
    }
  }

  void takePhoto(String k) {
    String old = prefs.getString("cameraToken", null);
    if (old != null) CameraProvider.temp(this, old).delete();
    String token = UUID.randomUUID().toString();
    prefs.edit().putString("cameraToken", token).putString("cameraRoom", k).apply();
    try {
      if (!CameraProvider.temp(this, token).createNewFile()) throw new IOException();
      startActivityForResult(CameraProvider.capture(token), CameraProvider.REQUEST);
    } catch (IOException | RuntimeException e) {
      cameraResult(RESULT_CANCELED);
      note("Couldn’t open the camera. Try Choose photo.");
    }
  }

  void cameraResult(int code) {
    String token = prefs.getString("cameraToken", null), k = prefs.getString("cameraRoom", null);
    if (token == null) return;
    prefs.edit().remove("cameraToken").remove("cameraRoom").apply();
    revokeUriPermission(CameraProvider.uri(token), CameraProvider.GRANTS);
    File capture = CameraProvider.temp(this, token);
    if (code != RESULT_OK || k == null || !rooms().contains(k)) {
      capture.delete();
      return;
    }
    String previous = prefs.getString(k + "photo", null);
    new Thread(
            () -> {
              File saved = CameraProvider.saved(this, token);
              try {
                saveCapture(capture, saved);
                runOnUiThread(
                    () -> {
                      if (!rooms().contains(k)
                          || !Objects.equals(previous, prefs.getString(k + "photo", null))
                          || prefs.contains("cameraToken")) {
                        saved.delete();
                        return;
                      }
                      replacePhoto(k, android.net.Uri.fromFile(saved).toString());
                      if (!isDestroyed() && k.equals(selected)) go(REMOTE);
                      else HomeState.refresh();
                    });
              } catch (Exception ex) {
                saved.delete();
                runOnUiThread(
                    () -> note("Couldn’t save the photo. Your previous background is unchanged."));
              } finally {
                capture.delete();
              }
            },
            "Room photo")
        .start();
  }

  static void saveCapture(File capture, File saved) throws IOException {
    // ImageDecoder applies camera orientation. Re-encoding omits the original EXIF metadata.
    Bitmap image =
        ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(capture),
            (decoder, info, src) -> {
              int edge = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
              decoder.setTargetSampleSize(Math.max(1, (edge + 1599) / 1600));
              decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
    try (FileOutputStream out = new FileOutputStream(saved)) {
      if (!image.compress(Bitmap.CompressFormat.JPEG, 92, out)) throw new IOException();
    } finally {
      image.recycle();
    }
  }

  void replacePhoto(String k, String uri) {
    String old = prefs.getString(k + "photo", null);
    prefs.edit().putString(k + "photo", uri).apply();
    if (old == null || old.equals(uri)) return;
    if (old.equals(cachedUri)) {
      cachedUri = null;
      cachedPhoto = null;
    }
    android.net.Uri u = android.net.Uri.parse(old);
    if ("file".equals(u.getScheme()) && u.getPath() != null) {
      File f = new File(u.getPath());
      if (getFilesDir().equals(f.getParentFile())
          && f.getName().matches("room-[a-f0-9-]{36}[.]jpg")) f.delete();
    }
  }

  void photo(String k) {
    prefs.edit().putString("photoTarget", k).apply();
    startActivityForResult(
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE),
        8);
  }

  LinearLayout addPanel;

  void option(LinearLayout card, String k, String feature, String title) {
    String key = k + feature + "Enabled";
    boolean enabled = prefs.getBoolean(key, false);
    action(
        card,
        title + " · " + (enabled ? "On" : "Off"),
        enabled ? MINT : CHIP,
        () -> {
          prefs.edit().putBoolean(key, !enabled).remove(k + feature + "On").apply();
          render();
        });
  }

  void optionalControl(LinearLayout parent, String k, String feature, String title) {
    if (group(k) || !prefs.getBoolean(k + feature + "Enabled", false)) return;
    LinearLayout row = box(parent, true);
    label(row, title, 15, INK).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.8f));
    String state = k + feature + "On";
    for (boolean on : new boolean[] {true, false}) {
      boolean selected = prefs.contains(state) && prefs.getBoolean(state, false) == on;
      TextView button =
          action(
              row,
              on ? "On" : "Off",
              selected ? MINT : CHIP,
              () -> {
                if (feature.equals("aux"))
                  radio.send(k, on ? Protocol.AUX_ON : Protocol.AUX_OFF, 0, 0, 0);
                else radio.send(k, Protocol.OSCILLATE, on ? 1 : 0, 0, 0);
              });
      button.setContentDescription(title + (on ? " on" : " off"));
      button.setSelected(selected);
    }
  }

  void settingsPage(String k) {
    pageTitle("Settings", null);
    action(root, "Plugins", CHIP, () -> plugins.show(null));
    updateNotice = action(root, "", GOLD, updater::offer);
    updateIndicator();
    LinearLayout secondary = columns(), primary = panelParent;
    if (k != null) {
      LinearLayout card = panel();
      heading(card, title(k), group(k) ? "home" : "lamp");
      if (group(k)) {
        hint(card, targets(k).size() + " devices");
        action(
            card,
            ALL.equals(k) ? "Create group" : "Edit group",
            CHIP,
            () -> groupEditor(ALL.equals(k) ? null : k));
      } else {
        hint(
            card,
            Remote.learned(k)
                ? Remote.label(k)
                : k.startsWith("A-") || k.startsWith("M:")
                    ? "Automatic format"
                    : "V" + k.charAt(0));
        action(card, "Rename", CHIP, () -> name(k, false));
        action(
            card,
            "Test device feedback",
            CHIP,
            () -> {
              feedback = new Feedback(this, k);
              render();
              scroll.scrollTo(0, 0);
            });
        section(card, "Optional controls");
        hint(
            card, "Show only the features this fixture supports. These controls are experimental.");
        option(card, k, "rgb", "RGB lighting");
        option(card, k, "aux", "Auxiliary light");
        option(card, k, "osc", "Fan oscillation");
        section(card, "Fan speeds");
        LinearLayout levels = box(card, true);
        for (int max : new int[] {3, 6})
          action(
              levels,
              max + " speeds",
              maxSpeed(k) == max ? MINT : CHIP,
              () -> {
                prefs.edit().putInt(k + "max", max).apply();
                render();
              });
      }
      section(card, "Room photo");
      LinearLayout photos = box(card, true);
      action(photos, "Take photo", GOLD, () -> takePhoto(k));
      action(photos, "Choose photo", CHIP, () -> photo(k));
      if (prefs.contains(k + "photo"))
        small(
            card,
            "Reset photo",
            () -> {
              replacePhoto(k, null);
              render();
            });
      small(
          card,
          k.equals(prefs.getString("widgetTarget", ""))
              ? "Widget controls this room"
              : "Use for home screen widget",
          () -> {
            pin(k);
            render();
          });
    }
    panelParent = secondary;
    LinearLayout add = panel();
    addPanel = add;
    section(add, "Add a device");
    action(add, "Learn from remote", GOLD, this::learnRemote);
    action(add, "Auto detect", CHIP, this::learn);
    if (k != null) {
      LinearLayout bg = panel();
      section(bg, "Remote sync");
      hint(bg, "Follow saved remotes, sync linked phones and run schedules.");
      action(bg, syncTitle(), SyncService.active == null ? CHIP : MINT, this::sync);
      if (SyncService.active == null && SyncRestore.enabled(this)) {
        hint(
            bg,
            "Sync is saved but paused. Check Nearby devices, notification permissions and battery"
                + " settings.");
        small(bg, "Turn off background sync", this::stopSync);
      }
      if (!group(k)) {
        phoneCard(k);
        panelParent = primary;
        LinearLayout pair = panel();
        int count = prefs.getStringSet(k + "handsets", Collections.emptySet()).size();
        section(pair, "Remote for " + title(k));
        if (count > 0) {
          hint(pair, count + " saved remote signals");
          small(
              pair,
              "Clear extra remotes",
              () ->
                  confirm(
                      "Clear extra remotes?",
                      "Keep the original fixture controls. Remove all additional remote links.",
                      "Clear",
                      () -> {
                        prefs.edit().remove(k + "handsets").apply();
                        render();
                      }));
        }
        action(pair, "Learn with this fixture", CHIP, () -> calibrate(k));
        if (!Remote.learned(k)) action(pair, "Pair at wall switch", CHIP, () -> pair(k));
        action(pair, "Learn a button", CHIP, () -> learnButton(k));
        small(
            pair,
            "Toggle beep · experimental",
            () ->
                confirm(
                    "Toggle fixture beep?",
                    "Only some receivers support this command.",
                    "Send",
                    () -> extra(k, 72, 0)));
      }
    }
    panelParent = k == null || group(k) ? primary : secondary;
    LinearLayout update = panel();
    if (getPackageName().endsWith(".preview")) {
      section(update, "Plugin preview");
      hint(update, "Separate installation · Stable updates disabled");
    } else {
      section(update, "Updates");
      hint(update, versionLabel());
      action(update, "Check for updates", CHIP, () -> updater.check(true));
      action(
          update,
          updater.automatic() ? "Automatic checks · On" : "Automatic checks · Off",
          updater.automatic() ? MINT : CHIP,
          updater::toggleAutomatic);
      hint(update, "Signed updates from GitHub. Android asks before installing.");
      small(update, "Install downloaded update", updater::install);
    }
    if (k != null && !group(k)) small(primary, "Remove " + title(k), () -> removeDevice(k));
    status = hint(root, "");
  }

  TextView linkLabel;
  String visibleCode;

  String linkStatus(String id) {
    if (SyncService.active == null || SyncService.active.phones == null)
      return "Enable background sync on both phones.";
    long seen = prefs.getLong(id + "peerSeen", 0);
    if (System.currentTimeMillis() - seen < 45000 && seen > 0) return "Linked phone nearby";
    if (seen > 0)
      return "Last contact · "
          + android.text.format.DateUtils.getRelativeTimeSpanString(
              seen, System.currentTimeMillis(), 60000);
    return SyncService.active.phones.status;
  }

  void phoneCard(String id) {
    LinearLayout card = panel();
    section(card, "Phone sync · " + title(id));
    String code = prefs.getString(id + "link", "");
    if (code.isEmpty()) {
      hint(
          card,
          "On the same Wi-Fi, enable background sync on both phones. Create a private code here and"
              + " enter it for the same fixture on the other phone. Only estimates are shared.");
      action(card, "Create link code", CHIP, () -> linkPhone(id, PhoneSync.create()));
      EditText field = new EditText(this);
      field.setSingleLine();
      field.setTextColor(INK);
      field.setHintTextColor(MUTED);
      field.setHint("Code from another phone");
      field.setInputType(
          android.text.InputType.TYPE_CLASS_TEXT
              | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
      card.addView(field, new LinearLayout.LayoutParams(-1, -2));
      action(
          card,
          "Use code",
          CHIP,
          () -> {
            String input = field.getText().toString().trim();
            if (!PhoneSync.valid(input)) {
              field.setError("Enter the full 22-character code");
              return;
            }
            for (String other : devices())
              if (input.equals(prefs.getString(other + "link", ""))) {
                field.setError("Already used for " + title(other));
                return;
              }
            linkPhone(id, input);
          });
    } else {
      linkLabel = hint(card, linkStatus(id));
      if (id.equals(visibleCode)) {
        hint(
            card,
            "Keep this code private. Anyone with it on your Wi-Fi can read and change estimates.");
        TextView secret = label(card, code, 16, GOLD);
        secret.setTextIsSelectable(true);
      }
      action(
          card,
          id.equals(visibleCode) ? "Hide code" : "Show link code",
          CHIP,
          () -> {
            visibleCode = id.equals(visibleCode) ? null : id;
            render();
          });
      small(
          card,
          "Unlink this phone",
          () -> {
            prefs.edit().remove(id + "link").remove(id + "peerSeen").apply();
            visibleCode = null;
            render();
          });
    }
  }

  void linkPhone(String id, String code) {
    prefs.edit().putString(id + "link", code).remove(id + "peerSeen").apply();
    visibleCode = id;
    HomeState.publish(false);
    render();
  }

  Boolean powerState(String key) {
    Boolean value = null;
    for (String id : targets(key)) {
      Boolean next = lights.get(id);
      if (next == null || value != null && !next.equals(value)) return null;
      value = next;
    }
    return value;
  }

  void lightSwitch(LinearLayout row, String k) {
    Boolean current = powerState(k);
    Switch sw = new Switch(this);
    sw.setContentDescription("Light for " + title(k));
    sw.setStateDescription(
        current == null
            ? "Unknown or mixed. Tap to turn on."
            : current ? "Estimated on" : "Estimated off");
    sw.setChecked(Boolean.TRUE.equals(current));
    sw.setSwitchMinWidth(dp(60));
    sw.setMinHeight(dp(48));
    sw.setMinWidth(dp(60));
    sw.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
    sw.setPadding(0, 0, 0, 0);
    // Keep the inset inside the thumb bounds. Switch subtracts drawable padding
    // when measuring the thumb, which otherwise leaves it flush with the track.
    int diameter = dp(30);
    Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    thumbPaint.setColor(Color.WHITE);
    sw.setThumbTintList(null);
    sw.setThumbDrawable(
        new Drawable() {
          @Override
          public int getIntrinsicWidth() {
            return diameter;
          }

          @Override
          public int getIntrinsicHeight() {
            return diameter;
          }

          @Override
          public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            canvas.drawCircle(
                bounds.exactCenterX(),
                bounds.exactCenterY(),
                Math.min(bounds.width(), bounds.height()) / 2f - dp(4),
                thumbPaint);
          }

          @Override
          public void setAlpha(int alpha) {
            thumbPaint.setAlpha(alpha);
            invalidateSelf();
          }

          @Override
          public void setColorFilter(ColorFilter filter) {
            thumbPaint.setColorFilter(filter);
            invalidateSelf();
          }

          @Override
          public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
          }
        });
    GradientDrawable track = fill(GOLD, 18);
    track.setSize(dp(60), diameter);
    sw.setTrackDrawable(track);
    sw.setTrackTintList(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
            new int[] {GOLD, (dark ? 0xff735971 : 0xff738485)}));
    sw.setOnCheckedChangeListener((v, on) -> power(k, on));
    LinearLayout.LayoutParams toggleBounds = new LinearLayout.LayoutParams(dp(60), dp(48));
    toggleBounds.setMarginEnd(dp(3));
    row.addView(sw, toggleBounds);
  }

  void correction(LinearLayout l, String k) {
    LinearLayout box = box(l, false);
    hint(box, "Correct the estimate without sending a command.");
    LinearLayout row = box(box, true);
    action(row, "On", CHIP, () -> mark(k, true));
    action(row, "Off", CHIP, () -> mark(k, false));
    action(row, "Unknown", CHIP, () -> mark(k, null));
    if (!group(k)) {
      hint(box, "Correct fan speed");
      LinearLayout fan = box(box, true);
      for (int i = 0; i <= maxSpeed(k); i++) {
        int level = i;
        TextView t =
            action(
                fan,
                i == 0 ? "Off" : "" + i,
                CHIP,
                () -> {
                  long now = System.currentTimeMillis();
                  SharedPreferences.Editor e =
                      prefs
                          .edit()
                          .putInt(k + "speed", level)
                          .remove(k + "mode")
                          .remove(k + "scene")
                          .remove(k + "ramp")
                          .putString(k + "origin", "Corrected")
                          .putLong(k + "changed", now);
                  e.remove(k + "normalActive");
                  PhoneSync.stamp(e, k, now, 3);
                  e.apply();
                  PhoneSync.freeze(prefs, k, 3);
                  HomeState.publish(false);
                  correcting = false;
                  render();
                });
        t.setPadding(0, 0, 0, 0);
        t.setMinWidth(0);
      }
    }
    small(
        box,
        "Send light off only",
        () -> {
          correcting = false;
          power(k, false);
        });
  }

  void fanPanel(LinearLayout l, String k) {
    LinearLayout row = box(l, true);
    for (String mode : new String[] {"Normal", "Breeze", "Sleep"}) {
      int arg = mode.equals("Breeze") ? 2 : mode.equals("Sleep") ? 1 : 0;
      boolean active =
          every(
              k,
              id ->
                  arg == 0
                      ? !prefs.contains(id + "mode")
                          && (prefs.getInt(id + "speed", -1) > 0
                              || prefs.getBoolean(id + "normalActive", false))
                      : mode.equals(prefs.getString(id + "mode", "")));
      highlight(action(row, mode, CHIP, () -> extra(k, 51, arg)), active, MINT);
    }
    highlight(
        action(l, "Slow down every 15 min", CHIP, () -> ramp(k)),
        every(k, id -> prefs.getLong(id + "ramp", 0) > 0),
        MINT);
    hint(l, "Wait for the blades to stop before changing direction.");
    LinearLayout dir = box(l, true);
    for (boolean reverse : new boolean[] {false, true})
      highlight(
          action(dir, reverse ? "Reverse" : "Forward", CHIP, () -> extra(k, 21, reverse ? 1 : 0)),
          every(
              k,
              id ->
                  prefs.contains(id + "reverse")
                      && prefs.getBoolean(id + "reverse", false) == reverse),
          MINT);
    small(
        l,
        "Toggle direction",
        () -> confirm("Toggle direction?", "The fan may start.", "Toggle", () -> extra(k, 71, 0)));
  }

  void timerPanel(LinearLayout l, String k) {
    for (int[] times : new int[][] {{15, 30, 60}, {120, 180, 240}}) {
      LinearLayout row = box(l, true);
      for (int m : times)
        action(row, m < 60 ? m + " min" : m / 60 + " h", CHIP, () -> setTimer(k, m, false));
    }
    hint(l, "Phone timers require background sync.");
    LinearLayout row = box(l, true);
    action(row, "6 h", CHIP, () -> setTimer(k, 360, true));
    action(row, "8 h", CHIP, () -> setTimer(k, 480, true));
    action(
        row,
        "Custom",
        CHIP,
        () -> {
          NumberPicker n = new NumberPicker(this);
          n.setMinValue(15);
          n.setMaxValue(480);
          n.setValue(90);
          new AlertDialog.Builder(this)
              .setTitle("Minutes")
              .setView(n)
              .setPositiveButton("Start", (d, w) -> setTimer(k, n.getValue(), true))
              .setNegativeButton("Cancel", null)
              .show();
        });
    small(l, "Cancel timer", () -> setTimer(k, 0, false));
  }

  void scenePage(String k) {
    if (draft != null) {
      RoutineEditor.edit(this);
      return;
    }
    pageTitle("Scenes", title(k));
    LinearLayout routines = sceneEdit == null ? columns() : root;
    LinearLayout card = panel();
    if (sceneEdit != null) {
      section(card, "Save " + sceneEdit.replaceFirst("^#", ""));
      hint(
          card,
          prefs.getInt(k + "Brightness", 85)
              + "% brightness · "
              + prefs.getInt(k + "Warmth", 50)
              + "% warmth");
      section(card, "Fan speed");
      action(card, "Leave unchanged", CHIP, () -> saveScene(k, sceneEdit, -1));
      LinearLayout speeds = box(card, true);
      for (int i = 0; i <= maxSpeed(k); i++) {
        int f = i;
        TextView t =
            action(speeds, i == 0 ? "Off" : "" + i, CHIP, () -> saveScene(k, sceneEdit, f));
        t.setMinWidth(0);
      }
      small(
          card,
          "Cancel",
          () -> {
            sceneEdit = null;
            render();
          });
      status = hint(root, "");
      return;
    }
    section(card, "Light and fan presets");
    List<String> looks = new ArrayList<>(prefs.getStringSet(k + "library", Collections.emptySet()));
    Collections.sort(looks);
    List<String> entries = new ArrayList<>(Arrays.asList("Relax", "Focus"));
    if (prefs.contains(k + "Nightb")) entries.add("Night");
    for (String n : looks) entries.add("#" + n);
    for (String s : entries) {
      LinearLayout row = box(card, true);
      TextView preset =
          action(
              row,
              s.equals("Night") ? "Saved Night" : s.replaceFirst("^#", ""),
              CHIP,
              () -> applyScene(k, s));
      preset.setSelected(s.equals(prefs.getString(k + "scene", "")));
      preset.setBackground(null);
      preset.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      if (s.equals("Night") || s.equals("Relax") || s.equals("Focus")) {
        preset.setCompoundDrawables(
            icon(
                s.toLowerCase(Locale.ROOT), 24, preset.isSelected() ? GOLD : (dark ? MINT : MUTED)),
            null,
            null,
            null);
        preset.setCompoundDrawablePadding(dp(12));
      } else if (preset.isSelected()) preset.setTextColor(GOLD);
      small(row, "Edit", () -> editScene(s));
      if (s.startsWith("#"))
        small(
            row,
            "Delete",
            () ->
                confirm(
                    "Delete scene?",
                    s.substring(1),
                    "Delete",
                    () -> {
                      looks.remove(s.substring(1));
                      prefs
                          .edit()
                          .putStringSet(k + "library", new HashSet<>(looks))
                          .remove(k + s + "b8")
                          .remove(k + s + "w8")
                          .remove(k + s + "b")
                          .remove(k + s + "w")
                          .remove(k + s + "f")
                          .apply();
                      render();
                    }));
    }
    action(
        card,
        "Save current settings",
        GOLD,
        () -> {
          EditText input = new EditText(this);
          input.setSingleLine();
          input.setHint("Scene name");
          new AlertDialog.Builder(this)
              .setTitle("New scene")
              .setView(input)
              .setPositiveButton(
                  "Next",
                  (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (n.isEmpty()
                        || looks.contains(n)
                        || entries.contains(n)
                        || n.equals("Night")) {
                      note("Choose a new name");
                      return;
                    }
                    editScene("#" + n);
                  })
              .setNegativeButton("Cancel", null)
              .show();
        });
    panelParent = routines;
    RoutineEditor.show(this, k);
    status = hint(root, "");
  }

  void editScene(String s) {
    go(SCENES);
    sceneEdit = s;
    render();
  }

  void savedButtons(LinearLayout l, String k) {
    List<String> list = new ArrayList<>(prefs.getStringSet(k + "buttons", Collections.emptySet()));
    Collections.sort(list);
    if (list.isEmpty()) return;
    section(l, "Saved buttons");
    for (String n : list) {
      String key = k + "btn/" + n;
      LinearLayout row = box(l, true);
      action(row, n, CHIP, () -> sendButton(k, key));
      small(
          row,
          "Delete",
          () ->
              confirm(
                  "Delete button?",
                  n,
                  "Delete",
                  () -> {
                    list.remove(n);
                    prefs
                        .edit()
                        .putStringSet(k + "buttons", new HashSet<>(list))
                        .remove(key)
                        .apply();
                    render();
                  }));
    }
  }
}
