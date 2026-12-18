package local.lstn;

import android.content.*;
import android.media.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.function.*;

final class Extra {
  final Main h;

  Extra(Main host) {
    h = host;
  }

  Player p() {
    return h.s;
  }

  String numberDraft;

  ThemedDialog dialog(String title) {
    return new ThemedDialog(h, title);
  }

  void close(ThemedDialog d) {
    d.action("Close", null);
    d.show();
  }

  void intervals() {
    Player p = p();
    Book target = h.b;
    ThemedDialog d = dialog("Skip seconds");
    d.message(p.personalized() ? "This book only" : "Default intervals");
    EditText back = d.entry("" + p.seconds(false), "Back", true),
        forward = d.entry("" + p.seconds(true), "Forward", false);
    d.message("Back, then forward (1 to 99 seconds)");
    d.action("Cancel", null);
    d.action(
        "Save",
        () -> {
          if (target != h.b) return;
          try {
            int a = Integer.parseInt(back.getText().toString()),
                b = Integer.parseInt(forward.getText().toString());
            if (Book.seconds(a) != a || Book.seconds(b) != b) throw new NumberFormatException();
            if (p.personalized()) {
              target.back = a;
              target.forward = b;
              p.save();
            } else p.prefs.edit().putInt("back", a).putInt("forward", b).apply();
            p.refresh();
            h.playbackSpeed();
          } catch (NumberFormatException e) {
            p.toast("Use 1 to 99 seconds");
          }
        });
    d.show();
  }

  void minutes() {
    h.input(
        "Rewind minutes",
        "" + p().prefs.getInt("minutesBack", 5),
        "1 to 120",
        v -> {
          try {
            int n = Integer.parseInt(v);
            if (n < 1 || n > 120) throw new NumberFormatException();
            p().prefs.edit().putInt("minutesBack", n).apply();
            h.render();
          } catch (NumberFormatException e) {
            p().toast("Use 1 to 120 minutes");
          }
        });
  }

  void privacy() {
    Player p = p();
    p.account();
    p.privateSession = !p.privateSession;
    h.render();
    p.toast(
        p.privateSession ? "Private listening on. Position still saved." : "Private listening off");
  }

  void lock() {
    p().locked = !p().locked;
    h.render();
    p().toast(p().locked ? "Seeking locked. Unlock in More." : "Seeking unlocked");
  }

  void prompt() {
    if (h.s == null
        || h.b == null
        || h.b.timerStop < 0
        || h.browsing
        || h.openDialog != null
        || !h.page.isEmpty()
        || !h.resumed
        || p().playing
        || p().grace > 0
        || p().locked
        || !p().enabled("recover")) return;
    Book x = h.b;
    int end = x.timerStop;
    if (end != x.pos) return;
    ThemedDialog d = dialog("Resume after sleep");
    d.message(x.name());
    int mins = p().prefs.getInt("minutesBack", 5);
    int[] at = {
      end, x.timerStart, x.chapterStart(Math.max(0, end - 1)), Math.max(0, end - mins * 60000)
    };
    String[] names = {"Playback stopped", "Timer started", "Chapter start", mins + " min earlier"};
    for (int i = 0; i < 4; i++) {
      int pos = at[i];
      if (pos < 0 || pos >= x.duration) continue;
      d.option(
          names[i] + "   " + h.time(pos),
          i == 0,
          null,
          () -> {
            if (h.b == x && !p().playing && !p().locked) {
              p().jump(pos);
              p().play();
            }
          });
    }
    Runnable later =
        () -> {
          x.timerStop = -1;
          p().save(x);
        };
    d.action("Dismiss", later);
    d.setOnCancelListener(v -> later.run());
    d.show();
  }

  static final String[] TOOLS = {
    "Audio", "Sleep", "Bookmark", "Contents", "Up next", "Lock", "Private", "Notes", "Library"
  };

  String[] shortcuts() {
    String[] a = new String[4];
    for (int i = 0; i < 4; i++) a[i] = p().prefs.getString("tool" + i, TOOLS[i]);
    return a;
  }

