package local.lstn;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.text.DateFormat;
import java.util.*;
import org.json.*;

public class Main extends Activity {
  Player s;
  int monthOffset;
  final Library lib = new Library(this);
  final Guard guard = new Guard(this);
  boolean scanLaunch;
  int lastSeries = -1;
  TextView seriesTime;

  void autoScan() {
    if (!scanLaunch
        || s == null
        || !resumed
        || guard.blocked
        || openDialog != null
        || b != null
            && b.timerStop >= 0
            && s.enabled("recover")
            && !browsing
            && b.timerStop == b.pos) return;
    scanLaunch = false;
    FolderMenu f = new FolderMenu(this);
    if (s.enabled("autoScan") && f.hasFolder()) f.rescan();
  }

  final Extra extra = new Extra(this);
  boolean finishTime;
  final Vault vault = new Vault(this);
  String page = "";
  boolean focused, resumed, wasPlaying;
  Controls.Ring ring;
  ImageButton previousChapter, nextChapter;

  void feedback(View view) {
    if (s != null && s.enabled("haptics"))
      view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
  }

  void page(String target) {
    page = target;
    render();
  }

  void message(String text) {
    if (guard.blocked) return;
    if (l == null || !resumed || openDialog != null) {
      Toast.makeText(this, text, Toast.LENGTH_LONG).show();
      return;
    }
    notice(text, "OK", () -> {});
  }

