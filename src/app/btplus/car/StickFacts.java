package app.btplus.car;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * What Setup shows of the USB stick: its themes, its videos and the saved setup. A slow stick
 * takes seconds to answer, so this is read in the background and Setup shows the last answer
 * until the new one is there.
 */
final class StickFacts {
    /** The last answer, or null before the first one. */
    static StickFacts last;

    private static boolean reading;
    private static final List<Runnable> WAITING = new ArrayList<Runnable>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    final List<Theme> themes;
    final List<File> videos;
    /** Names the videos that the unit can't play, or null. */
    final String videoProblem;
    final boolean stickIn;
    /** When the saved setup was written, or 0 without one. */
    final long savedAt;
    private final String all;

    private StickFacts(Context c) {
        themes = Theme.all(c);
        videos = IdleScreen.all(c);
        videoProblem = IdleScreen.problem(c, videos);
        stickIn = Backup.stickIsIn(c);
        File backup = Backup.find(c);
        savedAt = backup == null ? 0 : backup.lastModified();
        StringBuilder b = new StringBuilder();
        for (Theme t : themes) b.append(t.name).append(' ').append(t.accent).append(' ').append(t.background).append('\n');
        for (File f : videos) b.append(f.getPath()).append('\n');
        all = b.append(videoProblem).append(stickIn).append(savedAt).toString();
    }

    /** On the main thread. Runs the call there too, but only when something is different now. */
    static void read(Context c, Runnable different) {
        WAITING.add(different);
        if (reading) return;
        reading = true;
        final Context app = c.getApplicationContext();
        new Thread("stick-facts") {
            @Override
            public void run() {
                final StickFacts now = new StickFacts(app);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        reading = false;
                        boolean same = last != null && last.all.equals(now.all);
                        last = now;
                        List<Runnable> told = new ArrayList<Runnable>(WAITING);
                        WAITING.clear();
                        if (!same) for (Runnable r : told) r.run();
                    }
                });
            }
        }.start();
    }
}
