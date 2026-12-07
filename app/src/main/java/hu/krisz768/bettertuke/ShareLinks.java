package hu.krisz768.bettertuke;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Pattern;

import hu.krisz768.bettertuke.Database.BusPlaces;
import hu.krisz768.bettertuke.RoutePlanner.Journey;
import hu.krisz768.bettertuke.RoutePlannerFragment.PlannerPlace;

// The links of the screens, the same as the website's (docs/links.md of the web project): the
// share buttons send them, MainActivity opens them (App Links). A change here needs the same
// change on the web.
public final class ShareLinks {
    public static final String BASE_URL = "https://pecslines.hu";
    private static final String HOST = "pecslines.hu";

    private static final Pattern DATE = Pattern.compile("\\d{8}");
    private static final Pattern TIME = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");
    // GTFS ids (trip, stop) are plain; anything else is refused, they end up in SQL queries
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_.:+\\-]{1,100}");
    // Journey.Ref: "walk" or rides date:trip:board:alight[:c], joined by ","
    private static final Pattern REF = Pattern.compile("walk|\\d{8}(:[^:,]+){3}(:c)?(,\\d{8}(:[^:,]+){3}(:c)?)*");

    private ShareLinks() {
    }

    // ---- Screens ----

    // Incoming buses. StopId "-1": all platforms. Date / Time: the chosen time, null: now
    public static String Stop(int PlaceId, String StopId, String Date, String Time) {
        StringBuilder Url = new StringBuilder(BASE_URL).append("/stop/").append(PlaceId);
        Query(Url, "platform", StopId == null || StopId.equals("-1") ? "all" : StopId);
        // Only together, as the web reads them
        if (IsValidDate(Date) && IsValidTime(Time)) {
            Query(Url, "date", Date);
            Query(Url, "time", Time);
        }
        return Url.toString();
    }

    // Bus tracking. Date: the service day of the run (always given, the link may be opened on
    // another day). StopId: the stop the user came from, "-1": none
    public static String Trip(String TripId, String Date, String StopId) {
        StringBuilder Url = new StringBuilder(BASE_URL).append("/trip/").append(EncodeSegment(TripId));
        Query(Url, "date", Date);
        Query(Url, "stop", StopId == null || StopId.equals("-1") ? null : StopId);
        return Url.toString();
    }

    // Stops near a point
    public static String Near(double Latitude, double Longitude) {
        StringBuilder Url = new StringBuilder(BASE_URL).append("/near");
        Query(Url, "lat", String.format(Locale.US, "%.6f", Latitude));
        Query(Url, "lon", String.format(Locale.US, "%.6f", Longitude));
        return Url.toString();
    }

    // Route planner. Date / Time null: now. Ref: Journey.Ref of the selected option, null: none
    public static String Plan(PlannerPlace From, PlannerPlace To, boolean ArriveBy, String Date, String Time, String Ref) {
        StringBuilder Url = new StringBuilder(BASE_URL).append("/plan");
        Query(Url, "from", EncodePlace(From));
        Query(Url, "to", EncodePlace(To));
        Query(Url, "arrive", ArriveBy ? "1" : null);
        Query(Url, "date", Date);
        Query(Url, "time", Time);
        Query(Url, "r", Ref);
        return Url.toString();
    }

    // Schedule (ShowSchedule). StopId "-1": every line. Direction, Date, PreSelected only with a line
    public static String Schedule(String StopId, String LineNum, String Direction, String Date, boolean PreSelected) {
        StringBuilder Url = new StringBuilder(BASE_URL).append("/schedule");
        Query(Url, "stop", StopId == null || StopId.equals("-1") ? null : StopId);
        Query(Url, "line", LineNum);
        if (LineNum != null) {
            Query(Url, "dir", Direction);
            Query(Url, "date", Date);
            Query(Url, "pre", PreSelected ? "1" : null);
        }
        return Url.toString();
    }

    // Active buses. Type: the bus type shown, null: the list
    public static String Active(String Type) {
        StringBuilder Url = new StringBuilder(BASE_URL).append("/active");
        Query(Url, "type", Type);
        return Url.toString();
    }

    // Transfers at a stop of a run. Date null: the run of today (live)
    public static String Switch(String TripId, String StopId, String CurrentStopId, String Date) {
        StringBuilder Url = new StringBuilder(BASE_URL).append("/switch");
        Query(Url, "trip", TripId);
        Query(Url, "stop", StopId);
        Query(Url, "current", CurrentStopId);
        Query(Url, "date", Date);
        return Url.toString();
    }

    // ---- Planner places: me | s,<place> | p,<lat>,<lon>,<label> | b,<trip>,<date>,<label> ----

    public static String EncodePlace(PlannerPlace Place) {
        if (Place == null) {
            return null;
        }
        String Label = Place.getLabel() != null ? Place.getLabel() : "";
        switch (Place.getType()) {
            case MyLocation:
                return "me";
            case Stop:
                return "s," + Place.getPlaceId();
            case Point:
                return String.format(Locale.US, "p,%.6f,%.6f,", Place.getLatitude(), Place.getLongitude()) + Label;
            case Bus:
            default:
                return "b," + Journey.EncodeComponent(Place.getTripId() != null ? Place.getTripId() : "") + "," + (Place.getTripDate() != null ? Place.getTripDate() : "") + "," + Label;
        }
    }

    // null if broken or unknown. "me" is returned as is, the caller checks the location permission.
    public static PlannerPlace DecodePlace(String Value, HashMap<Integer, BusPlaces> Places, String MyLocationLabel, String PointLabel) {
        if (Value == null || Value.isEmpty()) {
            return null;
        }
        if (Value.equals("me")) {
            return PlannerPlace.MyLocation(MyLocationLabel);
        }
        String[] Parts = Value.split(",", -1);
        try {
            switch (Parts[0]) {
                case "s": {
                    BusPlaces Place = Places.get(Integer.parseInt(Parts[1]));
                    return Place == null ? null : PlannerPlace.OfStop(Place.getId(), Place.getName().trim());
                }
                case "p": {
                    double Lat = Double.parseDouble(Parts[1]);
                    double Lon = Double.parseDouble(Parts[2]);
                    if (Double.isNaN(Lat) || Double.isNaN(Lon) || Math.abs(Lat) > 90 || Math.abs(Lon) > 180) {
                        return null;
                    }
                    // The label may contain commas too
                    String Label = Parts.length > 3 ? TextUtils.join(",", Arrays.copyOfRange(Parts, 3, Parts.length)).trim() : "";
                    return PlannerPlace.OfPoint(Lat, Lon, Label.isEmpty() ? PointLabel : Label);
                }
                case "b": {
                    // Uri.decode keeps '+' as it is, like decodeURIComponent
                    String TripId = Uri.decode(Parts[1]);
                    if (!IsValidId(TripId)) {
                        return null;
                    }
                    String Date = Parts.length > 2 && IsValidDate(Parts[2]) ? Parts[2] : null;
                    String Label = Parts.length > 3 ? TextUtils.join(",", Arrays.copyOfRange(Parts, 3, Parts.length)) : "";
                    return PlannerPlace.OfBus(TripId, Date, Label);
                }
                default:
                    return null;
            }
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- Checks of the values of an opened link ----

    // yyyyMMdd of a real day
    public static boolean IsValidDate(String Value) {
        if (Value == null || !DATE.matcher(Value).matches()) {
            return false;
        }
        SimpleDateFormat Format = new SimpleDateFormat("yyyyMMdd", Locale.US);
        Format.setLenient(false);
        try {
            return Format.parse(Value) != null;
        } catch (Exception e) {
            return false;
        }
    }

    // HH:mm
    public static boolean IsValidTime(String Value) {
        return Value != null && TIME.matcher(Value).matches();
    }

    public static boolean IsValidId(String Value) {
        return Value != null && ID.matcher(Value).matches();
    }

    public static boolean IsValidRef(String Value) {
        return Value != null && Value.length() <= 4000 && REF.matcher(Value).matches();
    }

    // A link of the website (the App Links intent filter of SplashActivity)
    public static boolean IsAppLink(Uri Link) {
        return Link != null && "https".equalsIgnoreCase(Link.getScheme()) && HOST.equalsIgnoreCase(Link.getHost());
    }

    // ---- Encoding: as the web's router writes its URLs, so both apps make the same links ----

    private static void Query(StringBuilder Url, String Name, String Value) {
        if (Value == null || Value.isEmpty()) {
            return;
        }
        Url.append(Url.indexOf("?") < 0 ? '?' : '&').append(Name).append('=').append(EncodeQuery(Value));
    }

    // Angular's encodeUriQuery: encodeURIComponent, but @ : $ , ; stay readable
    private static String EncodeQuery(String Value) {
        return Readable(Journey.EncodeComponent(Value)).replace("%3B", ";");
    }

    // Angular's encodeUriSegment
    private static String EncodeSegment(String Value) {
        return Readable(Journey.EncodeComponent(Value)).replace("(", "%28").replace(")", "%29").replace("%26", "&");
    }

    private static String Readable(String Encoded) {
        return Encoded.replace("%40", "@").replace("%3A", ":").replace("%24", "$").replace("%2C", ",");
    }

    // ---- Share ----

    // The share sheet with "<title>\n<link>"
    public static void Share(Context Ctx, String Title, String Url) {
        Intent Send = new Intent(Intent.ACTION_SEND);
        Send.setType("text/plain");
        if (Title != null && !Title.trim().isEmpty()) {
            Send.putExtra(Intent.EXTRA_TEXT, Title.trim() + "\n" + Url);
            Send.putExtra(Intent.EXTRA_SUBJECT, Title.trim());
        } else {
            Send.putExtra(Intent.EXTRA_TEXT, Url);
        }
        Ctx.startActivity(Intent.createChooser(Send, null));
    }
}
