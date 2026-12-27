package app.btplus.car;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Grim-Store: the presets with their pictures. A tap asks first, and only a yes downloads and changes something. */
final class PresetsPage implements Presets.Listener {
    private static final String[] TYPES = {null, Presets.LOOK, Presets.CLOCK, Presets.WALLPAPER, Presets.ICONS, Presets.IDLE, Presets.SOUND, Presets.APP};
    private static final String[] NAMES = {"All", "Looks", "Clocks", "Wallpapers", "Icons", "Idle videos", "Start sounds", "Apps"};
    private static final int CLOCKS = 2;
    private static final int PREVIEW = 360;
    /** Kept while the page is built again, as after a new wallpaper. */
    private static int kind;
    /** What came since the store was open the last time. Null until the list was read. */
    private static Set<String> fresh;
    private static final Bitmap NONE = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565);
    private static final LruCache<String, Bitmap> pictures = new LruCache<String, Bitmap>(12);

    private final Look look;
    private final LinearLayout root;
    private final TextView note;
    private final TextView[] chips = new TextView[TYPES.length];
    private final BaseAdapter adapter = new Cards();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final Set<String> asked = new HashSet<String>();
    private final Apps.Listener icons;
    private List<Presets.Item> all = new ArrayList<Presets.Item>(), shown = new ArrayList<Presets.Item>();
    private Set<String> here = new HashSet<String>();
    private String problem = "";
    private boolean looked;

    PresetsPage(Look look, View.OnClickListener back, Apps.Listener icons) {
        this.look = look;
        this.icons = icons;
        root = look.column();
        LinearLayout top = look.row();
        TextView leave = look.button(Words.of("Back"), false);
        leave.setOnClickListener(back);
        top.addView(leave, look.at(Look.WRAP, look.px(56), 0, 0, 18));
        top.addView(look.text(Words.of("Grim-Store"), 28, Look.TEXT, true), look.at(Look.WRAP, Look.WRAP, 0, 0, 10));
        note = look.text("", 19, Look.SOFT, false);
        note.setMaxLines(2);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(0, Look.WRAP, 1);
        rest.setMarginStart(look.px(14));
        top.addView(note, rest);
        root.addView(top, look.wide(0));
        LinearLayout kinds = look.row();
        for (int i = 0; i < TYPES.length; i++) {
            final int which = i;
            chips[i] = look.text(Words.of(NAMES[i]), 20, Look.SOFT, true);
            Look.center(chips[i]);
            chips[i].setPadding(look.px(15), 0, look.px(15), 0);
            chips[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    kind = which;
                    show();
                }
            });
            kinds.addView(chips[i], look.at(Look.WRAP, look.px(52), 0, 0, 2));
        }
        android.widget.HorizontalScrollView slide = new android.widget.HorizontalScrollView(look.context);
        slide.setHorizontalScrollBarEnabled(false);
        slide.addView(kinds);
        root.addView(slide, look.wide(8));
        GridView grid = new GridView(look.context);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(look.px(14));
        grid.setVerticalSpacing(look.px(14));
        grid.setSelector(android.R.color.transparent);
        grid.setVerticalFadingEdgeEnabled(true);
        grid.setAdapter(adapter);
        root.addView(grid, look.fillBelow(10));
        Presets.listener = this;
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                if (Presets.listener == PresetsPage.this) Presets.listener = null;
                reader.shutdownNow();
            }
        });
        show();
        read(true);
    }

    View view() { return root; }

    private void read(final boolean online) {
        run(new Runnable() {
            @Override
            public void run() {
                if (!online) {
                    found(all, "", true);
                    return;
                }
                List<Presets.Item> before = Presets.saved(look.context);
                found(before, "", !before.isEmpty());
                try {
                    found(Presets.fetch(look.context), "", true);
                } catch (Presets.Problem p) {
                    found(before, Words.of(p.getMessage()), true);
                } catch (Exception offline) {
                    found(before, Words.of("GitHub can't be reached. This is the list from last time."), true);
                }
            }
        });
    }

    private void run(Runnable r) {
        try {
            reader.execute(r);
        } catch (java.util.concurrent.RejectedExecutionException pageClosed) {
            // Nobody sees it any more.
        }
    }

    private void found(final List<Presets.Item> items, final String wrong, final boolean ready) {
        final Set<String> used = Presets.here(look.context, items);
        main.post(new Runnable() {
            @Override
            public void run() {
                all = items;
                if (ready) mark(items);
                here = used;
                problem = wrong;
                looked |= ready;
                show();
            }
        });
    }

    /** The first time, everything is known already. After that, only what wasn't there before is new. */
    private void mark(List<Presets.Item> items) {
        android.content.SharedPreferences p = look.context.getSharedPreferences("presets", android.content.Context.MODE_PRIVATE);
        Set<String> seen = p.getStringSet("seen", null), now = new HashSet<String>();
        if (fresh == null) fresh = new HashSet<String>();
        for (Presets.Item i : items) {
            now.add(i.id);
            if (seen != null && !seen.contains(i.id)) fresh.add(i.id);
        }
        if (!now.isEmpty() && !now.equals(seen)) p.edit().putStringSet("seen", now).apply();
    }

    /** Opens the store with its clocks. */
    static void showClocks() { kind = CLOCKS; }

    private void show() {
        shown = new ArrayList<Presets.Item>();
        for (Presets.Item i : all) if (TYPES[kind] == null || i.type.equals(TYPES[kind])) shown.add(i);
        for (int i = 0; i < chips.length; i++) {
            chips[i].setTextColor(i == kind ? Look.ON_ACCENT : Look.SOFT);
            chips[i].setBackground(look.round(i == kind ? look.accent : 0, 28));
            chips[i].setSelected(i == kind);
        }
        Presets.Item now = Presets.working;
        String words = now != null ? now.name + ": " + (Presets.percent < 0 ? Words.of("Working…") : Words.of("Downloading… ") + Presets.percent + "%")
                : !Presets.said.isEmpty() ? Presets.said
                : !looked ? Words.of("Reading the list…")
                : !problem.isEmpty() ? problem
                : shown.isEmpty() ? Words.of("Nothing here yet. Add it to the list on GitHub.")
                : Words.of("Tap one to look at it. Nothing changes before you say yes.");
        Look.say(note, words);
        adapter.notifyDataSetChanged();
    }

    @Override
    public void onPresets(boolean done) {
        show();
        if (!done) return;
        read(false);
        Apps.load(look.context, icons);
    }

    private static String kindName(Presets.Item i) {
        return Words.of(i.type.equals(Presets.IDLE) ? "Idle video" : i.type.equals(Presets.LOOK) ? "Look" : i.type.equals(Presets.CLOCK) ? "Clock" : i.type.equals(Presets.SOUND) ? "Start sound" : i.type.equals(Presets.WALLPAPER) ? "Wallpaper" : i.type.equals(Presets.ICONS) ? "Icons" : "App");
    }

    private static int sign(Presets.Item i) {
        return i.type.equals(Presets.IDLE) ? Signs.VIDEO : i.type.equals(Presets.LOOK) ? Signs.STORE : i.type.equals(Presets.CLOCK) ? Signs.CLOCK : i.type.equals(Presets.SOUND) ? Signs.SOUND : i.type.equals(Presets.WALLPAPER) ? Signs.COVER : i.type.equals(Presets.ICONS) ? Signs.STAR : Signs.GRID;
    }

    private void picture(ImageView into, final Presets.Item i) {
        Bitmap b = pictures.get(i.preview);
        if (b == null && !i.preview.isEmpty() && asked.add(i.preview)) {
            run(new Runnable() {
                @Override
                public void run() {
                    Bitmap got = Presets.preview(look.context, i, look.px(PREVIEW));
                    pictures.put(i.preview, got == null ? NONE : got);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            asked.remove(i.preview);
                            adapter.notifyDataSetChanged();
                        }
                    });
                }
            });
        }
        boolean real = b != null && b != NONE;
        into.setScaleType(real ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.CENTER_INSIDE);
        if (real) into.setImageBitmap(b);
        else into.setImageDrawable(SignIcon.alone(sign(i), Look.SOFT, look.px(64)));
    }

    // ---- Asking --------------------------------------------------------------------------------

    private void ask(final Presets.Item i) {
        if (Presets.working != null) {
            new AlertDialog.Builder(look.context).setTitle(Words.of("Stop the download?")).setPositiveButton(Words.of("Stop"), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) { Presets.cancel(); }
            }).setNegativeButton(Words.of("Go on"), null).show();
            return;
        }
        if (fresh != null && fresh.remove(i.id)) adapter.notifyDataSetChanged();
        final boolean on = here.contains(i.id), app = i.type.equals(Presets.APP);
        LinearLayout body = look.column();
        body.setPadding(look.px(24), look.px(8), look.px(24), 0);
        ImageView big = new ImageView(look.context);
        picture(big, i);
        body.addView(big, look.at(Look.FILL, look.px(200), 0, 0, 0));
        if (!i.about.isEmpty()) body.addView(look.text(i.about, 20, Look.TEXT, false), look.wide(12));
        final String change = i.type.equals(Presets.LOOK) ? Words.of("Changes these together: ") + holds(i) + ". " + Words.of("Remove brings your own colors back.") : Words.of(i.type.equals(Presets.IDLE) ? "It is added to your idle videos. If idle video is off, it is turned on."
                : i.type.equals(Presets.CLOCK) ? "It becomes the clock of the Home page. Your other clocks stay in Clock style."
                : i.type.equals(Presets.SOUND) ? "It plays instead of the spoken welcome, for up to 15 seconds."
                : i.type.equals(Presets.WALLPAPER) ? "It replaces the wallpaper that is on now."
                : i.type.equals(Presets.ICONS) ? "It changes the icons on the Home page and in All apps."
                : "Android's installer opens after the download and asks you once more. Only install apps that you know.");
        final String from = i.type.equals(Presets.LOOK) ? "" : Words.of("From: ") + "\u2068" + i.host() + "\u2069";
        final TextView facts = look.text(on && !app ? Words.of("It is on this unit now.") : change + "\n" + from, 18, Look.SOFT, false);
        body.addView(facts, look.wide(10));
        AlertDialog.Builder b = new AlertDialog.Builder(look.context).setTitle(i.name).setView(look.scroll(body)).setNegativeButton(Words.of("Cancel"), null);
        if (i.type.equals(Presets.SOUND)) {
            b.setNeutralButton(Words.of("Listen"), null);
        }
        if (on && !app) {
            b.setPositiveButton(Words.of("Remove"), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    Presets.remove(look.context, i);
                    show();
                }
            });
        } else {
            b.setPositiveButton(Words.of(app ? "Download and install" : "Download and use"), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) { Presets.start(look.context, i); }
            });
        }
        final AlertDialog d = b.create();
        if (!on || app) {
            new Thread("preset-size") {
                @Override
                public void run() {
                    if (i.type.equals(Presets.LOOK)) return;
                    final long size = Presets.size(i);
                    if (size <= 0) return;
                    final String misfit = Presets.misfit(i, size);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            facts.setText(change + "\n" + from + ", " + (size < 1 << 20 ? Math.max(1, size >> 10) + " KB" : (size >> 20) + " MB"));
                            if (misfit == null) return;
                            facts.setText(misfit);
                            facts.setTextColor(look.accent);
                            if (d.getButton(AlertDialog.BUTTON_POSITIVE) != null) d.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                        }
                    });
                }
            }.start();
        }
        d.show();
        // This button leaves the question open, so the sound can be heard before the answer.
        if (i.type.equals(Presets.SOUND)) {
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { Presets.listen(look.context, i); }
            });
            d.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface gone) { Voice.hush(); }
            });
        }
    }

    /** The kinds of things that a look changes. */
    private String holds(Presets.Item look) {
        StringBuilder s = new StringBuilder(look.colors.isEmpty() ? "" : Words.of("Colors"));
        for (Presets.Item i : Presets.parts(look, all)) s.append(s.length() == 0 ? "" : ", ").append(kindName(i));
        return s.toString();
    }

    private final class Cards extends BaseAdapter {
        @Override
        public int getCount() { return shown.size(); }

        @Override
        public Object getItem(int i) { return shown.get(i); }

        @Override
        public long getItemId(int i) { return i; }

        @Override
        public View getView(int at, View old, ViewGroup parent) {
            LinearLayout card = (LinearLayout) old;
            if (card == null) {
                card = look.column();
                FrameLayout frame = new FrameLayout(look.context);
                frame.setBackground(look.round(Look.RAISED, 14));
                frame.setClipToOutline(true);
                ImageView p = new ImageView(look.context);
                frame.addView(p, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
                TextView used = look.text(Words.of("On this unit"), 16, Look.ON_ACCENT, true);
                used.setPadding(look.px(10), look.px(3), look.px(10), look.px(3));
                used.setBackground(look.round(look.accent, 12));
                FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(Look.WRAP, Look.WRAP, Gravity.TOP | Gravity.END);
                corner.topMargin = look.px(8);
                corner.setMarginEnd(look.px(8));
                frame.addView(used, corner);
                TextView made = look.text(Words.of("New"), 16, 0xFF1B1300, true);
                made.setPadding(look.px(10), look.px(3), look.px(10), look.px(3));
                made.setBackground(look.round(0xFFFFBE55, 12));
                FrameLayout.LayoutParams start = new FrameLayout.LayoutParams(Look.WRAP, Look.WRAP, Gravity.TOP | Gravity.START);
                start.topMargin = look.px(8);
                start.setMarginStart(look.px(8));
                frame.addView(made, start);
                card.addView(frame, look.at(Look.FILL, look.px(150), 0, 0, 0));
                TextView name = look.text("", 20, Look.TEXT, true);
                Look.oneLine(name);
                card.addView(name, look.wide(8));
                TextView kind = look.text("", 16, Look.SOFT, false);
                Look.oneLine(kind);
                card.addView(kind, look.wide(2));
                card.setPadding(look.px(10), look.px(10), look.px(10), look.px(12));
                card.setBackground(look.round(Look.PANEL, 18));
            }
            final Presets.Item i = shown.get(at);
            FrameLayout frame = (FrameLayout) card.getChildAt(0);
            picture((ImageView) frame.getChildAt(0), i);
            frame.getChildAt(1).setVisibility(here.contains(i.id) ? View.VISIBLE : View.GONE);
            frame.getChildAt(2).setVisibility(fresh != null && fresh.contains(i.id) ? View.VISIBLE : View.GONE);
            ((TextView) card.getChildAt(1)).setText(i.name);
            ((TextView) card.getChildAt(2)).setText(kindName(i));
            card.setContentDescription(i.name + ", " + kindName(i));
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { ask(i); }
            });
            return card;
        }
    }
}
