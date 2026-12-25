package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** A person as a colored circle with the first letters of the name. The color stays with the name. */
final class Avatar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String letters = "";
    private int circle = Look.RAISED, sign = Signs.PERSON;

    Avatar(Context c) {
        super(c);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Null, or a name without letters, shows the sign of a person. */
    void show(String name) {
        letters = letters(name);
        circle = letters.isEmpty() ? Look.RAISED
                : Color.HSVToColor(new float[]{(name.hashCode() & 0x7fffffff) % 360, 0.45f, 0.55f});
        sign = Signs.PERSON;
        invalidate();
    }

    void showSign(int which, int color) {
        letters = "";
        circle = color;
        sign = which;
        invalidate();
    }

    /** Two letters for a Latin name. One for others: two Arabic letters would join into a word. */
    static String letters(String name) {
        if (name == null) return "";
        StringBuilder out = new StringBuilder();
        for (String word : name.trim().split("\\s+")) {
            int i = 0;
            while (i < word.length() && !Character.isLetter(word.codePointAt(i))) i += Character.charCount(word.codePointAt(i));
            if (i >= word.length()) continue;
            int first = word.codePointAt(i);
            out.appendCodePoint(Character.toUpperCase(first));
            if (first >= 0x250 || out.length() >= 2) break;
        }
        return out.toString();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()), cx = getWidth() / 2f, cy = getHeight() / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(circle);
        c.drawCircle(cx, cy, s / 2, paint);
        if (letters.isEmpty()) {
            Signs.draw(c, sign, cx, cy, s * 0.56f, Look.TEXT, paint);
            return;
        }
        paint.setColor(0xFFFFFFFF);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(s * 0.4f);
        c.drawText(letters, cx, cy - (paint.ascent() + paint.descent()) / 2, paint);
    }
}
