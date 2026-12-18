package local.lstn;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.ArrayList;
import java.util.function.Consumer;

/** One themed surface for LSTN menus, forms, confirmations and busy states. */
final class ThemedDialog extends Dialog {
  private final Main host;
  private final LinearLayout content, actions, card;
  private final ScrollView scroll;
  private final ArrayList<Consumer<Look>> styles = new ArrayList<>();
  private EditText field;
  private TextView submit;

  ThemedDialog(Main host, String title) {
    super(host, android.R.style.Theme_Material_Dialog_NoActionBar);
    this.host = host;
    requestWindowFeature(Window.FEATURE_NO_TITLE);
    setTitle(title);
    setCanceledOnTouchOutside(true);
    Window window = getWindow();
    window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    if(host.guard.active())window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    window.setDimAmount(.60f);
    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    card = host.column();
    int inset = host.dp(16);
    card.setPadding(inset, inset, inset, inset);
    TextView heading = host.label(card, title, 20, host.l.fg);
    heading.setGravity(Gravity.START);
    heading.setMaxLines(2);
    heading.setEllipsize(TextUtils.TruncateAt.END);
    if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
    host.gap(card, 10);
    View divider = new View(host);
    card.addView(divider, -1, host.dp(1));
    host.gap(card, 6);
    scroll = new ScrollView(host);
    scroll.setVerticalScrollBarEnabled(false);
    content = host.column();
    scroll.addView(content);
    // Only the middle section shrinks when the keyboard or a long list needs space.
    card.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
    actions = host.row(card);
    actions.setPadding(0, host.dp(8), 0, 0);
    actions.setVisibility(View.GONE);
    styles.add(
        l -> {
          GradientDrawable frame = host.shape(l.bg, l.radius);
          frame.setStroke(host.dp(1), l.line);
          card.setBackground(frame);
          heading.setTypeface(l.font, Typeface.BOLD);
          heading.setTextColor(l.accent);
          divider.setBackgroundColor(l.line);
          if (Build.VERSION.SDK_INT >= 29) scroll.setEdgeEffectColor(l.accent);
        });
    LinearLayout frame = host.column();
    frame.setPadding(0, host.dp(22), 0, host.dp(6));
    frame.addView(card, -1, -2);
    setContentView(frame);
    int width = host.dp(Math.min(500, host.getResources().getConfiguration().screenWidthDp - 16));
    window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
  }

  void restyle() {
    for (Consumer<Look> style : styles) style.accept(host.l);
  }

  @Override
  public void show() {
    if (host.openDialog != null && host.openDialog != this) host.openDialog.dismiss();
    restyle();
    host.openDialog = this;
    super.show();if(host.guard.blocked)hide();
    if (field != null) field.requestFocus();
  }

  @Override
  public void dismiss() {
    if (host.openDialog == this) host.openDialog = null;
    super.dismiss();
  }

  void message(String text) {
    TextView info = host.label(content, text, 15, host.l.fg);
    info.setGravity(Gravity.START);
    info.setLineSpacing(host.dp(2), 1);
    info.setPadding(host.dp(3), host.dp(8), host.dp(3), host.dp(12));
    styles.add(
        l -> {
          info.setTextColor(l.fg);
          info.setTypeface(l.font);
        });
  }

  void busy() {
    setCancelable(false);
    ProgressBar bar = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
    bar.setIndeterminate(true);
    content.addView(bar, -1, host.dp(24));
    styles.add(l -> bar.setIndeterminateTintList(ColorStateList.valueOf(l.accent)));
    show();
  }

