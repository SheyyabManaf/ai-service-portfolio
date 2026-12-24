package app.bayt.adhan;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;

/**
 * Prayer time calculation (astronomical), based on the well-known PrayTimes.org
 * algorithm, with the per-method minute adjustments used by the Adhan library
 * so results match common apps to within a minute.
 *
 * Pure Java (no Android classes) so it can be unit-tested on a desktop JVM.
 * All results are UTC epoch milliseconds, rounded to the minute.
 */
public final class PrayerCalc {

    public static final String[] KEYS = {"fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"};
    public static final int FAJR = 0, SUNRISE = 1, DHUHR = 2, ASR = 3, MAGHRIB = 4, ISHA = 5;

    /** Calculation method definition. */
    public static final class Method {
        public final String id;
        public final double fajrAngle;
        public final double ishaAngle;   // used when ishaMinutes == 0
        public final int ishaMinutes;    // minutes after maghrib, 0 = use angle
        public final int[] adj;          // built-in minute adjustments, by KEYS order

        Method(String id, double fajrAngle, double ishaAngle, int ishaMinutes, int... adj) {
            this.id = id;
            this.fajrAngle = fajrAngle;
            this.ishaAngle = ishaAngle;
            this.ishaMinutes = ishaMinutes;
            this.adj = adj.length == 6 ? adj : new int[6];
        }
    }

    public static final Method[] METHODS = {
        new Method("umm_al_qura", 18.5, 0, 90),
        new Method("mwl", 18, 17, 0, 0, 0, 1, 0, 0, 0),
        new Method("isna", 15, 15, 0, 0, 0, 1, 0, 0, 0),
        new Method("egypt", 19.5, 17.5, 0, 0, 0, 1, 0, 0, 0),
        new Method("karachi", 18, 18, 0, 0, 0, 1, 0, 0, 0),
        new Method("dubai", 18.2, 18.2, 0, 0, -3, 3, 3, 3, 0),
        new Method("kuwait", 18, 17.5, 0),
        new Method("qatar", 18, 0, 90),
        new Method("singapore", 20, 18, 0, 0, 0, 1, 0, 0, 0),
        new Method("turkey", 18, 17, 0, 0, -7, 5, 4, 7, 0),
        new Method("uoif", 12, 12, 0),
    };

    public static Method method(String id) {
        for (Method m : METHODS) if (m.id.equals(id)) return m;
        return METHODS[0];
    }

    /** Inputs for one calculation. */
    public static final class Params {
        public double lat, lng, elevation;
        public String method = "umm_al_qura";
        public boolean hanafi;
        /** "middle", "seventh", "angle" or "none". */
        public String highLat = "middle";
        /** User minute adjustments, by KEYS order. */
        public int[] userAdj = new int[6];
        /** Days to shift the Hijri date (only matters for Umm al-Qura Ramadan isha). */
        public int hijriOffset;
    }

    private PrayerCalc() {}

    /** Returns 6 UTC epoch-millisecond times (fajr, sunrise, dhuhr, asr, maghrib, isha). */
    public static long[] compute(Params p, LocalDate date) {
        Method m = method(p.method);
        double lat = p.lat, lng = p.lng;
        double jDate = julian(date.getYear(), date.getMonthValue(), date.getDayOfMonth()) - lng / (15.0 * 24.0);
        double riseSet = 0.833 + 0.0347 * Math.sqrt(Math.max(0, p.elevation));
        double asrFactor = p.hanafi ? 2 : 1;
        boolean ishaByAngle = m.ishaMinutes == 0;

        // initial guesses in hours: fajr, sunrise, dhuhr, asr, sunset, isha
        double[] t = {5, 6, 12, 13, 18, 18};
        for (int iter = 0; iter < 3; iter++) {
            double[] d = new double[6];
            for (int i = 0; i < 6; i++) d[i] = t[i] / 24.0;
            double[] n = new double[6];
            n[0] = sunAngleTime(jDate, lat, m.fajrAngle, d[0], true);
            n[1] = sunAngleTime(jDate, lat, riseSet, d[1], true);
            n[2] = midDay(jDate, d[2]);
            n[3] = asrTime(jDate, lat, asrFactor, d[3]);
            n[4] = sunAngleTime(jDate, lat, riseSet, d[4], false);
            n[5] = ishaByAngle ? sunAngleTime(jDate, lat, m.ishaAngle, d[5], false) : n[4];
            t = n;
        }
        // local solar hours -> UTC hours
        for (int i = 0; i < 6; i++) t[i] = t[i] - lng / 15.0;
        double sunrise = t[1], sunset = t[4];
        double fajr = t[0], isha = t[5];

        int ishaMin = m.ishaMinutes;
        if (!ishaByAngle && m.id.equals("umm_al_qura") && isRamadan(date, p.hijriOffset)) ishaMin = 120;
        if (!ishaByAngle) isha = sunset + ishaMin / 60.0;

        // high latitude safety (only changes times when needed)
        if (!"none".equals(p.highLat)) {
            double night = fixHour(sunrise - sunset); // sunset -> next sunrise
            double fajrPortion = nightPortion(p.highLat, m.fajrAngle, night);
            if (Double.isNaN(fajr) || fixHour(sunrise - fajr) > fajrPortion) fajr = sunrise - fajrPortion;
            if (ishaByAngle) {
                double ishaPortion = nightPortion(p.highLat, m.ishaAngle, night);
                if (Double.isNaN(isha) || fixHour(isha - sunset) > ishaPortion) isha = sunset + ishaPortion;
            }
        }

        double[] hours = {fajr, sunrise, t[2], t[3], sunset, isha};
        long midnight = date.atStartOfDay().toEpochSecond(ZoneOffset.UTC) * 1000L;
        long[] out = new long[6];
        for (int i = 0; i < 6; i++) {
            if (Double.isNaN(hours[i])) { out[i] = -1; continue; }
            int adjMin = m.adj[i] + (p.userAdj != null && p.userAdj.length == 6 ? p.userAdj[i] : 0);
            long ms = midnight + Math.round(hours[i] * 3600000.0) + adjMin * 60000L;
            out[i] = roundToMinute(ms);
        }
        return out;
    }

