package app.btplus.car;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The videos on the USB stick, to watch one. */
final class VideosPage {
    interface Player {
        void play(File f);
    }

    private final Look look;
    private final Player player;
    private final LinearLayout root;
    private final TextView note;
    private final BaseAdapter adapter = new Rows();
    private final Handler main = new Handler(Looper.getMainLooper());
    private List<File> videos = new ArrayList<File>();

    VideosPage(Look look, View.OnClickListener back, View.OnClickListener guests, Player player) {
        this.look = look;
        this.player = player;
        root = look.column();
        LinearLayout top = look.row();
        TextView leave = look.button(Words.of("Back"), false);
        leave.setOnClickListener(back);
        top.addView(leave, look.at(Look.WRAP, look.px(56), 0, 0, 18));
        TextView title = look.text(Words.of("Videos"), 28, Look.TEXT, true);
        top.addView(title, look.at(Look.WRAP, Look.WRAP, 0, 0, 16));
        note = look.text(Words.of("Reading the stick…"), 20, Look.SOFT, false);
        top.addView(note, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        TextView guest = look.button(Words.of("Guest mode"), false);
        guest.setOnClickListener(guests);
        top.addView(guest, look.at(Look.WRAP, look.px(56), 0, 14, 0));
        TextView again = look.button(Words.of("Refresh"), false);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { read(); }
        });
        top.addView(again, look.at(Look.WRAP, look.px(56), 0, 14, 0));
        root.addView(top, look.wide(0));
        ListView list = new ListView(look.context);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setVerticalFadingEdgeEnabled(true);
        list.setAdapter(adapter);
        root.addView(list, look.fillBelow(12));
        read();
    }

    View view() { return root; }

    void read() {
        new Thread("videos") {
            @Override
            public void run() {
                final List<File> found = Videos.all(look.context);
                // The view's own post would wait until the page is on the screen.
                main.post(new Runnable() {
                    @Override
                    public void run() { show(found); }
                });
            }
        }.start();
    }

    private void show(List<File> found) {
        videos = found;
        note.setText(found.isEmpty() ? Words.of("Put videos on the USB stick, or send one from Grim on your iPhone.") : String.valueOf(found.size()));
        adapter.notifyDataSetChanged();
    }

    private void askDelete(final File f) {
        new AlertDialog.Builder(look.context).setTitle(Words.of("Delete this video?")).setMessage(f.getName())
                .setPositiveButton(Words.of("Delete"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        f.delete();
                        read();
                    }
                }).setNegativeButton(Words.of("Cancel"), null).show();
    }

    private final class Rows extends BaseAdapter {
        @Override
        public int getCount() { return videos.size(); }

        @Override
        public Object getItem(int i) { return videos.get(i); }

        @Override
        public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            final File f = videos.get(i);
            LinearLayout frame = (LinearLayout) old;
            if (frame == null) {
                LinearLayout r = look.row();
                r.setPadding(look.px(20), look.px(10), look.px(10), look.px(10));
                r.setBackground(look.round(Look.PANEL, 20));
                ImageView sign = new ImageView(look.context);
                sign.setImageDrawable(new SignIcon(Signs.VIDEO, look.accent));
                r.addView(sign, look.at(look.px(52), look.px(52), 0, 0, 18));
                LinearLayout words = look.column();
                TextView name = look.text("", 24, Look.TEXT, false), under = look.text("", 18, Look.SOFT, false);
                Look.oneLine(name);
                Look.oneLine(under);
                words.addView(name, look.wide(0));
                words.addView(under, look.wide(0));
                r.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
                r.addView(new IconButton(look.context), look.at(look.px(64), look.px(64), 0, 8, 0));
                frame = look.column();
                frame.setPadding(0, 0, 0, look.px(8));
                frame.addView(r, look.wide(0));
            }
            LinearLayout r = (LinearLayout) frame.getChildAt(0), words = (LinearLayout) r.getChildAt(1);
            ((TextView) words.getChildAt(0)).setText(Videos.title(f));
            boolean mine = Videos.mayDelete(look.context, f);
            ((TextView) words.getChildAt(1)).setText(Videos.size(f) + "    " + (mine ? Words.of("From your iPhone") : f.getParentFile().getName()));
            r.setContentDescription(Words.of("Play video: ") + Videos.title(f));
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { player.play(f); }
            });
            IconButton gone = (IconButton) r.getChildAt(2);
            gone.setVisibility(mine ? View.VISIBLE : View.GONE);
            gone.set(Signs.DELETE, Words.of("Delete: ") + Videos.title(f), 0, Look.SOFT);
            gone.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { askDelete(f); }
            });
            return frame;
        }
    }
}