  void customize() {
    String[] a = shortcuts();
    ThemedDialog d = dialog("Player shortcuts");
    for (int i = 0; i < 4; i++) {
      int n = i;
      d.option(
          (n + 1) + "   " + a[n],
          false,
          null,
          () ->
              h.choose(
                  "Shortcut " + (n + 1),
                  TOOLS,
                  Arrays.asList(TOOLS).indexOf(a[n]),
                  null,
                  k -> {
                    int other = Arrays.asList(a).indexOf(TOOLS[k]);
                    SharedPreferences.Editor e = p().prefs.edit();
                    if (other >= 0) e.putString("tool" + other, a[n]);
                    e.putString("tool" + n, TOOLS[k]).apply();
                    h.render();
                    customize();
                  }));
    }
    d.option(
        "Restore original four",
        false,
        null,
        () -> {
          for (int i = 0; i < 4; i++) p().prefs.edit().remove("tool" + i).apply();
          h.render();
        });
    close(d);
  }

  void tools() {
    h.choose("Player tools", TOOLS, i -> run(TOOLS[i]));
  }

  void run(String t) {
    switch (t) {
      case "Sleep":
        h.sleepMenu();
        break;
      case "Audio":
        h.playbackSpeed();
        break;
      case "Bookmark":
        h.bookmark();
        break;
      case "Contents":
        h.contents(0);
        break;
      case "Up next":
        queue();
        break;
      case "Lock":
        lock();
        break;
      case "Private":
        privacy();
        break;
      case "Notes":
        marks();
        break;
      case "Library":
        h.library();
        break;
    }
  }

  void shortcut(String t, LinearLayout parent) {
    if ("Audio".equals(t)) {
      h.audioTool(parent);
      return;
    }
    int[] icons = {
      0,
      R.drawable.ic_moon,
      R.drawable.ic_bookmark,
      R.drawable.ic_contents,
      R.drawable.ic_sort,
      R.drawable.ic_lock,
      R.drawable.ic_private,
      R.drawable.ic_edit,
      R.drawable.ic_shelf
    };
    int index = Arrays.asList(TOOLS).indexOf(t);
    if (index < 1) return;
    String label =
        t.equals("Lock") && p().locked
            ? "Unlock"
            : t.equals("Private") && p().privateSession ? "Private on" : t;
    TextView v = h.tool(parent, icons[index], label, () -> run(t));
    if (t.equals("Sleep")) {
      h.sleep = v;
      h.timerRing();
    }
  }

  void cover(View v) {
    GestureDetector g =
        new GestureDetector(
            h,
            new GestureDetector.SimpleOnGestureListener() {
              public boolean onDown(MotionEvent e) {
                return true;
              }

              public void onLongPress(MotionEvent e) {
                h.bookOptions(h.b);
              }

              public boolean onSingleTapConfirmed(MotionEvent e) {
                return v.isAttachedToWindow() && v.performClick();
              }

              public boolean onDoubleTap(MotionEvent e) {
                float x = e.getX() / v.getWidth();
                if (x > 1f / 3 && x < 2f / 3) {
                  if (p().playing) p().pause();
                  else p().play();
                } else {
                  p().sample();
                  h.jump(
                      Index.seek(
                          h.b.pos, (x < .5 ? -1000 : 1000) * p().seconds(x >= .5), h.b.duration));
                }
                return true;
              }
            });
    v.setOnTouchListener((a, e) -> g.onTouchEvent(e));
  }

  void swipe(View v, Supplier<Book> book) {
    v.setOnTouchListener(
        new View.OnTouchListener() {
          float x, y;

          public boolean onTouch(View a, MotionEvent e) {
            if (e.getAction() == 0) {
              x = e.getRawX();
              y = e.getRawY();
            }

            if (e.getAction() == 1 && h.openDialog == null) {
              float dx = e.getRawX() - x, dy = e.getRawY() - y;
              if (book == null
                  ? dy < -h.dp(32) && Math.abs(dx) < -dy
                  : Math.abs(dx) > h.dp(54) && Math.abs(dx) > Math.abs(dy) * 2) {
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                a.onTouchEvent(cancel);
                cancel.recycle();
                if (book == null) h.player();
                else if (dx > 0) play(book.get());
                else h.bookOptions(book.get());
                return true;
              }
            }
            return false;
          }
        });
  }

