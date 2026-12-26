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

    private Avatar face;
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
        if (bt.ending()) return Words.of("Ending the call…");
        if (bt.answering()) return Words.of("Answering…");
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
            else root.addView(look.text(Words.of(
                    bt.nwd() ? "Connect your phone in the unit's original Bluetooth app to make calls."
                    : !bt.demo() && !TopwayChannel.present() ? "Calls need this unit's Bluetooth, which isn't supported yet. To help add it, open Setup > Bluetooth and save a unit report to a USB stick."
                    : "Connect a phone to make calls. Choose one on the Phones page."),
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
        face.show(p);
        state.setText((p == null || p.name == null || p.number == null ? "" : p.number + "    ") + stateText(bt));
    }

    // ---- During a call -------------------------------------------------------------------

    private void buildCall() {
        boolean incoming = bt.call() == BtLink.INCOMING, active = bt.call() == BtLink.ACTIVE;
        LinearLayout side = look.column();
        side.setGravity(Gravity.CENTER);
        face = new Avatar(look.context);
        int size = look.px(bt.secondCaller() != null ? 84 : 132);
        side.addView(face, new LinearLayout.LayoutParams(size, size));
        who = look.text("", 42, Look.TEXT, true);
        who.setMaxLines(bt.secondCaller() != null ? 1 : 2);
        who.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Look.center(who);
        side.addView(who, look.wide(14));
        state = look.text("", 24, Look.SOFT, false);
        Look.center(state);
        side.addView(state, look.wide(4));

        LinearLayout keys = look.row();
        keys.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        View.OnClickListener end = new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.hangUp(); }
        };
        if (incoming) {
            keys.addView(callKey(look, Signs.HANG_UP, "Decline", Look.HANG_UP, Look.ON_ACCENT, 116, end), callKeyPlace(210));
            keys.addView(callKey(look, Signs.PHONE, "Answer", Look.ANSWER, Look.ON_ACCENT, 116, new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.answer(); }
            }), callKeyPlace(210));
        } else {
            keys.addView(callKey(look, Signs.MUTE, "Mute", Look.RAISED, Look.TEXT, 88, new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.mute(); }
            }), callKeyPlace(150));
            keys.addView(callKey(look, Signs.HANG_UP, "Hang up", Look.HANG_UP, Look.ON_ACCENT, 104, end), callKeyPlace(150));
            keys.addView(callKey(look, Signs.SOUND, "Car / phone sound", Look.RAISED, Look.TEXT, 88, new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.moveCallSound(); }
            }), callKeyPlace(150));
        }
        side.addView(keys, look.wide(bt.secondCaller() != null ? 14 : 26));
        if (bt.secondCaller() != null) side.addView(second(), look.wide(16));
        root.addView(side, new LinearLayout.LayoutParams(0, Look.FILL, 1));
        if (active) root.addView(keypad(true), look.at(look.px(330), Look.WRAP, 0, 32, 0));
    }

    /** A round button with its name under it. */
    static View callKey(Look look, int sign, String name, int circle, int color, float size, View.OnClickListener l) {
        LinearLayout c = look.column();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        IconButton b = new IconButton(look.context, sign, Words.of(name), circle, color);
        b.setOnClickListener(l);
        c.addView(b, new LinearLayout.LayoutParams(look.px(size), look.px(size)));
        TextView t = look.text(Words.of(name), 18, Look.SOFT, false);
        Look.center(t);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        c.addView(t, look.wide(8));
        return c;
    }

    private LinearLayout.LayoutParams callKeyPlace(float width) { return look.at(look.px(width), Look.WRAP, 0, 0, 0); }

    private View second() {
        LinearLayout r = look.row();
        r.setPadding(look.px(20), look.px(10), look.px(10), look.px(10));
        r.setBackground(look.card(18));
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
        IconButton delete = new IconButton(look.context, Signs.DELETE, Words.of("Delete"), 0, Look.SOFT);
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
        line.addView(delete, look.at(look.px(60), look.px(60), 0, 8, 0));
        left.addView(line, look.wide(0));
        left.addView(keypad(false), look.wide(10));
        callButton = look.button(Words.of("Call"), Look.ANSWER);
        look.sign(callButton, Signs.PHONE, 28);
        // A sign sticks to the edge of its button, so the button is only as wide as its words.
        callButton.setContentDescription(Words.of("Call this number"));
        callButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.dial(typed); }
        });
        callButton.setPadding(look.px(104), 0, look.px(104), 0);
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
            LinearLayout t = look.row();
            t.setPadding(look.px(16), 0, look.px(16), 0);
            t.setBackground(look.card(18));
            Avatar face = new Avatar(look.context);
            face.show(who);
            t.addView(face, new LinearLayout.LayoutParams(look.px(68), look.px(68)));
            TextView name = look.text(who.label(), 24, Look.TEXT, true);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams n = new LinearLayout.LayoutParams(0, Look.WRAP, 1);
            n.setMarginStart(look.px(14));
            t.addView(name, n);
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
        e.setBackground(look.round(Look.PANEL, Look.PILL));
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
                t.setBackground(look.round(Look.PANEL, 20));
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
                r.setPaddingRelative(look.px(14), look.px(8), look.px(10), look.px(8));
                r.setMinimumHeight(look.px(76));
                r.setBackground(look.round(Look.PANEL, 20));
                r.addView(new Avatar(look.context), look.at(look.px(54), look.px(54), 0, 0, 14));
                LinearLayout words = look.column();
                TextView name = look.text("", 24, Look.TEXT, false), under = look.text("", 18, Look.SOFT, false);
                Look.oneLine(name);
                Look.oneLine(under);
                words.addView(name, look.wide(0));
                words.addView(under, look.wide(0));
                r.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
                r.addView(new IconButton(look.context), look.at(look.px(60), look.px(60), 0, 4, 0));
                IconButton call = new IconButton(look.context, Signs.PHONE, "", 0, Look.ANSWER);
                // The whole row calls: this only shows it.
                call.setClickable(false);
                call.setFocusable(false);
                call.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                r.addView(call, look.at(look.px(60), look.px(60), 0, 0, 0));
                // The row sits in a frame, because a list drops its rows' own margins.
                LinearLayout frame = look.column();
                frame.addView(r, look.at(Look.FILL, Look.WRAP, 0, 0, 0));
                frame.setPadding(0, 0, 0, look.px(8));
                r = frame;
            }
            Object item = rows.get(i);
            final boolean contact = item instanceof BtLink.Person;
            final BtLink.Person p = item instanceof BtLink.Recent ? ((BtLink.Recent) item).who : (BtLink.Person) item;
            LinearLayout inner = (LinearLayout) r.getChildAt(0), words = (LinearLayout) inner.getChildAt(1);
            Avatar face = (Avatar) inner.getChildAt(0);
            if (contact) face.show(p.name);
            else face.showSign(Signs.MISSED + ((BtLink.Recent) item).kind, ((BtLink.Recent) item).kind == BtLink.Recent.MISSED ? 0xFF8A3A33 : Look.RAISED);
            ((TextView) words.getChildAt(0)).setText(p.label());
            boolean missed = item instanceof BtLink.Recent && ((BtLink.Recent) item).kind == BtLink.Recent.MISSED;
            String under = p.name == null ? "" : p.number;
            if (item instanceof BtLink.Recent) under = Words.of(KINDS[((BtLink.Recent) item).kind]) + (under.isEmpty() ? "" : "    " + under);
            TextView second = (TextView) words.getChildAt(1);
            Look.put(second, under);
            second.setTextColor(missed ? Look.HANG_UP : Look.SOFT);
            IconButton star = (IconButton) inner.getChildAt(2);
            star.setVisibility(contact ? View.VISIBLE : View.GONE);
            boolean favorite = Favorites.has(favorites, p);
            star.set(favorite ? Signs.STAR : Signs.STAR_EMPTY, (favorite ? Words.of("Remove from favorites: ") : Words.of("Add to favorites: ")) + p.label(), 0, favorite ? look.accent : Look.SOFT);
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
