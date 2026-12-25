package app.btplus.car;

import android.view.MotionEvent;
import android.view.View;

/** Lets a button give way a little under the finger. It never takes the touch for itself. */
final class Press implements View.OnTouchListener {
    private static final Press ONE = new Press();
    private static final float PRESSED = 0.96f;

    private Press() {}

    static <V extends View> V on(V v) {
        v.setOnTouchListener(ONE);
        return v;
    }

    @Override
    public boolean onTouch(View v, MotionEvent e) {
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN && v.isEnabled()) scale(v, PRESSED, 70);
        else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) scale(v, 1, 180);
        return false;
    }

    private static void scale(final View v, final float to, int ms) {
        final float from = v.getScaleX();
        if (from == to) return;
        // A short tap goes up again before it was all the way down.
        if (v.getTag(R.drawable.icon) instanceof Motion) ((Motion) v.getTag(R.drawable.icon)).cancel();
        v.setTag(R.drawable.icon, Motion.run(v, ms, new Motion.Step() {
            @Override
            public void at(float t) {
                v.setScaleX(from + (to - from) * t);
                v.setScaleY(from + (to - from) * t);
            }
        }));
    }
}
