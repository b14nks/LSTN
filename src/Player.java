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
  static boolean widgetPlaying;

  class Link extends Binder {
    Player get() {
      return Player.this;
    }
  }

  public IBinder onBind(Intent i) {
    return new Link();
  }

  SharedPreferences prefs;
  final Sound sound = new Sound(this);
  long sessionTime;

  List<Book> available() {
    ArrayList<Book> list = new ArrayList<>();
    for (Book x : books) if (x.visible()) list.add(x);
    return list;
  }

  List<Book> publicBooks() {
    ArrayList<Book> list = new ArrayList<>();
    for (Book x : books) if (x.hidden.isEmpty()) list.add(x);
    return list;
  }

  Book first() {
    for (Book x : books) if (x.visible()) return x;
    return null;
  }

  void fixed(boolean on) {
    if (personalized()) {
      book.fixedOverride = on;
      save();
    } else prefs.edit().putBoolean("fixedRewind", on).apply();
    refresh();
  }

  boolean fixed() {
    if (personalized() && book.fixedOverride != null) return book.fixedOverride;
    return prefs.getBoolean("fixedRewind", true);
  }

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
  long deadline, lastSave, timerLength;
  java.util.function.Consumer<String> feedback;
  boolean playing, seeking;
  Handler handler = new Handler(Looper.getMainLooper());
  Runnable changed, libraryChanged;
  SleepMotion motion;
  Silence analysis;
  long grace, measured;
  int undo = -1;
  long nextDay;
  String day;

  boolean locked, privateSession;
  int timerOrigin = -1;

  boolean personalized() {
    return book != null && book.custom;
  }

  int seconds(boolean ahead) {
    return personalized() ? book.interval(ahead) : prefs.getInt(ahead ? "forward" : "back", 20);
  }

  float rateFor(Book x) {
    return x != null && x.custom ? x.rate : prefs.getFloat("rate", 1);
  }

  void audio() {
    speed = rateFor(book);
    boost = personalized() ? book.gain : prefs.getInt("gain", 0);
    applyBoost();
    analyze();
    rate(speed);
  }

  void customize(boolean on) {
    if (on) {
      book.fixedOverride = fixed();
      book.rate = speed;
      book.gain = boost;
      book.rewind = enabled("rewind");
      book.silence = enabled("silence");
      book.back = seconds(false);
      book.forward = seconds(true);
    }
    book.custom = on;
    save();
    audio();
  }

  void toggleOption(String key, boolean on) {
    if (personalized() && (key.equals("rewind") || key.equals("silence"))) {
      if (key.equals("rewind")) book.rewind = on;
      else book.silence = on;
      save();
    } else prefs.edit().putBoolean(key, on).apply();
  }

  boolean enabled(String option) {
    if (personalized() && option.equals("rewind")) return book.rewind;
    if (personalized() && option.equals("silence")) return book.silence;
    return prefs.getBoolean(option, false);
  }

  void account() {
    long now = SystemClock.elapsedRealtime();
    if (playing
        && book != null
        && measured > 0
        && !seeking
        && !privateSession
        && !enabled("noStats")) {
      long wall = System.currentTimeMillis();
      if (day == null || wall >= nextDay || wall < nextDay - 90000000) {
        java.time.LocalDate today = java.time.LocalDate.now();
        day = today.toString();
        nextDay =
            today
                .plusDays(1)
                .atStartOfDay(java.time.ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli();
      }
      long elapsed = Math.max(0, now - measured);
      book.listened += elapsed;
      sessionTime += elapsed;
      book.longest = Math.max(sessionTime, book.longest);
      book.savedTime += Math.round(elapsed * Math.max(0, speed - 1));
      book.days.merge(day, elapsed, Long::sum);
    }
    measured = now;
  }

  void analyze() {
    stopAnalysis();
    if (!playing || !enabled("silence")) return;
    Book current = book;
    analysis =
        new Silence(
            new File(book.dir(this), book.tracks.get(base)),
            book.pos - base,
            () ->
                handler.post(
                    () -> {
                      if (current == book && playing && enabled("silence"))
                        toast("Silence detection unavailable on this track");
                    }));
  }

  void stopAnalysis() {
    if (analysis != null) analysis.stop();
    analysis = null;
  }

  void setSleep(int minutes) {
    sample();
    timerOrigin = minutes != 0 && book != null ? book.pos : -1;
    endGrace();
    motion.listen(false);
    timerLength = minutes > 0 ? 60000L * minutes : 0;
    deadline = timerLength > 0 ? SystemClock.elapsedRealtime() + timerLength : 0;
    sleepAt = -1;
    if (minutes < 0) {
      sound.reset();
      sleepAt = book.stopAfter(-minutes);
      timerLength = Math.max(1, sleepAt - book.pos);
    }
    adjustSleep(SystemClock.elapsedRealtime());
    refresh();
  }

  void adjustSleep(long now) {
    long left =
        deadline > 0
            ? deadline - now
            : sleepAt >= 0 ? (long) ((sleepAt - book.pos) / (double) speed) : Long.MAX_VALUE;
    if (playing && p != null) {
      float gain =
          enabled("fade") && !(deadline > 0 && enabled("finishChapter"))
              ? Listening.volume(left)
              : 1f;
      p.setVolume(gain, gain);
    }
    motion.listen(enabled("shake") && ((playing && left <= 30000) || grace > now));
  }

  void endGrace() {
    if (grace == 0) return;
    grace = 0;
    motion.listen(false);
    if (!playing) {
      stopForeground(true);
      stopSelf();
    }
  }

  void expire() {
    sample();
    boolean record =
        playing && book != null && timerOrigin >= 0 && enabled("recover") && !privateSession;
    if (record) {
      book.timerStart = timerOrigin;
      book.timerStop = sleepAt >= 0 ? sleepAt : book.pos;
    }
    boolean clockTimer = sleepAt < 0;
    timerOrigin = -1;
    if (playing && enabled("shake") && motion.sensor != null && book.pos < book.duration) {
      grace = SystemClock.elapsedRealtime() + 30000;
      motion.listen(true);
    }
    deadline = 0;
    sleepAt = -1;
    pause();
    if (record && clockTimer) {
      book.timerStop = book.pos;
      save();
    }
    refresh();
  }

  void externalPlay(String id) {
    for (Book x : books)
      if (x.visible() && x.id.equals(id)) {
        if (x != book) select(x);
        play();
        return;
      }
  }

  void refresh() {
    if (changed != null) changed.run();
    if (libraryChanged != null) libraryChanged.run();
    widgetPlaying = playing;
    HomeWidget.update(this, books, book, playing);
  }

  void toast(String s) {
    if (feedback != null) feedback.accept(s);
    else Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  BroadcastReceiver unplug =
      new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
          endGrace();
          pause();
        }
      };

  public void onCreate() {
    super.onCreate();
    widgetPlaying = false;
    motion = new SleepMotion(this);
    prefs = getSharedPreferences("player", 0);
    for (String key : prefs.getAll().keySet())
      if (key.startsWith("book.")) {
        try {
          Book b = new Book(prefs.getString(key, ""));
          // Older imports have no timestamp. The private audio copy dates from import.
          if (b.addedAt == 0 && !b.tracks.isEmpty())
            b.addedAt = new File(b.dir(this), b.tracks.firstEntry().getValue()).lastModified();
          books.add(b);
          if (b.status() == Book.Status.FINISHED && b.finishedAt == 0) b.finishedAt = -1;
          if (b.id.equals(prefs.getString("selected", ""))) book = b;
        } catch (Exception ignored) {
        }
      }
    if (book == null || !book.visible()) book = first();
    speed = rateFor(book);
    boost = personalized() ? book.gain : prefs.getInt("gain", 0);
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
          public void onPlayFromMediaId(String id, Bundle extras) {
            if (enabled("auto")) externalPlay(id);
          }

          public void onPlayFromSearch(String query, Bundle extras) {
            if (!enabled("auto")) return;
            if (query == null || query.trim().isEmpty()) {
              play();
              return;
            }
            List<Book> found = new ArrayList<>();
            LibraryOrder.filter(available(), query, null, found);
            if (!found.isEmpty()) externalPlay(found.get(0).id);
          }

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
            skip(-1000 * seconds(false));
          }

          public void onFastForward() {
            skip(1000 * seconds(true));
          }

          public void onSeekTo(long t) {
            if (!locked && book != null) jump(Index.seek(0, t, book.duration));
          }
        });
    publish();
    sound.register();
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
                    | PlaybackState.ACTION_SEEK_TO
                    | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID
                    | PlaybackState.ACTION_PLAY_FROM_SEARCH)
            .setState(
                playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, book.pos, speed)
            .build());
  }

  void foreground() {
    session.setMetadata(
        new MediaMetadata.Builder()
            .putString(
                MediaMetadata.METADATA_KEY_TITLE,
                book.hidden.isEmpty() && enabled("showTitle") ? book.name() : "LSTN")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, book.duration)
            .build());
    PendingIntent open =
        PendingIntent.getActivity(
            this, 0, new Intent(this, Main.class), PendingIntent.FLAG_IMMUTABLE);
    startService(new Intent(this, Player.class));
    startForeground(
        1,
        new Notification.Builder(this, "audio")
            .setColor(Look.current(this).accent)
            .setSmallIcon(R.drawable.folded_pages)
            .setContentTitle("LSTN")
            .setContentText(
                book.hidden.isEmpty() && enabled("showTitle") ? book.name() : "Audiobook playback")
            .setContentIntent(open)
            .setVisibility(
                book.hidden.isEmpty() && enabled("showTitle")
                    ? Notification.VISIBILITY_PUBLIC
                    : Notification.VISIBILITY_SECRET)
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()))
            .build());
    session.setActive(true);
  }

  public int onStartCommand(Intent i, int flags, int startId) {
    if (i != null && book != null) {
      String action = i.getAction();
      if ("toggle".equals(action)) {
        if (playing) pause();
        else play();
      }
      if ("back".equals(action)) skip(-1000 * seconds(false));
      if ("next".equals(action)) skip(1000 * seconds(true));
    }
    if (!playing && grace == 0) stopSelf(startId);
    return START_NOT_STICKY;
  }

  void save(Book b) {
    if (b.status() == Book.Status.FINISHED) {
      b.queued = 0;
      if (privateSession || enabled("noStats")) {
        if (b.finishedAt == 0) b.finishedAt = -1;
      }
      if (b.finishedAt == 0 && !privateSession && !enabled("noStats"))
        b.finishedAt = System.currentTimeMillis();
    } else b.finishedAt = 0;
    prefs.edit().putString("book." + b.id, b.data()).apply();
  }

  void save() {
    if (book != null) {
      save(book);
      prefs.edit().putString("selected", book.id).apply();
    }
  }

  void select(Book b) {
    endGrace();
    undo = -1;
    if (book != null && book != b && !book.archived) {
      sample();
      log("Before switching books");
      save();
    }
    sound.reset();
    pause();
    release();
    deadline = 0;
    sleepAt = -1;
    book = b;
    locked = false;
    timerOrigin = -1;
    speed = rateFor(b);
    boost = personalized() ? b.gain : prefs.getInt("gain", 0);
    save();
    refresh();
  }

  void release() {
    sound.drop();
    stopAnalysis();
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
    account();
    sample();
    book.pausedAt = System.currentTimeMillis();
    log("Paused");
    stopAnalysis();
    playing = false;
    p.pause();
    save();
    publish();
    manager.abandonAudioFocusRequest(focus);
    session.setActive(false);
    if (grace == 0) {
      motion.listen(false);
      stopForeground(true);
      stopSelf();
    }
    refresh();
  }

  void log(String action) {
    if (privateSession || enabled("noHistory")) return;
    book.history.add(0, book.pos + "|" + System.currentTimeMillis() + "|" + action);
    if (book.history.size() > 100) book.history.remove(100);
  }

  void play() {
    if (book == null || playing || book.archived) return;

    grace = 0;
    int previous = book.pos;
    if (book.pausedAt > 0 && book.pos < book.duration)
      book.pos =
          Listening.afterPause(
              book.pos, System.currentTimeMillis() - book.pausedAt, fixed(), enabled("rewind"));
    sessionTime = 0;
    sound.touch();
    if (sound.b >= 0) book.pos = Math.max(sound.a, book.pos);
    if (book.pos >= book.duration) book.pos = 0;
    start();
    if (playing) {
      book.pausedAt = 0;
      book.started(System.currentTimeMillis());
      book.timerStop = -1;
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
              account();
              if (sound.loop(true)) return;
              Integer next = book.tracks.higherKey(base);
              int end = next == null ? book.duration : next;
              if (next == null || (sleepAt >= 0 && end >= sleepAt)) {
                boolean timed = deadline > 0 || sleepAt >= 0;
                if (timed) expire();
                else pause();
                book.reached(end);
                sleepAt = -1;
                deadline = 0;
                release();
                save();
                refresh();
                if (!timed && enabled("autoplay")) {
                  Book upcoming = Book.next(books, book, false);
                  if (upcoming != null) {
                    select(upcoming);
                    play();
                  }
                }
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
      sound.params(speed);
      sound.equalize();
      p.start();
      playing = true;
      measured = SystemClock.elapsedRealtime();
      adjustSleep(measured);
      analyze();
      publish();
    } catch (Exception e) {
      failure();
    }
  }

  void failure() {
    motion.listen(false);
    grace = 0;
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
      if (playing) sound.params(s);
      speed = s;
      if (personalized()) {
        book.rate = s;
        save();
      } else prefs.edit().putFloat("rate", s).apply();
      publish();
    } catch (Exception e) {
      toast("Speed unavailable");
    }
    refresh();
  }

  void skip(int delta) {
    if (locked) return;
    sound.touch();
    if (book != null) {
      sample();
      jump(Index.seek(book.pos, delta, book.duration));
    }
  }

  void jump(int at) {
    sound.touch();
    if (sound.b >= 0 && (at < sound.a || at >= sound.b)) sound.reset();
    endGrace();
    account();
    sample();
    undo = book.pos;
    book.timerStop = -1;

    log("Before jump");
    boolean resume = playing && at < book.duration;
    if (!resume) pause();
    book.pos = at;
    book.pausedAt = 0;
    if (sleepAt >= 0 && at >= sleepAt) chapterSleep();
    if (resume) start();
    publish();
    save();
    refresh();
  }

  void chapterSleep() {
    Integer next = book.chapters.higherKey(book.pos);
    sleepAt = next == null ? book.duration : next;
    timerLength = Math.max(1, sleepAt - book.pos);
    deadline = 0;
  }

  Runnable tick =
      new Runnable() {
        public void run() {
          long now = SystemClock.elapsedRealtime();
          account();
          if (grace != 0 && now >= grace) endGrace();
          if (deadline > 0 && now >= deadline) {
            if (playing && enabled("finishChapter")) {
              sample();
              sound.reset();
              chapterSleep();
            } else expire();
          }
          if (playing && sound.idle(now)) {
            pause();
            toast("Paused after inactivity");
          }
          if (playing) {
            sample();
            if (sound.loop(false)) {
              handler.postDelayed(this, 250);
              return;
            }
            adjustSleep(now);
            if (analysis != null && !seeking) {
              int limit = book.chapterEnd(book.pos);
              Integer next = book.tracks.higherKey(base);
              if (next != null) limit = Math.min(limit, next);
              int to = base + analysis.target(book.pos - base, limit - base);
              if (to > book.pos) {
                seeking = true;
                p.seekTo(to - base, MediaPlayer.SEEK_CLOSEST);
                book.pos = to;
                publish();
              }
            }
            if (sleepAt >= 0 && book.pos >= sleepAt) {
              int at = sleepAt;
              expire();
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
    sound.unregister();
    handler.removeCallbacksAndMessages(null);
    pause();
    release();
    motion.listen(false);
    session.release();
    unregisterReceiver(unplug);
    widgetPlaying = false;
    super.onDestroy();
  }
}
