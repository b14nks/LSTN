package local.lstn;

import android.content.*;
import android.media.MediaMetadataRetriever;
import android.os.CancellationSignal;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;

// Only the activity holds credentials. Never follow authenticated redirects or server-provided
// URLs.
final class ServerMenu {
  final Main host;
  String base, key;

  ServerMenu(Main host) {
    this.host = host;
  }

  void show() {
    ThemedDialog d = new ThemedDialog(host, "Audiobookshelf");
    if (key != null) {
      d.message(base);
      d.option("Browse libraries", false, null, this::libraries);
      d.option(
          "Disconnect",
          false,
          null,
          () -> {
            key = null;
            base = null;
            host.s.toast("Disconnected");
          });
      d.action("Close", null);
      d.show();
      return;
    }
    d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    d.message(
        "Connect to your HTTPS server. Credentials stay in memory until you disconnect or this"
            + " screen’s activity closes. Transfers are manual.");
    EditText url = d.entry("", "https://your-server", true);
    EditText secret = d.entry("", "API key or access token", false);
    secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    secret.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
    secret.setSaveEnabled(false);
    d.action("Cancel", null);
    d.action(
        "Connect",
        () -> {
          try {
            String address = endpoint(url.getText().toString().trim());
            String token = secret.getText().toString().trim();
            if (token.isEmpty() || token.contains("\r") || token.contains("\n"))
              throw new IOException();
            base = address;
            key = token;
            libraries();
          } catch (Exception bad) {
            host.s.toast("Use an HTTPS server address and an API key");
          }
        });
    d.show();
  }

  static String endpoint(String address) throws Exception {
    URI u = new URI(address);
    if (!"https".equalsIgnoreCase(u.getScheme())
        || u.getHost() == null
        || u.getUserInfo() != null
        || u.getQuery() != null
        || u.getFragment() != null) throw new IOException();
    return u.toASCIIString().replaceFirst("/+$", "");
  }

  static String id(String value) throws IOException {
    if (!value.matches("[0-9a-zA-Z_-]+")) throw new IOException();
    return value;
  }

  HttpURLConnection connection(String path) throws Exception {
    if (host.s.enabled("offline")) throw new IOException();
    Guard.log(host, "Audiobookshelf");
    HttpURLConnection c = (HttpURLConnection) new URL(base + "/api/" + path).openConnection();
    c.setInstanceFollowRedirects(false);
    c.setUseCaches(false);
    c.setConnectTimeout(12000);
    c.setReadTimeout(25000);
    c.setRequestProperty("Authorization", "Bearer " + key);
    return c;
  }

  void transfer(HttpURLConnection c, OutputStream out, long limit, CancellationSignal cancel)
      throws Exception {
    try {
      if (cancel != null) cancel.setOnCancelListener(c::disconnect);
      int code = c.getResponseCode();
      if (code < 200 || code >= 300) throw new IOException();
      try (InputStream in = c.getInputStream()) {
        byte[] chunk = new byte[65536];
        int n;
        while ((n = in.read(chunk)) != -1) {
          if (cancel != null) cancel.throwIfCanceled();
          if ((limit -= n) < 0) throw new IOException();
          out.write(chunk, 0, n);
        }
      }
    } finally {
      if (cancel != null) cancel.setOnCancelListener(null);
      c.disconnect();
    }
  }

