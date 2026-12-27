package app.btplus.car;

import android.content.Context;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One text file for the phone to send: which unit and version this is, the answers, the report and the log. */
final class LogForPhone {
    private LogForPhone() {}

    static String name(Context c) {
        return "bluetooth-plus-" + Build.MODEL.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", "") + "-" + News.installed(c)
                + "-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date()) + ".txt";
    }

    static byte[] text(Context c) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        String head = "Bluetooth+ " + News.installed(c) + " on " + Build.MODEL + "\nNumber: " + Updater.installedCode(c)
                + "\nLog: " + UsbLog.status() + "\n\nAnswers on What's New:\n" + News.answers(c) + "\n" + UnitReport.text(c) + "\n==== The log\n";
        all.write(head.getBytes("UTF-8"));
        UsbLog.copyTo(all);
        return all.toByteArray();
    }
}
