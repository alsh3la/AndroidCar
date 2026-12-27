package app.btplus.car;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/**
 * Keeps the phone link going while another app, such as a map, is on the screen. Without it,
 * Android closes this app when it needs the memory, and the phone finds nobody.
 */
public final class LinkService extends Service {
    /** Starts or stops it, as Setup says. Guest mode needs it too, while a video app is in front. */
    static void follow(Context c) {
        Intent i = new Intent(c, LinkService.class);
        if (CarServer.get(c).on() && CarServer.keeps(c) || Guest.on()) c.startService(i);
        else c.stopService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        UsbLog.begin(this);
        Words.load(this);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(6, new Notification.Builder(this).setSmallIcon(R.drawable.icon)
                .setContentTitle(Words.of(CarServer.get(this).on() ? "Your phone can control Bluetooth+" : "Guest mode"))
                .setPriority(Notification.PRIORITY_MIN).setContentIntent(open).build());
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        // Without an intent, Android started this again after it had closed the app.
        if (i == null) UsbLog.add("phone link: started again by Android");
        CarServer.get(this).begin();
        // The buttons on the phone also steer the music over Bluetooth.
        BtLink bt = BtLink.get();
        if (!bt.open() && !bt.opening()) bt.start();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent i) { return null; }
}
