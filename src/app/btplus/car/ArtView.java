package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** The cover of a song, or a record coloured by the song when there is none. */
final class ArtView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int sleeve, label;
    private Bitmap cover;
    /** What showed before, while it fades into what shows now. */
    private Bitmap before;
    private int sleeveBefore, labelBefore;
    private float mix = 1;
    private boolean still;
    private Motion motion;
    private View tinted;

    ArtView(Context c) {
        super(c);
        setSong(null, Color.GRAY);
    }

    void setCover(Bitmap b) {
        if (b == cover) return;
        if (b != null) fade(220);
        cover = b;
        invalidate();
        if (b != null) paintBackground(main(b));
    }

    /** Colors a background to match the cover, from now on. */
    void tint(View background) { tinted = background; }

    /** The same cover in another size: takes its place without a fade. */
    void replaceCover(Bitmap b) {
        cover = b;
        invalidate();
    }

    /** For rows of a list, which change their song while they scroll. */
    ArtView still() {
        still = true;
        return this;
    }

    /** How round the corners are, as a part of the size. */
    private static final float ROUND = 0.06f;

    private void fade(int ms) {
        if (still) return;
        if (motion != null) motion.cancel();
        before = cover;
        sleeveBefore = sleeve;
        labelBefore = label;
        mix = 0;
        motion = Motion.run(this, ms, new Motion.Step() {
            @Override
            public void at(float t) {
                mix = t;
                if (t >= 1) before = null;
                invalidate();
            }
        });
    }

    private void paintBackground(int color) {
        if (tinted == null) return;
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        // Dark enough for white words on any cover.
        hsv[1] = Math.min(hsv[1], 0.7f);
        hsv[2] = 0.30f;
        Backdrop.show(tinted, Color.HSVToColor(hsv));
    }

    /** The color that stands out in a picture: an average in which vivid spots count for more. */
    private static int main(Bitmap b) {
        Bitmap small = Bitmap.createScaledBitmap(b, 16, 16, true);
        float red = 0, green = 0, blue = 0, all = 0;
        float[] hsv = new float[3];
        for (int i = 0; i < 256; i++) {
            int p = small.getPixel(i % 16, i / 16);
            Color.colorToHSV(p, hsv);
            float weight = 0.02f + hsv[1] * hsv[1] * hsv[2];
            red += Color.red(p) * weight;
            green += Color.green(p) * weight;
            blue += Color.blue(p) * weight;
            all += weight;
        }
        return Color.rgb((int) (red / all), (int) (green / all), (int) (blue / all));
    }

    /** Shows the record for a song, until its cover is set. */
    void setSong(String song, int accent) {
        if (cover != null) fade(220);
        cover = null;
        if (song == null) {
            sleeve = 0xFF1A2028;
            label = 0xFF3A444F;
        } else {
            float hue = (song.hashCode() & 0x7fffffff) % 360;
            sleeve = Color.HSVToColor(new float[]{hue, 0.55f, 0.42f});
            label = accent;
        }
        invalidate();
        if (song == null) {
            if (tinted != null) Backdrop.show(tinted, Look.BACKGROUND);
        } else {
            paintBackground(sleeve);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight());
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        box.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
        if (mix < 1) {
            draw(c, before, sleeveBefore, labelBefore, s, cx, cy);
            c.saveLayerAlpha(box, Math.round(255 * mix), Canvas.ALL_SAVE_FLAG);
        }
        draw(c, cover, sleeve, label, s, cx, cy);
        if (mix < 1) c.restore();
        // A thin light edge lifts dark covers off the background.
        float line = Math.max(1, s * 0.004f);
        box.inset(line / 2, line / 2);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(line);
        paint.setColor(0x26FFFFFF);
        c.drawRoundRect(box, s * ROUND, s * ROUND, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void draw(Canvas c, Bitmap cover, int sleeve, int label, float s, float cx, float cy) {
        if (cover != null) {
            // Fills the square and cuts off what sticks out, so no cover is stretched.
            float k = s / Math.min(cover.getWidth(), cover.getHeight());
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate(cx - cover.getWidth() * k / 2, cy - cover.getHeight() * k / 2);
            BitmapShader shader = new BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setLocalMatrix(m);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFFFFF);
            paint.setFilterBitmap(true);
            paint.setShader(shader);
            c.drawRoundRect(box, s * ROUND, s * ROUND, paint);
            paint.setShader(null);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(sleeve);
        c.drawRoundRect(box, s * ROUND, s * ROUND, paint);
        paint.setColor(0xFF0B0E12);
        c.drawCircle(cx, cy, s * 0.41f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, s * 0.004f));
        paint.setColor(0xFF232A32);
        for (int i = 0; i < 6; i++) c.drawCircle(cx, cy, s * (0.19f + i * 0.036f), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(label);
        c.drawCircle(cx, cy, s * 0.135f, paint);
        paint.setColor(sleeve);
        c.drawCircle(cx, cy, s * 0.02f, paint);
    }
}
