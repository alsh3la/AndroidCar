package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** A round button with a sign. It gives way a little under the finger. */
final class IconButton extends View {
    static final int PLAY = Signs.PLAY, PAUSE = Signs.PAUSE, NEXT = Signs.NEXT, PREVIOUS = Signs.PREVIOUS,
            SHUFFLE = Signs.SHUFFLE, REPEAT = Signs.REPEAT, REPEAT_ONE = Signs.REPEAT_ONE, HOME = Signs.HOME;

    private static final float PRESSED = 0.9f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int icon, circle, sign;
    private float part, scale = 1;
    private boolean pressed;
    private Motion motion, turn;
    /** Where the sign is between play, 0, and pause, 1. */
    private float paused;

    IconButton(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
    }

    IconButton(Context c, int icon, String description, int circle, int sign) {
        this(c);
        set(icon, description, circle, sign);
    }

    void set(int icon, String description, int circle, int sign) {
        boolean same = this.icon == icon && this.circle == circle && this.sign == sign && description.contentEquals(
                getContentDescription() == null ? "" : getContentDescription());
        if (same) return;
        turn(icon);
        this.icon = icon;
        this.circle = circle;
        this.sign = sign;
        setContentDescription(description);
        invalidate();
    }

    /** Play and pause turn into each other. */
    private void turn(int to) {
        if (to == icon) return;
        if (turn != null) turn.cancel();
        final float from = paused, end = to == PAUSE ? 1 : 0;
        if (icon != PLAY && icon != PAUSE || to != PLAY && to != PAUSE || getWidth() == 0) {
            paused = end;
            return;
        }
        turn = Motion.run(this, 180, new Motion.Step() {
            @Override
            public void at(float t) {
                paused = from + (end - from) * t;
                invalidate();
            }
        });
    }

    /** How much of the button its sign fills. */
    IconButton signPart(float p) {
        part = p;
        return this;
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        setAlpha(isEnabled() ? 1f : 0.35f);
        if (paint == null) return; // Called by View before this class is ready.
        if (pressed != isPressed()) {
            pressed = isPressed();
            if (motion != null) motion.cancel();
            final float from = scale, to = pressed ? PRESSED : 1;
            motion = Motion.run(this, pressed ? 70 : 180, new Motion.Step() {
                @Override
                public void at(float t) {
                    scale = from + (to - from) * t;
                    invalidate();
                }
            });
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) * scale, cx = getWidth() / 2f, cy = getHeight() / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(circle);
        c.drawCircle(cx, cy, s / 2, paint);
        if (pressed) {
            paint.setColor(0x26FFFFFF);
            c.drawCircle(cx, cy, s / 2, paint);
        }
        if (isFocused() && !isInTouchMode()) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(s * 0.04f);
            paint.setColor(sign);
            c.drawCircle(cx, cy, s * 0.46f, paint);
        }
        // Play and pause are the main button, so their signs are a little larger.
        float fill = part > 0 ? part : icon == PLAY || icon == PAUSE ? 0.62f : 0.52f;
        if (paused > 0 && paused < 1 && (icon == PLAY || icon == PAUSE)) Signs.playPause(c, paused, cx, cy, s * fill, sign, paint);
        else {
            // Back points the other way in Arabic.
            boolean turned = icon == Signs.BACK && getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            c.save();
            if (turned) c.scale(-1, 1, cx, cy);
            Signs.draw(c, icon, cx, cy, s * fill, sign, paint);
            c.restore();
        }
    }
}
