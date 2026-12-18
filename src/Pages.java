package local.lstn;

import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.*;
import java.util.*;

final class Pages {
  final Main h;
  final Look l;
  final Player p;
  final Controls controls;
  final LinearLayout body;
  static final String SETTINGS = "Settings", STATS = "Listening statistics";

  Pages(Main host) {
    h = host;
    p = h.s;
    l = h.l;
    controls = new Controls(h);
    LinearLayout nav = h.row(h.root);
    nav.setPadding(h.dp(5), h.dp(4), h.dp(10), h.dp(4));
    h.iconButton(nav, R.drawable.ic_back, "Back", h::onBackPressed);
    TextView title = h.label(nav, h.page, 22, l.fg);
    title.setTypeface(l.font, Typeface.BOLD);
    title.setGravity(Gravity.START);
    if (h.page.equals(SETTINGS))
      h.iconButton(
          nav,
          R.drawable.ic_search,
          "Search settings",
          () ->
              new ThemedDialog(h, "Search settings")
                  .input("", "Setting or feature", "Search", this::search));
    h.divider(h.root);
    ScrollView scroll = new ScrollView(h);
    h.root.addView(scroll, -1, -1);
    body = h.column();
    scroll.addView(body);
    int pad = h.dp(Math.max(17, (h.getResources().getConfiguration().screenWidthDp - 580) / 2));
    body.setPadding(pad, h.dp(10), pad, h.dp(24));
    switch (h.page) {
      case STATS:
        stats();
        break;
      case SETTINGS:
        entry("Appearance", "KRNL themes, covers and grid density", () -> h.page("Appearance"));
        entry("Playback", "Audio, haptics and distraction-free mode", () -> h.page("Playback"));
        entry(
            "Gestures and shortcuts",
            "Player tools, cover and library swipes",
            () -> h.page("Gestures"));
        entry("Statistics", "Listening goals and records", () -> h.page("Statistics"));
        entry(
            "Backup and restore", "Automatic backups and settings export", () -> h.page("Backup"));
        entry("Sleep", "Duration, fade and motion", () -> h.page("Sleep"));
        entry("Library", "Continue Listening, folders and metadata", () -> h.page("Library"));
        entry("Connections", "Android Auto, Audiobookshelf and KRNL", () -> h.page("Connections"));
        entry("Privacy", "History, statistics and local data", () -> h.page("Privacy"));
        entry("About", "Version, source and licenses", () -> h.page("About"));
        break;
      case "Gestures":
        entry("Player shortcuts", "Choose four actions", h.extra::customize);
        controls.toggle(body, "coverGestures", "Double-tap cover controls", null);
        text("Double-tap the left or right third to skip, or the center to play or pause.");
        controls.toggle(body, "fine", "Fine seeking", null);
        text("Drag upward while seeking to increase precision.");
        controls.toggle(body, "swipe", "Library swipe gestures", null);
        text("Swipe right to play, left for options or up on the mini-player to expand.");
        break;
      case "Statistics":
        new Reports(this).goals();
        entry("Listening statistics", "Calendar, records and CSV", () -> h.page(STATS));
        break;
      case "Backup":
        entry("Backup and restore", "Manual backup, settings export or restore", h.vault::menu);
        entry("Automatic backups", "Daily schedule and retention", () -> AutoBackup.menu(h));
        break;
      case "Appearance":
        controls.toggle(body, "amoled", "Black background for dark themes", h::render);
        controls.toggle(body, "animated", "Animated playing indicator", null);
        controls.toggle(body, "transitions", "Player transitions", null);
        controls.toggle(body, "edge", "Full-width cover", null);
        controls.toggle(body, "seriesProgress", "Show series progress", null);
        controls.toggle(body, "markerShape", "Diamond chapter markers", null);
        controls.toggle(body, "chapterNumbers", "Chapter numbers while scrubbing", null);
        entry("Theme", l.name, h::themes);
        controls.toggle(body, "compact", "Compact list", null);
        controls.toggle(body, "grid", "Grid view", null);
        entry(
            "Grid density",
            columns() + " columns",
            () ->
                h.choose(
                    "Grid density",
                    new String[] {"Two columns", "Three columns"},
                    columns() - 2,
                    null,
                    i -> save("columns", i + 2)));
        controls.toggle(body, "fitCover", "Fit full covers in grid", null);
        text(
            "Turn this off to crop artwork to a uniform frame. Your original files stay"
                + " unchanged.");
        break;
      case "Playback":
        entry(
            "Playback speed and boost",
            h.rateLabel(p.speed) + "  ·  Speed is remembered across sessions",
            h::playbackSpeed);
        entry("Rewind after pause", p.sound.mode(), () -> p.sound.rewind(h));
        entry("Audio tools", "Pitch, speech EQ, presets and A-B repeat", () -> p.sound.menu(h));
        controls.toggle(body, "disconnect", "Pause on headset disconnect", null);
        controls.toggle(body, "headphones", "Resume on headphones", null);
        text(
            "While the service is active. Android also pauses on speaker fallback. Bluetooth"
                + " speakers can register as headsets.");
        int idle = p.prefs.getInt("idle", 0);
        entry(
            "Pause after inactivity",
            idle == 0 ? "Off" : idle + " minutes",
            () ->
                h.choose(
                    "No player interaction",
                    new String[] {"Off", "15 min", "30 min", "60 min", "90 min", "120 min"},
                    i -> {
                      p.sound.touch();
                      save("idle", new int[] {0, 15, 30, 60, 90, 120}[i]);
                    }));
        controls.toggle(body, "silence", "Skip silence", p::analyze);
        controls.toggle(body, "autoplay", "Autoplay queued books", null);
        controls.toggle(body, "haptics", "Haptic feedback", null);
        controls.toggle(body, "focusCover", "Distraction-free mode", null);
        text(
            "When enabled, tap the cover to enter a dimmed player with larger controls. Long-press"
                + " the cover for book details.");
        break;
      case "Sleep":
        entry(
            "Default duration",
            p.prefs.getInt("sleepMinutes", 30) + " minutes",
            () -> controls.minutes(false));
        controls.sleepOptions(body);
        controls.toggle(body, "finishChapter", "Finish chapter after timer", null);
        controls.toggle(body, "recover", "Ask where to resume after sleep", null);
        entry(
            "Recovery rewind",
            p.prefs.getInt("minutesBack", 5) + " minutes",
            () -> h.extra.minutes());
        if (p.motion.sensor != null) {
          String[] names = {"Low", "Standard", "High"};
          int threshold = p.prefs.getInt("shakeThreshold", 23);
          int index = threshold > 23 ? 0 : threshold == 23 ? 1 : 2;
          entry(
              "Shake sensitivity",
              names[index],
              () ->
                  h.choose(
                      "Sensitivity",
                      names,
                      index,
                      null,
                      i -> save("shakeThreshold", new int[] {29, 23, 18}[i])));
          text("Shake twice within 30 seconds before or after the timer ends to add ten minutes.");
        }
        break;
      case "Library":
        controls.toggle(body, "autoScan", "Scan folder on launch", null);
        entry("Archive", "Manage and relink audio", () -> h.lib.special(false));
        entry("Storage", "Private copies and total size", h.extra::storage);
        controls.toggle(body, "noDuplicates", "Skip duplicate warnings", null);
        controls.toggle(body, "continue", "Continue Listening", null);
        text("Show up to eight recently played, unfinished books at the top of the full library.");
        FolderMenu folder = new FolderMenu(h);
        entry(
            "Audiobook folder",
            folder.hasFolder() ? "Scan, change or forget folder" : "Choose on this device",
            folder::show);
        if (folder.hasFolder())
          entry("Rescan folder", "Review newly discovered audio", folder::rescan);
        controls.toggle(body, "localOnly", "Hide online metadata lookup", null);
        text("Open Library is only contacted when you submit a search for missing details.");
        break;
      case "Connections":
        entry(
            "Audiobookshelf",
            "Connect to an HTTPS server",
            () -> {
              if (p.enabled("offline")) {
                p.toast("Offline-only mode enabled");
                return;
              }
              if (h.server == null) h.server = new ServerMenu(h);
              h.server.show();
            });
        controls.toggle(body, "auto", "Android Auto", p::refresh);
        text(
            "Android Auto can browse titles and authors when enabled. Added widgets display titles"
                + " on the home screen.");
        entry(
            "KRNL theme sync",
            KrnlThemeReceiver.MODE.equals(p.prefs.getString("theme", ""))
                ? "Following KRNL"
                : "Choose Follow KRNL under Themes",
            h::themes);
        break;
      case "Privacy":
        entry(
            "App lock",
            h.guard.active() ? "On / tap to disable" : "Off / use device authentication",
            h.guard::change);
        entry("Private collections", "Hidden books", () -> h.lib.special(true));
        entry("Network activity", "Optional service log", h.guard::logMenu);
        entry(
            "Local backup and restore", "Settings, progress, bookmarks and history", h.vault::menu);
        controls.toggle(
            body,
            "offline",
            "Offline-only mode",
            () -> {
              if (p.enabled("offline")) h.server = null;
            });
        text(
            "Block Open Library and Audiobookshelf. Android document providers may still access the"
                + " network.");
        entry(
            "Private listening",
            p.privateSession ? "On until turned off or service closes" : "Off",
            h.extra::privacy);
        controls.toggle(
            body,
            "showTitle",
            "Show title on lock screen",
            () -> {
              if (p.playing) p.foreground();
            });
        text("Off hides titles and artwork. Home screen widgets still display titles.");
        controls.toggle(body, "noHistory", "Stop saving listening history", null);
        controls.toggle(body, "noStats", "Pause listening statistics", null);
        text("Progress and recent sorting still work. Listening statistics stay on this device.");
        entry("Clear all history", "Keep positions and bookmarks", () -> clear(false));
        entry("Reset statistics", "Clear listening time and streaks", () -> clear(true));
        text(
            "Remove individual books from their own menu to delete private copies. The originals"
                + " stay in place.");
        break;
      case "About":
        text("LSTN  ·  " + version());
        entry(
            "GitHub",
            "b14nks/LSTN",
            () -> {
              try {
                h.startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/b14nks/LSTN")));
              } catch (android.content.ActivityNotFoundException e) {
                p.toast("No browser installed");
              }
            });
        entry(
            "Licenses",
            "Android platform and artwork",
            () -> {
              ThemedDialog d = new ThemedDialog(h, "Licenses");
              d.message(
                  "LSTN uses the Android framework provided by your device. No third-party playback"
                      + " library is bundled. Audiobooks and cover art belong to their respective"
                      + " rights holders.");
              d.action("Close", null);
              d.show();
            });
        break;
    }
  }