  void fine(SeekBar bar) {
    bar.setOnTouchListener(
        new View.OnTouchListener() {
          float last, y;
          double pos;

          public boolean onTouch(View v, MotionEvent e) {
            if (!v.isEnabled()) return false;
            int w = Math.max(1, v.getWidth() - v.getPaddingLeft() - v.getPaddingRight());
            switch (e.getActionMasked()) {
              case MotionEvent.ACTION_DOWN:
                v.getParent().requestDisallowInterceptTouchEvent(true);
                h.dragging = true;
                y = e.getRawY();
                last = e.getRawX();
                pos = (e.getX() - v.getPaddingLeft()) * (double) bar.getMax() / w;
                break;
              case MotionEvent.ACTION_MOVE:
                double scale = Math.max(1, Math.min(64, Math.pow(2, (y - e.getRawY()) / h.dp(26))));
                pos += (e.getRawX() - last) * bar.getMax() / w / scale;
                last = e.getRawX();
                break;
              case MotionEvent.ACTION_UP:
                h.dragging = false;
                h.jump(h.seekStart + bar.getProgress());
                return true;
              default:
                h.dragging = false;
                return true;
            }
            pos = Math.max(0, Math.min(bar.getMax(), pos));
            bar.setProgress((int) pos);
            h.showPosition(h.seekStart + (int) pos);
            if (!p().enabled("chapterNumbers"))
              h.chapter.setText(h.chapterName(h.seekStart + (int) pos));
            return true;
          }
        });
  }

  void play(Book x) {
    h.browsing = false;
    h.page = "";
    if (h.b != x) p().select(x);
    p().play();
    h.render();
  }

  void enqueue(Book x) {
    if (x.status() == Book.Status.FINISHED) {
      p().toast("Change the finished status before adding");
      return;
    }
    long last = 0;
    for (Book b : p().books) last = Math.max(last, b.queued);
    x.queued = last + 1;
    p().save(x);
    queue();
  }

  void queue() {
    ThemedDialog d = dialog("Up next");
    ArrayList<Book> q = new ArrayList<>();
    for (Book b : p().books) if (b.visible() && b.queued > 0) q.add(b);
    q.sort(Comparator.comparingLong(x -> x.queued));
    if (q.isEmpty()) d.message("Add a book from its library menu.");
    for (int row = 0; row < q.size(); row++) {
      int i = row;
      Book b = q.get(i);
      d.option(
          (i + 1) + "   " + b.display(),
          false,
          null,
          () -> {
            ThemedDialog actions = dialog(b.name());
            actions.option("Play", false, null, () -> play(b));
            for (int offset : new int[] {-1, 1})
              if (i + offset >= 0 && i + offset < q.size())
                actions.option(
                    offset < 0 ? "Move up" : "Move down",
                    false,
                    null,
                    () -> {
                      Book other = q.get(i + offset);
                      long swap = b.queued;
                      b.queued = other.queued;
                      other.queued = swap;
                      p().save(other);
                      p().save(b);
                      queue();
                    });
            actions.option(
                "Remove from queue",
                false,
                null,
                () -> {
                  b.queued = 0;
                  p().save(b);
                  queue();
                });
            close(actions);
          });
    }
    Book next = h.b == null ? null : Book.next(p().books, h.b, true);
    if (next != null && next.queued == 0)
      d.option("Next in series   + " + next.display(), false, null, () -> enqueue(next));
    new Controls(h).toggle(d.section(), "autoplay", "Autoplay queued books", null);
    close(d);
  }

  void options(ThemedDialog d, Book x) {
    d.option(
        x.queued > 0 ? "View in Up next" : "Add to Up next",
        false,
        null,
        () -> {
          if (x.queued > 0) queue();
          else enqueue(x);
        });
    d.option("Collections", false, null, () -> collections(Collections.singleton(x)));
    d.option("Cover artwork", false, null, () -> art(x));
    d.option("Select multiple", false, null, () -> bulk(x));
  }

  void art(Book x) {
    ThemedDialog d = dialog("Cover artwork");
    d.option(
        "Choose from device",
        false,
        null,
        () -> h.editBook(x, x.title, x.author, x.series, x.narrator, null));
    if (x.art(h).exists())
      d.option(
          "Saved artwork",
          !x.generated,
          null,
          () -> {
            x.generated = false;
            p().save(x);
            h.render();
          });
    d.option(
        "Generated with current theme",
        x.generated || !x.art(h).exists(),
        null,
        () -> {
          x.generated = true;
          p().save(x);
          h.render();
        });
    d.option(
        "Extract embedded artwork",
        false,
        null,
        () ->
            h.task(
                "Reading artwork",
                () -> {
                  for (String f : x.tracks.values()) {
                    MediaMetadataRetriever r = new MediaMetadataRetriever();
                    try {
                      r.setDataSource(new File(x.dir(h), f).getPath());
                      if (Book.cover(x.art(h), r.getEmbeddedPicture(), true))
                        return () -> {
                          x.generated = false;
                          h.covers.invalidate(x);
                          p().save(x);
                          h.render();
                        };
                    } finally {
                      r.release();
                    }
                  }
                  throw new IOException();
                },
                "No readable embedded cover"));
    close(d);
  }

