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

/** An incoming call: a picture of the caller fills the screen, with the name and two keys on it. */
final class CallerPhoto extends FrameLayout {
    private final String shown;

    /** The view for the call that rings now, or null when none does. Without a picture it draws one itself. */
    static CallerPhoto of(Context c, BtLink bt) { return wanted(bt) ? new CallerPhoto(c, bt) : null; }

    static boolean wanted(BtLink bt) { return bt.call() == BtLink.INCOMING && bt.secondCaller() == null; }

    /** True while this view still shows the call as it is. */
    boolean fits(BtLink bt) { return wanted(bt) && shown.equals(key(bt)); }

    private static String key(BtLink bt) {
        BtLink.Person p = bt.caller();
        return (p == null ? "" : p.name + "\n" + p.number + "\n" + Faces.version()) + bt.answering() + bt.ending();
    }

    /** Some phones send a word or a row of zeros instead of a hidden number. */
    private static boolean hidden(BtLink.Person p) {
        return p == null || p.number == null || !p.number.matches(".*[1-9*#].*");
    }

    private CallerPhoto(Context c, final BtLink bt) {
        super(c);
        BtLink.Person p = bt.caller();
        shown = key(bt);
        Bitmap picture = p == null ? null : Faces.big(c, p.number);
        boolean named = p != null && p.name != null && !p.name.trim().isEmpty() && !p.name.equals(p.number);
        boolean secret = !named && hidden(p);
        setLayoutDirection(Words.arabic() ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        // Nothing under it may be touched by mistake.
        setClickable(true);
        addView(picture != null ? new Picture(c, picture) : new Drawn(c, named ? p.name : null, secret), new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        Look look = new Look(c);
        LinearLayout side = look.column();
        side.setGravity(Gravity.CENTER);
        TextView state = look.text(CallsPage.stateText(bt), 26, 0xE6FFFFFF, false);
        Look.center(state);
        side.addView(state, look.wide(0));
        // An unknown number is what the driver has to recognize, so it takes the place of the name.
        String title = named ? p.name : secret ? Words.of("Private number") : p.number;
        TextView who = look.text(title, named || secret ? 52 : 46, 0xFFFFFFFF, true);
        who.setMaxLines(2);
        who.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (!named && !secret) {
            who.setTextDirection(TEXT_DIRECTION_LTR);
            who.setMaxLines(1);
            float most = look.px(430), wide = who.getPaint().measureText(title);
            if (wide > most) who.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, who.getTextSize() * most / wide);
        }
        Look.center(who);
        side.addView(who, look.wide(8));
        String country = secret ? null : Countries.of(p.number);
        String under = named ? hidden(p) ? null : p.number : secret ? null : Words.of("Not in your contacts");
        if (under != null) {
            TextView n = look.text(under, 24, 0xCCFFFFFF, false);
            if (named) n.setTextDirection(TEXT_DIRECTION_LTR);
            Look.center(n);
            side.addView(n, look.wide(6));
        }
        if (country != null && !named) {
            TextView n = look.text(country, 24, 0xE6FFFFFF, true);
            Look.center(n);
            side.addView(n, look.wide(4));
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

    /** For a caller without a picture: the first letters of the name, or a figure, in rings that spread like a ringing phone. */
    private static final class Drawn extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String letters;
        private final int color;

        Drawn(Context c, String name, boolean secret) {
            super(c);
            letters = secret ? "?" : Avatar.letters(name);
            color = secret ? 0xFF5A4A78 : letters.isEmpty() ? 0xFF3F5F86 : Avatar.color(name);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h);
            boolean right = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float x = right ? w - s * 0.47f : s * 0.47f, y = h / 2;
            c.drawColor(0xFF0B0F15);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new android.graphics.RadialGradient(x, y, w * 0.8f, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            for (int i = 3; i > 0; i--) {
                paint.setColor(0x14FFFFFF);
                c.drawCircle(x, y, s * (0.24f + 0.075f * i), paint);
            }
            paint.setColor(0xFFF4F6FA);
            c.drawCircle(x, y, s * 0.24f, paint);
            int dark = 0xFF000000 | (color >> 1 & 0x7F7F7F);
            if (letters.isEmpty()) {
                Signs.draw(c, Signs.PERSON, x, y, s * 0.27f, dark, paint);
                return;
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(dark);
            paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(s * 0.21f);
            c.drawText(letters, x, y - (paint.ascent() + paint.descent()) / 2, paint);
        }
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
