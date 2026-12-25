package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** A round button that draws its own play, pause or skip sign. */
final class IconButton extends View {
    static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREVIOUS = 3, SHUFFLE = 4, REPEAT = 5, REPEAT_ONE = 6, HOME = 7;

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
        } else if (icon == HOME) {
            path.reset();
            path.moveTo(cx, cy - r * 1.15f);
            path.lineTo(cx + r * 1.25f, cy);
            path.lineTo(cx + r * 0.85f, cy);
            path.lineTo(cx + r * 0.85f, cy + r);
            path.lineTo(cx + r * 0.25f, cy + r);
            path.lineTo(cx + r * 0.25f, cy + r * 0.3f);
            path.lineTo(cx - r * 0.25f, cy + r * 0.3f);
            path.lineTo(cx - r * 0.25f, cy + r);
            path.lineTo(cx - r * 0.85f, cy + r);
            path.lineTo(cx - r * 0.85f, cy);
            path.lineTo(cx - r * 1.25f, cy);
            path.close();
            c.drawPath(path, paint);
        } else if (icon == SHUFFLE) {
            stroke(s);
            path.reset();
            for (int d = -1; d <= 1; d += 2) {
                path.moveTo(cx - r * 1.2f, cy + d * r * 0.7f);
                path.cubicTo(cx, cy + d * r * 0.7f, cx, cy - d * r * 0.7f, cx + r * 0.7f, cy - d * r * 0.7f);
            }
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            triangle(c, cx + r * 0.7f, cx + r * 1.4f, cy - r * 0.7f, r * 0.5f);
            triangle(c, cx + r * 0.7f, cx + r * 1.4f, cy + r * 0.7f, r * 0.5f);
        } else if (icon == REPEAT || icon == REPEAT_ONE) {
            stroke(s);
            path.reset();
            path.addRoundRect(cx - r * 1.2f, cy - r * 0.8f, cx + r * 1.2f, cy + r * 0.8f, r * 0.6f, r * 0.6f, Path.Direction.CW);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            triangle(c, cx - r * 0.1f, cx + r * 0.65f, cy - r * 0.8f, r * 0.55f);
            if (icon == REPEAT_ONE) c.drawRect(cx - r * 0.1f, cy - r * 0.1f, cx + r * 0.12f, cy + r * 0.5f, paint);
        } else {
            float d = icon == NEXT ? 1 : -1;
            triangle(c, cx - d * r, cx + d * r * 0.6f, cy, r);
            float a = cx + d * r * 0.65f, b = cx + d * r * 1.0f;
            c.drawRect(Math.min(a, b), cy - r, Math.max(a, b), cy + r, paint);
        }
    }

    private void stroke(float s) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(s * 0.045f);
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
