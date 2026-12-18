package local.lstn;

import java.io.*;
import java.util.*;

class EngineTest {
  static void check(boolean ok) {
    if (!ok) throw new AssertionError();
  }

  static void library() {
    Book two = new Book(), ten = new Book();
    two.fallback = "Book 2";
    two.duration = 100;
    two.pos = 70;
    ten.title = "Book 10";
    ten.author = "Jane Austen";
    ten.duration = 200;
    ten.pos = 90;
    List<Book> books = Arrays.asList(ten, two);
    check(LibraryOrder.TITLE.sorted(books).get(0) == two);
    check(LibraryOrder.REVERSE.sorted(books).get(0) == ten);
    check(LibraryOrder.AUTHOR.sorted(books).get(0) == ten);
    check(LibraryOrder.PROGRESS.sorted(books).get(0) == two);
    check(LibraryOrder.SHORT.sorted(books).get(0) == two);
    check(LibraryOrder.LONG.sorted(books).get(0) == ten);
    check(books.get(0) == ten);
    List<Book> results = new ArrayList<>();
    LibraryOrder.filter(books, "  AUST  10 ", null, results);
    check(results.equals(Collections.singletonList(ten)));
    LibraryOrder.filter(books, "unknown", null, results);
    check(results.isEmpty());
    LibraryOrder.filter(books, " ", null, results);
    check(results.equals(books));
    two.addedAt = 50;
    ten.addedAt = 20;
    check(LibraryOrder.ADDED.sorted(books).get(0) == two);
    two.history.addAll(Arrays.asList("0|80|Before jump", "1|bad|Played", "0|25|Played"));
    check(two.previousPlay() == 25);
    two.started(10);
    ten.started(20);
    check(LibraryOrder.PLAYED.sorted(books).get(0) == ten);
    check(two.status() == Book.Status.ACTIVE);
    two.marked = Book.Status.NEW;
    ten.marked = Book.Status.FINISHED;
    LibraryOrder.filter(books, "aust", Book.Status.NEW, results);
    check(results.isEmpty());
    LibraryOrder.filter(books, null, Book.Status.NEW, results);
    check(results.equals(Collections.singletonList(two)));
    LibraryOrder.filter(books, "aust", Book.Status.FINISHED, results);
    check(results.equals(Collections.singletonList(ten)));
    check(ten.pos == 90 && ten.playedAt == 20);
    two.started(40);
    check(two.status() == Book.Status.ACTIVE && two.pos == 70);
    check(LibraryOrder.PLAYED.sorted(books).get(0) == two);
    two.reached(100);
    check(two.status() == Book.Status.FINISHED);
    two.marked = Book.Status.ACTIVE;
    check(two.status() == Book.Status.ACTIVE && two.pos == 100);
    check(new Book().status() == Book.Status.NEW);
    two.chapters.put(0, "Start");
    two.chapters.put(40, "Middle");
    two.chapters.put(80, "Last");
    check(two.chapterStart(39) == 0 && two.chapterEnd(39) == 40);
    check(two.chapterStart(40) == 40 && two.chapterEnd(40) == 80);
    check(two.chapterStart(100) == 80 && two.chapterEnd(100) == 100);
    ten.chapters.put(0, "Only");
    check(ten.chapterStart(10) == 0 && ten.chapterEnd(10) == 200);
  }

