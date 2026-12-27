package app.btplus.car;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;

import java.nio.charset.Charset;
import java.text.CollationKey;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * State of the unit's Bluetooth module and the commands it takes. Everything public runs on the
 * main thread; writing to the module happens on a worker, one command at a time.
 */
final class BtLink {
    /** Commands to the module. */
    private static final int ASK_PHONE = 3, CONNECT = 6, ASK_LINK = 8, CALL = 10, CALL_SOUND = 12,
            MUSIC_KEY = 20, CONTACTS = 22, CALL_MUTE = 25, RECENT = 26, SEARCH = 28, UNIT_NAME = 30,
            PIN = 32, STOP_CONNECTING = 38, MUSIC_ON = 46, SECOND_CALL = 58;
    /** Commands to the rest of the unit. */
    private static final int CALL_ROUTE = 770, CALL_SHOWN = 1283, SONG_SHOWN = 1296,
            SCREEN_SOURCE = 40448, UNIT_SOURCE = 40465, SONG_TITLE_SHOWN = 40704, SOUND_PATH = 63488;
    /** Replies from the module. */
    private static final int PHONE = 4, LINK_CHANGED = 7, LINK = 9, CALL_STATE = 11, ROUTE = 13,
            MUSIC_STATE = 21, CONTACTS_STATE = 23, CONTACT = 24, RECENT_CALL = 27, FOUND = 29,
            NAME_REPLY = 31, PIN_REPLY = 33, RING = 47, SONG = 55, SECOND_CALL_STATE = 59,
            SONG_TIME = 71;
    /** Events from the rest of the unit. */
    private static final int WHEEL_KEY = 513, SOURCE = 769, VOICE = 40456;

    /** Call states, as the module numbers them. 3 and 4 are both an outgoing call. */
    static final int NO_CALL = 0, INCOMING = 1, ACTIVE = 2;
    private static final int HANG_UP = 0, ANSWER = 1, DECLINE = 2, DIAL = 3, TONE = 4, ASK_ALL = 255;
    private static final int BLUETOOTH = 8;
    private static final int KEY_PLAY_PAUSE = 0, KEY_PAUSE = 1, KEY_NEXT = 2, KEY_PREVIOUS = 3;
    private static final int SEARCH_START = 255, SEARCH_STOP = 0;

    private static final long COMMAND_GAP_MS = 60;
    private static final long SWITCH_TIMEOUT_MS = 2500, SWITCH_DONE_MS = 1200;
    private static final long YIELD_AFTER_MS = 1500, YIELD_MS = 1200;
    /** By hand: how long to wait for the answer about a call, and how long the line stays let go. */
    private static final long CLEAR_ASK_MS = 1200, CLEAR_MS = 4500;
    /** When to ask how a call stands after a key, in case the module's own word is late or lost. */
    private static final long[] ASK_AGAIN_MS = {3000, 6000, 12000};
    /** The unit often says nothing when a call ends, but it answers at once when asked. */
    private static final long[] ASK_ENDED_MS = {700, 1500, 3000, 6000, 12000};
    /** How often to ask while a call shows, and how soon after a sign that it may be over. */
    private static final long CALL_CHECK_MS = 5000, CALL_SIGN_MS = 500, CALL_SIGN_GAP_MS = 2000;
    /** A second press within this time doesn't end the call twice. */
    private static final long END_AGAIN_MS = 3000;
    private static final long GIVE_UP_MS = 20000, REOPEN_MS = 3000;
    /** Lists come as one reply for each line, so the screen follows them in steps. */
    private static final long LIST_STEP_MS = 250;
    /** Slower than this is worth a line in the log. */
    private static final long SLOW_MS = 150;
    private static final long CONNECT_TIMEOUT_MS = 20000;
    private static final long SEARCH_TIMEOUT_MS = 60000;

    interface Listener {
        void onBtChanged();
    }

    static final class Phone {
        final String address;
        final String name;
        /** Place in the search results, which is how the module pairs a new phone. */
        final int place;

        Phone(String address, String name, int place) {
            this.address = address;
            this.name = name;
            this.place = place;
        }

        String label() { return name == null ? Words.of("Unnamed phone") : name; }
    }

    static final class Person {
        final String name;
        final String number;

        Person(String name, String number) {
            this.name = name;
            this.number = number;
        }

        String label() { return name == null ? number : name; }
    }

    static final class Recent {
        static final int MISSED = 0, RECEIVED = 1, OUTGOING = 2;
        final Person who;
        final int kind;

        Recent(Person who, int kind) {
            this.who = who;
            this.kind = kind;
        }
    }

    private static BtLink instance;

    static BtLink get() {
        if (instance == null) instance = new BtLink(real());
        return instance;
    }

    /** The line to this unit's own Bluetooth. */
    private static Channel real() {
        return !TopwayChannel.present() && NwdChannel.present() ? new NwdChannel() : new TopwayChannel();
    }

    /** Swaps the real module for the demo, or back. Listeners must be added again. */
    static BtLink setDemo(boolean on) {
        final BtLink old = instance;
        if (old != null && (old.demo() || old.nwd())) {
            old.worker.post(new Runnable() {
                @Override
                public void run() { old.channel.close(); }
            });
        }
        instance = new BtLink(on ? new DemoChannel() : real());
        return instance;
    }

    /** Lets the demo play the person's own songs. */
    void setDemoFiles(List<SongLibrary.Song> songs) {
        if (demo()) ((DemoChannel) channel).setFiles(songs);
    }

    boolean demo() { return channel instanceof DemoChannel; }

