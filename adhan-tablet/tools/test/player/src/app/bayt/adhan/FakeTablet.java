package app.bayt.adhan;

import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.os.Looper;

import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadows.ShadowMediaPlayer;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Duration;

/** Does what Android does around QuranService: starts it, passes it commands and stops it. */
class FakeTablet {
    static final int LENGTH_MS = 600_000;
    final Application app = RuntimeEnvironment.getApplication();
    ServiceController<QuranService> service;

    FakeTablet() {
        ShadowMediaPlayer.setMediaInfoProvider(ds -> new ShadowMediaPlayer.MediaInfo(LENGTH_MS, 200));
        Settings.put(app, "quranSource", "mp3");
        Settings.put(app, "quranServer", "https://example.test/quran/");
        Settings.put(app, "quranReciter", "Test reciter");
    }

    /** Delivers waiting commands, then lets this much tablet time pass. */
    void run(long ms) {
        deliver();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        deliver();
    }

    private void deliver() {
        Intent i;
        while ((i = shadowOf(app).getNextStartedService()) != null) {
            if (!QuranService.class.getName().equals(i.getComponent().getClassName())) continue;
            if (service == null) service = Robolectric.buildService(QuranService.class).create();
            service.get().onStartCommand(i, 0, 1);
        }
        boolean stop = false;
        while ((i = shadowOf(app).getNextStoppedService()) != null) {
            stop |= QuranService.class.getName().equals(i.getComponent().getClassName());
        }
        if (service != null && (stop || shadowOf(service.get()).isStoppedBySelf())) {
            service.destroy();
            service = null;
        }
    }

    String token() { return Settings.load(app).optString("remoteToken"); }

    /** An HTTP request to the tablet: "200 body" or "302 location". */
    static String http(String method, String path) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("http://127.0.0.1:" + RemoteServer.PORT + path).openConnection(java.net.Proxy.NO_PROXY);
        h.setInstanceFollowRedirects(false);
        h.setRequestMethod(method);
        int code = h.getResponseCode();
        if (code == 302) return "302 " + h.getHeaderField("Location");
        InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream();
        return code + " " + (in == null ? "" : Quran.readAll(in));
    }
}
