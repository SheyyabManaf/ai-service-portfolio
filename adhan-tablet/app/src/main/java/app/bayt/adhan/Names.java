package app.bayt.adhan;

/** Prayer names for notifications (the web UI has its own translations). */
public final class Names {
    private Names() {}

    public static String prayerAr(String key) {
        switch (key) {
            case "fajr": return "الفجر";
            case "dhuhr": return "الظهر";
            case "asr": return "العصر";
            case "maghrib": return "المغرب";
            case "isha": return "العشاء";
            default: return key;
        }
    }

    public static String azkar(String key, boolean ar) {
        if ("morning".equals(key)) return ar ? "أذكار الصباح" : "Morning azkar";
        return ar ? "أذكار المساء" : "Evening azkar";
    }

    public static String prayerEn(String key) {
        switch (key) {
            case "fajr": return "Fajr";
            case "dhuhr": return "Dhuhr";
            case "asr": return "Asr";
            case "maghrib": return "Maghrib";
            case "isha": return "Isha";
            default: return key;
        }
    }
}