  void search(String query) {
    String[][] groups = {
      {
        "Appearance",
        "theme black amoled cover compact grid columns animated transitions edge series progress"
            + " chapter markers scrubbing numbers"
      },
      {
        "Playback",
        "audio pitch speed repeat presets speech boost equalizer rewind pause inactivity focus"
            + " headphones bluetooth autoplay silence haptics distraction"
      },
      {"Sleep", "timer fade motion shake chapter duration recovery"},
      {"Gestures", "shortcuts player tools fine seeking swipe double tap cover"},
      {"Library", "folder storage archive relink metadata continue duplicates scan"},
      {"Statistics", "challenge goal listening calendar export csv records"},
      {
        "Privacy",
        "app lock fingerprint biometric private collections history statistics network offline"
            + " notifications title"
      },
      {"Connections", "android auto audiobookshelf krnl"},
      {"Backup", "restore export retention schedule automatic daily settings"},
      {"About", "github licenses version"}
    };
    ThemedDialog d = new ThemedDialog(h, "Settings results");
    int found = 0;
    for (String[] g : groups) {
      String keywords = (g[0] + " " + g[1]).toLowerCase(Locale.ROOT);
      boolean match = true;
      for (String word : query.toLowerCase(Locale.ROOT).split(" +"))
        if (!keywords.contains(word)) match = false;
      if (match) {
        found++;
        d.option(g[0], false, null, () -> h.page(g[0]));
      }
    }
    if (found == 0) d.message("No matching settings");
    d.action("Close", null);
    d.show();
  }

