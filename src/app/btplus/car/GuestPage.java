package app.btplus.car;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The code for guests on one side, and what they sent on the other. */
final class GuestPage implements Guest.Listener {
    private static final int CODE = 292;

    private final Look look;
    private final LinearLayout root, body;
    private final TextView state, turn;
    private String said = "";
    private boolean noPlayer, favorites;
    private ScrollView scroll;
    private int place;

    GuestPage(Look look, View.OnClickListener back) {
        this.look = look;
        root = look.column();
        LinearLayout top = look.row();
        TextView leave = look.button(Words.of("Back"), false);
        leave.setOnClickListener(back);
        top.addView(leave, look.at(Look.WRAP, look.px(56), 0, 0, 18));
        top.addView(look.text(Words.of("Guest mode"), 28, Look.TEXT, true), look.at(Look.WRAP, Look.WRAP, 0, 0, 16));
        state = look.text("", 20, Look.SOFT, false);
        state.setMaxLines(2);
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        top.addView(state, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        IconButton app = new IconButton(look.context, Signs.SLIDERS, Words.of("Play videos in"), 0x24FFFFFF, Look.TEXT);
        app.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { choose(); }
        });
        top.addView(app, look.at(look.px(56), look.px(56), 0, 14, 0));
        turn = look.button(Words.of("End guest mode"), false);
        turn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { Guest.stop(); }
        });
        top.addView(turn, look.at(Look.WRAP, look.px(56), 0, 14, 0));
        root.addView(top, look.wide(0));
        body = look.row();
        body.setGravity(Gravity.TOP);
        root.addView(body, look.fillBelow(14));
        Guest.listener = this;
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) { Guest.listener = GuestPage.this; }

            @Override
            public void onViewDetachedFromWindow(View v) { if (Guest.listener == GuestPage.this) Guest.listener = null; }
        });
        onGuest();
    }

    View view() { return root; }

    @Override
    public void onGuest() {
        boolean on = Guest.on();
        place = scroll == null ? 0 : scroll.getScrollY();
        scroll = null;
        if (favorites) Guest.drawFavorites(look.context);
        Look.say(state, on ? Words.of(!Guest.connected ? "Connecting. This unit needs internet from your hotspot." : Guest.met ? "A guest is connected." : "Ready. Waiting for a guest.") : "");
        turn.setVisibility(on ? View.VISIBLE : View.GONE);
        body.removeAllViews();
        if (on) showOn();
        else showOff();
    }

    private LinearLayout card() {
        LinearLayout c = look.column();
        c.setBackground(look.round(Look.PANEL, 20));
        c.setPadding(look.px(22), look.px(20), look.px(22), look.px(20));
        return c;
    }

    // ---- Off: what it is, and one button -----------------------------------------------------------

    private void showOff() {
        if (favorites) {
            body.addView(videos(), new LinearLayout.LayoutParams(0, Look.FILL, 1));
            return;
        }
        said = "";
        LinearLayout c = card();
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.addView(look.text(Words.of("Let a guest send a video or a place"), 28, Look.TEXT, true));
        String[] steps = {"They scan a code on this screen with their camera. No app and no Wi-Fi password.",
                "They choose a video, or share a place, on the page that opens.",
                "You tap it here. Nothing opens by itself."};
        for (int i = 0; i < steps.length; i++) {
            LinearLayout r = look.row();
            TextView n = look.text(String.valueOf(i + 1), 21, Look.ON_ACCENT, true);
            Look.center(n);
            n.setBackground(look.round(look.accent, 20));
            r.addView(n, look.at(look.px(40), look.px(40), 0, 0, 16));
            r.addView(look.text(Words.of(steps[i]), 22, Look.TEXT, false), new LinearLayout.LayoutParams(0, Look.WRAP, 1));
            c.addView(r, look.wide(i == 0 ? 20 : 14));
        }
        c.addView(look.text(Words.of("Guests can't see your contacts, calls or files. The video uses this unit's internet."), 19, Look.SOFT, false), look.wide(20));
        TextView start = look.button(Words.of("Start guest mode"), true);
        start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { Guest.start(look.context); }
        });
        LinearLayout both = look.row();
        both.addView(start, look.at(Look.WRAP, look.px(68), 0, 0, 14));
        int kept = Guest.favorites(look.context).size();
        if (kept > 0) {
            TextView open = look.button(Words.of("Favorites") + "  " + kept, false);
            open.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    favorites = true;
                    onGuest();
                }
            });
            both.addView(open, look.at(Look.WRAP, look.px(68), 0, 0, 0));
        }
        c.addView(both, look.wide(22));
        body.addView(look.scroll(c), new LinearLayout.LayoutParams(0, Look.FILL, 1));
    }

    // ---- On: the code and the videos --------------------------------------------------------------------

    private void showOn() {
        LinearLayout side = card();
        side.setPadding(look.px(16), look.px(16), look.px(16), look.px(14));
        side.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView code = new ImageView(look.context);
        Bitmap b = Qr.picture(Guest.address(), look.px(CODE));
        // Whole dots stay sharp, which makes the code easier to scan.
        code.setScaleType(ImageView.ScaleType.CENTER);
        code.setImageBitmap(b);
        code.setBackground(look.round(0xFFFFFFFF, 14));
        code.setClipToOutline(true);
        code.setContentDescription(Words.of("QR code for guests"));
        side.addView(code, look.at(look.px(CODE), look.px(CODE), 0, 0, 0));
        TextView how = look.text(Words.of("Scan with the camera"), 21, Look.TEXT, true);
        Look.center(how);
        side.addView(how, look.wide(12));
        TextView ends = look.text(Words.of("New each time, ends when unused"), 17, Look.SOFT, false);
        Look.center(ends);
        side.addView(ends, look.wide(4));
        body.addView(side, look.at(look.px(CODE + 32), Look.WRAP, 0, 0, 16));

        body.addView(videos(), new LinearLayout.LayoutParams(0, Look.FILL, 1));
    }

    /** What guests sent, or the favorites, under two tabs. */
    private View videos() {
        LinearLayout all = look.column();
        final List<Guest.Wish> kept = Guest.favorites(look.context), shown = favorites ? kept : Guest.wishes;
        LinearLayout tabs = look.row();
        tabs.addView(tab(Words.of("From guests"), Guest.wishes.size(), false), look.at(Look.WRAP, look.px(52), 0, 0, 4));
        tabs.addView(tab(Words.of("Favorites"), kept.size(), true), look.at(Look.WRAP, look.px(52), 0, 0, 0));
        tabs.addView(new View(look.context), new LinearLayout.LayoutParams(0, 1, 1));
        final List<Guest.Wish> next = new ArrayList<Guest.Wish>();
        if (favorites) next.addAll(kept);
        // The first one that came plays first.
        else for (Guest.Wish w : shown) if (w.state == Guest.WAITS && !w.video.isEmpty()) next.add(0, w);
        if (next.size() > 1) {
            TextView play = look.button(Words.of("Play all"), true);
            play.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    first(new Runnable() {
                        @Override
                        public void run() { say(Guest.lineUp(look.context, next)); }
                    });
                }
            });
            tabs.addView(play, look.at(Look.WRAP, look.px(52), 0, 8, 0));
        }
        all.addView(tabs, look.wide(0));
        LinearLayout list = look.column();
        if (!said.isEmpty()) {
            LinearLayout r = look.row();
            r.addView(look.text(said, 20, look.accent, true), new LinearLayout.LayoutParams(0, Look.WRAP, 1));
            if (noPlayer) {
                TextView open = look.button(Words.of("Choose app"), false);
                open.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) { choose(); }
                });
                r.addView(open, look.at(Look.WRAP, look.px(56), 0, 12, 0));
            }
            list.addView(r, look.at(Look.FILL, Look.WRAP, 0, 4, 4));
        }
        if (shown.isEmpty()) {
            LinearLayout c = card();
            c.addView(look.text(Words.of(favorites ? "No favorites yet" : "Videos from your guests come here"), 23, Look.TEXT, true));
            c.addView(look.text(Words.of(favorites ? "Tap the star on a video to keep it here, also after guest mode ends." : "Tap Play when you're parked. The music stops while a video plays."), 20, Look.SOFT, false), look.wide(6));
            list.addView(c, look.wide(0));
        }
        for (int i = 0; i < shown.size(); i++) list.addView(row(shown.get(i)), look.wide(list.getChildCount() == 0 ? 0 : 10));
        ScrollView s = look.scroll(list);
        // What was in view stays there when something changes.
        final int before = place;
        final ScrollView now = s;
        scroll = s;
        s.post(new Runnable() {
            @Override
            public void run() { now.scrollTo(0, before); }
        });
        all.addView(s, look.fillBelow(10));
        return all;
    }

    private View tab(String name, int count, final boolean which) {
        TextView t = look.text(count == 0 ? name : name + "  " + count, 20, favorites == which ? Look.ON_ACCENT : Look.SOFT, true);
        Look.center(t);
        t.setPadding(look.px(18), 0, look.px(18), 0);
        t.setBackground(look.round(favorites == which ? look.accent : 0, 28));
        t.setSelected(favorites == which);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                favorites = which;
                scroll = null;
                say(null);
            }
        });
        return t;
    }

    /** Before the very first video, the person chooses where videos open. */
    private void first(Runnable go) {
        if (Players.asked(look.context)) go.run();
        else Players.ask(look.context, go);
    }

    private void choose() {
        Players.ask(look.context, new Runnable() {
            @Override
            public void run() { say(null); }
        });
    }

    private void say(String wrong) {
        noPlayer = wrong == Guest.NO_PLAYER || wrong == Guest.NO_LIST;
        said = wrong == null ? "" : Words.of(wrong);
        onGuest();
    }

    private View row(final Guest.Wish w) {
        LinearLayout r = look.row();
        r.setBackground(look.round(Look.PANEL, 18));
        r.setPadding(look.px(12), look.px(12), look.px(12), look.px(12));
        ImageView p = new ImageView(look.context);
        p.setBackground(look.round(Look.RAISED, 12));
        p.setClipToOutline(true);
        p.setScaleType(w.picture == null ? ImageView.ScaleType.CENTER_INSIDE : ImageView.ScaleType.CENTER_CROP);
        if (w.picture == null) p.setImageDrawable(SignIcon.alone(w.isPlace() ? Signs.PIN : w.search != null ? Signs.SEARCH : Signs.VIDEO, Look.SOFT, look.px(40)));
        else p.setImageBitmap(w.picture);
        r.addView(p, look.at(look.px(160), look.px(90), 0, 0, 16));
        LinearLayout words = look.column();
        TextView title = look.text(w.place != null ? "\u2068" + w.place.name + "\u2069" : w.link != null ? Words.of(w.reading ? "Reading the map link…" : "A map link that tells no place") : w.search != null ? "\u2068" + w.search + "\u2069" : w.title == null ? Words.of("YouTube video") : w.title, 21, Look.TEXT, true);
        Look.oneLine(title);
        words.addView(title);
        LinearLayout under = look.row();
        String who = favorites ? "" : w.name.isEmpty() ? Words.of("From a guest") : Words.of("From: ") + "\u2068" + w.name + "\u2069";
        if (w.isPlace()) who = Words.of("Place") + " · " + who;
        if (w.search != null) who = Words.of("Search") + " · " + who;
        String how = w.state == Guest.PLAYED ? Words.of(w.video.isEmpty() ? "Opened" : "Played") : w.state == Guest.LINED_UP ? Words.of("In the playlist") : "";
        TextView from = look.text(how.isEmpty() ? who : who.isEmpty() ? how : how + " · " + who, 18, Look.SOFT, false);
        from.setMaxLines(2);
        from.setEllipsize(android.text.TextUtils.TruncateAt.END);
        under.addView(from, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        button(under, w.isPlace() ? Signs.PIN : w.search != null ? Signs.SEARCH : Signs.PLAY, w.isPlace() ? "Drive there" : w.search != null ? "Show the results" : "Play", w.state == Guest.WAITS ? look.accent : 0x24FFFFFF, w.state == Guest.WAITS ? Look.ON_ACCENT : Look.TEXT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Runnable go = new Runnable() {
                    @Override
                    public void run() { say(Guest.play(look.context, w)); }
                };
                if (w.isPlace()) go.run();
                else first(go);
            }
        });
        if (!w.video.isEmpty()) keeps(under, w);
        if (!favorites) {
            button(under, Signs.CLOSE, "Remove", 0x24FFFFFF, Look.TEXT, new View.OnClickListener() {
                @Override
                public void onClick(View v) { Guest.refuse(w); }
            });
        }
        words.addView(under, look.wide(4));
        r.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        return r;
    }

    /** What only a video has. */
    private void keeps(LinearLayout under, final Guest.Wish w) {
        button(under, Signs.SONGS, "Add to playlist", 0x24FFFFFF, Look.TEXT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                first(new Runnable() {
                    @Override
                    public void run() { say(Guest.lineUp(look.context, Collections.singletonList(w))); }
                });
            }
        });
        final boolean kept = Guest.favorite(look.context, w);
        button(under, kept ? Signs.STAR : Signs.STAR_EMPTY, kept ? "Remove from favorites" : "Add to favorites", 0x24FFFFFF, kept ? look.accent : Look.TEXT, new View.OnClickListener() {
            @Override
            public void onClick(View v) { say(Guest.turnFavorite(look.context, w) ? null : "There's room for 50 favorites. Remove one first."); }
        });
    }

    private void button(LinearLayout row, int sign, String name, int circle, int color, View.OnClickListener does) {
        IconButton b = new IconButton(look.context);
        b.set(sign, Words.of(name), circle, color);
        b.setOnClickListener(does);
        row.addView(b, look.at(look.px(56), look.px(56), 0, 10, 0));
    }
}
