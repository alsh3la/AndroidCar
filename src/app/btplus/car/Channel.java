package app.btplus.car;

import android.os.Handler;

/** The line to the unit's Bluetooth module. Replies arrive as messages on the handler. */
interface Channel {
    /** Opens the line. Returns null when it is open, else a short reason. */
    String open(Handler replies);

    /** Lets go of the line, so that it can be opened again. */
    void close();

    /** Sends a command with up to two numbers. Returns null when sent, else a short reason. */
    String send(int command, int... numbers);

    /** Sends a command with one number and a text. Returns null when sent, else a short reason. */
    String sendText(int command, int number, String text);

    /** Sends a command with one number and raw bytes. Returns null when sent, else a reason. */
    String sendBytes(int command, int number, byte[] data);

    /** Sends a command that answers at once with a number. Returns -1 when it can't. */
    int ask(int command);
}
