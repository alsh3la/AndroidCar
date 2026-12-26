package app.btplus.car;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Talks to the Bluetooth service of NWD units (com.bt.BTService), and answers in the numbers that
 * Topway's module uses, so that the rest of the app is the same on both.
 *
 * The service numbers its commands, and the numbers can differ between versions. They are never
 * written here: the interface is read from the unit's own Bluetooth app, and a command that it
 * doesn't have is not sent.
 */
final class NwdChannel implements Channel {
    static final String START = "com.bt.ACTION_START_SERVICE", FEATURE = "com.bt.BTFeature",
            CALLBACK = "com.bt.BTPIMCallback";
    /** The apps that show the phone and its music on these units. */
    static final String[] SCREENS = {"com.nwd.android.phone", "com.nwd.bt.music"};

    private static final String CALL = "com.bt.ACTION_BT_";
    private static final String INCOMING = CALL + "INCOMING_CALL", OUTGOING = CALL + "OUTGOING_CALL",
            TALKING = CALL + "BEGIN_CALL_ONLINE", ENDED = CALL + "END_CALL",
            SONG = "com.bt.ACTION_AVRCP_MUSIC_ID3",
            PLAYS = CALL + "MUSIC_PLAY", PAUSED = CALL + "MUSIC_PAUSE";
    private static final String[] NUMBERS = {CALL + "INCOMING_NUMBER", CALL + "OUTGOING_NUMBER"};
    private static final String[] NAMES = {CALL + "INCOMING_NAME", CALL + "OUTGOING_NAME"};
    private static final String[] LINKS = {"com.bt.ACTION_HFP_ESTABLISHED", "com.bt.ACTION_HFP_RELEASE",
            "com.bt.ACTION_A2DP_ESTABLISHED", "com.bt.ACTION_A2DP_RELEASE",
            "com.bt.ACTION_AVRCP_ESTABLISHED", "com.bt.ACTION_AVRCP_RELEASE", CALL + "CONNECTION_CHANGE"};

    /** NWD's own number for its Bluetooth music screen. */
    private static final int MUSIC_SCREEN = 15;
    private static final int LOG_RECEIVED = 0, LOG_DIALED = 1;
    private static final long QUIET_MS = 2500, COPY_MS = 8000, KEY_SHOWS_MS = 700;

    private static Context app;
    private static ServiceInfo service;
    /** The program of the unit's Bluetooth app. */
    private static ClassLoader code;

    /** Looks once for the service. Only an app that came with the unit counts. */
    static void look(Context c) {
        app = c.getApplicationContext() == null ? c : c.getApplicationContext();
        service = null;
        code = null;
        try {
            for (ResolveInfo r : app.getPackageManager().queryIntentServices(new Intent(START), 0)) {
                ServiceInfo s = r.serviceInfo;
                if (s != null && (s.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) service = s;
            }
        } catch (RuntimeException e) {
            UsbLog.add("services not listed: " + e.getClass().getSimpleName());
        }
    }

    static boolean present() { return service != null; }

    /** The app that holds the service, or null. */
    static String owner() { return service == null ? null : service.packageName; }

    /** A class of the unit's own Bluetooth app. */
    static synchronized Class<?> type(String name) throws Exception {
        if (code == null) {
            code = app.createPackageContext(owner(), Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY).getClassLoader();
        }
        return Class.forName(name, false, code);
    }

    private Class<?> feature;
    private volatile Object bt;
    private volatile boolean bound;
    private Handler out, worker;

    // All of these are used on the worker only.
    private Object callback;
    private boolean connected, muted;
    private int call, contacts, calls;
    private String number, name;
    private final Set<String> listed = new HashSet<String>();

    private final ServiceConnection line = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName which, final IBinder binder) {
            worker.post(new Runnable() {
                @Override
                public void run() { begin(binder); }
            });
        }

