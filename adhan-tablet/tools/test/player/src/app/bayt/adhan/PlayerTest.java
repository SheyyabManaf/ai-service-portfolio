package app.bayt.adhan;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Quran player, driven the way a phone drives it: HTTP requests to the tablet. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlayerTest {
    FakeTablet tablet;

    @Before public void start() throws Exception {
        tablet = new FakeTablet();
        RemoteServer.start(tablet.app);
    }

    @After public void stop() {
        QuranService.stop(tablet.app);
        tablet.run(0);
        RemoteServer.stop();
    }

    void send(String cmd) throws Exception {
        assertEquals(cmd, "200 {\"ok\":true}", FakeTablet.http("POST", "/" + tablet.token() + "/" + cmd));
        tablet.run(300);
    }

    JSONObject state() throws Exception {
        String r = FakeTablet.http("GET", "/" + tablet.token() + "/status");
        assertTrue(r, r.startsWith("200 "));
        return new JSONObject(r.substring(4)).getJSONObject("quran");
    }

    @Test public void playsAndReportsProgress() throws Exception {
        send("quran?n=18");
        tablet.run(60_000);
        JSONObject q = state();
        assertEquals(18, q.getInt("n"));
        assertTrue(q.getBoolean("playing"));
        assertEquals(600, q.getDouble("dur"), 0.1);
        assertEquals(60, q.getDouble("pos"), 1);
    }

    @Test public void skipsAndSeeks() throws Exception {
        send("quran?n=2");
        tablet.run(60_000);
        send("quran_skip?n=10");
        assertEquals(70, state().getDouble("pos"), 1.5);
        send("quran_skip?n=-10");
        assertEquals(60, state().getDouble("pos"), 1.5);
        send("quran_seek?n=300");
        assertEquals(300, state().getDouble("pos"), 1.5);
        send("quran_seek?n=5");
        send("quran_skip?n=-10");
        assertEquals("never before the start", 0, state().getDouble("pos"), 1);
    }

    @Test public void quickTapsAllCount() throws Exception {
        send("quran?n=2");
        tablet.run(20_000);
        for (int i = 0; i < 3; i++) FakeTablet.http("POST", "/" + tablet.token() + "/quran_skip?n=10");
        tablet.run(300);
        assertEquals(50, state().getDouble("pos"), 1.5);
    }

    @Test public void pausesAndResumes() throws Exception {
        send("quran?n=2");
        tablet.run(10_000);
        send("quran_toggle");
        double at = state().getDouble("pos");
        tablet.run(30_000);
        assertTrue(state().getBoolean("paused"));
        assertEquals(at, state().getDouble("pos"), 0.6);
        send("quran_toggle");
        tablet.run(10_000);
        assertTrue(state().getBoolean("playing"));
        assertEquals(at + 10, state().getDouble("pos"), 1.5);
    }

    @Test public void pausingWhileLoadingStaysPaused() throws Exception {
        FakeTablet.http("POST", "/" + tablet.token() + "/quran?n=2");
        tablet.run(50); // still loading
        assertTrue(state().getBoolean("loading"));
        FakeTablet.http("POST", "/" + tablet.token() + "/quran_toggle");
        tablet.run(5_000);
        assertEquals(2, state().getInt("n"));
        assertTrue(state().getBoolean("paused"));
        assertEquals(0, state().getDouble("pos"), 0.1);
    }

    @Test public void previousRestartsThenGoesBack() throws Exception {
        send("quran?n=10");
        tablet.run(20_000);
        send("quran_prev");
        assertEquals(10, state().getInt("n"));
        assertEquals(0, state().getDouble("pos"), 1);
        send("quran_prev");
        assertEquals(9, state().getInt("n"));
        send("quran_next");
        assertEquals(10, state().getInt("n"));
    }

    @Test public void goesOnToTheNextSurah() throws Exception {
        send("quran?n=113");
        tablet.run(FakeTablet.LENGTH_MS + 2_000);
        assertEquals(114, state().getInt("n"));
        tablet.run(FakeTablet.LENGTH_MS + 2_000);
        assertEquals("stops after the last surah", 0, state().getInt("n"));
        assertFalse(state().getBoolean("error"));
    }

    @Test public void repeats() throws Exception {
        send("quran_repeat?n=2");
        send("quran?n=112");
        tablet.run(FakeTablet.LENGTH_MS + 2_000);
        assertEquals(112, state().getInt("n"));
        assertTrue(state().getBoolean("playing"));
        send("quran_repeat?n=1");
        send("quran?n=114");
        tablet.run(FakeTablet.LENGTH_MS + 2_000);
        assertEquals(1, state().getInt("n"));
    }

    @Test public void playWithNothingOnStartsTheLastSurah() throws Exception {
        send("quran?n=36");
        send("quran_stop");
        assertEquals(0, state().getInt("n"));
        send("quran_toggle");
        assertEquals(36, state().getInt("n"));
    }

    @Test public void remembersVolume() throws Exception {
        send("quran?n=1");
        send("quran_volume?n=80");
        assertEquals(80, state().getInt("vol"));
        android.media.AudioManager am = tablet.app.getSystemService(android.media.AudioManager.class);
        int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
        assertEquals(Math.round(max * 0.8f), am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC));
    }

    @Test public void onlyPhonesOnTheWifiCanSendCommands() throws Exception {
        String code = tablet.token();
        assertEquals("302 /" + code + "/", FakeTablet.http("GET", "/"));
        assertEquals("an icon saved before a reinstall", "302 /" + code + "/", FakeTablet.http("GET", "/zzzzzz/"));
        assertTrue(FakeTablet.http("GET", "/" + code + "/").contains("remote.js"));
        for (String f : new String[]{"remote.js", "remote.css", "icons.js", "patterns.js", "quran.js", "app.webmanifest", "icon-180.png", "fonts/amiri-arabic-700-normal.woff2"}) {
            assertTrue(f, FakeTablet.http("GET", "/" + code + "/" + f).startsWith("200 "));
        }
        // a link or picture on a web site can only GET, and does not know the code
        assertTrue(FakeTablet.http("GET", "/" + code + "/test").startsWith("404"));
        assertTrue(FakeTablet.http("POST", "/quran?n=1").startsWith("404"));
        assertTrue(FakeTablet.http("POST", "/zzzzzz/quran?n=1").startsWith("404"));
        assertTrue(FakeTablet.http("GET", "/" + code + "/../app.js").startsWith("404"));
        assertTrue(RemoteServer.ownHost("bayt.local:8765"));
        assertTrue(RemoteServer.ownHost("192.168.1.42:8765"));
        assertFalse(RemoteServer.ownHost("evil.example:8765"));
        assertFalse(RemoteServer.ownHost("192.168.1.42.evil.example"));
    }

    @Test public void updateKeepsSettingsAndTurnsOnContinuousPlay() throws Exception {
        JSONObject old = Settings.load(tablet.app);
        old.put("schema", 11).put("quranContinue", false).put("hanafi", false).put("method", "mwl").put("lat", 41.67).put("lng", -87.8);
        old.remove("quranRepeat");
        tablet.app.getSharedPreferences("bayt", 0).edit().putString("settings", old.toString()).commit();
        JSONObject now = Settings.load(tablet.app);
        assertTrue(now.getBoolean("quranContinue"));
        assertEquals("off", now.getString("quranRepeat"));
        assertEquals("prayer settings chosen since 1.11 stay", "mwl", now.getString("method"));
        assertFalse(now.getBoolean("hanafi"));
        Settings.put(tablet.app, "quranContinue", false);
        assertFalse("only once", Settings.load(tablet.app).getBoolean("quranContinue"));
    }
}