  String version() {
    try {
      return h.getPackageManager().getPackageInfo(h.getPackageName(), 0).versionName;
    } catch (Exception ignored) {
      return "";
    }
  }

  int columns() {
    return p.prefs.getInt("columns", 2);
  }

  void save(String name, int value) {
    p.prefs.edit().putInt(name, value).apply();
    h.render();
  }

  void text(String description) {
    TextView t = h.label(body, description, 14, l.muted);
    t.setGravity(Gravity.START);
    t.setPadding(0, h.dp(8), 0, h.dp(14));
  }

  void entry(String name, String summary, Runnable run) {
    LinearLayout line = h.row(body);
    line.setPadding(0, h.dp(9), 0, h.dp(9));
    LinearLayout info = h.column();
    line.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
    TextView title = h.label(info, name, 16, l.fg);
    title.setTypeface(l.font, Typeface.BOLD);
    title.setGravity(Gravity.START);
    h.label(info, summary, 13, l.muted).setGravity(Gravity.START);
    ImageView arrow = new ImageView(h);
    arrow.setImageDrawable(h.glyph(R.drawable.ic_back, 20, l.muted));
    arrow.setRotation(180);
    line.addView(arrow, h.dp(24), h.dp(24));
    h.touch(line, name + ". " + summary, run);
    h.divider(body);
  }

