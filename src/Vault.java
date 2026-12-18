package local.lstn;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class Vault {
  final Main h;

  Vault(Main main) {
    h = main;
  }

  static final int SAVE = 62, READ = 63, MD = 64, TXT = 65, OPTIONS = 66, CSV = 67;
  static final String FLAGS =
      "grid fitCover compact rewind silence haptics focusCover coverGestures fine autoplay fade"
          + " shake recover swipe noDuplicates continue localOnly offline noHistory noStats preview"
          + " bookSeek fixedRewind finishChapter amoled seriesProgress animated transitions edge"
          + " markerShape chapterNumbers speech disconnect booksGoal";
  static final String INTS =
      "columns sleepMinutes shakeThreshold minutesBack gain back forward idle pitch preset0 preset1"
          + " preset2 preset3 preset4 goal period";
  static final String STRINGS =
      "theme krnlPreset libraryOrder libraryFilter tool0 tool1 tool2 tool3";
  int request;
  Uri uri;

  void menu() {
    ThemedDialog d = new ThemedDialog(h, "Local backup");
    d.message(
        "Back up book details, positions, bookmarks, history, statistics and settings. Audio files"
            + " and cover images stay separate. Reimport the same audio before restoring on another"
            + " device.");
    d.option("Scheduled backups", false, null, () -> AutoBackup.menu(h));
    d.option("Export settings only", false, null, () -> pick(OPTIONS, "LSTN-settings.lstn"));
    d.option("Create backup", false, null, () -> pick(SAVE, "LSTN-backup.lstn"));
    d.option("Restore from file", false, null, () -> pick(READ, null));
    d.action("Close", null);
    d.show();
  }

  void notes() {
    h.choose(
        "Export all bookmarks",
        new String[] {"Markdown", "Plain text"},
        i -> pick(i == 0 ? MD : TXT, i == 0 ? "LSTN-notes.md" : "LSTN-notes.txt"));
  }

  void pick(int id, String name) {
    Intent i =
        new Intent(name == null ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(
                name == null
                    ? "*/*"
                    : id == SAVE || id == OPTIONS
                        ? "application/octet-stream"
                        : id == CSV ? "text/csv" : id == MD ? "text/markdown" : "text/plain");
    if (name != null) i.putExtra(Intent.EXTRA_TITLE, name);
    try {
      h.startActivityForResult(i, id);
    } catch (ActivityNotFoundException e) {
      h.message("No document picker available");
    }
  }

  boolean result(int id, int code, Intent data) {
    if (id < SAVE || id > CSV) return false;
    if (code == Activity.RESULT_OK
        && data != null
        && data.getData() != null
        && "content".equals(data.getData().getScheme())) {
      request = id;
      uri = data.getData();
      pending();
    }
    return true;
  }

  void pending() {
    if (uri == null || h.s == null) return;
    Uri dest = uri;
    int id = request;
    uri = null;
    if (id == CSV) {
      Reports.export(h, dest);
      return;
    }
    if (id == MD || id == TXT) {
      export(dest, id, null);
      return;
    }
    ThemedDialog d = new ThemedDialog(h, id == READ ? "Open backup" : "Protect backup");
    d.message(
        id == READ
            ? "Enter the password if encrypted. Leave blank for plain backups."
            : "Leave blank to save readable data. A lost password cannot be recovered.");
    EditText pass = password(d), confirm = id != READ ? password(d) : null;
    if (confirm != null) confirm.setHint("Repeat password");
    d.action("Cancel", null);
    d.action(
        id == READ ? "Review" : "Save",
        () -> {
          String word = pass.getText().toString();
          if (confirm != null && !word.equals(confirm.getText().toString())) {
            h.message("Passwords did not match");
            return;
          }
          if (id == READ) read(dest, word.toCharArray());
          else export(dest, id, word.toCharArray());
        });
    d.show();
  }

  EditText password(ThemedDialog d) {
    EditText f = d.entry("", "Optional password", false);
    f.setInputType(129);
    f.setSaveEnabled(false);
    f.setImportantForAutofill(2);
    return f;
  }

  static Set<String> keys() {
    Set<String> out =
        new HashSet<>(Arrays.asList((FLAGS + " " + INTS + " " + STRINGS + " rate").split(" ")));
    for (String key : Book.TAGS) {
      out.add("label." + key);
      out.add("color." + key);
    }
    return out;
  }

  void export(Uri dest, int id, char[] password) {
    h.s.sample();
    h.s.save();
    Map<String, ?> prefs = h.s.prefs.getAll();
    StringBuilder notes = new StringBuilder();
    if (id == MD || id == TXT)
      for (Book x : h.s.publicBooks())
        if (!x.marks.isEmpty()) {
          notes.append(id == MD ? "## " : "").append(x.name()).append("\n\n");
          for (int at : x.marks.keySet())
            notes
                .append(id == MD ? "- " : "")
                .append(h.time(at))
                .append(" [")
                .append(h.extra.tag(x.categories.getOrDefault(at, Book.TAGS[0])))
                .append("] ")
                .append(x.marks.get(at))
                .append("\n");
          notes.append("\n");
        }
    h.task(
        "Saving file",
        () -> {
          byte[] data;
          if (id == SAVE || id == OPTIONS) {
            data = encode(prefs, id == SAVE, password);
          } else data = notes.toString().getBytes(StandardCharsets.UTF_8);
          try (OutputStream out = h.getContentResolver().openOutputStream(dest, "wt")) {
            out.write(data);
          }
          return () -> h.message("File saved");
        },
        "Could not save. Check storage and the 16 MB backup limit.");
  }

  static byte[] encode(Map<String, ?> prefs, boolean includeBooks, char[] password)
      throws Exception {
    JSONObject obj = new JSONObject(), settings = new JSONObject();
    JSONArray books = new JSONArray();
    Set<String> allowed = keys();
    for (String k : prefs.keySet())
      if (includeBooks && k.startsWith("book.")) books.put(new JSONObject((String) prefs.get(k)));
      else if (allowed.contains(k)) settings.put(k, prefs.get(k));
    byte[] data =
        obj.put("lstn", 1)
            .put("settings", settings)
            .put("books", books)
            .toString()
            .getBytes(StandardCharsets.UTF_8);
    if (password.length > 0) data = BackupCodec.crypt(data, password, true);
    if (data.length > BackupCodec.LIMIT) throw new IOException();
    return data;
  }

  void read(Uri dest, char[] password) {
    h.task(
        "Checking backup",
        () -> {
          ByteArrayOutputStream out = new ByteArrayOutputStream();
          try (InputStream in = h.getContentResolver().openInputStream(dest)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
              if (out.size() + n > BackupCodec.LIMIT) throw new IOException();
              out.write(buf, 0, n);
            }
          }
          byte[] data = out.toByteArray();
          if (password.length > 0) data = BackupCodec.crypt(data, password, false);
          JSONObject obj = new JSONObject(new String(data, StandardCharsets.UTF_8));
          if (obj.getInt("lstn") != 1) throw new IOException();
          JSONArray records = obj.getJSONArray("books");
          List<Book> books = new ArrayList<>();
          for (int i = 0; i < records.length(); i++) {
            Book x = new Book(records.getJSONObject(i).toString());
            BackupCodec.validate(x);
            books.add(x);
          }
          JSONObject settings = obj.getJSONObject("settings");
          return () -> review(books, settings);
        },
        "Invalid backup or password. No changes made.");
  }

  void review(List<Book> books, JSONObject settings) {
    Map<Book, Book> pairs = new LinkedHashMap<>();
    Set<Book> ambiguous = new HashSet<>();
    for (Book from : books) {
      Book found = null;
      int count = 0;
      for (Book to : h.s.books)
        if (BackupCodec.matches(from, to)) {
          found = to;
          count++;
          if (from.id.equals(to.id)) {
            count = 1;
            break;
          }
        }
      if (count == 1) {
        if (pairs.containsKey(found)) ambiguous.add(found);
        pairs.put(found, from);
      }
    }
    for (Book b : ambiguous) pairs.remove(b);
    ThemedDialog d = new ThemedDialog(h, "Restore backup?");
    d.message(
        "Replace settings and saved data for "
            + pairs.size()
            + " matching books. "
            + (books.size() - pairs.size())
            + " unmatched or ambiguous records skipped. Audio, folder access and connection"
            + " permissions stay unchanged.");
    for (Book x : pairs.keySet()) d.message(x.name() + "  /  " + h.time(pairs.get(x).pos));
    d.action("Cancel", null);
    d.action("Restore", () -> restore(pairs, settings));
    d.show();
  }

  void restore(Map<Book, Book> pairs, JSONObject settings) {
    Player p = h.s;
    p.pause();
    p.setSleep(0);
    p.release();
    p.undo = -1;
    p.sound.reset();
    SharedPreferences.Editor e = p.prefs.edit();
    for (String k : keys()) {
      e.remove(k);
      if (!settings.has(k)) continue;
      if (Arrays.asList(FLAGS.split(" ")).contains(k)) e.putBoolean(k, settings.optBoolean(k));
      else if (k.equals("rate")) {
        double rate = settings.optDouble(k, 1);
        if (rate >= .5 && rate <= 3) e.putFloat(k, (float) rate);
      } else if (Arrays.asList(INTS.split(" ")).contains(k) || k.startsWith("color.")) {
        int n = settings.optInt(k, -1);
        int min = 1, max = 99;
        if (k.equals("goal")) {
          min = 0;
          max = 9999;
        } else if (k.equals("period")) {
          min = 0;
          max = 3;
        } else if (k.startsWith("preset")) {
          min = 10;
          max = 60;
        } else if (k.equals("pitch")) {
          min = 80;
          max = 120;
        } else if (k.equals("idle")) {
          min = 0;
          max = 240;
        } else if (k.equals("columns")) {
          min = 2;
          max = 3;
        } else if (k.equals("sleepMinutes")) max = 1440;
        else if (k.equals("minutesBack")) max = 120;
        else if (k.equals("gain")) {
          min = 0;
          max = 12;
        } else if (k.startsWith("color.")) {
          min = 0;
          max = 3;
        }
        if (n >= min && n <= max) e.putInt(k, n);
      } else {
        String v = settings.optString(k, "");
        if (k.startsWith("tool") && !Arrays.asList(Extra.TOOLS).contains(v)) continue;
        if (k.equals("libraryOrder"))
          try {
            LibraryOrder.valueOf(v);
          } catch (Exception ignored) {
            continue;
          }
        e.putString(k, v);
      }
    }
    for (Book old : pairs.keySet()) {
      Book x = pairs.get(old);
      x.id = old.id;
      x.archived = old.archived;
      if (!old.hidden.isEmpty()) x.hidden = old.hidden;
      x.tracks = old.tracks;
      x.remote = old.remote;
      x.sources.clear();
      x.sources.addAll(old.sources);
      p.books.set(p.books.indexOf(old), x);
      if (p.book == old) p.book = x;
      e.putString("book." + x.id, x.data());
    }
    e.apply();
    if (p.book != null && !p.book.visible()) p.select(p.first());
    KrnlThemeReceiver.select(h, p.prefs.getString("theme", ThemePolicy.DEVICE));
    h.server = null;
    h.filter = null;
    for (Book.Status s : Book.Status.values())
      if (s.name().equals(p.prefs.getString("libraryFilter", ""))) h.filter = s;
    h.group = "";
    p.audio();
    h.message("Backup restored");
  }
}
