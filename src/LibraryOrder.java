package local.lstn;

import java.util.*;

enum LibraryOrder {
  SERIES("Series order"),
  PLAYED("Recently played"),
  ADDED("Recently added"),
  TITLE("Title (A–Z)"),
  REVERSE("Title (Z–A)"),
  AUTHOR("Author (A–Z)"),
  PROGRESS("Most progress"),
  SHORT("Shortest first"),
  LONG("Longest first");

  final String label;

  LibraryOrder(String label) {
    this.label = label;
  }

  List<Book> sorted(List<Book> books) {
    List<Book> result = new ArrayList<>(books);
    Comparator<Book> title = (a, b) -> Index.natural(a.name(), b.name());
    Comparator<Book> by;
    switch (this) {
      case SERIES:
        by =
            Comparator.comparing((Book x) -> x.series.isEmpty())
                .thenComparing(x -> x.series, String.CASE_INSENSITIVE_ORDER)
                .thenComparingDouble(Book::ordinal);
        break;
      case PLAYED:
        by = Comparator.comparingLong((Book b) -> b.playedAt).reversed();
        break;
      case ADDED:
        by = Comparator.comparingLong((Book b) -> b.addedAt).reversed();
        break;
      case REVERSE:
        by = title.reversed();
        break;
      case AUTHOR:
        by =
            Comparator.comparing((Book b) -> b.author.trim().isEmpty())
                .thenComparing(b -> b.author, Index::natural);
        break;
      case PROGRESS:
        by = (a, b) -> Long.compare((long) b.pos * a.duration, (long) a.pos * b.duration);
        break;
      case SHORT:
        by = Comparator.comparingInt(b -> b.duration);
        break;
      case LONG:
        by = Comparator.comparingInt((Book b) -> b.duration).reversed();
        break;
      default:
        by = title;
    }
    result.sort(by.thenComparing(title).thenComparing(b -> b.id));
    return result;
  }

  static void filter(List<Book> books, String query, Book.Status status, List<Book> visible) {
    visible.clear();
    String text = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
    if (text.isEmpty() && status == null) {
      visible.addAll(books);
      return;
    }
    String[] terms = text.split("\\s+");
    outer:
    for (Book b : books) {
      if (status != null && b.status() != status) continue;
      if (text.isEmpty()) {
        visible.add(b);
        continue;
      }
      String key =
          (b.name()
                  + " "
                  + b.author
                  + " "
                  + b.series
                  + " "
                  + b.narrator
                  + " "
                  + String.join(" ", b.chapters.values()))
              .toLowerCase(Locale.ROOT);
      for (String term : terms) if (!key.contains(term)) continue outer;
      visible.add(b);
    }
  }
}
