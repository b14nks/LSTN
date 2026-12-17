package local.lstn;

import java.io.*;
import java.util.*;

final class Index {
  private static final java.util.regex.Pattern AUDIO_FILE =
      java.util.regex.Pattern.compile(
          "(?i)\\.(mp[1234]|m4[abp]|aac|flac|oga|ogg|opus|wav|wave|amr|awb|3gp[p2]?|mka|webm|wma|aiff?|ac3|alac|caf|au|m4r|mpga)$");

  static boolean audioCandidate(String name, String mime) {
    return mime == null
        || mime.isEmpty()
        || mime.equals("application/octet-stream")
        || mime.equals("application/ogg")
        || mime.startsWith("audio/")
        || AUDIO_FILE.matcher(name).find();
  }

  static String folderTitle(String root, List<String> paths) {
    String parent = paths.get(0).substring(0, paths.get(0).lastIndexOf('/') + 1);
    for (String path : paths) {
      while (!path.startsWith(parent)) {
        parent = parent.substring(0, parent.lastIndexOf('/', parent.length() - 2) + 1);
      }
    }
    if (parent.isEmpty()) return root;
    return parent.substring(parent.lastIndexOf('/', parent.length() - 2) + 1, parent.length() - 1);
  }

  static String fingerprint(String provider, String id) {
    try {
      byte[] key = (provider + "\u0000" + id).getBytes(java.nio.charset.StandardCharsets.UTF_8);
      return Base64.getEncoder()
          .encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(key));
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new AssertionError(impossible);
    }
  }

  static int seek(int pos, long delta, int duration) {
    return (int) Math.max(0, Math.min(duration, pos + delta));
  }

  static String fill(String local, String remote) {
    return local.trim().isEmpty() ? remote : local;
  }

  static boolean lookup(String title, String author, boolean cover) {
    return title.isEmpty() || author.isEmpty() || !cover;
  }

  static int natural(String a, String b) {
    int i = 0, j = 0;
    while (i < a.length() && j < b.length()) {
      int x = i++, y = j++;
      if (Character.isDigit(a.charAt(x)) && Character.isDigit(b.charAt(y))) {
        while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
        while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
        String p = a.substring(x, i).replaceFirst("^0+(?!$)", ""),
            q = b.substring(y, j).replaceFirst("^0+(?!$)", "");
        if (p.length() != q.length()) return p.length() - q.length();
        int c = p.compareTo(q);
        if (c != 0) return c;
      } else {
        int c =
            Character.compare(
                Character.toLowerCase(a.charAt(x)), Character.toLowerCase(b.charAt(y)));
        if (c != 0) return c;
      }
    }
    return (a.length() - i) - (b.length() - j);
  }

  final RandomAccessFile f;
  final TreeMap<Integer, String> marks = new TreeMap<>();

  Index(RandomAccessFile file) {
    f = file;
  }

  String str(int n) throws IOException {
    if (n < 0 || n > 4096) throw new IOException();
    byte[] b = new byte[n];
    f.readFully(b);
    return new String(b, "UTF-8").trim();
  }

  int count() throws IOException {
    int n = f.readInt();
    if (n < 0 || n > 10000) throw new IOException();
    return n;
  }

  void add(long ms, String name) {
    if (ms >= 0 && ms < Integer.MAX_VALUE) marks.put((int) ms, name);
  }

  static int sync(int v) {
    return (v & 127) | ((v >> 1) & 16256) | ((v >> 2) & 2080768) | ((v >> 3) & 266338304);
  }

  void id3() throws IOException {
    int version = f.readUnsignedByte();
    f.skipBytes(2);
    long end = Math.min(10L + sync(f.readInt()), f.length());
    for (int i = 0; i < 10000 && f.getFilePointer() + 10 <= end; i++) {
      String k = str(4);
      int size = f.readInt();
      if (version == 4) size = sync(size);
      f.skipBytes(2);
      long next = f.getFilePointer() + size;
      if (size <= 0 || next > end) return;
      if (k.equals("CHAP")) {
        while (f.getFilePointer() < next && f.readByte() != 0) {}
        int time = f.readInt();
        f.skipBytes(12);
        String title = "";
        if (f.getFilePointer() + 11 <= next && str(4).equals("TIT2")) {
          int len = f.readInt();
          if (version == 4) len = sync(len);
          f.skipBytes(2);
          if (len > 1 && len < 4096 && f.getFilePointer() + len <= next) {
            int enc = f.readUnsignedByte();
            byte[] b = new byte[len - 1];
            f.readFully(b);
            title =
                new String(b, new String[] {"ISO-8859-1", "UTF-16", "UTF-16BE", "UTF-8"}[enc % 4])
                    .trim();
          }
        }
        add(time, title);
      }
      f.seek(next);
    }
  }

  // Locate immediate child boxes without reading audio payloads.
  static class Box {
    long start, end;

    Box(long a, long b) {
      start = a;
      end = b;
    }
  }

  List<Box> boxes(Box parent, String type) throws IOException {
    List<Box> list = new ArrayList<>();
    long p = parent.start;
    for (int i = 0; i < 10000 && p + 8 <= parent.end; i++) {
      f.seek(p);
      long n = Integer.toUnsignedLong(f.readInt());
      String k = str(4);
      if (n == 1) n = f.readLong();
      if (n < 8 || n > parent.end - p) break;
      if (type.equals(k)) list.add(new Box(f.getFilePointer(), p + n));
      p += n;
    }
    return list;
  }

  Box path(Box b, String... names) throws IOException {
    for (String k : names) {
      List<Box> l = boxes(b, k);
      if (l.isEmpty()) return null;
      b = l.get(0);
    }
    f.seek(b.start);
    return b;
  }

  void mp4() throws IOException {
    Box movie = path(new Box(0, f.length()), "moov");
    if (movie == null) return;
    Box ch = path(movie, "udta", "chpl");
    if (ch != null) {
      int v = f.readInt();
      if ((v >>> 24) == 1) f.skipBytes(4);
      int n = f.readUnsignedByte();
      for (int i = 0; i < n; i++) add(f.readLong() / 10000, str(f.readUnsignedByte()));
      if (!marks.isEmpty()) return;
    }
    List<Box> tracks = boxes(movie, "trak");
    Set<Integer> ids = new HashSet<>();
    for (Box t : tracks) if (path(t, "tref", "chap") != null) ids.add(f.readInt());
    for (Box t : tracks) {
      if (path(t, "tkhd") == null) continue;
      f.skipBytes(f.readInt() >>> 24 == 1 ? 16 : 8);
      if (!ids.contains(f.readInt())) continue;
      path(t, "mdia", "mdhd");
      f.skipBytes(f.readInt() >>> 24 == 1 ? 16 : 8);
      int scale = f.readInt();
      Box table = path(t, "mdia", "minf", "stbl");
      if (table == null || scale <= 0 || path(table, "stts") == null) continue;
      f.skipBytes(4);
      int runs = count();
      long ticks = 0;
      List<Long> times = new ArrayList<>();
      for (int i = 0; i < runs; i++) {
        int samples = count();
        long dt = Integer.toUnsignedLong(f.readInt());
        for (int j = 0; j < samples && times.size() < 10000; j++) {
          times.add(ticks * 1000 / scale);
          ticks += dt;
        }
      }
      for (long ms : times) add(ms, "");
      if (path(table, "stsz") == null) return;
      f.skipBytes(4);
      int fixed = f.readInt(), n = count();
      int[] sizes = new int[n];
      for (int i = 0; i < n; i++) sizes[i] = fixed == 0 ? f.readInt() : fixed;
      if (path(table, "stsc") == null) return;
      f.skipBytes(4);
      int m = count();
      Map<Integer, Integer> per = new HashMap<>();
      for (int i = 0; i < m; i++) {
        per.put(f.readInt(), count());
        f.skipBytes(4);
      }
      boolean wide = path(table, "co64") != null;
      if (!wide && path(table, "stco") == null) return;
      f.skipBytes(4);
      int chunks = count(), many = 0, s = 0;
      for (int c = 1; c <= chunks; c++) {
        long offset = wide ? f.readLong() : Integer.toUnsignedLong(f.readInt()),
            back = f.getFilePointer();
        many = per.getOrDefault(c, many);
        for (int j = 0; j < many && s < n && s < times.size(); j++, s++) {
          f.seek(offset);
          int len = f.readUnsignedShort();
          if (len <= sizes[s] - 2 && len <= 4096) add(times.get(s), str(len));
          offset += sizes[s];
        }
        f.seek(back);
      }
      return;
    }
  }

  static TreeMap<Integer, String> read(File file) {
    try (RandomAccessFile f = new RandomAccessFile(file, "r")) {
      Index index = new Index(f);
      try {
        if (index.str(3).equals("ID3")) index.id3();
        else index.mp4();
      } catch (IOException ignored) {
      }
      return index.marks;
    } catch (IOException e) {
      return new TreeMap<>();
    }
  }
}