  void bulk(Book first) {
    Set<Book> chosen = new LinkedHashSet<>();
    chosen.add(first);
    ThemedDialog d = dialog("Select books");
    List<Book> all = h.order().sorted(p().available());
    TextView count = d.toggle("Select all");
    ListView items = new ListView(h);
    d.list(items);
    BaseAdapter adapter =
        new BaseAdapter() {
          public int getCount() {
            return all.size();
          }

          public Book getItem(int i) {
            return all.get(i);
          }

          public long getItemId(int i) {
            return i;
          }

          public View getView(int i, View recycled, ViewGroup parent) {
            CheckedTextView t =
                recycled == null ? new CheckedTextView(h) : (CheckedTextView) recycled;
            Book x = getItem(i);
            boolean on = chosen.contains(x);
            Look l = h.l;
            t.setText(x.display());
            t.setTextSize(15);
            t.setTypeface(l.font);
            t.setMinHeight(h.dp(52));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(h.dp(12), h.dp(9), h.dp(12), h.dp(9));
            t.setCheckMarkDrawable(
                on ? R.drawable.selected : android.R.drawable.checkbox_off_background);
            t.setCheckMarkTintList(
                android.content.res.ColorStateList.valueOf(on ? l.accent : l.muted));
            t.setChecked(on);
            t.setBackground(h.shape(on ? l.panel : l.bg, l.radius));
            t.setTextColor(on ? l.accent : l.fg);
            return t;
          }
        };
    items.setAdapter(adapter);
    Runnable update =
        () -> {
          count.setText(
              (chosen.size() == all.size() ? "Clear all" : "Select all")
                  + "   /   "
                  + chosen.size()
                  + " selected");
          adapter.notifyDataSetChanged();
        };
    count.setOnClickListener(
        v -> {
          if (chosen.size() == all.size()) chosen.clear();
          else chosen.addAll(all);
          update.run();
        });
    items.setOnItemClickListener(
        (parent, v, pos, id) -> {
          Book x = all.get(pos - items.getHeaderViewsCount());
          if (!chosen.remove(x)) chosen.add(x);
          update.run();
        });
    d.onTheme(l -> update.run());
    d.action("Cancel", null);
    d.action(
        "Edit",
        () -> {
          if (chosen.isEmpty()) return;
          h.choose(
              "Edit " + chosen.size() + " books",
              new String[] {"Collections", "Listening status", "Author", "Series", "Narrator"},
              i -> {
                if (i == 0) collections(chosen);
                else if (i == 1)
                  h.choose(
                      "Status",
                      new String[] {"Not started", "In progress", "Finished"},
                      k -> apply(chosen, x -> x.marked = Book.Status.values()[k]));
                else
                  h.input(
                      "Set " + new String[] {"", "", "author", "series", "narrator"}[i],
                      "",
                      "Blank clears field",
                      value ->
                          apply(
                              chosen,
                              x -> {
                                if (i == 2) x.author = value;
                                else if (i == 3) x.series = value;
                                else x.narrator = value;
                              }));
              });
        });
    d.show();
  }

  void apply(Collection<Book> books, Consumer<Book> change) {
    for (Book b : books) {
      change.accept(b);
      p().save(b);
    }
    p().refresh();
  }

  void collections(Collection<Book> books) {
    Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    for (Book b : p().available()) names.addAll(b.collections);
    ThemedDialog d = dialog("Collections");
    d.option(
        "+ New collection",
        false,
        null,
        () ->
            h.input(
                "New collection",
                "",
                "Collection name",
                name -> {
                  if (!name.isEmpty()) apply(books, x -> x.collections.add(name));
                }));
    for (String name : names) {
      boolean all = books.stream().allMatch(x -> x.collections.contains(name));
      d.option(
          (all ? "Remove from " : "Add to ") + name,
          all,
          null,
          () ->
              apply(
                  books,
                  x -> {
                    if (all) x.collections.remove(name);
                    else x.collections.add(name);
                  }));
    }
    close(d);
  }

