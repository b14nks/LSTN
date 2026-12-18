package local.lstn;

import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

final class Library {
  final Main h;

  Library(Main h) {
    this.h = h;
  }

  Player p() {
    return h.s;
  }

  String target;

  void actions(ThemedDialog d, Book x) {
    if (!x.archived)
      d.option(
          x.favorite ? "Unpin favorite" : "Pin as favorite",
          false,
          null,
          () -> {
            x.favorite = !x.favorite;
            p().save(x);
            h.render();
          });
    d.option(
        x.hidden.isEmpty() ? "Move to private collection" : "Return to public library",
        false,
        null,
        () -> {
          if (!x.hidden.isEmpty()) {
            privacy(x, "");
            return;
          }
          h.input(
              "Private collection",
              "",
              "Collection name",
              v -> {
                if (!v.isEmpty()) privacy(x, v);
              });
        });
    d.option(x.archived ? "Relink audio" : "Archive or relink", false, null, () -> manage(x));
  }

  void privacy(Book x, String name) {
    x.hidden = name;
    x.queued = 0;
    p().save(x);
    if (x == h.b && !x.visible()) p().select(p().first());
    else if (h.b == null && x.visible()) p().select(x);
    else p().refresh();
  }

  void special(boolean hidden) {
    ThemedDialog d = new ThemedDialog(h, hidden ? "Private collections" : "Archive");
    int n = 0;
    if (hidden)
      d.message(
          "Hidden from the library, widgets, car and search. Backups include these records. Use app"
              + " lock for access control.");
    List<Book> sorted = LibraryOrder.TITLE.sorted(p().books);
    sorted.sort(Comparator.comparing(x -> x.hidden));
    String name = "";
    for (Book x : sorted)
      if (hidden ? !x.hidden.isEmpty() : x.archived && x.hidden.isEmpty()) {
        if (hidden && !x.hidden.equals(name)) {
          d.message(x.hidden);
          name = x.hidden;
        }
        n++;
        d.option(
            x.display() + (x.archived ? "   /   Archived" : ""),
            false,
            null,
            () -> {
              if (x.archived) {
                h.bookOptions(x);
                return;
              }
              ThemedDialog item = new ThemedDialog(h, x.name());
              item.option(
                  "Open player",
                  false,
                  null,
                  () -> {
                    h.page = "";
                    h.browsing = false;
                    p().select(x);
                  });
              item.option("Book options", false, null, () -> h.bookOptions(x));
              item.action("Close", null);
              item.show();
            });
      }
    if (n == 0) d.message(hidden ? "Use a book menu to move it here." : "No archived books.");
    d.action("Close", null);
    d.show();
  }

  void manage(Book x) {
    ThemedDialog d = new ThemedDialog(h, x.name());
    if (!x.archived)
      d.option(
          "Archive audio",
          false,
          null,
          () -> {
            ThemedDialog confirm = new ThemedDialog(h, "Remove private audio?");
            confirm.message(
                "Make sure you still have the original files. This deletes LSTN's audio copy. It"
                    + " keeps the cover, progress, notes and history. Relink the same tracks to"
                    + " listen again.");
            confirm.action("Cancel", null);
            confirm.action(
                "Archive",
                () -> {
                  if (h.b == x) {
                    p().pause();
                    p().release();
                  }
                  x.archived = true;
                  x.queued = 0;
                  if (!p().prefs.edit().putString("book." + x.id, x.data()).commit()) {
                    x.archived = false;
                    h.message("Could not save archive");
                    return;
                  }
                  boolean ok = true;
                  for (String part : x.tracks.values()) {
                    File file = new File(x.dir(h), part);
                    if (file.exists() && !file.delete()) ok = false;
                  }
                  if (h.b == x) p().select(p().first());
                  else p().refresh();
                  h.message(ok ? "Archived" : "Archived. Some files could not be removed.");
                });
            confirm.show();
          });
    d.message(
        "Select the original "
            + x.tracks.size()
            + " track(s) in the same order. Duration and track boundaries must match.");
    String saved = p().prefs.getString(AudioFolder.KEY, null);
    if (saved != null && x.sources.size() == x.tracks.size())
      d.option(
          "Relink from saved folder",
          false,
          null,
          () -> {
            target = x.id;
            android.os.CancellationSignal cancel = new android.os.CancellationSignal();
            Set<String> skip = new HashSet<>();
            for (Book other : p().books) if (other != x) skip.addAll(other.sources);
            h.task(
                "Finding original tracks",
                () -> {
                  AudioFolder folder = new AudioFolder(h, Uri.parse(saved));
                  folder.scan(h, skip, cancel);
                  ArrayList<Uri> original = new ArrayList<>();
                  for (AudioFolder.Track t : folder.tracks)
                    if (x.sources.contains(AudioFolder.source(t.uri))) original.add(t.uri);
                  if (original.size() != x.tracks.size()) throw new IOException();
                  return () -> relink(original, true);
                },
                "Original files not found. Select them manually.",
                cancel);
          });
    d.option(
        "Relink audio",
        false,
        null,
        () -> {
          target = x.id;
          h.startActivityForResult(
              new Intent(Intent.ACTION_OPEN_DOCUMENT)
                  .addCategory(Intent.CATEGORY_OPENABLE)
                  .setType("*/*")
                  .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
              78);
        });
    d.action("Close", null);
    d.show();
  }

