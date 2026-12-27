package app.btplus.car;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** The part of Setup about maps: the map app, the next turn, and where the location comes from. */
final class MapSettings {
    private final Look look;
    private final Context context;
    private final TextView app, change, turns, readTurns, source, allow;
    private final View turnsLine;

    MapSettings(Look look, LinearLayout page) {
        this.look = look;
        context = look.context;
        app = note();
        change = button("Choose another", new View.OnClickListener() {
            @Override
            public void onClick(View v) { choose(); }
        });
        page.addView(look.setting(Words.of("Map app"), app, change), look.wide(14));
        turns = note();
        readTurns = button("Allow reading the turns", new View.OnClickListener() {
            @Override
            public void onClick(View v) { open(Guide.settings(), "This unit doesn't have that setting."); }
        });
        turnsLine = look.setting(Words.of("Next turn"), turns, readTurns);
        page.addView(turnsLine, look.wide(14));
        source = note();
        allow = button("Developer options", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(new Intent(PhoneGps.locationOn(context) ? Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                        : Settings.ACTION_LOCATION_SOURCE_SETTINGS), "Open it in the unit's settings.");
            }
        });
        page.addView(look.setting(Words.of("Location"), source, allow), look.wide(14));
        update();
    }

    private TextView note() { return look.text("", 20, Look.SOFT, false); }

    private TextView button(String words, View.OnClickListener l) {
        TextView t = look.button(Words.of(words), false);
        t.setOnClickListener(l);
        return t;
    }

    private void open(Intent page, String problem) {
        try {
            context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException noPage) {
            Toast.makeText(context, Words.of(problem), Toast.LENGTH_LONG).show();
        }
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

    private void update() {
        Places.MapApp a = Places.mapApp(context);
        app.setText(a == null ? Words.of("No map app") : a.name);
        change.setVisibility(Places.mapApps(context).size() > 1 ? View.VISIBLE : View.GONE);
        tick();
    }

    /** Called every second. */
    void tick() {
        Places.MapApp chosen = Places.mapApp(context);
        boolean google = chosen != null && chosen.id.equals(Guide.MAPS), iphone = Places.byPhone(context), reads = Guide.allowed(context);
        turnsLine.setVisibility(google || iphone ? View.VISIBLE : View.GONE);
        turns.setText(Words.of(iphone ? "Your iPhone finds the way, and only the next turn shows here. Grim has to be open when it starts."
                : reads ? "The next turn shows on the driving screen, while Google Maps guides in the background."
                : "Bluetooth+ can show the next turn by itself, so this unit doesn't have to draw the map. It only reads Google Maps' notifications."));
        readTurns.setVisibility(google && !reads ? View.VISIBLE : View.GONE);
        boolean phone = PhoneGps.on(), allowed = PhoneGps.allowed(context), location = PhoneGps.locationOn(context);
        String from = phone ? Words.of("From your iPhone") + "  \u00B1" + PhoneGps.accuracyMeters() + " m" : Words.of("This unit's own GPS");
        source.setText(phone && location ? from : from + "\n" + Words.of(!location ? "Location is off in this unit's settings."
                : !allowed ? "To use your iPhone's instead, open Developer options, tap \"Select mock location app\" and pick Bluetooth+."
                : "To use your iPhone's, turn on \"Be the car's GPS\" in Grim's Car screen."));
        source.setTextColor(phone ? look.accent : Look.SOFT);
        allow.setVisibility(!location || !phone && !allowed ? View.VISIBLE : View.GONE);
        allow.setText(Words.of(location ? "Developer options" : "Turn on location"));
    }
}
