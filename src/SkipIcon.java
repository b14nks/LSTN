package local.lstn;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Mirror only the arrow so the number stays readable. */
final class SkipIcon extends Drawable {
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final boolean forward;

  final int seconds;

  SkipIcon(int color, boolean forward, int seconds) {
    this.seconds = seconds;
    this.forward = forward;
    paint.setColor(color);
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    paint.setTextAlign(Paint.Align.CENTER);
    paint.setTextSize(14);
  }

  @Override
  public void draw(Canvas canvas) {
    Rect r = getBounds();
    canvas.save();
    canvas.translate(r.left, r.top);
    canvas.scale(r.width() / 40f, r.height() / 40f);
    canvas.save();
    if (forward) canvas.scale(-1, 1, 20, 20);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(2.2f);
    canvas.drawArc(5, 6, 35, 36, -105, 323, false, paint);
    canvas.drawLine(16, 6.5f, 21, 2, paint);
    canvas.drawLine(16, 6.5f, 21, 11, paint);
    canvas.restore();
    paint.setStyle(Paint.Style.FILL);
    canvas.drawText("" + seconds, 20, 27, paint);
    canvas.restore();
  }

  @Override
  public void setAlpha(int alpha) {
    paint.setAlpha(alpha);
  }

  @Override
  public void setColorFilter(ColorFilter filter) {
    paint.setColorFilter(filter);
  }

  @Override
  public int getOpacity() {
    return PixelFormat.TRANSLUCENT;
  }
}
