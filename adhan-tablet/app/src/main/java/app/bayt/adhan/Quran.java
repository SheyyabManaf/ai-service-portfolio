package app.bayt.adhan;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Quran recitations from mp3quran.net (free MP3s, no ads): the reciter list, the
 * default reciter, surah names and the address of each surah's file.
 */
public final class Quran {
    private static final String TAG = "BaytQuran";
    static final String API = "https://mp3quran.net/api/v3/reciters?language=";
    /** Tried in order when no reciter has been chosen yet. */
    private static final String[] PREFERRED = {"إسلام صبحي", "Islam Sobhi", "مشاري العفاسي", "Mishary", "Alafasy"};
    private static JSONArray surahs;

    private Quran() {}

    /** [[arabic, english], ...] from assets/www/quran.js, shared with the web UI and the phone remote. */
    static synchronized JSONArray surahs(Context c) {
        if (surahs == null) {
            try {
                String js = readAll(c.getAssets().open("www/quran.js"));
                surahs = new JSONArray(js.substring(js.indexOf('['), js.lastIndexOf(']') + 1));
            } catch (Exception e) {
                Log.w(TAG, "surah names", e);
                surahs = new JSONArray();
            }
        }
        return surahs;
    }

    static String surahName(Context c, int n, boolean ar) {
        JSONArray a = surahs(c).optJSONArray(n - 1);
        if (a == null) return String.valueOf(n);
        return (ar ? "سورة " : "Surah ") + a.optString(ar ? 0 : 1);
    }

    static String fileUrl(String server, int n) {
        if (!server.endsWith("/")) server += "/";
        return server + String.format(java.util.Locale.US, "%03d", n) + ".mp3";
    }

    /** Reciter list cached on the tablet (refreshed by {@link #refreshReciters}). Empty array when unknown. */
    static String cachedReciters(Context c) {
        File f = new File(c.getFilesDir(), "reciters.json");
        try {
            if (f.exists()) return readAll(new java.io.FileInputStream(f));
        } catch (Exception ignored) { }
        return "[]";
    }

    /**
     * Downloads the reciter list (Hafs recitations only, compact form), saves it, and picks a
     * default reciter if none is chosen yet. Runs on the calling thread: call from a background thread.
     */
    static synchronized boolean refreshReciters(Context c) {
        try {
            boolean ar = !"en".equals(Settings.load(c).optString("lang"));
            JSONObject root = new JSONObject(get(API + (ar ? "ar" : "eng")));
            JSONArray list = root.optJSONArray("reciters");
            JSONArray out = new JSONArray();
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject r = list.getJSONObject(i);
                JSONArray mos = r.optJSONArray("moshaf");
                if (mos == null) continue;
                for (int j = 0; j < mos.length(); j++) {
                    JSONObject m = mos.getJSONObject(j);
                    String name = r.optString("name").trim();
                    String kind = m.optString("name").trim();
                    if (kind.contains("حفص") || kind.toLowerCase(java.util.Locale.US).contains("hafs") || mos.length() == 1) {
                        JSONObject o = new JSONObject();
                        o.put("id", r.optInt("id") + "-" + m.optInt("id"));
                        o.put("name", name);
                        o.put("kind", kind);
                        o.put("server", m.optString("server"));
                        o.put("list", m.optString("surah_list"));
                        out.put(o);
                    }
                }
            }
            if (out.length() == 0) return false;
            try (FileOutputStream fo = new FileOutputStream(new File(c.getFilesDir(), "reciters.json"))) {
                fo.write(out.toString().getBytes(StandardCharsets.UTF_8));
            }
            JSONObject s = Settings.load(c);
            if (s.optString("quranServer").isEmpty()) {
                JSONObject pick = null;
                for (String want : PREFERRED) {
                    for (int i = 0; i < out.length() && pick == null; i++) {
                        JSONObject o = out.getJSONObject(i);
                        if (o.optString("name").contains(want)) pick = o;
                    }
                    if (pick != null) break;
                }
                if (pick == null) pick = out.getJSONObject(0);
                choose(c, pick);
            }
            return true;
        } catch (Exception e) {
            Log.w(TAG, "reciter list", e);
            return false;
        }
    }

    static void choose(Context c, JSONObject r) throws Exception {
        JSONObject p = new JSONObject();
        p.put("quranReciter", r.optString("name"));
        p.put("quranReciterId", r.optString("id"));
        p.put("quranServer", r.optString("server"));
        p.put("quranList", r.optString("list"));
        Settings.merge(c, p);
    }

    static String get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", "BaytAdhan/1.4 (Android)");
        try {
            if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
            return readAll(h.getInputStream());
        } finally {
            h.disconnect();
        }
    }

    static String readAll(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }
}
