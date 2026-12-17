package local.lstn;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.text.DateFormat;
import java.util.*;
import org.json.*;

public class Main extends Activity {
  Player s;
  ThemedDialog openDialog;
  CancellationSignal activeScan;
  Uri pendingFolder;
  Look l;
  Book b;
  LinearLayout root, body;
  TextView clock, status, sleep, chapter;
  SeekBar bar;
  boolean dragging;
  Handler h = new Handler(Looper.getMainLooper());
  int tab;
  final SharedPreferences.OnSharedPreferenceChangeListener themeListener =
      (prefs, key) -> {
        if (KrnlThemeReceiver.LAST.equals(key)) {
          if (l != Look.current(this)) render();
          else if (openDialog != null) openDialog.restyle();
        }
      };
  final ServiceConnection connection =
      new ServiceConnection() {
        public void onServiceConnected(ComponentName name, IBinder binder) {
          s = ((Player.Link) binder).get();
          s.changed = Main.this::render;
          render();
          if (pendingFolder != null) {
            new FolderMenu(Main.this).scan(pendingFolder, true);
            pendingFolder = null;
          }
        }

        public void onServiceDisconnected(ComponentName name) {
          s = null;
          finish();
        }
      };

  public void onCreate(Bundle state) {
    super.onCreate(state);
    getSharedPreferences("player", 0).registerOnSharedPreferenceChangeListener(themeListener);
    root = column();
    setContentView(root);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i.consumeSystemWindowInsets();
        });
    getWindow().getDecorView().setSystemUiVisibility(1792);
    bindService(new Intent(this, Player.class), connection, BIND_AUTO_CREATE);
  }

  protected void onDestroy() {
    if (activeScan != null) activeScan.cancel();
    getSharedPreferences("player", 0).unregisterOnSharedPreferenceChangeListener(themeListener);
    if (s != null) s.changed = null;
    if (openDialog != null) openDialog.dismiss();
    unbindService(connection);
    super.onDestroy();
  }

  protected void onResume() {
    super.onResume();
    h.post(pulse);
  }

  protected void onPause() {
    h.removeCallbacks(pulse);
    super.onPause();
  }

  Runnable pulse =
      new Runnable() {
        public void run() {
          update();
          h.postDelayed(this, 400);
        }
      };

  int dp(int x) {
    return Math.round(x * getResources().getDisplayMetrics().density);
  }

  LinearLayout column() {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(1);
    return v;
  }

  LinearLayout row(LinearLayout parent) {
    LinearLayout r = new LinearLayout(this);
    r.setGravity(Gravity.CENTER_VERTICAL);
    parent.addView(r, -1, -2);
    return r;
  }

  void gap(LinearLayout parent, int n) {
    parent.addView(new View(this), -1, dp(n));
  }

  GradientDrawable shape(int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  TextView label(LinearLayout parent, String title, int size, int color) {
    TextView t = new TextView(this);
    t.setText(title);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setTypeface(l.font);
    t.setGravity(Gravity.CENTER);
    t.setPadding(dp(3), dp(4), dp(3), dp(4));
    if (parent.getOrientation() == 0) parent.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
    else parent.addView(t, -1, -2);
    return t;
  }

  TextView button(LinearLayout parent, String title, boolean primary, Runnable action) {
    TextView t = label(parent, title, 14, primary ? l.bg : l.fg);
    t.setMinHeight(dp(48));
    t.setTypeface(l.font, Typeface.BOLD);
    t.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(l.line), shape(primary ? l.accent : l.panel, l.radius), null));
    ((LinearLayout.LayoutParams) t.getLayoutParams()).setMargins(dp(2), dp(3), dp(2), dp(3));
    t.setOnClickListener(v -> action.run());
    return t;
  }

  void header(LinearLayout parent, String title) {
    gap(parent, 10);
    TextView t = label(parent, title, 12, l.accent);
    t.setGravity(Gravity.START);
    t.setLetterSpacing(.12f);
    gap(parent, 5);
  }

  String time(long ms) {
    long n = Math.max(0, ms / 1000);
    return String.format(Locale.US, "%d:%02d:%02d", n / 3600, n / 60 % 60, n % 60);
  }

  int percent(Book x) {
    return (int) (100L * x.pos / x.duration);
  }

  void update() {
    if (s == null || b == null || bar == null || dragging) return;
    bar.setProgress(b.pos);
    clock.setText(time(b.pos) + " / " + time(b.duration));
    status.setText(percent(b) + "% · " + time((long) ((b.duration - b.pos) / s.speed)) + " left");
    chapter.setText(b.chapters.floorEntry(b.pos).getValue());
    if (tab == 0
        && entries != null
        && !Objects.equals(entries.getTag(), b.chapters.floorKey(b.pos))) list();
    sleep.setText(
        s.sleepAt >= 0
            ? "Ch. end"
            : s.deadline == 0 ? "Sleep" : time(s.deadline - SystemClock.elapsedRealtime() + 999));
  }

  View motif() {
    return new View(this) {
      protected void onDraw(Canvas c) {
        float w = getWidth(), y = getHeight() / 2f, u = Math.min(w / 320, y / 80);
        Paint p = new Paint(1);
        p.setStrokeWidth(3 * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = -31; i <= 31; i++) {
          int k = Math.abs(i);
          float a =
              (float)
                  (3
                      + Math.pow(Math.cos(k * .21), 2)
                          * Math.max(0, 54 - k * 1.6)
                          * (1 + .29 * Math.sin(k * 1.8)));
          p.setColor(k < 15 ? l.accent : l.muted);
          float x = w / 2 + i * 4.8f * u;
          c.drawLine(x, y - a * u, x, y + a * u, p);
        }
      }
    };
  }

  String cached;
  Bitmap bitmap;

  void render() {
    if (isDestroyed() || s == null) return;
    Look previous = l;
    l = Look.current(this);
    if (previous != l && openDialog != null) openDialog.restyle();
    b = s.book;
    bar = null;
    dragging = false;
    root.removeAllViews();
    root.setBackgroundColor(l.bg);
    getWindow().setStatusBarColor(l.bg);
    getWindow().setNavigationBarColor(l.bg);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(1792 + (Color.valueOf(l.bg).luminance() > .45 ? 8208 : 0));
    LinearLayout top = row(root);
    top.setPadding(dp(14), dp(8), dp(14), dp(6));
    TextView logo = label(top, "LSTN", 21, l.accent);
    logo.setLetterSpacing(.16f);
    logo.setTypeface(Typeface.MONOSPACE, 1);
    logo.setGravity(Gravity.START);
    button(top, "Library", false, this::library);
    button(top, "Themes", false, this::themes);
    ScrollView scroll = new ScrollView(this);
    root.addView(scroll, -1, -1);
    scroll.setFillViewport(true);
    body = column();
    body.setPadding(dp(18), dp(6), dp(18), dp(24));
    scroll.addView(body);
    if (b == null) {
      body.setGravity(Gravity.CENTER);
      body.addView(motif(), -1, dp(172));
      label(body, "Your library", 28, l.fg).setTypeface(l.font, 1);
      label(body, "Choose a book or select several tracks\nto listen to them as one.", 16, l.muted);
      gap(body, 22);
      button(body, "＋    Add audiobook", true, this::pick);
      FolderMenu folder = new FolderMenu(this);
      if (folder.hasFolder()) button(body, "Rescan folder", false, folder::rescan);
      button(body, folder.hasFolder() ? "Manage folder" : "Choose audiobook folder", false, folder::show);
      gap(body, 10);
      label(body, "Private copy on this device  ·  No account", 13, l.muted);
      gap(body, 64);
      return;
    }
    File art = b.art(this);
    int side =
        dp(Math.min(252, Math.max(124, getResources().getConfiguration().screenHeightDp / 4)));
    if (art.exists()) {
      if (!art.getPath().equals(cached)) {
        bitmap = BitmapFactory.decodeFile(art.getPath());
        cached = art.getPath();
      }
      ImageView iv = new ImageView(this);
      iv.setImageBitmap(bitmap);
      iv.setAdjustViewBounds(true);
      body.addView(iv, -1, side);
    } else body.addView(motif(), -1, side);
    gap(body, 8);
    TextView title = label(body, b.name(), 22, l.fg);
    title.setTypeface(l.font, 1);
    title.setMaxLines(3);
    label(body, Index.fill(b.author, "Unknown author"), 15, l.muted);
    if (Index.lookup(b.title, b.author, art.exists())) {
      TextView find =
          label(
              body,
              "Find missing " + (art.exists() ? "details" : "cover") + " online  ›",
              14,
              l.accent);
      find.setMinHeight(dp(40));
      find.setOnClickListener(v -> search());
    }
    gap(body, 6);
    chapter = label(body, "", 15, l.secondary);
    chapter.setMaxLines(2);
    bar =
        new SeekBar(this) {
          final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);

          protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (b == null) return;
            marker.setColor(l.secondary);
            marker.setStrokeWidth(dp(1));
            float width = getWidth() - getPaddingLeft() - getPaddingRight(), y = getHeight() / 2f;
            float last = -100;
            for (int at : b.chapters.keySet()) {
              float x = getPaddingLeft() + width * at / b.duration;
              if (at > 0
                  && x - last >= dp(3)
                  && Math.abs(at - getProgress()) * width / b.duration > dp(9)) {
                canvas.drawLine(x, y - dp(5), x, y + dp(5), marker);
                last = x;
              }
            }
          }
        };
    bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    bar.setContentDescription("Book position");
    bar.setMax(b.duration);
    bar.setProgressTintList(ColorStateList.valueOf(l.accent));
    bar.setThumbTintList(ColorStateList.valueOf(l.accent));
    bar.setProgressBackgroundTintList(ColorStateList.valueOf(l.line));
    body.addView(bar, -1, dp(38));
    LinearLayout times = row(body);
    clock = label(times, "", 12, l.muted);
    clock.setGravity(Gravity.START);
    status = label(times, "", 12, l.muted);
    status.setGravity(Gravity.END);
    for (TextView t : new TextView[] {clock, status}) {
      t.setMaxLines(1);
      t.setAutoSizeTextTypeUniformWithConfiguration(
          9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    }
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar v) {
            dragging = true;
          }

          public void onProgressChanged(SeekBar v, int t, boolean user) {
            if (user) {
              clock.setText(time(t));
              chapter.setText(b.chapters.floorEntry(t).getValue());
              if (!dragging) s.jump(t);
            }
          }

          public void onStopTrackingTouch(SeekBar v) {
            dragging = false;
            s.jump(v.getProgress());
          }
        });
    gap(body, 10);
    LinearLayout controls = row(body);
    button(controls, "−20 s", false, () -> s.skip(-20000)).setTextSize(17);
    TextView play =
        button(
            controls,
            s.playing ? "Ⅱ  Pause" : "▶  Play",
            true,
            () -> {
              if (s.playing) s.pause();
              else s.play();
            });
    play.setMinHeight(dp(60));
    play.setTextSize(17);
    button(controls, "+20 s", false, () -> s.skip(20000)).setTextSize(17);
    LinearLayout tools = row(body);
    button(tools, s.speed + "×", false, this::playbackSpeed);
    button(
        tools,
        s.boost == 0 ? "Boost" : "+" + s.boost + " dB",
        false,
        () ->
            choose(
                "Boost · Lower volume first",
                new String[] {"Off", "+3 dB", "+6 dB", "+9 dB", "+12 dB"},
                s.boost / 3,
                null,
                i -> {
                  s.boost = i * 3;
                  s.applyBoost();
                  render();
                }));
    sleep =
        button(
            tools,
            "Sleep",
            false,
            () ->
                choose(
                    "Sleep timer",
                    new String[] {
                      "Off",
                      "End of chapter",
                      "5 min",
                      "10 min",
                      "15 min",
                      "30 min",
                      "45 min",
                      "60 min"
                    },
                    s.sleepAt >= 0 ? 1 : s.deadline == 0 ? 0 : -1,
                    null,
                    i -> {
                      s.sleepAt = -1;
                      s.deadline = 0;
                      if (i == 1) s.chapterSleep();
                      if (i >= 2)
                        s.deadline =
                            SystemClock.elapsedRealtime()
                                + 60000L * new int[] {0, 0, 5, 10, 15, 30, 45, 60}[i];
                      update();
                    }));
    button(
        tools,
        "＋ Mark",
        false,
        () -> {
          s.sample();
          int at = b.pos;
          Book target = b;
          input(
              "Bookmark at " + time(at),
              "",
              "Optional note",
              note -> {
                target.marks.put(at, Index.fill(note, target.chapters.floorEntry(at).getValue()));
                s.save(target);
                tab = 1;
                render();
              });
        });
    gap(body, 12);
    LinearLayout tabs = row(body);
    drawTabs(tabs);
    entries = column();
    body.addView(entries, -1, -2);
    list();
    update();
  }

  void drawTabs(LinearLayout tabs) {
    tabs.removeAllViews();
    String[] names = {"Chapters", "Bookmarks", "History"};
    for (int j = 0; j < 3; j++) {
      int i = j;
      button(
          tabs,
          names[i],
          tab == i,
          () -> {
            tab = i;
            drawTabs(tabs);
            list();
          });
    }
  }

  LinearLayout entries;

  void list() {
    entries.removeAllViews();
    entries.setTag(b.chapters.floorKey(b.pos));
    if (tab == 2) {
      if (b.history.isEmpty()) label(entries, "Play or jump to create history.", 14, l.muted);
      else
        button(
            entries,
            "Clear history",
            false,
            () -> {
              b.history.clear();
              s.save();
              list();
            });
      for (String item : b.history) {
        String[] fields = item.split("[|]");
        int at = Integer.parseInt(fields[0]);
        item(
            at,
            fields[2]
                + "\n"
                + DateFormat.getDateTimeInstance(3, 3).format(new Date(Long.parseLong(fields[1]))));
      }
    } else {
      if (tab == 0)
        button(
            entries,
            "＋ Chapter at current position",
            false,
            () -> {
              s.sample();
              int at = b.pos;
              Book target = b;
              input(
                  "Chapter at " + time(at),
                  target.chapters.getOrDefault(at, ""),
                  "Chapter name",
                  name -> {
                    target.chapters.put(at, Index.fill(name, "Chapter at " + time(at)));
                    s.save(target);
                    render();
                  });
            });
      else if (b.marks.isEmpty()) label(entries, "Tap ＋ Mark to save a position.", 14, l.muted);
      for (Map.Entry<Integer, String> m : (tab == 0 ? b.chapters : b.marks).entrySet())
        item(m.getKey(), m.getValue());
    }
  }

  void item(int at, String name) {
    LinearLayout r = row(entries);
    TextView t = button(r, time(at) + (tab == 2 ? "    " : "   ") + name, false, () -> s.jump(at));
    t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    t.setPadding(dp(10), 0, dp(8), 0);
    if (tab == 0 && at == b.chapters.floorKey(b.pos)) t.setTextColor(l.secondary);
    if (tab == 1) {
      TextView del =
          button(
              r,
              "×",
              false,
              () -> {
                b.marks.remove(at);
                s.save();
                list();
              });
      del.setContentDescription("Delete bookmark");
      del.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
    }
  }

  interface Choice {
    void pick(int i);
  }

  interface Text {
    void accept(String t);
  }

  void playbackSpeed() {
    ThemedDialog dialog = new ThemedDialog(this, "Playback speed");
    for (float rate : new float[] {.5f, .75f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f}) {
      String label = rate == (int) rate ? (int) rate + "×" : rate + "×";
      dialog.speed(label, s.speed == rate, () -> s.rate(rate));
    }
    dialog.action("Cancel", null);
    dialog.show();
  }

  void choose(String title, String[] options, Choice fn) {
    choose(title, options, -1, null, fn);
  }

  void choose(String title, String[] options, int selected, Look[] previews, Choice fn) {
    ThemedDialog dialog = new ThemedDialog(this, title);
    for (int i = 0; i < options.length; i++) {
      int index = i;
      Look preview = previews != null && i >= 2 ? previews[i - 2] : null;
      TextView option = dialog.option(options[i], i == selected, preview, () -> fn.pick(index));
      if (previews != null && i == 1 && selected == 1) {
        dialog.onTheme(
            l -> {
              Look last = Look.find(this, s.prefs.getString(KrnlThemeReceiver.LAST, null));
              option.setText(options[1] + " · " + (last == null ? "Waiting" : last.name));
            });
      }
    }
    dialog.action("Cancel", null);
    dialog.show();
  }

  void input(String title, String text, String hint, Text fn) {
    new ThemedDialog(this, title).input(text, hint, "Save", fn::accept);
  }

  void themes() {
    Look[] palettes = Look.palettes(this);
    String[] names = new String[palettes.length + 2];
    names[0] = "Device · Paper / Monochrome";
    names[1] = "Follow KRNL";
    for (int i = 0; i < palettes.length; i++) names[i + 2] = palettes[i].name;
    String mode = s.prefs.getString("theme", ThemePolicy.DEVICE);
    int selected = KrnlThemeReceiver.MODE.equals(mode) ? 1 : 0;
    if (Look.find(this, mode) != null) {
      selected = Arrays.asList(names).indexOf(mode);
    }
    choose(
        "KRNL themes",
        names,
        selected,
        palettes,
        i -> {
          KrnlThemeReceiver.select(
              this,
              i == 0 ? ThemePolicy.DEVICE : i == 1 ? KrnlThemeReceiver.MODE : palettes[i - 2].name);
          render();
          if (i == 1)
            s.toast("In KRNL, open Settings → Connections & data → LSTN and enable Sync theme.");
        });
  }

  void library() {
    ThemedDialog dialog = new ThemedDialog(this, "Library");
    FolderMenu folder = new FolderMenu(this);
    if (folder.hasFolder()) dialog.folderActions(folder::rescan, folder::show);
    else dialog.option("Choose audiobook folder", false, null, folder::show);
    if (s.books.isEmpty()) dialog.message("Add an audiobook to start listening.");
    for (Book x : s.books) {
      dialog.book(
          x,
          () -> {
            tab = 0;
            if (x != b) s.select(x);
            else render();
          },
          () -> bookOptions(x));
    }
    dialog.action("Close", null);
    dialog.action("＋ Add book", this::pick);
    dialog.show();
  }

  void bookOptions(Book x) {
    choose(
        x.name(),
        new String[] {"Edit title", "Edit author", "Remove from library"},
        i -> {
          if (i < 2) {
            input(
                i == 0 ? "Book title" : "Author",
                i == 0 ? x.name() : x.author,
                i == 0 ? "Title" : "Author",
                value -> {
                  if (i == 0) x.title = value;
                  else x.author = value;
                  s.save(x);
                  render();
                });
            return;
          }
          ThemedDialog dialog = new ThemedDialog(this, "Remove book?");
          dialog.message(
              "Remove “"
                  + x.name()
                  + "” and delete its private copy, bookmarks and history? Your original files stay"
                  + " in place.");
          dialog.action("Cancel", null);
          dialog.action(
              "Remove",
              () -> {
                s.books.remove(x);
                if (x == b) s.select(s.books.isEmpty() ? null : s.books.get(0));
                s.prefs.edit().remove("book." + x.id).apply();
                x.delete(this);
                render();
              });
          dialog.show();
        });
  }

  void pick() {
    Intent i =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    startActivityForResult(i, 4);
  }

  protected void onActivityResult(int request, int result, Intent intent) {
    super.onActivityResult(request, result, intent);
    if (result != RESULT_OK || intent == null) return;
    if (request == AudioFolder.REQUEST && intent.getData() != null) {
      Uri tree = intent.getData();
      if (s == null) pendingFolder = tree;
      else new FolderMenu(this).scan(tree, true);
      return;
    }
    if (request != 4) return;
    ArrayList<Uri> files = new ArrayList<>();
    ClipData clip = intent.getClipData();
    if (clip != null) {
      for (int j = 0; j < clip.getItemCount(); j++) files.add(clip.getItemAt(j).getUri());
    } else if (intent.getData() != null) files.add(intent.getData());
    if (files.isEmpty()) return;
    Book x = new Book();
    task(
        "Importing " + files.size() + " file(s)…",
        () -> {
          try {
            x.ingest(this, files);
          } catch (Exception e) {
            x.delete(this);
            throw e;
          }
          return () -> {
            s.books.add(0, x);
            tab = 0;
            s.select(x);
          };
        },
        "Import failed. Check free space and choose playable, DRM-free audio files.");
  }

  interface Work {
    Runnable run() throws Exception;
  }

  void task(String text, Work work, String error) {
    task(text, work, error, null);
  }

  void task(String text, Work work, String error, CancellationSignal scan) {
    ThemedDialog d = new ThemedDialog(this, text);
    if (scan != null) {
      activeScan = scan;
      Runnable stop =
          () -> {
            scan.cancel();
            if (activeScan == scan) {
              activeScan = null;
              setRequestedOrientation(-1);
            }
          };
      d.action("Cancel", stop);
      d.setOnCancelListener(dialog -> stop.run());
    }
    d.busy();
    if (scan != null) d.setCancelable(true);
    setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED);
    new Thread(
            () -> {
              Runnable result;
              try {
                result = work.run();
              } catch (Exception e) {
                result = () -> s.toast(error);
              }
              Runnable done = result;
              h.post(
                  () -> {
                    if (!isDestroyed()) {
                      if (scan != null && activeScan != scan) return;
                      activeScan = null;
                      d.dismiss();
                      setRequestedOrientation(-1);
                      if (s != null && (scan == null || !scan.isCanceled())) done.run();
                    }
                  });
            })
        .start();
  }

  byte[] fetch(String url) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(10000);
    c.setReadTimeout(12000);
    c.setRequestProperty("User-Agent", "LSTN/1.1.1 (Android audiobook player)");
    try (InputStream in = c.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) != -1) {
        if (out.size() + n > 8000000) throw new IOException();
        out.write(buf, 0, n);
      }
      return out.toByteArray();
    } finally {
      c.disconnect();
    }
  }

  void search() {
    Book target = b;
    if (!Index.lookup(target.title, target.author, target.art(this).exists())) return;
    ThemedDialog dialog = new ThemedDialog(this, "Search Open Library");
    dialog.message(
        "Only the text below is sent when you search. Open Library sees your IP address. Selecting"
            + " a match fills missing fields and requests its cover only if yours is missing.");
    dialog.input(
        target.name(),
        "Book title or author",
        "Search",
        query -> {
          if (query.isEmpty()) return;
          task(
              "Searching Open Library…",
              () -> {
                String url =
                    "https://openlibrary.org/search.json?limit=12&fields=title,author_name,cover_i&q="
                        + URLEncoder.encode(query, "UTF-8");
                JSONArray docs =
                    new JSONObject(new String(fetch(url), "UTF-8")).getJSONArray("docs");
                ArrayList<String> rows = new ArrayList<>(),
                    titles = new ArrayList<>(),
                    authors = new ArrayList<>();
                ArrayList<Integer> covers = new ArrayList<>();
                for (int j = 0; j < docs.length(); j++) {
                  JSONObject doc = docs.getJSONObject(j);
                  JSONArray names = doc.optJSONArray("author_name");
                  String title = doc.optString("title"),
                      author = names == null ? "" : names.optString(0);
                  int id = doc.optInt("cover_i");
                  if ((target.title.isEmpty() && !title.isEmpty())
                      || (target.author.isEmpty() && !author.isEmpty())
                      || (!target.art(this).exists() && id > 0)) {
                    rows.add(title + "\n" + author + (id > 0 ? "  ·  Cover" : ""));
                    titles.add(title);
                    authors.add(author);
                    covers.add(id);
                  }
                }
                return () -> {
                  if (rows.isEmpty()) {
                    s.toast("No matches with missing details found");
                    return;
                  }
                  choose(
                      "Select a match",
                      rows.toArray(new String[0]),
                      j -> {
                        target.title = Index.fill(target.title, titles.get(j));
                        target.author = Index.fill(target.author, authors.get(j));
                        s.save(target);
                        render();
                        if (!target.art(this).exists() && covers.get(j) > 0)
                          task(
                              "Saving cover…",
                              () -> {
                                if (!Book.cover(
                                    target.art(this),
                                    fetch(
                                        "https://covers.openlibrary.org/b/id/"
                                            + covers.get(j)
                                            + "-L.jpg?default=false"))) throw new IOException();
                                return this::render;
                              },
                              "Cover unavailable. Saved text details.");
                      });
                };
              },
              "Search unavailable. Check your connection or try later.");
        });
  }
}
