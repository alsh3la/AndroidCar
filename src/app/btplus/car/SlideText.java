package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;

import android.widget.TextView;

/** One line of words. A name that is too long slides by once, slowly, and then rests again with its end cut off. */
final class SlideText extends TextView {
    private static final long BEFORE = 2500, AT_END = 1500, FRAME = 33;

    private String shown = "";
    private StaticLayout whole;
    private long start, way;
    private float over;

    SlideText(Context c) { super(c); }

    private final Runnable begin = new Runnable() {
        @Override
        public void run() {
            int room = getWidth() - getTotalPaddingLeft() - getTotalPaddingRight();
            float full = Layout.getDesiredWidth(getText(), getPaint());
            if (room <= 0 || full <= room || !isShown() || !Motion.on(getContext())) return;
            whole = new StaticLayout(getText(), getPaint(), (int) Math.ceil(full) + 1, Layout.Alignment.ALIGN_NORMAL, 1, 0, false);
            over = whole.getWidth() - room;
            // Slow enough to read: about one and a half letters' height each second.
            way = (long) (over / (getTextSize() * 1.6f) * 1000);
            start = SystemClock.uptimeMillis();
            invalidate();
        }
    };

    @Override
    protected void onTextChanged(CharSequence s, int a, int b, int c) {
        super.onTextChanged(s, a, b, c);
        // The first call comes from TextView itself, before this class is ready.
        if (begin == null || s.toString().equals(shown)) return;
        shown = s.toString();
        plan();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        plan();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(begin);
        whole = null;
        super.onDetachedFromWindow();
    }

    private void plan() {
        whole = null;
        removeCallbacks(begin);
        postDelayed(begin, BEFORE);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (whole == null) {
            super.onDraw(c);
            return;
        }
        long t = SystemClock.uptimeMillis() - start;
        if (t >= 2 * way + AT_END) {
            whole = null;
            super.onDraw(c);
            return;
        }
        float part = t < way ? (float) t / way : t < way + AT_END ? 1 : 1 - (float) (t - way - AT_END) / way;
        // Arabic begins at the right.
        boolean fromRight = whole.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT;
        c.save();
        c.clipRect(getTotalPaddingLeft(), 0, getWidth() - getTotalPaddingRight(), getHeight());
        c.translate(getTotalPaddingLeft() - over * (fromRight ? 1 - part : part), getTotalPaddingTop());
        getPaint().setColor(getCurrentTextColor());
        whole.draw(c);
        c.restore();
        postInvalidateDelayed(FRAME);
    }
}
