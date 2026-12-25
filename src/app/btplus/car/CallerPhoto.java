package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** An incoming call from somebody with a picture: it fills the screen, with the name and two keys on it. */
final class CallerPhoto extends FrameLayout {
    private final String number;

    /** The view for the call that rings now, or null when it needs none. */
    static CallerPhoto of(Context c, BtLink bt) {
        if (!wanted(c, bt)) return null;
        Bitmap b = Faces.big(c, bt.caller().number);
        return b == null ? null : new CallerPhoto(c, bt, b);
    }

    private static boolean wanted(Context c, BtLink bt) {
        BtLink.Person p = bt.caller();
        return bt.call() == BtLink.INCOMING && bt.secondCaller() == null && p != null && p.number != null && Faces.has(c, p.number);
    }

    /** True while this view still shows the call as it is. */
    boolean fits(BtLink bt) { return wanted(getContext(), bt) && number.equals(bt.caller().number); }

    private CallerPhoto(Context c, final BtLink bt, Bitmap picture) {
        super(c);
        BtLink.Person p = bt.caller();
        number = p.number;
        setLayoutDirection(Words.arabic() ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        // Nothing under it may be touched by mistake.
        setClickable(true);
        addView(new Picture(c, picture), new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        Look look = new Look(c);
        LinearLayout side = look.column();
        side.setGravity(Gravity.CENTER);
        TextView state = look.text(CallsPage.stateText(bt), 26, 0xE6FFFFFF, false);
        Look.center(state);
        side.addView(state, look.wide(0));
        TextView who = look.text(p.label(), 52, 0xFFFFFFFF, true);
        who.setMaxLines(2);
        who.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Look.center(who);
        side.addView(who, look.wide(8));
        if (p.name != null) {
            TextView n = look.text(p.number, 24, 0xCCFFFFFF, false);
            n.setTextDirection(TEXT_DIRECTION_LTR);
            Look.center(n);
            side.addView(n, look.wide(6));
        }
        for (int i = 0; i < side.getChildCount(); i++) {
            ((TextView) side.getChildAt(i)).setShadowLayer(look.px(6), 0, look.px(1), 0xB0000000);
        }
        LinearLayout keys = look.row();
        keys.setGravity(Gravity.CENTER_HORIZONTAL);
        keys.addView(CallsPage.callKey(look, Signs.HANG_UP, "Decline", Look.HANG_UP, Look.ON_ACCENT, 124, new OnClickListener() {
            @Override
            public void onClick(View v) { bt.hangUp(); }
        }), look.at(look.px(200), Look.WRAP, 0, 0, 0));
        keys.addView(CallsPage.callKey(look, Signs.PHONE, "Answer", Look.ANSWER, Look.ON_ACCENT, 124, new OnClickListener() {
            @Override
            public void onClick(View v) { bt.answer(); }
        }), look.at(look.px(200), Look.WRAP, 0, 0, 0));
        side.addView(keys, look.wide(44));
        LayoutParams at = new LayoutParams(look.px(440), LayoutParams.MATCH_PARENT, Gravity.END);
        at.setMarginEnd(look.px(20));
        addView(side, at);
    }

    /** The whole picture at the start of the screen. The rest is filled with its colors, so no face is cut off. */
    private static final class Picture extends View {
        private final Bitmap sharp, soft;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG), fade = new Paint();
        private final Rect from = new Rect();
        private final RectF to = new RectF();

        Picture(Context c, Bitmap b) {
            super(c);
            sharp = b;
            // A few pixels, stretched, look like a strong blur and cost nothing.
            soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, 48, 48, true), 3, 3, true);
            fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            boolean right = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float size = Math.min(w, h);
            to.set(right ? w - size : 0, 0, right ? w : size, h);
            fade.setShader(new LinearGradient(right ? to.right : to.left, 0, right ? to.left : to.right, 0,
                    new int[]{0xFF000000, 0xFF000000, 0}, new float[]{0, 0.72f, 1}, Shader.TileMode.CLAMP));
            // The middle, when it isn't a square.
            float s = Math.min(sharp.getWidth() / to.width(), sharp.getHeight() / to.height());
            int cutW = Math.round(to.width() * s), cutH = Math.round(to.height() * s);
            from.set((sharp.getWidth() - cutW) / 2, (sharp.getHeight() - cutH) / 2, (sharp.getWidth() + cutW) / 2, (sharp.getHeight() + cutH) / 2);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawBitmap(soft, null, new RectF(0, 0, getWidth(), getHeight()), paint);
            c.drawColor(0x80000000);
            int layer = c.saveLayer(to, null, Canvas.ALL_SAVE_FLAG);
            c.drawBitmap(sharp, from, to, paint);
            c.drawRect(to, fade);
            c.restoreToCount(layer);
        }
    }
}
