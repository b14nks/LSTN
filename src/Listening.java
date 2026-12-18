package local.lstn;

final class Listening {
  static int afterPause(int pos, long elapsed, boolean fixed, boolean smart) {
    return fixed ? Math.max(0, pos - 5000) : smart ? resume(pos, elapsed) : pos;
  }

  static int resume(int position, long pauseMs) {
    int back =
        pauseMs >= 3600000
            ? 15000
            : pauseMs >= 300000 ? 10000 : pauseMs >= 30000 ? 5000 : pauseMs >= 5000 ? 2000 : 0;
    return Math.max(0, position - back);
  }

  static float volume(long left) {
    return Math.min(1f, Math.max(0f, left / 15000f));
  }

  static boolean quiet(java.nio.ByteBuffer samples) {
    if (samples.remaining() < 2) return false;
    while (samples.remaining() >= 2) if (Math.abs((int) samples.getShort()) > 90) return false;
    return true;
  }

  static int skipTo(int now, int from, int end, int boundary) {
    int target = Math.min(end - 240, boundary - 180);
    return now >= from + 180 && end - from >= 1400 && target - now >= 550 ? target : now;
  }
}
