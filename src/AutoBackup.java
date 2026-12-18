package local.lstn;

import android.app.Activity;
import android.app.job.*;
import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.security.keystore.*;
import android.util.Base64;
import android.widget.EditText;
import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;

public final class AutoBackup extends JobService {
  static final int JOB = 317, REQUEST = 80;
  static final String ALIAS = "lstn.automatic";
  volatile boolean stopped;

  static void menu(Main h) {
    SharedPreferences s = h.s.prefs;
    ThemedDialog d = new ThemedDialog(h, "Scheduled backups");
    d.message(
        s.getString("backupState", "Off")
            + "\nAndroid chooses the exact time. Only files created by this schedule are rotated.");
    d.option(
        "Choose backup folder",
        false,
        null,
        () ->
            h.startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(67), REQUEST));
    d.option(
        "Keep last " + s.getInt("keep", 5),
        false,
        null,
        () ->
            h.choose(
                "Retention",
                new String[] {"3 backups", "5 backups", "10 backups"},
                i -> {
                  s.edit().putInt("keep", new int[] {3, 5, 10}[i]).apply();
                  menu(h);
                }));
    if (s.contains("backupTree")) {
      d.option(
          "Back up now",
          false,
          null,
          () ->
              h.task(
                  "Saving scheduled backup",
                  () -> {
                    save(h, s, () -> false);
                    return () -> h.message("Backup saved");
                  },
                  "Could not back up. Choose the folder again."));
      d.option(
          "Disable schedule",
          false,
          null,
          () -> {
            h.getSystemService(JobScheduler.class).cancel(JOB);
            Uri uri = Uri.parse(s.getString("backupTree", ""));
            s.edit().remove("backupTree").remove("wrapped").remove("backupState").apply();
            release(h, uri);
            h.message("Schedule disabled. Files kept.");
          });
    }
    d.action("Close", null);
    d.show();
  }

  static void release(Main h, Uri uri) {
    try {
      h.getContentResolver()
          .releasePersistableUriPermission(
              uri, uri.toString().equals(h.s.prefs.getString(AudioFolder.KEY, "")) ? 2 : 3);
    } catch (Exception ignored) {
    }
  }

  static boolean result(Main h, int req, int result, Intent intent) {
    if (req != REQUEST) return false;
    if (result != Activity.RESULT_OK || intent == null || intent.getData() == null) return true;
    Uri tree = intent.getData();
    ThemedDialog d = new ThemedDialog(h, "Daily backup");
    d.message(
        "Includes private book records. Leave blank only for readable backups. An optional password"
            + " is protected on this device. Keep it for restore.");
    EditText pass = h.vault.password(d), confirm = h.vault.password(d);
    confirm.setHint("Repeat password");
    d.action("Cancel", null);
    d.action(
        "Enable",
        () -> {
          String value = pass.getText().toString();
          if (!value.equals(confirm.getText().toString())) {
            h.message("Passwords differ");
            return;
          }
          try {
            String encrypted = value.isEmpty() ? "" : wrap(value);
            h.getContentResolver().takePersistableUriPermission(tree, 3);
            SharedPreferences s = h.s.prefs;
            String old = s.getString("backupTree", "");
            JobInfo job =
                new JobInfo.Builder(JOB, new ComponentName(h, AutoBackup.class))
                    .setPeriodic(86400000L)
                    .setPersisted(true)
                    .build();
            if (h.getSystemService(JobScheduler.class).schedule(job) != JobScheduler.RESULT_SUCCESS)
              throw new IOException();
            s.edit()
                .putString("backupTree", tree.toString())
                .putString("wrapped", encrypted)
                .putString("backupState", "Daily / waiting for Android")
                .apply();
            if (!old.isEmpty() && !tree.toString().equals(old)) release(h, Uri.parse(old));
            menu(h);
          } catch (Exception e) {
            h.message("Could not enable backup. Choose a writable folder.");
          }
        });
    d.show();
    return true;
  }

  static SecretKey key() throws Exception {
    KeyStore store = KeyStore.getInstance("AndroidKeyStore");
    store.load(null);
    if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
    KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
    g.init(
        new KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM")
            .setEncryptionPaddings("NoPadding")
            .build());
    return g.generateKey();
  }

  static String wrap(String word) throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key());
    return Base64.encodeToString(c.getIV(), 2)
        + ":"
        + Base64.encodeToString(c.doFinal(word.getBytes("UTF-8")), 2);
  }

  static char[] password(String wrapped) throws Exception {
    if (wrapped.isEmpty()) return new char[0];
    String[] parts = wrapped.split(":");
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], 2)));
    return new String(c.doFinal(Base64.decode(parts[1], 2)), "UTF-8").toCharArray();
  }

  static synchronized void save(
      Context h, SharedPreferences s, java.util.function.BooleanSupplier cancel) throws Exception {
    String path = s.getString("backupTree", "");
    if (path.isEmpty()) return;
    Uri tree = Uri.parse(path);
    ContentResolver cr = h.getContentResolver();
    byte[] data = Vault.encode(s.getAll(), true, password(s.getString("wrapped", "")));
    if (cancel.getAsBoolean() || !path.equals(s.getString("backupTree", ""))) return;
    Uri file =
        DocumentsContract.createDocument(
            cr,
            DocumentsContract.buildDocumentUriUsingTree(
                tree, DocumentsContract.getTreeDocumentId(tree)),
            "application/octet-stream",
            "LSTN-" + System.currentTimeMillis() + ".lstn");
    if (file == null) throw new IOException();
    try (OutputStream out = cr.openOutputStream(file, "wt")) {
      out.write(data);
    }
    try (InputStream in = cr.openInputStream(file)) {
      byte[] buf = new byte[16384];
      int n, i = 0;
      while ((n = in.read(buf)) != -1)
        for (int j = 0; j < n; j++)
          if (i >= data.length || buf[j] != data[i++]) throw new IOException();
      if (i != data.length) throw new IOException();
    }
    String index = "saved." + path;
    JSONArray files = new JSONArray(s.getString(index, "[]"));
    files.put(
        new JSONObject()
            .put("uri", file.toString())
            .put(
                "sha",
                Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(data), 2)));
    while (files.length() > s.getInt("keep", 5) && !cancel.getAsBoolean()) {
      try {
        JSONObject entry = files.optJSONObject(0);
        if (entry != null) {
          Uri old = Uri.parse(entry.getString("uri"));
          MessageDigest hash = MessageDigest.getInstance("SHA-256");
          try (InputStream in = cr.openInputStream(old)) {
            byte[] buf = new byte[32768];
            int n, total = 0;
            while ((n = in.read(buf)) != -1) {
              total += n;
              if (total > BackupCodec.LIMIT) break;
              hash.update(buf, 0, n);
            }
          }
          if (entry.getString("sha").equals(Base64.encodeToString(hash.digest(), 2))
              && !DocumentsContract.deleteDocument(cr, old)) break;
        }
      } catch (FileNotFoundException ignored) {
      } catch (Exception e) {
        break;
      }
      files.remove(0);
    }
    s.edit()
        .putString(index, files.toString())
        .putString(
            "backupState",
            "Daily / "
                + java.text.DateFormat.getDateTimeInstance().format(new Date())
                + (files.length() > s.getInt("keep", 5) ? " / cleanup pending" : ""))
        .apply();
  }

  public boolean onStartJob(JobParameters job) {
    stopped = false;
    new Thread(
            () -> {
              SharedPreferences s = getSharedPreferences("player", 0);
              try {
                save(this, s, () -> stopped);
              } catch (Exception e) {
                s.edit()
                    .putString("backupState", "Daily backup failed. Check folder access.")
                    .apply();
              }
              if (!stopped) jobFinished(job, false);
            })
        .start();
    return true;
  }

  public boolean onStopJob(JobParameters job) {
    stopped = true;
    return true;
  }
}
