package app.bayt.adhan;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONObject;

/** The few things the app can do, shared by alarms, the on-screen UI and the phone remote. */
public final class Actions {
    public static final String CH_ADHAN = "adhan";
    public static final String CH_AZKAR = "azkar";
    public static final int NOTIF_ADHAN = 10;
    public static final int NOTIF_AZKAR = 11;

    /** Receives events for the web UI (set by MainActivity while it exists). */
    public interface Listener { void onEvent(String type, String key); }
    public static volatile Listener listener;
    public static volatile boolean mainVisible;

    private Actions() {}

    public static void emit(String type, String key) {
        Listener l = listener;
        if (l != null) l.onEvent(type, key);
    }

    /** Prayer whose adhan is playing from YouTube on the screen, or null. */
    public static volatile String ytAdhanKey;

    public static void playAdhan(Context c, String key, boolean test) {
        if (!AdhanService.isAzkar(key)) {
            JSONObject s = app.bayt.adhan.Settings.load(c);
            boolean hasFile = s.optString("adhanUri").length() > 0 || ("fajr".equals(key) && s.optString("fajrUri").length() > 0);
            String url = s.optString("adhanUrl").trim();
            if (!hasFile && "youtube".equals(s.optString("adhanSound")) && !url.isEmpty() && (mainVisible || canStartFromBackground(c))) {
                // no recording chosen: play the YouTube adhan on the screen (the alarm sound is the fallback)
                QuranService.stop(c);
                c.stopService(new Intent(c, AdhanService.class));
                ytAdhanKey = key;
                if (mainVisible) emit("adhan_yt", key); else openMain(c, "adhan_yt", key);
                return;
            }
        }
        playAdhanNative(c, key, test);
    }

    /** Plays the chosen file, or the system alarm sound, through AdhanService. */
    public static void playAdhanNative(Context c, String key, boolean test) {
        Intent i = new Intent(c, AdhanService.class).putExtra("key", key).putExtra("test", test);
        try {
            c.startForegroundService(i);
        } catch (Exception e) {
            // Android refused a background start (e.g. exact alarms were turned off). Open the
            // screen instead so the family still sees it is adhan time.
            Log.w("BaytActions", "could not start the adhan player", e);
            openMain(c, "adhan", key);
        }
    }

    public static void stopAll(Context c) {
        ytAdhanKey = null;
        c.stopService(new Intent(c, AdhanService.class));
        QuranService.stop(c);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.cancel(NOTIF_AZKAR);
        emit("stop", "");
    }

