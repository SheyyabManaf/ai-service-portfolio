package app.bayt.adhan;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/** Full-screen display: a WebView showing the app's own HTML UI, plus a JS bridge to the native side. */
public class MainActivity extends Activity {
    private static final String TAG = "BaytMain";
    private static final String HOST = "appassets.androidplatform.net";
    private static final String ORIGIN = "https://" + HOST;
    private static final int REQ_PICK_ADHAN = 1, REQ_PICK_FAJR = 2, REQ_LOCATION = 3, REQ_NOTIF = 4,
        REQ_PICK_MORNING = 5, REQ_PICK_EVENING = 6;
    /** Settings key prefix for each audio picker. */
    private static String pickKey(int req) {
        switch (req) {
            case REQ_PICK_ADHAN: return "adhan";
            case REQ_PICK_FAJR: return "fajr";
            case REQ_PICK_MORNING: return "morning";
            case REQ_PICK_EVENING: return "evening";
            default: return null;
        }
    }

    private WebView web;
    private boolean pageReady;
    private String pendingAction, pendingKey;
    private int savedMediaVolume = -1;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Actions.ytQuranState = "{}"; // a new page has no YouTube player yet
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        applyKeepScreenOn();

        web = new WebView(this);
        web.setBackgroundColor(0xFF071A1C);
        setContentView(web);
        hideSystemBars();

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setAllowFileAccess(false);
        ws.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Native");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (HOST.equals(u.getHost()) && u.getPath() != null && u.getPath().startsWith("/www/")) {
                    return asset(u.getPath().substring(1));
                }
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                // keep the app's own pages inside; anything else opens outside
                Uri u = req.getUrl();
                if (HOST.equals(u.getHost())) return false;
                if (!req.isForMainFrame()) return false;
                openExternal(u.toString());
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                if (pendingAction != null) {
                    sendToPage(pendingAction, pendingKey);
                    pendingAction = null;
                }
            }
        });
        web.loadUrl(ORIGIN + "/www/index.html");

        Actions.listener = new Actions.Listener() {
            @Override public void onEvent(final String type, final String key) {
                runOnUiThread(new Runnable() { @Override public void run() { sendToPage(type, key); } });
            }
        };
        handleIntent(getIntent());

        if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    private WebResourceResponse asset(String path) {
        try {
            InputStream in = getAssets().open(path);
            String mime = "application/octet-stream";
            if (path.endsWith(".html")) mime = "text/html";
            else if (path.endsWith(".js")) mime = "text/javascript";
            else if (path.endsWith(".css")) mime = "text/css";
            else if (path.endsWith(".svg")) mime = "image/svg+xml";
            else if (path.endsWith(".png")) mime = "image/png";
            else if (path.endsWith(".jpg")) mime = "image/jpeg";
            else if (path.endsWith(".woff2")) mime = "font/woff2";
            else if (path.endsWith(".json")) mime = "application/json";
            return new WebResourceResponse(mime, "utf-8", in);
        } catch (Exception e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, null);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        String action = i.getStringExtra("action");
        if (action == null) return;
        String key = i.getStringExtra("key");
        i.removeExtra("action");
        if (pageReady) sendToPage(action, key);
        else { pendingAction = action; pendingKey = key; }
    }

    private void sendToPage(String type, String key) {
        if (web == null) return;
        web.evaluateJavascript("window.Bayt&&Bayt.onNative(" + JSONObject.quote(type) + ","
            + JSONObject.quote(key == null ? "" : key) + ")", null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Actions.mainVisible = true;
        hideSystemBars();
        Scheduler.scheduleNext(this);
        sendToPage("resume", "");
    }

    @Override
    protected void onPause() {
        Actions.mainVisible = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        Actions.listener = null;
        Actions.mainVisible = false;
        restoreMediaVolume();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.Bayt?Bayt.back():false", new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String handled) {
                if (!"true".equals(handled)) moveTaskToBack(true);
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void applyKeepScreenOn() {
        if (Settings.load(this).optBoolean("keepScreenOn", true)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void openExternal(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Log.w(TAG, "no app for " + url);
        }
    }

    private void restoreMediaVolume() {
        if (savedMediaVolume >= 0) {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, savedMediaVolume, 0);
            savedMediaVolume = -1;
        }
    }

    // ---- file picking and location ---------------------------------------

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        String key = pickKey(req);
        if (key != null && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) {
                Log.w(TAG, "no persistable permission", e);
            }
            String name = displayName(uri);
            Settings.put(this, key + "Uri", uri.toString());
            Settings.put(this, key + "Name", name);
            Scheduler.scheduleNext(this);
            sendToPage("settings", "");
        }
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return uri.getLastPathSegment();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_LOCATION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) findLocation();
            else sendToPage("location_error", "denied");
        }
        sendToPage("status", "");
    }

    private void requestLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
        } else {
            findLocation();
        }
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    private void findLocation() {
        final LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        Location best = null;
        for (String p : lm.getProviders(true)) {
            Location l = lm.getLastKnownLocation(p);
            if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 6 * 3600 * 1000L) {
            useLocation(best);
            return;
        }
        String provider = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER
            : lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER : null;
        if (provider == null) {
            if (best != null) useLocation(best); else sendToPage("location_error", "off");
            return;
        }
        final Location fallback = best;
        lm.requestSingleUpdate(provider, new LocationListener() {
            @Override public void onLocationChanged(Location l) { useLocation(l); }
            @Override public void onStatusChanged(String p, int s, Bundle e) { }
            @Override public void onProviderEnabled(String p) { }
            @Override public void onProviderDisabled(String p) { if (fallback != null) useLocation(fallback); }
        }, Looper.getMainLooper());
    }

    private void useLocation(final Location l) {
        new Thread(new Runnable() {
            @Override public void run() {
                String city = String.format(Locale.US, "%.4f, %.4f", l.getLatitude(), l.getLongitude());
                String country = null;
                try {
                    boolean ar = "ar".equals(Settings.load(MainActivity.this).optString("lang"));
                    Geocoder g = new Geocoder(MainActivity.this, ar ? new Locale("ar") : Locale.ENGLISH);
                    @SuppressWarnings("deprecation")
                    List<Address> a = g.getFromLocation(l.getLatitude(), l.getLongitude(), 1);
                    if (a != null && !a.isEmpty()) {
                        Address ad = a.get(0);
                        String name = ad.getLocality() != null ? ad.getLocality()
                            : ad.getSubAdminArea() != null ? ad.getSubAdminArea() : ad.getAdminArea();
                        if (name != null) city = name;
                        country = ad.getCountryCode();
                    }
                } catch (Exception ignored) { }
                try {
                    JSONObject patch = new JSONObject();
                    patch.put("lat", Math.round(l.getLatitude() * 10000) / 10000.0);
                    patch.put("lng", Math.round(l.getLongitude() * 10000) / 10000.0);
                    patch.put("elevation", 0); // like masjid timetables (GPS altitude is unreliable)
                    patch.put("city", city);
                    String m = Settings.methodForCountry(country);
                    if (m != null) patch.put("method", m); // the method used locally (ISNA in North America)
                    if ("isna".equals(m)) patch.put("hanafi", true); // with Hanafi Asr, matching local masjid timetables
                    Settings.merge(MainActivity.this, patch);
                } catch (Exception ignored) { }
                Scheduler.scheduleNext(MainActivity.this);
                runOnUiThread(new Runnable() { @Override public void run() { sendToPage("settings", "location"); } });
            }
        }).start();
    }

    // ---- JS bridge ---------------------------------------------------------

    final class Bridge {
        @JavascriptInterface
        public String getSettings() {
            return Settings.load(MainActivity.this).toString();
        }

        @JavascriptInterface
        public String saveSettings(String json) {
            try {
                JSONObject s = Settings.merge(MainActivity.this, new JSONObject(json));
                Scheduler.scheduleNext(MainActivity.this);
                if (s.optBoolean("remoteOn", true)) RemoteServer.start(getApplicationContext());
                else RemoteServer.stop();
                runOnUiThread(new Runnable() { @Override public void run() { applyKeepScreenOn(); } });
                return s.toString();
            } catch (Exception e) {
                Log.w(TAG, "bad settings", e);
                return Settings.load(MainActivity.this).toString();
            }
        }

        @JavascriptInterface
        public String getDays(String startIso, int count) {
            try {
                JSONObject s = Settings.load(MainActivity.this);
                LocalDate start = LocalDate.parse(startIso);
                JSONArray arr = new JSONArray();
                for (int i = 0; i < Math.min(count, 62); i++) arr.put(Scheduler.dayJson(s, start.plusDays(i)));
                return arr.toString();
            } catch (Exception e) {
                Log.w(TAG, "getDays", e);
                return "[]";
            }
        }

        @JavascriptInterface
        public String getNext() {
            Scheduler.Event e = Scheduler.next(Settings.load(MainActivity.this), System.currentTimeMillis());
            if (e == null) return "null";
            try {
                JSONObject o = new JSONObject();
                o.put("type", e.type);
                o.put("key", e.key);
                o.put("time", e.time);
                return o.toString();
            } catch (Exception ex) {
                return "null";
            }
        }

        @JavascriptInterface
        public void quran(String action, int n) {
            QuranService.send(MainActivity.this, action, n);
        }

        @JavascriptInterface
        public void quranReport(String json) { Actions.ytQuranState = json; }

        @JavascriptInterface
        public String quranState() { return Actions.quranState(MainActivity.this).toString(); }

        @JavascriptInterface
        public int quranStep(int n, int dir, boolean auto) { return Actions.quranStep(MainActivity.this, n, dir, auto); }

        @JavascriptInterface
        public void quranVolume(int pct) { Actions.quranVolume(MainActivity.this, pct); }

        @JavascriptInterface
        public void quranShuffle(boolean on) { Actions.quranOption(MainActivity.this, "quranShuffle", on); }

        @JavascriptInterface
        public void quranRepeat(String mode) { Actions.quranOption(MainActivity.this, "quranRepeat", mode); }

        /** Cached reciter list; also refreshes it in the background and sends "reciters" when done. */
        @JavascriptInterface
        public String reciters() {
            new Thread(new Runnable() {
                @Override public void run() {
                    if (Quran.refreshReciters(MainActivity.this)) Actions.emit("reciters", "");
                }
            }).start();
            return Quran.cachedReciters(MainActivity.this);
        }

        @JavascriptInterface
        public String recitersCached() { return Quran.cachedReciters(MainActivity.this); }

        @JavascriptInterface
        public void chooseReciter(String json) {
            try {
                Quran.choose(MainActivity.this, new JSONObject(json));
                QuranService.stop(MainActivity.this);
            } catch (Exception e) { Log.w(TAG, "reciter", e); }
        }

        @JavascriptInterface
        public void setAdhanMaster(boolean on) { Actions.setAdhanMaster(MainActivity.this, on); }

        @JavascriptInterface
        public void testAdhan(String key) { Actions.playAdhan(MainActivity.this, key, true); }

        @JavascriptInterface
        public void stopAudio() { Actions.stopAll(MainActivity.this); }

        @JavascriptInterface
        public String adhanPlaying() {
            String k = AdhanService.playingKey();
            if (k == null && Actions.ytAdhanKey != null) return Actions.ytAdhanKey;
            return k == null || AdhanService.isAzkar(k) ? "" : k;
        }

        /** The YouTube adhan finished or was stopped on the screen. */
        @JavascriptInterface
        public void adhanYtEnd() { Actions.ytAdhanKey = null; }

        /** The YouTube adhan could not play (offline): use the file or the alarm sound instead. */
        @JavascriptInterface
        public void adhanFallback(String key) {
            Actions.ytAdhanKey = null;
            Actions.playAdhanNative(MainActivity.this, key, false);
        }

        @JavascriptInterface
        public String azkarPlaying() {
            String k = AdhanService.playingKey();
            return k != null && AdhanService.isAzkar(k) ? k : "";
        }

        /** Plays the saved morning / evening recording now. */
        @JavascriptInterface
        public void playAzkar(String which) { Actions.playAdhan(MainActivity.this, which, false); }

        @JavascriptInterface
        public void pickAudio(String which) {
            final Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*");
            final int req = "fajr".equals(which) ? REQ_PICK_FAJR : "morning".equals(which) ? REQ_PICK_MORNING
                : "evening".equals(which) ? REQ_PICK_EVENING : REQ_PICK_ADHAN;
            runOnUiThread(new Runnable() { @Override public void run() { startActivityForResult(i, req); } });
        }

        @JavascriptInterface
        public void clearAudio(String which) {
            String key = "fajr".equals(which) || "morning".equals(which) || "evening".equals(which) ? which : "adhan";
            Settings.put(MainActivity.this, key + "Uri", "");
            Settings.put(MainActivity.this, key + "Name", "");
        }

        @JavascriptInterface
        public void requestLocation() {
            runOnUiThread(new Runnable() { @Override public void run() { MainActivity.this.requestLocation(); } });
        }

        @JavascriptInterface
        public void setBrightness(final double value) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = value < 0 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : (float) value;
                    getWindow().setAttributes(lp);
                }
            });
        }

        @JavascriptInterface
        public void openExternal(final String url) { runOnUiThread(new Runnable() { @Override public void run() { MainActivity.this.openExternal(url); } }); }

        /** Sets the media volume for the azkar; restored by azkarEnd(). */
        @JavascriptInterface
        public void azkarStart(int pct) {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (savedMediaVolume < 0) savedMediaVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, Math.round(max * Math.min(100, pct) / 100f)), 0);
        }

        @JavascriptInterface
        public void azkarEnd() { restoreMediaVolume(); }

        @JavascriptInterface
        public String zone() { return ZoneId.systemDefault().getId(); }

        @JavascriptInterface
        public String status() {
            JSONObject o = new JSONObject();
            try {
                Context c = MainActivity.this;
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                o.put("notifications", nm.areNotificationsEnabled());
                o.put("exactAlarm", Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms());
                o.put("fullScreen", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent());
                o.put("overlay", Build.VERSION.SDK_INT < 29 || android.provider.Settings.canDrawOverlays(c));
                o.put("battery", pm.isIgnoringBatteryOptimizations(getPackageName()));
                o.put("home", getPackageManager().getComponentEnabledSetting(homeAlias())
                    == PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
                o.put("remoteUrl", RemoteServer.url());
                o.put("remoteName", RemoteServer.nameUrl());
                o.put("version", getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
                o.put("android", Build.VERSION.RELEASE);
            } catch (Exception ignored) { }
            return o.toString();
        }

        @JavascriptInterface
        public void openSetting(final String which) {
            runOnUiThread(new Runnable() { @Override public void run() { openSettingNow(which); } });
        }

        private void openSettingNow(String which) {
            Intent i;
            Uri pkg = Uri.parse("package:" + getPackageName());
            switch (which) {
                case "notifications":
                    i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                    break;
                case "exactAlarm":
                    i = new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg);
                    break;
                case "fullScreen":
                    i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg);
                    break;
                case "overlay":
                    i = new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg);
                    break;
                case "battery":
                    i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg);
                    break;
                case "home":
                    i = new Intent(android.provider.Settings.ACTION_HOME_SETTINGS);
                    break;
                default:
                    i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg);
            }
            try {
                startActivity(i);
            } catch (Exception e) {
                startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
            }
        }

        /** Lets the family make this app the tablet's home screen (opens by itself after a restart). */
        @JavascriptInterface
        public void setHomeApp(final boolean on) {
            runOnUiThread(new Runnable() { @Override public void run() { setHomeAppNow(on); } });
        }

        private void setHomeAppNow(boolean on) {
            getPackageManager().setComponentEnabledSetting(homeAlias(),
                on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
            if (on) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS));
                } catch (Exception ignored) { }
            }
        }
    }

    private ComponentName homeAlias() {
        return new ComponentName(this, getPackageName() + ".HomeAlias");
    }
}
