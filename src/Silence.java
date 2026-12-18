package local.lstn;

import android.media.*;
import java.io.File;
import java.nio.*;
import java.util.concurrent.*;

// Decode only a short distance ahead. The platform player still owns playback and timestamps.
final class Silence {
  private static final class Span {
    final int start, end;

    Span(int a, int b) {
      start = a;
      end = b;
    }
  }

  private final ConcurrentLinkedQueue<Span> gaps = new ConcurrentLinkedQueue<>();
  private volatile int cursor;
  private final Thread worker;

  Silence(File file, int pos, Runnable unsupported) {
    cursor = pos;
    worker =
        new Thread(
            () -> {
              android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
              try {
                scan(file, pos);
              } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
              } catch (Exception bad) {
                if (!Thread.currentThread().isInterrupted()) unsupported.run();
              }
            },
            "LSTN local audio analysis");
    worker.start();
  }

  void stop() {
    worker.interrupt();
  }

  int target(int now, int limit) {
    cursor = now;
    Span span;
    while ((span = gaps.peek()) != null) {
      if (span.end <= now) {
        gaps.poll();
        continue;
      }
      return Listening.skipTo(now, span.start, span.end, limit);
    }
    return now;
  }

  private void scan(File file, int pos) throws Exception {
    MediaExtractor ex = new MediaExtractor();
    MediaCodec decoder = null;
    try {
      ex.setDataSource(file.getPath());
      MediaFormat format = null;
      for (int i = 0; i < ex.getTrackCount(); i++) {
        MediaFormat f = ex.getTrackFormat(i);
        if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
          format = f;
          ex.selectTrack(i);
          break;
        }
      }
      if (format == null) throw new java.io.IOException();
      ex.seekTo(pos * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
      boolean raw = "audio/raw".equals(format.getString(MediaFormat.KEY_MIME));
      if (!raw) {
        decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
        decoder.configure(format, null, null, 0);
        decoder.start();
      }
      ByteBuffer pcm = raw ? ByteBuffer.allocateDirect(1048576) : null;
      MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
      int start = -1, end = pos;
      boolean sent = false;
      while (!Thread.currentThread().isInterrupted()) {
        while (end > cursor + 16000) Thread.sleep(250);
        int index = -1;
        long time;
        boolean last = false;
        if (raw) {
          pcm.clear();
          int count = ex.readSampleData(pcm, 0);
          if (count < 0) break;
          time = ex.getSampleTime();
          pcm.position(0).limit(count);
          ex.advance();
        } else {
          if (!sent) {
            int input = decoder.dequeueInputBuffer(5000);
            if (input >= 0) {
              int count = ex.readSampleData(decoder.getInputBuffer(input), 0);
              sent = count < 0;
              decoder.queueInputBuffer(
                  input,
                  0,
                  Math.max(0, count),
                  sent ? 0 : ex.getSampleTime(),
                  sent ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
              if (!sent) ex.advance();
            }
          }
          index = decoder.dequeueOutputBuffer(info, 5000);
          if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = decoder.getOutputFormat();
          if (index < 0) continue;
          last = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
          if (info.size == 0) {
            decoder.releaseOutputBuffer(index, false);
            if (last) break;
            continue;
          }
          pcm = decoder.getOutputBuffer(index);
          time = info.presentationTimeUs;
        }
        if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)
            && format.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT)
          throw new java.io.IOException();
        int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
            frame = 2 * format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        if (frame <= 0 || rate <= 0) throw new java.io.IOException();
        pcm.order(ByteOrder.LITTLE_ENDIAN);
        int first = pcm.position(), max = pcm.limit();
        while (pcm.position() + frame <= max) {
          int at = (int) (time / 1000 + (pcm.position() - first) * 1000L / frame / rate);
          int next = Math.min(max, pcm.position() + frame * Math.max(1, rate / 50));
          pcm.limit(next);
          boolean quiet = Listening.quiet(pcm);
          pcm.limit(max);
          pcm.position(next);
          if (at > end + 100) start = -1;
          end = (int) (time / 1000 + (next - first) * 1000L / frame / rate);
          if (quiet) {
            if (start < 0) start = at;
            if (end - start >= 6000) {
              gaps.add(new Span(start, end));
              start = end;
            }
          } else if (start >= 0) {
            if (at - start >= 1400) gaps.add(new Span(start, at));
            start = -1;
          }
        }
        if (index >= 0) decoder.releaseOutputBuffer(index, false);
        if (last) break;
      }
      if (start >= 0 && end - start >= 1400) gaps.add(new Span(start, end));
    } finally {
      try {
        if (decoder != null) decoder.release();
      } finally {
        ex.release();
      }
    }
  }
}
