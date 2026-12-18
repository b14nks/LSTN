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
    LibraryOrder.filter(books, "  AUST  10 ", results);
    check(results.equals(Collections.singletonList(ten)));
    LibraryOrder.filter(books, "unknown", results);
    check(results.isEmpty());
    LibraryOrder.filter(books, " ", results);
    check(results.equals(books));
  }

  public static void main(String[] args) throws Exception {
    library();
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
