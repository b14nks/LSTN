package local.lstn;

import android.net.Uri;
import java.io.*;
import java.util.*;

final class Scan {
  final Main h;
  final AudioFolder folder;
  final Runnable back;
  final Map<String, List<AudioFolder.Track>> groups = new LinkedHashMap<>();
  final Set<String> separate = new HashSet<>();
  final Set<String> excluded = new HashSet<>();

  static String parent(String path) {
    return path.substring(0, path.lastIndexOf('/') + 1);
  }

  static String key(String path) {
    String dir = parent(path);
    String group = dir.replaceFirst("(?i)(^|/)(disc|disk|cd|part)[ _.-]*[0-9]+/$", "$1");
    if (!group.isEmpty() || !dir.equals(group)) return group;
    String name = path.replaceFirst("[.][^.]+$", "");
    String prefix =
        name.replaceFirst("(?i)(^|[ _.-]+)(chapter|track|part|ch)?[ _.-]*[0-9]+([ _.-]+.*)?$", "")
            .trim();
    return prefix.equals(name) ? path : prefix.replaceFirst("[ _.-]+$", "") + "/";
  }

  Scan(Main h, AudioFolder folder, Runnable back) {
    this.h = h;
    this.folder = folder;
    this.back = back;
    boolean selected = false;
    for (AudioFolder.Track t : folder.tracks) selected |= t.selected;
    for (AudioFolder.Track t : folder.tracks)
      if (!selected || t.selected)
        groups.computeIfAbsent(key(t.path), k -> new ArrayList<>()).add(t);
  }

  String title(String key) {
    if (key.equals("/") || key.isEmpty()) return folder.name;
    String value = key.endsWith("/") ? key.substring(0, key.length() - 1) : key;
    return value.substring(value.lastIndexOf('/') + 1);
  }

  void review() {
    ThemedDialog d = new ThemedDialog(h, "Review books");
    int count = 0;
    for (String k : groups.keySet()) {
      int n = groups.get(k).size();
      boolean skip = excluded.contains(k);
      if (!skip) count += separate.contains(k) ? n : 1;
      d.option(
          title(k)
              + "\n"
              + n
              + (n == 1 ? " file   /   " : " files   /   ")
              + (skip ? "Skip" : separate.contains(k) ? "Separate books" : "One book"),
          false,
          null,
          () -> detail(k));
    }
    d.action("Back", back);
    if (count > 0) d.action("Import " + count, this::save);
    d.show();
  }

  void detail(String k) {
    ThemedDialog d = new ThemedDialog(h, title(k));
    for (AudioFolder.Track t : groups.get(k)) d.message(t.path + "   " + h.time(t.duration));
    d.option(
        "One book",
        !excluded.contains(k) && !separate.contains(k),
        null,
        () -> {
          excluded.remove(k);
          separate.remove(k);
          review();
        });
    if (groups.get(k).size() > 1)
      d.option(
          "Separate books",
          separate.contains(k),
          null,
          () -> {
            excluded.remove(k);
            separate.add(k);
            review();
          });
    d.option(
        "Skip",
        excluded.contains(k),
        null,
        () -> {
          excluded.add(k);
          review();
        });
    d.action("Back", this::review);
    d.show();
  }

  void save() {
    List<Uri> all = new ArrayList<>();
    Map<Book, List<Uri>> batches = new LinkedHashMap<>();
    Map<Book, Uri> images = new HashMap<>();
    for (String k : groups.keySet())
      if (!excluded.contains(k)) {
        Book x = null;
        for (AudioFolder.Track t : groups.get(k)) {
          if (x == null || separate.contains(k)) {
            x = new Book();
            batches.put(x, new ArrayList<>());
            if (!separate.contains(k) && groups.get(k).size() > 1) x.title = title(k);
            images.put(x, folder.artwork.getOrDefault(parent(t.path), folder.artwork.get(k)));
          }
          batches.get(x).add(t.uri);
          all.add(t.uri);
        }
      }
    h.extra.check(
        all,
        () ->
            h.task(
                "Importing books",
                () -> {
                  List<Book> added = new ArrayList<>();
                  for (Book x : batches.keySet()) {
                    try {
                      x.ingest(h, batches.get(x), true);
                    } catch (Exception e) {
                      x.delete(h);
                      continue;
                    }
                    Uri image = images.get(x);
                    if (image != null && !x.art(h).exists())
                      try (InputStream in = h.getContentResolver().openInputStream(image);
                          ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                          if (out.size() + n > 16000000) throw new IOException();
                          out.write(buf, 0, n);
                        }
                        Book.cover(x.art(h), out.toByteArray());
                      } catch (Exception ignored) {
                      }
                    added.add(x);
                  }
                  return () -> {
                    if (!added.isEmpty()) {
                      h.s.books.addAll(0, added);
                      for (Book b : added) h.s.save(b);
                      if (h.b == null) h.s.select(added.get(0));
                      h.library();
                      h.s.refresh();
                    }
                    h.message("Imported " + added.size() + " of " + batches.size() + " books");
                  };
                },
                "Import failed. Check storage and folder access."));
  }
}