    /** True on NWD units, where new phones are paired in the unit's own app. */
    boolean nwd() { return channel instanceof NwdChannel; }

    private final Channel channel;
    private final Handler worker;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler replies = new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message m) {
            long late = SystemClock.uptimeMillis() - m.getWhen();
            if (m.what == CALL_STATE) callStep("reply " + m.arg1 + (late > SLOW_MS ? ", waited " + late + " ms for the screen" : ""));
            else if (late > SLOW_MS && !demo()) lateReplies(late);
            onReply(m);
        }
    };
    private final List<Listener> listeners = new ArrayList<Listener>();
    private long nextCommandAt;
    /** The call keys, which go before everything else that waits. */
    private final ConcurrentLinkedQueue<Runnable> urgent = new ConcurrentLinkedQueue<Runnable>();
    /** Used on the worker only. */
    private long lastSentAt;

    private boolean opening, open;
    private String error;
    private boolean connected, playing;
    private String phoneName, phoneAddress, unitName;
    private String title, artist, album;
    private long positionMs = -1, positionAt, lengthMs;
    private final Map<String, Phone> paired = new LinkedHashMap<String, Phone>();
    private final Map<String, Phone> found = new LinkedHashMap<String, Phone>();
    private boolean searching;
    private Phone connecting;
    private String notice;
    private String pin;
    private boolean nameAnswered, pinAnswered;
    /** What the unit last said its sound source is, or -1. */
    private int source = -1;
    private int soundPath = -1;
    /** True once the speakers were asked for, until the unit reports a source. */
    private boolean soundAsked;
    /** True when the original app is off, so that its background work is ours. */
    private boolean alone;
    private boolean stateReported;
    /** What to do once the unit has switched to Bluetooth: a key to press, or -1, and whether to play. */
    private int waitingKey = -1;
    private boolean wantsPlaying;
    /** True when the unit doesn't answer a switch, so that keys no longer wait for one. */
    private boolean silentSwitch;
    private boolean playingBefore;
    private int songsHeard;

    private int call = NO_CALL;
    private Person caller, secondCaller;
    private long callSince;
    /** The call key that was pressed and that the module hasn't confirmed yet, or NOTHING. */
    private static final int NOTHING = -1;
    private int asked = NOTHING;
    private long askedAt;
    private Person dialed;
    /** A number whose call was ended before the module had begun it. */
    private String stopped;
    private long stoppedAt;
    private boolean callFailed;
    private final List<Person> contacts = new ArrayList<Person>();
    private final List<Recent> recentCalls = new ArrayList<Recent>();
    private boolean contactsLoading, listsAsked;
    private int listsVersion;

    /** For the check page: how often each reply came and its last numbers, never its text. */
    private final Map<Integer, int[]> seen = new TreeMap<Integer, int[]>();
    private final List<String> recent = new ArrayList<String>();

    BtLink(Channel channel) {
        this.channel = channel;
        HandlerThread t = new HandlerThread("bluetooth-module");
        t.start();
        worker = new Handler(t.getLooper());
    }

    void add(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    void remove(Listener l) { listeners.remove(l); }

    // ---- State ---------------------------------------------------------------------------

    boolean open() { return open; }
    boolean opening() { return opening; }
    String error() { return error; }
    boolean connected() { return connected; }
    boolean playing() { return playing; }
    /** The song's name. Grim tells it for songs whose name iOS doesn't send over Bluetooth. */
    String title() {
        String told = CarServer.toldTitle();
        return told != null ? told : title;
    }
    /** Changes whenever the phone sends another song. */
    int songsHeard() { return songsHeard; }
    String artist() { return CarServer.toldTitle() != null ? CarServer.toldArtist() : artist; }
    String album() { return CarServer.toldTitle() != null ? null : album; }
    /** Shows a new place in the song at once, before the phone reports it. */
    void moved(long ms) {
        positionMs = ms;
        positionAt = SystemClock.elapsedRealtime();
        changed();
    }
    long lengthMs() { return lengthMs; }
    String unitName() { return unitName; }
    String pin() { return pin; }
    /** True when the unit answered but has no name or no PIN any more. */
    boolean lostNameOrPin() { return nameAnswered && unitName == null || pinAnswered && pin == null; }
    /** 1 when sound comes through the original app, 0 when not, -1 when unknown. */
    int soundPath() { return soundPath; }
    int source() { return source; }
    /** A number that was just dialed counts as a call at once: the module takes a while to say so. */
    int call() { return call == NO_CALL && asked == DIAL ? 3 : call; }
    boolean inCall() { return call() != NO_CALL; }
    Person caller() { return caller == null && asked == DIAL ? dialed : caller; }
    boolean answering() { return asked == ANSWER; }
    boolean ending() { return asked == HANG_UP; }
    /** True once after a number was dialed and nothing came of it. */
    boolean takeCallFailed() {
        boolean was = callFailed;
        callFailed = false;
        return was;
    }
    Person secondCaller() { return secondCaller; }
    long callMs() { return call == ACTIVE ? SystemClock.elapsedRealtime() - callSince : 0; }
    List<Person> contacts() { return contacts; }
    List<Recent> recentCalls() { return recentCalls; }
    boolean contactsLoading() { return contactsLoading; }
    /** Changes whenever the contacts or recent calls do. */
    int listsVersion() { return listsVersion; }
    boolean searching() { return searching; }
    Phone connecting() { return connecting; }
    String notice() { return notice; }
    List<Phone> paired() { return new ArrayList<Phone>(paired.values()); }

    /** Search results that are not already in the paired list. */
    List<Phone> found() {
        List<Phone> out = new ArrayList<Phone>();
        for (Phone p : found.values()) if (!paired.containsKey(key(p.address))) out.add(p);
        return out;
    }

    String phoneName() {
        if (!connected) return null;
        if (phoneName != null) return phoneName;
        Phone p = phoneAddress == null ? null : paired.get(key(phoneAddress));
        return p == null ? null : p.name;
    }

    boolean isConnected(Phone p) {
        return connected && phoneAddress != null && key(phoneAddress).equals(key(p.address));
    }

    /** Playing position. The module reports it now and then, so it runs on in between. */
    long positionMs() {
        if (positionMs < 0) return -1;
        long p = positionMs + (playing ? SystemClock.elapsedRealtime() - positionAt : 0);
        return lengthMs > 0 ? Math.min(p, lengthMs) : p;
    }

    // ---- Commands ------------------------------------------------------------------------

    void start() {
        if (open) {
            refresh();
            return;
        }
        if (opening) return;
        opening = true;
        error = null;
        changed();
        worker.post(new Runnable() {
            @Override
            public void run() {
                final String problem = channel.open(replies);
                final int path = problem == null ? channel.ask(SOUND_PATH) : -1;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        opening = false;
                        open = problem == null;
                        error = problem;
                        soundPath = path;
                        if (!demo()) UsbLog.add(open ? "link open, sound path " + path : "link FAILED: " + problem);
                        if (open) refresh();
                        changed();
                    }
                });
            }
        });
    }

    private void refresh() {
        // The same requests that the original app starts with, and no others.
        send(ASK_LINK);
        send(ASK_PHONE, 3);
        send(CALL, ASK_ALL);
        send(UNIT_NAME);
        send(PIN);
    }

    void setAlone(boolean alone) { this.alone = alone; }

    /** Turns the unit's speakers to Bluetooth, as opening the music screen should. */
    void useBluetoothSound() {
        if (!connected || source == BLUETOOTH || soundAsked) return;
        // The original app presses play when the unit switches. That pauses a phone that already
        // plays, so what was wanted is looked after once the switch is over.
        wantsPlaying |= playing;
        askForSound();
        main.removeCallbacks(settled);
        main.postDelayed(settled, SWITCH_TIMEOUT_MS);
    }

    private void askForSound() {
        soundAsked = true;
        send(SCREEN_SOURCE, BLUETOOTH);
        send(UNIT_SOURCE, 192, BLUETOOTH);
        if (demo()) source = BLUETOOTH;
    }

    /** Runs when the unit has switched to Bluetooth, or didn't say so in time. */
    private final Runnable settled = new Runnable() {
        @Override
        public void run() {
            int key = waitingKey;
            boolean play = wantsPlaying;
            waitingKey = -1;
            wantsPlaying = soundAsked = false;
            silentSwitch = source != BLUETOOTH;
            if (!connected || call != NO_CALL || demo()) return;
            if (silentSwitch) UsbLog.add("no answer to the sound switch, source " + source);
            if (play && !playing && (stateReported || silentSwitch)) send(MUSIC_KEY, KEY_PLAY_PAUSE);
            if (key >= 0) send(MUSIC_KEY, key);
        }
    };

    /** Runs a while after play or pause was pressed. */
    private final Runnable checkKey = new Runnable() {
        @Override
        public void run() {
            if (!connected || playing != playingBefore || call != NO_CALL || demo()) return;
            // Not pressed again, because a phone that only answers late would undo it.
            UsbLog.add("play key had no effect, source " + source);
            askForSound();
            send(MUSIC_ON, 1);
            soundAsked = false;
        }
    };

    boolean bluetoothSound() { return source == BLUETOOTH; }

    /** Pauses the phone and gives the speakers back, as the original app does when it is left. */
    void leaveSound() {
        if (!open || source != BLUETOOTH && !playing && !soundAsked) return;
        soundAsked = wantsPlaying = false;
        waitingKey = -1;
        main.removeCallbacks(settled);
        main.removeCallbacks(checkKey);
        send(MUSIC_KEY, KEY_PAUSE);
        send(UNIT_SOURCE, 192, BLUETOOTH | 128);
        send(SCREEN_SOURCE, BLUETOOTH | 128);
        // The unit doesn't always tell that it switched away. Without this, the next play would
        // go to the phone but not ask for the speakers again.
        positionMs = positionMs();
        positionAt = SystemClock.elapsedRealtime();
        playing = false;
        source = demo() ? 0 : -1;
    }

    /** The phone was asked in another way to play. */
    void expectPlaying() {
        if (source == BLUETOOTH) return;
        useBluetoothSound();
        wantsPlaying = true;
    }

    void playPause() {
        if (source != BLUETOOTH && !soundAsked && !silentSwitch) {
            useBluetoothSound();
            // Play is pressed by the original app at the switch, or else once that is over.
            wantsPlaying = true;
            if (!demo()) return;
        }
        pressNow();
        send(MUSIC_KEY, KEY_PLAY_PAUSE);
        main.removeCallbacks(checkKey);
        if (stateReported) {
            playingBefore = playing;
            main.postDelayed(checkKey, SWITCH_TIMEOUT_MS);
        } else {
            playing = !playing;
        }
        changed();
    }

    /** A second press doesn't wait for the switch, and replaces what was waiting. */
    private void pressNow() {
        if (source != BLUETOOTH && silentSwitch) askForSound();
        waitingKey = -1;
        wantsPlaying = false;
    }

    /** Sends a media key by its number. Only for the seek test and what it found. */
    void mediaKey(int key) { send(MUSIC_KEY, key); }

    private int placesHeard;
    /** Changes whenever the phone tells the place in the song. */
    int placesHeard() { return placesHeard; }

    void next() { skip(KEY_NEXT); }
    void previous() { skip(KEY_PREVIOUS); }

    private void skip(int key) {
        if (source != BLUETOOTH && !soundAsked && !silentSwitch && !demo()) {
            // The phone gets the key after the switch, or the unit would drop it.
            useBluetoothSound();
            wantsPlaying = true;
            waitingKey = key;
            return;
        }
        pressNow();
        send(MUSIC_KEY, key);
    }

    // Calls

    void dial(String number) {
        String n = number == null ? "" : number.replaceAll("[^0-9+*#]", "");
        // A second tap while the first one is on its way would dial twice.
        if (n.isEmpty() || !connected || asked == DIAL) return;
        dialed = new Person(null, n);
        for (Person p : contacts) if (n.equals(p.number)) dialed = p;
        stopped = null;
        urgent(text(CALL, DIAL, n));
        ask(DIAL);
    }

    void answer() {
        urgent(command(CALL, ANSWER));
        ask(ANSWER);
    }

    void hangUp() {
        if (asked == HANG_UP && SystemClock.elapsedRealtime() - askedAt < END_AGAIN_MS) {
            // The first press is on its way. Asking tells whether it worked.
            urgent(command(CALL, ASK_ALL));
            return;
        }
        urgent(command(CALL, call == INCOMING ? DECLINE : HANG_UP));
        if (call == NO_CALL && asked == DIAL) {
            stopped = dialed.number;
            stoppedAt = SystemClock.elapsedRealtime();
            callStep("ended before it began");
            asked = NOTHING;
            main.removeCallbacks(askAgain);
            main.postDelayed(yieldLine, YIELD_AFTER_MS);
            changed();
        } else {
            ask(HANG_UP);
        }
    }

    /** Remembers a call key, so that the screen can answer it before the module does. */
    private void ask(int key) {
        asked = key;
        askedAt = SystemClock.elapsedRealtime();
        callStep(key == DIAL ? "dial pressed" : key == ANSWER ? "answer pressed" : "end pressed");
        main.removeCallbacks(yieldLine);
        main.removeCallbacks(askAgain);
        main.postDelayed(askAgain, (key == HANG_UP ? ASK_ENDED_MS : ASK_AGAIN_MS)[0]);
        changed();
        if (demo()) return;
        // Runs once the main thread has drawn the change and is free again.
        android.view.Choreographer.getInstance().postFrameCallback(new android.view.Choreographer.FrameCallback() {
            @Override
            public void doFrame(long at) {
                main.post(new Runnable() {
                    @Override
                    public void run() { callStep("screen ready"); }
                });
            }
        });
    }

    private final Runnable askAgain = new Runnable() {
        @Override
        public void run() {
            if (asked == NOTHING) return;
            long since = SystemClock.elapsedRealtime() - askedAt;
            if (since >= GIVE_UP_MS) {
                callStep("no answer from the module");
                callFailed = asked == DIAL;
                asked = NOTHING;
                changed();
                return;
            }
            send(CALL, ASK_ALL);
            long next = GIVE_UP_MS;
            long[] times = asked == HANG_UP ? ASK_ENDED_MS : ASK_AGAIN_MS;
            for (int i = times.length - 1; i >= 0; i--) if (times[i] > since) next = times[i];
            main.postDelayed(this, next - since);
        }
    };

    private long signAt;
    /** True from the first sign of a call until the original app got the chance to hear its end. */
    private boolean barMayShow;

    /** Asks whether the call that shows is still there. */
    private final Runnable checkCall = new Runnable() {
        @Override
        public void run() {
            if (call == NO_CALL && !barMayShow || !connected || demo()) return;
            send(CALL, ASK_ALL);
            main.postDelayed(this, CALL_CHECK_MS);
        }
    };

    /** The unit said something that fits the end of a call, such as music that plays again. */
    private void maybeOver(String sign) {
        long now = SystemClock.elapsedRealtime();
        if (call == NO_CALL && !barMayShow || demo() || signAt != 0 && now - signAt < CALL_SIGN_GAP_MS) return;
        signAt = now;
        callStep("may be over, " + sign);
        main.removeCallbacks(checkCall);
        main.postDelayed(checkCall, CALL_SIGN_MS);
    }

    /** The unit said something that fits a call that this app wasn't told about. */
    private void maybeBegun(String sign) {
        if (call != NO_CALL || barMayShow || !yields()) return;
        barMayShow = true;
        callStep("may have begun, " + sign);
        main.removeCallbacks(checkCall);
        main.postDelayed(checkCall, CALL_SIGN_MS);
    }

    /** For the log: what happened, and how long after the last call key. */
    private void callStep(String what) {
        if (demo()) return;
        long ms = askedAt == 0 ? -1 : SystemClock.elapsedRealtime() - askedAt;
        UsbLog.add("call: " + what + (ms < 0 || ms > 60000 ? "" : "  +" + ms + " ms"));
    }

    private long lateNotedAt;

    /** The main thread was busy when a reply came. One line for each second at most. */
    private void lateReplies(long ms) {
        long now = SystemClock.elapsedRealtime();
        if (now - lateNotedAt < 1000) return;
        lateNotedAt = now;
        UsbLog.add("screen busy: a reply waited " + ms + " ms");
    }

    void tone(char key) { send(CALL, TONE, key); }
    void moveCallSound() { send(CALL_SOUND); }
    void mute() { send(CALL_MUTE); }
    void answerSecond() { send(SECOND_CALL, 1); }
    void declineSecond() { send(SECOND_CALL, 0); }

    /** Copies the phone's contacts to the unit. The phone may ask for permission first. */
    void loadContacts() {
        contactsLoading = true;
        send(CONTACTS, 1);
        changed();
    }

    private void askLists() {
        if (listsAsked) return;
        listsAsked = true;
        send(CONTACTS, 255);
        send(CONTACTS, 127);
        send(RECENT, ASK_ALL);
    }

    // Name and PIN

    void setUnitName(String name) {
        sendText(UNIT_NAME, 0, name);
        send(UNIT_NAME);
    }

    void setPin(String code) {
        sendText(PIN, 0, code);
        send(PIN);
    }

    void search() {
        found.clear();
        searching = true;
        notice = null;
        send(SEARCH, SEARCH_START);
        main.removeCallbacks(searchTimeout);
        main.postDelayed(searchTimeout, SEARCH_TIMEOUT_MS);
        changed();
    }

    void stopSearch() {
        if (!searching) return;
        searching = false;
        main.removeCallbacks(searchTimeout);
        send(SEARCH, SEARCH_STOP);
        changed();
    }

    void connect(Phone p) {
        stopSearch();
        connecting = p;
        notice = null;
        if (p.place > 0) send(SEARCH, p.place);
        else sendText(CONNECT, 1, p.address);
        main.removeCallbacks(connectTimeout);
        main.postDelayed(connectTimeout, CONNECT_TIMEOUT_MS);
        changed();
    }

    void disconnect() {
        connecting = null;
        main.removeCallbacks(connectTimeout);
        send(CONNECT, 0);
        send(STOP_CONNECTING, 0, 0);
    }

    private final Runnable searchTimeout = new Runnable() {
        @Override
        public void run() { stopSearch(); }
    };

    private final Runnable connectTimeout = new Runnable() {
        @Override
        public void run() {
            if (connecting == null) return;
            notice = Words.of("Couldn't connect to ") + connecting.label()
                    + Words.of(". Check that its Bluetooth is on, then try again.");
            connecting = null;
            changed();
        }
    };

    private void send(int command, int... numbers) { queue(command(command, numbers)); }

    private void sendText(int command, int number, String text) { queue(text(command, number, text)); }

    private Runnable command(final int command, final int... numbers) {
        return new Runnable() {
            @Override
            public void run() {
                StringBuilder b = new StringBuilder("sent " + command);
                // The keys pressed during a call can be a code, so they stay out of the log.
                boolean key = command == CALL && numbers.length > 1;
                for (int i = 0; i < numbers.length; i++) b.append(',').append(key && i > 0 ? "key" : "" + numbers[i]);
                log(b.toString(), channel.send(command, numbers));
            }
        };
    }

    private Runnable text(final int command, final int number, final String text) {
        return new Runnable() {
            @Override
            public void run() {
                log("sent " + command + "," + number + " t" + (text == null ? 0 : text.length()),
                        channel.sendText(command, number, text));
            }
        };
    }

    private void sendBytes(final int command, final int number, final byte[] data) {
        queue(new Runnable() {
            @Override
            public void run() {
                log("sent " + command + "," + number + " b" + data.length, channel.sendBytes(command, number, data));
            }
        });
    }

    private void queue(final Runnable r) {
        nextCommandAt = Math.max(SystemClock.uptimeMillis(), nextCommandAt + COMMAND_GAP_MS);
        worker.postAtTime(new Runnable() {
            @Override
            public void run() { spaced(r); }
        }, nextCommandAt);
    }

    /** Sends before the commands that wait, in the order of the key presses. */
    private void urgent(Runnable r) {
        urgent.add(r);
        worker.postAtFrontOfQueue(new Runnable() {
            @Override
            public void run() {
                Runnable first = urgent.poll();
                if (first != null) spaced(first);
            }
        });
    }

    /** On the worker: keeps the pause between two commands. */
    private void spaced(Runnable r) {
        long wait = lastSentAt + COMMAND_GAP_MS - SystemClock.uptimeMillis();
        if (wait > 0) SystemClock.sleep(Math.min(wait, COMMAND_GAP_MS));
        long from = SystemClock.uptimeMillis();
        r.run();
        lastSentAt = SystemClock.uptimeMillis();
        if (lastSentAt - from > SLOW_MS && !demo()) UsbLog.add("the unit took " + (lastSentAt - from) + " ms for that command");
    }

    private void log(String line, String problem) {
        if (!demo()) UsbLog.add(problem == null ? line : line + "  FAILED: " + problem);
        report(problem);
    }

    private void report(final String problem) {
        if (problem == null) return;
        main.post(new Runnable() {
            @Override
            public void run() {
                error = problem;
                changed();
            }
        });
    }

    // ---- Replies -------------------------------------------------------------------------

    private void onReply(Message m) {
        String first = text(m.obj, "obj3"), second = text(m.obj, "obj4");
        note(m, first, second);
        switch (m.what) {
            case LINK_CHANGED:
                // Moving from one phone to another can come as a second "connected".
                if (m.arg1 == 2 && connected && connecting != null) setConnected(false);
                setConnected(m.arg1 == 2);
                break;
            case LINK:
                setConnected(m.arg1 >= 3 && m.arg1 <= 6);
                if (m.arg1 == 3) maybeOver("only connected");
                else if (connected && m.arg1 > 3) maybeBegun("link " + m.arg1);
                break;
            case PHONE:
                if (m.arg1 == 0) {
                    if (first != null) phoneAddress = first;
                    if (second != null) phoneName = second;
                    if (connected && phoneAddress != null) askLists();
                } else {
                    if (m.arg1 == 1) paired.clear();
                    if (first != null) paired.put(key(first), new Phone(first, second, 0));
                }
                break;
            case FOUND:
                if (m.arg1 == 0) {
                    searching = false;
                    main.removeCallbacks(searchTimeout);
                } else if (first != null) {
                    found.put(key(first), new Phone(first, second, m.arg1));
                }
                break;
            case NAME_REPLY:
                unitName = first;
                nameAnswered = true;
                break;
            case PIN_REPLY:
                pin = first;
                pinAnswered = true;
                break;
            case CALL_STATE:
                setCall(m.arg1, first, second);
                break;
            case SECOND_CALL_STATE:
                secondCaller = m.arg1 == 3 && (first != null || second != null) ? new Person(second, first) : null;
                break;
            case CONTACTS_STATE:
                contactsLoading = m.arg1 == 1;
                if (!contactsLoading) sortContacts();
                break;
            case CONTACT:
                if ((m.arg1 & 0xFFFFFF) == 0 && m.arg1 >>> 24 == 0) contacts.clear();
                if (first != null) contacts.add(new Person(second, first));
                listsVersion++;
                main.removeCallbacks(sortLater);
                main.postDelayed(sortLater, 400);
                return;
            case RECENT_CALL:
                if ((m.arg1 & 0xFFFFFF) == 0) recentCalls.clear();
                if (first != null) {
                    int flags = m.arg1 >>> 24;
                    recentCalls.add(0, new Recent(new Person(second, first), (flags & 1) == 0
                            ? Recent.OUTGOING : (flags & 2) == 0 ? Recent.MISSED : Recent.RECEIVED));
                }
                listsVersion++;
                // The unit sends one of these for each line of its list, right after a call.
                if (!listStep) {
                    listStep = true;
                    main.postDelayed(showList, LIST_STEP_MS);
                }
                return;
            case SOURCE:
                setSource(m.arg1);
                break;
            case ROUTE:
                if (alone) send(CALL_ROUTE, m.arg1);
                if (m.arg1 == 0) maybeOver("no call sound");
                else maybeBegun("call sound");
                break;
            case RING:
                if (alone && m.arg1 != 0) send(CALL_ROUTE, 2);
                break;
            case WHEEL_KEY:
                if (alone && (m.arg2 == 24 || m.arg2 == 25)) wheelKey(m.arg2 == 24, m.arg1 == 1);
                break;
            case VOICE:
                if (alone) voice(m.arg1, m.arg2, first);
                break;
            case MUSIC_STATE:
                stateReported = true;
                positionMs = positionMs();
                positionAt = SystemClock.elapsedRealtime();
                playing = m.arg1 != 0;
                if (playing) maybeOver("music plays");
                break;
            case SONG:
                setSong(first, second);
                break;
            case SONG_TIME:
                placesHeard++;
                boolean known = positionMs >= 0 && lengthMs == Math.max(0, m.arg2);
                positionMs = Math.max(0, m.arg1);
                positionAt = SystemClock.elapsedRealtime();
                lengthMs = Math.max(0, m.arg2);
                // Comes every second. The pages read the place by themselves, so nothing else has to follow.
                if (known) return;
                break;
            default:
                break;
        }
        changed();
    }

    /** The module sends artist and album as one text, "artist-#album". */
    private void setSong(String newTitle, String artistAndAlbum) {
        int cut = artistAndAlbum == null ? -1 : artistAndAlbum.lastIndexOf("-#");
        if (newTitle != null && !newTitle.equals(title)) songsHeard++;
        title = newTitle;
        artist = cut < 0 ? artistAndAlbum : clean(artistAndAlbum.substring(0, cut));
        album = cut < 0 ? null : clean(artistAndAlbum.substring(cut + 2));
        if (!stateReported) playing = title != null;
        if (!alone || title == null || demo()) return;
        // The home screen and the car's own display learn the song from the Bluetooth app.
        sendText(SONG_TITLE_SHOWN, 8, title);
        Charset wide = Charset.forName("UTF-16LE");
        sendBytes(SONG_SHOWN, 19, title.getBytes(wide));
        sendBytes(SONG_SHOWN, 3, (artistAndAlbum == null ? "" : artistAndAlbum).getBytes(wide));
        sendBytes(SONG_SHOWN, 35, title.getBytes(wide));
    }

    private boolean listStep;
    private final Runnable showList = new Runnable() {
        @Override
        public void run() {
            listStep = false;
            changed();
        }
    };

    private void setCall(int state, String number, String name) {
        if (number != null || name != null) caller = new Person(name, number);
        if (asked == DIAL && state != NO_CALL || asked == ANSWER && state != INCOMING || asked == HANG_UP && state == NO_CALL) {
            asked = NOTHING;
            main.removeCallbacks(askAgain);
        }
        if (stopped != null && state > ACTIVE && call == NO_CALL) {
            // The module began this call only after it was ended here.
            boolean same = number == null || Faces.end(number).equals(Faces.end(stopped));
            if (same && SystemClock.elapsedRealtime() - stoppedAt < GIVE_UP_MS) urgent(command(CALL, HANG_UP));
            stopped = null;
        }
        if (state != NO_CALL) {
            barMayShow = true;
        } else if (call == NO_CALL && barMayShow) {
            // The call came and went without a word to this app.
            main.removeCallbacks(checkCall);
            main.removeCallbacks(yieldLine);
            main.postDelayed(yieldLine, YIELD_AFTER_MS);
        }
        if (state == call) return;
        call = state;
        if (state == ACTIVE) callSince = SystemClock.elapsedRealtime();
        main.removeCallbacks(checkCall);
        if (state != NO_CALL) main.postDelayed(checkCall, CALL_CHECK_MS);
        if (state == NO_CALL) {
            caller = secondCaller = null;
            // While the line is let go, a part of the list would be lost.
            if (connected && !yields()) send(RECENT, ASK_ALL);
        }
        main.removeCallbacks(yieldLine);
        if (state == NO_CALL) main.postDelayed(yieldLine, YIELD_AFTER_MS);
        // Tells the rest of the unit, which mutes the radio and shows the call.
        if (alone && state <= 3) send(CALL_SHOWN, state == ACTIVE ? 3 : state == 3 ? 2 : state);
    }

    /**
     * The original app leaves its call bar on the screen when it misses the end of a call, and it
     * does so while this app holds a line of its own: stopping this app removed the bar. So the
     * question is asked once more, and this line is let go while the answer comes.
     */
    private final Runnable yieldLine = new Runnable() {
        @Override
        public void run() {
            if (inCall() || !yields()) return;
            barMayShow = false;
            send(CALL, ASK_ALL);
            letGo(YIELD_MS, null);
        }
    };

    /** Lets go of the line, asks how the call stands where only the original app hears it, and takes it back. */
    private void letGo(final long quietMs, final Runnable after) {
        queue(new Runnable() {
            @Override
            public void run() {
                String problem = null;
                if (urgent.isEmpty()) {
                    channel.close();
                    pause(quietMs / 3);
                    String unheard = urgent.isEmpty() ? TopwayChannel.askUnheard(ASK_LINK, CALL, ASK_ALL) : "skipped";
                    pause(quietMs - quietMs / 3);
                    problem = channel.open(replies);
                    if (problem != null) {
                        pause(YIELD_MS);
                        problem = channel.open(replies);
                    }
                    UsbLog.add("call bar: line let go for " + quietMs + " ms, questions "
                            + (unheard == null ? "sent" : unheard)
                            + (problem == null ? ", line open again" : ", line not opened again: " + problem));
                }
                final String result = problem;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        open = result == null;
                        error = result;
                        if (open) {
                            // Something may have happened meanwhile.
                            send(ASK_LINK);
                            send(CALL, ASK_ALL);
                            if (connected) send(RECENT, ASK_ALL);
                        } else {
                            main.postDelayed(reopen, REOPEN_MS);
                        }
                        changed();
                        if (after != null) after.run();
                    }
                });
            }

            /** Ends early when a call key is pressed. */
            private void pause(long ms) {
                for (long left = ms; left > 0 && urgent.isEmpty(); left -= 50) SystemClock.sleep(50);
            }
        });
    }

    /** Tells how clearing the original app's call bar went. */
    interface BarTeller { void tell(String words, boolean over); }

    /** By hand: never touches a call, so it first asks whether there is one. */
    void clearCallBar(final BarTeller teller) {
        if (!yields()) {
            teller.tell(Words.of(open ? "The original app is off here, so it has no call bar." : "The unit's Bluetooth isn't open."), true);
            return;
        }
        UsbLog.add("call bar: clear pressed, call " + call);
        teller.tell(Words.of("Removing the bar…"), false);
        send(CALL, ASK_ALL);
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (inCall()) {
                    teller.tell(Words.of("A call is going on. End it first."), true);
                    return;
                }
                if (!yields()) {
                    teller.tell(Words.of("The unit's Bluetooth isn't open."), true);
                    return;
                }
                main.removeCallbacks(yieldLine);
                letGo(CLEAR_MS, new Runnable() {
                    @Override
                    public void run() {
                        teller.tell(Words.of("Done. If the bar is still there, turn Bluetooth off on the phone for 10 seconds."), true);
                    }
                });
            }
        }, CLEAR_ASK_MS);
    }

    private final Runnable reopen = new Runnable() {
        @Override
        public void run() { start(); }
    };

    private boolean yields() { return open && !alone && channel instanceof TopwayChannel; }

    private void setSource(int now) {
        soundAsked = false;
        if (now == BLUETOOTH) {
            silentSwitch = false;
            if (wantsPlaying || waitingKey >= 0) {
                main.removeCallbacks(settled);
                main.postDelayed(settled, SWITCH_DONE_MS);
            }
        } else if (now > 0) {
            // The person chose the radio or something else meanwhile.
            main.removeCallbacks(settled);
            wantsPlaying = false;
            waitingKey = -1;
        }
        if (alone && now != source) {
            if (now == BLUETOOTH) send(MUSIC_KEY, KEY_PLAY_PAUSE);
            else if (source == BLUETOOTH) send(MUSIC_KEY, KEY_PAUSE);
            send(MUSIC_ON, now == BLUETOOTH ? 1 : 0);
        }
        if (now != BLUETOOTH && !stateReported) playing = false;
        source = now;
    }

    /** The call and hang-up keys on the steering wheel. */
    private void wheelKey(boolean callKey, boolean pressed) {
        if (call == INCOMING) {
            if (callKey && pressed) answer();
            else send(CALL, DECLINE);
        } else if (call != NO_CALL && !(callKey && !pressed)) {
            send(CALL, HANG_UP);
        }
    }

    /** Requests from the unit's voice control. */
    private void voice(int kind, int action, String text) {
        if (kind == 0 && action >= HANG_UP && action <= DIAL) sendText(CALL, action, text);
        else if (kind == 0 && action == TONE && text != null) tone(text.charAt(0));
        else if (kind == 1) send(MUSIC_KEY, KEY_PLAY_PAUSE);
        else if (kind == 3) send(MUSIC_KEY, KEY_NEXT);
        else if (kind == 4) send(MUSIC_KEY, KEY_PREVIOUS);
    }

    private final Runnable sortLater = new Runnable() {
        @Override
        public void run() {
            sortContacts();
            if (!demo()) UsbLog.add("contacts: " + contacts.size());
            changed();
        }
    };

    private void sortContacts() {
        // Comparing two names is slow, so each one is made into a key once.
        Collator order = Collator.getInstance();
        final Map<Person, CollationKey> keys = new IdentityHashMap<Person, CollationKey>();
        for (Person p : contacts) keys.put(p, order.getCollationKey(p.label()));
        Collections.sort(contacts, new Comparator<Person>() {
            @Override
            public int compare(Person a, Person b) { return keys.get(a).compareTo(keys.get(b)); }
        });
        listsVersion++;
    }

    private void setConnected(boolean now) {
        if (now == connected) return;
        connected = now;
        if (now) {
            connecting = null;
            notice = null;
            main.removeCallbacks(connectTimeout);
            send(ASK_PHONE, 1);
            send(ASK_PHONE, 3);
        } else {
            if (barMayShow) {
                // The phone went away during a call, which ends it too.
                main.removeCallbacks(yieldLine);
                main.postDelayed(yieldLine, YIELD_AFTER_MS);
            }
            call = NO_CALL;
            asked = NOTHING;
            stopped = null;
            main.removeCallbacks(askAgain);
            main.removeCallbacks(checkCall);
            caller = secondCaller = null;
            contacts.clear();
            recentCalls.clear();
            contactsLoading = listsAsked = soundAsked = wantsPlaying = false;
            waitingKey = -1;
            listsVersion++;
            phoneName = phoneAddress = title = artist = album = null;
            playing = false;
            positionMs = -1;
            lengthMs = 0;
        }
    }

    private void changed() {
        long from = SystemClock.uptimeMillis();
        for (Listener l : new ArrayList<Listener>(listeners)) l.onBtChanged();
        long took = SystemClock.uptimeMillis() - from;
        if (took > SLOW_MS && !demo()) UsbLog.add("screen busy: " + took + " ms to show a change");
    }

    private static String key(String address) {
        return address.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(java.util.Locale.US);
    }

    /** Reads a text from a reply: it is a plain value or a field of Topway's own object. */
    private static String text(Object o, String field) {
        if (o == null) return null;
        Object v = o;
        if (!(o instanceof String) && !(o instanceof byte[])) {
            try {
                v = o.getClass().getField(field).get(o);
            } catch (Throwable t) {
                return null;
            }
        } else if (!"obj3".equals(field)) {
            return null;
        }
        if (v instanceof byte[]) {
            v = new String((byte[]) v, Charset.forName("UTF-8"));
        }
        return v instanceof String ? clean((String) v) : null;
    }

    private static String clean(String s) {
        if (s == null) return null;
        String t = s.replace("\0", "").trim();
        return t.isEmpty() ? null : t;
    }

    // ---- Check page ----------------------------------------------------------------------

    /** Keeps numbers and text lengths only, so a photo of the page shows no names or numbers. */
    private void note(Message m, String first, String second) {
        int[] s = seen.get(m.what);
        if (s == null) seen.put(m.what, s = new int[3]);
        s[0]++;
        s[1] = m.arg1;
        s[2] = m.arg2;
        if (m.what == SONG_TIME || m.what == CONTACT || m.what == RECENT_CALL) return;
        recent.add(m.what + "(" + m.arg1 + "," + m.arg2 + ")"
                + (first == null ? "" : " t" + first.length())
                + (second == null ? "" : " t" + second.length()));
        if (!demo()) UsbLog.add("got  " + recent.get(recent.size() - 1));
        while (recent.size() > 24) recent.remove(0);
        if (recording && !isMusic(m.what) && recorded.size() < 80) {
            long at = (SystemClock.elapsedRealtime() - recordingSince) / 100;
            recorded.add(at / 10 + "." + at % 10 + "s " + recent.get(recent.size() - 1));
        }
    }

    private boolean recording;
    private long recordingSince;
    private final List<String> recorded = new ArrayList<String>();

    private static boolean isMusic(int what) {
        return what == SONG || what == SONG_TIME || what == MUSIC_STATE;
    }

    boolean recording() { return recording; }

    /** Records every reply but music, to check the ones that calls use. */
    void setRecording(boolean on) {
        recording = on;
        if (on) {
            recorded.clear();
            recordingSince = SystemClock.elapsedRealtime();
        }
        changed();
    }

    String recordedReplies() {
        StringBuilder b = new StringBuilder();
        for (String r : recorded) b.append(b.length() == 0 ? "" : "   ").append(r);
        return b.toString();
    }

    int replyCount() {
        int n = 0;
        for (int[] s : seen.values()) n += s[0];
        return n;
    }

    String recentReplies() {
        StringBuilder b = new StringBuilder();
        for (int i = recent.size() - 1; i >= 0; i--) {
            if (b.length() > 0) b.append("   ");
            b.append(recent.get(i));
        }
        return b.toString();
    }
}
