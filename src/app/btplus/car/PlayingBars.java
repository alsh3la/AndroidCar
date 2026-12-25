package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Three small bars beside the song that plays. They move while it does, about ten times a second. */
final class PlayingBars extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean moving;

    PlayingBars(Context c, int color) {
        super(c);
        paint.setColor(color);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void move(boolean on) {
        if (moving == on) return;
        moving = on;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), thick = w * 0.18f;
        boolean on = moving && Motion.on(getContext());
        double t = on ? SystemClock.uptimeMillis() / 1000.0 : 0;
        paint.setStrokeWidth(thick);
        for (int i = 0; i < 3; i++) {
            float high = on ? 0.55f + 0.35f * (float) Math.sin(t * (6 + i * 1.7) + i * 2) : i == 1 ? 0.8f : 0.45f;
            float x = w / 2 + (i - 1) * w * 0.32f;
            c.drawLine(x, h - thick, x, h - thick - (h - 2 * thick) * high, paint);
        }
        if (on) postInvalidateDelayed(100);
    }
}