  ThemedDialog openDialog;
  CancellationSignal activeScan;
  Uri pendingFolder;
  static final int PICK_COVER = 6;
  Bundle coverDraft;
  boolean restoreEditor;
  Look l;
  Book b;
  LinearLayout root, body;
  TextView clock, status, sleep, chapter;
  SeekBar bar;
  boolean dragging;
  boolean chapterMode;
  int seekStart, seekEnd;
  View bookmarkNotice;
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
          for (Book.Status status : Book.Status.values())
            if (status.name().equals(s.prefs.getString("libraryFilter", null))) filter = status;
          s.changed = Main.this::render;
          s.feedback = Main.this::message;
          render();
          if (!guard.blocked) {
            widgetIntent();
            guard.continueResult();
          }
          vault.pending();
          if (restoreEditor) resumeEditor();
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
    guard.setup();
    scanLaunch = state == null && Intent.ACTION_MAIN.equals(getIntent().getAction());
    if (state != null) {
      lib.target = state.getString("relink");
      grouping = state.getString("grouping", "");
      group = state.getString("group", "");
      coverDraft = state.getBundle("coverDraft");
      browsing = state.getBoolean("library");
      query = state.getString("query");
      savedRow = state.getInt("savedRow");
      savedOffset = state.getInt("savedOffset");
      page = state.getString("page", "");
      focused = state.getBoolean("focus");
      firstRow = state.getInt("row");
      rowOffset = state.getInt("offset");
    }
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
          updateSearchSpace();
          return i.consumeSystemWindowInsets();
        });
    getWindow().getDecorView().setSystemUiVisibility(1792);
    bindService(new Intent(this, Player.class), connection, BIND_AUTO_CREATE);
  }

  protected void onDestroy() {
    dismissNotice();
    if (activeScan != null) activeScan.cancel();
    getSharedPreferences("player", 0).unregisterOnSharedPreferenceChangeListener(themeListener);
    if (s != null) {
      s.changed = null;
      s.feedback = null;
    }
    if (openDialog != null) openDialog.dismiss();
    unbindService(connection);
    super.onDestroy();
  }

  protected void onResume() {
    super.onResume();
    resumed = true;
    guard.enter();
    h.post(pulse);
  }

  protected void onPause() {
    extra.stopPreview();
    resumed = false;
    h.removeCallbacks(pulse);
    super.onPause();
  }

  Runnable pulse =
      new Runnable() {
        public void run() {
          update();
          if (!guard.blocked) {
            extra.prompt();
            autoScan();
          }
          h.postDelayed(this, s != null && s.playing ? 125 : 400);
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
    t.setOnClickListener(
        v -> {
          feedback(v);
          action.run();
        });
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

  final CoverArt covers = new CoverArt();
  boolean browsing;
  AbsListView shelf;
  String grouping = "", group = "";
  String category = "";
  boolean grid;
  ServerMenu server;

  @Override
  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    if (s != null && !guard.blocked) widgetIntent();
  }

  void widgetIntent() {
    String action = getIntent().getAction();
    if (action == null) return;
    if (action.equals("library") || action.startsWith("open.")) {
      setIntent(new Intent());
      if (openDialog != null) openDialog.dismiss();
      if (action.equals("library")) library();
      else
        for (Book x : s.books)
          if (x.visible() && action.equals("open." + x.id)) {
            browsing = false;
            if (x != s.book) s.select(x);
            else render();
            break;
          }
    }
  }

  int firstRow, rowOffset;
  TextView miniChapter;
  ThemedDialog contentsSheet;
  int highlighted = -1;
  final Map<Integer, TextView> chapterRows = new HashMap<>();

  @Override
  protected void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    rememberRow();
    state.putString("relink", lib.target);
    state.putString("grouping", grouping);
    state.putString("group", group);
    state.putBundle("coverDraft", coverDraft);
    state.putBoolean("library", browsing);
    state.putString("query", query);
    state.putInt("savedRow", savedRow);
    state.putInt("savedOffset", savedOffset);
    state.putString("page", page);
    state.putBoolean("focus", focused);
    state.putInt("row", firstRow);
    state.putInt("offset", rowOffset);
  }

  @Override
  public void onBackPressed() {
    if (!page.isEmpty()) {
      page(page.equals(Pages.SETTINGS) || page.equals(Pages.STATS) ? "" : Pages.SETTINGS);
      return;
    }
    if (focused) {
      focused = false;
      render();
      return;
    }
    if (shelf != null && query != null) closeSearch();
    else if (browsing && !group.isEmpty()) {
      group = "";
      resetShelf();
    } else if (browsing && b != null) player();
    else super.onBackPressed();
  }

  void rememberRow() {
    if (shelf != null && shelf.getChildCount() > 0) {
      firstRow = shelf.getFirstVisiblePosition();
      rowOffset = shelf.getChildAt(0).getTop();
    }
  }

  protected void onStop() {
    guard.leave();
    super.onStop();
  }

  public void onUserInteraction() {
    super.onUserInteraction();
    if (s != null) s.sound.touch();
  }

  void transition() {
    if (s.enabled("transitions")) {
      root.setAlpha(.5f);
      root.animate().alpha(1).setDuration(180).start();
    }
  }

  void player() {
    transition();
    browsing = false;
    render();
  }

  void library() {
    transition();
    focused = false;
    page = "";
    browsing = true;
    render();
  }

  Drawable glyph(int id, int size, int color) {
    Drawable icon = getDrawable(id).mutate();
    icon.setBounds(0, 0, dp(size), dp(size));
    icon.setTint(color);
    return icon;
  }

  void touch(View v, String description, Runnable action) {
    v.setFocusable(true);
    if (description != null) v.setContentDescription(description);
    v.setMinimumHeight(dp(48));
    v.setBackground(
        new RippleDrawable(ColorStateList.valueOf(l.line), null, shape(l.fg, l.radius)));
    v.setOnClickListener(
        t -> {
          feedback(t);
          action.run();
        });
    v.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          @Override
          public void onInitializeAccessibilityNodeInfo(
              View view, android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(view, info);
            info.setClassName(Button.class.getName());
          }
        });
  }

  ImageButton iconButton(LinearLayout parent, int id, String name, Runnable run) {
    ImageButton v = new ImageButton(this);
    v.setScaleType(ImageView.ScaleType.FIT_CENTER);
    int pad = dp(12);
    v.setPadding(pad, pad, pad, pad);
    if (id != 0) v.setImageDrawable(glyph(id, 24, l.fg));
    touch(v, name, run);
    parent.addView(v, dp(48), dp(48));
    return v;
  }

  boolean lowHeight() {
    return getResources().getConfiguration().screenHeightDp <= 340;
  }

  void playButton(LinearLayout parent, boolean mini) {
    int side = mini ? 48 : focused ? lowHeight() ? 76 : 100 : lowHeight() ? 54 : 68;
    ImageButton t =
        iconButton(
            parent,
            0,
            s.playing ? "Pause" : "Play",
            () -> {
              if (s.playing) s.pause();
              else s.play();
            });
    t.setImageDrawable(glyph(s.playing ? R.drawable.ic_pause : R.drawable.ic_play, 32, l.bg));
    if (wasPlaying != s.playing) {
      t.setScaleX(.84f);
      t.setScaleY(.84f);
      t.setAlpha(.55f);
      t.animate().scaleX(1).scaleY(1).alpha(1).setDuration(165).start();
    }
    wasPlaying = s.playing;
    int padding = dp(mini || lowHeight() ? 11 : focused ? 22 : 16);
    t.setPadding(padding, padding, padding, padding);
    t.setLayoutParams(new LinearLayout.LayoutParams(dp(side), dp(side)));
    t.setBackground(
        new RippleDrawable(ColorStateList.valueOf(l.line), shape(l.accent, side / 2), null));
  }

  void skipButton(LinearLayout controls, boolean forward) {
    ImageButton t =
        iconButton(
            controls,
            0,
            (forward ? "Forward " : "Back ") + s.seconds(forward) + " seconds",
            () -> {
              s.sample();
              jump(Index.seek(b.pos, s.seconds(forward) * (forward ? 1000 : -1000), b.duration));
            });
    t.setImageDrawable(new SkipIcon(l.fg, forward, s.seconds(forward)));
    int side =
        dp(
            focused
                ? 74
                : lowHeight() || getResources().getConfiguration().screenWidthDp < 340 ? 54 : 64);
    t.setLayoutParams(new LinearLayout.LayoutParams(side, side));
  }

  void limit(TextView t, int lines) {
    t.setMaxLines(lines);
    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
  }

  String chapterName(int position) {
    Map.Entry<Integer, String> entry = b.chapters.floorEntry(position);
    String name = entry.getValue();
    if (name.equals(b.name()) || name.equals(b.fallback)) {
      if (b.chapters.size() == 1) return "Chapters";
      if (entry.getKey() == 0) return "Chapter 1";
    }
    return name;
  }

  String shortTime(long ms) {
    long seconds = Math.max(0, (ms + 999) / 1000);
    if (seconds >= 60 && seconds < 600) return seconds / 60 + "m " + seconds % 60 + "s";
    long minutes = (ms + 59999) / 60000;
    if (seconds < 60) return seconds + "s";
    return (minutes >= 60 ? minutes / 60 + "h " : "") + minutes % 60 + "m";
  }

  String remaining(Book book) {
    return shortTime((long) ((book.duration - book.pos) / (double) s.rateFor(book))) + " left";
  }

  void update() {
    if (guard.blocked || s == null || b == null || dragging) return;
    if (bar != null) {
      seekStart = chapterMode ? b.chapterStart(b.pos) : 0;
      seekEnd = chapterMode ? b.chapterEnd(b.pos) : b.duration;
      bar.setMax(seekEnd - seekStart);
      int target = b.pos - seekStart;
      bar.setProgress(
          target, s.playing && target > bar.getProgress() && target - bar.getProgress() < 2000);
      if (miniChapter == null) showPosition(b.pos);
    }
    if (miniChapter != null) {
      String detail =
          b.chapters.size() == 1
              ? Index.fill(b.author, s.playing ? "Playing" : "Paused")
              : chapterName(b.pos);
      miniChapter.setText(remaining(b) + "  ·  " + detail);
      if (shelf != null)
        for (int i = 0; i < shelf.getChildCount(); i++) {
          ShelfRow item = (ShelfRow) shelf.getChildAt(i);
          if (item.book == b) item.updateProgress();
        }
    }
    if (seriesTime != null && lastSeries != b.pos / 1000) {
      seriesTime.setText(lib.series(b));
      lastSeries = b.pos / 1000;
    }
    if (chapter != null) {
      chapter.setText(chapterName(b.pos));
      bookTime.setText(
          percent(b)
              + "%  ·  "
              + (finishTime
                  ? "Finish at "
                      + android.text.format.DateFormat.getTimeFormat(this)
                          .format(
                              new Date(
                                  System.currentTimeMillis()
                                      + (long) ((b.duration - b.pos) / s.speed)))
                  : remaining(b)));
      if (previousChapter != null) {
        previousChapter.setEnabled(b.chapterStart(b.pos) > 0 || b.pos > 0);
        nextChapter.setEnabled(b.chapterEnd(b.pos) < b.duration);
        previousChapter.setAlpha(previousChapter.isEnabled() ? 1 : .35f);
        nextChapter.setAlpha(nextChapter.isEnabled() ? 1 : .35f);
      }
      if (ring != null) {
        long left = s.sleepAt >= 0 ? s.sleepAt - b.pos : s.deadline - SystemClock.elapsedRealtime();
        ring.fraction =
            s.timerLength > 0 ? Math.max(0, Math.min(1, left / (float) s.timerLength)) : 0;
        sleep.invalidate();
      }
      if (sleep != null)
        sleep.setText(
            s.sleepAt >= 0
                ? "Ch. " + b.chapters.headMap(s.sleepAt, false).size()
                : s.deadline == 0
                    ? "Sleep"
                    : time(s.deadline - SystemClock.elapsedRealtime() + 999));
    }
    if (openDialog == contentsSheet && contentsSheet != null && tab == 0) highlightChapter();
  }

  TextView bookTime;

  void render() {
    if (isDestroyed() || s == null || guard.blocked) return;
    rememberRow();
    Look previous = l;
    l = Look.current(this);
    if (s.playing) extra.stopPreview();
    if (b != s.book) {
      category = "";
      if (contentsSheet != null) contentsSheet.dismiss();
    }
    b = s.book;
    if (previous != l) HomeWidget.update(this, s.books, b, s.playing);
    if (previous != l && openDialog != null) openDialog.restyle();
    shelf = null;
    pullHint = null;
    pullStart = -1;
    miniChapter = null;
    bar = null;
    chapter = null;
    seriesTime = null;
    lastSeries = -1;
    ring = null;
    sleep = null;
    previousChapter = nextChapter = null;
    dragging = false;
    if (b == null) query = null;
    if (search != null && (!browsing || query == null)) hideKeyboard();
    search = null;
    searchMini = null;
    matchCount = null;
    dismissNotice();
    root.removeAllViews();
    root.setBackgroundColor(l.bg);
    getWindow().setStatusBarColor(l.bg);
    getWindow().setNavigationBarColor(l.bg);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(1792 + (Color.valueOf(l.bg).luminance() > .45 ? 8208 : 0));
    if (b == null || browsing || !s.enabled("focusCover")) focused = false;
    WindowManager.LayoutParams attrs = getWindow().getAttributes();
    float brightness = focused ? .12f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
    if (attrs.screenBrightness != brightness) {
      attrs.screenBrightness = brightness;
      getWindow().setAttributes(attrs);
    }
    if (!page.isEmpty()) {
      new Pages(this);
      return;
    }
    if (focused) {
      focusPlayer();
      update();
      return;
    }
    boolean showLibrary = browsing || b == null;
    LinearLayout top = row(root);
    top.setPadding(dp(14), dp(3), dp(8), dp(3));
    if (!showLibrary) {
      TextView back = label(top, "Library", 14, l.fg);
      back.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      back.setCompoundDrawablesRelative(glyph(R.drawable.ic_shelf, 20, l.fg), null, null, null);
      back.setCompoundDrawablePadding(dp(5));
      touch(back, null, this::library);
    }
    if (showLibrary && query != null) {
      searchBar(top);
    } else {
      if (showLibrary) {
        TextView title = label(top, "Library", 25, l.fg);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setTypeface(l.font, Typeface.BOLD);
        limit(title, 1);
        title.setAutoSizeTextTypeUniformWithConfiguration(
            14, 25, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        if (b != null) iconButton(top, R.drawable.ic_search, "Search library", this::startSearch);
        iconButton(top, R.drawable.ic_plus, "Add book", this::pick);
        FolderMenu folder = new FolderMenu(this);
        if (folder.hasFolder())
          iconButton(top, R.drawable.ic_rescan, "Rescan folder", folder::rescan);
        else iconButton(top, R.drawable.ic_folder, "Choose audiobook folder", folder::show);
      } else {
        TextView logo = label(top, s.locked ? "Locked" : "LSTN", s.locked ? 14 : 18, l.accent);
        if (s.locked) touch(logo, "Unlock seeking", extra::lock);
        logo.setLetterSpacing(.16f);
        logo.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        LinearLayout space = row(top);
        space.setGravity(Gravity.END);
        space.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        top = space;
      }
      iconButton(top, R.drawable.ic_more, "More options", this::more);
    }
    if (showLibrary) renderShelf();
    else renderPlayer();
    update();
  }

  void more() {
    ThemedDialog dialog = new ThemedDialog(this, "More");
    if (b != null) {
      dialog.option("Book details", false, null, () -> bookOptions(b));
      dialog.option("Audio settings", false, null, this::playbackSpeed);
      dialog.option("Up next", false, null, extra::queue);
      dialog.option("Bookmarks", false, null, extra::marks);
      if (!browsing)
        dialog.option(s.locked ? "Unlock seeking" : "Lock seeking", s.locked, null, extra::lock);
      if (!browsing) dialog.option("Player tools", false, null, extra::tools);
    }
    if (browsing || b == null) {
      dialog.option("Archive", false, null, () -> lib.special(false));
      dialog.option("Private collections", false, null, () -> lib.special(true));
    }
    dialog.option("Listening statistics", false, null, () -> page(Pages.STATS));
    dialog.option("Settings", false, null, () -> page(Pages.SETTINGS));
    dialog.action("Close", null);
    dialog.show();
  }

  void focusPlayer() {
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    root.addView(scroll, -1, -1);
    LinearLayout c = column();
    scroll.addView(c);
    c.setGravity(Gravity.CENTER_VERTICAL);
    c.setPadding(dp(18), 0, dp(18), 0);
    LinearLayout row = row(c);
    TextView close = label(row, "Exit focus", 14, l.accent);
    close.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    touch(
        close,
        null,
        () -> {
          focused = false;
          render();
        });
    sleep = tool(row, R.drawable.ic_moon, "Sleep", this::sleepMenu);
    sleep.setLayoutParams(new LinearLayout.LayoutParams(dp(88), -2));
    timerRing();
    gap(c, lowHeight() ? 0 : 24);
    TextView name = label(c, b.name(), lowHeight() ? 19 : 27, l.fg);
    limit(name, 2);
    name.setTypeface(l.font, Typeface.BOLD);
    bookTime = label(c, "", 15, l.muted);
    touch(
        bookTime,
        null,
        () -> {
          finishTime = !finishTime;
          update();
        });
    chapter = label(c, "", 16, l.fg);
    limit(chapter, 2);
    touch(chapter, null, () -> contents(0));
    timeline(c, false);
    gap(c, lowHeight() ? 0 : 26);
    LinearLayout controls = row(c);
    controls.setGravity(Gravity.CENTER);
    skipButton(controls, false);
    playButton(controls, false);
    skipButton(controls, true);
  }

  void timerRing() {
    ring = new Controls.Ring(this);
    sleep.setCompoundDrawablesRelative(null, ring, null, null);
  }

  void goChapter(boolean forward) {
    s.sample();
    int at = b.chapterStart(b.pos);
    Integer to = forward ? b.chapters.higherKey(at) : b.chapters.lowerKey(at);
    if (to != null && to < b.duration) jump(to);
    else if (!forward) jump(0);
  }

  void renderPlayer() {
    ScrollView scroll = new ScrollView(this);
    root.addView(scroll, -1, -1);
    scroll.setFillViewport(true);
    Configuration config = getResources().getConfiguration();
    boolean landscape = config.screenWidthDp >= 530 && config.screenWidthDp > config.screenHeightDp;
    boolean shortScreen = config.screenHeightDp < 650;
    LinearLayout page = new LinearLayout(this);
    page.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    scroll.addView(page);
    int pad = dp(Math.max(16, (config.screenWidthDp - (landscape ? 940 : 560)) / 2));
    page.setPadding(pad, 0, pad, dp(lowHeight() ? 0 : shortScreen ? 4 : 14));
    LinearLayout identity = page;
    body = page;
    if (landscape) {
      identity = column();
      identity.setPadding(0, 0, dp(16), 0);
      page.addView(identity, new LinearLayout.LayoutParams(0, -1, 4));
      body = column();
      body.setGravity(Gravity.CENTER_VERTICAL);
      page.addView(body, new LinearLayout.LayoutParams(0, -1, 6));
    }
    View cover = covers.view(this, b, l, false);
    if (s.enabled("edge") && !landscape) {
      page.setClipToPadding(false);
      if (cover instanceof ImageView)
        ((ImageView) cover).setScaleType(ImageView.ScaleType.CENTER_CROP);
    }
    if (s.enabled("focusCover")) {
      touch(
          cover,
          "Enter distraction-free mode. Hold for book details",
          () -> {
            focused = true;
            render();
          });
      cover.setOnLongClickListener(
          v -> {
            bookOptions(b);
            return true;
          });
    } else touch(cover, "Book details for " + b.name(), () -> bookOptions(b));
    if (s.enabled("coverGestures")) extra.cover(cover);
    int minimum = dp(shortScreen ? 88 : 142);
    cover.setMinimumHeight(minimum);
    LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(-1, minimum, 1);
    if (s.enabled("edge") && !landscape) coverParams.setMargins(-pad, 0, -pad, 0);
    identity.addView(cover, coverParams);
    gap(identity, shortScreen ? 3 : 10);
    TextView title = label(identity, b.name(), shortScreen ? 21 : 25, l.fg);
    title.setTypeface(l.font, Typeface.BOLD);
    limit(title, 2);
    TextView byline =
        label(identity, Index.fill(b.author, "Unknown author"), shortScreen ? 13 : 15, l.muted);
    byline.setPadding(0, 0, 0, 0);
    limit(byline, shortScreen ? 1 : 2);
    bookTime = label(identity, "", 13, l.muted);
    touch(
        bookTime,
        null,
        () -> {
          finishTime = !finishTime;
          update();
        });
    bookTime.setPadding(0, shortScreen ? 0 : dp(3), 0, 0);
    if (!b.series.isEmpty() && s.enabled("seriesProgress")) {
      seriesTime = label(identity, lib.series(b), 12, l.secondary);
      limit(seriesTime, 1);
    }
    gap(body, shortScreen ? 0 : 12);
    LinearLayout navigation = row(body);
    chapter = label(navigation, "", 15, l.fg);
    chapter.setTypeface(l.font, Typeface.BOLD);
    limit(chapter, 2);
    chapter.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    chapter.setCompoundDrawablesRelative(null, null, glyph(R.drawable.ic_down, 20, l.muted), null);
    touch(chapter, null, () -> contents(0));
    if (b.chapters.size() > 1) {
      TextView scope =
          label(
              navigation, s.prefs.getBoolean("bookSeek", false) ? "Book" : "Chapter", 12, l.accent);
      scope.setLayoutParams(new LinearLayout.LayoutParams(-2, dp(48)));
      scope.setPadding(dp(10), 0, dp(10), 0);
      scope.setCompoundDrawablePadding(dp(4));
      scope.setCompoundDrawablesRelative(glyph(R.drawable.ic_swap, 16, l.accent), null, null, null);
      touch(
          scope,
          "Seek within " + scope.getText() + ". Switch between chapter and book",
          () -> {
            s.prefs.edit().putBoolean("bookSeek", chapterMode).apply();
            render();
          });
    }
    timeline(body, false);
    gap(body, shortScreen ? 2 : 12);
    LinearLayout controls = row(body);
    controls.setGravity(Gravity.CENTER);
    if (b.chapters.size() > 1)
      previousChapter =
          iconButton(controls, R.drawable.ic_prev, "Previous chapter", () -> goChapter(false));
    skipButton(controls, false);
    int spacing =
        dp(b.chapters.size() > 1 ? lowHeight() || config.screenWidthDp < 360 ? 0 : 6 : 18);
    controls.addView(new View(this), spacing, 1);
    playButton(controls, false);
    controls.addView(new View(this), spacing, 1);
    skipButton(controls, true);
    if (b.chapters.size() > 1)
      nextChapter = iconButton(controls, R.drawable.ic_next, "Next chapter", () -> goChapter(true));
    gap(body, lowHeight() ? 0 : shortScreen ? 5 : 19);
    divider(body);
    gap(body, shortScreen ? 2 : 7);
    LinearLayout tools = row(body);
    for (String shortcut : extra.shortcuts()) extra.shortcut(shortcut, tools);
  }

  void audioTool(LinearLayout tools) {
    LinearLayout audio = column();
    tools.addView(audio, new LinearLayout.LayoutParams(0, -2, 1));
    TextView rate = label(audio, rateLabel(s.speed), 16, l.fg);
    rate.setTypeface(l.font, Typeface.BOLD);
    rate.setPadding(0, 0, 0, 0);
    rate.setMinHeight(dp(24));
    label(audio, s.boost == 0 ? "Audio" : "+" + s.boost + " dB", 12, l.fg);
    touch(
        audio,
        "Audio settings, " + s.speed + " times speed, " + s.boost + " dB boost",
        this::playbackSpeed);
  }

  void divider(LinearLayout parent) {
    View v = new View(this);
    v.setBackgroundColor(l.line);
    parent.addView(v, -1, dp(1));
  }

  TextView tool(LinearLayout parent, int id, String title, Runnable run) {
    TextView t = label(parent, title, 12, l.fg);
    t.setCompoundDrawablesRelative(null, glyph(id, 23, l.fg), null, null);
    t.setCompoundDrawablePadding(dp(5));
    t.setMaxLines(1);
    t.setAutoSizeTextTypeUniformWithConfiguration(
        9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    touch(t, null, run);
    return t;
  }

  void showPosition(int position) {
    if (miniChapter != null) {
      miniChapter.setText(time(position) + "  ·  " + chapterName(position));
      return;
    }
    if (dragging && chapter != null && s.enabled("chapterNumbers"))
      chapter.setText(
          "Ch. " + b.chapters.headMap(position, true).size() + "   " + chapterName(position));
    int elapsed = position - seekStart;
    int left = seekEnd - position;
    clock.setText(time(elapsed) + " / " + time(seekEnd - seekStart));
    status.setText(
        time((long) (left / (double) s.speed))
            + (chapterMode ? " left in chapter" : " left in book"));
  }

  void timeline(LinearLayout parent, boolean mini) {
    chapterMode = !mini && b.chapters.size() > 1 && !s.prefs.getBoolean("bookSeek", false);

    bar =
        new SeekBar(this) {
          final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);

          protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (b == null || mini) return;
            marker.setColor(l.secondary);
            marker.setStrokeWidth(dp(1));
            float width = getWidth() - getPaddingLeft() - getPaddingRight(), y = getHeight() / 2f;
            if (seekEnd > seekStart) {
              marker.setStyle(Paint.Style.FILL);
              marker.setColor(l.accent);
              for (int at : b.marks.subMap(seekStart, true, seekEnd, true).keySet()) {
                float x = getPaddingLeft() + width * (at - seekStart) / (seekEnd - seekStart);
                canvas.drawCircle(x, y - dp(9), dp(3), marker);
              }
            }
            if (chapterMode) return;
            marker.setColor(l.secondary);
            float last = -100;
            for (int at : b.chapters.keySet()) {
              float x = getPaddingLeft() + width * at / b.duration;
              if (at > 0
                  && x - last >= dp(3)
                  && Math.abs(at - getProgress()) * width / b.duration > dp(9)) {
                if (s.enabled("markerShape")) {
                  Path diamond = new Path();
                  diamond.moveTo(x, y - dp(5));
                  diamond.lineTo(x + dp(3), y);
                  diamond.lineTo(x, y + dp(5));
                  diamond.lineTo(x - dp(3), y);
                  diamond.close();
                  canvas.drawPath(diamond, marker);
                } else canvas.drawLine(x, y - dp(5), x, y + dp(5), marker);
                last = x;
              }
            }
          }
        };
    bar.setEnabled(!s.locked);
    if (!mini && s.enabled("fine")) extra.fine(bar);
    bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    bar.setContentDescription(chapterMode ? "Chapter position" : "Book position");
    bar.setMax(b.duration);
    bar.setProgressTintList(ColorStateList.valueOf(l.accent));
    bar.setThumbTintList(ColorStateList.valueOf(l.accent));
    bar.setProgressBackgroundTintList(ColorStateList.valueOf(l.line));
    parent.addView(bar, -1, dp(mini ? 24 : lowHeight() ? 28 : 38));
    if (mini) {
      bar.setThumb(null);
      bar.setThumbOffset(0);
      bar.setPadding(dp(12), 0, dp(12), 0);
    } else {
      LinearLayout times = row(parent);
      clock = label(times, "", 12, l.muted);
      clock.setGravity(Gravity.START);
      status = label(times, "", 12, l.muted);
      status.setGravity(Gravity.END);
      for (TextView t : new TextView[] {clock, status}) {
        t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(
            9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
      }
    }
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar v) {
            dragging = true;
          }

          public void onProgressChanged(SeekBar v, int t, boolean user) {
            if (user) {
              t += seekStart;
              showPosition(t);
              if (!mini && !s.enabled("chapterNumbers")) chapter.setText(chapterName(t));
              if (!dragging) jump(t);
            }
          }

          public void onStopTrackingTouch(SeekBar v) {
            dragging = false;
            int target = seekStart + v.getProgress();
            v.post(
                () -> {
                  if (bar == v) jump(target);
                });
          }
        });
  }

  String query; // null when search is closed
  EditText search;
  LinearLayout searchMini;
  TextView matchCount;

  // Some landscape keyboards leave room for just one line below the search box.
  void updateSearchSpace() {
    if (matchCount == null || root.getHeight() == 0) return;
    int space = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
    searchMini.setVisibility(space < dp(230) ? View.GONE : View.VISIBLE);
    matchCount.setVisibility(space < dp(144) ? View.VISIBLE : View.GONE);
  }

  void showMatchCount(int size) {
    matchCount.setText((size == 1 ? "1 match" : size + " matches") + "  ·  Press Search to view");
  }

  int savedRow, savedOffset;

  void hideKeyboard() {
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
  }

  void startSearch() {
    rememberRow();
    savedRow = firstRow;
    savedOffset = rowOffset;
    query = "";
    render();
    EditText input = search;
    input.requestFocus();
    input.post(() -> getSystemService(InputMethodManager.class).showSoftInput(input, 0));
  }

  void closeSearch() {
    query = null;
    shelf = null;
    firstRow = savedRow;
    rowOffset = savedOffset;
    render();
  }

  void searchBar(LinearLayout top) {
    EditText input = search = new EditText(this);
    input.setSingleLine();
    input.setHint(filter == null ? "Search library" : "Search · " + filter.label);
    input.setTextColor(l.fg);
    input.setHintTextColor(l.muted);
    input.setTypeface(l.font);
    input.setTextSize(16);
    input.setBackground(shape(l.panel, l.radius));
    input.setPadding(dp(12), 0, dp(8), 0);
    input.setImeOptions(
        EditorInfo.IME_ACTION_SEARCH
            | EditorInfo.IME_FLAG_NO_EXTRACT_UI
            | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    input.setText(query);
    input.setSelection(query.length());
    top.addView(input, new LinearLayout.LayoutParams(0, dp(44), 1));
    input.setOnEditorActionListener(
        (v, id, event) -> {
          hideKeyboard();
          return true;
        });
    iconButton(top, R.drawable.ic_close, "Close search", this::closeSearch);
    sortButton(top);
  }

  LibraryOrder order() {
    return LibraryOrder.valueOf(s.prefs.getString("libraryOrder", LibraryOrder.TITLE.name()));
  }

  Book.Status filter;

  String filterName() {
    return filter == null ? "All books" : filter.label;
  }

  void resetShelf() {
    shelf = null;
    firstRow = rowOffset = savedRow = savedOffset = 0;
    render();
  }

  void filterMenu() {
    hideKeyboard();
    ThemedDialog menu = new ThemedDialog(this, "Filter books");
    menu.option("All books", filter == null, null, () -> setFilter(null));
    for (Book.Status status : Book.Status.values()) {
      menu.option(status.label, status == filter, null, () -> setFilter(status));
    }
    menu.action("Cancel", null);
    menu.show();
  }

  void setFilter(Book.Status status) {
    filter = status;
    s.prefs.edit().putString("libraryFilter", status == null ? null : status.name()).apply();
    resetShelf();
  }

  void sortButton(LinearLayout top) {
    iconButton(
        top,
        R.drawable.ic_sort,
        "Sort and filter. " + filterName() + ", " + order().label,
        this::sortMenu);
  }

  void sortMenu() {
    hideKeyboard();
    ThemedDialog menu = new ThemedDialog(this, "Sort & filter");
    menu.option("Filter  ·  " + filterName(), false, null, this::filterMenu);
    menu.option(
        grid ? "Switch to list" : "Switch to grid",
        false,
        null,
        () -> {
          s.prefs.edit().putBoolean("grid", !grid).apply();
          resetShelf();
        });
    menu.option(
        "Group by  ·  " + (group.isEmpty() ? "None" : grouping),
        false,
        null,
        () -> {
          String[] labels = {"None", "Series", "Author", "Narrator"};
          choose(
              "Group by",
              labels,
              i -> {
                if (i == 0) {
                  group = "";
                  resetShelf();
                } else groups(labels[i]);
              });
        });
    menu.option("Collections", false, null, () -> groups("Collection"));
    menu.option("Smart collections", false, null, lib::smart);
    menu.option("Random unstarted book", false, null, lib::random);
    menu.message("Sort by");
    for (LibraryOrder choice : LibraryOrder.values()) {
      menu.option(
          choice.label,
          choice == order(),
          null,
          () -> {
            if (choice == order()) return;
            s.prefs.edit().putString("libraryOrder", choice.name()).apply();
            resetShelf();
          });
    }
    menu.action("Cancel", null);
    menu.show();
  }

  void groups(String key) {
    if (key.equals("Smart")) {
      lib.smart();
      return;
    }
    Map<String, Integer> counts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    for (Book x : s.available())
      if ("Collection".equals(key)) {
        for (String value : x.collections) counts.merge(value, 1, Integer::sum);
      } else counts.merge(x.group(key), 1, Integer::sum);
    ThemedDialog d = new ThemedDialog(this, "Browse by " + key.toLowerCase(Locale.ROOT));
    d.option(
        "All books",
        group.isEmpty(),
        null,
        () -> {
          group = "";
          resetShelf();
        });
    if (counts.isEmpty()) d.message("Long-press a book to create a collection.");
    for (String value : counts.keySet())
      d.option(
          value + "  ·  " + counts.get(value),
          key.equals(grouping) && group.equals(value),
          null,
          () -> {
            if (key.equals("Series")) s.prefs.edit().putString("libraryOrder", "SERIES").apply();
            grouping = key;
            group = value;
            resetShelf();
          });
    d.action("Close", null);
    d.show();
  }

  void resumeStrip() {
    List<Book> recent = Metrics.unfinished(s.available());
    if (recent.isEmpty()) return;
    TextView heading = label(root, "Continue Listening", 14, l.accent);
    heading.setPadding(dp(15), dp(6), 0, dp(3));
    heading.setGravity(Gravity.START);
    heading.setTypeface(l.font, Typeface.BOLD);
    HorizontalScrollView strip = new HorizontalScrollView(this);
    strip.setHorizontalScrollBarEnabled(false);
    LinearLayout items = new LinearLayout(this);
    items.setPadding(dp(12), 0, dp(6), dp(8));
    strip.addView(items);
    root.addView(strip, -1, -2);
    for (Book x : recent) {
      LinearLayout tile = new LinearLayout(this);
      tile.setGravity(Gravity.CENTER_VERTICAL);
      LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(194), dp(66));
      params.setMarginEnd(dp(8));
      items.addView(tile, params);
      tile.setPadding(dp(6), dp(4), dp(6), dp(4));
      tile.addView(covers.view(this, x, l, true), dp(40), dp(54));
      LinearLayout info = column();
      tile.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
      TextView name = label(info, x.name(), 14, l.fg);
      limit(name, 1);
      name.setGravity(Gravity.START);
      TextView detail = label(info, remaining(x), 12, l.muted);
      limit(detail, 1);
      detail.setGravity(Gravity.START);
      touch(
          tile,
          "Resume " + x.name(),
          () -> {
            browsing = false;
            tab = 0;
            if (x != s.book) s.select(x);
            if (!s.playing) s.play();
            else render();
          });
      tile.setBackground(
          new RippleDrawable(ColorStateList.valueOf(l.line), shape(l.panel, l.radius), null));
    }
    divider(root);
  }

  float pullStart = -1, pullX;
  TextView pullHint;

  @Override
  public boolean dispatchTouchEvent(MotionEvent e) {
    if (shelf != null && pullHint != null) {
      int action = e.getActionMasked();
      if (action == MotionEvent.ACTION_DOWN) {
        pullStart = -1;
        Rect r = new Rect();
        if (!shelf.canScrollVertically(-1)
            && shelf.getGlobalVisibleRect(r)
            && r.contains((int) e.getRawX(), (int) e.getRawY())) {
          pullStart = e.getRawY();
          pullX = e.getRawX();
        }
      } else if (pullStart >= 0) {
        float delta = e.getRawY() - pullStart;
        boolean cancel =
            action == MotionEvent.ACTION_CANCEL
                || e.getPointerCount() > 1
                || Math.abs(e.getRawX() - pullX) > dp(60)
                || delta < -dp(8);
        if (cancel || action == MotionEvent.ACTION_UP) {
          pullStart = -1;
          pullHint.setVisibility(View.GONE);
          if (!cancel && delta > dp(86) && !shelf.canScrollVertically(-1)) {
            MotionEvent stop = MotionEvent.obtain(e);
            stop.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(stop);
            stop.recycle();
            feedback(shelf);
            new FolderMenu(this).rescan();
            return true;
          }
        } else if (action == MotionEvent.ACTION_MOVE) {
          pullHint.setText(delta > dp(86) ? "Release to rescan" : "Pull to rescan");
          pullHint.setVisibility(delta > dp(28) ? View.VISIBLE : View.GONE);
        }
      }
    }
    return super.dispatchTouchEvent(e);
  }

  int columns;

  void renderShelf() {
    grid = s.enabled("grid");
    if (b == null) group = "";
    if (!group.isEmpty()) {
      LinearLayout r = row(root);
      TextView g = label(r, grouping + "  ·  " + group, 14, l.accent);
      limit(g, 1);
      touch(g, null, () -> groups(grouping));
      iconButton(
          r,
          R.drawable.ic_close,
          "Clear group",
          () -> {
            group = "";
            resetShelf();
          });
    }
    List<Book> results = order().sorted(s.available());
    if (!group.isEmpty()) results.removeIf(x -> !lib.inGroup(x));
    if (!grouping.equals("Series") || group.isEmpty())
      results.sort(Comparator.comparing(x -> !x.favorite));
    List<Book> visible = new ArrayList<>();
    LibraryOrder.filter(results, query, filter, visible);
    if (query == null) {
      FolderMenu folder = new FolderMenu(this);
      if (b != null) {
        LinearLayout heading = row(root);
        heading.setPadding(dp(12), 0, dp(12), 0);
        TextView count =
            label(
                heading,
                filterName() + " · " + visible.size(),
                13,
                filter == null ? l.muted : l.accent);
        count.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        count.setCompoundDrawablesRelative(
            null, null, glyph(R.drawable.ic_down, 16, l.muted), null);
        touch(
            count,
            "Filter library. " + filterName() + ", " + visible.size() + " books",
            this::filterMenu);
        TextView sort = label(heading, order().label, 13, l.muted);
        sort.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        sort.setCompoundDrawablesRelative(glyph(R.drawable.ic_sort, 16, l.muted), null, null, null);
        touch(sort, "Sort by " + order().label, this::sortMenu);
        for (TextView t : new TextView[] {sort, count}) {
          t.setCompoundDrawablePadding(dp(3));
          limit(t, 1);
          t.setAutoSizeTextTypeUniformWithConfiguration(
              10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        // Keep icons beside their text, even on tablets.
        count.setLayoutParams(new LinearLayout.LayoutParams(-2, dp(48)));
        count.setMaxWidth(dp(getResources().getConfiguration().screenWidthDp / 2 - 14));
        View spacer = new View(this);
        heading.addView(spacer, 1, new LinearLayout.LayoutParams(0, 1, 1));
        sort.setLayoutParams(new LinearLayout.LayoutParams(-2, dp(48)));
        sort.setMaxWidth(count.getMaxWidth());
        divider(root);
      }
      if (b == null) {
        ScrollView scroll = new ScrollView(this);
        root.addView(scroll, -1, -1);
        scroll.setFillViewport(true);
        LinearLayout empty = column();
        scroll.addView(empty);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(20), dp(10), dp(20), dp(58));
        empty.addView(motif(), -1, dp(135));
        label(empty, "Your library is empty", 22, l.fg).setTypeface(l.font, Typeface.BOLD);
        label(
            empty,
            folder.hasFolder()
                ? "Rescan your folder or add audio files."
                : "Add a book from your files or choose an audiobook folder.",
            15,
            l.muted);
        LinearLayout tools = row(empty);
        shelfControl(tools, "Add book", R.drawable.ic_plus, this::pick);
        shelfControl(
            tools,
            folder.hasFolder() ? "Rescan" : "Folder",
            folder.hasFolder() ? R.drawable.ic_rescan : R.drawable.ic_folder,
            folder.hasFolder() ? folder::rescan : folder::show);
        gap(empty, 14);
        label(empty, "Private copies  ·  No account", 12, l.muted);
        return;
      }
    }
    if (query == null
        && filter == null
        && group.isEmpty()
        && s.enabled("continue")
        && getResources().getConfiguration().screenHeightDp >= 500) resumeStrip();
    if (query == null && new FolderMenu(this).hasFolder()) {
      pullHint = label(root, "Pull to rescan", 13, l.accent);
      pullHint.setVisibility(View.GONE);
    }
    if (grid) {
      GridView cells = new GridView(this);
      columns = s.prefs.getInt("columns", 2);
      cells.setNumColumns(columns);
      cells.setHorizontalSpacing(dp(10));
      cells.setVerticalSpacing(dp(8));
      cells.setPadding(dp(12), 0, dp(12), 0);
      shelf = cells;
    } else {
      ListView rows = new ListView(this);
      rows.setDivider(new ColorDrawable(l.line));
      rows.setDividerHeight(dp(1));
      rows.setPadding(dp(16), 0, dp(10), 0);
      shelf = rows;
    }
    class ShelfAdapter extends BaseAdapter implements SectionIndexer {
      final ArrayList<String> labels = new ArrayList<>();
      final ArrayList<Integer> starts = new ArrayList<>();

      void index() {
        labels.clear();
        starts.clear();
        if (query != null) return;
        for (int i = 0; i < visible.size(); i++) {
          Book x = visible.get(i);
          String key = (order() == LibraryOrder.AUTHOR ? x.author : x.name()).trim();
          String letter =
              x.favorite
                  ? "\u2605"
                  : key.isEmpty() || !Character.isLetter(key.codePointAt(0))
                      ? "#"
                      : key.substring(0, key.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
          if (labels.isEmpty() || !labels.get(labels.size() - 1).equals(letter)) {
            labels.add(letter);
            starts.add(i);
          }
        }
      }

      public Object[] getSections() {
        return labels.toArray();
      }

      public int getPositionForSection(int section) {
        return starts.isEmpty() ? 0 : starts.get(Math.max(0, Math.min(section, starts.size() - 1)));
      }

      public int getSectionForPosition(int position) {
        int n = Collections.binarySearch(starts, position);
        return n >= 0 ? n : Math.max(0, -n - 2);
      }

      public int getCount() {
        return visible.size();
      }

      public Book getItem(int i) {
        return visible.get(i);
      }

      public long getItemId(int i) {
        return i;
      }

      public View getView(int i, View view, ViewGroup parent) {
        ShelfRow entry = view == null ? new ShelfRow() : (ShelfRow) view;
        entry.bind(getItem(i));
        return entry;
      }
    }
    ;
    ShelfAdapter adapter = new ShelfAdapter();
    boolean fast =
        query == null
            && visible.size() >= 20
            && (order() == LibraryOrder.TITLE
                || order() == LibraryOrder.REVERSE
                || order() == LibraryOrder.AUTHOR);
    if (fast) adapter.index();
    shelf.setAdapter(adapter);
    if (fast) {
      shelf.setPadding(shelf.getPaddingLeft(), 0, dp(22), 0);
      shelf.setFastScrollEnabled(true);
    }
    root.addView(shelf, new LinearLayout.LayoutParams(-1, 0, 1));
    TextView empty =
        label(
            root,
            filter == null
                ? "No matching books"
                : "No matches in “" + filterName() + "”\nShow all books",
            16,
            filter == null ? l.muted : l.accent);
    if (filter != null) touch(empty, null, () -> setFilter(null));
    empty.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1));
    empty.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    shelf.setEmptyView(empty);
    if (search != null) {
      matchCount = label(root, "", 12, l.muted);
      root.removeView(matchCount);
      root.addView(matchCount, 1);
      matchCount.setVisibility(View.GONE);
      showMatchCount(visible.size());
      search.addTextChangedListener(
          new TextWatcher() {
            public void beforeTextChanged(CharSequence t, int start, int count, int after) {}

            public void onTextChanged(CharSequence t, int start, int before, int count) {}

            public void afterTextChanged(Editable t) {
              query = t.toString();
              LibraryOrder.filter(results, query, filter, visible);
              showMatchCount(visible.size());
              adapter.notifyDataSetChanged();
              firstRow = rowOffset = 0;
              shelf.setSelection(0);
            }
          });
    }
    if (!visible.isEmpty())
      shelf.setSelectionFromTop(Math.min(firstRow, visible.size() - 1), rowOffset);
    if (!b.visible()) return;
    LinearLayout mini = column();
    mini.setBackgroundColor(l.panel);
    mini.setPadding(0, 0, 0, dp(5));
    root.addView(mini, -1, -2);
    timeline(mini, true);
    LinearLayout line = row(mini);
    line.setPadding(dp(14), 0, dp(10), 0);
    LinearLayout summary = column();
    line.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));
    TextView name = label(summary, b.name(), 16, l.fg);
    name.setGravity(Gravity.START);
    name.setTypeface(l.font, Typeface.BOLD);
    name.setCompoundDrawablesRelative(null, null, glyph(R.drawable.ic_up, 17, l.muted), null);
    limit(name, 1);
    miniChapter = label(summary, "", 12, l.muted);
    miniChapter.setGravity(Gravity.START);
    limit(miniChapter, 1);
    if (s.enabled("swipe")) extra.swipe(summary, null);
    touch(summary, "Open player for " + b.name(), this::player);
    iconButton(line, R.drawable.ic_bookmark, "Add bookmark", this::bookmark);
    playButton(line, true);

    if (search != null) {
      searchMini = mini;
      updateSearchSpace();
      mini.post(this::updateSearchSpace);
    }
  }

  void shelfControl(LinearLayout row, String text, int icon, Runnable action) {
    TextView t = button(row, text, false, action);
    t.setCompoundDrawablesRelative(glyph(icon, 18, l.fg), null, null, null);
    t.setCompoundDrawablePadding(dp(4));
    t.setPadding(dp(8), 0, dp(7), 0);
    limit(t, 1);
    t.setAutoSizeTextTypeUniformWithConfiguration(
        10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    if (icon == R.drawable.ic_rescan) t.setContentDescription("Rescan folder");
    if (icon == R.drawable.ic_folder) t.setContentDescription("Choose audiobook folder");
  }

  private final class ShelfRow extends LinearLayout {
    Book book;
    final FrameLayout picture;
    final TextView title, author, progress;
    final ProgressBar meter;
    final ImageButton menu;
    TextView check;

    ShelfRow() {
      super(Main.this);
      setGravity(Gravity.CENTER_VERTICAL);
      boolean compact = !grid && s.enabled("compact");
      int inset = dp(compact ? 3 : 9);
      setPadding(0, inset, 0, inset);
      LinearLayout entry = new LinearLayout(Main.this);
      entry.setGravity(Gravity.CENTER_VERTICAL);
      if (grid) {
        setOrientation(VERTICAL);
        entry.setOrientation(VERTICAL);
        addView(entry, -1, -2);
      } else addView(entry, new LinearLayout.LayoutParams(0, -2, 1));
      picture = new FrameLayout(Main.this);
      int width =
          Math.min(
              218,
              (getResources().getConfiguration().screenWidthDp - 36 - (columns - 1) * 10)
                  / Math.max(1, columns));
      entry.setGravity(Gravity.CENTER);
      entry.addView(
          picture,
          grid ? dp(width) : dp(compact ? 35 : 46),
          grid ? dp(width * 4 / 3) : dp(compact ? 46 : 64));
      LinearLayout info = column();
      info.setPadding(dp(11), 0, dp(2), 0);
      if (grid) {
        info.setPadding(0, dp(4), 0, 0);
        entry.addView(info, -1, -2);
      } else entry.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
      title = label(info, "", compact ? 14 : 16, l.fg);
      title.setTypeface(l.font, Typeface.BOLD);
      title.setGravity(Gravity.START);
      limit(title, 2);
      author = label(info, "", 13, l.muted);
      author.setGravity(Gravity.START);
      author.setPadding(dp(3), 0, 0, dp(2));
      limit(author, 1);
      if (compact) {
        limit(title, 1);
        author.setVisibility(GONE);
      }
      progress = label(info, "", 12, l.muted);
      progress.setPadding(dp(3), 0, 0, dp(2));
      progress.setGravity(Gravity.START);
      limit(progress, 1);
      meter = new ProgressBar(Main.this, null, android.R.attr.progressBarStyleHorizontal);
      meter.setProgressTintList(ColorStateList.valueOf(l.accent));
      meter.setProgressBackgroundTintList(ColorStateList.valueOf(l.line));
      if (grid) {
        check = new TextView(Main.this);
        check.setText("✓");
        check.setGravity(Gravity.CENTER);
        check.setTextColor(l.bg);
        check.setTextSize(16);
        check.setBackground(shape(l.accent, 14));
        FrameLayout.LayoutParams badge =
            new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP | Gravity.END);
        badge.setMargins(dp(4), dp(4), dp(4), dp(4));
        picture.addView(check, badge);
        picture.addView(meter, new FrameLayout.LayoutParams(-1, dp(6), Gravity.BOTTOM));
      } else info.addView(meter, -1, dp(5));
      if (grid) {
        title.setLines(1);
        title.setTextSize(columns == 3 ? 12 : 14);
        author.setTextSize(columns == 3 ? 11 : 12);
        info.removeView(progress);
        LinearLayout footer = row(this);
        footer.addView(progress, new LinearLayout.LayoutParams(0, -2, 1));
        progress.setTextSize(11);
        progress.setMaxLines(2);
        menu = iconButton(footer, R.drawable.ic_more, "Book options", () -> bookOptions(book));
      } else menu = iconButton(this, R.drawable.ic_more, "Book options", () -> bookOptions(book));
      entry.setOnLongClickListener(
          v -> {
            extra.bulk(book);
            return true;
          });
      if (s.enabled("swipe")) extra.swipe(entry, () -> book);
      touch(
          entry,
          null,
          () -> {
            browsing = false;
            tab = 0;
            if (book != b) s.select(book);
            else render();
          });
    }

    View bookArt;

    protected void onDetachedFromWindow() {
      if (title.getTag() instanceof android.animation.ObjectAnimator)
        ((android.animation.ObjectAnimator) title.getTag()).cancel();
      super.onDetachedFromWindow();
    }

    void bind(Book x) {
      book = x;
      if (title.getTag() instanceof android.animation.ObjectAnimator)
        ((android.animation.ObjectAnimator) title.getTag()).cancel();
      if (bookArt != null) picture.removeView(bookArt);
      bookArt = covers.view(Main.this, x, l, true);
      if (grid && bookArt instanceof ImageView && !s.enabled("fitCover"))
        ((ImageView) bookArt).setScaleType(ImageView.ScaleType.CENTER_CROP);
      picture.addView(bookArt, 0, new FrameLayout.LayoutParams(-1, -1));
      title.setText((x.favorite ? "\u2605 " : "") + x.display());
      title.animate().cancel();
      title.setAlpha(1);
      title.setCompoundDrawables(null, null, null, null);
      if (x == b && s.playing && s.enabled("animated")) {
        android.graphics.drawable.Drawable indicator = glyph(R.drawable.ic_pause, 14, l.accent);
        title.setCompoundDrawablesRelative(indicator, null, null, null);
        android.animation.ObjectAnimator anim =
            android.animation.ObjectAnimator.ofInt(indicator, "alpha", 255, 85, 255);
        anim.setDuration(1050);
        anim.setRepeatCount(-1);
        anim.start();
        title.setTag(anim);
      }
      title.setTextColor(x == b ? l.accent : l.fg);
      author.setText(Index.fill(x.author, "Unknown author"));
      menu.setContentDescription("Options for " + x.name());
      updateProgress();
    }

    void updateProgress() {
      int pct = percent(book);
      boolean active = book.status() == Book.Status.ACTIVE;
      meter.setProgress(pct);
      meter.setVisibility(active ? View.VISIBLE : grid ? View.INVISIBLE : View.GONE);
      if (grid) {
        check.setVisibility(book.status() == Book.Status.FINISHED ? View.VISIBLE : View.GONE);
        check.setContentDescription("Finished");
        progress.setText(
            active
                ? (columns == 3 ? pct + "%" : pct + "% · " + remaining(book))
                : columns == 3
                    ? (book.status() == Book.Status.FINISHED ? "Done" : "New")
                    : book.status().label);
        progress.setContentDescription(active ? progress.getText() : book.status().label);
        return;
      }
      progress.setText(
          active
              ? pct + "%  ·  " + remaining(book)
              : book.status().label
                  + "  ·  "
                  + (book.marked != null && book.pos > 0 && book.pos < book.duration
                      ? "Saved at " + pct + "%"
                      : shortTime(book.duration)));
    }
  }

  void contents(int index) {
    tab = index;
    ThemedDialog dialog = new ThemedDialog(this, "Contents");
    contentsSheet = dialog;
    LinearLayout tabs = dialog.tabs();
    entries = dialog.section();
    dialog.onTheme(
        theme -> {
          drawTabs(tabs);
          list();
        });
    dialog.setOnDismissListener(
        ignored -> {
          if (contentsSheet == dialog) {
            entries = null;
            contentsSheet = null;
            chapterRows.clear();
          }
        });
    dialog.action("Close", null);
    dialog.show();
  }

  void highlightChapter() {
    int active = b.chapters.floorKey(b.pos);
    boolean changed = active != highlighted;
    for (Map.Entry<Integer, TextView> row : chapterRows.entrySet()) {
      int at = row.getKey();
      if (!changed && at != active) continue;
      TextView v = row.getValue();
      boolean current = at == active, done = at < active || b.pos >= b.duration;
      Integer next = b.chapters.higherKey(at);
      int end = next == null ? b.duration : next;
      long left = (long) ((end - (current ? b.pos : at)) / (double) s.speed);
      String detail =
          done ? "✓ Completed" : current ? "Now  ·  " + shortTime(left) + " left" : shortTime(left);
      String label = b.chapters.get(at) + "\n" + time(at) + "  ·  " + detail;
      if (!changed && label.contentEquals(v.getText())) continue;
      v.setText(label);
      v.setTextColor(current ? l.accent : done ? l.muted : l.fg);
      v.setSelected(current);
      v.setTypeface(l.font, current ? Typeface.BOLD : Typeface.NORMAL);
      v.setBackground(shape(current ? l.panel : Color.TRANSPARENT, l.radius));
      if (current && changed && contentsSheet != null) contentsSheet.center(v);
    }
    highlighted = active;
  }

  void dismissNotice() {
    if (bookmarkNotice != null) {
      if (bookmarkNotice.getParent() != null)
        ((ViewGroup) bookmarkNotice.getParent()).removeView(bookmarkNotice);
      bookmarkNotice = null;
    }
  }

  void bookmark() {
    s.sample();
    Book target = b;
    int at = target.pos;
    boolean existing = target.marks.containsKey(at);
    if (!existing) {
      target.marks.put(at, target.chapters.floorEntry(at).getValue());
      s.save(target);
      if (bar != null) bar.invalidate();
    }
    notice(
        existing ? "Already bookmarked" : "Bookmark saved",
        "Edit note",
        () -> editNote(target, at, false));
  }

  void jump(int at) {
    if (s.locked) {
      message("Seeking locked. Unlock in More.");
      return;
    }
    Book target = b;
    s.jump(at);
    int old = s.undo;
    notice(
        "Jumped to " + time(at),
        "Undo",
        () -> {
          if (s.book == target && old >= 0) s.jump(old);
        });
  }

  void notice(String message, String action, Runnable run) {
    dismissNotice();
    FrameLayout frame = findViewById(android.R.id.content);
    LinearLayout notice = new LinearLayout(this);
    notice.setGravity(Gravity.CENTER_VERTICAL);
    notice.setBackground(shape(l.fg, l.radius));
    notice.setPadding(dp(8), 0, dp(6), 0);
    TextView saved = label(notice, message, 14, l.bg);
    saved.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    saved.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    TextView edit = label(notice, action, 14, l.bg);
    edit.setTypeface(l.font, Typeface.BOLD);
    edit.setLayoutParams(new LinearLayout.LayoutParams(-2, dp(48)));
    edit.setPadding(dp(10), 0, dp(10), 0);
    touch(
        edit,
        null,
        () -> {
          dismissNotice();
          run.run();
        });
    boolean inPlayer = miniChapter == null;
    FrameLayout.LayoutParams params =
        new FrameLayout.LayoutParams(-1, -2, inPlayer ? Gravity.TOP : Gravity.BOTTOM);
    params.setMargins(
        root.getPaddingLeft() + dp(12),
        inPlayer ? root.getPaddingTop() + dp(56) : 0,
        root.getPaddingRight() + dp(12),
        root.getPaddingBottom() + dp(88));
    frame.addView(notice, params);
    bookmarkNotice = notice;
    notice.postDelayed(
        () -> {
          if (bookmarkNotice == notice) dismissNotice();
        },
        6000);
  }

  void editNote(Book target, int at, boolean reopen) {
    String old = target.marks.get(at);
    String fallback = target.chapters.floorEntry(at).getValue();
    ThemedDialog d = new ThemedDialog(this, "Bookmark at " + time(at));
    String[] tag = {target.categories.getOrDefault(at, Book.TAGS[0])};
    TextView cycle = d.toggle("Category  ·  " + extra.tag(tag[0]) + "   ▾");
    LinearLayout choices = d.section();
    choices.setVisibility(View.GONE);
    for (String value : Book.TAGS)
      button(
          choices,
          extra.tag(value),
          false,
          () -> {
            tag[0] = value;
            cycle.setText("Category  ·  " + extra.tag(value) + "   ▾");
            choices.setVisibility(View.GONE);
          });
    cycle.setOnClickListener(
        view -> {
          getSystemService(InputMethodManager.class)
              .hideSoftInputFromWindow(view.getWindowToken(), 0);
          choices.setVisibility(choices.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        });
    d.input(
        fallback.equals(old) ? "" : old,
        "Optional note",
        "Save",
        note -> {
          target.marks.put(at, Index.fill(note, fallback));
          if (tag[0].equals(Book.TAGS[0])) target.categories.remove(at);
          else target.categories.put(at, tag[0]);
          s.save(target);
          if (reopen && target == b) contents(1);
        });
  }

  void sleepMenu() {
    new Controls(this).timer();
  }

  void drawTabs(LinearLayout tabs) {
    tabs.removeAllViews();
    String[] names = {"Chapters", "Bookmarks", "History"};
    for (int j = 0; j < 3; j++) {
      int i = j;
      TextView option =
          button(
              tabs,
              names[i],
              tab == i,
              () -> {
                tab = i;
                drawTabs(tabs);
                list();
                if (tab != 0) contentsSheet.scrollTop();
              });
      option.setSelected(i == tab);
      limit(option, 1);
      option.setAutoSizeTextTypeUniformWithConfiguration(
          10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    }
  }

  LinearLayout entries;

  void list() {
    entries.removeAllViews();
    chapterRows.clear();
    highlighted = -1;
    if (tab == 2) {
      button(entries, "Find my place", false, () -> extra.find(b));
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
              contentsSheet.dismiss();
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
                    contents(0);
                  });
            });
      else if (b.marks.isEmpty())
        label(entries, "Tap Bookmark on the player to save a position.", 14, l.muted);
      if (tab == 1 && !b.marks.isEmpty()) {
        button(
            entries,
            category.isEmpty() ? "All categories  ▾" : extra.tag(category) + "  ▾",
            false,
            () -> {
              String[] tags = new String[Book.TAGS.length + 1];
              tags[0] = "All categories";
              for (int j = 0; j < Book.TAGS.length; j++) tags[j + 1] = extra.tag(Book.TAGS[j]);
              choose(
                  "Bookmark category",
                  tags,
                  i -> {
                    category = i == 0 ? "" : Book.TAGS[i - 1];
                    contents(1);
                  });
            });
      }
      int shown = 0;
      for (Map.Entry<Integer, String> m : (tab == 0 ? b.chapters : b.marks).entrySet()) {
        String tag = b.categories.getOrDefault(m.getKey(), Book.TAGS[0]);
        if (tab == 1 && !category.isEmpty() && !tag.equals(category)) continue;
        item(
            m.getKey(),
            (tab == 1 && !tag.equals(Book.TAGS[0]) ? extra.tag(tag) + " · " : "") + m.getValue());
        shown++;
      }
      if (tab == 1 && shown == 0 && !b.marks.isEmpty())
        label(entries, "No bookmarks in this category", 14, l.muted);
      if (tab == 0) highlightChapter();
    }
  }

  void item(int at, String name) {
    LinearLayout r = row(entries);
    TextView t = label(r, time(at) + "   " + name, 14, l.fg);
    touch(
        t,
        null,
        () -> {
          contentsSheet.dismiss();
          if (tab == 1) extra.visit(b, at);
          else jump(at);
        });
    t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    t.setPadding(dp(10), 0, dp(8), 0);
    if (tab == 0) {
      chapterRows.put(at, t);
      t.setPadding(dp(10), dp(9), dp(8), dp(9));
    }
    if (tab == 1) {
      t.setTextColor(extra.color(b.categories.getOrDefault(at, Book.TAGS[0])));
      iconButton(
          r, R.drawable.ic_edit, "Edit bookmark at " + time(at), () -> editNote(b, at, true));
      iconButton(
          r,
          R.drawable.ic_close,
          "Delete bookmark at " + time(at),
          () -> {
            b.marks.remove(at);
            b.categories.remove(at);
            if (bar != null) bar.invalidate();
            s.save();
            list();
          });
    }
  }

  interface Choice {
    void pick(int i);
  }

  interface Text {
    void accept(String t);
  }

  String rateLabel(float rate) {
    return rate == (int) rate ? (int) rate + "×" : rate + "×";
  }

  void playbackSpeed() {
    new Controls(this).audio();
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

  void bookOptions(Book x) {
    ThemedDialog menu = new ThemedDialog(this, x.name());
    menu.statuses(
        x,
        status -> {
          x.marked = status;
          s.save(x);
          render();
          s.toast("Marked as " + status.label + " · Position saved");
        });
    menu.option(
        "Edit book details",
        false,
        null,
        () -> editBook(x, x.title, x.author, x.series, x.narrator, null));
    if (x.visible()) extra.options(menu, x);
    lib.actions(menu, x);
    menu.separate();
    menu.option("Remove from library", false, null, () -> confirmRemove(x));
    menu.action("Close", null);
    menu.show();
  }

  void editBook(Book x, String title, String author, String series, String narrator, Uri selected) {
    ThemedDialog editor = new ThemedDialog(this, "Edit book details");
    editor.message("Title");
    EditText name = editor.entry(title, x.fallback, true);
    editor.message("Author");
    EditText writer = editor.entry(author, "Unknown author", true);
    editor.message("Series");
    EditText collection = editor.entry(series, "Optional series", true);
    editor.message("Series number");
    EditText number =
        editor.entry(
            extra.numberDraft == null ? x.number : extra.numberDraft, "Optional, e.g. 1.5", true);
    extra.numberDraft = null;
    editor.message("Narrator");
    EditText reader = editor.entry(narrator, "Optional narrator", false);
    editor.option(
        selected != null
            ? "New cover selected · Change"
            : x.art(this).exists() ? "Replace cover from device" : "Choose cover from device",
        false,
        null,
        () -> {
          coverDraft = new Bundle();
          coverDraft.putString("number", number.getText().toString());
          coverDraft.putString("id", x.id);
          coverDraft.putString("title", name.getText().toString());
          coverDraft.putString("author", writer.getText().toString());
          coverDraft.putString("series", collection.getText().toString());
          coverDraft.putString("narrator", reader.getText().toString());
          coverDraft.putParcelable("uri", selected);
          Intent choose =
              new Intent(Intent.ACTION_OPEN_DOCUMENT)
                  .setType("image/*")
                  .addCategory(Intent.CATEGORY_OPENABLE);
          startActivityForResult(choose, PICK_COVER);
        });
    Runnable save =
        () -> {
          x.title = name.getText().toString().trim();
          x.author = writer.getText().toString().trim();
          String n = number.getText().toString().trim();
          if (n.isEmpty() || !Book.number(n).isEmpty()) x.number = Book.number(n);
          else s.toast("Invalid series number. Previous value kept.");
          x.series = collection.getText().toString().trim();
          x.narrator = reader.getText().toString().trim();
          s.save(x);
          s.refresh();
        };
    if (selected == null && !s.enabled("localOnly") && !s.enabled("offline")) {
      TextView lookup =
          editor.option(
              "Save & find missing details online",
              false,
              null,
              () -> {
                save.run();
                if (Index.lookup(x.title, x.author, x.art(this).exists())) search(x);
                else s.toast("All details are filled in");
              });
      boolean hasCover = x.art(this).exists();
      TextWatcher watch =
          new TextWatcher() {
            public void beforeTextChanged(CharSequence t, int start, int count, int after) {}

            public void onTextChanged(CharSequence t, int start, int before, int count) {}

            public void afterTextChanged(Editable value) {
              lookup.setVisibility(
                  Index.lookup(name.getText().toString(), writer.getText().toString(), hasCover)
                      ? View.VISIBLE
                      : View.GONE);
            }
          };
      name.addTextChangedListener(watch);
      writer.addTextChangedListener(watch);
      watch.afterTextChanged(name.getText());
    }
    editor.action("Cancel", null);
    editor.action(
        "Save",
        () -> {
          save.run();
          if (selected != null)
            task(
                "Saving cover…",
                () -> {
                  try (InputStream in = getContentResolver().openInputStream(selected);
                      ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[16384];
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                      if (bytes.size() + n > 16000000) throw new IOException();
                      bytes.write(buffer, 0, n);
                    }
                    if (!Book.cover(x.art(this), bytes.toByteArray(), true))
                      throw new IOException();
                  }
                  return () -> {
                    x.generated = false;
                    s.save(x);
                    covers.invalidate(x);
                    render();
                  };
                },
                "Could not read cover. Choose an image under 16 MB. Text saved.");
        });
    editor.show();
  }

  void resumeEditor() {
    restoreEditor = false;
    Bundle draft = coverDraft;
    coverDraft = null;
    extra.numberDraft = draft.getString("number");
    for (Book x : s.books)
      if (x.id.equals(draft.getString("id"))) {
        editBook(
            x,
            draft.getString("title"),
            draft.getString("author"),
            draft.getString("series", ""),
            draft.getString("narrator", ""),
            draft.getParcelable("uri"));
        break;
      }
  }

  void confirmRemove(Book x) {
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
          if (x == b) s.select(s.first());
          s.prefs.edit().remove("book." + x.id).apply();
          x.delete(this);
          s.refresh();
        });
    dialog.show();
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
    if (guard.result(request, result)) return;
    if (guard.blocked || s == null) {
      guard.later = () -> onActivityResult(request, result, intent);
      return;
    }
    if (AutoBackup.result(this, request, result, intent) || vault.result(request, result, intent))
      return;
    if (request == PICK_COVER && coverDraft != null) {
      if (result == RESULT_OK
          && intent != null
          && intent.getData() != null
          && "content".equals(intent.getData().getScheme()))
        coverDraft.putParcelable("uri", intent.getData());
      if (s == null) restoreEditor = true;
      else resumeEditor();
      return;
    }
    if (result != RESULT_OK || intent == null) return;
    if (request == AudioFolder.REQUEST && intent.getData() != null) {
      Uri tree = intent.getData();
      if (s == null) pendingFolder = tree;
      else new FolderMenu(this).scan(tree, true);
      return;
    }
    if (request != 4 && request != 78) return;
    ArrayList<Uri> files = new ArrayList<>();
    ClipData clip = intent.getClipData();
    if (clip != null) {
      for (int j = 0; j < clip.getItemCount(); j++) files.add(clip.getItemAt(j).getUri());
    } else if (intent.getData() != null) files.add(intent.getData());
    if (files.isEmpty()) return;
    if (request == 78) lib.relink(files);
    else extra.check(files, () -> importAudio(files));
  }

  void importAudio(ArrayList<Uri> files) {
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
            if (s.playing) {
              s.save(x);
              browsing = true;
              s.refresh();
              return;
            }
            browsing = false;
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
    if (s.enabled("offline")) throw new IOException();
    Guard.log(this, "Open Library");
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(10000);
    c.setReadTimeout(12000);
    c.setRequestProperty("User-Agent", "LSTN/1.6 (Android audiobook player)");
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

  void search(Book target) {
    if (s.enabled("offline")
        || s.enabled("localOnly")
        || !Index.lookup(target.title, target.author, target.art(this).exists())) return;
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
                        s.refresh();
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