  void storage() {
    List<Book> books = p().publicBooks();
    h.task(
        "Calculating storage",
        () -> {
          Map<Book, Long> sizes = new HashMap<>();
          long sum = 0;
          for (Book b : books) {
            long n = 0;
            File[] files = b.dir(h).listFiles();
            if (files != null) for (File f : files) n += f.length();
            sizes.put(b, n);
            sum += n;
          }
          books.sort(Comparator.comparingLong((Book x) -> sizes.get(x)).reversed());
          String total = android.text.format.Formatter.formatFileSize(h, sum);
          return () -> {
            ThemedDialog d = dialog("Storage   " + total);
            for (Book b : books)
              d.option(
                  android.text.format.Formatter.formatFileSize(h, sizes.get(b)) + "   " + b.name(),
                  false,
                  null,
                  () -> h.bookOptions(b));
            close(d);
          };
        },
        "Storage unavailable");
  }

  void check(List<Uri> files, Runnable accept) {
    if (p().enabled("noDuplicates")) {
      accept.run();
      return;
    }
    Set<String> known = new HashSet<>();
    Set<Long> lengths = new HashSet<>();
    List<Book> books = p().publicBooks();
    h.task(
        "Checking for duplicates",
        () -> {
          for (Book b : books) {
            known.addAll(b.sources);
            for (String part : b.tracks.values()) lengths.add(new File(b.dir(h), part).length());
          }
          int count = 0;
          for (Uri u : files) {
            boolean found = !known.add(AudioFolder.source(u));
            try (android.database.Cursor c =
                h.getContentResolver().query(u, new String[] {"_size"}, null, null, null)) {
              if (c != null && c.moveToFirst() && c.getLong(0) > 0 && !lengths.add(c.getLong(0)))
                found = true;
            } catch (Exception ignored) {
            }
            if (found) count++;
          }
          if (count == 0) return accept;
          int n = count;
          return () -> {
            ThemedDialog d = dialog("Possible duplicates");
            d.message(
                n
                    + " files share a source or size with another track. Equal sizes can be"
                    + " coincidental.");
            d.action("Cancel", null);
            d.action("Import anyway", accept);
            d.show();
          };
        },
        "Could not check the selected files");
  }

  String tag(String key) {
    return p().prefs.getString("label." + key, key);
  }

  int color(String key) {
    return new int[] {h.l.fg, h.l.accent, h.l.secondary, h.l.muted}
        [p().prefs.getInt("color." + key, Arrays.asList(Book.TAGS).indexOf(key) < 1 ? 0 : 1)];
  }

  void marks() {
    ThemedDialog d = dialog("Library bookmarks");
    d.option("Search notes", false, null, () -> dSearch());
    d.option(
        "Category names and colors",
        false,
        null,
        () -> {
          String[] names = Book.TAGS.clone();
          for (int i = 0; i < names.length; i++) names[i] = tag(names[i]);
          h.choose(
              "Category",
              names,
              i -> {
                String key = Book.TAGS[i];
                h.input(
                    "Category name",
                    tag(key),
                    key,
                    v ->
                        h.choose(
                            "Theme color",
                            new String[] {"Text", "Accent", "Secondary", "Muted"},
                            j -> {
                              p().prefs
                                  .edit()
                                  .putString("label." + key, Index.fill(v, key))
                                  .putInt("color." + key, j)
                                  .apply();
                              marks();
                            }));
              });
        });
    d.option("Export notes", false, null, () -> h.vault.notes());
    new Controls(h).toggle(d.section(), "preview", "Offer 8-second preview", null);
    rows(d, "");
    close(d);
  }

  void dSearch() {
    dialog("Search bookmarks")
        .input(
            "",
            "Note, category or title",
            "Search",
            v -> {
              ThemedDialog d = dialog("Results");
              rows(d, v);
              close(d);
            });
  }

