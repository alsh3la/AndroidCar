package app.btplus.car;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.provider.Settings;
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

/** Where to: a search, home, work and the last places, beside the map app and where the location comes from. */
final class MapPage {
    private final Look look;
    private final Context context;
    private final LinearLayout root, list;
    private final EditText field;
    private final TextView home, work, app, change, source, note, allow, turns, readTurns;
    private String shown;

    MapPage(Look look) {
        this.look = look;
        context = look.context;
        root = look.row();
        LinearLayout left = look.column();

        LinearLayout top = look.row();
        field = new EditText(context);
        field.setHint(Words.of("Where to?"));
        field.setTextColor(Look.TEXT);
        field.setHintTextColor(Look.SOFT);
        field.setTextSize(TypedValue.COMPLEX_UNIT_PX, look.px(26));
        field.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        field.setBackground(look.round(Look.PANEL, 14));
        field.setPadding(look.px(20), 0, look.px(20), 0);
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
        top.addView(field, new LinearLayout.LayoutParams(0, look.px(72), 1));
        TextView go = look.button(Words.of("Go"), true);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { typed(); }
        });
        top.addView(go, look.at(Look.WRAP, look.px(72), 0, 10, 0));
        left.addView(top, look.wide(0));

        LinearLayout two = look.row();
        home = saved(Places.HOME);
        work = saved(Places.WORK);
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, look.px(80), 1);
        second.setMarginStart(look.px(10));
        two.addView(home, new LinearLayout.LayoutParams(0, look.px(80), 1));
        two.addView(work, second);
        left.addView(two, look.wide(10));

        list = look.column();
        left.addView(look.scroll(list), look.fillBelow(12));
        root.addView(left, new LinearLayout.LayoutParams(0, Look.FILL, 1));

        LinearLayout side = look.column();
        int pad = look.px(20);
        side.setPadding(pad, pad, pad, pad);
        side.setBackground(look.card(18));
        side.addView(look.text(Words.of("Map app"), 20, Look.SOFT, false), look.wide(0));
        app = look.button("", true);
        Look.oneLine(app);
        app.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Places.byPhone(context)) say("Type a place, or tap Home or Work.");
                else if (!Places.open(context)) say(Places.problem(context));
            }
        });
        side.addView(app, look.at(Look.FILL, look.px(72), 6, 0, 0));
        change = look.button(Words.of("Choose another"), false);
        change.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { choose(); }
        });
        side.addView(change, look.at(Look.FILL, look.px(60), 8, 0, 0));
        turns = look.text("", 18, Look.SOFT, false);
        side.addView(turns, look.wide(12));
        readTurns = look.button(Words.of("Allow reading the turns"), false);
        readTurns.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    context.startActivity(Guide.settings());
                } catch (RuntimeException noPage) {
                    say("This unit doesn't have that setting.");
                }
            }
        });
        side.addView(readTurns, look.at(Look.FILL, look.px(60), 8, 0, 0));
        side.addView(look.text(Words.of("Location"), 20, Look.SOFT, false), look.wide(18));
        source = look.text("", 24, Look.TEXT, true);
        side.addView(source, look.wide(2));
        note = look.text("", 18, Look.SOFT, false);
        side.addView(note, look.wide(4));
        allow = look.button("", false);
        side.addView(allow, look.at(Look.FILL, look.px(60), 10, 0, 0));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(look.px(340), Look.FILL);
        p.setMarginStart(look.px(20));
        root.addView(look.scroll(side), p);
    }

    View view() { return root; }

    private TextView saved(final String which) {
        TextView t = look.text("", 22, Look.TEXT, true);
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(look.px(20), 0, look.px(14), 0);
        t.setBackground(look.round(Look.RAISED, 14));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Places.Place p = Places.saved(context, which);
                if (p == null) edit(which);
                else go(p);
            }
        });
        t.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                edit(which);
                return true;
            }
        });
        return t;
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

    private void choose() {
        final List<Places.MapApp> all = Places.mapApps(context);
        CharSequence[] names = new CharSequence[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).name;
        new AlertDialog.Builder(context).setTitle(Words.of("Map app")).setItems(names, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int i) {
                Places.choose(context, all.get(i));
                update();
            }
        }).show();
    }

    void update() {
        write(home, Places.HOME, "Home");
        write(work, Places.WORK, "Work");
        Places.MapApp a = Places.mapApp(context);
        app.setText(a == null ? Words.of("No map app") : a.name);
        app.setContentDescription(Words.of("Open the map"));
        change.setVisibility(Places.mapApps(context).size() > 1 ? View.VISIBLE : View.GONE);
        showPlaces();
        tick();
    }

    private void write(TextView t, String which, String name) {
        Places.Place p = Places.saved(context, which);
        t.setText(Words.of(name) + "\n" + (p == null ? Words.of("Tap to set") : p.name));
        t.setTextColor(p == null ? Look.SOFT : Look.TEXT);
        look.sign(t, which.equals(Places.HOME) ? Signs.HOME : Signs.WORK, 32);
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
            TextView name = look.text(p.name, 23, Look.TEXT, false);
            Look.oneLine(name);
            name.setGravity(android.view.Gravity.CENTER_VERTICAL);
            name.setPadding(look.px(18), 0, look.px(18), 0);
            name.setBackground(look.round(Look.PANEL, 14));
            look.sign(name, Signs.PIN, 28);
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
            row.addView(gone, look.at(look.px(66), look.px(66), 0, 4, 0));
            list.addView(row, look.wide(6));
        }
    }

    /** Called every second. */
    void tick() {
        boolean google = false, iphone = Places.byPhone(context), reads = Guide.allowed(context);
        Places.MapApp chosen = Places.mapApp(context);
        if (chosen != null) google = chosen.id.equals(Guide.MAPS);
        Look.put(turns, iphone ? Words.of("Your iPhone finds the way, and only the next turn shows here. Grim has to be open when it starts.")
                : !google ? null : Words.of(reads ? "The next turn shows on the driving screen, while Google Maps guides in the background."
                : "Bluetooth+ can show the next turn by itself, so this unit doesn't have to draw the map. It only reads Google Maps' notifications."));
        readTurns.setVisibility(google && !reads ? View.VISIBLE : View.GONE);
        boolean phone = PhoneGps.on(), allowed = PhoneGps.allowed(context), location = PhoneGps.locationOn(context);
        source.setText(phone ? Words.of("From your iPhone") + "  \u00B1" + PhoneGps.accuracyMeters() + " m" : Words.of("This unit's own GPS"));
        source.setTextColor(phone ? look.accent : Look.TEXT);
        Look.put(note, !location ? Words.of("Location is off in this unit's settings.")
                : phone ? null
                : !allowed ? Words.of("To use your iPhone's instead, open Developer options, tap \"Select mock location app\" and pick Bluetooth+.")
                : Words.of("To use your iPhone's, turn on \"Be the car's GPS\" in Grim's Car screen."));
        allow.setVisibility(!location || !phone && !allowed ? View.VISIBLE : View.GONE);
        allow.setText(Words.of(location ? "Developer options" : "Turn on location"));
        final String page = location ? Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS : Settings.ACTION_LOCATION_SOURCE_SETTINGS;
        allow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    context.startActivity(new Intent(page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException noPage) {
                    say("Open it in the unit's settings.");
                }
            }
        });
    }
}
