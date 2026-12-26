import app.bayt.adhan.PrayerCalc;
import java.time.LocalDate;

/** Prints computed times as CSV lines: city,method,hanafi,date,fajr..isha (epoch ms). */
public class PrayerCalcTest {
    public static void main(String[] a) {
        Object[][] cities = {
            {"Riyadh", 24.7136, 46.6753}, {"Makkah", 21.4225, 39.8262}, {"Dubai", 25.2048, 55.2708},
            {"Cairo", 30.0444, 31.2357}, {"NewYork", 40.7128, -74.0060}, {"London", 51.5072, -0.1276},
            {"Oslo", 59.9139, 10.7522}, {"Sydney", -33.8688, 151.2093}, {"Karachi", 24.8607, 67.0011},
            {"Istanbul", 41.0082, 28.9784}, {"Doha", 25.2854, 51.5310}, {"Jakarta", -6.2088, 106.8456}};
        LocalDate[] dates = {LocalDate.of(2026,12,23), LocalDate.of(2027,3,1), LocalDate.of(2027,6,21), LocalDate.of(2027,9,22)};
        for (Object[] c : cities) for (PrayerCalc.Method m : PrayerCalc.METHODS) for (int h = 0; h < 2; h++) for (LocalDate d : dates) {
            PrayerCalc.Params p = new PrayerCalc.Params();
            p.lat = (Double) c[1]; p.lng = (Double) c[2]; p.method = m.id; p.hanafi = h == 1;
            p.highLat = "middle";
            long[] t = PrayerCalc.compute(p, d);
            StringBuilder sb = new StringBuilder();
            sb.append(c[0]).append(',').append(c[1]).append(',').append(c[2]).append(',').append(m.id).append(',').append(h).append(',').append(d);
            for (long x : t) sb.append(',').append(x);
            System.out.println(sb);
        }
    }
}
