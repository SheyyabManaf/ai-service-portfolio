package app.bayt.adhan;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Plays the adhan, or the morning / evening azkar recording, through the tablet speaker
 * (alarm stream, so it plays even in Do Not Disturb) at the chosen volume.
 */
public class AdhanService extends Service {
    private static final String TAG = "BaytAdhan";
    /** Safety limit; a normal adhan is 3-5 minutes. */
    private static final long MAX_MS = 8 * 60 * 1000L;
    /** The system alarm sound (used when no adhan file is chosen yet) plays this long. */
    private static final long FALLBACK_MS = 25 * 1000L;
    /** Safety limit for an azkar recording. */
    private static final long AZKAR_MAX_MS = 90 * 60 * 1000L;
    private boolean azkarMode;

    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private int savedVolume = -1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable stopper = new Runnable() {
        @Override public void run() { stopSelf(); }
    };
    private static volatile String playing;

    public static String playingKey() { return playing; }

    public static boolean isAzkar(String key) { return "morning".equals(key) || "evening".equals(key); }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String key = intent == null ? "dhuhr" : intent.getStringExtra("key");
        if (key == null) key = "dhuhr";
        boolean test = intent != null && intent.getBooleanExtra("test", false);
        QuranService.stop(this); // the adhan and azkar always come first
        startInForeground(key);
        releasePlayer();
        JSONObject s = Settings.load(this);
        play(s, key, test);
        return START_NOT_STICKY;
    }

    private void startInForeground(String key) {
        Actions.ensureChannels(this);
        JSONObject s = Settings.load(this);
        boolean ar = "ar".equals(s.optString("lang"));
        boolean az = isAzkar(key);
        PendingIntent open = PendingIntent.getActivity(this, 30, Actions.mainIntent(this, az ? "azkar_play" : "adhan", key),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getBroadcast(this, 31,
            new Intent(this, StopReceiver.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, Actions.CH_ADHAN)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(az ? Names.azkar(key, ar) : ar ? "الأذان — " + Names.prayerAr(key) : "Adhan — " + Names.prayerEn(key))
            .setContentText(ar ? "اضغط لإظهار الشاشة" : "Tap to open")
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat), ar ? "إيقاف" : "Stop", stop).build())
            .setOngoing(true)
            .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Actions.NOTIF_ADHAN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(Actions.NOTIF_ADHAN, n);
        }
    }

    private void play(JSONObject s, String key, boolean test) {
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (isAzkar(key)) {
            playAzkar(s, key);
            return;
        }
        azkarMode = false;
        int idx = Math.max(0, java.util.Arrays.asList(Scheduler.ADHAN_KEYS).indexOf(key));
        JSONArray vols = s.optJSONArray("adhanVol");
        int pct = vols == null ? 70 : vols.optInt(idx, 70);
        setAlarmVolume(pct);

        String uriStr = "fajr".equals(key) && s.optString("fajrUri").length() > 0
            ? s.optString("fajrUri") : s.optString("adhanUri");
        if (uriStr.isEmpty()) uriStr = builtinAdhan(this);
        boolean fallback = uriStr.isEmpty();
        Uri uri = fallback ? RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) : Uri.parse(uriStr);

        AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build();
        audio.requestAudioFocus(focus);

        if (!startPlayer(uri, attrs, fallback)) {
            if (!fallback) {
                Log.w(TAG, "chosen adhan file failed, using the system alarm sound");
                fallback = true;
                startPlayer(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs, true);
            }
        }
        playing = key;
        Actions.emit("adhan", key);
        if (Actions.mainVisible || Actions.canStartFromBackground(this)) Actions.openMain(this, "adhan", key);
        handler.postDelayed(stopper, fallback ? FALLBACK_MS : MAX_MS);
    }

    /** The adhan built into the app (Najee Qazaz, Al-Aqsa), copied once to app storage; "" if unavailable. */
    static String builtinAdhan(Context c) {
        java.io.File f = new java.io.File(c.getFilesDir(), "adhan_qazaz.mp3");
        try {
            long size = c.getAssets().openFd("adhan/qazaz.mp3").getLength();
            if (f.length() == size) return Uri.fromFile(f).toString();
        } catch (Exception ignored) { /* compressed asset: just copy */ }
        try (java.io.InputStream in = c.getAssets().open("adhan/qazaz.mp3");
             java.io.OutputStream out = new java.io.FileOutputStream(f)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return Uri.fromFile(f).toString();
        } catch (Exception e) {
            Log.w(TAG, "cannot unpack the built-in adhan", e);
            return "";
        }
    }

    private void playAzkar(JSONObject s, String key) {
        azkarMode = true;
        String uriStr = s.optString(key + "Uri");
        if (uriStr.isEmpty()) { stopSelf(); return; }
        setAlarmVolume(s.optInt("azkarVol", 60));
        AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build();
        audio.requestAudioFocus(focus);
        if (!startPlayer(Uri.parse(uriStr), attrs, false)) {
            Log.w(TAG, "azkar file failed to play: " + uriStr);
            stopSelf();
            return;
        }
        playing = key;
        Actions.emit("azkar_play", key);
        if (Actions.mainVisible || Actions.canStartFromBackground(this)) Actions.openMain(this, "azkar_play", key);
        handler.postDelayed(stopper, AZKAR_MAX_MS);
    }

    private boolean startPlayer(Uri uri, AudioAttributes attrs, boolean loop) {
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(attrs);
            player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            player.setDataSource(this, uri);
            player.setLooping(loop);
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) { stopSelf(); }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) { stopSelf(); return true; }
            });
            player.prepare();
            player.start();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "cannot play " + uri, e);
            releasePlayer();
            return false;
        }
    }

    private void setAlarmVolume(int pct) {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        if (savedVolume < 0) savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM);
        int target = Math.max(1, Math.round(max * Math.max(0, Math.min(100, pct)) / 100f));
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, target, 0);
        } catch (SecurityException e) {
            Log.w(TAG, "cannot set volume (Do Not Disturb?)", e);
        }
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
        handler.removeCallbacks(stopper);
        releasePlayer();
        if (audio != null) {
            if (focus != null) audio.abandonAudioFocusRequest(focus);
            if (savedVolume >= 0) {
                try { audio.setStreamVolume(AudioManager.STREAM_ALARM, savedVolume, 0); } catch (SecurityException ignored) { }
            }
        }
        playing = null;
        Actions.emit(azkarMode ? "azkar_end" : "adhan_end", "");
        super.onDestroy();
    }
}