  void relink(ArrayList<Uri> files) {
    relink(files, false);
  }

  void relink(ArrayList<Uri> files, boolean ordered) {
    Book match = null;
    for (Book b : p().books) if (b.id.equals(target)) match = b;
    Book x = match;
    target = null;
    if (x == null || files.size() != x.tracks.size()) {
      h.message("Select all original tracks");
      return;
    }
    h.task(
        "Checking audio",
        () -> {
          Book copy = new Book();
          try {
            copy.ingest(h, files, ordered);
            if (copy.duration != x.duration || !copy.tracks.keySet().equals(x.tracks.keySet()))
              throw new IOException();
            Map<Integer, String> parts = new TreeMap<>();
            try {
              for (int at : copy.tracks.keySet()) {
                String part = "link-" + UUID.randomUUID();
                if (!new File(copy.dir(h), copy.tracks.get(at)).renameTo(new File(x.dir(h), part)))
                  throw new IOException();
                parts.put(at, part);
              }
            } catch (Exception e) {
              for (String part : parts.values()) new File(x.dir(h), part).delete();
              throw e;
            }
            return () -> {
              if (h.b == x) {
                p().pause();
                p().release();
              }
              TreeMap<Integer, String> old = x.tracks;
              boolean archived = x.archived;
              Set<String> sources = new HashSet<>(x.sources);
              x.tracks = new TreeMap<>(parts);
              x.sources.clear();
              x.sources.addAll(copy.sources);
              x.archived = false;
              if (!p().prefs.edit().putString("book." + x.id, x.data()).commit()) {
                x.tracks = old;
                x.archived = archived;
                x.sources.clear();
                x.sources.addAll(sources);
                for (String part : parts.values()) new File(x.dir(h), part).delete();
                h.message("Relink failed");
                return;
              }
              for (String part : old.values()) new File(x.dir(h), part).delete();
              if (h.b == null && x.visible()) p().select(x);
              else p().refresh();
              h.message("Audio linked. Position kept.");
            };
          } finally {
            copy.delete(h);
          }
        },
        "Audio does not match or could not be copied. Original record kept.");
  }

  static final String[] types = {
    "Author contains",
    "Under minutes",
    "Remaining under minutes",
    "Status",
    "Missing metadata",
    "Favorites",
    "Series contains"
  };

