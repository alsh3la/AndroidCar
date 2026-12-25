package app.btplus.car;

import android.animation.ArgbEvaluator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

/** The color behind the pages. It melts from one cover's color into the next. */
final class Backdrop extends Drawable {
    private static final ArgbEvaluator MIX = new ArgbEvaluator();
    private final Paint paint = new Paint(Paint.DITHER_FLAG);
    private final int base;
    private int top, target;
    private Motion motion;

    private Backdrop(int base) {
        this.base = base;
        top = target = base;
    }

    /** Colors what lies behind a view. The theme's own color stands for no cover. */
    static void show(View v, int color) {
        if (!Theme.tints()) {
            if (!(v.getBackground() instanceof Backdrop) && v.getBackground() != null) return;
            v.setBackground(Theme.backdrop());
            return;
        }
        final Backdrop b;
        if (v.getBackground() instanceof Backdrop && ((Backdrop) v.getBackground()).base == Look.BACKGROUND) {
            b = (Backdrop) v.getBackground();
        } else {
            b = new Backdrop(Look.BACKGROUND);
            v.setBackground(b);
        }
        if (b.target == color) return;
        b.target = color;
        if (b.motion != null) b.motion.cancel();
        final int from = b.top, to = color;
        b.motion = Motion.run(v, 350, new Motion.Step() {
            @Override
            public void at(float t) {
                b.top = (Integer) MIX.evaluate(t, from, to);
                b.shade();
                b.invalidateSelf();
            }
        });
    }

    private void shade() {
        paint.setShader(new LinearGradient(0, 0, getBounds().width(), getBounds().height(), top, base, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onBoundsChange(android.graphics.Rect r) { shade(); }

    @Override
    public void draw(Canvas c) {
        if (paint.getShader() == null) shade();
        c.drawRect(getBounds(), paint);
    }

    @Override
    public void setAlpha(int a) {}

    @Override
    public void setColorFilter(ColorFilter f) {}

    @Override
    public int getOpacity() { return PixelFormat.OPAQUE; }
}
