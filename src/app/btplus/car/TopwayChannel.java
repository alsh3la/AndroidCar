package app.btplus.car;

import android.os.Handler;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Talks to the Bluetooth module through android.tw.john.TWUtil, a class that Topway adds to
 * Android on its units. It is not in the public SDK, so it is reached by reflection.
 */
final class TopwayChannel implements Channel {
    static final String CLASS_NAME = "android.tw.john.TWUtil";
    private static final int BLUETOOTH_CHANNEL = 8;
    private static final String HANDLER = "BluetoothPlus";
    private static final int BAUD = 115200;
    /** Unit events to receive next to the module's own replies, the same as the original app's. */
    private static final short[] EVENTS = {513, 769, (short) 40456, (short) 40477};

    private Object util;

    static boolean present() {
        try {
            Class.forName(CLASS_NAME, false, TopwayChannel.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** False on units set to use Android's own Bluetooth instead of the module. */
    static boolean moduleInUse() {
        return !"0".equals(property("persist.tw.bt.module"));
    }

    static String property(String key) {
        try {
            Object v = Class.forName("android.os.SystemProperties")
                    .getMethod("get", String.class).invoke(null, key);
            return v == null ? "" : v.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    @Override
    public String open(Handler replies) {
        if (util != null) return null;
        try {
            Class<?> type = Class.forName(CLASS_NAME);
            Object u = type.getConstructor(int.class).newInstance(BLUETOOTH_CHANNEL);
            Object result;
            try {
                result = type.getMethod("open", short[].class, int.class).invoke(u, EVENTS, BAUD);
            } catch (NoSuchMethodException older) {
                result = type.getMethod("open", short[].class).invoke(u, (Object) EVENTS);
            }
            if (result instanceof Integer && (Integer) result != 0) return "open returned " + result;
            type.getMethod("start").invoke(u);
            type.getMethod("addHandler", String.class, Handler.class).invoke(u, HANDLER, replies);
            util = u;
            return null;
        } catch (Throwable t) {
            return reason(t);
        }
    }

    @Override
    public void close() {
        Object u = util;
        util = null;
        if (u == null) return;
        // In the order in which the original app does it.
        try {
            u.getClass().getMethod("removeHandler", String.class).invoke(u, HANDLER);
        } catch (Throwable t) {
            UsbLog.add("line handler not removed: " + reason(t));
        }
        for (String step : new String[]{"stop", "close"}) {
            try {
                u.getClass().getMethod(step).invoke(u);
            } catch (Throwable t) {
                UsbLog.add("line " + step + " failed: " + reason(t));
            }
        }
    }

    /**
     * Asks about the link and the call while this app's own line is closed, on a line that
     * nothing here reads. The answers are then left for the original app.
     */
    static String askUnheard(int link, int call, int number) {
        TopwayChannel quiet = new TopwayChannel();
        try {
            Class<?> type = Class.forName(CLASS_NAME);
            Object u = type.getConstructor(int.class).newInstance(BLUETOOTH_CHANNEL);
            Object result;
            try {
                result = type.getMethod("open", short[].class, int.class).invoke(u, EVENTS, BAUD);
            } catch (NoSuchMethodException older) {
                result = type.getMethod("open", short[].class).invoke(u, (Object) EVENTS);
            }
            if (result instanceof Integer && (Integer) result != 0) return "open returned " + result;
            quiet.util = u;
            String problem = quiet.send(link);
            if (problem == null) problem = quiet.send(call, number);
            quiet.util = null;
            type.getMethod("close").invoke(u);
            return problem;
        } catch (Throwable t) {
            return reason(t);
        }
    }

    @Override
    public String send(int command, int... numbers) {
        Class<?>[] types = new Class<?>[numbers.length + 1];
        Object[] values = new Object[numbers.length + 1];
        types[0] = int.class;
        values[0] = command;
        for (int i = 0; i < numbers.length; i++) {
            types[i + 1] = int.class;
            values[i + 1] = numbers[i];
        }
        return write(types, values);
    }

    @Override
    public String sendText(int command, int number, String text) {
        return write(new Class<?>[]{int.class, int.class, int.class, Object.class, Object.class},
                new Object[]{command, number, 0, text, null});
    }

    @Override
    public String sendBytes(int command, int number, byte[] data) {
        return write(new Class<?>[]{int.class, int.class, int.class, Object.class},
                new Object[]{command, number, data.length, data});
    }

    @Override
    public int ask(int command) {
        try {
            Object v = util.getClass().getMethod("write", int.class).invoke(util, command);
            return v instanceof Integer ? (Integer) v : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private String write(Class<?>[] types, Object[] values) {
        if (util == null) return "not open";
        try {
            Method m = util.getClass().getMethod("write", types);
            m.invoke(util, values);
            return null;
        } catch (Throwable t) {
            return reason(t);
        }
    }

    private static String reason(Throwable t) {
        Throwable c = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
        String m = c.getMessage();
        return c.getClass().getSimpleName() + (m == null ? "" : ": " + m);
    }
}
