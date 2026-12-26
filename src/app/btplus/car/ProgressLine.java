package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Shows how far the song is. Files can be dragged to another place, which shows as a knob. Songs
 * from the phone have one while Grim listens, or when the unit has a key for it (BtSeek).
 */
final class ProgressLine extends View {
    interface Seeker {
        /** The place that was let go of, from 0 to 1. */
        void onSeek(float part);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int track, fill, thick;
    private float part;
    private boolean dragging;
    private Seeker seeker;

    ProgressLine(Context c, int track, int fill, int thick) {
        super(c);
        this.track = track;
        this.fill = fill;
        this.thick = thick;
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void setSeeker(Seeker s) {
        boolean same = (s == null) == (seeker == null);
        seeker = s;
        if (same) return;
        dragging = false;
        invalidate();
    }

    void setPart(float p) {
        if (dragging) return;
        float now = Math.max(0, Math.min(1, p));
        // In a long song a second is less than a dot on the screen.
        boolean seen = Math.round(now * getWidth()) != Math.round(part * getWidth());
        part = now;
        if (seen) invalidate();
    }

    private float edge() { return thick * 1.6f; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (seeker == null || getWidth() <= 2 * edge()) return false;
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            return true;
        }
        if (what == MotionEvent.ACTION_DOWN) {
            dragging = true;
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (!dragging) return true;
        part = Math.max(0, Math.min(1, (e.getX() - edge()) / (getWidth() - 2 * edge())));
        invalidate();
        if (what == MotionEvent.ACTION_UP) {
            dragging = false;
            seeker.onSeek(part);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        // The line begins right under the words above it. Only the knob needs room at the ends.
        float y = getHeight() / 2f, from = thick / 2f, to = getWidth() - from, end = seeker == null ? from : edge(),
                at = end + (getWidth() - 2 * end) * part;
        paint.setStrokeWidth(thick);
        paint.setColor(track);
        c.drawLine(from, y, to, y, paint);
        paint.setColor(fill);
        if (part > 0) c.drawLine(from, y, at, y, paint);
        if (seeker != null) c.drawCircle(at, y, edge() * (dragging ? 1f : 0.85f), paint);
    }
}
