package app.btplus.car;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** The app's own signs, all drawn with the same round pen on a square of 24 by 24. */
final class Signs {
    static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREVIOUS = 3, SHUFFLE = 4, REPEAT = 5, REPEAT_ONE = 6, HOME = 7,
            PHONE = 8, HANG_UP = 9, CLOSE = 10, STAR = 11, STAR_EMPTY = 12, DELETE = 13, MUTE = 14, SOUND = 15,
            SEARCH = 16, PIN = 17, WORK = 18, GRID = 19, BACK = 20, VIDEO = 21, MOON = 22, WIFI = 23, KEYPAD = 24,
            WHEEL = 25, NOTE = 26, LYRICS = 27, PERSON = 28, DEVICE = 29, SMALLER = 30, COVER = 31, GO = 32,
            MISSED = 33, RECEIVED = 34, OUTGOING = 35, SONGS = 36, SLIDERS = 37, FOLDER = 38, CLOCK = 39, STORE = 40, START = 41, HELP = 42;

    private static final Path path = new Path();
    private static final RectF box = new RectF();

    private Signs() {}

    /** Draws a sign in a square around a middle. Main thread only. */
    static void draw(Canvas c, int sign, float cx, float cy, float size, int color, Paint p) {
        c.save();
        c.translate(cx - size / 2, cy - size / 2);
        c.scale(size / 24, size / 24);
        p.setShader(null);
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        path.reset();
        sign(c, sign, p);
        c.restore();
        p.setStyle(Paint.Style.FILL);
    }

    /** Between play at 0 and pause at 1: the triangle parts into two bars. */
    static void playPause(Canvas c, float t, float cx, float cy, float size, int color, Paint p) {
        c.save();
        c.translate(cx - size / 2, cy - size / 2);
        c.scale(size / 24, size / 24);
        p.setColor(color);
        p.setStrokeJoin(Paint.Join.ROUND);
        for (int half = 0; half < 2; half++) {
            path.reset();
            shape(c, p, mix(PLAYS[half], PAUSES[half], t));
        }
        c.restore();
        p.setStyle(Paint.Style.FILL);
    }

    private static final float[][] PLAYS = {{8, 5.5f, 13.25f, 8.75f, 13.25f, 15.25f, 8, 18.5f}, {13.25f, 8.75f, 18.5f, 12, 18.5f, 12, 13.25f, 15.25f}},
            PAUSES = {{7, 6, 9, 6, 9, 18, 7, 18}, {15, 6, 17, 6, 17, 18, 15, 18}};

    private static float[] mix(float[] a, float[] b, float t) {
        float[] m = new float[a.length];
        for (int i = 0; i < m.length; i++) m[i] = a[i] + (b[i] - a[i]) * t;
        return m;
    }

