package local.lstn;

import static android.media.MediaMetadataRetriever.*;

import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import org.json.*;

class Book {
  String id = UUID.randomUUID().toString(), title = "", author = "", fallback;
  int duration, pos;
  long addedAt, playedAt, pausedAt, listened;
  final TreeMap<String, Long> days = new TreeMap<>();
  String series = "", narrator = "", remote = "";
  final TreeMap<Integer, String> categories = new TreeMap<>();
  static final String[] TAGS = {"Uncategorized", "Favorite", "Quote", "Note", "Revisit"};

  String group(String key) {
    String value = "Author".equals(key) ? author : "Narrator".equals(key) ? narrator : series;
    return Index.fill(value.trim(), "Unknown " + key.toLowerCase(Locale.ROOT));
  }

  enum Status {
    NEW("Not started"),
    ACTIVE("In progress"),
    FINISHED("Finished");
    final String label;

    Status(String label) {
      this.label = label;
    }
  }

  Status marked;

  Status status() {
    if (marked != null) return marked;
    if (duration > 0 && pos >= duration) return Status.FINISHED;
    return pos > 0 || playedAt > 0 ? Status.ACTIVE : Status.NEW;
  }

  void started(long now) {
    playedAt = now;
    marked = null;
  }

  void reached(int end) {
    pos = end;
    if (end >= duration) marked = null;
  }

  // Before 1.2.2 only the bounded listening history recorded play times.
  long previousPlay() {
    for (String row : history) {
      if (!row.endsWith("|Played")) continue;
      try {
        return Long.parseLong(row.substring(row.indexOf('|') + 1, row.lastIndexOf('|')));
      } catch (IllegalArgumentException | IndexOutOfBoundsException ignored) {
      }
    }
    return 0;
  }

  TreeMap<Integer, String> tracks = new TreeMap<>(),
      chapters = new TreeMap<>(),
      marks = new TreeMap<>();
  ArrayList<String> history = new ArrayList<>();
  final Set<String> sources = new HashSet<>();

  Book() {}

  int chapterStart(int at) {
    Integer start = chapters.floorKey(Math.min(at, duration - 1));
    return start == null ? 0 : start;
  }

  int chapterEnd(int at) {
    Integer end = chapters.higherKey(chapterStart(at));
    return end == null ? duration : Math.min(duration, end);
  }

  String name() {
    return Index.fill(title, fallback);
  }

  File dir(Context c) {
    return new File(c.getNoBackupFilesDir(), id);
  }

  File art(Context c) {
    return new File(dir(c), "cover.jpg");
  }

  void delete(Context c) {
    File[] files = dir(c).listFiles();
    if (files != null) for (File file : files) file.delete();
    dir(c).delete();
  }

  Book(String data) throws JSONException {
    JSONObject j = new JSONObject(data);
    id = j.getString("id");
    title = j.getString("title");
    fallback = j.getString("fallback");
    author = j.getString("author");
    series = j.optString("series", "");
    narrator = j.optString("narrator", "");
    remote = j.optString("remote", "");
    pausedAt = j.optLong("pausedAt", 0);
    listened = j.optLong("listened", 0);
    JSONObject totals = j.optJSONObject("days");
    if (totals != null)
      for (Iterator<String> keys = totals.keys(); keys.hasNext(); ) {
        String date = keys.next();
        days.put(date, totals.optLong(date));
      }
    if (j.has("categories")) load(j.getJSONObject("categories"), categories);
    duration = j.getInt("duration");
    pos = j.getInt("pos");
    load(j.getJSONObject("tracks"), tracks);
    load(j.getJSONObject("chapters"), chapters);
    load(j.getJSONObject("marks"), marks);
    JSONArray a = j.getJSONArray("history");
    for (int i = 0; i < a.length(); i++) history.add(a.getString(i));
    addedAt = j.optLong("addedAt", 0);
    playedAt = j.has("playedAt") ? j.optLong("playedAt", 0) : previousPlay();
    for (Status value : Status.values())
      if (value.name().equals(j.optString("marked"))) marked = value;
    JSONArray ids = j.optJSONArray("sources");
    if (ids != null) for (int i = 0; i < ids.length(); i++) sources.add(ids.getString(i));
  }

  void load(JSONObject j, Map<Integer, String> map) throws JSONException {
    Iterator<String> it = j.keys();
    while (it.hasNext()) {
      String k = it.next();
      map.put(Integer.valueOf(k), j.getString(k));
    }
  }