  private TextView control(LinearLayout parent, String name, boolean primary, Runnable run) {
    TextView t =
        host.button(
            parent,
            name,
            primary,
            () -> {
              dismiss();
              if (run != null) run.run();
            });
    t.setFocusable(true);
    t.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          @Override
          public void onInitializeAccessibilityNodeInfo(
              View v, android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(v, info);
            info.setClassName(Button.class.getName());
          }
        });
    styles.add(
        l -> {
          t.setTypeface(l.font, Typeface.BOLD);
          t.setTextColor(primary ? l.bg : l.fg);
          t.setBackground(
              new RippleDrawable(
                  ColorStateList.valueOf(l.line),
                  host.shape(primary ? l.accent : l.panel, l.radius),
                  null));
        });
    return t;
  }

  TextView action(String name, Runnable run) {
    actions.setVisibility(View.VISIBLE);
    TextView t = control(actions, name, run != null, run);
    if (run != null) submit = t;
    return t;
  }

  TextView toggle(String name) {
    TextView t = host.button(content, name, false, () -> {});
    t.setFocusable(true);
    styles.add(
        l -> {
          t.setTypeface(l.font, Typeface.BOLD);
          t.setTextColor(l.accent);
          t.setBackground(host.shape(l.panel, l.radius));
        });
    return t;
  }

  // Let long scan results recycle their rows while keeping the footer visible.
  void list(ListView list) {
    ScrollView scroll = (ScrollView) content.getParent();
    LinearLayout card = (LinearLayout) scroll.getParent();
    int index = card.indexOfChild(scroll);
    scroll.removeView(content);
    card.removeView(scroll);
    list.addHeaderView(content, null, false);
    card.addView(list, index, scroll.getLayoutParams());
    styles.add(
        l -> {
          if (Build.VERSION.SDK_INT >= 29) list.setEdgeEffectColor(l.accent);
        });
  }

  void onTheme(Consumer<Look> style) {
    styles.add(style);
  }

  private LinearLayout speedRow;

  void speed(String name, boolean selected, Runnable run) {
    if (speedRow == null
        || speedRow.getChildCount() == 2
        || host.getResources().getConfiguration().fontScale > 1.35f) speedRow = host.row(content);
    TextView speed = control(speedRow, name, selected, run);
    speed.setTextSize(17);
    speed.setSelected(selected);
  }

  TextView option(String name, boolean selected, Look preview, Runnable run) {
    TextView t = control(content, name, false, run);
    t.setTextSize(16);
    t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    t.setPadding(host.dp(12), host.dp(8), host.dp(12), host.dp(8));
    t.setSelected(selected);
    t.setCompoundDrawablePadding(host.dp(12));
    styles.add(
        l -> {
          t.setTypeface(l.font, selected ? Typeface.BOLD : Typeface.NORMAL);
          t.setTextColor(selected ? l.accent : l.fg);
          GradientDrawable bg = host.shape(selected ? l.panel : l.bg, l.radius);
          if (selected) bg.setStroke(host.dp(1), l.accent);
          t.setBackground(new RippleDrawable(ColorStateList.valueOf(l.line), bg, null));
          Drawable swatch = null;
          if (preview != null) {
            GradientDrawable chip = host.shape(preview.bg, Math.min(preview.radius, 10));
            chip.setStroke(host.dp(5), preview.accent);
            chip.setBounds(0, 0, host.dp(20), host.dp(20));
            swatch = chip;
          }
          Drawable check = null;
          if (selected) {
            check = host.getDrawable(R.drawable.selected).mutate();
            check.setTint(l.accent);
            check.setBounds(0, 0, host.dp(22), host.dp(22));
          }
          t.setCompoundDrawablesRelative(swatch, null, check, null);
        });
    return t;
  }

  LinearLayout tabs() {
    LinearLayout row = new LinearLayout(host);
    card.addView(row, card.indexOfChild(scroll), new LinearLayout.LayoutParams(-1, -2));
    return row;
  }

  LinearLayout section() {
    LinearLayout container = host.column();
    content.addView(container, -1, -2);
    return container;
  }

  void center(View item) {
    scroll.post(
        () -> {
          if (!isShowing() || !item.isAttachedToWindow()) return;
          android.graphics.Rect rect = new android.graphics.Rect();
          item.getDrawingRect(rect);
          scroll.offsetDescendantRectToMyCoords(item, rect);
          scroll.scrollTo(0, Math.max(0, rect.centerY() - scroll.getHeight() / 2));
        });
  }

  void scrollTop() {
    scroll.scrollTo(0, 0);
  }

  void input(String value, String hint, String button, Consumer<String> accept) {
    field = entry(value, hint, false);
    action("Cancel", null);
    action(button, () -> accept.accept(field.getText().toString().trim()));
    show();
  }

  EditText entry(String value, String hint, boolean next) {
    EditText field = new EditText(host);
    field.setSingleLine();
    field.setHint(hint);
    field.setText(value);
    field.setSelection(value.length());
    field.setPadding(host.dp(12), host.dp(14), host.dp(12), host.dp(14));
    field.setImeOptions(next ? EditorInfo.IME_ACTION_NEXT : EditorInfo.IME_ACTION_DONE);
    if (!next)
      field.setOnEditorActionListener(
          (v, id, event) -> id == EditorInfo.IME_ACTION_DONE && submit.performClick());
    host.gap(content, 6);
    content.addView(field, -1, -2);
    styles.add(
        l -> {
          field.setTypeface(l.font);
          field.setTextColor(l.fg);
          field.setHintTextColor(l.muted);
          field.setHighlightColor((l.accent & 0xffffff) | 0x55000000);
          GradientDrawable bg = host.shape(l.panel, l.radius);
          bg.setStroke(host.dp(1), l.accent);
          field.setBackground(bg);
          if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable cursor = host.shape(l.accent, 0);
            cursor.setSize(host.dp(2), host.dp(20));
            field.setTextCursorDrawable(cursor);
          }
        });
    return field;
  }

  void statuses(Book book, Consumer<Book.Status> select) {
    message("Listening status");
    LinearLayout group = host.row(content);
    if (host.getResources().getConfiguration().fontScale > 1.3f)
      group.setOrientation(LinearLayout.VERTICAL);
    for (Book.Status status : Book.Status.values()) {
      boolean selected = book.status() == status;
      TextView choice = control(group, status.label, selected, () -> select.accept(status));
      choice.setSelected(selected);
      choice.setTextSize(13);
    }
    host.gap(content, 10);
    host.divider(content);
  }

  void separate() {
    host.gap(content, 6);
    host.divider(content);
  }
}
