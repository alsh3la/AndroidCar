package app.btplus.car;

import android.content.Context;
import android.content.pm.PackageManager;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.Collections;

/** The unit's own Bluetooth app: whether it is on, and how a computer can reach the unit. */
final class OriginalApp {
    static final String PACKAGE = "com.tw.bt";
    private static final int DEBUG_PORT = 5555;

    private OriginalApp() {}

    /** True when it is turned off or gone, so that Bluetooth+ has to do its background work. */
    static boolean off(Context c) {
        try {
            return !c.getPackageManager().getApplicationInfo(PACKAGE, 0).enabled;
        } catch (PackageManager.NameNotFoundException gone) {
            return true;
        }
    }

    /** Blocking. Says whether a computer on the same Wi-Fi could send the off command. */
    static String computerAccess() {
        String address = address();
        if (address == null) return "not on Wi-Fi";
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress("127.0.0.1", DEBUG_PORT), 1000);
            return "ready at " + address + ":" + DEBUG_PORT;
        } catch (Exception closed) {
            return "closed (unit's address is " + address + ")";
        } finally {
            try {
                s.close();
            } catch (Exception ignored) {
                // Nothing was sent, so nothing is lost.
            }
        }
    }

    private static String address() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address) return a.getHostAddress();
                }
            }
        } catch (Exception none) {
            // Treated as no network.
        }
        return null;
    }
}
