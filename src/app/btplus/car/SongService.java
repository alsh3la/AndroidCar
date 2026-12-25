package app.btplus.car;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Keeps the app alive while a song plays and another app, such as a map, is on the screen. */
public final class SongService extends Service {
    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        SongLibrary.Song s = SongPlayer.get(this).song();
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(2, new Notification.Builder(this).setSmallIcon(R.drawable.icon)
                .setContentTitle(s == null ? "Songs" : s.title).setContentText(s == null ? null : s.artist)
                .setPriority(Notification.PRIORITY_LOW).setContentIntent(open).build());
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent i) { return null; }
}
