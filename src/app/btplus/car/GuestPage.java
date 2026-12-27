package app.btplus.car;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The code for guests on one side, and what they sent on the other. */
final class GuestPage implements Guest.Listener {
    private static final int CODE = 292;

    private final Look look;
    private final Runnable store;
    private final LinearLayout root, body;
    private final TextView state, turn;
    private String said = "";
    private boolean noPlayer;

    GuestPage(Look look, View.OnClickListener back, Runnable store) {
        this.look = look;
        this.store = store;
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
        said = "";
        LinearLayout c = card();
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.addView(look.text(Words.of("Let a guest choose a video"), 28, Look.TEXT, true));
        String[] steps = {"They scan a code on this screen with their camera. No app and no Wi-Fi password.",
                "They paste a YouTube link on the page that opens.",
                "You tap Play here. Nothing plays by itself."};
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
        c.addView(start, look.at(Look.WRAP, look.px(68), 22, 0, 0));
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

        LinearLayout list = look.column();
        if (!said.isEmpty()) {
            LinearLayout r = look.row();
            r.addView(look.text(said, 20, look.accent, true), new LinearLayout.LayoutParams(0, Look.WRAP, 1));
            if (noPlayer) {
                TextView open = look.button(Words.of("Open store"), false);
                open.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) { store.run(); }
                });
                r.addView(open, look.at(Look.WRAP, look.px(56), 0, 12, 0));
            }
            list.addView(r, look.at(Look.FILL, Look.WRAP, 0, 4, 4));
        }
        if (Guest.wishes.isEmpty()) {
            LinearLayout c = card();
            c.addView(look.text(Words.of("Videos from your guests come here"), 23, Look.TEXT, true));
            c.addView(look.text(Words.of("Tap Play when you're parked. The music stops while a video plays."), 20, Look.SOFT, false), look.wide(6));
            list.addView(c, look.wide(0));
        }
        for (int i = 0; i < Guest.wishes.size(); i++) list.addView(row(Guest.wishes.get(i)), look.wide(list.getChildCount() == 0 ? 0 : 10));
        body.addView(look.scroll(list), new LinearLayout.LayoutParams(0, Look.FILL, 1));
    }

    private View row(final Guest.Wish w) {
        LinearLayout r = look.row();
        r.setBackground(look.round(Look.PANEL, 18));
        r.setPadding(look.px(12), look.px(12), look.px(14), look.px(12));
        ImageView p = new ImageView(look.context);
        p.setBackground(look.round(Look.RAISED, 12));
        p.setClipToOutline(true);
        p.setScaleType(w.picture == null ? ImageView.ScaleType.CENTER_INSIDE : ImageView.ScaleType.CENTER_CROP);
        if (w.picture == null) p.setImageDrawable(SignIcon.alone(Signs.VIDEO, Look.SOFT, look.px(40)));
        else p.setImageBitmap(w.picture);
        r.addView(p, look.at(look.px(142), look.px(80), 0, 0, 16));
        LinearLayout words = look.column();
        TextView title = look.text(w.title == null ? Words.of("YouTube video") : w.title, 21, Look.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(title);
        TextView from = look.text((w.name.isEmpty() ? Words.of("From a guest") : Words.of("From: ") + "\u2068" + w.name + "\u2069")
                + (w.state == Guest.PLAYED ? " · " + Words.of("Played") : ""), 18, Look.SOFT, false);
        Look.oneLine(from);
        words.addView(from, look.wide(4));
        r.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        TextView play = look.button(Words.of("Play"), w.state == Guest.WAITS);
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String wrong = Guest.play(look.context, w);
                noPlayer = wrong == Guest.NO_PLAYER;
                said = wrong == null ? "" : Words.of(wrong);
                onGuest();
            }
        });
        r.addView(play, look.at(Look.WRAP, look.px(60), 0, 12, 0));
        IconButton no = new IconButton(look.context);
        no.set(Signs.CLOSE, Words.of("Remove"), 0x24FFFFFF, Look.TEXT);
        no.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { Guest.refuse(w); }
        });
        r.addView(no, look.at(look.px(60), look.px(60), 0, 10, 0));
        return r;
    }
}
