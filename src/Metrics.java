package local.lstn;

import java.time.*;
import java.util.*;

final class Metrics {
  final long[] week = new long[7];
  final Map<String, Long> authors = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
  long total, weekly, previous;
  int finished, streak;

  Metrics(List<Book> books, LocalDate today) {
    Set<String> active = new HashSet<>();
    for (Book b : books) {
      total += b.listened;
      if (b.status() == Book.Status.FINISHED) finished++;
      if (b.listened > 0) authors.merge(b.group("Author"), b.listened, Long::sum);
      for (Map.Entry<String, Long> e : b.days.entrySet())
        if (e.getValue() > 0) active.add(e.getKey());
      for (int i = 0; i < 14; i++) {
        long v = b.days.getOrDefault(today.minusDays(i).toString(), 0L);
        if (i < 7) {
          week[6 - i] += v;
          weekly += v;
        } else previous += v;
      }
    }
    LocalDate day = active.contains(today.toString()) ? today : today.minusDays(1);
    while (active.contains(day.toString())) {
      streak++;
      day = day.minusDays(1);
    }
  }

  static List<Book> unfinished(List<Book> books) {
    List<Book> out = new ArrayList<>();
    for (Book b : LibraryOrder.PLAYED.sorted(books)) {
      if (b.playedAt > 0 && b.status() == Book.Status.ACTIVE && b.pos < b.duration) out.add(b);
      if (out.size() == 8) break;
    }
    return out;
  }
}
