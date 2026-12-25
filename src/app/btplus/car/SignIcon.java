package app.btplus.car;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** The icon of a shortcut: one sign on a colored square, next to the icons of real apps. */
final class SignIcon extends Drawable {
    private final String sign;
    private final int color;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    SignIcon(String sign, int color) {
        this.sign = sign;
        this.color = color;
        paint.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    public void draw(Canvas c) {
        box.set(getBounds());
        float s = Math.min(box.width(), box.height());
        paint.setColor(color);
        c.drawRoundRect(box, s * 0.26f, s * 0.26f, paint);
        paint.setColor(Look.ON_ACCENT);
        paint.setTextSize(s * 0.56f);
        c.drawText(sign, box.centerX(), box.centerY() - (paint.ascent() + paint.descent()) / 2, paint);
    }

    @Override
    public int getIntrinsicWidth() { return 96; }

    @Override
    public int getIntrinsicHeight() { return 96; }

    @Override
    public void setAlpha(int a) {}

    @Override
    public void setColorFilter(ColorFilter f) {}

    @Override
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
