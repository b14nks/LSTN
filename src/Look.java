package local.lstn;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;

final class Look {
  final String name;
  final int bg, panel, fg, muted, accent, secondary, line, radius;
  final Typeface font;

  Look(String n, int b, int p, int f, int m, int a, int s, int l, int r) {
    name = n;
    bg = b;
    panel = p;
    fg = f;
    muted = m;
    accent = a;
    secondary = s;
    line = l;
    radius = r;
    font =
        n.matches("EVA.*|Amber|Phosphor|Blueprint|Industrial|Gameboy|Nothing")
            ? Typeface.MONOSPACE
            : n.matches("Sakura|Bonsai|Oxide|Paper") ? Typeface.SERIF : Typeface.DEFAULT;
  }

  private static Look[] palettes;

  static synchronized Look[] palettes(Context c) {
    if (palettes != null) return palettes;
    android.content.res.TypedArray ids = c.getResources().obtainTypedArray(R.array.palettes);
    try {
      Look[] loaded = new Look[ids.length()];
      for (int i = 0; i < loaded.length; i++) {
        String[] p = c.getResources().getStringArray(ids.getResourceId(i, 0));
        loaded[i] =
            new Look(
                p[0],
                Color.parseColor(p[1]),
                Color.parseColor(p[2]),
                Color.parseColor(p[3]),
                Color.parseColor(p[4]),
                Color.parseColor(p[5]),
                Color.parseColor(p[6]),
                Color.parseColor(p[7]),
                Integer.parseInt(p[8]));
      }
      return palettes = loaded;
    } finally {
      ids.recycle();
    }
  }

  static Look find(Context c, String n) {
    for (Look look : palettes(c)) if (look.name.equals(n)) return look;
    return null;
  }

  Look black;

  static Look current(Context c) {
    android.content.SharedPreferences prefs = c.getSharedPreferences("player", 0);
    String mode = prefs.getString("theme", ThemePolicy.DEVICE);
    String last = prefs.getString(KrnlThemeReceiver.LAST, null);
    boolean dark =
        (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    Look base = find(c, ThemePolicy.resolve(mode, last, dark, name -> find(c, name) != null));
    if (!prefs.getBoolean("amoled", false) || Color.luminance(base.bg) > .25) return base;
    if (base.black == null)
      base.black =
          new Look(
              base.name,
              Color.BLACK,
              base.panel,
              base.fg,
              base.muted,
              base.accent,
              base.secondary,
              base.line,
              base.radius);
    return base.black;
  }
}
