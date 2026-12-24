import app.bayt.adhan.PrayerCalc;
import java.time.LocalDate;

/** Prints prayer days as JSON for the browser preview (Riyadh, Umm al-Qura). */
public class Fixture {
    public static void main(String[] a) {
        LocalDate start = LocalDate.parse(a.length > 0 ? a[0] : "2026-12-01");
        int n = a.length > 1 ? Integer.parseInt(a[1]) : 120;
        PrayerCalc.Params p = new PrayerCalc.Params();
        p.lat = 24.7136; p.lng = 46.6753; p.method = "umm_al_qura";
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < n; i++) {
            LocalDate d = start.plusDays(i);
            long[] t = PrayerCalc.compute(p, d);
            if (i > 0) sb.append(',');
            sb.append('"').append(d).append("\":{\"date\":\"").append(d).append("\",\"times\":{");
            for (int k = 0; k < 6; k++) sb.append(k > 0 ? "," : "").append('"').append(PrayerCalc.KEYS[k]).append("\":").append(t[k]);
            sb.append("},\"morning\":").append(t[1] - 30 * 60000L).append(",\"evening\":").append(t[4] - 45 * 60000L).append('}');
        }
        System.out.println(sb.append('}'));
    }
}
