package app.bayt.adhan;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Not a test: keeps the server up so the phone app can be opened in a browser (run.sh serve). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ServeForBrowser {
    @Test public void serve() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("serve"));
        FakeTablet tablet = new FakeTablet();
        Settings.put(tablet.app, "lang", System.getProperty("lang", "both"));
        RemoteServer.start(tablet.app);
        long end = System.currentTimeMillis() + 10 * 60_000;
        while (System.currentTimeMillis() < end) {
            Thread.sleep(100);
            tablet.run(100);
        }
    }
}
