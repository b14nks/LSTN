package local.lstn;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.audiofx.*;
import android.media.session.*;
import android.os.*;
import android.widget.Toast;
import java.io.*;
import java.util.*;

public class Player extends Service {
  class Link extends Binder {
    Player get() {
      return Player.this;
    }
  }

  public IBinder onBind(Intent i) {
    return new Link();
  }

  SharedPreferences prefs;
  ArrayList<Book> books = new ArrayList<>();
  Book book;
  MediaPlayer p;
  LoudnessEnhancer effect;
  MediaSession session;
  AudioManager manager;
  AudioFocusRequest focus;
  AudioAttributes attrs =
      new AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build();
  float speed;
  int boost, base, sleepAt = -1;
  long deadline, lastSave;
  boolean playing, seeking;
  Handler handler = new Handler(Looper.getMainLooper());
  Runnable changed;

  void refresh() {
    if (changed != null) changed.run();
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  BroadcastReceiver unplug =
      new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
          pause();
        }
      };

  public void onCreate() {
    super.onCreate();
    prefs = getSharedPreferences("player", 0);
    for (String key : prefs.getAll().keySet())
      if (key.startsWith("book.")) {
        try {
          Book b = new Book(prefs.getString(key, ""));
          // Older imports have no timestamp. The private audio copy dates from import.
          if (b.addedAt == 0 && !b.tracks.isEmpty())
            b.addedAt = new File(b.dir(this), b.tracks.firstEntry().getValue()).lastModified();
          books.add(b);
          if (b.id.equals(prefs.getString("selected", ""))) book = b;
        } catch (Exception ignored) {
        }
      }
    if (book == null && !books.isEmpty()) book = books.get(0);
    speed = prefs.getFloat("rate", 1);
    manager = getSystemService(AudioManager.class);
    focus =
        new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(
                change -> {
                  if (change < 0) pause();
                })
            .build();
    IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplug, filter, RECEIVER_NOT_EXPORTED);
    else registerReceiver(unplug, filter);
    getSystemService(NotificationManager.class)
        .createNotificationChannel(
            new NotificationChannel("audio", "Playback", NotificationManager.IMPORTANCE_LOW));
    session = new MediaSession(this, "LSTN");
    session.setCallback(
        new MediaSession.Callback() {
          public void onPlay() {
            play();
          }

          public void onPause() {
            pause();
          }

          public void onStop() {
            pause();
          }

          public void onRewind() {
            skip(-20000);
          }

          public void onFastForward() {
            skip(20000);
          }

          public void onSeekTo(long t) {
            if (book != null) jump(Index.seek(0, t, book.duration));
          }
        });
    handler.post(tick);
  }

  void publish() {
    if (book == null) return;
    session.setPlaybackState(
        new PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY
                    | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_REWIND
                    | PlaybackState.ACTION_FAST_FORWARD
                    | PlaybackState.ACTION_SEEK_TO)
            .setState(
                playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, book.pos, speed)
            .build());
  }

  void foreground() {
    session.setMetadata(
        new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "LSTN")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, book.duration)
            .build());
    PendingIntent open =
        PendingIntent.getActivity(
            this, 0, new Intent(this, Main.class), PendingIntent.FLAG_IMMUTABLE);
    startService(new Intent(this, Player.class));
    startForeground(
        1,
        new Notification.Builder(this, "audio")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("LSTN")
            .setContentText("Audiobook playback")
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()))
            .build());
    session.setActive(true);
  }

  public int onStartCommand(Intent i, int flags, int startId) {
    if (!playing) stopSelf(startId);
    return START_NOT_STICKY;
  }

  void save(Book b) {
    prefs.edit().putString("book." + b.id, b.data()).apply();
  }

  void save() {
    if (book != null) {
      save(book);
      prefs.edit().putString("selected", book.id).apply();
    }
  }

  void select(Book b) {
    pause();
    release();
    deadline = 0;
    sleepAt = -1;
    book = b;
    save();
    refresh();
  }

  void release() {
    if (effect != null) {
      effect.release();
      effect = null;
    }
    if (p != null) {
      p.release();
      p = null;
    }
    seeking = false;
  }

  void sample() {
    if (playing && p != null && !seeking)
      book.pos = Index.seek(base, p.getCurrentPosition(), book.duration);
  }

  void pause() {
    if (!playing) return;
    sample();
    playing = false;
    p.pause();
    save();
    publish();
    manager.abandonAudioFocusRequest(focus);
    session.setActive(false);
    stopForeground(true);
    stopSelf();
    refresh();
  }

  void log(String action) {
    book.history.add(0, book.pos + "|" + System.currentTimeMillis() + "|" + action);
    if (book.history.size() > 100) book.history.remove(100);
  }

  void play() {
    if (book == null || playing) return;
    int previous = book.pos;
    if (book.pos >= book.duration) book.pos = 0;
    start();
    if (playing) {
      book.started(System.currentTimeMillis());
      log("Played");
    } else book.pos = previous;
    save();
    refresh();
  }

  void start() {
    try {
      int at = book.tracks.floorKey(book.pos);
      if (p == null || at != base) {
        release();
        base = at;
        p = new MediaPlayer();
        p.setAudioAttributes(attrs);
        p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        p.setDataSource(new File(book.dir(this), book.tracks.get(base)).getPath());
        p.prepare();
        p.setOnSeekCompleteListener(
            mp -> {
              if (p == mp) seeking = false;
            });
        p.setOnCompletionListener(
            mp -> {
              if (p != mp || !playing || seeking) return;
              Integer next = book.tracks.higherKey(base);
              int end = next == null ? book.duration : next;
              if (next == null || (sleepAt >= 0 && end >= sleepAt)) {
                pause();
                book.reached(end);
                sleepAt = -1;
                deadline = 0;
                release();
                save();
                refresh();
              } else {
                book.reached(end);
                start();
                save();
                refresh();
              }
            });
        p.setOnErrorListener(
            (mp, a, b) -> {
              if (mp == p) failure();
              return true;
            });
      }
      if (!playing) {
        foreground();
        if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
          throw new IOException();
      }
      seeking = true;
      p.seekTo(book.pos - base, MediaPlayer.SEEK_CLOSEST);
      applyBoost();
      p.setPlaybackParams(new PlaybackParams().setSpeed(speed));
      p.start();
      playing = true;
      publish();
    } catch (Exception e) {
      failure();
    }
  }

  void failure() {
    playing = false;
    release();
    manager.abandonAudioFocusRequest(focus);
    session.setActive(false);
    stopForeground(true);
    stopSelf();
    toast("Playback unavailable. Check audio format and audio focus.");
    refresh();
  }

  void applyBoost() {
    if (p == null) return;
    try {
      if (boost > 0 && effect == null) effect = new LoudnessEnhancer(p.getAudioSessionId());
      if (effect != null) {
        effect.setTargetGain(boost * 100);
        effect.setEnabled(boost > 0);
      }
    } catch (Exception e) {
      boost = 0;
      toast("Boost unavailable on this device");
    }
  }

  void rate(float s) {
    try {
      if (playing) p.setPlaybackParams(new PlaybackParams().setSpeed(s));
      speed = s;
      prefs.edit().putFloat("rate", s).apply();
      publish();
    } catch (Exception e) {
      toast("Speed unavailable");
    }
    refresh();
  }

  void skip(int delta) {
    if (book != null) {
      sample();
      jump(Index.seek(book.pos, delta, book.duration));
    }
  }

  void jump(int at) {
    sample();
    log("Before jump");
    boolean resume = playing && at < book.duration;
    if (!resume) pause();
    book.pos = at;
    if (sleepAt >= 0) chapterSleep();
    if (resume) start();
    save();
    refresh();
  }

  void chapterSleep() {
    Integer next = book.chapters.higherKey(book.pos);
    sleepAt = next == null ? book.duration : next;
    deadline = 0;
  }

  Runnable tick =
      new Runnable() {
        public void run() {
          long now = SystemClock.elapsedRealtime();
          if (deadline > 0 && now >= deadline) {
            deadline = 0;
            pause();
            refresh();
          }
          if (playing) {
            sample();
            if (sleepAt >= 0 && book.pos >= sleepAt) {
              int at = sleepAt;
              sleepAt = -1;
              pause();
              book.reached(at);
              save();
              refresh();
            }
            if (now - lastSave >= 4000) {
              save();
              lastSave = now;
            }
          }
          handler.postDelayed(this, 250);
        }
      };

  public void onDestroy() {
    handler.removeCallbacksAndMessages(null);
    pause();
    release();
    session.release();
    unregisterReceiver(unplug);
    super.onDestroy();
  }
}
