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
  String number = "";
  final Set<String> collections = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
  boolean custom, rewind, silence, generated;
  float rate = 1;
  int gain, back = 20, forward = 20, timerStart = -1, timerStop = -1;
  long queued, longest, savedTime, finishedAt;
  boolean favorite, archived;
  Boolean fixedOverride;
  String hidden = "";

  boolean visible() {
    return hidden.isEmpty() && !archived;
  }

  int stopAfter(int count) {
    int end = chapterEnd(pos);
    while (--count > 0 && end < duration) end = chapterEnd(end);
    return end;
  }

  String display() {
    return number.isEmpty() ? name() : "#" + number + "  " + name();
  }

  double ordinal() {
    return number.isEmpty() ? Double.MAX_VALUE : Double.parseDouble(number);
  }

  static String number(String value) {
    if (!value.matches("[0-9]{1,6}([.][0-9]{1,6})?")) return "";
    return new java.math.BigDecimal(value).stripTrailingZeros().toPlainString();
  }

  int interval(boolean ahead) {
    return ahead ? forward : back;
  }

  static int seconds(int n) {
    return Math.max(1, Math.min(99, n));
  }

  static Book next(List<Book> books, Book current, boolean seriesOnly) {
    Book result = null;
    for (Book x : books) {
      if (!x.visible() || x == current || x.status() == Status.FINISHED) continue;
      if (seriesOnly) {
        if (current.series.isEmpty()
            || !current.series.equalsIgnoreCase(x.series)
            || x.number.isEmpty()
            || current.ordinal() >= x.ordinal()) continue;
        if (result == null || result.ordinal() > x.ordinal()) result = x;
      } else if (x.queued > 0 && (result == null || x.queued < result.queued)) result = x;
    }
    return result;
  }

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
    number = number(j.optString("number", ""));
    JSONArray shelves = j.optJSONArray("collections");
    if (shelves != null)
      for (int i = 0; i < shelves.length(); i++) collections.add(shelves.getString(i));
    custom = j.optBoolean("custom");
    rewind = j.optBoolean("rewind");
    silence = j.optBoolean("silence");
    generated = j.optBoolean("generated");
    rate = (float) Math.max(.5, Math.min(3, j.optDouble("rate", 1)));
    gain = Math.max(0, Math.min(12, j.optInt("gain")));
    back = seconds(j.optInt("back", 20));
    forward = seconds(j.optInt("forward", 20));
    longest = j.optLong("longest");
    savedTime = j.optLong("savedTime");
    finishedAt = j.optLong("finishedAt");
    if (j.has("fixedOverride")) fixedOverride = j.optBoolean("fixedOverride");
    favorite = j.optBoolean("favorite");
    archived = j.optBoolean("archived");
    hidden = j.optString("hidden", "");
    queued = j.optLong("queued");
    timerStart = j.optInt("timerStart", -1);
    timerStop = j.optInt("timerStop", -1);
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
          .put("number", number)
          .put("collections", new JSONArray(collections))
          .put("custom", custom)
          .put("rewind", rewind)
          .put("silence", silence)
          .put("generated", generated)
          .put("rate", rate)
          .put("gain", gain)
          .put("back", back)
          .put("forward", forward)
          .put("queued", queued)
          .put("longest", longest)
          .put("savedTime", savedTime)
          .put("finishedAt", finishedAt)
          .put("fixedOverride", fixedOverride)
          .put("favorite", favorite)
          .put("hidden", hidden)
          .put("archived", archived)
          .put("timerStart", timerStart)
          .put("timerStop", timerStop)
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