  void clear(boolean stats) {
    ThemedDialog d =
        new ThemedDialog(h, stats ? "Reset listening statistics?" : "Clear all listening history?");
    d.message("Listening positions, bookmarks and book statuses will stay saved.");
    d.action("Cancel", null);
    d.action(
        stats ? "Reset" : "Clear",
        () -> {
          p.account();
          android.content.SharedPreferences.Editor batch = p.prefs.edit();
          for (Book b : p.books) {
            if (stats) {
              p.sessionTime = 0;
              b.listened = b.savedTime = b.longest = 0;
              b.finishedAt = b.status() == Book.Status.FINISHED ? -1 : 0;
              b.days.clear();
            } else b.history.clear();
            batch.putString("book." + b.id, b.data());
          }
          batch.apply();
          h.render();
          p.toast(stats ? "Statistics reset" : "History cleared");
        });
    d.show();
  }

  void metric(LinearLayout line, String label, String value) {
    LinearLayout box = h.column();
    line.addView(box, new LinearLayout.LayoutParams(0, -2, 1));
    h.label(box, value, 20, l.accent).setTypeface(l.font, Typeface.BOLD);
    h.label(box, label, 12, l.muted);
  }

  void stats() {
    p.account();
    LocalDate today = LocalDate.now();
    Metrics m = new Metrics(p.publicBooks(), today);
    new Reports(this).show();
    if (p.enabled("noStats")) text("Listening time tracking is paused.");
    LinearLayout first = h.row(body);
    metric(first, "Total listening", h.time(m.total));
    metric(first, "Books finished", "" + m.finished);
    h.gap(body, 16);
    h.divider(body);
    h.header(body, "LAST 7 DAYS");
    LinearLayout bars = h.row(body);
    long max = 1;
    for (long v : m.week) max = Math.max(max, v);
    for (int i = 0; i < 7; i++) {
      long v = m.week[i];
      LocalDate day = today.minusDays(6 - i);
      LinearLayout col = h.column();
      bars.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
      TextView amount = h.label(col, v == 0 ? "–" : v < 60000 ? "<1" : "" + v / 60000, 11, l.fg);
      amount.setMaxLines(1);
      FrameLayout frame = new FrameLayout(h);
      col.addView(frame, -1, h.dp(104));
      View bar = new View(h);
      bar.setBackground(h.shape(i == 6 ? l.accent : l.secondary, 3));
      frame.addView(
          bar,
          new FrameLayout.LayoutParams(
              h.dp(19),
              v == 0 ? 0 : Math.max(h.dp(3), (int) (h.dp(104) * v / max)),
              Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM));
      h.label(
          col,
          day.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()),
          11,
          l.muted);
      h.touch(col, day + " · " + h.time(v), () -> p.toast(day + "  ·  " + h.time(v)));
    }
    text(
        "Minutes per day  ·  "
            + h.time(m.weekly)
            + " this week\nPrevious 7 days  ·  "
            + h.time(m.previous));
    LinearLayout second = h.row(body);
    metric(second, "Daily average", h.time(m.weekly / 7));
    metric(second, "Current streak", m.streak + (m.streak == 1 ? " day" : " days"));
    h.gap(body, 16);
    h.divider(body);
    h.header(body, "TOP AUTHORS");
    if (m.authors.isEmpty()) text("Listen to a book to start tracking.");
    m.authors.entrySet().stream()
        .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
        .limit(5)
        .forEach(e -> stat(e.getKey(), e.getValue()));
    h.header(body, "BY BOOK");
    p.publicBooks().stream()
        .filter(b -> b.listened > 0)
        .sorted(Comparator.comparingLong((Book b) -> b.listened).reversed())
        .forEach(b -> stat(b.name(), b.listened));
    text(
        "Based on local records for books in this library. The average includes days without"
            + " listening.");
    h.button(body, "Reset listening time", false, () -> clear(true));
  }

  void stat(String name, long value) {
    stat(name, h.time(value));
  }

  void stat(String name, String value) {
    LinearLayout row = h.row(body);
    TextView t = h.label(row, name, 14, l.fg);
    t.setGravity(Gravity.START);
    h.limit(t, 2);
    h.label(row, value, 13, l.muted).setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
  }
}