  boolean matches(Book x, String name) {
    if (name.equals("Missing metadata"))
      return x.title.isEmpty() || x.author.isEmpty() || !x.art(h).exists() || x.series.isEmpty();
    if (name.equals("Favorites")) return x.favorite;
    try {
      JSONArray rule = new JSONArray(p().prefs.getString("smart." + name, "[]"));
      String v = rule.getString(1);
      switch (rule.getInt(0)) {
        case 0:
          return x.author.toLowerCase(Locale.ROOT).contains(v.toLowerCase(Locale.ROOT));
        case 1:
          return x.duration < 60000L * Integer.parseInt(v);
        case 2:
          return x.status() != Book.Status.FINISHED
              && (x.duration - x.pos) / p().rateFor(x) < 60000L * Integer.parseInt(v);
        case 3:
          return x.status().label.equals(v);
        case 6:
          return x.series.toLowerCase(Locale.ROOT).contains(v.toLowerCase(Locale.ROOT));
      }
    } catch (Exception ignored) {
    }
    return false;
  }

  void smart() {
    ThemedDialog d = new ThemedDialog(h, "Smart collections");
    d.option(
        "+ New rule",
        false,
        null,
        () -> {
          String[] labels = {types[0], types[1], types[2], types[3], types[6]};
          h.choose(
              "Match books by",
              labels,
              i -> {
                Main.Text save =
                    v -> {
                      if (v.isEmpty()) return;
                      if ((i == 1 || i == 2) && !v.matches("[1-9][0-9]{0,5}")) {
                        h.message("Use whole minutes");
                        return;
                      }
                      String name = labels[i] + " / " + v;
                      p().prefs
                          .edit()
                          .putString(
                              "smart." + name,
                              new JSONArray().put(i == 4 ? 6 : i).put(v).toString())
                          .apply();
                      smart();
                    };
                if (i == 3)
                  h.choose(
                      "Status",
                      new String[] {"Not started", "In progress", "Finished"},
                      k -> save.accept(Book.Status.values()[k].label));
                else h.input(labels[i], "", i == 1 || i == 2 ? "Minutes" : "Text", save);
              });
        });
    List<String> names = new ArrayList<>(Arrays.asList("Favorites", "Missing metadata"));
    for (String key : p().prefs.getAll().keySet())
      if (key.startsWith("smart.")) names.add(key.substring(6));
    for (String name : names)
      d.option(
          name,
          name.equals(h.group),
          null,
          () -> {
            h.grouping = "Smart";
            h.group = name;
            h.resetShelf();
          });
    if (names.size() > 2)
      d.option(
          "Delete rule",
          false,
          null,
          () ->
              h.choose(
                  "Delete rule",
                  names.subList(2, names.size()).toArray(new String[0]),
                  i -> {
                    String n = names.get(i + 2);
                    p().prefs.edit().remove("smart." + n).apply();
                    if (h.group.equals(n)) h.group = "";
                    h.resetShelf();
                  }));
    d.action("Close", null);
    d.show();
  }

  void random() {
    ArrayList<Book> eligible = new ArrayList<>();
    for (Book x : p().available()) if (x.status() == Book.Status.NEW && inGroup(x)) eligible.add(x);
    if (eligible.isEmpty()) {
      h.message("No unstarted books in this group");
      return;
    }
    Book x = eligible.get(new Random().nextInt(eligible.size()));
    ThemedDialog d = new ThemedDialog(h, x.name());
    d.message(x.author + "   " + h.shortTime(x.duration));
    d.action("Cancel", null);
    d.action("Another", this::random);
    d.action("Play", () -> h.extra.play(x));
    d.show();
  }

  boolean inGroup(Book x) {
    return h.group.isEmpty()
        || (h.grouping.equals("Smart")
            ? matches(x, h.group)
            : h.grouping.equals("Collection")
                ? x.collections.contains(h.group)
                : h.group.equalsIgnoreCase(x.group(h.grouping)));
  }

  String series(Book x) {
    if (x.series.isEmpty() || !p().enabled("seriesProgress")) return "";
    long total = 0, done = 0, left = 0;
    for (Book v : p().books)
      if (v.hidden.equals(x.hidden) && v.series.equalsIgnoreCase(x.series)) {
        total += v.duration;
        long at = v.status() == Book.Status.FINISHED ? v.duration : v.pos;
        done += at;
        left += (long) ((v.duration - at) / p().rateFor(v));
      }
    return total == 0
        ? ""
        : x.series + "   " + done * 100 / total + "%   /   " + h.shortTime(left) + " left";
  }
}
