package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A clock that comes from a small file of the store: a list of shapes, words and hands, drawn one
 * over the other. The file only describes what to draw, and holds no program. Places are measured
 * from the middle, to the right and down. presets/README.md describes the file.
 */
final class ClockDesign {
    static final int LARGEST = 32 << 10;
    private static final int MOST_LAYERS = 60, MOST_MARKS = 120, MOST_KEPT = 24;
    private static final String KEPT = "clock ", CHOSEN = "clockId";
    private static final String[] ROMAN = {"XII", "I", "II", "III", "IIII", "V", "VI", "VII", "VIII", "IX", "X", "XI"};

    final String id, name;
    /** The size of the drawing in its own units. */
    final float width, height;
    private final List<JSONObject> layers = new ArrayList<JSONObject>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();

    private ClockDesign(String id, JSONObject o) throws JSONException {
        this.id = id;
        name = o.optString("name", id);
        JSONArray size = o.getJSONArray("size");
        width = (float) size.getDouble(0);
        height = (float) size.getDouble(1);
        if (!(width >= 10 && width <= 2000 && height >= 10 && height <= 2000 && width / height <= 6 && height / width <= 2)) throw new JSONException("size");
        JSONArray all = o.getJSONArray("layers");
        for (int i = 0; i < all.length() && layers.size() < MOST_LAYERS; i++) {
            JSONObject l = all.optJSONObject(i);
            if (l != null) layers.add(l);
        }
        if (layers.isEmpty()) throw new JSONException("no layers");
    }

    /** Null when the text isn't a clock. */
    static ClockDesign read(String id, String text) {
        if (text == null || text.length() > LARGEST) return null;
        try {
            return new ClockDesign(id, new JSONObject(text));
        } catch (JSONException notAClock) {
            return null;
        }
    }

    boolean round() { return width / height < 1.5f; }

    // ---- The clocks that are kept here ---------------------------------------------------------

    /** With the other settings of the look, so a backup has them too. */
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    /** The one that shows, or null when it is one of the app's own. */
    static ClockDesign chosen(Context c) {
        String id = prefs(c).getString(CHOSEN, null);
        return id == null ? null : read(id, prefs(c).getString(KEPT + id, null));
    }

    static List<ClockDesign> kept(Context c) {
        List<ClockDesign> all = new ArrayList<ClockDesign>();
        List<String> keys = new ArrayList<String>(prefs(c).getAll().keySet());
        Collections.sort(keys);
        for (String key : keys) {
            if (!key.startsWith(KEPT)) continue;
            ClockDesign d = read(key.substring(KEPT.length()), prefs(c).getString(key, null));
            if (d != null) all.add(d);
        }
        return all;
    }

    static boolean has(Context c, String id) { return prefs(c).contains(KEPT + id); }

    /** Keeps it and shows it. */
    static void keep(Context c, String id, String text) throws Presets.Problem {
        if (read(id, text) == null) throw new Presets.Problem("This file isn't a clock.");
        if (!has(c, id) && kept(c).size() >= MOST_KEPT) throw new Presets.Problem("There are too many clocks here. Remove one first.");
        prefs(c).edit().putString(KEPT + id, text).putString(CHOSEN, id).apply();
    }

    static void choose(Context c, String id) {
        if (id == null) prefs(c).edit().remove(CHOSEN).apply();
        else prefs(c).edit().putString(CHOSEN, id).apply();
    }

    static void remove(Context c, String id) {
        SharedPreferences.Editor e = prefs(c).edit().remove(KEPT + id);
        if (id.equals(prefs(c).getString(CHOSEN, null))) e.remove(CHOSEN);
        e.apply();
    }

    // ---- Drawing -------------------------------------------------------------------------------

    /** Draws it as large as fits, in the middle or at the side where a line begins. */
    void draw(Canvas c, float w, float h, Calendar now, String time, int accent, boolean fromRight) {
        float k = Math.min(w / width, h / height);
        c.save();
        c.translate(round() ? w / 2 : fromRight ? w - width * k / 2 : width * k / 2, h / 2);
        c.scale(k, k);
        c.clipRect(-width / 2, -height / 2, width / 2, height / 2);
        for (JSONObject l : layers) {
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStrokeCap(l.optBoolean("flat") ? Paint.Cap.BUTT : Paint.Cap.ROUND);
            layer(c, l, now, time, accent);
        }
        c.restore();
    }

