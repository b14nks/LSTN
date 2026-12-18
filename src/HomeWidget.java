package local.lstn;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.view.View;
import android.widget.RemoteViews;
import java.util.*;

public class HomeWidget extends AppWidgetProvider {
  public static class Shelf extends HomeWidget {}

  static PendingIntent open(Context c, String id) {
    Intent i = new Intent(c, Main.class).setAction(id == null ? "library" : "open." + id);
    return PendingIntent.getActivity(
        c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }

  static PendingIntent control(Context c, String action) {
    Intent i = new Intent(c, Player.class).setAction(action);
    return PendingIntent.getService(c, 0, i, PendingIntent.FLAG_IMMUTABLE);
  }

  public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
    SharedPreferences p = c.getSharedPreferences("player", 0);
    List<Book> books = new ArrayList<>();
    Book current = null;
    for (Map.Entry<String, ?> e : p.getAll().entrySet())
      if (e.getKey().startsWith("book.")) {
        try {
          Book b = new Book((String) e.getValue());
          books.add(b);
          if (b.id.equals(p.getString("selected", ""))) current = b;
        } catch (Exception ignored) {
        }
      }
    update(c, books, current, Player.widgetPlaying);
  }

  static void update(Context c, List<Book> books, Book current, boolean playing) {
    books = new ArrayList<>(books);
    books.removeIf(x -> !x.visible());
    if (current != null && !current.visible()) current = null;
    AppWidgetManager manager = AppWidgetManager.getInstance(c);
    if (manager == null) return;
    for (Class<?> type : new Class<?>[] {HomeWidget.class, Shelf.class}) {
      ComponentName component = new ComponentName(c, type);
      if (manager.getAppWidgetIds(component).length == 0) continue;
      boolean shelf = type == Shelf.class;
      Look l = Look.current(c);
      RemoteViews v =
          new RemoteViews(c.getPackageName(), shelf ? R.layout.shelf : R.layout.playback);
      v.setInt(R.id.widget, "setBackgroundColor", l.panel);
      v.setTextColor(R.id.heading, l.accent);
      v.setTextViewText(
          R.id.heading,
          shelf ? "LSTN   /   Recent books" : current == null ? "LSTN" : current.name());
      v.setOnClickPendingIntent(
          R.id.heading, open(c, shelf || current == null ? null : current.id));
      SharedPreferences pref = c.getSharedPreferences("player", 0);
      int back = current != null && current.custom ? current.back : pref.getInt("back", 20),
          forward =
              current != null && current.custom ? current.forward : pref.getInt("forward", 20);
      int[] buttons = {R.id.first, R.id.second, R.id.third};
      List<Book> ordered = shelf ? LibraryOrder.PLAYED.sorted(books) : books;
      for (int n = 0; n < 3; n++) {
        int id = buttons[n];
        v.setTextColor(id, l.fg);
        if (shelf) {
          if (n >= ordered.size()) {
            v.setViewVisibility(id, View.GONE);
            continue;
          }
          Book b = ordered.get(n);
          v.setViewVisibility(id, View.VISIBLE);
          v.setTextViewText(id, b.name());
          v.setOnClickPendingIntent(id, open(c, b.id));
        } else {
          v.setTextViewText(
              id, new String[] {"−" + back, playing ? "Pause" : "Play", "+" + forward}[n]);
          v.setOnClickPendingIntent(
              id,
              current == null
                  ? open(c, null)
                  : control(c, new String[] {"back", "toggle", "next"}[n]));
        }
      }
      manager.updateAppWidget(component, v);
    }
  }
}
