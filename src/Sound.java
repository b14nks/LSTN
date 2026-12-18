package local.lstn;

import android.media.*;
import android.media.audiofx.Equalizer;
import android.os.*;
import java.io.*;
import java.time.*;
import java.util.*;

final class Sound extends AudioDeviceCallback {
  final Player p;
  int a = -1, b = -1;
  long last;
  Equalizer eq;
  final Set<Integer> outputs = new HashSet<>();
  boolean ready;

  Sound(Player p) {
    this.p = p;
  }

  void touch() {
    last = SystemClock.elapsedRealtime();
  }

  boolean idle(long now) {
    int min = p.prefs.getInt("idle", 0);
    return min > 0 && now - last >= min * 60000L;
  }

  boolean phones(AudioDeviceInfo d) {
    if (!d.isSink()) return false;
    switch (d.getType()) {
      case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
      case AudioDeviceInfo.TYPE_BLE_HEADSET:
      case AudioDeviceInfo.TYPE_WIRED_HEADSET:
      case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
      case AudioDeviceInfo.TYPE_USB_HEADSET:
        return true;
      default:
        return false;
    }
  }

  void register() {
    for (AudioDeviceInfo d : p.manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
      if (phones(d)) outputs.add(d.getId());
    p.manager.registerAudioDeviceCallback(this, p.handler);
    ready = true;
  }

  void unregister() {
    ready = false;
    p.manager.unregisterAudioDeviceCallback(this);
  }

  public void onAudioDevicesAdded(AudioDeviceInfo[] ds) {
    for (AudioDeviceInfo d : ds)
      if (phones(d)
          && outputs.add(d.getId())
          && ready
          && p.enabled("headphones")
          && !p.playing
          && p.book != null
          && p.book.visible()
          && p.book.pausedAt > 0
          && p.book.timerStop < 0
          && p.book.pos < p.book.duration
          && p.grace == 0) p.play();
  }

  public void onAudioDevicesRemoved(AudioDeviceInfo[] ds) {
    for (AudioDeviceInfo d : ds)
      if (outputs.remove(d.getId()) && p.enabled("disconnect")) p.pause();
  }

  String mode() {
    return p.fixed() ? "5 seconds" : p.enabled("rewind") ? "Smart rewind" : "Off";
  }

  void rewind(Main h) {
    h.choose(
        "Rewind after pause",
        new String[] {"5 seconds every time", "Smart rewind", "Off"},
        p.fixed() ? 0 : p.enabled("rewind") ? 1 : 2,
        null,
        i -> {
          if (i != 0) p.toggleOption("rewind", i == 1);
          p.fixed(i == 0);
        });
  }

  int[] presets() {
    int[] ns = {20, 25, 30, 35, 40};
    for (int i = 0; i < 5; i++) ns[i] = p.prefs.getInt("preset" + i, ns[i]);
    return ns;
  }

  void preset(Main h) {
    int[] ns = presets();
    String[] options = new String[5];
    for (int i = 0; i < 5; i++) options[i] = "Slot " + (i + 1) + "   " + h.rateLabel(ns[i] / 20f);
    h.choose(
        "Edit speed preset",
        options,
        i ->
            h.input(
                "Playback speed",
                "" + ns[i] / 20f,
                "0.5 to 3.0",
                v -> {
                  try {
                    float f = Float.parseFloat(v.replace(',', '.'));
                    if (!(f >= .5 && f <= 3)) throw new NumberFormatException();
                    p.prefs.edit().putInt("preset" + i, Math.round(f * 20)).apply();
                    preset(h);
                  } catch (Exception e) {
                    p.toast("Choose a speed from 0.5 to 3");
                  }
                }));
  }

  void params(float rate) {
    try {
      p.p.setPlaybackParams(
          new PlaybackParams().setSpeed(rate).setPitch(p.prefs.getInt("pitch", 100) / 100f));
    } catch (Exception e) {
      p.p.setPlaybackParams(new PlaybackParams().setSpeed(rate));
      p.toast("Pitch unavailable at this speed");
    }
  }

  void drop() {
    if (eq != null) {
      eq.release();
      eq = null;
    }
  }

  void equalize() {
    drop();
    if (!p.enabled("speech") || p.p == null) return;
    try {
      eq = new Equalizer(0, p.p.getAudioSessionId());
      short[] range = eq.getBandLevelRange();
      for (short i = 0; i < eq.getNumberOfBands(); i++) {
        int hz = eq.getCenterFreq(i) / 1000;
        int gain = hz < 250 ? -250 : hz >= 900 && hz <= 4500 ? 300 : 0;
        eq.setBandLevel(i, (short) Math.max(range[0], Math.min(range[1], gain)));
      }
      eq.setEnabled(true);
    } catch (Exception e) {
      drop();
      p.prefs.edit().putBoolean("speech", false).apply();
      p.toast("Speech EQ unavailable on this device");
    }
  }

  void reset() {
    a = b = -1;
  }

  boolean loop(boolean ending) {
    if (b < 0 || p.seeking || p.sleepAt >= 0 && p.sleepAt <= b) return false;
    if (ending) {
      Integer next = p.book.tracks.higherKey(p.base);
      if (next != null && next < b) return false;
    } else if (p.book.pos < b) return false;
    p.book.pos = a;
    p.start();
    return true;
  }

  void menu(Main h) {
    ThemedDialog d = new ThemedDialog(h, "Audio tools");
    d.option(
        "Pitch   " + p.prefs.getInt("pitch", 100) + "%",
        false,
        null,
        () ->
            h.choose(
                "Pitch",
                new String[] {"80%", "90%", "100% (original)", "110%", "120%"},
                i -> {
                  p.prefs.edit().putInt("pitch", 80 + i * 10).apply();
                  if (p.playing) p.rate(p.speed);
                  menu(h);
                }));
    new Controls(h).toggle(d.section(), "speech", "Speech equalizer", this::equalize);
    d.option("Edit speed presets", false, null, () -> preset(h));
    if (p.book != null && !p.locked) {
      d.option(
          "Set repeat start A" + (a < 0 ? "" : "   " + h.time(a)),
          false,
          null,
          () -> {
            p.sample();
            a = p.book.pos;
            b = -1;
            p.toast("A saved. Set B later to repeat.");
          });
      if (a >= 0)
        d.option(
            "Set end B and repeat" + (b < 0 ? "" : "   " + h.time(b)),
            false,
            null,
            () -> {
              p.sample();
              if (p.book.pos - a < 1000) {
                p.toast("Choose B at least one second after A");
                return;
              }
              b = p.book.pos;
              p.jump(a);
              p.play();
            });
      if (a >= 0) d.option("Clear repeat", false, null, this::reset);
    }
    d.action("Close", null);
    d.show();
  }

  void chapters(Main h) {
    p.sample();
    Book x = p.book;
    ThemedDialog d = new ThemedDialog(h, "Stop after");
    for (int start : x.chapters.tailMap(x.chapterStart(x.pos), true).keySet()) {
      if (start >= x.duration) break;
      int end = x.chapterEnd(start);
      long duration = (long) ((end - x.pos) / p.speed);
      String when =
          android.text.format.DateFormat.getTimeFormat(h)
              .format(new Date(System.currentTimeMillis() + duration));
      d.option(
          x.chapters.get(start) + "\n" + h.shortTime(duration) + "   /   ~" + when,
          p.sleepAt == end,
          null,
          () -> {
            if (p.book != x) return;
            p.sample();
            if (x.pos >= end) {
              p.toast("This chapter has ended");
              return;
            }
            p.setSleep(-1);
            p.sleepAt = end;
            p.timerLength = end - x.pos;
            p.adjustSleep(SystemClock.elapsedRealtime());
            p.refresh();
          });
    }
    d.action("Cancel", null);
    d.show();
  }
}