    public static boolean isRamadan(LocalDate date, int hijriOffset) {
        try {
            HijrahDate h = HijrahDate.from(date.plusDays(hijriOffset));
            return h.get(ChronoField.MONTH_OF_YEAR) == 9;
        } catch (Exception e) {
            return false;
        }
    }

    static long roundToMinute(long ms) {
        return Math.floorDiv(ms + 30000L, 60000L) * 60000L;
    }

    private static double nightPortion(String rule, double angle, double night) {
        double portion;
        if ("seventh".equals(rule)) portion = 1.0 / 7.0;
        else if ("angle".equals(rule)) portion = angle / 60.0;
        else portion = 0.5;
        return portion * night;
    }

    // ---- astronomy -------------------------------------------------------

    private static double[] sunPosition(double jd) {
        double D = jd - 2451545.0;
        double g = fixAngle(357.529 + 0.98560028 * D);
        double q = fixAngle(280.459 + 0.98564736 * D);
        double L = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g));
        double e = 23.439 - 0.00000036 * D;
        double RA = darctan2(dcos(e) * dsin(L), dcos(L)) / 15.0;
        double eqt = q / 15.0 - fixHour(RA);
        double decl = darcsin(dsin(e) * dsin(L));
        return new double[]{decl, eqt};
    }

    private static double midDay(double jDate, double time) {
        double eqt = sunPosition(jDate + time)[1];
        return fixHour(12 - eqt);
    }

    private static double sunAngleTime(double jDate, double lat, double angle, double time, boolean ccw) {
        double decl = sunPosition(jDate + time)[0];
        double noon = midDay(jDate, time);
        double cosT = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat));
        if (cosT > 1 || cosT < -1) return Double.NaN;
        double T = darccos(cosT) / 15.0;
        return noon + (ccw ? -T : T);
    }

    private static double asrTime(double jDate, double lat, double factor, double time) {
        double decl = sunPosition(jDate + time)[0];
        double angle = -darccot(factor + dtan(Math.abs(lat - decl)));
        return sunAngleTime(jDate, lat, angle, time, false);
    }

    static double julian(int year, int month, int day) {
        if (month <= 2) { year -= 1; month += 12; }
        double A = Math.floor(year / 100.0);
        double B = 2 - A + Math.floor(A / 4.0);
        return Math.floor(365.25 * (year + 4716)) + Math.floor(30.6001 * (month + 1)) + day + B - 1524.5;
    }

    private static double dsin(double d) { return Math.sin(Math.toRadians(d)); }
    private static double dcos(double d) { return Math.cos(Math.toRadians(d)); }
    private static double dtan(double d) { return Math.tan(Math.toRadians(d)); }
    private static double darcsin(double x) { return Math.toDegrees(Math.asin(x)); }
    private static double darccos(double x) { return Math.toDegrees(Math.acos(x)); }
    private static double darctan2(double y, double x) { return Math.toDegrees(Math.atan2(y, x)); }
    private static double darccot(double x) { return Math.toDegrees(Math.atan(1 / x)); }
    private static double fixAngle(double a) { a = a - 360.0 * Math.floor(a / 360.0); return a < 0 ? a + 360 : a; }
    private static double fixHour(double a) { a = a - 24.0 * Math.floor(a / 24.0); return a < 0 ? a + 24 : a; }
}
