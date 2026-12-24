package app.bayt.adhan;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import org.json.JSONObject;

/**
 * Streams a surah from mp3quran.net through the media speaker. Works with the screen off,
 * and is controlled from the screen, the notification and the phone remote.
 * Actions: play (extra "n" = surah 1..114), toggle, next, prev, stop.
 */
public class QuranService extends Service {
    private static final String TAG = "BaytQuran";
    static final String CH_QURAN = "quran";
    private static final int NOTIF = 12;

    private static volatile int surah;          // 0 = nothing
    private static volatile boolean paused, loading;
    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private int savedVolume = -1;

    /** Current state for the screen and the phone remote. */
    public static String state(Context c) {
        try {
            JSONObject s = Settings.load(c);
            JSONObject o = new JSONObject();
            o.put("n", surah);
            o.put("playing", surah > 0 && !paused);
            o.put("paused", surah > 0 && paused);
            o.put("loading", surah > 0 && loading);
            o.put("reciter", "folder".equals(s.optString("quranSource")) ? s.optString("quranFolderName") : s.optString("quranReciter"));
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    public static void send(Context c, String action, int n) {
        Intent i = new Intent(c, QuranService.class).setAction(action).putExtra("n", n);
        try {
            if ("play".equals(action)) c.startForegroundService(i);
            else if (surah > 0) c.startService(i);
        } catch (Exception e) {
            Log.w(TAG, "cannot start the Quran player", e);
        }
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, QuranService.class));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? "stop" : intent.getAction();
        if (action == null) action = "stop";
        int n = intent == null ? 0 : intent.getIntExtra("n", 0);
        switch (action) {
            case "play":
                if (n < 1 || n > 114) n = surah > 0 ? surah : 1;
                if (AdhanService.playingKey() != null) { // never talk over the adhan or azkar
                    if (surah == 0) stopSelf();
                    return START_NOT_STICKY;
                }
                start(n);
                break;
            case "toggle":
                if (player == null) break;
                try {
                    if (paused) { player.start(); paused = false; } else { player.pause(); paused = true; }
                } catch (Exception ignored) { }
                notifyState();
                break;
            case "next":
                if (surah > 0) start(surah >= 114 ? 1 : surah + 1);
                break;
            case "prev":
                if (surah > 0) start(surah <= 1 ? 114 : surah - 1);
                break;
            default:
                stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void start(final int n) {
        surah = n;
        paused = false;
        loading = true;
        startForegroundNow();
        releasePlayer();
        final JSONObject s = Settings.load(this);
        final boolean folder = "folder".equals(s.optString("quranSource"));
        String server = s.optString("quranServer");
        if (folder || server.isEmpty()) {
            // needs the network first (find the file naming, or the reciter list), then play
            new Thread(new Runnable() {
                @Override public void run() {
                    String url;
                    if (folder) url = Quran.folderUrl(QuranService.this, n);
                    else {
                        Quran.refreshReciters(QuranService.this);
                        String srv = Settings.load(QuranService.this).optString("quranServer");
                        url = srv.isEmpty() ? null : Quran.fileUrl(srv, n);
                    }
                    final String u = url;
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                        @Override public void run() {
                            if (surah != n) return;
                            if (u == null) { Log.w(TAG, "nothing to play (offline?)"); stopSelf(); }
                            else prepare(u, n);
                        }
                    });
                }
            }).start();
        } else {
            prepare(Quran.fileUrl(server, n), n);
        }
        Actions.emit("quran", "");
    }

    private void prepare(String url, final int n) {
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        setMusicVolume(Settings.load(this).optInt("quranVol", 50));
        AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();
        if (focus == null) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs).build();
            audio.requestAudioFocus(focus);
        }
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(attrs);
            player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            player.setDataSource(url);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    loading = false;
                    if (!paused) mp.start();
                    notifyState();
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    if (Settings.load(QuranService.this).optBoolean("quranContinue", false) && surah < 114) start(surah + 1);
                    else stopSelf();
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                    Log.w(TAG, "playback error " + what + "/" + extra);
                    stopSelf();
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "cannot play surah " + n, e);
            stopSelf();
        }
    }

    private void startForegroundNow() {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTIF, n);
    }

    private void notifyState() {
        ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).notify(NOTIF, buildNotification());
        Actions.emit("quran", "");
    }

    private PendingIntent action(String a, int code) {
        return PendingIntent.getService(this, code, new Intent(this, QuranService.class).setAction(a),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CH_QURAN) == null) {
            NotificationChannel ch = new NotificationChannel(CH_QURAN, "القرآن", NotificationManager.IMPORTANCE_LOW);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        JSONObject s = Settings.load(this);
        boolean ar = "ar".equals(s.optString("lang"));
        PendingIntent open = PendingIntent.getActivity(this, 40, Actions.mainIntent(this, "quran_open", ""),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        android.graphics.drawable.Icon ic = android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat);
        return new Notification.Builder(this, CH_QURAN)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(Quran.surahName(this, Math.max(1, surah), ar))
            .setContentText("folder".equals(s.optString("quranSource")) ? s.optString("quranFolderName") : s.optString("quranReciter"))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(ic, paused ? (ar ? "تشغيل" : "Play") : (ar ? "إيقاف مؤقت" : "Pause"), action("toggle", 41)).build())
            .addAction(new Notification.Action.Builder(ic, ar ? "التالية" : "Next", action("next", 42)).build())
            .addAction(new Notification.Action.Builder(ic, ar ? "إيقاف" : "Stop", action("stop", 43)).build())
            .build();
    }

    private void setMusicVolume(int pct) {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if (savedVolume < 0) savedVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int target = Math.max(1, Math.round(max * Math.max(0, Math.min(100, pct)) / 100f));
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0); } catch (SecurityException ignored) { }
    }

    private void releasePlayer() {
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
    }

    @Override
    public void onDestroy() {
        releasePlayer();
        if (audio != null) {
            if (focus != null) audio.abandonAudioFocusRequest(focus);
            if (savedVolume >= 0) {
                try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0); } catch (SecurityException ignored) { }
            }
        }
        surah = 0;
        paused = false;
        loading = false;
        Actions.emit("quran", "");
        super.onDestroy();
    }
}
