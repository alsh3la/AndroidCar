package app.btplus.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Stands in for the cover, which the module does not send: a record coloured by the song. */
final class ArtView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int sleeve, label;

    ArtView(Context c) {
        super(c);
        setSong(null, Color.GRAY);
    }

    void setSong(String song, int accent) {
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
