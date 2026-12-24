package app.bayt.adhan;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Re-schedules after a reboot, app update, or clock / time zone change, and reopens the screen. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        Scheduler.scheduleNext(c);
        String a = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            // Works when "Display over other apps" is allowed; otherwise Android ignores it.
            Actions.openMain(c, null, null);
        }
    }
}
