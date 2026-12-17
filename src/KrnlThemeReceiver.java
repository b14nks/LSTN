package local.lstn;

import android.content.*;
import android.content.pm.PackageManager;

public final class KrnlThemeReceiver extends BroadcastReceiver {
  static final String MODE = ThemePolicy.FOLLOW;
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
    if (!MODE.equals(prefs.getString("theme", ThemePolicy.DEVICE))) return;
    String name = intent.getStringExtra("theme");
    if (Look.find(context, name) != null) prefs.edit().putString(LAST, name).apply();
  }
}