  void rows(ThemedDialog d, String query) {
    class Hit {
      final Book book;
      final int at;
      final String key, label;

      Hit(Book b, int position) {
        book = b;
        at = position;
        key = b.categories.getOrDefault(at, Book.TAGS[0]);
        label = b.name() + "   " + h.time(at) + "\n" + tag(key) + " / " + b.marks.get(at);
      }
    }
    List<Hit> hits = new ArrayList<>();
    String text = query.toLowerCase(Locale.ROOT);
    for (Book b : LibraryOrder.TITLE.sorted(p().available()))
      for (int at : b.marks.keySet()) {
        Hit hit = new Hit(b, at);
        if (hit.label.toLowerCase(Locale.ROOT).contains(text)) hits.add(hit);
      }
    if (hits.isEmpty()) {
      d.message("No matching bookmarks");
      return;
    }
    ListView items = new ListView(h);
    d.list(items);
    BaseAdapter adapter =
        new BaseAdapter() {
          public int getCount() {
            return hits.size();
          }

          public Hit getItem(int i) {
            return hits.get(i);
          }

          public long getItemId(int i) {
            return i;
          }

          public View getView(int i, View recycled, ViewGroup parent) {
            TextView t = recycled == null ? new TextView(h) : (TextView) recycled;
            Hit x = getItem(i);
            t.setText(x.label);
            t.setTextSize(15);
            t.setTypeface(h.l.font);
            t.setTextColor(color(x.key));
            t.setMinHeight(h.dp(52));
            t.setPadding(h.dp(12), h.dp(10), h.dp(12), h.dp(10));
            return t;
          }
        };
    items.setAdapter(adapter);
    items.setOnItemClickListener(
        (parent, v, pos, id) -> {
          Hit hit = hits.get(pos - items.getHeaderViewsCount());
          d.dismiss();
          visit(hit.book, hit.at);
        });
    d.onTheme(l -> adapter.notifyDataSetChanged());
  }

  MediaPlayer preview;
  AudioFocusRequest previewFocus;

  void stopPreview() {
    if (previewFocus != null) {
      h.getSystemService(AudioManager.class).abandonAudioFocusRequest(previewFocus);
      previewFocus = null;
    }
    if (preview != null) {
      preview.release();
      preview = null;
    }
  }

  void find(Book x) {
    ThemedDialog d = dialog("Find my place");
    Set<String> seen = new HashSet<>();
    for (String r : x.history) {
      String[] fields = r.split("[|]", 3);
      if (fields.length != 3 || !seen.add(fields[2])) continue;
      int at = Integer.parseInt(fields[0]);
      String label = fields[2].equals("Played") ? "Session start" : fields[2];
      d.option(
          label
              + "   "
              + h.time(at)
              + "\n"
              + java.text.DateFormat.getDateTimeInstance(3, 3)
                  .format(new Date(Long.parseLong(fields[1]))),
          false,
          null,
          () -> visit(x, at, true));
    }
    if (seen.isEmpty()) d.message("No saved listening history");
    close(d);
  }

  void visit(Book x, int at) {
    visit(x, at, false);
  }

  void visit(Book x, int at, boolean history) {
    if (p().locked) {
      p().toast("Unlock seeking first");
      return;
    }
    Runnable jump =
        () -> {
          stopPreview();
          if (h.b != x) p().select(x);
          h.player();
          h.jump(at);
        };
    if (!history && !p().enabled("preview")) {
      jump.run();
      return;
    }
    ThemedDialog d = dialog((history ? "Position   " : "Bookmark   ") + h.time(at));
    d.message(x.name() + "\n" + x.marks.getOrDefault(at, ""));
    h.button(
        d.section(),
        "Preview 8 seconds",
        false,
        () -> {
          stopPreview();
          p().pause();
          try {
            int start = x.tracks.floorKey(at);
            MediaPlayer m = new MediaPlayer();
            preview = m;
            previewFocus =
                new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(p().attrs)
                    .setOnAudioFocusChangeListener(
                        change -> {
                          if (change < 0 && preview == m) stopPreview();
                        })
                    .build();
            if (p().manager.requestAudioFocus(previewFocus)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) throw new IOException();
            m.setAudioAttributes(p().attrs);
            m.setDataSource(new File(x.dir(h), x.tracks.get(start)).getPath());
            m.setOnErrorListener(
                (a, b, c) -> {
                  if (preview == a) stopPreview();
                  return true;
                });
            m.setOnPreparedListener(
                a -> {
                  if (a == preview) a.seekTo(at - start, MediaPlayer.SEEK_CLOSEST);
                });
            m.setOnSeekCompleteListener(
                a -> {
                  if (a == preview) {
                    a.start();
                    h.h.postDelayed(
                        () -> {
                          if (preview == a) stopPreview();
                        },
                        8000);
                  }
                });
            m.setOnCompletionListener(
                a -> {
                  if (preview == a) stopPreview();
                });
            m.prepareAsync();
          } catch (Exception e) {
            stopPreview();
            p().toast("Preview unavailable");
          }
        });
    d.setOnDismissListener(v -> stopPreview());
    d.action("Cancel", null);
    d.action("Jump", jump);
    d.show();
  }
}
