package app.btplus.car;

import android.content.Context;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Secure connections on an old Android. Its list of certificate authorities ends with the year it
 * was made, and sites such as GitHub have moved to newer ones. The app brings the public ones that
 * are missing, from Mozilla's list. Every other check stays: the chain, the dates and the name.
 */
final class Roots {
    private static final String BEGIN = "-----BEGIN CERTIFICATE-----", END = "-----END CERTIFICATE-----";
    private static Context app;
    private static SSLSocketFactory factory;

    private Roots() {}

    static void begin(Context c) { app = c; }

    /** Null when the certificates can't be used here. */
    static synchronized SSLSocketFactory factory() {
        if (factory == null && app != null) {
            try {
                factory = with(app.getResources().openRawResource(R.raw.roots));
            } catch (Exception e) {
                UsbLog.add("newer certificates not usable: " + e.getClass().getSimpleName());
            }
        }
        return factory;
    }

    static SSLSocketFactory with(InputStream list) throws Exception {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        try {
            for (int n; (n = list.read(b)) > 0; ) all.write(b, 0, n);
        } finally {
            list.close();
        }
        String text = all.toString("US-ASCII");
        KeyStore newer = KeyStore.getInstance(KeyStore.getDefaultType());
        newer.load(null, null);
        CertificateFactory maker = CertificateFactory.getInstance("X.509");
        int n = 0;
        for (int from = text.indexOf(BEGIN); from >= 0; from = text.indexOf(BEGIN, from + 1)) {
            String one = text.substring(from, text.indexOf(END, from) + END.length()) + "\n";
            newer.setCertificateEntry("root" + n++, maker.generateCertificate(new ByteArrayInputStream(one.getBytes("US-ASCII"))));
        }
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(null, new TrustManager[]{new Both(manager(null), manager(newer))}, null);
        return tls.getSocketFactory();
    }

    private static X509TrustManager manager(KeyStore roots) throws GeneralSecurityException {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(roots);
        for (TrustManager m : f.getTrustManagers()) if (m instanceof X509TrustManager) return (X509TrustManager) m;
        throw new GeneralSecurityException("no trust manager");
    }

    /** Android's own list first, then the one of this app. */
    private static final class Both implements X509TrustManager {
        private final X509TrustManager unit, newer;

        Both(X509TrustManager unit, X509TrustManager newer) {
            this.unit = unit;
            this.newer = newer;
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
            try {
                unit.checkServerTrusted(chain, type);
            } catch (CertificateException unknownHere) {
                newer.checkServerTrusted(chain, type);
            }
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
            unit.checkClientTrusted(chain, type);
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() { return unit.getAcceptedIssuers(); }
    }
}