    private static float number(JSONObject l, String key, float usual) {
        double d = l.optDouble(key, usual);
        return Double.isNaN(d) || Double.isInfinite(d) ? usual : (float) Math.max(-4000, Math.min(4000, d));
    }

    private static int color(JSONObject l, String key, int accent, int usual) {
        String s = l.optString(key);
        if (s.isEmpty()) return usual;
        if (s.equals("accent")) return accent;
        if (s.equals("text")) return Look.TEXT;
        if (s.equals("soft")) return Look.SOFT;
        try {
            return Color.parseColor(s);
        } catch (IllegalArgumentException notAColor) {
            return usual;
        }
    }

    /** How far around it is, from 0 to 1, for a hand or the end of an arc. */
    private static float turn(String of, Calendar now) {
        int minute = now.get(Calendar.MINUTE), hour = now.get(Calendar.HOUR_OF_DAY);
        return of.equals("minute") ? minute / 60f : of.equals("day") ? (hour * 60 + minute) / 1440f : (hour % 12 * 60 + minute) / 720f;
    }

    private static boolean isTime(String s) { return s.equals("hour") || s.equals("minute") || s.equals("day"); }

    private void layer(Canvas c, JSONObject l, Calendar now, String time, int accent) {
        String draw = l.optString("draw");
        float x = number(l, "x", 0), y = number(l, "y", 0), r = number(l, "r", 40), line = number(l, "line", 0);
        int color = color(l, "color", accent, Look.TEXT);
        paint.setColor(color);
        if (draw.equals("circle") || draw.equals("box")) {
            float w = draw.equals("circle") ? r * 2 : number(l, "w", 40), h = draw.equals("circle") ? r * 2 : number(l, "h", 40);
            float corner = draw.equals("circle") ? r : number(l, "corner", 0);
            box.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
            if (l.has("color2")) {
                paint.setShader(new LinearGradient(0, box.top, 0, box.bottom, color, color(l, "color2", accent, color), Shader.TileMode.CLAMP));
            }
            if (line <= 0) {
                c.drawRoundRect(box, corner, corner, paint);
            } else {
                for (int i = glow(l) ? 0 : 2; i < 3; i++) {
                    stroke(line, i, color);
                    c.drawRoundRect(box, corner, corner, paint);
                }
            }
        } else if (draw.equals("arc")) {
            float from = number(l, "from", 0), to = isTime(l.optString("to")) ? turn(l.optString("to"), now) : number(l, "to", 1);
            box.set(x - r, y - r, x + r, y + r);
            for (int i = glow(l) ? 0 : 2; i < 3; i++) {
                stroke(Math.max(0.5f, line), i, color);
                if (to - from >= 1) c.drawOval(box, paint);
                else if (to > from) c.drawArc(box, from * 360 - 90, (to - from) * 360, false, paint);
            }
        } else if (draw.equals("ticks")) {
            int count = Math.round(Math.max(1, Math.min(MOST_MARKS, number(l, "count", 12)))), skip = (int) number(l, "skip", 0);
            float in = number(l, "in", r * 0.9f);
            // With "until", only those that the time has passed.
            float until = isTime(l.optString("until")) ? turn(l.optString("until"), now) : 2;
            stroke(Math.max(0.3f, line), 2, color);
            for (int i = 0; i < count; i++) {
                if (skip > 0 && i % skip == 0 || i / (float) count > until + 0.0001f) continue;
                line(c, x, y, i / (float) count, r, in);
            }
        } else if (draw.equals("numbers")) {
            String kind = l.optString("kind", "hours");
            int every = Math.max(1, (int) number(l, "every", 1));
            font(l);
            for (int i = 0; i < 12; i += every) {
                double a = Math.PI * i / 6;
                String s = kind.equals("roman") ? ROMAN[i] : kind.equals("minutes") ? String.format(Locale.ENGLISH, "%02d", i * 5) : "" + (i == 0 ? 12 : i);
                c.drawText(s, x + (float) Math.sin(a) * r, y - (float) Math.cos(a) * r + paint.getTextSize() * 0.355f, paint);
            }
        } else if (draw.equals("hand")) {
            float at = turn(l.optString("of", "hour"), now), back = number(l, "back", 0);
            if (l.optString("shape").equals("point")) {
                // Wide near the middle and sharp at the end.
                double a = Math.PI * 2 * at;
                float dx = (float) Math.sin(a), dy = (float) -Math.cos(a), half = Math.max(0.5f, line) / 2;
                path.reset();
                path.moveTo(x + dx * r, y + dy * r);
                path.lineTo(x - dy * half, y + dx * half);
                path.lineTo(x - dx * back, y - dy * back);
                path.lineTo(x + dy * half, y - dx * half);
                path.close();
                paint.setStyle(Paint.Style.FILL);
                c.drawPath(path, paint);
            } else {
                for (int i = glow(l) ? 0 : 2; i < 3; i++) {
                    stroke(Math.max(0.5f, line), i, color);
                    line(c, x, y, at, number(l, "start", -back), r);
                }
            }
        } else if (draw.equals("line")) {
            // With "part", only as much of it as has passed.
            float part = isTime(l.optString("part")) ? turn(l.optString("part"), now) : 1, x2 = number(l, "x2", x), y2 = number(l, "y2", y);
            for (int i = glow(l) ? 0 : 2; i < 3; i++) {
                stroke(Math.max(0.3f, line), i, color);
                c.drawLine(x, y, x + (x2 - x) * part, y + (y2 - y) * part, paint);
            }
        } else if (draw.equals("text")) {
            String s = words(l, now, time);
            if (s.isEmpty()) return;
            font(l);
            String align = l.optString("align");
            paint.setTextAlign(align.equals("left") ? Paint.Align.LEFT : align.equals("right") ? Paint.Align.RIGHT : Paint.Align.CENTER);
            float most = number(l, "most", width), is = paint.measureText(s);
            if (is > most && most > 0) paint.setTextSize(paint.getTextSize() * most / is);
            if (glow(l)) paint.setShadowLayer(paint.getTextSize() * 0.22f, 0, 0, color(l, "glow", accent, color));
            c.drawText(s, x, y + paint.getTextSize() * 0.355f, paint);
        }
        // Anything else belongs to a newer version and is left out.
    }

