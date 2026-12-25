package app.btplus.car;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Where to: a search, home, work and the last places. The map app and the location are chosen in Setup. */
final class MapPage {
    private final Look look;
    private final Context context;
    private final LinearLayout root, list;
    private final EditText field;
    private final TextView open, notice;
    private final Card home, work;
    private String shown;

    MapPage(Look look) {
        this.look = look;
        context = look.context;
        root = look.column();

        LinearLayout top = look.row();
        top.setBackground(look.card(Look.PILL));
        top.setPaddingRelative(look.px(26), 0, look.px(8), 0);
        android.widget.ImageView lens = new android.widget.ImageView(context);
        lens.setImageDrawable(SignIcon.alone(Signs.SEARCH, Look.SOFT, look.px(28)));
        top.addView(lens, look.at(look.px(28), look.px(28), 0, 0, 0));
        field = new EditText(context);
        field.setHint(Words.of("Where to?"));
        field.setTextColor(Look.TEXT);
        field.setHintTextColor(Look.SOFT);
        field.setTextSize(TypedValue.COMPLEX_UNIT_PX, look.px(26));
        field.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        field.setBackground(null);
        field.setPadding(look.px(16), 0, look.px(16), 0);
        field.setMaxLines(1);
        field.setInputType(InputType.TYPE_CLASS_TEXT);
        field.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) typed();
                return true;
            }
        });
        top.addView(field, new LinearLayout.LayoutParams(0, look.px(76), 1));
        TextView go = look.button(Words.of("Go"), true);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { typed(); }
        });
        go.setPadding(look.px(36), 0, look.px(36), 0);
        top.addView(go, look.at(Look.WRAP, look.px(60), 0, 10, 0));
        root.addView(top, look.wide(0));

        LinearLayout two = look.row();
        home = new Card(Places.HOME, "Home", Signs.HOME);
        work = new Card(Places.WORK, "Work", Signs.WORK);
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, look.px(108), 1);
        second.setMarginStart(look.px(16));
        two.addView(home.view, new LinearLayout.LayoutParams(0, look.px(108), 1));
        two.addView(work.view, second);
        root.addView(two, look.wide(16));

        LinearLayout line = look.row();
        line.addView(look.text(Words.of("Recent"), 20, Look.SOFT, true), look.at(Look.WRAP, Look.WRAP, 0, 8, 20));
        notice = look.text(Words.of("Location is off in this unit's settings."), 20, look.accent, false);
        Look.oneLine(notice);
        line.addView(notice, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        open = look.text("", 20, look.accent, true);
        open.setGravity(android.view.Gravity.CENTER_VERTICAL);
        open.setPadding(look.px(16), 0, look.px(16), 0);
        open.setBackground(look.round(0, Look.PILL));
        open.setContentDescription(Words.of("Open the map"));
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Places.byPhone(context)) say("Type a place, or tap Home or Work.");
                else if (!Places.open(context)) say(Places.problem(context));
            }
        });
        line.addView(open, look.at(Look.WRAP, look.px(56), 0, 0, 0));
        root.addView(line, look.wide(4));
        list = look.column();
        root.addView(look.scroll(list), look.fillBelow(0));
    }

    View view() { return root; }

    /** Home or work. It never shows the address, because others can see the screen. */
    private final class Card {
        final LinearLayout view = look.row();
        private final String which, name;
        private final TextView under = look.text("", 20, Look.SOFT, false);

        Card(final String which, String name, int sign) {
            this.which = which;
            this.name = Words.of(name);
            view.setPadding(look.px(24), 0, look.px(24), 0);
            view.setBackground(look.card(28));
            android.widget.ImageView icon = new android.widget.ImageView(context);
            android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
            circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            circle.setColor(look.accent);
            icon.setBackground(circle);
            icon.setScaleType(android.widget.ImageView.ScaleType.CENTER);
            icon.setImageDrawable(SignIcon.alone(sign, Look.ON_ACCENT, look.px(32)));
            view.addView(icon, look.at(look.px(62), look.px(62), 0, 0, 20));
            LinearLayout words = look.column();
            words.addView(look.text(this.name, 26, Look.TEXT, true), look.wide(0));
            Look.oneLine(under);
            words.addView(under, look.wide(0));
            view.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Places.Place p = Places.saved(context, which);
                    if (p == null) edit(which);
                    else go(p);
                }
            });
            view.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    edit(which);
                    return true;
                }
            });
            Press.on(view);
        }

        void update() {
            under.setText(Words.of(Places.saved(context, which) == null ? "Tap to set" : "Tap to go, hold to change"));
            view.setContentDescription(name + ", " + under.getText());
        }
    }

    private void typed() {
        String s = field.getText().toString().trim();
        if (s.isEmpty()) return;
        field.setText("");
        go(new Places.Place(null, s));
    }

    private void go(Places.Place p) {
        if (!Places.go(context, p)) say(Places.problem(context));
        update();
    }

    private void say(String words) { Toast.makeText(context, Words.of(words), Toast.LENGTH_LONG).show(); }

    private void edit(final String which) {
        final EditText to = new EditText(context);
        Places.Place now = Places.saved(context, which);
        to.setText(now == null ? "" : now.to);
        to.setSelection(to.length());
        to.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(context).setTitle(Words.of(which.equals(Places.HOME) ? "Address of your home" : "Address of your work"))
                .setView(to)
                .setNegativeButton(Words.of("Cancel"), null)
                .setPositiveButton(Words.of("Save"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int button) {
                        String s = to.getText().toString().trim();
                        if (!s.isEmpty()) Places.save(context, which, new Places.Place(null, s));
                        update();
                    }
                }).show();
    }

    void update() {
        home.update();
        work.update();
        Places.MapApp a = Places.mapApp(context);
        open.setText(a == null ? Words.of("No map app") : a.name);
        showPlaces();
        tick();
    }

    private void showPlaces() {
        List<Places.Place> all = Places.recent(context);
        StringBuilder now = new StringBuilder();
        for (Places.Place p : all) now.append(p.name).append('\n').append(p.to).append('\n');
        if (now.toString().equals(shown)) return;
        shown = now.toString();
        list.removeAllViews();
        if (all.isEmpty()) {
            list.addView(look.text(Words.of("Places you go to show up here. You can also send one from Grim on your iPhone."), 20, Look.SOFT, false), look.wide(6));
        }
        for (final Places.Place p : all) {
            LinearLayout row = look.row();
            row.setBackground(look.card(24));
            TextView name = look.text(p.name, 23, Look.TEXT, false);
            Look.oneLine(name);
            name.setGravity(android.view.Gravity.CENTER_VERTICAL);
            name.setPadding(look.px(22), 0, look.px(18), 0);
            name.setBackground(look.round(0, 24));
            name.setCompoundDrawablesRelativeWithIntrinsicBounds(SignIcon.alone(Signs.PIN, look.accent, look.px(28)), null, null, null);
            name.setCompoundDrawablePadding(look.px(18));
            name.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { go(p); }
            });
            row.addView(name, new LinearLayout.LayoutParams(0, look.px(66), 1));
            IconButton gone = new IconButton(context, Signs.CLOSE, Words.of("Remove: ") + p.name, 0, Look.SOFT).signPart(0.4f);
            gone.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Places.forget(context, p);
                    update();
                }
            });
            row.addView(gone, look.at(look.px(66), look.px(66), 0, 4, 8));
            list.addView(row, look.wide(6));
        }
    }

    /** Called every second. */
    void tick() { notice.setVisibility(PhoneGps.locationOn(context) ? View.INVISIBLE : View.VISIBLE); }
}