  JSONObject encode(Map<Integer, String> map) throws JSONException {
    JSONObject j = new JSONObject();
    for (Integer k : map.keySet()) j.put(k.toString(), map.get(k));
    return j;
  }

  String data() {
    try {
      return new JSONObject()
          .put("id", id)
          .put("title", title)
          .put("fallback", fallback)
          .put("author", author)
          .put("series", series)
          .put("narrator", narrator)
          .put("remote", remote)
          .put("pausedAt", pausedAt)
          .put("listened", listened)
          .put("days", new JSONObject(days))
          .put("categories", encode(categories))
          .put("duration", duration)
          .put("pos", pos)
          .put("addedAt", addedAt)
          .put("playedAt", playedAt)
          .put("marked", marked == null ? null : marked.name())
          .put("tracks", encode(tracks))
          .put("chapters", encode(chapters))
          .put("marks", encode(marks))
          .put("history", new JSONArray(history))
          .put("sources", new JSONArray(sources))
          .toString();
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
  }

  static String tag(MediaMetadataRetriever r, int key) {
    String s = r.extractMetadata(key);
    return s == null ? "" : s.trim();
  }

  static boolean cover(File file, byte[] data) throws IOException {
    return cover(file, data, false);
  }

  static boolean cover(File file, byte[] data, boolean replace) throws IOException {
    if (data == null || (!replace && file.exists())) return false;
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(data, 0, data.length, o);
    o.inJustDecodeBounds = false;
    o.inSampleSize = 1;
    while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 768) o.inSampleSize *= 2;
    Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
    if (b == null) return false;
    File tmp = new File(file.getParent(), "cover.tmp");
    try (FileOutputStream out = new FileOutputStream(tmp)) {
      if (!b.compress(Bitmap.CompressFormat.JPEG, 90, out)) return false;
    }
    return (replace || !file.exists()) && tmp.renameTo(file);
  }

  static int audioDuration(MediaMetadataRetriever r) throws IOException {
    int length = Integer.parseInt(tag(r, METADATA_KEY_DURATION));
    if (length <= 0 || !"yes".equals(tag(r, METADATA_KEY_HAS_AUDIO))) throw new IOException();
    return length;
  }

  void ingest(Context c, List<Uri> uris) throws Exception {
    ingest(c, uris, false);
  }

  void ingest(Context c, List<Uri> uris, boolean ordered) throws Exception {
    if (!dir(c).mkdir()) throw new IOException();
    ContentResolver cr = c.getContentResolver();
    Map<Uri, String> names = new HashMap<>();
    for (Uri u : uris) {
      String name = "Untitled";
      try (Cursor row =
          cr.query(u, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
        if (row != null && row.moveToFirst() && !row.isNull(0))
          name = row.getString(0).replaceFirst("\\.[^.]+$", "");
      }
      names.put(u, name);
    }
    if (!ordered) uris.sort((a, b) -> Index.natural(names.get(a), names.get(b)));
    fallback = names.get(uris.get(0));
    for (Uri u : uris) {
      String part = "part" + tracks.size();
      File f = new File(dir(c), part);
      try (InputStream in = cr.openInputStream(u);
          OutputStream out = new FileOutputStream(f)) {
        byte[] buf = new byte[131072];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
      }
      MediaMetadataRetriever r = new MediaMetadataRetriever();
      try {
        r.setDataSource(f.getPath());
        int length = audioDuration(r);
        if (length > Integer.MAX_VALUE - duration) throw new IOException();
        sources.add(AudioFolder.source(u));
        String label = tag(r, METADATA_KEY_TITLE), album = tag(r, METADATA_KEY_ALBUM);
        title = Index.fill(title, uris.size() == 1 ? Index.fill(label, album) : album);
        author =
            Index.fill(
                author,
                Index.fill(
                    tag(r, METADATA_KEY_AUTHOR),
                    Index.fill(tag(r, METADATA_KEY_ALBUMARTIST), tag(r, METADATA_KEY_ARTIST))));
        if (!art(c).exists()) cover(art(c), r.getEmbeddedPicture());
        tracks.put(duration, part);
        chapters.put(duration, Index.fill(label, names.get(u)));
        for (Map.Entry<Integer, String> m : Index.read(f).entrySet())
          if (m.getKey() < length)
            chapters.put(
                duration + m.getKey(),
                Index.fill(
                    m.getValue(),
                    "Chapter " + (chapters.headMap(duration + m.getKey()).size() + 1)));
        duration += length;
      } finally {
        r.release();
      }
    }
    addedAt = System.currentTimeMillis();
  }
}
