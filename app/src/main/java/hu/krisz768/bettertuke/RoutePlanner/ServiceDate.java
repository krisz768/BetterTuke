package hu.krisz768.bettertuke.RoutePlanner;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

// Service days as yyyyMMdd strings, the format of the GTFS files and of the app's database.
// Uses Calendar instead of java.time because of minSdk 24.
public final class ServiceDate {
    public static final TimeZone TIME_ZONE = TimeZone.getTimeZone("Europe/Budapest");
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private ServiceDate() {
    }

    private static Calendar Parse(String Date, TimeZone Zone) {
        Calendar Cal = new GregorianCalendar(Zone, Locale.US);
        Cal.clear();
        Cal.set(Integer.parseInt(Date.substring(0, 4)), Integer.parseInt(Date.substring(4, 6)) - 1, Integer.parseInt(Date.substring(6, 8)), 0, 0, 0);
        return Cal;
    }

    private static String Format(Calendar Cal) {
        return String.format(Locale.US, "%04d%02d%02d", Cal.get(Calendar.YEAR), Cal.get(Calendar.MONTH) + 1, Cal.get(Calendar.DAY_OF_MONTH));
    }

    public static String AddDays(String Date, int Days) {
        Calendar Cal = Parse(Date, UTC);
        Cal.add(Calendar.DAY_OF_MONTH, Days);
        return Format(Cal);
    }

    public static int DaysBetween(String From, String To) {
        return (int) ((Parse(To, UTC).getTimeInMillis() - Parse(From, UTC).getTimeInMillis()) / 86400000L);
    }

    // 1 = Monday ... 7 = Sunday
    public static int DayOfWeek(String Date) {
        int Day = Parse(Date, UTC).get(Calendar.DAY_OF_WEEK);
        return Day == Calendar.SUNDAY ? 7 : Day - 1;
    }

    // Epoch seconds of the local midnight the day starts with. GTFS times are counted from here
    // (strictly from noon minus 12 hours, which only differs on the two DST change days).
    public static long MidnightEpoch(String Date) {
        return Parse(Date, TIME_ZONE).getTimeInMillis() / 1000L;
    }

    public static String FromEpoch(long EpochSeconds) {
        Calendar Cal = new GregorianCalendar(TIME_ZONE, Locale.US);
        Cal.setTimeInMillis(EpochSeconds * 1000L);
        return Format(Cal);
    }
}
