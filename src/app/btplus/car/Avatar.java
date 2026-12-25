package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** A person as a colored circle with the first letters of the name. The color stays with the name. */
final class Avatar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String letters = "";
    private Bitmap picture;
    private int circle = Look.RAISED, sign = Signs.PERSON;

    Avatar(Context c) {
        super(c);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The picture that the phone sent for this person, or else the letters. */
    void show(BtLink.Person p) {
        show(p == null ? null : p.name);
        picture = p == null ? null : Faces.small(getContext(), p.number);
    }

    /** Null, or a name without letters, shows the sign of a person. */
    void show(String name) {
        picture = null;
        letters = letters(name);
        circle = letters.isEmpty() ? Look.RAISED
                : color(name);
        sign = Signs.PERSON;
        invalidate();
    }

    static int color(String name) { return Color.HSVToColor(new float[]{(name.hashCode() & 0x7fffffff) % 360, 0.45f, 0.55f}); }

    void showSign(int which, int color) {
        picture = null;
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
        if (picture != null) {
            float k = s / Math.min(picture.getWidth(), picture.getHeight());
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate(cx - picture.getWidth() * k / 2, cy - picture.getHeight() * k / 2);
            BitmapShader b = new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            b.setLocalMatrix(m);
            paint.setColor(0xFFFFFFFF);
            paint.setShader(b);
            c.drawCircle(cx, cy, s / 2, paint);
            paint.setShader(null);
            return;
        }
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
