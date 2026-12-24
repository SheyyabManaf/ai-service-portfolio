package app.bayt.adhan;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Fires at each scheduled event, starts the adhan or azkar, then schedules the next event. */
public class AlarmReceiver extends BroadcastReceiver {
    private static final long STALE_MS = 10 * 60 * 1000L;

    @Override
    public void onReceive(Context c, Intent intent) {
        String type = intent.getStringExtra("type");
        String key = intent.getStringExtra("key");
        long time = intent.getLongExtra("time", 0);
        long late = System.currentTimeMillis() - time;
        Log.i("BaytAlarm", "fired " + type + "/" + key + " late by " + late + "ms");
        try {
            if (type != null && late < STALE_MS) {
                if ("adhan".equals(type)) Actions.playAdhan(c, key, false);
                else if ("azkar".equals(type)) Actions.startAzkar(c, key);
            }
        } finally {
            Scheduler.scheduleNext(c);
        }
    }
}