  static void update16() throws Exception {
    Book a = new Book(), b = new Book(), c = new Book();
    a.series = b.series = c.series = "Test";
    a.number = "1";
    b.number = Book.number("1.50");
    c.number = "10";
    List<Book> books = Arrays.asList(c, b, a);
    check(b.number.equals("1.5") && Book.number("NaN").isEmpty() && Book.number("-1").isEmpty());
    check(LibraryOrder.SERIES.sorted(books).equals(Arrays.asList(a, b, c)));
    check(Book.next(books, a, true) == b);
    a.queued = 1;
    c.queued = 2;
    b.queued = 3;
    check(Book.next(books, a, false) == c);
    c.marked = Book.Status.FINISHED;
    check(Book.next(books, a, false) == b);
    check(Book.seconds(0) == 1 && Book.seconds(200) == 99 && a.interval(false) == 20);
    a.fallback = b.fallback = "Audio";
    a.duration = b.duration = 123;
    a.chapters.put(0, "Intro");
    check(BackupCodec.matches(a, b));
    b.duration++;
    check(!BackupCodec.matches(a, b));
    BackupCodec.validate(a);
    a.pos = 124;
    try {
      BackupCodec.validate(a);
      throw new AssertionError();
    } catch (IOException ok) {
    }
    byte[] data = "fictional data".getBytes("UTF-8");
    byte[] sealed = BackupCodec.crypt(data, "sample".toCharArray(), true);
    check(Arrays.equals(data, BackupCodec.crypt(sealed, "sample".toCharArray(), false)));
    try {
      BackupCodec.crypt(sealed, "wrong".toCharArray(), false);
      throw new AssertionError();
    } catch (javax.crypto.AEADBadTagException ok) {
    }
    sealed[40] ^= 1;
    try {
      BackupCodec.crypt(sealed, "sample".toCharArray(), false);
      throw new AssertionError();
    } catch (javax.crypto.AEADBadTagException ok) {
    }
  }

