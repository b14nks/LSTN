package local.lstn;

import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;

final class Reports {
  final Pages ui;
  final Main h;
  final Player p;
  final List<Book> books;
  final LocalDate today = LocalDate.now();
  final TreeMap<LocalDate, Long> days = new TreeMap<>();

  Reports(Pages pages) {
    ui = pages;
    h = ui.h;
    p = h.s;
    books = p.publicBooks();
    for (Book b : books)
      for (Map.Entry<String, Long> e : b.days.entrySet())
        try {
          days.merge(LocalDate.parse(e.getKey()), e.getValue(), Long::sum);
        } catch (Exception ignored) {
        }
  }

  void goals() {
    int n = p.prefs.getInt("goal", 0);
    boolean count = p.enabled("booksGoal");
    long time = 0;
    int finished = 0;
    LocalDate start = today.withDayOfMonth(1);
    for (long ms : days.tailMap(start).values()) time += ms;
    for (Book b : books)
      if (b.finishedAt >= start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
        finished++;
    ui.entry(
        "Monthly challenge",
        n == 0
            ? "Off"
            : (count ? finished + " of " + n + " books" : h.time(time) + " of " + n + " hours"),
        () ->
            h.choose(
                "Monthly goal",
                new String[] {"Listening hours", "Books finished", "Off"},
                i -> {
                  if (i == 2) {
                    ui.save("goal", 0);
                    return;
                  }
                  h.input(
                      "Monthly target",
                      "",
                      "Whole number",
                      v -> {
                        if (!v.matches("[1-9][0-9]{0,3}")) {
                          h.message("Enter 1 to 9999");
                          return;
                        }
                        p.prefs.edit().putBoolean("booksGoal", i == 1).apply();
                        ui.save("goal", Integer.parseInt(v));
                      });
                }));
  }

  void show() {
    String[] periods = {"Week", "Month", "Year", "All time"};
    int range = p.prefs.getInt("period", 1);
    LocalDate start =
        range == 0
            ? today.minusDays(6)
            : range == 1
                ? today.withDayOfMonth(1)
                : range == 2 ? today.withDayOfYear(1) : LocalDate.MIN;
    ui.entry(
        "Listening period",
        periods[range],
        () -> h.choose("Period", periods, range, null, i -> ui.save("period", i)));
    Map<String, Long> voices = new HashMap<>(), series = new HashMap<>();
    long total = 0, saved = 0, longest = 0;
    for (Book b : books) {
      long t = 0;
      for (long v : b.days.tailMap(start.toString()).values()) t += v;
      if (range == 3) t = b.listened;
      total += t;
      if (t > 0) {
        if (!b.narrator.isEmpty()) voices.merge(b.narrator, t, Long::sum);
        if (!b.series.isEmpty()) series.merge(b.series, t, Long::sum);
      }
      saved += b.savedTime;
      longest = Math.max(longest, b.longest);
    }
    ui.stat(periods[range], h.time(total));
    top("Narrator", voices);
    top("Series", series);
    goals();
    LocalDate m = today.withDayOfMonth(1).minusMonths(h.monthOffset);
    LinearLayout nav = h.row(ui.body);
    h.button(
        nav,
        "<",
        false,
        () -> {
          h.monthOffset++;
          h.render();
        });
    h.label(
        nav,
        m.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
            + " "
            + m.getYear(),
        14,
        h.l.fg);
    h.button(
        nav,
        ">",
        false,
        () -> {
          if (h.monthOffset > 0) {
            h.monthOffset--;
            h.render();
          }
        });
    LinearLayout row = h.row(ui.body);
    for (String d : new String[] {"M", "T", "W", "T", "F", "S", "S"})
      h.label(row, d, 12, h.l.muted);
    int off = m.getDayOfWeek().getValue() - 1;
    long peak = 1;
    for (long t : days.subMap(m, m.plusMonths(1)).values()) peak = Math.max(peak, t);
    for (int i = 0; i < 42; i++) {
      if (i % 7 == 0) row = h.row(ui.body);
      int n = i - off + 1;
      TextView cell = h.label(row, "", 12, h.l.fg);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h.dp(39), 1);
      lp.setMargins(2, 2, 2, 2);
      cell.setLayoutParams(lp);
      if (n < 1 || n > m.lengthOfMonth()) continue;
      LocalDate date = m.withDayOfMonth(n);
      long ms = days.getOrDefault(date, 0L);
      cell.setText("" + n);
      h.touch(cell, date + " " + h.time(ms), () -> h.message(date + "   " + h.time(ms)));
      if (ms > 0) {
        cell.setBackground(
            h.shape(
                (int)
                    new android.animation.ArgbEvaluator()
                        .evaluate(
                            (float) (.2 + .8 * Math.sqrt((double) ms / peak)),
                            h.l.panel,
                            h.l.accent),
                Math.min(6, h.l.radius)));
        cell.setTextColor(
            android.graphics.Color.luminance(
                        ((android.graphics.drawable.GradientDrawable) cell.getBackground())
                            .getColor()
                            .getDefaultColor())
                    > .35
                ? android.graphics.Color.BLACK
                : android.graphics.Color.WHITE);
      }
    }
    ui.text("Stronger color means more time. Tap a date for details.");
    h.header(ui.body, "PERSONAL RECORDS");
    ui.stat("Longest session", h.time(longest));
    ui.stat("Saved at faster speeds", h.time(saved));
    int streak = 0, best = 0;
    LocalDate prev = null;
    long max = 0;
    String when = "";
    for (Map.Entry<LocalDate, Long> e : days.entrySet())
      if (e.getValue() > 0) {
        streak = prev != null && prev.plusDays(1).equals(e.getKey()) ? streak + 1 : 1;
        prev = e.getKey();
        best = Math.max(best, streak);
        if (e.getValue() > max) {
          max = e.getValue();
          when = prev.toString();
        }
      }
    ui.stat("Longest streak", best + " days");
    if (max > 0) ui.stat("Best day " + when, h.time(max));
    ui.text(
        "Session records, completion dates and estimated time saved start in 1.7. Private"
            + " collections are excluded.");
    ui.entry(
        "Export CSV",
        "Daily listening by book",
        () -> h.vault.pick(Vault.CSV, "LSTN-listening.csv"));
  }

  void top(String label, Map<String, Long> map) {
    map.entrySet().stream()
        .max(Map.Entry.comparingByValue())
        .ifPresent(e -> ui.stat(label + " / " + e.getKey(), h.time(e.getValue())));
  }

  static String cell(String s) {
    return "\"" + (s.trim().matches("(?s)^[=+@-].*") ? "'" : "") + s.replace("\"", "\"\"") + "\"";
  }

  static void export(Main h, Uri dest) {
    StringBuilder rows = new StringBuilder("Book,Author,Narrator,Series,Date,Seconds\r\n");
    for (Book b : h.s.publicBooks())
      for (Map.Entry<String, Long> e : b.days.entrySet())
        rows.append(cell(b.name()))
            .append(',')
            .append(cell(b.author))
            .append(',')
            .append(cell(b.narrator))
            .append(',')
            .append(cell(b.series))
            .append(',')
            .append(cell(e.getKey()))
            .append(',')
            .append(e.getValue() / 1000)
            .append("\r\n");
    h.task(
        "Saving CSV",
        () -> {
          try (OutputStream out = h.getContentResolver().openOutputStream(dest, "wt")) {
            out.write(rows.toString().getBytes("UTF-8"));
          }
          return () -> h.message("Statistics saved");
        },
        "Could not save CSV");
  }
}
