package local.lstn;

import java.util.*;

enum LibraryOrder {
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

  static void filter(List<Book> books, String query, List<Book> visible) {
    visible.clear();
    String text = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
    if (text.isEmpty()) {
      visible.addAll(books);
      return;
    }
    String[] terms = text.split("\\s+");
    outer:
    for (Book b : books) {
      String key = (b.name() + " " + b.author).toLowerCase(Locale.ROOT);
      for (String term : terms) if (!key.contains(term)) continue outer;
      visible.add(b);
    }
  }
}
