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
          for (Book.Status status : Book.Status.values())
            if (status.name().equals(s.prefs.getString("libraryFilter", null))) filter = status;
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
    if (state != null) {
      browsing = state.getBoolean("library");
      query = state.getString("query");
      savedRow = state.getInt("savedRow");
      savedOffset = state.getInt("savedOffset");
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
  ListView shelf;
  int firstRow, rowOffset;
  TextView miniChapter;
  ThemedDialog contentsSheet;
  int highlighted = -1;
  final Map<Integer, TextView> chapterRows = new HashMap<>();

  @Override
  protected void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    rememberRow();
    state.putBoolean("library", browsing);
    state.putString("query", query);
    state.putInt("savedRow", savedRow);
    state.putInt("savedOffset", savedOffset);
    state.putInt("row", firstRow);
    state.putInt("offset", rowOffset);
  }

  @Override
  public void onBackPressed() {
    if (shelf != null && query != null) closeSearch();
    else if (browsing && b != null) player();
    else super.onBackPressed();
  }

  void rememberRow() {
    if (shelf != null && shelf.getChildCount() > 0) {
      firstRow = shelf.getFirstVisiblePosition();
      rowOffset = shelf.getChildAt(0).getTop();
    }
  }

  void player() {
    browsing = false;
    render();
  }

  void library() {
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
    v.setOnClickListener(t -> action.run());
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

  void playButton(LinearLayout parent, boolean mini) {
    int side = mini ? 48 : 68;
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
    int padding = dp(mini ? 11 : 16);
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
            forward ? "Forward 20 seconds" : "Back 20 seconds",
            () -> s.skip(forward ? 20000 : -20000));
    t.setImageDrawable(new SkipIcon(l.fg, forward));
    t.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(64)));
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

  void update() {
    if (s == null || b == null || dragging) return;
    if (bar != null) {
      bar.setProgress(b.pos);
      clock.setText(time(b.pos) + " / " + time(b.duration));
      status.setText(time((long) ((b.duration - b.pos) / s.speed)) + " left");
    }
    if (miniChapter != null) {
      String detail =
          b.chapters.size() == 1
              ? Index.fill(b.author, s.playing ? "Playing" : "Paused")
              : chapterName(b.pos);
      miniChapter.setText(percent(b) + "%  ·  " + detail);
      if (shelf != null)
        for (int i = 0; i < shelf.getChildCount(); i++) {
          ShelfRow item = (ShelfRow) shelf.getChildAt(i);
          if (item.book == b) item.updateProgress();
        }
    }
    if (chapter != null) {
      chapter.setText(chapterName(b.pos));
      byline.setText(Index.fill(b.author, "Unknown author") + "  ·  " + percent(b) + "%");
      sleep.setText(
          s.sleepAt >= 0
              ? "Ch. end"
              : s.deadline == 0 ? "Sleep" : time(s.deadline - SystemClock.elapsedRealtime() + 999));
    }
    if (openDialog == contentsSheet && contentsSheet != null && tab == 0) highlightChapter();
  }

  TextView byline;

  void render() {
    if (isDestroyed() || s == null) return;
    rememberRow();
    Look previous = l;
    l = Look.current(this);
    b = s.book;
    if (previous != l && openDialog != null) openDialog.restyle();
    shelf = null;
    miniChapter = null;
    bar = null;
    chapter = null;
    dragging = false;
    if (b == null) query = null;
    if (search != null && (!browsing || query == null)) hideKeyboard();
    search = null;
    searchMini = null;
    matchCount = null;
    root.removeAllViews();
    root.setBackgroundColor(l.bg);
    getWindow().setStatusBarColor(l.bg);
    getWindow().setNavigationBarColor(l.bg);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(1792 + (Color.valueOf(l.bg).luminance() > .45 ? 8208 : 0));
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
      TextView logo = label(top, "LSTN", 18, l.accent);
      logo.setLetterSpacing(.16f);
      logo.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
      if (showLibrary) {
        logo.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (getResources().getConfiguration().screenHeightDp < 430)
          logo.setText("LSTN   /   Library");
        if (b != null) {
          iconButton(top, R.drawable.ic_search, "Search library", this::startSearch);
          sortButton(top);
        }
      } else {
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
    }
    dialog.option("Themes  ·  " + l.name, false, l, this::themes);
    FolderMenu folder = new FolderMenu(this);
    dialog.option(
        folder.hasFolder() ? "Manage folder" : "Choose audiobook folder",
        false,
        null,
        folder::show);
    dialog.action("Close", null);
    dialog.show();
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
    page.setPadding(pad, 0, pad, dp(shortScreen ? 4 : 14));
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
    touch(cover, "Book details for " + b.name(), () -> bookOptions(b));
    int minimum = dp(shortScreen ? 88 : 142);
    cover.setMinimumHeight(minimum);
    identity.addView(cover, new LinearLayout.LayoutParams(-1, minimum, 1));
    gap(identity, shortScreen ? 3 : 10);
    TextView title = label(identity, b.name(), shortScreen ? 21 : 25, l.fg);
    title.setTypeface(l.font, Typeface.BOLD);
    limit(title, 2);
    byline = label(identity, "", shortScreen ? 13 : 15, l.muted);
    limit(byline, shortScreen ? 1 : 2);
    gap(body, shortScreen ? 0 : 12);
    chapter = label(body, "", 15, l.fg);
    chapter.setTypeface(l.font, Typeface.BOLD);
    limit(chapter, 2);
    chapter.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    chapter.setCompoundDrawablesRelative(null, null, glyph(R.drawable.ic_down, 20, l.muted), null);
    touch(chapter, null, () -> contents(0));
    timeline(body, false);
    gap(body, shortScreen ? 2 : 12);
    LinearLayout controls = row(body);
    controls.setGravity(Gravity.CENTER);
    skipButton(controls, false);
    controls.addView(new View(this), dp(18), 1);
    playButton(controls, false);
    controls.addView(new View(this), dp(18), 1);
    skipButton(controls, true);
    gap(body, shortScreen ? 5 : 19);
    divider(body);
    gap(body, shortScreen ? 2 : 7);
    LinearLayout tools = row(body);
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
    sleep = tool(tools, R.drawable.ic_moon, "Sleep", this::sleepMenu);
    tool(tools, R.drawable.ic_bookmark, "Bookmark", this::bookmark);
    tool(tools, R.drawable.ic_contents, "Contents", () -> contents(0));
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

  void timeline(LinearLayout parent, boolean mini) {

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
    parent.addView(bar, -1, dp(mini ? 32 : 38));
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
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar v) {
            dragging = true;
          }

          public void onProgressChanged(SeekBar v, int t, boolean user) {
            if (user) {
              clock.setText(time(t));
              TextView subtitle = mini ? miniChapter : chapter;
              subtitle.setText(b.chapters.floorEntry(t).getValue());
              if (!dragging) s.jump(t);
            }
          }

          public void onStopTrackingTouch(SeekBar v) {
            dragging = false;
            int target = v.getProgress();
            v.post(
                () -> {
                  if (bar == v) s.jump(target);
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
    input.setHint(filter == null ? "Title or author" : "Search · " + filter.label);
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
        () -> {
          hideKeyboard();
          ThemedDialog menu = new ThemedDialog(this, "Sort & filter");
          menu.option("Filter  ·  " + filterName(), false, null, this::filterMenu);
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
        });
  }

  void renderShelf() {
    List<Book> results = order().sorted(s.books);
    List<Book> visible = new ArrayList<>();
    LibraryOrder.filter(results, query, filter, visible);
    if (query == null) {
      LinearLayout heading = row(root);
      heading.setPadding(dp(16), 0, dp(16), 0);
      TextView title = label(heading, "Library", 27, l.fg);
      title.setGravity(Gravity.START);
      title.setTypeface(l.font, Typeface.BOLD);
      TextView count =
          label(
              heading,
              filterName() + " · " + visible.size(),
              13,
              filter == null ? l.muted : l.accent);
      if (b != null) {
        count.setCompoundDrawablesRelative(
            null, null, glyph(R.drawable.ic_down, 16, l.muted), null);
        count.setCompoundDrawablePadding(dp(4));
        touch(
            count,
            "Filter library. " + filterName() + ", " + visible.size() + " books",
            this::filterMenu);
      } else count.setVisibility(View.GONE);
      count.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
      count.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
      if (getResources().getConfiguration().screenHeightDp < 430) heading.setVisibility(View.GONE);
      FolderMenu folder = new FolderMenu(this);
      LinearLayout tools = row(root);
      tools.setPadding(dp(14), dp(6), dp(10), dp(8));
      shelfControl(tools, "Add book", R.drawable.ic_plus, this::pick);
      shelfControl(
          tools,
          folder.hasFolder() ? "Rescan" : "Folder",
          folder.hasFolder() ? R.drawable.ic_rescan : R.drawable.ic_folder,
          folder.hasFolder() ? folder::rescan : folder::show);
      if (folder.hasFolder())
        iconButton(tools, R.drawable.ic_folder, "Manage folder", folder::show);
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
        gap(empty, 14);
        label(empty, "Private copies  ·  No account", 12, l.muted);
        return;
      }
    }
    shelf = new ListView(this);
    shelf.setDivider(new ColorDrawable(l.line));
    shelf.setDividerHeight(dp(1));
    shelf.setPadding(dp(16), 0, dp(10), 0);
    BaseAdapter adapter =
        new BaseAdapter() {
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
        };
    shelf.setAdapter(adapter);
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
    LinearLayout mini = column();
    mini.setBackgroundColor(l.panel);
    mini.setPadding(dp(15), dp(9), dp(15), dp(6));
    root.addView(mini, -1, -2);
    LinearLayout line = row(mini);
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
    touch(summary, "Open player for " + b.name(), this::player);
    iconButton(line, R.drawable.ic_bookmark, "Add bookmark", this::bookmark);
    playButton(line, true);
    if (getResources().getConfiguration().screenHeightDp >= 540) timeline(mini, true);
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

    ShelfRow() {
      super(Main.this);
      setGravity(Gravity.CENTER_VERTICAL);
      setPadding(0, dp(12), 0, dp(12));
      LinearLayout entry = new LinearLayout(Main.this);
      entry.setGravity(Gravity.CENTER_VERTICAL);
      addView(entry, new LinearLayout.LayoutParams(0, -2, 1));
      picture = new FrameLayout(Main.this);
      entry.addView(picture, dp(52), dp(70));
      LinearLayout info = column();
      info.setPadding(dp(11), 0, dp(2), 0);
      entry.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
      title = label(info, "", 16, l.fg);
      title.setTypeface(l.font, Typeface.BOLD);
      title.setGravity(Gravity.START);
      limit(title, 2);
      author = label(info, "", 13, l.muted);
      author.setGravity(Gravity.START);
      author.setPadding(dp(3), 0, 0, dp(2));
      limit(author, 1);
      LinearLayout track = row(info);
      track.setPadding(dp(3), 0, 0, 0);
      meter = new ProgressBar(Main.this, null, android.R.attr.progressBarStyleHorizontal);
      meter.setProgressTintList(ColorStateList.valueOf(l.accent));
      meter.setProgressBackgroundTintList(ColorStateList.valueOf(l.line));
      track.addView(meter, new LinearLayout.LayoutParams(0, dp(8), 1));
      progress = label(track, "", 12, l.muted);
      progress.setPadding(dp(8), 0, 0, 0);
      progress.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
      menu = iconButton(this, R.drawable.ic_more, "Book options", () -> bookOptions(book));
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

    void bind(Book x) {
      book = x;
      picture.removeAllViews();
      picture.addView(covers.view(Main.this, x, l, true), -1, -1);
      title.setText(x.name());
      title.setTextColor(x == b ? l.accent : l.fg);
      author.setText(Index.fill(x.author, "Unknown author") + "  ·  " + time(x.duration));
      menu.setContentDescription("Options for " + x.name());
      updateProgress();
    }

    void updateProgress() {
      meter.setProgress(percent(book));
      progress.setText(
          book.marked != null || book.status() == Book.Status.FINISHED
              ? book.status().label
              : percent(book) + "%");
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
    if (active == highlighted) return;
    TextView old = chapterRows.get(highlighted);
    if (old != null) {
      old.setTextColor(l.fg);
      old.setSelected(false);
    }
    TextView now = chapterRows.get(active);
    if (now != null) {
      now.setTextColor(l.accent);
      now.setSelected(true);
    }
    highlighted = active;
  }

  void bookmark() {
    s.sample();
    int at = b.pos;
    Book target = b;
    input(
        "Bookmark at " + time(at),
        target.marks.getOrDefault(at, ""),
        "Optional note",
        note -> {
          target.marks.put(at, Index.fill(note, target.chapters.floorEntry(at).getValue()));
          s.save(target);
          s.toast("Bookmark saved at " + time(at));
        });
  }

  void boostMenu() {
    choose(
        "Boost · Lower volume first",
        new String[] {"Off", "+3 dB", "+6 dB", "+9 dB", "+12 dB"},
        s.boost / 3,
        null,
        i -> {
          s.boost = i * 3;
          s.applyBoost();
          render();
        });
  }

  void sleepMenu() {
    choose(
        "Sleep timer",
        new String[] {
          "Off", "End of chapter", "5 min", "10 min", "15 min", "30 min", "45 min", "60 min"
        },
        s.sleepAt >= 0 ? 1 : s.deadline == 0 ? 0 : -1,
        null,
        i -> {
          s.sleepAt = -1;
          s.deadline = 0;
          if (i == 1) s.chapterSleep();
          if (i >= 2)
            s.deadline =
                SystemClock.elapsedRealtime() + 60000L * new int[] {0, 0, 5, 10, 15, 30, 45, 60}[i];
          update();
        });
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
                contentsSheet.scrollTop();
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
      for (Map.Entry<Integer, String> m : (tab == 0 ? b.chapters : b.marks).entrySet())
        item(m.getKey(), m.getValue());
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
          s.jump(at);
        });
    t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    t.setPadding(dp(10), 0, dp(8), 0);
    if (tab == 0) chapterRows.put(at, t);
    if (tab == 1) {
      iconButton(
          r,
          R.drawable.ic_close,
          "Delete bookmark at " + time(at),
          () -> {
            b.marks.remove(at);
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
    ThemedDialog dialog = new ThemedDialog(this, "Audio settings");
    dialog.message("Playback speed");
    for (float rate : new float[] {.5f, .75f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f}) {
      String label = rateLabel(rate);
      dialog.speed(label, s.speed == rate, () -> s.rate(rate));
    }
    dialog.option(
        "Volume boost   ·   " + (s.boost == 0 ? "Off" : "+" + s.boost + " dB") + "   ›",
        false,
        null,
        this::boostMenu);
    dialog.action("Close", null);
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

  void markStatus(Book x) {
    ThemedDialog dialog = new ThemedDialog(this, "Listening status");
    dialog.message(
        "Your listening position stays saved. Starting playback updates the status again.");
    for (Book.Status status : Book.Status.values()) {
      dialog.option(
          status.label,
          x.status() == status,
          null,
          () -> {
            x.marked = status;
            s.save(x);
            render();
            s.toast("Marked as " + status.label);
          });
    }
    dialog.action("Cancel", null);
    dialog.show();
  }

  void bookOptions(Book x) {
    ThemedDialog menu = new ThemedDialog(this, x.name());
    menu.option("Status  ·  " + x.status().label, false, null, () -> markStatus(x));
    menu.option("Edit title", false, null, () -> editBook(x, true));
    menu.option("Edit author", false, null, () -> editBook(x, false));
    if (Index.lookup(x.title, x.author, x.art(this).exists()))
      menu.option("Find missing details online", false, null, () -> search(x));
    menu.option("Remove from library", false, null, () -> confirmRemove(x));
    menu.action("Cancel", null);
    menu.show();
  }

  void editBook(Book x, boolean title) {
    input(
        title ? "Book title" : "Author",
        title ? x.name() : x.author,
        title ? "Title" : "Author",
        value -> {
          if (title) x.title = value;
          else x.author = value;
          s.save(x);
          render();
        });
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
          if (x == b) s.select(s.books.isEmpty() ? null : s.books.get(0));
          s.prefs.edit().remove("book." + x.id).apply();
          x.delete(this);
          render();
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
            if (s.playing) {
              s.save(x);
              library();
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
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(10000);
    c.setReadTimeout(12000);
    c.setRequestProperty("User-Agent", "LSTN/1.2 (Android audiobook player)");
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