    private static void sign(Canvas c, int sign, Paint p) {
        switch (sign) {
            case PLAY:
                shape(c, p, 8, 5.5f, 18.5f, 12, 8, 18.5f);
                break;
            case PAUSE:
                pen(p, 4.4f);
                c.drawLine(8, 7, 8, 17, p);
                c.drawLine(16, 7, 16, 17, p);
                break;
            case PREVIOUS:
                c.scale(-1, 1, 12, 12);
                // Falls through: the same sign seen in a mirror.
            case NEXT:
                shape(c, p, 6.5f, 6.5f, 14.5f, 12, 6.5f, 17.5f);
                pen(p, 3);
                c.drawLine(18.5f, 7, 18.5f, 17, p);
                break;
            case SHUFFLE:
                path.moveTo(3.5f, 7.5f);
                path.cubicTo(10.5f, 7.5f, 10.5f, 16.5f, 19, 16.5f);
                path.moveTo(3.5f, 16.5f);
                path.cubicTo(10.5f, 16.5f, 10.5f, 7.5f, 19, 7.5f);
                arrow(20, 7.5f, 1);
                arrow(20, 16.5f, 1);
                line(c, p, 2);
                break;
            case REPEAT:
            case REPEAT_ONE:
                path.moveTo(4, 12);
                path.quadTo(4, 7, 9, 7);
                path.lineTo(18.5f, 7);
                arrow(19.5f, 7, 1);
                path.moveTo(20, 12);
                path.quadTo(20, 17, 15, 17);
                path.lineTo(5.5f, 17);
                arrow(4.5f, 17, -1);
                if (sign == REPEAT_ONE) {
                    path.moveTo(11, 11);
                    path.lineTo(12.3f, 10.2f);
                    path.lineTo(12.3f, 13.8f);
                }
                line(c, p, 2);
                break;
            case HOME:
                path.moveTo(3.5f, 11.5f);
                path.lineTo(12, 4.2f);
                path.lineTo(20.5f, 11.5f);
                path.moveTo(6, 10.5f);
                path.lineTo(6, 19.5f);
                path.lineTo(18, 19.5f);
                path.lineTo(18, 10.5f);
                path.moveTo(12, 19);
                path.lineTo(12, 15);
                line(c, p, 2.2f);
                break;
            case HANG_UP:
                c.rotate(135, 12, 12);
                c.translate(1, -1);
                handset(c, p);
                break;
            case PHONE:
                handset(c, p);
                break;
            case MISSED:
            case RECEIVED:
            case OUTGOING:
                // An arrow that comes in from the corner, or goes out to it.
                if (sign == OUTGOING) c.rotate(180, 12, 12);
                path.moveTo(18.5f, 5.5f);
                path.lineTo(6, 18);
                path.moveTo(6, 9.5f);
                path.lineTo(6, 18);
                path.lineTo(14.5f, 18);
                line(c, p, 2.4f);
                break;
            case CLOSE:
                pen(p, 2.6f);
                c.drawLine(6.5f, 6.5f, 17.5f, 17.5f, p);
                c.drawLine(17.5f, 6.5f, 6.5f, 17.5f, p);
                break;
            case STAR:
            case STAR_EMPTY:
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI * i / 5 - Math.PI / 2;
                    float r = i % 2 == 0 ? 8.6f : 4;
                    float x = 12 + r * (float) Math.cos(a), y = 12.6f + r * (float) Math.sin(a);
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                if (sign == STAR) both(c, p, 1.8f);
                else line(c, p, 1.8f);
                break;
            case DELETE:
                path.moveTo(8.5f, 5.5f);
                path.lineTo(20.5f, 5.5f);
                path.lineTo(20.5f, 18.5f);
                path.lineTo(8.5f, 18.5f);
                path.lineTo(3, 12);
                path.close();
                path.moveTo(11, 9.3f);
                path.lineTo(16.4f, 14.7f);
                path.moveTo(16.4f, 9.3f);
                path.lineTo(11, 14.7f);
                line(c, p, 2);
                break;
            case MUTE:
                pen(p, 5.5f);
                c.drawLine(12, 6.2f, 12, 10.5f, p);
                box.set(6, 5, 18, 16.5f);
                path.addArc(box, 10, 160);
                path.moveTo(12, 16.5f);
                path.lineTo(12, 20);
                path.moveTo(4, 4);
                path.lineTo(20, 20);
                line(c, p, 2);
                break;
            case SOUND:
                path.moveTo(4, 9.5f);
                path.lineTo(7, 9.5f);
                path.lineTo(11.5f, 5.5f);
                path.lineTo(11.5f, 18.5f);
                path.lineTo(7, 14.5f);
                path.lineTo(4, 14.5f);
                path.close();
                both(c, p, 1.6f);
                path.reset();
                box.set(9, 7.5f, 17, 16.5f);
                path.addArc(box, -48, 96);
                box.set(7, 4, 21, 20);
                path.addArc(box, -48, 96);
                line(c, p, 2);
                break;
            case SEARCH:
                path.addCircle(10.5f, 10.5f, 6, Path.Direction.CW);
                path.moveTo(15, 15);
                path.lineTo(20, 20);
                line(c, p, 2.4f);
                break;
            case PIN:
                path.moveTo(12, 20.5f);
                path.cubicTo(8, 16, 5.5f, 13, 5.5f, 9.8f);
                path.cubicTo(5.5f, 6, 8.4f, 3.4f, 12, 3.4f);
                path.cubicTo(15.6f, 3.4f, 18.5f, 6, 18.5f, 9.8f);
                path.cubicTo(18.5f, 13, 16, 16, 12, 20.5f);
                path.close();
                path.addCircle(12, 9.8f, 2, Path.Direction.CW);
                line(c, p, 2.2f);
                break;
            case WORK:
                box.set(3.5f, 8, 20.5f, 19);
                path.addRoundRect(box, 2, 2, Path.Direction.CW);
                path.moveTo(8.5f, 8);
                path.lineTo(8.5f, 5);
                path.lineTo(15.5f, 5);
                path.lineTo(15.5f, 8);
                path.moveTo(3.5f, 13);
                path.lineTo(20.5f, 13);
                line(c, p, 2);
                break;
            case GRID:
            case KEYPAD:
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 9; i++) c.drawCircle(5.5f + i % 3 * 6.5f, 5.5f + i / 3 * 6.5f, 2, p);
                break;
            case GO:
                c.scale(-1, 1, 12, 12);
                // Falls through.
            case BACK:
                path.moveTo(14.5f, 5.5f);
                path.lineTo(8, 12);
                path.lineTo(14.5f, 18.5f);
                line(c, p, 2.6f);
                break;
            case SMALLER:
                path.moveTo(5.5f, 9);
                path.lineTo(12, 15.5f);
                path.lineTo(18.5f, 9);
                line(c, p, 2.6f);
                break;
            case VIDEO:
                box.set(3.5f, 5, 20.5f, 19);
                path.addRoundRect(box, 3, 3, Path.Direction.CW);
                line(c, p, 2);
                path.reset();
                shape(c, p, 10.3f, 9.4f, 14.5f, 12, 10.3f, 14.6f);
                break;
            case MOON:
                path.moveTo(19.5f, 14.5f);
                path.cubicTo(13, 17, 7.5f, 11.5f, 9.8f, 4.5f);
                path.cubicTo(5.5f, 6, 3.8f, 10, 4.8f, 14);
                path.cubicTo(6.5f, 20.5f, 16, 22, 19.5f, 14.5f);
                path.close();
                both(c, p, 1.4f);
                break;
            case WIFI:
                for (int i = 0; i < 3; i++) {
                    float r = 4 + i * 4.6f;
                    box.set(12 - r, 18.5f - r, 12 + r, 18.5f + r);
                    if (i > 0) path.addArc(box, -135, 90);
                }
                line(c, p, 2.4f);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 17.5f, 2, p);
                break;
            case WHEEL:
                path.addCircle(12, 12, 8.6f, Path.Direction.CW);
                path.addCircle(12, 12, 2.2f, Path.Direction.CW);
                path.moveTo(3.6f, 11);
                path.lineTo(9.6f, 12);
                path.moveTo(20.4f, 11);
                path.lineTo(14.4f, 12);
                path.moveTo(12, 14.4f);
                path.lineTo(12, 20.4f);
                line(c, p, 2.2f);
                break;
            case NOTE:
                path.moveTo(9, 17.5f);
                path.lineTo(9, 6);
                path.lineTo(18.5f, 4);
                path.lineTo(18.5f, 15.5f);
                line(c, p, 2.2f);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(6.8f, 17.5f, 3, p);
                c.drawCircle(16.3f, 15.5f, 3, p);
                break;
            case LYRICS:
                pen(p, 2.4f);
                c.drawLine(4.5f, 6, 19.5f, 6, p);
                c.drawLine(4.5f, 12, 15.5f, 12, p);
                c.drawLine(4.5f, 18, 18, 18, p);
                break;
            case PERSON:
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 8, 4.2f, p);
                box.set(4, 14, 20, 28);
                c.save();
                c.clipRect(0, 0, 24, 20.5f);
                c.drawRoundRect(box, 7, 6, p);
                c.restore();
                break;
            case DEVICE:
                box.set(6.5f, 2.8f, 17.5f, 21.2f);
                path.addRoundRect(box, 2.6f, 2.6f, Path.Direction.CW);
                path.moveTo(10.8f, 18);
                path.lineTo(13.2f, 18);
                line(c, p, 2);
                break;
            case SONGS:
                path.moveTo(4, 6.5f);
                path.lineTo(20, 6.5f);
                path.moveTo(4, 12);
                path.lineTo(12.5f, 12);
                path.moveTo(4, 17.5f);
                path.lineTo(10, 17.5f);
                path.moveTo(19, 17.5f);
                path.lineTo(19, 11);
                line(c, p, 2.2f);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(16.8f, 17.5f, 2.8f, p);
                break;
            case SLIDERS:
                path.moveTo(3.5f, 8);
                path.lineTo(12.5f, 8);
                path.moveTo(18, 8);
                path.lineTo(20.5f, 8);
                path.addCircle(15.2f, 8, 2.6f, Path.Direction.CW);
                path.moveTo(3.5f, 16);
                path.lineTo(6, 16);
                path.moveTo(11.5f, 16);
                path.lineTo(20.5f, 16);
                path.addCircle(8.8f, 16, 2.6f, Path.Direction.CW);
                line(c, p, 2);
                break;
            case CLOCK:
                path.addCircle(12, 12, 8.5f, Path.Direction.CW);
                path.moveTo(12, 7.3f);
                path.lineTo(12, 12);
                path.lineTo(15.2f, 14);
                line(c, p, 2);
                break;
            case STORE:
                path.moveTo(5, 8.5f);
                path.lineTo(19, 8.5f);
                path.lineTo(20, 20);
                path.lineTo(4, 20);
                path.close();
                path.moveTo(8.5f, 11.5f);
                path.lineTo(8.5f, 7);
                path.cubicTo(8.5f, 2.6f, 15.5f, 2.6f, 15.5f, 7);
                path.lineTo(15.5f, 11.5f);
                line(c, p, 2);
                break;
            case START:
                box.set(4, 4.5f, 20, 20.5f);
                path.arcTo(box, -55, 290);
                path.moveTo(12, 3);
                path.lineTo(12, 11);
                line(c, p, 2);
                break;
            case HELP:
                path.addCircle(12, 12, 8.7f, Path.Direction.CW);
                path.moveTo(9.6f, 9.7f);
                path.cubicTo(9.8f, 6.4f, 14.6f, 6.6f, 14.5f, 9.8f);
                path.cubicTo(14.4f, 11.6f, 12, 11.6f, 12, 13.6f);
                path.moveTo(12, 16.7f);
                path.lineTo(12, 16.8f);
                line(c, p, 2);
                break;
            case FOLDER:
                path.moveTo(3.5f, 18.5f);
                path.lineTo(3.5f, 5.5f);
                path.lineTo(9.3f, 5.5f);
                path.lineTo(11.6f, 8.3f);
                path.lineTo(20.5f, 8.3f);
                path.lineTo(20.5f, 18.5f);
                path.close();
                line(c, p, 2);
                break;
            case COVER:
                box.set(4, 4, 20, 20);
                path.addRoundRect(box, 3, 3, Path.Direction.CW);
                path.addCircle(12, 12, 3.4f, Path.Direction.CW);
                line(c, p, 2.2f);
                break;
            default:
        }
    }

    private static void handset(Canvas c, Paint p) {
        path.moveTo(6.2f, 6.6f);
        path.cubicTo(6.6f, 12.4f, 11.6f, 17.4f, 17.4f, 17.8f);
        line(c, p, 3.6f);
        pen(p, 5);
        c.drawLine(6.3f, 6.2f, 7.6f, 8.6f, p);
        c.drawLine(17.8f, 17.7f, 15.4f, 16.4f, p);
    }

    private static void pen(Paint p, float thick) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(thick);
    }

    private static void line(Canvas c, Paint p, float thick) {
        pen(p, thick);
        c.drawPath(path, p);
    }

    /** Filled, with an edge that makes the corners round. */
    private static void both(Canvas c, Paint p, float corner) {
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        p.setStrokeWidth(corner);
        c.drawPath(path, p);
    }

    private static void shape(Canvas c, Paint p, float... points) {
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        path.close();
        both(c, p, 2.4f);
    }

    /** The head of an arrow that points right with 1 and left with -1. */
    private static void arrow(float x, float y, int way) {
        path.moveTo(x - 2.8f * way, y - 2.8f);
        path.lineTo(x, y);
        path.lineTo(x - 2.8f * way, y + 2.8f);
    }
}
