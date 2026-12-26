package app.btplus.car;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** The quick launcher: favorites, recent apps, shortcuts and all apps, over a bar for the music. */
final class AppsPage {
    private static final int FAVORITES = 0, RECENT = 1, SHORTCUTS = 2, ALL = 3;
    /** Kept while pages come and go. */
    private static int mode = ALL;

    private final Look look;
    private final Context context;
    private final LinearLayout root;
    private final TextView[] chips;
    private final TextView edit, note, title, artist, time;
    private final IconButton play;
    private final Adapter adapter = new Adapter();
    private boolean choosing;
    private String shown;
    private List<Apps.App> items = new ArrayList<Apps.App>(), stars = new ArrayList<Apps.App>();

    AppsPage(Look look, View.OnClickListener home, View.OnClickListener drive) {
        this.look = look;
        context = look.context;
        root = look.column();
        LinearLayout top = look.row();
        String[] names = {"Favorites", "Recent", "Shortcuts", "All"};
        chips = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            chips[i] = look.text(Words.of(names[i]), 22, Look.SOFT, true);
            Look.center(chips[i]);
            chips[i].setPadding(look.px(20), 0, look.px(20), 0);
            chips[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = which;
                    update();
                }
            });
            top.addView(chips[i], look.at(Look.WRAP, look.px(60), 0, 0, 8));
        }
        top.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1));
        edit = look.button("", false);
        edit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choosing = !choosing;
                update();
            }
        });
        top.addView(edit, look.at(Look.WRAP, look.px(60), 0, 0, 0));
        root.addView(top, look.wide(0));
        note = look.text("", 20, Look.SOFT, false);
        root.addView(note, look.wide(8));

        GridView grid = new GridView(context);
        grid.setNumColumns(5);
        grid.setVerticalSpacing(look.px(6));
        grid.setHorizontalSpacing(look.px(8));
        grid.setSelector(android.R.color.transparent);
        grid.setVerticalFadingEdgeEnabled(true);
        grid.setAdapter(adapter);
        root.addView(grid, look.fillBelow(8));

        LinearLayout dock = look.row();
        dock.setBackground(look.card(26));
        dock.setPadding(look.px(14), look.px(8), look.px(24), look.px(8));
        LinearLayout music = look.row();
        LinearLayout keys = look.row();
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        IconButton previous = new IconButton(context), next = new IconButton(context);
        play = new IconButton(context);
        previous.set(IconButton.PREVIOUS, Words.of("Previous song"), 0, Look.TEXT);
        next.set(IconButton.NEXT, Words.of("Next song"), 0, Look.TEXT);
        keys.addView(previous, look.at(look.px(68), look.px(68), 0, 0, 0));
        keys.addView(play, look.at(look.px(68), look.px(68), 0, 0, 0));
        keys.addView(next, look.at(look.px(68), look.px(68), 0, 0, 0));
        previous.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { NowPlaying.previous(context); }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { NowPlaying.toggle(context); }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { NowPlaying.next(context); }
        });
        music.addView(keys, look.at(Look.WRAP, Look.WRAP, 0, 0, 14));
        LinearLayout words = look.column();
        words.setOnClickListener(drive);
        words.setContentDescription(Words.of("Driving screen"));
        title = look.text("", 20, Look.TEXT, true);
        Look.oneLine(title);
        words.addView(title, look.wide(0));
        artist = look.text("", 18, Look.SOFT, false);
        Look.oneLine(artist);
        words.addView(artist, look.wide(0));
        music.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        dock.addView(music, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        IconButton back = new IconButton(context);
        back.set(IconButton.HOME, Words.of("Home"), look.accent, Look.ON_ACCENT);
        back.setOnClickListener(home);
        dock.addView(back, look.at(look.px(72), look.px(72), 0, 20, 20));
        time = look.text("", 34, Look.TEXT, true);
        Look.end(time);
        dock.addView(time, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        root.addView(dock, look.at(Look.FILL, look.px(88), 10, 0, 0));
    }

    View view() { return root; }

    void update() {
        for (int i = 0; i < chips.length; i++) {
            chips[i].setTextColor(i == mode ? Look.ON_ACCENT : Look.SOFT);
            chips[i].setBackground(look.round(i == mode ? look.accent : Look.PANEL, 30));
        }
        edit.setText(Words.of(choosing ? "Done" : "Choose favorites"));
        stars = Apps.buttons(context);
        items = mode == FAVORITES ? stars : mode == RECENT ? Apps.recent(context) : mode == SHORTCUTS ? Apps.shortcuts(context) : Apps.all();
        Look.put(note, choosing ? Words.of("Tap to add or remove a star. The first 5 show on the Home page.")
                : !items.isEmpty() ? null : mode == FAVORITES ? Words.of("No favorites yet. Hold an app to give it a star.")
                : mode == RECENT ? Words.of("Apps that you open from here show up in this list.") : null);
        // Redrawn only when it differs, because this runs with every change of the song.
        StringBuilder now = new StringBuilder().append(choosing).append(System.identityHashCode(Apps.all()));
        for (Apps.App a : items) now.append(a.id).append(stars.contains(a)).append(a.name).append('\n');
        if (!now.toString().equals(shown)) {
            shown = now.toString();
            adapter.notifyDataSetChanged();
        }
        String song = NowPlaying.title(context);
        title.setText(song != null ? song : Words.of(BtLink.get().connected() ? "Ready to play" : "No phone connected"));
        Look.put(artist, song == null ? null : NowPlaying.artist(context));
        boolean on = NowPlaying.playing(context);
        play.set(on ? IconButton.PAUSE : IconButton.PLAY, Words.of(on ? "Pause" : "Play"), 0, Look.TEXT);
        tick();
    }

    /** Called every second. */
    void tick() { Look.say(time, DrivePage.clock(context)); }

    /** An app's icon over its name. */
    static LinearLayout tile(Look look, float size) {
        LinearLayout t = look.column();
        t.setGravity(Gravity.CENTER);
        t.setPadding(look.px(6), look.px(8), look.px(6), look.px(8));
        ImageView icon = new ImageView(look.context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams p = look.at(look.px(size), look.px(size), 0, 0, 0);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        t.addView(icon, p);
        TextView name = look.text("", 18, Look.TEXT, false);
        Look.oneLine(name);
        Look.center(name);
        t.addView(name, look.wide(6));
        return t;
    }

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() { return items.size(); }

        @Override
        public Object getItem(int i) { return items.get(i); }

        @Override
        public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            FrameLayout frame = (FrameLayout) old;
            if (frame == null) {
                frame = new FrameLayout(context);
                frame.addView(tile(look, 72), new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
                IconButton star = new IconButton(context).signPart(0.8f);
                // The whole tile takes the tap.
                star.setClickable(false);
                star.setFocusable(false);
                star.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(look.px(38), look.px(38), Gravity.TOP | Gravity.END);
                at.setMarginEnd(look.px(18));
                frame.addView(star, at);
                frame.setLayoutParams(new GridView.LayoutParams(Look.FILL, look.px(124)));
            }
            final Apps.App a = items.get(i);
            LinearLayout t = (LinearLayout) frame.getChildAt(0);
            ((ImageView) t.getChildAt(0)).setImageDrawable(a.icon);
            ((TextView) t.getChildAt(1)).setText(a.name);
            IconButton star = (IconButton) frame.getChildAt(1);
            star.set(stars.contains(a) ? Signs.STAR : Signs.STAR_EMPTY, "", 0, stars.contains(a) ? look.accent : Look.SOFT);
            star.setVisibility(choosing ? View.VISIBLE : View.GONE);
            frame.setBackground(look.round(choosing && stars.contains(a) ? Look.RAISED : 0, 18));
            frame.setContentDescription(a.name);
            frame.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (choosing) star(a);
                    else Apps.open(context, a);
                }
            });
            frame.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    star(a);
                    return true;
                }
            });
            return frame;
        }

        private void star(Apps.App a) {
            boolean on = Apps.toggle(context, a);
            if (!choosing) {
                Toast.makeText(context, a.name + ": " + Words.of(on ? "added to favorites" : "removed from favorites"),
                        Toast.LENGTH_SHORT).show();
            }
            update();
        }
    }
}
