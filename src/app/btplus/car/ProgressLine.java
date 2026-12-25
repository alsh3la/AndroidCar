package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Shows how far the song is. The module takes no seek command, so it cannot be dragged. */
final class ProgressLine extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int track, fill;
    private float part;

    ProgressLine(Context c, int track, int fill) {
        super(c);
        this.track = track;
        this.fill = fill;
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void setPart(float p) {
        part = Math.max(0, Math.min(1, p));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float h = getHeight(), y = h / 2, from = y, to = getWidth() - y;
        paint.setStrokeWidth(h);
        paint.setColor(track);
        c.drawLine(from, y, to, y, paint);
        if (part > 0) {
            paint.setColor(fill);
            c.drawLine(from, y, from + (to - from) * part, y, paint);
        }
    }
}
