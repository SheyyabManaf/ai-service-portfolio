package app.bayt.adhan;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** "Stop" button on the adhan notification. */
public class StopReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        Actions.stopAll(c);
    }
}
