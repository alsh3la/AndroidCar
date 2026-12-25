package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

/** A row of words with a pill behind the chosen one, which slides to the next choice. */
final class TabBar extends LinearLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private float left, right;
    private View chosen;
    private boolean placed;
    private Motion motion;

    TabBar(Context c, int color, float radius) {
        super(c);
        this.radius = radius;
        paint.setColor(color);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
    }

    /** Null when none of them is open. */
    void choose(View v) {
        boolean first = chosen == null;
        chosen = v;
        if (motion != null) motion.cancel();
        if (v == null || first || !placed || isLayoutRequested()) {
            settle();
            return;
        }
        final float l = left, r = right;
        motion = Motion.run(this, 220, new Motion.Step() {
            @Override
            public void at(float t) {
                left = l + (chosen.getLeft() - l) * t;
                right = r + (chosen.getRight() - r) * t;
                invalidate();
            }
        });
    }

    private void settle() {
        if (chosen != null) {
            left = chosen.getLeft();
            right = chosen.getRight();
        }
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        placed = true;
        if (motion != null) motion.cancel();
        settle();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (chosen == null) return;
        c.drawRoundRect(left, chosen.getTop(), right, chosen.getBottom(), radius, radius, paint);
    }
}
