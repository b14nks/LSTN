package local.lstn;

import static android.provider.DocumentsContract.*;
import static android.provider.DocumentsContract.Document.*;

import android.content.*;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import java.io.IOException;
import java.util.*;

final class AudioFolder {
  static final String KEY = "audioFolder";
  static final String NAME = "audioFolderName";
  static final int REQUEST = 5;
  static final int READ = Intent.FLAG_GRANT_READ_URI_PERMISSION;
  private final ContentResolver resolver;
  final Uri tree;
  String name = "Audiobook folder";
  final ArrayList<Track> tracks = new ArrayList<>();
  int known, skipped, inaccessible;
  final Map<String, Uri> artwork = new HashMap<>();

  AudioFolder(Context context, Uri tree) {
    this.tree = tree;
    resolver = context.getContentResolver();
  }

  static final class Track {
    final Uri uri;
    final String path;
    final int duration;
    boolean selected;

    Track(Uri uri, String path, int duration) {
      this.uri = uri;
      this.path = path;
      this.duration = duration;
    }
  }

  // A document picked individually and the same document inside a tree have
  // different URIs. Store a fingerprint of the provider and document ID.
  static String source(Uri uri) {
    try {
      return Index.fingerprint(uri.getAuthority(), getDocumentId(uri));
    } catch (IllegalArgumentException e) {
      return Index.fingerprint(uri.getAuthority(), uri.toString());
    }
  }

  void release() {
    try {
      resolver.releasePersistableUriPermission(tree, READ);
    } catch (SecurityException ignored) {
      // The provider or the user already revoked this grant.
    }
  }

  void scan(Context context, Set<String> imported, CancellationSignal signal) throws IOException {
    String root = getTreeDocumentId(tree);
    try (Cursor c =
        resolver.query(
            buildDocumentUriUsingTree(tree, root),
            new String[] {COLUMN_DISPLAY_NAME},
            null,
            null,
            null,
            signal)) {
      if (c != null && c.moveToFirst() && !c.isNull(0)) name = c.getString(0);
    }
    ArrayDeque<String> pending = new ArrayDeque<>();
    Map<String, String> paths = new HashMap<>();
    paths.put(root, "");
    pending.add(root);
    String[] columns = {COLUMN_DOCUMENT_ID, COLUMN_DISPLAY_NAME, COLUMN_MIME_TYPE};
    while (!pending.isEmpty()) {
      signal.throwIfCanceled();
      String id = pending.removeFirst();
      Uri children = buildChildDocumentsUriUsingTree(tree, id);
      try (Cursor rows = resolver.query(children, columns, null, null, null, signal)) {
        if (rows == null) throw new IOException();
        if (rows.getExtras().getBoolean(EXTRA_LOADING)) inaccessible++;
        while (rows.moveToNext()) {
          signal.throwIfCanceled();
          String child = rows.getString(0), file = rows.getString(1), type = rows.getString(2);
          if (child == null || file == null || paths.containsKey(child)) continue;
          String path = paths.get(id) + file;
          paths.put(child, path + "/");
          if (MIME_TYPE_DIR.equals(type)) {
            pending.add(child);
            continue;
          }
          if (file.toLowerCase(Locale.ROOT)
              .matches("(cover|folder|front|albumart|artwork)[.](jpe?g|png|webp)")) {
            artwork.put(paths.get(id), buildDocumentUriUsingTree(tree, child));
            continue;
          }
          if (!Index.audioCandidate(file, type)) {
            skipped++;
            continue;
          }
          Uri uri = buildDocumentUriUsingTree(tree, child);
          if (imported.contains(source(uri))) {
            known++;
            continue;
          }
          try {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            int duration;
            try {
              r.setDataSource(context, uri);
              duration = Book.audioDuration(r);
              if ("yes".equals(Book.tag(r, MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO))) {
                skipped++;
                continue;
              }
            } finally {
              r.release();
            }
            tracks.add(new Track(uri, path, duration));
          } catch (SecurityException e) {
            inaccessible++;
          } catch (Exception e) {
            skipped++;
          }
        }
      } catch (OperationCanceledException e) {
        throw e;
      } catch (Exception e) {
        if (id.equals(root)) throw new IOException(e);
        inaccessible++;
      }
    }
    tracks.sort((a, b) -> Index.natural(a.path, b.path));
  }
}
