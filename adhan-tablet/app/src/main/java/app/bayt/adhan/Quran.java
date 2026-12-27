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
    /** Where surahquran.com keeps Yassin Al-Jazairi's files (read from its page on 24 Dec 2026). */
    static final String YASSIN = "https://archive.org/download/www.elahmad.com_69/";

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

    /**
     * The address of surah n in an MP3 folder such as https://surahquran.com/mp3/yaseen/.
     * Finds the file naming (001.mp3 or 1.mp3) once and remembers it. Network call: background thread only.
     */
    static String folderUrl(Context c, int n) {
        JSONObject s = Settings.load(c);
        String page = s.optString("quranFolder").trim();
        if (page.isEmpty()) return null;
        if (!page.endsWith("/") && !page.endsWith(".html")) page += "/";
        String base = page;
        if (page.contains("surahquran.com")) {
            // surahquran.com pages are players: the real files are listed in the page as data-base="..."
            if (page.equals(s.optString("quranFolderPage")) && s.optString("quranFolderBase").length() > 0) {
                base = s.optString("quranFolderBase");
            } else {
                try {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("data-base=\"([^\"]+)\"").matcher(get(page));
                    if (m.find()) {
                        base = m.group(1).replace("&amp;", "&");
                        Settings.merge(c, new JSONObject().put("quranFolderPage", page).put("quranFolderBase", base));
                    }
                } catch (Exception e) {
                    Log.w(TAG, "cannot read " + page, e);
                }
                if (base.equals(page) && page.contains("/mp3/yaseen")) base = YASSIN; // known address of the files
            }
        }
        if (!base.endsWith("/")) base += "/";
        String pattern = s.optString("quranPattern");
        if (!pattern.isEmpty() && base.equals(s.optString("quranPatternFor"))) return base + String.format(java.util.Locale.US, pattern, n);
        for (String p : new String[]{"%03d.mp3", "%d.mp3", "%02d.mp3"}) {
            String u = base + String.format(java.util.Locale.US, p, n);
            if (exists(u)) {
                try { Settings.merge(c, new JSONObject().put("quranPattern", p).put("quranPatternFor", base)); } catch (Exception ignored) { }
                return u;
            }
        }
        Log.w(TAG, "could not check the files in " + base + "; trying 001.mp3 naming");
        return base.equals(page) && page.contains("surahquran.com") ? null : base + String.format(java.util.Locale.US, "%03d.mp3", n);
    }

    private static boolean exists(String url) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(8000);
            h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) BaytAdhan");
            h.setRequestProperty("Range", "bytes=0-1");
            int code = h.getResponseCode();
            String type = h.getContentType() == null ? "" : h.getContentType();
            return (code == 200 || code == 206) && !type.startsWith("text/");
        } catch (Exception e) {
            return false;
        } finally {
            if (h != null) h.disconnect();
        }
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
            boolean ar = "ar".equals(Settings.load(c).optString("lang"));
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
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) BaytAdhan");
        try {
            if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
            return readAll(h.getInputStream());
        } finally {
            h.disconnect();
        }
    }

    static String readAll(InputStream in) throws Exception {
        return new String(readBytes(in), StandardCharsets.UTF_8);
    }

    static byte[] readBytes(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        } finally {
            in.close();
        }
    }
}
