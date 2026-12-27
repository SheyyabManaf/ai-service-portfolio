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
 * Actions: play (extra "n" = surah 1..114), toggle, next, prev, skip (n = seconds, negative goes back),
 * seek (n = second), volume (n = percent), stop.
 */
public class QuranService extends Service {
    private static final String TAG = "BaytQuran";
    static final String CH_QURAN = "quran";
    private static final int NOTIF = 12;

    private static volatile int surah;          // 0 = nothing
    private static volatile boolean paused, loading;
    private static volatile boolean failed;    // the last surah could not be played
    private static volatile int posMs, durMs;
    /** "Previous" restarts the surah when more than this has been heard, like a music player. */
    private static final int RESTART_MS = 3000;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            readPosition();
            handler.postDelayed(this, 500);
        }
    };
    private boolean seeking;    // until the seek is done the player may still report the old position
    private int startCount; // tells a slow lookup that another surah was chosen meanwhile
    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private int savedVolume = -1;

    /** Current state for the screen and the phone remote. */
    public static JSONObject state(Context c) throws org.json.JSONException {
        JSONObject s = Settings.load(c);
        JSONObject o = new JSONObject();
        int n = surah;
        o.put("n", n);
        o.put("playing", n > 0 && !paused);
        o.put("paused", n > 0 && paused);
        o.put("loading", n > 0 && loading);
        o.put("error", n == 0 && failed);
        o.put("pos", n > 0 ? posMs / 1000.0 : 0);
        o.put("dur", n > 0 ? durMs / 1000.0 : 0);
        o.put("reciter", "folder".equals(s.optString("quranSource")) ? s.optString("quranFolderName") : s.optString("quranReciter"));
        return o;
    }

    public static void send(Context c, String action, int n) {
        Intent i = new Intent(c, QuranService.class).setAction(action).putExtra("n", n);
        try {
            if ("play".equals(action)) {
                if (AdhanService.playingKey() == null) c.startForegroundService(i); // never talk over the adhan or azkar
            }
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
                if (AdhanService.playingKey() != null) { // the adhan began in between
                    startForegroundNow(); // Android requires it once the service was started
                    if (surah == 0) stopSelf();
                    return START_NOT_STICKY;
                }
                start(n);
                break;
            case "toggle":
                if (surah == 0) break;
                paused = !paused;
                if (player != null && !loading) { // while loading, onPrepared looks at "paused"
                    try {
                        if (paused) player.pause(); else player.start();
                    } catch (IllegalStateException e) { Log.w(TAG, "toggle", e); }
                }
                notifyState();
                break;
            case "next":
                if (surah > 0) start(Actions.quranStep(this, surah, 1, false));
                break;
            case "prev":
                if (surah == 0) break;
                readPosition();
                if (posMs > RESTART_MS) seekTo(0);
                else start(Actions.quranStep(this, surah, -1, false));
                break;
            case "skip":
                readPosition();
                seekTo(posMs + n * 1000);
                break;
            case "seek":
                seekTo(n * 1000);
                break;
            case "volume":
                if (audio != null) setMusicVolume(n);
                break;
            default:
                stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void readPosition() {
        if (player == null || loading || seeking) return;
        try { posMs = player.getCurrentPosition(); } catch (IllegalStateException ignored) { }
    }

    private void seekTo(int ms) {
        if (player == null || loading || durMs <= 0) return;
        // stop just short of the end, so skipping forward finishes the surah the normal way
        int to = Math.max(0, Math.min(ms, Math.max(0, durMs - 500)));
        try {
            seeking = true;
            posMs = to;
            player.seekTo(to);
        } catch (IllegalStateException e) { Log.w(TAG, "seek", e); }
        Actions.emit("quran", "");
    }

    private void fail() {
        failed = true;
        stopSelf();
    }

    private void start(final int n) {
        final int turn = ++startCount;
        surah = n;
        failed = false;
        posMs = durMs = 0;
        seeking = false;
        Settings.put(this, "quranLast", n);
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
                            if (turn != startCount) return;
                            if (u == null) { Log.w(TAG, "nothing to play (offline?)"); fail(); }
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
                    durMs = Math.max(0, mp.getDuration());
                    if (!paused) mp.start();
                    handler.removeCallbacks(ticker);
                    handler.post(ticker);
                    notifyState();
                }
            });
            player.setOnSeekCompleteListener(new MediaPlayer.OnSeekCompleteListener() {
                @Override public void onSeekComplete(MediaPlayer mp) { seeking = false; }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    int next = Actions.quranStep(QuranService.this, surah, 1, true);
                    if (next > 0) start(next);
                    else {
                        Actions.emit("quran_end", "");
                        stopSelf();
                    }
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                    Log.w(TAG, "playback error " + what + "/" + extra);
                    fail();
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "cannot play surah " + n, e);
            fail();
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
        handler.removeCallbacks(ticker);
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
    }

    @Override
    public void onDestroy() {
        startCount++; // ignore lookups still running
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