    private static boolean glow(JSONObject l) { return l.has("glow"); }

    /** The first two of three steps are the light around a line. */
    private void stroke(float line, int step, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(line * (step == 0 ? 3.4f : step == 1 ? 2 : 1));
        paint.setColor(step == 2 ? color : color & 0xFFFFFF | (color >>> 24) * (step == 0 ? 36 : 62) / 255 << 24);
    }

    private void line(Canvas c, float x, float y, float part, float from, float to) {
        double a = Math.PI * 2 * part;
        float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
        c.drawLine(x + dx * from, y + dy * from, x + dx * to, y + dy * to, paint);
    }

    private void font(JSONObject l) {
        String f = l.optString("font");
        paint.setTypeface(f.equals("thin") ? Typeface.create("sans-serif-thin", Typeface.NORMAL)
                : f.equals("light") ? Typeface.create("sans-serif-light", Typeface.NORMAL)
                : f.equals("narrow") ? Typeface.create("sans-serif-condensed", Typeface.BOLD)
                : f.equals("black") ? Typeface.create("sans-serif-black", Typeface.NORMAL)
                : f.equals("serif") ? Typeface.create("serif", Typeface.NORMAL)
                : f.equals("mono") ? Typeface.create("monospace", Typeface.BOLD)
                : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(Math.max(1, Math.min(600, number(l, "size", 20))));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStyle(Paint.Style.FILL);
    }

    private static String words(JSONObject l, Calendar now, String time) {
        String show = l.optString("show");
        Locale words = Words.arabic() ? new Locale("ar") : Locale.ENGLISH;
        int colon = time.indexOf(':');
        if (show.equals("time")) return time;
        if (show.equals("hour")) return colon < 0 ? time : time.substring(0, colon);
        if (show.equals("minute")) return colon < 0 ? "" : time.substring(colon + 1);
        if (show.equals("weekday")) return new java.text.SimpleDateFormat("EEE", words).format(now.getTime()).toUpperCase(words);
        if (show.equals("date")) return "" + now.get(Calendar.DAY_OF_MONTH);
        String own = l.optString("words");
        return own.length() > 40 ? own.substring(0, 40) : own;
    }
}
