package local.lstn;

import android.content.*;
import android.content.pm.PackageManager;

public final class KrnlThemeReceiver extends BroadcastReceiver {
  static final String MODE = "krnl";
  static final String LAST = "krnlPreset";

  static void select(Context context, String mode) {
    boolean follow = MODE.equals(mode);
    context
        .getPackageManager()
        .setComponentEnabledSetting(
            new ComponentName(context, KrnlThemeReceiver.class),
            follow
                ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP);
    context.getSharedPreferences("player", 0).edit().putString("theme", mode).apply();
  }

  @Override
  public void onReceive(Context context, Intent intent) {
    if (!"app.krnl.home.THEME_V1".equals(intent.getAction())) return;
    SharedPreferences prefs = context.getSharedPreferences("player", 0);
    if (!MODE.equals(prefs.getString("theme", "Auto"))) return;
    String name = intent.getStringExtra("theme");
    for (Look palette : Look.palettes(context)) {
      if (palette.name.equals(name)) {
        prefs.edit().putString(LAST, name).apply();
        return;
      }
    }
  }
}