    public static void startAzkar(Context c, String which) {
        // A recording saved on the tablet plays natively, even with the screen off.
        if (app.bayt.adhan.Settings.load(c).optString(which + "Uri").length() > 0) {
            playAdhan(c, which, false);
            return;
        }
        if (mainVisible) {
            emit("azkar", which);
            return;
        }
        if (canStartFromBackground(c)) {
            openMain(c, "azkar", which);
            return;
        }
        // Fall back to a full-screen notification: wakes the screen and opens the azkar.
        ensureChannels(c);
        Intent open = mainIntent(c, "azkar", which);
        PendingIntent pi = PendingIntent.getActivity(c, 20, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        JSONObject s = app.bayt.adhan.Settings.load(c);
        boolean ar = "ar".equals(s.optString("lang"));
        String title = "morning".equals(which) ? (ar ? "أذكار الصباح" : "Morning azkar") : (ar ? "أذكار المساء" : "Evening azkar");
        Notification n = new Notification.Builder(c, CH_AZKAR)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(ar ? "اضغط للتشغيل" : "Tap to play")
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .build();
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(NOTIF_AZKAR, n);
    }

    /** Quran state reported by the screen while a YouTube recitation plays. */
    public static volatile String ytQuranState = "{}";

    static boolean quranOnYoutube(Context c) {
        return "youtube".equals(app.bayt.adhan.Settings.load(c).optString("quranSource"));
    }

    private static final QuranQueue QUEUE = new QuranQueue(new java.util.Random());

    /** The surah to play after (dir 1) or before (dir -1) n, or 0 to stop. auto: n finished by itself. */
    public static int quranStep(Context c, int n, int dir, boolean auto) {
        JSONObject s = app.bayt.adhan.Settings.load(c);
        java.util.List<Integer> avail = QuranQueue.available("mp3".equals(s.optString("quranSource")) ? s.optString("quranList") : "");
        boolean shuffle = s.optBoolean("quranShuffle", false);
        if (dir < 0) return QUEUE.previous(n, shuffle, avail);
        return QUEUE.next(n, auto, s.optBoolean("quranContinue", true), shuffle, s.optString("quranRepeat", "off"), avail);
    }

    /** Shuffle and repeat, from the screen or the phone. */
    public static void quranOption(Context c, String key, Object value) {
        if ("quranShuffle".equals(key)) QUEUE.reset();
        app.bayt.adhan.Settings.put(c, key, value);
        emit("quran", "");
    }

    /** Recitation volume, 0 to 100; heard at once if something is playing. */
    public static void quranVolume(Context c, int pct) {
        pct = Math.max(0, Math.min(100, pct));
        app.bayt.adhan.Settings.put(c, "quranVol", pct);
        if (quranOnYoutube(c)) emit("quran_cmd", "volume:" + pct);
        else QuranService.send(c, "volume", pct);
        emit("quran", "");
    }

    /** Switches the tablet to its main screen ("home") or the now-playing screen ("player"). */
    public static void showScreen(Context c, String view) {
        if (mainVisible) emit("show", view); else openMain(c, "show", view);
    }

    /** Quran commands from the phone remote: play (n), toggle, next, prev, skip (seconds), seek (second), stop. */
    public static void quranCmd(Context c, String action, int n) {
        if ("toggle".equals(action) && quranState(c).optInt("n") == 0) {
            action = "play"; // nothing is on: start the last surah
            n = app.bayt.adhan.Settings.load(c).optInt("quranLast", 1);
        }
        if (!quranOnYoutube(c)) {
            if ("stop".equals(action)) QuranService.stop(c); else QuranService.send(c, action, n);
            return;
        }
        String key = action + ":" + n;
        if (mainVisible) emit("quran_cmd", key);
        else if ("play".equals(action)) openMain(c, "quran_cmd", key);
        else emit("quran_cmd", key);
    }

    /** What is playing, with the player's options, for the screen and the phone remote. */
    public static JSONObject quranState(Context c) {
        JSONObject s = app.bayt.adhan.Settings.load(c), o;
        try {
            o = quranOnYoutube(c) ? new JSONObject(ytQuranState) : QuranService.state(c);
            o.put("vol", s.optInt("quranVol", 50));
            o.put("shuffle", s.optBoolean("quranShuffle", false));
            o.put("repeat", s.optString("quranRepeat", "off"));
            return o;
        } catch (org.json.JSONException e) {
            return new JSONObject();
        }
    }

    /** Turns every adhan on or off at once (the switch on the home screen and the phone remote). */
    public static void setAdhanMaster(Context c, boolean on) {
        try {
            app.bayt.adhan.Settings.merge(c, new JSONObject().put("adhanMaster", on));
        } catch (Exception ignored) { }
        Scheduler.scheduleNext(c);
        emit("settings", "");
    }

    public static boolean canStartFromBackground(Context c) {
        return Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(c);
    }

    public static Intent mainIntent(Context c, String action, String key) {
        Intent i = new Intent(c, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (action != null) i.putExtra("action", action).putExtra("key", key);
        return i;
    }

    public static void openMain(Context c, String action, String key) {
        try {
            c.startActivity(mainIntent(c, action, key));
        } catch (Exception e) {
            Log.w("BaytActions", "could not open main screen", e);
        }
    }

    public static void ensureChannels(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CH_ADHAN) == null) {
            NotificationChannel ch = new NotificationChannel(CH_ADHAN, "الأذان", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(null, null); // the app plays the adhan itself
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CH_AZKAR) == null) {
            NotificationChannel ch = new NotificationChannel(CH_AZKAR, "الأذكار", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
    }
}
