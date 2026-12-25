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

    ArtView(Context c) {
        super(c);
        setSong(null, Color.GRAY);
    }

    void setCover(Bitmap b) {
        cover = b;
        invalidate();
    }

    /** Shows the record for a song, until its cover is set. */
    void setSong(String song, int accent) {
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
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight());
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        box.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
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
            c.drawRoundRect(box, s * 0.04f, s * 0.04f, paint);
            paint.setShader(null);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(sleeve);
        c.drawRoundRect(box, s * 0.04f, s * 0.04f, paint);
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
