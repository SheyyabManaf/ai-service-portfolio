package app.bayt.adhan;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.security.SecureRandom;

/**
 * All user settings, stored as one JSON object in SharedPreferences.
 * The web UI reads and writes the same JSON through the JS bridge.
 */
public final class Settings {
    private static final String PREFS = "bayt";
    private static final String KEY = "settings";

    private Settings() {}

    public static JSONObject defaults() {
        try {
            JSONObject s = new JSONObject();
            // location (Riyadh until the family sets theirs)
            s.put("city", "الرياض");
            s.put("lat", 24.7136);
            s.put("lng", 46.6753);
            s.put("elevation", 0);
            // calculation
            s.put("method", "umm_al_qura");
            s.put("hanafi", false);
            s.put("highLat", "middle");
            s.put("adj", new JSONArray(new int[]{0, 0, 0, 0, 0, 0}));
            // adhan per prayer: enabled + volume (0-100). Order: fajr, dhuhr, asr, maghrib, isha
            s.put("adhanOn", new JSONArray(new boolean[]{true, true, true, true, true}));
            s.put("adhanVol", new JSONArray(new int[]{85, 100, 100, 100, 100})); // YouTube adhans are mixed quieter than the Quran MP3s
            s.put("adhanSound", "builtin"); // builtin (Najee Qazaz, Al-Aqsa) or youtube; a chosen file wins over both
            s.put("adhanUrl", "https://youtu.be/iu35ZxDm5xo"); // YouTube adhan, used when no file is chosen
            s.put("adhanUri", "");      // content:// uri chosen by the user ("" = built-in fallback)
            s.put("adhanName", "");
            s.put("fajrUri", "");
            s.put("fajrName", "");
            // azkar: an audio file on the tablet plays first; the YouTube link is the backup
            s.put("morningOn", true);
            s.put("morningUrl", "https://youtu.be/B11OucjoqSk");
            s.put("morningUri", "");   // audio file on the tablet (preferred over YouTube)
            s.put("morningName", "");
            s.put("morningOffset", -30);   // minutes relative to sunrise (negative = before)
            s.put("eveningOn", true);
            s.put("eveningUrl", "https://www.youtube.com/watch?v=hetRq6j-0c8");
            s.put("eveningUri", "");
            s.put("eveningName", "");
            s.put("eveningOffset", -45);   // minutes relative to sunset (negative = before)
            s.put("azkarVol", 60);
            s.put("adhanMaster", true);      // one switch for every adhan
            // Quran player (mp3quran.net)
            s.put("quranSource", "folder");  // folder (MP3 folder below), youtube (playlist below) or mp3 (mp3quran.net reciter)
            s.put("quranFolder", "https://surahquran.com/mp3/yaseen/"); // Yassin Al-Jazairi
            s.put("quranFolderName", "Yassin Al-Jazairi · ياسين الجزائري");
            s.put("quranPattern", "");       // file naming found on first use: %03d.mp3 or %d.mp3
            s.put("quranPlaylist", "https://www.youtube.com/playlist?list=PLoZl8nLsCNQLs58_Ly9AmnFL93ucHit03"); // Islam Al-Jazairi
            s.put("quranServer", "");        // chosen reciter's file folder; picked automatically on first use
            s.put("quranReciter", "");
            s.put("quranReciterId", "");
            s.put("quranList", "");
            s.put("quranVol", 50);
            s.put("quranContinue", true);    // play the next surah when one ends
            s.put("quranShuffle", false);
            s.put("quranRepeat", "off");     // off, all or one
            s.put("quranLast", 1);
            // display
            s.put("lang", "both");          // ar, en, or both (English with Arabic names)
            s.put("langV2", true);
            s.put("quranV2", true);
            s.put("methodV2", true);
            s.put("volV2", true);
            s.put("asrV3", true);
            s.put("clock24", false);
            s.put("hijriOffset", 0);
            s.put("hijriAtMaghrib", false);
            s.put("themeMode", "auto");       // auto (follows the prayer times), day or night
            s.put("weatherOn", true);
            s.put("tempUnit", "auto");        // auto, c or f
            s.put("wallpaperStyle", "photos"); // photos, patterns or mix
            s.put("wallpaperMinutes", 10);
            s.put("nightDim", true);
            s.put("nightDimAfterIsha", 60);   // minutes after isha
            s.put("nightDimBeforeFajr", 30);  // minutes before fajr ends the dim period
            s.put("keepScreenOn", true);
            // remote control from a phone on the same Wi-Fi
            s.put("remoteOn", true);
            s.put("remoteToken", randomToken());
            return s;
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
    }

    /** Version of the one-time settings fixes; raise it to run them again. */
    static final int SCHEMA = 12;

    public static synchronized JSONObject load(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONObject d = defaults();
        String raw = p.getString(KEY, null);
        if (raw == null) {
            try { d.put("schema", SCHEMA); } catch (JSONException ignored) { }
            p.edit().putString(KEY, d.toString()).apply();
            return d;
        }
        try {
            JSONObject s = new JSONObject(raw);
            boolean changed = false;
            int schema = s.optInt("schema", 0);
            if (schema < 11) {
                // One-time fixes, run before the defaults are filled in below (the defaults used to mark
                // these fixes as done, so they never ran). 1.11: North America uses ISNA with Hanafi Asr,
                // the method of the local masjid timetables.
                double la = s.optDouble("lat", 0), lo = s.optDouble("lng", 0);
                if (la > 14 && la < 72 && lo > -170 && lo < -50) {
                    s.put("method", "isna");
                    s.put("hanafi", true);
                    s.put("elevation", 0); // timetables are calculated at sea level; GPS altitude moved sunrise by 3 min
                }
                JSONArray v = s.optJSONArray("adhanVol");
                if (v != null && v.toString().equals("[55,70,70,70,70]")) s.put("adhanVol", new JSONArray(new int[]{85, 100, 100, 100, 100}));
                if (!s.has("adhanSound")) s.put("adhanSound", "builtin");
            }
            if (schema < 12) s.put("quranContinue", true); // 1.12: the Quran plays on like a playlist
            if (schema < SCHEMA) {
                s.put("schema", SCHEMA);
                changed = true;
            }
            // fill in keys added in newer versions
            JSONArray names = d.names();
            for (int i = 0; names != null && i < names.length(); i++) {
                String k = names.getString(i);
                if (!s.has(k)) { s.put(k, d.get(k)); changed = true; }
            }
            if (!s.has("asrV3")) {
                // 1.10: setting the location switched the method to ISNA but left Shafi'i Asr (2:08 instead of
                // 2:45 in Chicago). In North America use ISNA with Hanafi Asr, as the local masjid does.
                double la = s.optDouble("lat", 0), lo = s.optDouble("lng", 0);
                if (la > 14 && la < 72 && lo > -170 && lo < -50) {
                    s.put("method", "isna");
                    s.put("hanafi", true);
                }
                s.put("asrV3", true);
                changed = true;
            }
            if (!s.has("adhanSound")) {
                // 1.9: the YouTube adhan was too quiet; use the built-in Najee Qazaz recording
                s.put("adhanSound", "builtin");
                changed = true;
            }
            if (!s.has("volV2")) {
                // 1.8: louder adhan by default (it sounded much quieter than the Quran)
                JSONArray v = s.optJSONArray("adhanVol");
                if (v != null && v.toString().equals("[55,70,70,70,70]")) s.put("adhanVol", new JSONArray(new int[]{85, 100, 100, 100, 100}));
                s.put("volV2", true);
                changed = true;
            }
            if (!s.has("methodV2")) {
                // 1.7: in North America use ISNA with Hanafi Asr (matches local masjid timetables) instead of the Umm al-Qura default
                double la = s.optDouble("lat", 0), lo = s.optDouble("lng", 0);
                if (la > 14 && la < 72 && lo > -170 && lo < -50 && "umm_al_qura".equals(s.optString("method"))) {
                    s.put("method", "isna");
                    s.put("hanafi", true);
                }
                s.put("methodV2", true);
                changed = true;
            }
            if (!s.has("quranV2")) { s.put("quranSource", "folder"); s.put("quranV2", true); changed = true; } // 1.5: Yassin Al-Jazairi by default
            if (!s.has("langV2")) { s.put("lang", "both"); s.put("langV2", true); changed = true; } // 1.5: bilingual by default
            if (changed) p.edit().putString(KEY, s.toString()).apply();
            return s;
        } catch (JSONException e) {
            return d;
        }
    }

    /** The usual calculation method for a country (ISO code), used when the location is set. */
    public static String methodForCountry(String cc) {
        if (cc == null) return null;
        switch (cc.toUpperCase(java.util.Locale.US)) {
            case "US": case "CA": return "isna";
            case "SA": case "YE": case "BH": return "umm_al_qura";
            case "EG": case "SD": case "LY": case "SY": case "LB": case "IQ": case "JO": case "PS": return "egypt";
            case "PK": case "IN": case "BD": case "AF": return "karachi";
            case "AE": return "dubai";
            case "KW": return "kuwait";
            case "QA": return "qatar";
            case "SG": case "MY": case "ID": case "BN": return "singapore";
            case "TR": return "turkey";
            case "FR": return "uoif";
            default: return "mwl";
        }
    }

    /** Merges the given keys into the stored settings. */
    public static synchronized JSONObject merge(Context c, JSONObject patch) throws JSONException {
        JSONObject s = load(c);
        JSONArray names = patch.names();
        for (int i = 0; names != null && i < names.length(); i++) {
            String k = names.getString(i);
            s.put(k, patch.get(k));
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, s.toString()).apply();
        return s;
    }

    public static void put(Context c, String key, Object value) {
        try {
            JSONObject patch = new JSONObject();
            patch.put(key, value);
            merge(c, patch);
        } catch (JSONException ignored) {
        }
    }

    public static PrayerCalc.Params params(JSONObject s) {
        PrayerCalc.Params p = new PrayerCalc.Params();
        p.lat = s.optDouble("lat", 24.7136);
        p.lng = s.optDouble("lng", 46.6753);
        p.elevation = s.optDouble("elevation", 0);
        p.method = s.optString("method", "umm_al_qura");
        p.hanafi = s.optBoolean("hanafi", false);
        p.highLat = s.optString("highLat", "middle");
        p.hijriOffset = s.optInt("hijriOffset", 0);
        JSONArray adj = s.optJSONArray("adj");
        for (int i = 0; i < 6; i++) p.userAdj[i] = adj == null ? 0 : adj.optInt(i, 0);
        return p;
    }

    private static String randomToken() {
        String abc = "abcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(abc.charAt(r.nextInt(abc.length())));
        return sb.toString();
    }
}
