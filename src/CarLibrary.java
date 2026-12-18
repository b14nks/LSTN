package local.lstn;

import android.content.*;
import android.media.*;
import android.media.browse.MediaBrowser.MediaItem;
import android.os.*;
import android.service.media.MediaBrowserService;
import java.util.*;

public final class CarLibrary extends MediaBrowserService {
  Player player;
  final ServiceConnection connection =
      new ServiceConnection() {
        public void onServiceConnected(ComponentName name, IBinder binder) {
          player = ((Player.Link) binder).get();
          setSessionToken(player.session.getSessionToken());
          player.libraryChanged = () -> notifyChildrenChanged("books");
          notifyChildrenChanged("books");
        }

        public void onServiceDisconnected(ComponentName name) {
          player = null;
          stopSelf();
        }
      };

  public void onCreate() {
    super.onCreate();
    bindService(new Intent(this, Player.class), connection, BIND_AUTO_CREATE);
  }

  public BrowserRoot onGetRoot(String client, int uid, Bundle hints) {
    if (!getSharedPreferences("player", 0).getBoolean("auto", false)) return null;
    String[] packages = getPackageManager().getPackagesForUid(uid);
    if (packages == null || !Arrays.asList(packages).contains(client)) return null;
    if (!"com.google.android.projection.gearhead".equals(client) && uid != getApplicationInfo().uid)
      return null;
    return new BrowserRoot("books", null);
  }

  public void onLoadChildren(String parent, Result<List<MediaItem>> result) {
    List<MediaItem> items = new ArrayList<>();
    if (player != null && player.enabled("auto") && "books".equals(parent)) {
      for (Book b : LibraryOrder.PLAYED.sorted(player.available())) {
        MediaDescription d =
            new MediaDescription.Builder()
                .setMediaId(b.id)
                .setTitle(b.name())
                .setSubtitle(b.author)
                .build();
        items.add(new MediaItem(d, MediaItem.FLAG_PLAYABLE));
      }
    }
    result.sendResult(items);
  }

  public void onDestroy() {
    if (player != null) player.libraryChanged = null;
    unbindService(connection);
    super.onDestroy();
  }
}