  byte[] bytes(String path) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    transfer(connection(path), out, 12000000, null);
    return out.toByteArray();
  }

  JSONObject get(String path) throws Exception {
    return new JSONObject(new String(bytes(path), "UTF-8"));
  }

  void send(String path, String method, JSONObject data) throws Exception {
    HttpURLConnection c = connection(path);
    try {
      c.setRequestMethod(method);
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/json");
      try (OutputStream out = c.getOutputStream()) {
        out.write(data.toString().getBytes("UTF-8"));
      }
      int code = c.getResponseCode();
      if (code < 200 || code >= 300) throw new IOException();
    } finally {
      c.disconnect();
    }
  }

  void libraries() {
    host.task(
        "Connecting…",
        () -> {
          JSONArray libs = get("libraries").getJSONArray("libraries");
          List<String> ids = new ArrayList<>(), labels = new ArrayList<>();
          for (int i = 0; i < libs.length(); i++) {
            JSONObject l = libs.getJSONObject(i);
            if (!"book".equals(l.optString("mediaType", "book"))) continue;
            ids.add(id(l.getString("id")));
            labels.add(l.getString("name"));
          }
          return () -> {
            if (ids.isEmpty()) host.s.toast("No book libraries found");
            else
              host.choose(
                  "Audiobookshelf", labels.toArray(new String[0]), i -> page(ids.get(i), 0));
          };
        },
        "Connection failed. Check the server, certificate and key.");
  }

  void page(String library, int number) {
    host.task(
        "Loading books…",
        () -> {
          JSONObject response =
              get(
                  "libraries/"
                      + library
                      + "/items?limit=30&page="
                      + number
                      + "&sort=media.metadata.title");
          JSONArray rows = response.getJSONArray("results");
          List<String> ids = new ArrayList<>(), titles = new ArrayList<>();
          for (int i = 0; i < rows.length(); i++) {
            JSONObject item = rows.getJSONObject(i);
            JSONObject m = item.getJSONObject("media").getJSONObject("metadata");
            ids.add(id(item.getString("id")));
            titles.add(m.optString("title", "Untitled"));
          }
          return () -> {
            ThemedDialog d = new ThemedDialog(host, "Server books · " + (number + 1));
            if (number > 0) d.option("Previous page", false, null, () -> page(library, number - 1));
            for (int j = 0; j < ids.size(); j++) {
              String item = ids.get(j), title = titles.get(j);
              d.option(title, false, null, () -> details(item, title));
            }
            if ((number + 1) * 30 < response.optInt("total", 0))
              d.option("Next page", false, null, () -> page(library, number + 1));
            if (ids.isEmpty()) d.message("No books on this page");
            d.action("Close", null);
            d.show();
          };
        },
        "Could not load this library.");
  }

  void details(String item, String title) {
    ThemedDialog d = new ThemedDialog(host, title);
    for (Book b : host.s.available())
      if (b.remote.equals(Index.fingerprint(base, item))) {
        d.message(
            "Downloaded. Receiving replaces your position if available. Sending updates server"
                + " progress and sends bookmark notes. Existing bookmarks at the same second are"
                + " kept.");
        d.option(
            "Open local copy",
            false,
            null,
            () -> {
              host.browsing = false;
              if (b != host.b) host.s.select(b);
              else host.render();
            });
        d.option("Receive progress and bookmarks", false, null, () -> receive(item, b));
        d.option("Send progress and bookmarks", false, null, () -> push(item, b));
        d.action("Close", null);
        d.show();
        return;
      }
    d.message("Download an offline copy to LSTN. Your server files stay unchanged.");
    d.action("Cancel", null);
    d.action("Download", () -> download(item, title));
    d.show();
  }

  static void addMetadata(Book b, JSONObject metadata) {
    b.author = metadata.optString("authorName", "");
    JSONArray authors = metadata.optJSONArray("authors");
    if (authors != null && authors.length() > 0 && authors.optJSONObject(0) != null)
      b.author = authors.optJSONObject(0).optString("name", "");
    JSONArray series = metadata.optJSONArray("series");
    if (series != null && series.length() > 0 && series.optJSONObject(0) != null)
      b.series = series.optJSONObject(0).optString("name", "");
    JSONArray readers = metadata.optJSONArray("narrators");
    if (readers != null) b.narrator = readers.optString(0, "");
  }

  void download(String item, String title) {
    CancellationSignal cancel = new CancellationSignal();
    host.task(
        "Downloading " + title,
        () -> {
          Book b = new Book();
          String path = "items/" + item;
          JSONObject media = get(path + "?expanded=1").getJSONObject("media");
          JSONArray tracks = media.optJSONArray("tracks");
          if (tracks == null || tracks.length() == 0) tracks = media.getJSONArray("audioFiles");
          if (tracks.length() == 0 || !b.dir(host).mkdir()) throw new IOException();
          b.title = b.fallback = title;
          b.remote = Index.fingerprint(base, item);
          try {
            addMetadata(b, media.getJSONObject("metadata"));
            for (int i = 0; i < tracks.length(); i++) {
              cancel.throwIfCanceled();
              JSONObject track = tracks.getJSONObject(i);
              String part = "part" + i;
              File file = new File(b.dir(host), part);
              try (OutputStream out = new FileOutputStream(file)) {
                transfer(
                    connection(path + "/file/" + id(track.getString("ino")) + "/download"),
                    out,
                    file.getParentFile().getUsableSpace() - 16000000,
                    cancel);
              }
              MediaMetadataRetriever r = new MediaMetadataRetriever();
              try {
                r.setDataSource(file.getPath());
                int length = Book.audioDuration(r);
                if (length > Integer.MAX_VALUE - b.duration) throw new IOException();
                b.tracks.put(b.duration, part);
                b.chapters.put(b.duration, track.optString("title", "Track " + (i + 1)));
                for (Map.Entry<Integer, String> mark : Index.read(file).entrySet())
                  if (mark.getKey() < length)
                    b.chapters.put(b.duration + mark.getKey(), mark.getValue());
                b.duration += length;
              } finally {
                r.release();
              }
            }
            JSONArray chapters = media.optJSONArray("chapters");
            if (chapters != null)
              for (int i = 0; i < chapters.length(); i++) {
                JSONObject mark = chapters.getJSONObject(i);
                int at = (int) (1000 * mark.optDouble("start", -1));
                if (at >= 0 && at < b.duration)
                  b.chapters.put(at, mark.optString("title", "Chapter " + (i + 1)));
              }
            cancel.throwIfCanceled();
            if (!media.isNull("coverPath"))
              try {
                Book.cover(b.art(host), bytes(path + "/cover"));
              } catch (Exception ignored) {
              }
            cancel.throwIfCanceled();
            b.addedAt = System.currentTimeMillis();
            return () -> {
              host.s.books.add(0, b);
              host.s.save(b);
              if (host.s.book == null) host.s.select(b);
              host.library();
              host.s.refresh();
              host.s.toast("Downloaded " + title);
            };
          } catch (Exception e) {
            b.delete(host);
            throw e;
          }
        },
        "Download failed. Check download permission, storage and audio format.",
        cancel);
  }

  JSONArray bookmarks(String item) throws Exception {
    return get("me/bookmarks/" + item).getJSONArray("bookmarks");
  }

  void receive(String item, Book b) {
    host.task(
        "Receiving…",
        () -> {
          JSONObject progress =
              get("items/" + item + "?include=progress").optJSONObject("userMediaProgress");
          JSONArray marks = bookmarks(item);
          Map<Integer, String> incoming = new TreeMap<>();
          for (int i = 0; i < marks.length(); i++) {
            JSONObject mark = marks.getJSONObject(i);
            int at = (int) (mark.getDouble("time") * 1000);
            if (at >= 0 && at <= b.duration) incoming.put(at, mark.optString("title", "Bookmark"));
          }
          return () -> {
            if (progress != null) {
              if (b == host.s.book) {
                host.s.endGrace();
                host.s.pause();
                host.s.setSleep(0);
                host.s.log("Before jump");
              }
              b.pos =
                  Index.seek(0, (long) (progress.optDouble("currentTime", 0) * 1000), b.duration);
              b.pausedAt = 0;
              b.marked =
                  progress.optBoolean("isFinished")
                      ? Book.Status.FINISHED
                      : b.pos == 0 ? Book.Status.NEW : null;
              if (b == host.s.book) host.s.publish();
            }
            Set<Integer> existing = new HashSet<>();
            for (int at : b.marks.keySet()) existing.add(at / 1000);
            for (int at : incoming.keySet())
              if (existing.add(at / 1000)) b.marks.put(at, incoming.get(at));
            host.s.save(b);
            host.s.refresh();
            host.s.toast("Received server data");
          };
        },
        "Could not receive progress and bookmarks.");
  }

  void push(String item, Book b) {
    host.s.sample();
    int pos = b.pos;
    boolean finished = b.status() == Book.Status.FINISHED;
    Map<Integer, String> local = new TreeMap<>(b.marks);
    host.task(
        "Sending…",
        () -> {
          JSONArray marks = bookmarks(item);
          Set<Integer> existing = new HashSet<>();
          for (int i = 0; i < marks.length(); i++)
            existing.add(marks.getJSONObject(i).getInt("time"));
          send(
              "me/progress/" + item,
              "PATCH",
              new JSONObject()
                  .put("currentTime", pos / 1000.0)
                  .put("progress", pos / (double) b.duration)
                  .put("duration", b.duration / 1000.0)
                  .put("isFinished", finished));
          for (int at : local.keySet())
            if (existing.add(at / 1000))
              send(
                  "me/item/" + item + "/bookmark",
                  "POST",
                  new JSONObject().put("time", at / 1000).put("title", local.get(at)));
          return () -> host.s.toast("Sent progress and new bookmarks");
        },
        "Transfer incomplete. Some changes may have reached the server.");
  }
}
