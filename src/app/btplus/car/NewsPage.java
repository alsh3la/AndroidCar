package app.btplus.car;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** What every version brought, the newest first, with buttons to say what works. */
final class NewsPage {
    private final Look look;
    private final LinearLayout root;
    private final TextView note;
    private final BaseAdapter adapter = new Rows();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String installed;
    private List<News.Version> versions = new ArrayList<News.Version>();

    NewsPage(Look look, View.OnClickListener back) {
        this.look = look;
        installed = News.installed(look.context);
        root = look.column();
        LinearLayout top = look.row();
        TextView leave = look.button(Words.of("Back"), false);
        leave.setOnClickListener(back);
        top.addView(leave, look.at(Look.WRAP, look.px(56), 0, 0, 18));
        top.addView(look.text(Words.of("What's New"), 28, Look.TEXT, true), look.at(Look.WRAP, Look.WRAP, 0, 0, 16));
        note = look.text(Words.of("You have ") + installed, 20, Look.SOFT, false);
        top.addView(note, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        root.addView(top, look.wide(0));
        ListView list = new ListView(look.context);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setVerticalFadingEdgeEnabled(true);
        list.setItemsCanFocus(true);
        list.setAdapter(adapter);
        root.addView(list, look.fillBelow(12));
        read();
    }

    View view() { return root; }

    /** Shows what is here at once, then adds what GitHub has. */
    private void read() {
        new Thread("whats-new") {
            @Override
            public void run() {
                show(News.all(look.context));
                try {
                    if (News.fetch(look.context) > 0) show(News.all(look.context));
                } catch (Exception offline) {
                    // The saved list is on the page.
                }
            }
        }.start();
    }

    private void show(final List<News.Version> found) {
        main.post(new Runnable() {
            @Override
            public void run() {
                versions = found;
                adapter.notifyDataSetChanged();
            }
        });
    }

    private final class Rows extends BaseAdapter {
        @Override
        public int getCount() { return versions.size(); }

        @Override
        public Object getItem(int i) { return versions.get(i); }

        @Override
        public long getItemId(int i) { return i; }

        @Override
        public boolean isEnabled(int i) { return false; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            News.Version v = versions.get(i);
            boolean notYet = News.order(v.name, installed) > 0;
            LinearLayout outer = look.column();
            LinearLayout card = look.column();
            card.setPadding(look.px(22), look.px(14), look.px(22), look.px(16));
            card.setBackground(look.round(Look.PANEL, 18));
            LinearLayout head = look.row();
            head.addView(look.text(v.name, 24, v.name.equals(installed) ? look.accent : Look.TEXT, true), look.at(Look.WRAP, Look.WRAP, 0, 0, 14));
            String about = v.date;
            if (v.experimental) about += "  ·  " + Words.of("experimental");
            if (v.name.equals(installed)) about += "  ·  " + Words.of("on this unit");
            else if (notYet) about += "  ·  " + Words.of("not installed yet");
            head.addView(look.text(about, 18, Look.SOFT, false), new LinearLayout.LayoutParams(0, Look.WRAP, 1));
            card.addView(head, look.wide(0));
            for (String line : v.news) card.addView(look.text(line, 20, Look.TEXT, false), look.wide(6));
            // Only what is on the unit can be tried.
            if (!notYet) for (News.Test t : v.tests) card.addView(row(v.name, t), look.wide(12));
            outer.addView(card, look.wide(i == 0 ? 0 : 12));
            return outer;
        }
    }

    private View row(final String version, final News.Test t) {
        LinearLayout r = look.row();
        r.addView(look.text(Words.of("Try: ") + t.words, 20, Look.SOFT, false), new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        String said = News.answer(look.context, version, t.id);
        r.addView(choice("Works", version, t, true, "works".equals(said)), look.at(Look.WRAP, look.px(56), 0, 14, 0));
        r.addView(choice("Doesn't work", version, t, false, said != null && !"works".equals(said)), look.at(Look.WRAP, look.px(56), 0, 10, 0));
        return r;
    }

    private View choice(String words, final String version, final News.Test t, final boolean works, boolean chosen) {
        TextView b = look.button(Words.of(words), chosen);
        b.setSelected(chosen);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                News.answer(look.context, version, t.id, works);
                note.setText(Words.of("Thank you. Your answer goes with the log."));
                adapter.notifyDataSetChanged();
            }
        });
        return b;
    }
}
