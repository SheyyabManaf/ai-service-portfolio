package app.bayt.adhan;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Works out the next adhan / azkar event and sets one exact alarm for it.
 * After every alarm fires (and on boot, time change and settings change)
 * the next one is scheduled, so the chain never stops.
 */
public final class Scheduler {
    private static final String TAG = "BaytScheduler";
    /** Index into PrayerCalc times for each adhan (fajr, dhuhr, asr, maghrib, isha). */
    public static final int[] ADHAN_IDX = {PrayerCalc.FAJR, PrayerCalc.DHUHR, PrayerCalc.ASR, PrayerCalc.MAGHRIB, PrayerCalc.ISHA};
    public static final String[] ADHAN_KEYS = {"fajr", "dhuhr", "asr", "maghrib", "isha"};

    public static final class Event {
        public final String type; // "adhan" or "azkar"
        public final String key;  // prayer key, or "morning" / "evening"
        public final long time;

        Event(String type, String key, long time) {
            this.type = type;
            this.key = key;
            this.time = time;
        }
    }

    private Scheduler() {}

    public static long[] times(JSONObject s, LocalDate date) {
        return PrayerCalc.compute(Settings.params(s), date);
    }

    public static long morningTime(JSONObject s, long[] t) {
        return t[PrayerCalc.SUNRISE] + s.optInt("morningOffset", -30) * 60000L;
    }

    public static long eveningTime(JSONObject s, long[] t) {
        return t[PrayerCalc.MAGHRIB] + s.optInt("eveningOffset", -45) * 60000L;
    }

    /** The first enabled event strictly after {@code after}. */
    public static Event next(JSONObject s, long after) {
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        Event best = null;
        JSONArray on = s.optJSONArray("adhanOn");
        for (int d = -1; d <= 2; d++) {
            LocalDate date = today.plusDays(d);
            long[] t = times(s, date);
            for (int i = 0; i < ADHAN_IDX.length; i++) {
                boolean enabled = s.optBoolean("adhanMaster", true) && (on == null || on.optBoolean(i, true));
                long when = t[ADHAN_IDX[i]];
                if (enabled && when > after && (best == null || when < best.time)) {
                    best = new Event("adhan", ADHAN_KEYS[i], when);
                }
            }
            if (s.optBoolean("morningOn", true)) {
                long when = morningTime(s, t);
                if (when > after && (best == null || when < best.time)) best = new Event("azkar", "morning", when);
            }
            if (s.optBoolean("eveningOn", true)) {
                long when = eveningTime(s, t);
                if (when > after && (best == null || when < best.time)) best = new Event("azkar", "evening", when);
            }
        }
        return best;
    }

    public static Event scheduleNext(Context c) {
        JSONObject s = Settings.load(c);
        Event e = next(s, System.currentTimeMillis() + 1000);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent fire = firePending(c, e);
        am.cancel(fire);
        if (e == null) return null;
        Intent show = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent showPi = PendingIntent.getActivity(c, 2, show, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.time, fire);
            } else {
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(e.time, showPi), fire);
            }
        } catch (SecurityException ex) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.time, fire);
        }
        Log.i(TAG, "next " + e.type + "/" + e.key + " at " + new java.util.Date(e.time));
        return e;
    }

    private static PendingIntent firePending(Context c, Event e) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction("app.bayt.adhan.FIRE");
        if (e != null) {
            i.putExtra("type", e.type);
            i.putExtra("key", e.key);
            i.putExtra("time", e.time);
        }
        return PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Day data for the web UI. */
    public static JSONObject dayJson(JSONObject s, LocalDate date) throws JSONException {
        long[] t = times(s, date);
        JSONObject o = new JSONObject();
        o.put("date", date.toString());
        JSONObject times = new JSONObject();
        for (int i = 0; i < 6; i++) times.put(PrayerCalc.KEYS[i], t[i]);
        o.put("times", times);
        o.put("morning", morningTime(s, t));
        o.put("evening", eveningTime(s, t));
        return o;
    }
}
