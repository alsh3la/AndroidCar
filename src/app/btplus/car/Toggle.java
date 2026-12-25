package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** An on and off switch. The screen decides what a tap does and then says how it stands. */
final class Toggle extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int accent;
    private boolean on, known;
    private float knob;
    private Motion motion;

    Toggle(Context c, int accent) {
        super(c);
        this.accent = accent;
        setClickable(true);
        setFocusable(true);
    }

    void show(boolean now, String description) {
        setContentDescription(description);
        if (known && on == now) return;
        on = now;
        if (motion != null) motion.cancel();
        final float from = knob, to = now ? 1 : 0;
        if (!known) {
            known = true;
            knob = to;
            invalidate();
            return;
        }
        motion = Motion.run(this, 160, new Motion.Step() {
            @Override
            public void at(float t) {
                knob = from + (to - from) * t;
                invalidate();
            }
        });
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setCheckable(true);
        i.setChecked(on);
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        // The touch area is taller than what shows.
        float h = Math.min(getHeight(), getWidth() * 0.56f), w = h / 0.56f, r = h / 2;
        float left = (getWidth() - w) / 2, top = (getHeight() - h) / 2, cy = getHeight() / 2f;
        float at = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 1 - knob : knob;
        paint.setColor(Look.RAISED);
        c.drawRoundRect(left, top, left + w, top + h, r, r, paint);
        paint.setColor(accent);
        paint.setAlpha(Math.round(255 * knob));
        c.drawRoundRect(left, top, left + w, top + h, r, r, paint);
        paint.setAlpha(255);
        paint.setColor(knob > 0.5f ? Look.ON_ACCENT : Look.SOFT);
        c.drawCircle(left + r + (w - h) * at, cy, r * (isPressed() ? 0.66f : 0.74f), paint);
        if (isFocused() && !isInTouchMode()) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(h * 0.06f);
            paint.setColor(Look.TEXT);
            c.drawRoundRect(left, top, left + w, top + h, r, r, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
