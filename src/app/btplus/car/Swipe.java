package app.btplus.car;

import android.view.MotionEvent;
import android.view.View;

/** Changes the song when a finger slides over the cover. A tap still does what it did. */
final class Swipe implements View.OnTouchListener {
    private final View previous, next;
    private float x, y;

    private Swipe(View previous, View next) {
        this.previous = previous;
        this.next = next;
    }

    /** Sliding does the same as pressing the keys. */
    static void on(View cover, View previous, View next) { cover.setOnTouchListener(new Swipe(previous, next)); }

    @Override
    public boolean onTouch(View v, MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            x = e.getX();
            y = e.getY();
        } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            float dx = e.getX() - x, dy = e.getY() - y;
            if (Math.abs(dx) < v.getWidth() / 5f || Math.abs(dx) < 1.5f * Math.abs(dy)) return false;
            // Ends the press, so that it doesn't count as a tap too.
            MotionEvent end = MotionEvent.obtain(e);
            end.setAction(MotionEvent.ACTION_CANCEL);
            v.onTouchEvent(end);
            end.recycle();
            (dx < 0 ? next : previous).performClick();
            return true;
        }
        return false;
    }
}
