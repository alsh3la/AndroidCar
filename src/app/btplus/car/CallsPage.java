package app.btplus.car;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The Calls page: a dial pad with recent calls and contacts, or the call that is going on. */
final class CallsPage {
    private static final String[][] KEYS = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"*", "0", "#"}};
    private static final String[] KINDS = {"Missed", "Received", "Outgoing"};

    private final Look look;
    private final BtLink bt;
    private final LinearLayout root;
    private static final int RECENT = 0, CONTACTS = 1, FAVORITES = 2;
    private int shown = RECENT;
    private List<BtLink.Person> favorites = new ArrayList<BtLink.Person>();
    private String typed = "", search = "";
    private String shape;
    private int shownLists = -1;

    private TextView number, callButton, listNote, loadButton, who, state;
    private List<Object> rows = new ArrayList<Object>();
    private RowAdapter adapter;

    CallsPage(Look look, BtLink bt) {
        this.look = look;
        this.bt = bt;
        root = look.row();
        favorites = Favorites.all(look.context);
    }

    View view() { return root; }

    static String stateText(BtLink bt) {
        if (bt.call() == BtLink.INCOMING) return Words.of("Incoming call");
        if (bt.call() != BtLink.ACTIVE) return Words.of("Calling…");
        long s = bt.callMs() / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    void update() {
        // Rebuilt only when the page changes shape, so typing and scrolling are not lost.
        String now = bt.inCall() ? bt.call() + (bt.secondCaller() == null ? "" : "+")
                : bt.connected() ? "idle" + shown + (shown == FAVORITES ? favorites.size() : 0) : "none";
        if (!now.equals(shape)) {
            shape = now;
            root.removeAllViews();
            shownLists = -1;
            if (bt.inCall()) buildCall();
            else if (bt.connected()) buildIdle();
            else root.addView(look.text(Words.of("Connect a phone to make calls. Choose one on the Phones page."),
                        28, Look.SOFT, false), look.wide(0));
        }
        tick();
        if (!bt.inCall() && bt.connected()) updateLists();
    }

    /** Called every second, for the length of the call. */
    void tick() {
        if (!bt.inCall() || who == null) return;
        BtLink.Person p = bt.caller();
        who.setText(p == null ? Words.of("Unknown caller") : p.label());
        state.setText((p == null || p.name == null || p.number == null ? "" : p.number + "    ") + stateText(bt));
    }

    // ---- During a call -------------------------------------------------------------------

    private void buildCall() {
        boolean incoming = bt.call() == BtLink.INCOMING;
        LinearLayout side = look.column();
        side.setGravity(Gravity.CENTER_VERTICAL);
        who = look.text("", 46, Look.TEXT, true);
        who.setMaxLines(2);
        side.addView(who, look.wide(0));
        state = look.text("", 26, Look.SOFT, false);
        side.addView(state, look.wide(8));

        LinearLayout main = look.row();
        if (incoming) {
            TextView answer = look.button(Words.of("Answer"), Look.ANSWER);
            answer.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.answer(); }
            });
            main.addView(answer, look.at(look.px(200), look.px(96), 0, 0, 20));
        }
        TextView end = look.button(incoming ? Words.of("Decline") : Words.of("Hang up"), Look.HANG_UP);
        end.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.hangUp(); }
        });
        main.addView(end, look.at(look.px(200), look.px(96), 0, 0, 0));
        side.addView(main, look.wide(28));

        if (!incoming) {
            LinearLayout more = look.row();
            TextView sound = look.button(Words.of("Car / phone sound"), false);
            sound.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.moveCallSound(); }
            });
            more.addView(sound, look.at(Look.WRAP, look.px(72), 0, 0, 12));
            TextView mute = look.button(Words.of("Mute"), false);
            mute.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.mute(); }
            });
            more.addView(mute, look.at(Look.WRAP, look.px(72), 0, 0, 0));
            side.addView(more, look.wide(16));
        }
        if (bt.secondCaller() != null) side.addView(second(), look.wide(20));
        root.addView(side, new LinearLayout.LayoutParams(0, Look.FILL, 1));
        if (bt.call() == BtLink.ACTIVE) {
            root.addView(keypad(true), look.at(look.px(330), Look.WRAP, 0, 32, 0));
        }
    }

    private View second() {
        LinearLayout r = look.row();
        r.setPadding(look.px(20), look.px(10), look.px(10), look.px(10));
        r.setBackground(look.round(Look.PANEL, 14));
        TextView t = look.text(Words.of("Also calling: ") + bt.secondCaller().label(), 22, Look.TEXT, false);
        Look.oneLine(t);
        r.addView(t, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        TextView yes = look.button(Words.of("Switch"), false), no = look.button(Words.of("Decline"), false);
        yes.setContentDescription(Words.of("Switch to the second call"));
        no.setContentDescription(Words.of("Decline the second call"));
        yes.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.answerSecond(); }
        });
        no.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.declineSecond(); }
        });
        r.addView(yes, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        r.addView(no, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        return r;
    }

    // ---- Between calls -------------------------------------------------------------------

    private void buildIdle() {
        LinearLayout left = look.column();
        LinearLayout line = look.row();
        number = look.text("", 32, Look.TEXT, true);
        Look.oneLine(number);
        line.addView(number, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        TextView delete = look.button(Words.of("Delete"), false);
        delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!typed.isEmpty()) type(typed.substring(0, typed.length() - 1));
            }
        });
        delete.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                type("");
                return true;
            }
        });
        line.addView(delete, look.at(Look.WRAP, look.px(60), 0, 8, 0));
        left.addView(line, look.wide(0));
        left.addView(keypad(false), look.wide(10));
        callButton = look.button(Words.of("Call"), Look.ANSWER);
        callButton.setContentDescription(Words.of("Call this number"));
        callButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.dial(typed); }
        });
        left.addView(callButton, look.at(Look.FILL, look.px(72), 10, 0, 0));
        type(typed);
        root.addView(left, look.at(look.px(330), Look.FILL, 0, 0, 40));

        LinearLayout right = look.column();
        LinearLayout tabs = look.row();
        tabs.addView(tab("Recent", RECENT), look.at(Look.WRAP, look.px(60), 0, 0, 8));
        tabs.addView(tab("Contacts", CONTACTS), look.at(Look.WRAP, look.px(60), 0, 0, 8));
        tabs.addView(tab("Favorites", FAVORITES), look.at(Look.WRAP, look.px(60), 0, 0, 8));
        tabs.addView(new View(look.context), new LinearLayout.LayoutParams(0, 1, 1));
        loadButton = look.button(Words.of("Copy from phone"), false);
        loadButton.setPadding(look.px(16), 0, look.px(16), 0);
        loadButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.loadContacts(); }
        });
        loadButton.setVisibility(shown == CONTACTS ? View.VISIBLE : View.GONE);
        tabs.addView(loadButton, look.at(Look.WRAP, look.px(60), 0, 0, 0));
        right.addView(tabs, look.wide(0));
        if (shown == CONTACTS) right.addView(searchField(), look.at(Look.FILL, look.px(60), 12, 0, 0));
        listNote = look.text("", 20, Look.SOFT, false);
        right.addView(listNote, look.wide(12));
        if (shown == FAVORITES) {
            adapter = null;
            Look.put(listNote, favorites.isEmpty() ? Words.of("No favorites yet. Tap the star next to a contact.") : null);
            right.addView(look.scroll(favoriteKeys()), look.fillBelow(8));
            root.addView(right, new LinearLayout.LayoutParams(0, Look.FILL, 1));
            return;
        }
        ListView list = new ListView(look.context);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        adapter = new RowAdapter();
        list.setAdapter(adapter);
        right.addView(list, look.fillBelow(8));
        root.addView(right, new LinearLayout.LayoutParams(0, Look.FILL, 1));
    }

    /** Two big keys on each line. */
    private View favoriteKeys() {
        LinearLayout all = look.column();
        LinearLayout line = null;
        for (int i = 0; i < favorites.size() + favorites.size() % 2; i++) {
            if (i % 2 == 0) all.addView(line = look.row(), look.wide(i == 0 ? 0 : 12));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, look.px(120), 1);
            if (i % 2 == 1) p.setMarginStart(look.px(12));
            if (i == favorites.size()) {
                line.addView(new View(look.context), p);
                break;
            }
            final BtLink.Person who = favorites.get(i);
            TextView t = look.text(who.label(), 28, Look.TEXT, true);
            Look.center(t);
            t.setMaxLines(2);
            t.setPadding(look.px(14), 0, look.px(14), 0);
            t.setBackground(look.round(Look.RAISED, 18));
            t.setContentDescription(Words.of("Call ") + who.label());
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.dial(who.number); }
            });
            line.addView(t, p);
        }
        return all;
    }

    private View tab(String words, final int which) {
        boolean on = which == shown;
        TextView t = look.text(Words.of(words), 22, on ? Look.ON_ACCENT : Look.SOFT, true);
        Look.center(t);
        t.setPadding(look.px(18), 0, look.px(18), 0);
        t.setBackground(look.round(on ? look.accent : Look.PANEL, 30));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shown = which;
                update();
            }
        });
        return t;
    }

    private View searchField() {
        EditText e = new EditText(look.context);
        e.setText(search);
        e.setHint(Words.of("Search contacts"));
        e.setTextColor(Look.TEXT);
        e.setHintTextColor(Look.SOFT);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, look.px(22));
        e.setBackground(look.round(Look.PANEL, 14));
        e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        e.setPadding(look.px(20), 0, look.px(20), 0);
        e.setMaxLines(1);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                search = s.toString();
                shownLists = -1;
                updateLists();
            }
        });
        return e;
    }

    private void updateLists() {
        if (adapter == null) return;
        loadButton.setText(bt.contactsLoading() ? Words.of("Copying…") : Words.of("Copy from phone"));
        loadButton.setEnabled(!bt.contactsLoading());
        if (shownLists == bt.listsVersion()) return;
        shownLists = bt.listsVersion();
        rows = new ArrayList<Object>();
        if (shown == CONTACTS) {
            String words = search.trim().toLowerCase(Locale.getDefault());
            for (BtLink.Person p : bt.contacts()) {
                if (words.isEmpty() || p.label().toLowerCase(Locale.getDefault()).contains(words)
                        || p.number.contains(words)) rows.add(p);
            }
        } else {
            rows.addAll(bt.recentCalls());
        }
        Look.put(listNote, !rows.isEmpty() ? null : shown == RECENT ? Words.of("No recent calls.")
                : bt.contacts().isEmpty() ? Words.of("No contacts yet. Tap \"Copy from phone\", and allow it on your phone if it asks.")
                : Words.of("No contact matches."));
        adapter.notifyDataSetChanged();
    }

    // ---- Parts ---------------------------------------------------------------------------

    private View keypad(final boolean tones) {
        LinearLayout pad = look.column();
        pad.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for (String[] keys : KEYS) {
            LinearLayout line = look.row();
            for (int i = 0; i < 3; i++) {
                final String key = keys[i];
                TextView t = look.text(key, 30, Look.TEXT, true);
                Look.center(t);
                t.setBackground(look.round(Look.PANEL, 14));
                t.setContentDescription("Key " + key);
                t.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (tones) bt.tone(key.charAt(0));
                        else type(typed + key);
                    }
                });
                if ("0".equals(key) && !tones) {
                    t.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            type(typed + "+");
                            return true;
                        }
                    });
                }
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, look.px(64), 1);
                p.leftMargin = i == 0 ? 0 : look.px(8);
                line.addView(t, p);
            }
            pad.addView(line, look.wide(pad.getChildCount() == 0 ? 0 : 8));
        }
        return pad;
    }

    private void type(String now) {
        typed = now;
        number.setText(now.isEmpty() ? Words.of("Enter a number") : now);
        number.setTextColor(now.isEmpty() ? Look.SOFT : Look.TEXT);
        number.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, look.px(now.isEmpty() ? 22 : 30));
        callButton.setAlpha(now.isEmpty() ? 0.35f : 1f);
        callButton.setEnabled(!now.isEmpty());
    }

    private final class RowAdapter extends BaseAdapter {
        @Override
        public int getCount() { return rows.size(); }

        @Override
        public Object getItem(int i) { return rows.get(i); }

        @Override
        public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            LinearLayout r = (LinearLayout) old;
            if (r == null) {
                r = look.row();
                r.setPadding(look.px(18), look.px(8), look.px(18), look.px(8));
                r.setMinimumHeight(look.px(76));
                r.setBackground(look.round(Look.PANEL, 14));
                LinearLayout words = look.column();
                TextView name = look.text("", 24, Look.TEXT, false), under = look.text("", 18, Look.SOFT, false);
                Look.oneLine(name);
                Look.oneLine(under);
                words.addView(name, look.wide(0));
                words.addView(under, look.wide(0));
                r.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
                TextView star = look.text("", 30, look.accent, false);
                Look.center(star);
                r.addView(star, look.at(look.px(64), look.px(60), 0, 8, 0));
                r.addView(look.text(Words.of("Call"), 20, look.accent, true), look.at(Look.WRAP, Look.WRAP, 0, 12, 0));
                // The row sits in a frame, because a list drops its rows' own margins.
                LinearLayout frame = look.column();
                frame.addView(r, look.at(Look.FILL, Look.WRAP, 0, 0, 0));
                frame.setPadding(0, 0, 0, look.px(8));
                r = frame;
            }
            Object item = rows.get(i);
            final boolean contact = item instanceof BtLink.Person;
            final BtLink.Person p = item instanceof BtLink.Recent ? ((BtLink.Recent) item).who : (BtLink.Person) item;
            LinearLayout inner = (LinearLayout) r.getChildAt(0), words = (LinearLayout) inner.getChildAt(0);
            ((TextView) words.getChildAt(0)).setText(p.label());
            boolean missed = item instanceof BtLink.Recent && ((BtLink.Recent) item).kind == BtLink.Recent.MISSED;
            String under = p.name == null ? "" : p.number;
            if (item instanceof BtLink.Recent) under = Words.of(KINDS[((BtLink.Recent) item).kind]) + (under.isEmpty() ? "" : "    " + under);
            TextView second = (TextView) words.getChildAt(1);
            Look.put(second, under);
            second.setTextColor(missed ? Look.HANG_UP : Look.SOFT);
            TextView star = (TextView) inner.getChildAt(1);
            star.setVisibility(contact ? View.VISIBLE : View.GONE);
            boolean favorite = Favorites.has(favorites, p);
            star.setText(favorite ? "\u2605" : "\u2606");
            star.setContentDescription((favorite ? Words.of("Remove from favorites: ") : Words.of("Add to favorites: ")) + p.label());
            star.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Favorites.toggle(look.context, p);
                    favorites = Favorites.all(look.context);
                    notifyDataSetChanged();
                }
            });
            inner.setContentDescription(Words.of("Call ") + p.label());
            inner.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.dial(p.number); }
            });
            return r;
        }
    }
}
