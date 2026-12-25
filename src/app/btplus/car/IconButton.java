package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** A round button that draws its own play, pause or skip sign. */
final class IconButton extends View {
    static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREVIOUS = 3;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int icon, circle, sign;

    IconButton(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
    }

    void set(int icon, String description, int circle, int sign) {
        this.icon = icon;
        this.circle = circle;
        this.sign = sign;
        setContentDescription(description);
        invalidate();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()), cx = getWidth() / 2f, cy = getHeight() / 2f;
        setAlpha(isEnabled() ? 1f : 0.35f);
        paint.setColor(circle);
        c.drawCircle(cx, cy, s / 2 * (isPressed() ? 0.92f : 1f), paint);
        if (isFocused() && !isInTouchMode()) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(s * 0.04f);
            paint.setColor(sign);
            c.drawCircle(cx, cy, s * 0.45f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        paint.setColor(sign);
        float r = s * 0.2f;
        if (icon == PAUSE) {
            c.drawRect(cx - r * 0.85f, cy - r, cx - r * 0.25f, cy + r, paint);
            c.drawRect(cx + r * 0.25f, cy - r, cx + r * 0.85f, cy + r, paint);
        } else if (icon == PLAY) {
            triangle(c, cx - r * 0.65f, cx + r * 1.05f, cy, r * 1.05f);
        } else {
            float d = icon == NEXT ? 1 : -1;
            triangle(c, cx - d * r, cx + d * r * 0.6f, cy, r);
            float a = cx + d * r * 0.65f, b = cx + d * r * 1.0f;
            c.drawRect(Math.min(a, b), cy - r, Math.max(a, b), cy + r, paint);
        }
    }

    private void triangle(Canvas c, float back, float tip, float cy, float half) {
        path.reset();
        path.moveTo(back, cy - half);
        path.lineTo(tip, cy);
        path.lineTo(back, cy + half);
        path.close();
        c.drawPath(path, paint);
    }
}