        @Override
        public void onServiceDisconnected(ComponentName which) {
            UsbLog.add("the unit's Bluetooth service stopped");
            worker.post(new Runnable() {
                @Override
                public void run() {
                    bt = null;
                    lost();
                }
            });
        }
    };

    private final BroadcastReceiver news = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            try {
                heard(i.getAction(), i);
            } catch (RuntimeException e) {
                UsbLog.add("news not understood: " + e.getClass().getSimpleName());
            }
        }
    };

    @Override
    public String open(Handler replies) {
        if (bound) return null;
        out = replies;
        worker = new Handler(Looper.myLooper());
        try {
            feature = type(FEATURE);
            type(FEATURE + "$Stub").getMethod("asInterface", IBinder.class);
        } catch (Throwable t) {
            return "the unit's Bluetooth commands can't be read (" + reason(t) + ")";
        }
        IntentFilter f = new IntentFilter();
        for (String a : new String[]{INCOMING, OUTGOING, TALKING, ENDED, SONG, PLAYS, PAUSED}) f.addAction(a);
        for (String[] some : new String[][]{NUMBERS, NAMES, LINKS}) for (String a : some) f.addAction(a);
        try {
            Intent i = new Intent(START).setComponent(new ComponentName(service.packageName, service.name));
            if (!app.bindService(i, line, Context.BIND_AUTO_CREATE)) {
                app.unbindService(line);
                return "the unit's Bluetooth service didn't answer";
            }
            bound = true;
            app.registerReceiver(news, f, null, worker);
            return null;
        } catch (RuntimeException e) {
            return reason(e);
        }
    }

    @Override
    public void close() {
        if (!bound) return;
        bound = false;
        try {
            if (callback != null) run("unregistPIMCallback", callback);
            app.unregisterReceiver(news);
            app.unbindService(line);
        } catch (RuntimeException e) {
            UsbLog.add("service not let go: " + reason(e));
        }
        callback = null;
        bt = null;
        worker.removeCallbacks(copied);
        worker.removeCallbacks(showKey);
    }

    /** The service answered: takes its interface, then reports how everything stands. */
    private void begin(IBinder binder) {
        if (!bound) return;
        try {
            String says = binder.getInterfaceDescriptor();
            if (!FEATURE.equals(says)) throw new IllegalStateException("another interface, " + says);
            bt = type(FEATURE + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, binder);
        } catch (Throwable t) {
            UsbLog.add("the unit's Bluetooth service can't be used: " + reason(t));
            return;
        }
        UsbLog.add("NWD Bluetooth service connected");
        listen();
        connected = false;
        checkLink();
        send(30);
        send(32);
        callState();
    }

    /** Asks the service to tell contacts, recent calls and the place in the song. */
    private void listen() {
        try {
            final Class<?> type = type(CALLBACK), stub = type(CALLBACK + "$Stub");
            type.getMethod("onGetContact", String.class, String.class);
            type.getMethod("onGetCallLog", int.class, String.class, String.class, String.class);
            type.getMethod("onGetA2dpProgress", int.class, int.class);
            final IBinder ear = new Ear(number(stub, "onGetContact"), number(stub, "onGetCallLog"),
                    number(stub, "onGetA2dpProgress"));
            callback = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, new InvocationHandler() {
                @Override
                public Object invoke(Object self, Method m, Object[] values) {
                    if ("asBinder".equals(m.getName())) return ear;
                    if ("hashCode".equals(m.getName())) return System.identityHashCode(self);
                    if ("equals".equals(m.getName())) return self == values[0];
                    return null;
                }
            });
            String problem = run("registPIMCallback", callback);
            if (problem != null) UsbLog.add("lists not available: " + problem);
        } catch (Throwable t) {
            UsbLog.add("lists not available: " + reason(t));
        }
    }

    private static int number(Class<?> stub, String method) throws Exception {
        java.lang.reflect.Field f = stub.getDeclaredField("TRANSACTION_" + method);
        f.setAccessible(true);
        return f.getInt(null);
    }

    /** Receives what the service tells. */
    private final class Ear extends Binder {
        private final int contact, log, progress;

        Ear(int contact, int log, int progress) {
            this.contact = contact;
            this.log = log;
            this.progress = progress;
            attachInterface(null, CALLBACK);
        }

        @Override
        protected boolean onTransact(int code, Parcel in, Parcel reply, int flags) throws android.os.RemoteException {
            if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) return super.onTransact(code, in, reply, flags);
            in.enforceInterface(CALLBACK);
            if (code == contact) {
                final String name = in.readString(), number = in.readString();
                worker.post(new Runnable() {
                    @Override
                    public void run() { onContact(name, number); }
                });
            } else if (code == log) {
                final int kind = in.readInt();
                final String name = in.readString(), number = in.readString(), more = in.readString();
                worker.post(new Runnable() {
                    @Override
                    public void run() { onCall(kind, name, empty(number) ? more : number); }
                });
            } else if (code == progress) {
                // Versions differ in which one comes first, but the length is never the smaller.
                int a = in.readInt(), b = in.readInt();
                reply(71, Math.min(a, b) * 1000, Math.max(a, b) * 1000, null, null);
            }
            if (reply != null) reply.writeNoException();
            return true;
        }
    }

    private void onContact(String name, String number) {
        if (empty(number) || !listed.add(number + '\n' + name)) return;
        reply(24, contacts++, 0, number.trim(), name);
        if (worker.hasMessages(COPYING)) return;
        worker.removeCallbacks(copied);
        worker.postDelayed(copied, QUIET_MS);
    }

    private static final int COPYING = 1;

    private final Runnable copied = new Runnable() {
        @Override
        public void run() { reply(23, 0, 0, null, null); }
    };

    private void onCall(int kind, String name, String number) {
        if (empty(number)) return;
        int flags = kind == LOG_DIALED ? 0 : kind == LOG_RECEIVED ? 3 : 1;
        reply(27, flags << 24 | calls++, 0, number.trim(), name);
    }

    // ---- What the unit announces -----------------------------------------------------------

    private void heard(String action, Intent i) {
        if (action == null) return;
        UsbLog.add("news " + action.substring(action.lastIndexOf('.') + 1));
        if (INCOMING.equals(action)) call(1, i);
        else if (OUTGOING.equals(action)) call(3, i);
        else if (TALKING.equals(action)) call(2, i);
        else if (ENDED.equals(action)) call(0, i);
        else if (Arrays.asList(NUMBERS).contains(action) || Arrays.asList(NAMES).contains(action)) call(call, i);
        else if (PLAYS.equals(action) || PAUSED.equals(action)) reply(21, PLAYS.equals(action) ? 1 : 0, 0, null, null);
        else if (SONG.equals(action)) reply(55, 0, 0, i.getStringExtra("extra_avrcp_id3_title"), i.getStringExtra("extra_avrcp_id3_artist"));
        else checkLink();
    }

    private void call(int state, Intent i) {
        String n = i.getStringExtra("extra_phone_number"), who = i.getStringExtra("extra_phone_name");
        if (!empty(n)) number = n;
        if (!empty(who)) name = who;
        call = state;
        tellCall();
    }

    private void tellCall() {
        if (call == 0) number = name = null;
        reply(11, call, 0, number, name);
    }

    private void callState() {
        Object now = get("getCallState");
        // The service counts 2 as dialing and 3 as talking.
        if (now instanceof Integer) call = (Integer) now == 2 ? 3 : (Integer) now == 3 ? 2 : (Integer) now == 1 ? 1 : 0;
        tellCall();
    }

    /** Announced more than once for each connection, so only a change is passed on. */
    private void checkLink() {
        boolean now = linked();
        if (now == connected) return;
        if (!now) {
            lost();
            return;
        }
        connected = true;
        reply(7, 2, 0, null, null);
        music();
    }

    private void lost() {
        connected = false;
        call = 0;
        number = name = null;
        reply(7, 0, 0, null, null);
    }

    private boolean linked() { return yes("isConnectHFP") || yes("isConnectA2DP"); }

    private void music() {
        reply(21, yes("isBTMusicPlaying") ? 1 : 0, 0, null, null);
        run("queryA2dpId3Info");
    }

    private final Runnable showKey = new Runnable() {
        @Override
        public void run() { if (bt != null) reply(21, yes("isBTMusicPlaying") ? 1 : 0, 0, null, null); }
    };

    // ---- Commands ----------------------------------------------------------------------------

    @Override
    public String send(int command, int... n) {
        // Everything is reported once the service has answered, so nothing is lost before that.
        if (bt == null) return null;
        int first = n.length > 0 ? n[0] : 0;
        switch (command) {
            case 3:
                if (first == 1) phone();
                return null;
            case 6:
                return first == 0 ? run("disConnectDevice_BC") : null;
            case 8:
                connected = linked();
                reply(9, connected ? 3 : 1, 0, null, null);
                if (connected) music();
                return null;
            case 10:
                if (first == 1) return run("answerCall");
                if (first == 0 || first == 2) return run("cancelCall");
                if (first == 4 && n.length > 1) return run("sendDTMF", (char) n[1]);
                if (first == 255) callState();
                return null;
            case 12:
                return run("changeSoundChannel");
            case 20:
                if (first != 1) claim();
                worker.removeCallbacks(showKey);
                worker.postDelayed(showKey, KEY_SHOWS_MS);
                // Both number the keys the same: play or pause, pause, next, previous.
                return run("playControl", first);
            case 22:
                return first == 127 ? null : contacts(first == 1);
            case 25:
                muted = !muted;
                return run("setMute", muted);
            case 26:
                calls = 0;
                return run("getCallLog_CB");
            case 30:
                reply(31, 0, 0, words("getLocalDeviceName"), null);
                return null;
            case 32:
                reply(33, 0, 0, words("getPinCode"), null);
                return null;
            case 40465:
                if (n.length > 1 && n[1] == 8) {
                    app.sendBroadcast(new Intent("com.nwd.action.ACTION_APP_IN_OUT").putExtra("extra_app_id", MUSIC_SCREEN)
                            .putExtra("extra_app_operation", 1).putExtra("extra_app_event", 0));
                    claim();
                    reply(769, 8, 0, null, null);
                }
                return null;
            default:
                // The rest belongs to Topway units.
                return null;
        }
    }

    /** Lets the phone's music through again: these units silence it when another app plays. */
    private void claim() {
        app.sendBroadcast(new Intent("com.nwd.ACTION_MEDIA_PLAY").putExtra("extra_app_id", MUSIC_SCREEN));
        run("setBtMusicMute", false);
    }

    private String contacts(boolean copy) {
        contacts = 0;
        listed.clear();
        worker.removeCallbacks(copied);
        worker.removeMessages(COPYING);
        if (copy) {
            reply(23, 1, 0, null, null);
            worker.sendEmptyMessageDelayed(COPYING, COPY_MS);
            worker.postDelayed(copied, COPY_MS);
            run("loadContactFromPhone");
        }
        return run("getContact_CB");
    }

    /** Tells which phone is connected. */
    private void phone() {
        Object d = get("getConnectDevice");
        if (d == null) return;
        String address = field(d, "address");
        reply(4, 0, 0, empty(address) ? "0" : address, field(d, "name"));
    }

    /** Reads a text of the unit's own device class, whichever way that version offers it. */
    private static String field(Object o, String field) {
        try {
            java.lang.reflect.Field f = o.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return (String) f.get(o);
        } catch (Throwable another) {
            try {
                return (String) o.getClass().getMethod("get" + Character.toUpperCase(field.charAt(0)) + field.substring(1)).invoke(o);
            } catch (Throwable none) {
                return null;
            }
        }
    }

    @Override
    public String sendText(int command, int number, String text) {
        if (bt == null) return "the unit's Bluetooth service isn't connected";
        if (command == 10 && number == 3) return run("dial_BC", text);
        if (command == 30) return run("setLocalDeviceName", text);
        if (command == 32) return run("setPinCode", text);
        return null;
    }

    @Override
    public String sendBytes(int command, int number, byte[] data) { return null; }

    @Override
    public int ask(int command) { return -1; }

    // ---- The unit's interface ------------------------------------------------------------------

    private boolean yes(String method) { return Boolean.TRUE.equals(get(method)); }

    private String words(String method) {
        Object v = get(method);
        return v instanceof String ? (String) v : null;
    }

    /** Null when the service doesn't have it, or can't say. */
    private Object get(String method) {
        Object service = bt;
        if (service == null) return null;
        try {
            return feature.getMethod(method).invoke(service);
        } catch (Throwable t) {
            UsbLog.add(method + " FAILED: " + reason(t));
            return null;
        }
    }

    /** Returns null when it was sent, else a short reason. */
    private String run(String method, Object... values) {
        Object service = bt;
        if (service == null) return "the unit's Bluetooth service isn't connected";
        for (Method m : feature.getMethods()) {
            if (!m.getName().equals(method) || !takes(m.getParameterTypes(), values)) continue;
            try {
                m.invoke(service, values);
                return null;
            } catch (Throwable t) {
                return method + ": " + reason(t);
            }
        }
        return "this unit has no " + method;
    }

    private static boolean takes(Class<?>[] types, Object[] values) {
        if (types.length != values.length) return false;
        for (int i = 0; i < types.length; i++) {
            Class<?> t = types[i];
            if (t == int.class) t = Integer.class;
            else if (t == boolean.class) t = Boolean.class;
            else if (t == char.class) t = Character.class;
            if (!t.isInstance(values[i])) return false;
        }
        return true;
    }

    private void reply(int what, int a, int b, String first, String second) {
        Object o = first == null && second == null ? null : new DemoChannel.Reply(first, second);
        out.sendMessage(out.obtainMessage(what, a, b, o));
    }

    private static boolean empty(String s) { return s == null || s.trim().isEmpty(); }

    private static String reason(Throwable t) {
        Throwable c = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
        String m = c.getMessage();
        return c.getClass().getSimpleName() + (m == null ? "" : ": " + m);
    }
}
