package app.btplus.car;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** A long page in parts, with a list of the parts beside it that leads to each one. */
final class Sections {
    private static final int NAMES = 190;
    /** Kept while the page is built again, as after another theme is chosen. */
    private static int keptAt;

    private final Look look;
    private final LinearLayout root, page;
    private final TabRail names;
    private final ScrollView scroll;
    private final List<View> heads = new ArrayList<View>();
    private int shown = -1;
    /** The part whose name was tapped. It stays marked until a finger moves the page, even when it is too short to reach the top. */
    private int asked = -1;

    Sections(final Look look, boolean keep) {
        this.look = look;
        if (!keep) keptAt = 0;
        root = look.row();
        names = new TabRail();
        // On a low screen the names can be moved too.
        ScrollView all = new ScrollView(look.context);
        all.setVerticalScrollBarEnabled(false);
        all.addView(names.view);
        root.addView(all, look.at(look.px(NAMES), Look.FILL, 0, 0, 24));
        page = look.column();
        scroll = new ScrollView(look.context) {
            @Override
            protected void onScrollChanged(int l, int t, int oldL, int oldT) {
                super.onScrollChanged(l, t, oldL, oldT);
                keptAt = t;
                mark();
            }

            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent e) {
                asked = -1;
                return super.dispatchTouchEvent(e);
            }

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                if (shown < 0) {
                    scrollTo(0, keptAt);
                    mark();
                }
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(look.px(28));
        scroll.addView(page, new FrameLayout.LayoutParams(Look.FILL, Look.WRAP));
        root.addView(scroll, new LinearLayout.LayoutParams(0, Look.FILL, 1));
    }

    View view() { return root; }

    /** Starts a part and returns the card that holds its lines. */
    LinearLayout add(String name, int sign) {
        final TextView head = look.text(Words.of(name), 20, Look.SOFT, true);
        page.addView(head, look.at(Look.FILL, Look.WRAP, heads.isEmpty() ? 0 : 26, 8, 0));
        final int part = heads.size();
        heads.add(head);
        LinearLayout card = look.column();
        card.setPadding(look.px(22), look.px(12), look.px(18), look.px(14));
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(Look.PANEL);
        d.setCornerRadius(look.px(18));
        card.setBackground(d);
        page.addView(card, look.wide(8));
        names.add(name, sign, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                asked = part;
                mark();
                if (Motion.on(look.context)) scroll.smoothScrollTo(0, head.getTop());
                else scroll.scrollTo(0, head.getTop());
            }
        });
        return card;
    }

    /** Marks the part that is being read: the last one that begins in the upper part of the screen. */
    private void mark() {
        int at = 0, y = scroll.getScrollY() + Math.round(scroll.getHeight() * 0.4f);
        for (int i = 0; i < heads.size(); i++) if (heads.get(i).getTop() <= y) at = i;
        if (scroll.getScrollY() > 0 && scroll.getScrollY() + scroll.getHeight() >= page.getHeight()) at = heads.size() - 1;
        if (asked >= 0) at = asked;
        if (at == shown) return;
        shown = at;
        names.mark(at);
    }

    /** The names, one under the other. */
    private final class TabRail {
        final LinearLayout view = look.column();

        void add(String name, int sign, View.OnClickListener l) {
            TextView t = look.text(Words.of(name), 21, Look.SOFT, true);
            t.setGravity(Gravity.CENTER_VERTICAL);
            Look.oneLine(t);
            t.setPadding(look.px(16), 0, look.px(10), 0);
            t.setTag(sign);
            look.sign(t, sign, 26);
            t.setOnClickListener(l);
            t.setBackground(look.round(0, 16));
            view.addView(t, look.at(Look.FILL, look.px(54), view.getChildCount() == 0 ? 0 : 2, 0, 0));
        }

        void mark(int at) {
            for (int i = 0; i < view.getChildCount(); i++) {
                TextView t = (TextView) view.getChildAt(i);
                t.setTextColor(i == at ? look.accent : Look.SOFT);
                look.sign(t, (Integer) t.getTag(), 26);
                t.setBackground(look.round(i == at ? Look.PANEL : 0, 16));
                t.setSelected(i == at);
            }
        }
    }
}
