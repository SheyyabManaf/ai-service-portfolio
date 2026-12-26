package app.bayt.adhan;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Actions.ensureChannels(this);
        Scheduler.scheduleNext(this);
        RemoteServer.start(this);
    }
}
