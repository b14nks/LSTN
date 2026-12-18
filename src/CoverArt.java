package local.lstn;

import android.content.Context;
import android.graphics.*;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import java.io.File;

/** Use small thumbnails for the library, retaining at most one full player cover. */
final class CoverArt {
  private final LruCache<String, Bitmap> thumbs =
      new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap image) {
          return image.getByteCount();
        }
      };
  private Bitmap large;
  private String loaded;

  void invalidate(Book b) {
    thumbs.remove(b.id);
    if (b.id.equals(loaded)) {
      loaded = null;
      large = null;
    }
  }

  View view(Context context, Book book, Look look, boolean small) {
    File file = book.art(context);
    Bitmap bitmap = null;
    if (!book.generated && file.exists()) {
      if (small) {
        bitmap = thumbs.get(book.id);
        if (bitmap == null) {
          BitmapFactory.Options opts = new BitmapFactory.Options();
          opts.inJustDecodeBounds = true;
          BitmapFactory.decodeFile(file.getPath(), opts);
          opts.inSampleSize = 1;
          while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 320)
            opts.inSampleSize *= 2;
          opts.inJustDecodeBounds = false;
          bitmap = BitmapFactory.decodeFile(file.getPath(), opts);
          if (bitmap != null) thumbs.put(book.id, bitmap);
        }
      } else {
        if (!book.id.equals(loaded)) {
          large = BitmapFactory.decodeFile(file.getPath());
          loaded = book.id;
        }
        bitmap = large;
      }
    }
    if (bitmap != null) {
      ImageView image = new ImageView(context);
      image.setScaleType(ImageView.ScaleType.FIT_CENTER);
      image.setImageBitmap(bitmap);
      return image;
    }
    return new Placeholder(context, look, book.name().hashCode());
  }

  // Draw a local, palette-aware cover for books without embedded artwork.
  private static final class Placeholder extends View {
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path wave = new Path();
    final Look look;
    final int seed;

    Placeholder(Context c, Look look, int seed) {
      super(c);
      this.look = look;
      this.seed = seed;
    }

    @Override
    protected void onDraw(Canvas canvas) {
      float scale = Math.min(getWidth() / 160f, getHeight() / 206f);
      canvas.save();
      canvas.translate((getWidth() - 160 * scale) / 2, (getHeight() - 206 * scale) / 2);
      canvas.scale(scale, scale);
      canvas.clipRect(0, 0, 160, 206);
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(look.panel);
      canvas.drawRect(0, 0, 160, 206, paint);
      int pattern = Math.floorMod(seed, 4);
      paint.setColor(pattern == 1 || pattern == 3 ? look.secondary : look.accent);
      float cx = 48 + Math.floorMod(seed, 65);
      if (pattern == 0 || pattern == 1) canvas.drawCircle(cx, 80, 39, paint);
      else if (pattern == 2) {
        canvas.save();
        canvas.rotate(45, cx, 84);
        canvas.drawRect(cx - 32, 52, cx + 32, 116, paint);
        canvas.restore();
      } else {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        for (int i = 0; i < 6; i++) canvas.drawCircle(cx, 90, 20 + i * 6, paint);
        paint.setStyle(Paint.Style.FILL);
      }
      paint.setColor(look.panel);
      canvas.drawRect(0, 96, 160, 206, paint);
      paint.setStrokeWidth(1.6f);
      for (int i = 0; i < 19; i++) {
        wave.reset();
        for (int x = -1; x <= 161; x += 2) {
          float y =
              (float)
                  (108
                      + 5 * i
                      + (7 + i * .3) * Math.sin(x * .046 + (seed & 7) + i * .19)
                      + 3 * Math.cos(x * .083 - i * .19));
          if (x == -1) wave.moveTo(x, y);
          else wave.lineTo(x, y);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(i % 5 == 0 ? look.accent : look.muted);
        canvas.drawPath(wave, paint);
      }
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(look.fg);
      paint.setTypeface(Typeface.MONOSPACE);
      paint.setTextSize(10);
      canvas.drawText("L S T N", 15, 22, paint);
      paint.setColor(look.bg);
      paint.setAlpha(55);
      canvas.drawRect(4, 0, 6, 206, paint);
      canvas.restore();
    }
  }
}
