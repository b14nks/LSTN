package local.lstn;

import android.content.*;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.CancellationSignal;
import android.view.*;
import android.widget.*;
import java.util.*;

final class FolderMenu {
  private final Main host;
  private final SharedPreferences prefs;
  private final Uri saved;

  FolderMenu(Main host) {
    this.host = host;
    prefs = host.getSharedPreferences("player", 0);
    String uri = prefs.getString(AudioFolder.KEY, null);
    saved = uri == null ? null : Uri.parse(uri);
  }

  boolean hasFolder() {
    return saved != null;
  }

  void rescan() {
    if (hasFolder()) scan(saved, false);
    else pick();
  }

  void show() {
    if (saved == null) {
      pick();
      return;
    }
    ThemedDialog d = new ThemedDialog(host, "Audiobook folder");
    d.message(
        prefs.getString(AudioFolder.NAME, "Selected folder")
            + "\nScans include subfolders. Only selected audio is copied.");
    d.option("Rescan folder", false, null, this::rescan);
    d.option("Choose another folder", false, null, this::pick);
    d.option(
        "Forget folder",
        false,
        null,
        () -> {
          if (!saved.toString().equals(prefs.getString("backupTree", "")))
            new AudioFolder(host, saved).release();
          prefs.edit().remove(AudioFolder.KEY).remove(AudioFolder.NAME).apply();
          host.render();
          host.s.toast("Folder access removed. Imported books are unchanged.");
        });
    d.action("Close", null);
    d.show();
  }

  private void pick() {
    Intent intent =
        new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(AudioFolder.READ | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    if (saved != null) intent.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, saved);
    host.startActivityForResult(intent, AudioFolder.REQUEST);
  }

  void scan(Uri tree, boolean fromPicker) {
    AudioFolder folder = new AudioFolder(host, tree);
    boolean persistent = !fromPicker;
    if (fromPicker) {
      try {
        host.getContentResolver().takePersistableUriPermission(tree, AudioFolder.READ);
        persistent = true;
        prefs.edit().putString(AudioFolder.KEY, tree.toString()).remove(AudioFolder.NAME).apply();
        if (saved != null
            && !tree.equals(saved)
            && !saved.toString().equals(prefs.getString("backupTree", "")))
          new AudioFolder(host, saved).release();
        host.render();
      } catch (SecurityException ignored) {
        // Some document providers only allow a one-time scan.
      }
    }
    final boolean remember = persistent;
    Set<String> imported = new HashSet<>();
    for (Book b : host.s.books) imported.addAll(b.sources);
    CancellationSignal cancel = new CancellationSignal();
    host.task(
        "Scanning for audio…",
        () -> {
          folder.scan(host, imported, cancel);
          return () -> {
            if (remember) prefs.edit().putString(AudioFolder.NAME, folder.name).apply();
            review(folder, remember);
          };
        },
        "Cannot read this folder. Choose the folder again to restore access.",
        cancel);
  }