  public static void main(String[] args) throws Exception {
    update16();
    check(Listening.afterPause(18000, 10, true, true) == 13000);
    check(Listening.afterPause(3000, 4000000, true, false) == 0);
    check(Listening.afterPause(18000, 4000000, false, true) == 3000);
    check(Listening.afterPause(18000, 30, false, false) == 18000);
    Book example = new Book();
    example.duration = 50000;
    example.chapters.put(0, "1");
    example.chapters.put(20000, "2");
    example.chapters.put(30000, "3");
    check(
        example.stopAfter(1) == 20000
            && example.stopAfter(2) == 30000
            && example.stopAfter(6) == 50000);
    check(Scan.key("Story/CD 01/02.mp3").equals("Story/"));
    check(Scan.key("Story - 01.mp3").equals(Scan.key("Story - 02.mp3")));
    check(!Scan.key("A.m4b").equals(Scan.key("B.m4b")));
    example.hidden = "Private";
    check(!example.visible());
    example.hidden = "";
    example.archived = true;
    check(!example.visible());
    library();
    java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 18);
    Book a1 = new Book(), a2 = new Book();
    a1.fallback = "One";
    a2.fallback = "Two";
    a1.author = "Reader";
    a2.author = "reader";
    a1.days.put(today.toString(), 120000L);
    a2.days.put(today.minusDays(1).toString(), 60000L);
    a1.days.put(today.minusDays(7).toString(), 10000L);
    a1.listened = 130000;
    a2.listened = 60000;
    a1.duration = a2.duration = 90000;
    a1.playedAt = 5;
    a2.playedAt = 6;
    a2.marked = Book.Status.FINISHED;
    List<Book> sample = Arrays.asList(a1, a2);
    Metrics stats = new Metrics(sample, today);
    check(
        stats.streak == 2
            && stats.weekly == 180000
            && stats.previous == 10000
            && stats.total == 190000);
    check(stats.week[6] == 120000 && stats.authors.get("Reader") == 190000 && stats.finished == 1);
    check(Metrics.unfinished(sample).equals(Collections.singletonList(a1)));
    check(new Metrics(sample, today.plusDays(2)).streak == 0);
    check(Listening.resume(16000, 3000) == 16000);
    check(Listening.resume(16000, 35000) == 11000);
    check(Listening.resume(12000, 3600000) == 0);
    check(Listening.resume(20000, 300000) == 10000);
    check(
        Listening.volume(22000) == 1f
            && Listening.volume(7500) == .5f
            && Listening.volume(-5) == 0f);
    check(Listening.skipTo(1200, 1000, 5000, 3200) == 3020);
    check(Listening.skipTo(1200, 1000, 2000, 5000) == 1200);
    check(Listening.quiet(java.nio.ByteBuffer.allocate(256)));
    check(!Listening.quiet(java.nio.ByteBuffer.wrap(new byte[] {0, 0, 1, 1})));
    Book meta = new Book();
    meta.fallback = "Moby Dick";
    meta.series = "Ocean stories";
    meta.narrator = "Jane";
    meta.chapters.put(0, "Loomings");
    List<Book> matched = new ArrayList<>();
    LibraryOrder.filter(Collections.singletonList(meta), "jane ocean loom", null, matched);
    check(matched.size() == 1 && meta.group("Series").equals("Ocean stories"));
    check(ServerMenu.endpoint("https://example.org/abs/").equals("https://example.org/abs"));
    for (String address :
        Arrays.asList(
            "http://example.org", "https://bad@example.org", "https://example.org/?token=test")) {
      try {
        ServerMenu.endpoint(address);
        throw new AssertionError();
      } catch (IOException expected) {
      }
    }
    check(
        Index.folderTitle("Books", java.util.Arrays.asList("Novel/2.wav", "Novel/10.wav"))
            .equals("Novel"));
    check(
        Index.folderTitle(
                "Books",
                java.util.Arrays.asList("Author/Title/CD1/A.mp3", "Author/Title/CD2/B.mp3"))
            .equals("Title"));
    check(
        Index.folderTitle("Books", java.util.Arrays.asList("Part/1.wav", "Part2/2.wav"))
            .equals("Books"));
    check(Index.audioCandidate("Novel.M4B", "video/mp4"));
    check(Index.audioCandidate("unknown", "audio/flac"));
    check(Index.audioCandidate("unknown", "application/octet-stream"));
    check(!Index.audioCandidate("art.jpg", "image/jpeg"));
    check(!Index.audioCandidate("notes.pdf", "application/pdf"));
    check(Index.natural("Disc 2/Track 9.wav", "Disc 10/Track 1.wav") < 0);
    check(!Index.fingerprint("one", "a").equals(Index.fingerprint("two", "a")));
    check(Index.fingerprint("one", "a").equals(Index.fingerprint("one", "a")));
    java.util.List<String> themes =
        java.util.Arrays.asList("Frutiger Aero", "Paper", "Monochrome", "Ocean");
    for (boolean dark : new boolean[] {false, true}) {
      String device = dark ? "Monochrome" : "Paper";
      for (String mode : new String[] {null, "", "Auto", "Unknown"}) {
        check(device.equals(ThemePolicy.resolve(mode, "Ocean", dark, themes::contains)));
      }
      for (String preset : new String[] {null, "", "Unknown"}) {
        check(device.equals(ThemePolicy.resolve("krnl", preset, dark, themes::contains)));
      }
      for (String choice : themes) {
        check(choice.equals(ThemePolicy.resolve(choice, "Ocean", dark, themes::contains)));
        check(choice.equals(ThemePolicy.resolve("krnl", choice, dark, themes::contains)));
      }
    }
    check(Index.seek(10000, -20000, 60000) == 0);
    check(Index.seek(55000, 20000, 60000) == 60000);
    check(Index.seek(20000, 20000, 60000) == 40000);
    check(Index.natural("Part 2", "Part 10") < 0);
    check(!Index.lookup("Title", "Author", true));
    check(Index.lookup("Title", "Author", false));
    check(Index.fill("Original", "Web").equals("Original"));
    check(Index.fill("", "Web").equals("Web"));
    File f = File.createTempFile("chap", ".bin");
    f.deleteOnExit();
    try (DataOutputStream d = new DataOutputStream(new FileOutputStream(f))) {
      d.writeInt(44);
      d.writeBytes("moov");
      d.writeInt(36);
      d.writeBytes("udta");
      d.writeInt(28);
      d.writeBytes("chpl");
      d.writeInt(0);
      d.writeByte(1);
      d.writeLong(123450000);
      d.writeByte(6);
      d.writeBytes("Sample");
    }
    check("Sample".equals(Index.read(f).get(12345)));
    try (DataOutputStream d = new DataOutputStream(new FileOutputStream(f))) {
      d.writeBytes("ID3");
      d.writeByte(3);
      d.writeShort(0);
      d.writeInt(42);
      d.writeBytes("CHAP");
      d.writeInt(32);
      d.writeShort(0);
      d.writeShort(256);
      d.writeInt(2500);
      d.writeLong(0);
      d.writeInt(0);
      d.writeBytes("TIT2");
      d.writeInt(4);
      d.writeShort(0);
      d.writeByte(3);
      d.writeBytes("One");
    }
    check("One".equals(Index.read(f).get(2500)));
    System.out.println("LSTN engine tests passed");
  }
}
