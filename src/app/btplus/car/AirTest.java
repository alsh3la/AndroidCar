package app.btplus.car;

import android.os.Handler;
import android.os.Looper;
import android.os.Message;

import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Finds out whether this unit hears the car's air conditioning. On Topway units, what a CAN box
 * tells about the car arrives as messages of the kind 1281. The test only listens: it first learns
 * which messages change by themselves, and then watches what changes while the person turns the
 * knobs. It never sends anything to the car.
 */
final class AirTest {
    interface Teller {
        void tell(String words, boolean over);
    }

    private static final int CAR = 1281;
    /** The unit's own power state and battery. They come without a CAN box, so they show that the line works. */
    private static final int POWER = 514, BATTERY = 1292;
    private static final long QUIET_MS = 10000, TURN_MS = 25000;
    private static final String HANDLER = "BluetoothPlusCar";
    /** One change can be a door or the wheel. The knob is turned several times. */
    private static final int SURE = 3;
    private static final int MOST_LINES = 60;

    private static AirTest running;

    private final Teller teller;
    private final Map<Integer, byte[]> frames = new HashMap<Integer, byte[]>();
    /** Kind and byte of what changes by itself, and how often the others changed. */
    private final Set<String> restless = new HashSet<String>();
    private final Map<String, Integer> turned = new HashMap<String, Integer>();
    private Object util;
    private boolean turning;
    private int heard, lines, own;

    private AirTest(Teller t) { teller = t; }

    static boolean testing() { return running != null; }

    static void start(Teller t) {
        if (running != null) return;
        if (!TopwayChannel.present()) {
            t.tell(Words.of("It isn't known yet how this kind of unit hears the car. The unit report helps to find out."), true);
            return;
        }
        AirTest a = new AirTest(t);
        String problem = a.open((short) CAR, (short) POWER, (short) BATTERY);
        if (problem != null) {
            UsbLog.add("air test: only the car, " + problem);
            a.close();
            problem = a.open((short) CAR);
        }
        if (problem != null) {
            UsbLog.add("air test: " + problem);
            a.close();
            t.tell(Words.of("This unit doesn't let the app listen to the car."), true);
            return;
        }
        running = a;
        UsbLog.add("air test begins");
        t.tell(Words.of("Step 1 of 2: with the engine running, don't touch anything for 10 seconds."), false);
        a.clock.postDelayed(a.next, QUIET_MS);
    }

    private final Handler clock = new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message m) {
            // The unit reuses its array.
            if (m.what == POWER || m.what == BATTERY) own++;
            if (m.what == CAR && m.obj instanceof byte[]) frame(m.arg1, ((byte[]) m.obj).clone());
        }
    };

    private final Runnable next = new Runnable() {
        @Override
        public void run() {
            if (turning) {
                end();
                return;
            }
            turning = true;
            teller.tell(Words.of("Step 2 of 2: now change the A/C temperature and fan by hand, again and again."), false);
            clock.postDelayed(this, TURN_MS);
        }
    };

    private void frame(int kind, byte[] now) {
        heard++;
        byte[] old = frames.put(kind, now);
        if (old == null) {
            // Only the length: what is in it is noted once it changes.
            log("air test: message " + kind + ", " + now.length + " bytes" + (turning ? ", new" : ""));
            if (turning) count(kind + "/new");
            return;
        }
        for (int i = 0; i < Math.min(old.length, now.length); i++) {
            if (old[i] == now[i]) continue;
            String place = kind + "/" + i;
            if (!turning) restless.add(place);
            else if (!restless.contains(place)) {
                count(place);
                log("air test: message " + kind + " byte " + i + ": " + (old[i] & 255) + " to " + (now[i] & 255));
            }
        }
    }

    private void count(String place) {
        Integer n = turned.get(place);
        turned.put(place, n == null ? 1 : n + 1);
    }

    private void log(String s) {
        if (lines++ < MOST_LINES) UsbLog.add(s);
    }

    private void end() {
        close();
        running = null;
        int most = 0;
        String which = null;
        for (Map.Entry<String, Integer> e : turned.entrySet()) {
            if (e.getValue() <= most) continue;
            most = e.getValue();
            which = e.getKey().substring(0, e.getKey().indexOf('/'));
        }
        UsbLog.add("air test ends: " + heard + " messages of " + frames.size() + " kinds, most changes " + most + (which == null ? "" : " in " + which)
                + ", " + own + " of the unit's own");
        teller.tell(heard == 0 && own == 0 ? Words.of("Nothing came at all, so the test can't tell. Try again with the engine running.")
                : heard == 0 ? Words.of("Nothing came from the car. This unit probably has no CAN box, or it is not connected.")
                : most == 0 ? Words.of("The unit hears the car, but nothing changed with the A/C.")
                : most < SURE ? Words.of("Something changed, but too little to be sure. Try again and turn the knob more often.")
                : Words.of("The unit seems to hear the A/C: message ") + which + ". " + Words.of("The details are in the USB log."), true);
    }

    private String open(short... kinds) {
        try {
            Class<?> type = Class.forName(TopwayChannel.CLASS_NAME);
            util = type.getConstructor().newInstance();
            Object result = type.getMethod("open", short[].class).invoke(util, (Object) kinds);
            if (result instanceof Integer && (Integer) result != 0) return "open returned " + result;
            type.getMethod("addHandler", String.class, Handler.class).invoke(util, HANDLER, clock);
            type.getMethod("start").invoke(util);
            return null;
        } catch (Throwable t) {
            Throwable c = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
            return c.getClass().getSimpleName();
        }
    }

    private void close() {
        clock.removeCallbacksAndMessages(null);
        if (util == null) return;
        try {
            util.getClass().getMethod("removeHandler", String.class).invoke(util, HANDLER);
        } catch (Throwable t) {
            // The line closes below either way.
        }
        for (String step : new String[]{"stop", "close"}) {
            try {
                util.getClass().getMethod(step).invoke(util);
            } catch (Throwable t) {
                UsbLog.add("air test: " + step + " failed");
            }
        }
        util = null;
    }
}