  private void review(AudioFolder folder, boolean remember) {
    ArrayList<AudioFolder.Track> files = folder.tracks;
    ThemedDialog d = new ThemedDialog(host, folder.name);
    String summary =
        (files.isEmpty()
                ? "No new audio found"
                : files.size() + " new audio file" + (files.size() == 1 ? "" : "s"))
            + (folder.known > 0 ? " · " + folder.known + " already added" : "")
            + (folder.skipped > 0 ? " · " + folder.skipped + " skipped" : "")
            + (folder.inaccessible > 0 ? "\nSome items were unavailable. Try scanning again." : "")
            + (!remember ? "\nOne-time scan. This provider did not grant ongoing access." : "");
    d.message(summary);
    if (!files.isEmpty())
      d.option(
          "Review suggested books",
          false,
          null,
          () -> new Scan(host, folder, () -> review(folder, remember)).review());
    d.action("Close", null);
    if (!files.isEmpty()) {
      ListView list = new ListView(host);
      list.setDivider(null);
      list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
      TextView all = d.toggle("Select all");
      TextView next = d.action("Continue", () -> confirm(folder, remember));
      BaseAdapter adapter =
          new BaseAdapter() {
            public int getCount() {
              return files.size();
            }

            public AudioFolder.Track getItem(int i) {
              return files.get(i);
            }

            public long getItemId(int i) {
              return i;
            }

            public View getView(int i, View recycled, ViewGroup parent) {
              CheckedTextView t =
                  recycled == null ? new CheckedTextView(host) : (CheckedTextView) recycled;
              AudioFolder.Track item = getItem(i);
              Look l = host.l;
              t.setText(item.path + "\n" + host.time(item.duration));
              t.setTextSize(15);
              t.setGravity(Gravity.CENTER_VERTICAL);
              t.setTypeface(l.font);
              t.setPadding(host.dp(10), host.dp(10), host.dp(10), host.dp(10));
              t.setCheckMarkDrawable(
                  item.selected ? R.drawable.selected : android.R.drawable.checkbox_off_background);
              t.setCheckMarkTintList(ColorStateList.valueOf(item.selected ? l.accent : l.muted));
              t.setChecked(item.selected);
              t.setBackground(host.shape(item.selected ? l.panel : l.bg, l.radius));
              t.setTextColor(item.selected ? l.accent : l.fg);
              return t;
            }
          };
      Runnable update =
          () -> {
            int count = 0;
            for (AudioFolder.Track t : files) if (t.selected) count++;
            all.setText(count == files.size() ? "Clear selection" : "Select all");
            next.setEnabled(count > 0);
            next.setAlpha(count == 0 ? .45f : 1f);
            next.setText(count == 0 ? "Continue" : "Next (" + count + ")");
            adapter.notifyDataSetChanged();
          };
      all.setOnClickListener(
          v -> {
            boolean select = list.getCheckedItemCount() != files.size();
            for (int i = 0; i < files.size(); i++) {
              files.get(i).selected = select;
              list.setItemChecked(i + list.getHeaderViewsCount(), select);
            }
            update.run();
          });
      d.list(list);
      list.setAdapter(adapter);
      for (int i = 0; i < files.size(); i++) {
        if (files.get(i).selected) list.setItemChecked(i + list.getHeaderViewsCount(), true);
      }
      list.setOnItemClickListener(
          (parent, v, pos, id) -> {
            AudioFolder.Track t = files.get(pos - list.getHeaderViewsCount());
            t.selected = list.isItemChecked(pos);
            update.run();
          });
      d.onTheme(l -> update.run());
    }
    d.show();
  }

  private void confirm(AudioFolder folder, boolean remember) {
    ArrayList<Uri> files = new ArrayList<>();
    ArrayList<String> paths = new ArrayList<>();
    for (AudioFolder.Track t : folder.tracks)
      if (t.selected) {
        files.add(t.uri);
        paths.add(t.path);
      }
    if (files.isEmpty()) return;
    ThemedDialog d = new ThemedDialog(host, "Add to library");
    d.message("LSTN will save a private copy on this device. The original files stay in place.");
    if (files.size() > 1) {
      d.option(
          "Group selected files by book",
          false,
          null,
          () -> new Scan(host, folder, () -> review(folder, remember)).review());
      d.option(
          "Add " + files.size() + " separate books", false, null, () -> importFiles(files, null));
      d.option(
          "Combine as one book\nIn the order shown",
          false,
          null,
          () -> importFiles(files, Index.folderTitle(folder.name, paths)));
    } else d.option("Add one book", false, null, () -> importFiles(files, null));
    d.action("Back", () -> review(folder, remember));
    d.show();
  }

  private void importFiles(List<Uri> files, String combinedTitle) {
    host.extra.check(files, () -> copy(files, combinedTitle));
  }

  private void copy(List<Uri> files, String combinedTitle) {
    boolean combine = combinedTitle != null;
    host.task(
        "Importing audio…",
        () -> {
          ArrayList<Book> added = new ArrayList<>();
          int count = combine ? 1 : files.size();
          for (int i = 0; i < count; i++) {
            Book book = new Book();
            try {
              book.ingest(host, combine ? files : files.subList(i, i + 1), true);
              if (combine) book.fallback = combinedTitle;
              added.add(book);
            } catch (Exception e) {
              book.delete(host);
            }
          }
          return () -> {
            if (added.isEmpty()) {
              host.s.toast("Import failed. Check storage and audio access.");
              return;
            }
            SharedPreferences.Editor batch = prefs.edit();
            for (Book book : added) batch.putString("book." + book.id, book.data());
            batch.apply();
            host.s.books.addAll(0, added);
            host.page = "";
            if (host.s.playing) {
              host.browsing = true;
              host.s.refresh();
            } else {
              host.browsing = added.size() > 1;
              host.tab = 0;
              host.s.select(added.get(0));
            }
            if (added.size() < count)
              host.s.toast((count - added.size()) + " files could not be imported.");
          };
        },
        "Could not import audio. Check free space and folder access.");
  }
}
