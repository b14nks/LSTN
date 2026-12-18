package local.lstn;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.SystemClock;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.function.*;

final class Controls {
  final Main h;
  final Look l;
  final Player p;

  Controls(Main host) {
    h = host;
    l = h.l;
    p = h.s;
  }

  void toggle(LinearLayout parent, String key, String text, Runnable changed) {
    Switch sw = new Switch(h);
    sw.setText(text);
    sw.setTextSize(15);
    sw.setTypeface(l.font);
    sw.setTextColor(l.fg);
    sw.setMinHeight(h.dp(50));
    sw.setSwitchPadding(h.dp(12));
    sw.setChecked(key.equals("fixedRewind") ? p.fixed() : p.enabled(key));
    int[][] states = {{android.R.attr.state_checked}, {}};
    sw.setThumbTintList(new ColorStateList(states, new int[] {l.accent, l.muted}));
    sw.setTrackTintList(new ColorStateList(states, new int[] {l.secondary, l.line}));
    sw.setOnCheckedChangeListener(
        (v, on) -> {
          h.feedback(v);
          p.toggleOption(key, on);
          if (changed != null) changed.run();
        });
    parent.addView(sw, -1, -2);
  }

  SeekBar slider(
      LinearLayout parent,
      String name,
      int max,
      int initial,
      IntConsumer preview,
      IntConsumer commit) {
    SeekBar bar = new SeekBar(h);
    bar.setContentDescription(name);
    bar.setMax(max);
    bar.setProgress(initial);
    bar.setThumbTintList(ColorStateList.valueOf(l.accent));
    bar.setProgressTintList(ColorStateList.valueOf(l.accent));
    bar.setProgressBackgroundTintList(ColorStateList.valueOf(l.line));
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          boolean drag;

          public void onStartTrackingTouch(SeekBar v) {
            drag = true;
          }

          public void onProgressChanged(SeekBar v, int value, boolean user) {
            preview.accept(value);
            if (user && !drag) commit.accept(value);
          }

          public void onStopTrackingTouch(SeekBar v) {
            drag = false;
            commit.accept(v.getProgress());
            h.feedback(v);
          }
        });
    parent.addView(bar, -1, h.dp(46));
    preview.accept(initial);
    return bar;
  }

  void audio() {
    ThemedDialog d = new ThemedDialog(h, "Audio");
    if (p.book != null)
      d.option(
          p.personalized()
              ? "This book only   \u00b7   Use defaults"
              : "Defaults   \u00b7   Customize this book",
          false,
          null,
          () -> {
            p.customize(!p.personalized());
            audio();
          });
    LinearLayout c = d.section();
    LinearLayout line = h.row(c);
    SeekBar[] slider = new SeekBar[1];
    Runnable apply = () -> p.rate((10 + slider[0].getProgress()) / 20f);
    TextView minus =
        h.button(
            line,
            "−",
            false,
            () -> {
              slider[0].incrementProgressBy(-1);
              apply.run();
            });
    minus.setContentDescription("Decrease speed by 0.05");
    TextView speed = h.label(line, "", 21, l.accent);
    speed.setTypeface(l.font, Typeface.BOLD);
    TextView plus =
        h.button(
            line,
            "+",
            false,
            () -> {
              slider[0].incrementProgressBy(1);
              apply.run();
            });
    plus.setContentDescription("Increase speed by 0.05");
    slider[0] =
        slider(
            c,
            "Playback speed",
            50,
            Math.round(p.speed * 20) - 10,
            n -> speed.setText(h.rateLabel((n + 10) / 20f)),
            n -> p.rate((n + 10) / 20f));
    LinearLayout presets = h.row(c);
    for (int n : p.sound.presets()) {
      TextView t =
          h.button(
              presets,
              h.rateLabel(n / 20f),
              false,
              () -> {
                slider[0].setProgress(n - 10);
                apply.run();
              });
      h.limit(t, 1);
      t.setAutoSizeTextTypeUniformWithConfiguration(
          10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    }
    h.gap(c, 10);
    TextView gain = h.label(c, "", 14, l.fg);
    gain.setGravity(Gravity.START);
    slider(
        c,
        "Volume boost",
        4,
        p.boost / 3,
        n -> gain.setText("Volume boost  ·  " + (n == 0 ? "Off" : "+" + n * 3 + " dB")),
        n -> {
          p.boost = n * 3;
          p.applyBoost();
          if (p.personalized()) {
            p.book.gain = p.boost;
            p.save();
          } else p.prefs.edit().putInt("gain", p.boost).apply();
          h.render();
          if (p.boost != n * 3) {
            d.dismiss();
            p.toast("Boost unavailable on this device");
          }
        });
    TextView quiet = h.label(c, "Lower your device volume before boosting.", 12, l.muted);
    quiet.setGravity(Gravity.START);
    h.divider(c);
    d.option("Resume   /   " + p.sound.mode(), false, null, () -> p.sound.rewind(h));
    d.option("Pitch, speech and repeat", false, null, () -> p.sound.menu(h));
    toggle(c, "silence", "Skip silence", p::analyze);
    d.option(
        "Skip intervals   -" + p.seconds(false) + "s   +" + p.seconds(true) + "s",
        false,
        null,
        h.extra::intervals);
    d.action("Done", null);
    d.show();
  }

  void sleepOptions(LinearLayout c) {
    toggle(c, "fade", "Fade last 15 seconds", () -> p.adjustSleep(SystemClock.elapsedRealtime()));
    if (p.motion.sensor != null) {
      toggle(
          c,
          "shake",
          "Shake to extend",
          () -> {
            if (!p.enabled("shake")) p.endGrace();
            p.adjustSleep(SystemClock.elapsedRealtime());
          });
    }
  }

  void timer() {
    ThemedDialog d = new ThemedDialog(h, "Sleep timer");
    LinearLayout c = d.section();
    boolean active = p.deadline > 0 || p.sleepAt >= 0;
    if (active)
      h.label(
          c,
          p.sleepAt >= 0
              ? "Stopping at chapter end"
              : h.time(Math.max(0, p.deadline - SystemClock.elapsedRealtime() + 999))
                  + " remaining",
          16,
          l.accent);
    h.button(c, "End of chapter", true, () -> p.setSleep(-1));
    d.option("Stop after more chapters", false, null, () -> p.sound.chapters(h));
    int preferred = p.prefs.getInt("sleepMinutes", 30);
    for (int start : new int[] {0, 3}) {
      LinearLayout line = h.row(c);
      int[] mins = {5, 10, 15, 30, 45, 60};
      for (int i = start; i < start + 3; i++) {
        int m = mins[i];
        h.button(line, m + " min", false, () -> p.setSleep(m));
      }
    }
    d.option("Custom duration  ·  " + preferred + " min", false, null, () -> minutes(true));
    d.separate();
    sleepOptions(d.section());
    d.action("Close", null);
    if (active) d.action("Stop timer", () -> p.setSleep(0));
    else d.action("Start " + preferred + " min", () -> p.setSleep(preferred));
    d.show();
  }

  void minutes(boolean start) {
    ThemedDialog d = new ThemedDialog(h, start ? "Custom timer" : "Default timer");
    d.message("Minutes between 1 and 1,440");
    EditText field = d.entry("" + p.prefs.getInt("sleepMinutes", 30), "Minutes", false);
    field.setInputType(InputType.TYPE_CLASS_NUMBER);
    d.action("Cancel", null);
    TextView save = d.action(start ? "Start" : "Save", () -> {});
    save.setOnClickListener(
        v -> {
          int n = 0;
          try {
            n = Integer.parseInt(field.getText().toString());
          } catch (NumberFormatException ignored) {
          }
          if (n < 1 || n > 1440) {
            field.setError("Enter 1–1440 minutes");
            return;
          }
          d.dismiss();
          if (start) p.setSleep(n);
          else {
            p.prefs.edit().putInt("sleepMinutes", n).apply();
            h.render();
          }
        });
    d.show();
    field.requestFocus();
    field.selectAll();
  }

  static final class Ring extends Drawable {
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Drawable moon;
    final Look theme;
    float fraction;

    Ring(Main h) {
      theme = h.l;
      moon = h.glyph(R.drawable.ic_moon, 20, theme.fg);
      int size = h.dp(26);
      setBounds(0, 0, size, size);
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(h.dp(2));
      paint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void draw(Canvas c) {
      Rect r = getBounds();
      int pad = fraction > 0 ? r.width() / 5 : r.width() / 14;
      moon.setBounds(r.left + pad, r.top + pad, r.right - pad, r.bottom - pad);
      moon.draw(c);
      if (fraction <= 0) return;
      RectF arc = new RectF(r);
      arc.inset(paint.getStrokeWidth(), paint.getStrokeWidth());
      paint.setColor(theme.line);
      c.drawOval(arc, paint);
      paint.setColor(theme.accent);
      c.drawArc(arc, -90, 360 * fraction, false, paint);
    }

    public int getOpacity() {
      return PixelFormat.TRANSLUCENT;
    }

    public void setAlpha(int alpha) {
      paint.setAlpha(alpha);
    }

    public void setColorFilter(ColorFilter f) {
      paint.setColorFilter(f);
    }
  }
}
