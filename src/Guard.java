package local.lstn;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import java.util.*;
import org.json.*;

final class Guard {
  final Main h;

  Guard(Main h) {
    this.h = h;
  }

  boolean blocked, pending;
  Runnable later;

  SharedPreferences prefs() {
    return h.getSharedPreferences("player", 0);
  }

  boolean active() {
    return prefs().getBoolean("appLock", false);
  }

  void setup() {
    blocked = active();
    if (blocked) secure();
  }

  void secure() {
    h.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  }

  void change() {
    if (active()) {
      prefs().edit().putBoolean("appLock", false).apply();
      h.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
      h.render();
      return;
    }
    if (!h.getSystemService(KeyguardManager.class).isDeviceSecure()) {
      h.message("Set a device PIN, password or pattern first");
      return;
    }
    prefs().edit().putBoolean("appLock", true).apply();
    secure();
    h.render();
    h.message("App lock enabled");
  }

  void leave() {
    if (!active() || pending) return;
    blocked = true;
    h.root.setVisibility(View.INVISIBLE);
    if (h.openDialog != null) h.openDialog.hide();
    h.dismissNotice();
  }

  void enter() {
    if (!blocked || pending || !h.resumed) return;
    pending = true;
    if (Build.VERSION.SDK_INT >= 30) bio();
    else credential();
  }

  @android.annotation.TargetApi(30)
  void bio() {
    new android.hardware.biometrics.BiometricPrompt.Builder(h)
        .setTitle("Unlock LSTN")
        .setAllowedAuthenticators(
            android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
                | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        .build()
        .authenticate(
            new CancellationSignal(),
            h.getMainExecutor(),
            new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
              public void onAuthenticationSucceeded(
                  android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) {
                unlock();
              }

              public void onAuthenticationError(int code, CharSequence msg) {
                if (!h.isDestroyed()) h.finish();
              }
            });
  }

  void credential() {
    Intent i =
        h.getSystemService(KeyguardManager.class)
            .createConfirmDeviceCredentialIntent("Unlock LSTN", null);
    if (i == null) h.finish();
    else h.startActivityForResult(i, 79);
  }

  boolean result(int request, int result) {
    if (request != 79) return false;
    if (pending && result == Activity.RESULT_OK) unlock();
    else h.finish();
    return true;
  }

  void unlock() {
    if (h.isDestroyed()) return;
    pending = blocked = false;
    h.root.setVisibility(View.VISIBLE);
    if (h.s != null) {
      h.render();
      h.widgetIntent();
    }
    if (h.openDialog != null) h.openDialog.show();
    continueResult();
  }

  void continueResult() {
    if (h.s == null) return;
    Runnable run = later;
    later = null;
    if (run != null) run.run();
  }

  static synchronized void log(Context c, String service) {
    SharedPreferences prefs = c.getSharedPreferences("player", 0);
    if (!prefs.getBoolean("logNetwork", false)) return;
    String[] prior = prefs.getString("requests", "").split("\n");
    StringBuilder out =
        new StringBuilder(
            java.text.DateFormat.getDateTimeInstance(3, 2).format(new Date()) + "   " + service);
    for (int i = 0; i < Math.min(49, prior.length); i++)
      if (!prior[i].isEmpty()) out.append("\n").append(prior[i]);
    prefs.edit().putString("requests", out.toString()).apply();
  }

  void logMenu() {
    ThemedDialog d = new ThemedDialog(h, "Network activity");
    new Controls(h).toggle(d.section(), "logNetwork", "Record service and time", null);
    d.message("Last 50 request attempts. No titles, server addresses or credentials.");
    d.message(prefs().getString("requests", "No records"));
    d.action("Clear", () -> prefs().edit().remove("requests").apply());
    d.action("Close", null);
    d.show();
  }
}
