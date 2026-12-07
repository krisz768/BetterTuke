package hu.krisz768.bettertuke.RoutePlanner;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Understands a place handed to the app from outside, to plan a route to it:
//  - a geo: URI (another app opens an address or a position): geo:46.07,18.23,
//    geo:0,0?q=46.07,18.23(Label), geo:0,0?q=Rákóczi út 15, Pécs
//  - a text shared from Google Maps: place name / address lines and a maps link, the link either
//    long (https://www.google.com/maps/place/...!3d46.07!4d18.23) or short
//    (https://maps.app.goo.gl/...), which has to be resolved over the network first.
// Pure Java, no network here (see RoutePlannerFragment.LocationLinkResolver).
public final class LocationLink {
    public enum Kind {
        NONE,
        // Latitude / Longitude known
        COORDINATES,
        // Only an address / place name (Query), to be found with the geocoder
        QUERY,
        // A short link (Url) to follow to the real maps link
        SHORT_LINK
    }

    public static final class Result {
        public final Kind Type;
        public final double Latitude;
        public final double Longitude;
        // Name of the place if the link / text gives one, otherwise null
        public final String Label;
        public final String Query;
        public final String Url;

        private Result(Kind Type, double Latitude, double Longitude, String Label, String Query, String Url) {
            this.Type = Type;
            this.Latitude = Latitude;
            this.Longitude = Longitude;
            this.Label = Label;
            this.Query = Query;
            this.Url = Url;
        }

        static Result None() {
            return new Result(Kind.NONE, 0, 0, null, null, null);
        }

        static Result Coordinates(double Lat, double Lon, String Label) {
            return new Result(Kind.COORDINATES, Lat, Lon, Label, null, null);
        }

        static Result Query(String Query, String Label) {
            return new Result(Kind.QUERY, 0, 0, Label, Query, null);
        }

        public static Result ShortLink(String Url, String Label) {
            return new Result(Kind.SHORT_LINK, 0, 0, Label, null, Url);
        }

        // The label of the shared text when the link itself has none
        public Result WithLabelIfMissing(String Fallback) {
            if (Label != null || Fallback == null) {
                return this;
            }
            return new Result(Type, Latitude, Longitude, Fallback, Query, Url);
        }
    }

    private static final Pattern URL = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);
    private static final String NUMBER = "(-?\\d{1,3}(?:\\.\\d+)?)";
    private static final Pattern COORDINATES = Pattern.compile(NUMBER + "\\s*,\\s*" + NUMBER);
    // A position written in a shared text: decimals required, so an address like "u. 5, 12" isn't one
    private static final Pattern TEXT_COORDINATES = Pattern.compile("(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})");
    // The exact position of a place in a long maps link
    private static final Pattern PLACE_POSITION = Pattern.compile("!3d" + NUMBER + "!4d" + NUMBER);
    // The center of the map view in a long maps link
    private static final Pattern VIEW_CENTER = Pattern.compile("/@" + NUMBER + "," + NUMBER);
    private static final Pattern PLACE_NAME = Pattern.compile("/maps/place/([^/@?]+)");
    private static final Pattern SEARCH_TEXT = Pattern.compile("/maps/search/([^/@?]+)");

    private LocationLink() {
    }

    public static Result Parse(String Text) {
        if (Text == null || Text.trim().isEmpty()) {
            return Result.None();
        }
        String T = Text.trim();
        if (T.regionMatches(true, 0, "geo:", 0, 4)) {
            return ParseGeo(T);
        }

        // Links in the text, the rest are lines like the place name and the address
        List<String> Urls = new ArrayList<>();
        Matcher M = URL.matcher(T);
        while (M.find()) {
            Urls.add(M.group());
        }
        String Rest = URL.matcher(T).replaceAll(" ");
        List<String> Lines = new ArrayList<>();
        for (String Line : Rest.split("\\r?\\n")) {
            if (!Line.trim().isEmpty()) {
                Lines.add(Line.trim());
            }
        }
        String Label = Lines.isEmpty() ? null : Lines.get(0);

        Result Short = null;
        for (String Url : Urls) {
            Result R = ParseUrl(Url).WithLabelIfMissing(Label);
            if (R.Type == Kind.COORDINATES || R.Type == Kind.QUERY) {
                return R;
            }
            if (R.Type == Kind.SHORT_LINK && Short == null) {
                Short = R;
            }
        }
        if (Short != null) {
            return Short;
        }

        // No usable link: a position or an address as text
        Matcher C = TEXT_COORDINATES.matcher(Rest);
        if (C.find() && IsPosition(C.group(1), C.group(2))) {
            String Without = Rest.replace(C.group(), " ").trim();
            return Result.Coordinates(Double.parseDouble(C.group(1)), Double.parseDouble(C.group(2)), Without.isEmpty() ? null : FirstLine(Without));
        }
        if (!Lines.isEmpty()) {
            // String.join is API 26+
            StringBuilder All = new StringBuilder();
            for (String Line : Lines) {
                All.append(All.length() == 0 ? "" : ", ").append(Line);
            }
            return Result.Query(All.toString(), Label);
        }
        return Result.None();
    }

    private static String FirstLine(String Text) {
        for (String Line : Text.split("\\r?\\n")) {
            if (!Line.trim().isEmpty()) {
                return Line.trim();
            }
        }
        return null;
    }

    private static boolean IsPosition(String Lat, String Lon) {
        try {
            double A = Double.parseDouble(Lat);
            double B = Double.parseDouble(Lon);
            return Math.abs(A) <= 90 && Math.abs(B) <= 180 && !(A == 0 && B == 0);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    static String Decode(String Text) {
        try {
            return URLDecoder.decode(Text, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return Text;
        }
    }

    // Value of a query parameter of a link, decoded, null if missing
    static String Parameter(String Url, String Name) {
        int Start = Url.indexOf('?');
        if (Start < 0) {
            return null;
        }
        String Query = Url.substring(Start + 1);
        int Hash = Query.indexOf('#');
        if (Hash >= 0) {
            Query = Query.substring(0, Hash);
        }
        for (String Pair : Query.split("&")) {
            int Eq = Pair.indexOf('=');
            String Key = Eq < 0 ? Pair : Pair.substring(0, Eq);
            if (Key.equalsIgnoreCase(Name)) {
                return Decode(Eq < 0 ? "" : Pair.substring(Eq + 1));
            }
        }
        return null;
    }

    // geo:LAT,LON[;...][?q=...]
    static Result ParseGeo(String Uri) {
        String Body = Uri.substring(4);
        int Question = Body.indexOf('?');
        String Path = Question < 0 ? Body : Body.substring(0, Question);
        int Semicolon = Path.indexOf(';');
        if (Semicolon >= 0) {
            Path = Path.substring(0, Semicolon);
        }
        Path = Decode(Path);

        double Lat = 0;
        double Lon = 0;
        boolean HasPosition = false;
        Matcher P = COORDINATES.matcher(Path);
        if (P.lookingAt() && IsPosition(P.group(1), P.group(2))) {
            Lat = Double.parseDouble(P.group(1));
            Lon = Double.parseDouble(P.group(2));
            HasPosition = true;
        }

        String Q = Question < 0 ? null : Parameter("?" + Body.substring(Question + 1), "q");
        if (Q != null && !Q.trim().isEmpty()) {
            Q = Q.trim();
            // q=LAT,LON(Label)
            Matcher C = Pattern.compile("^" + COORDINATES.pattern() + "\\s*(?:\\((.*)\\))?$").matcher(Q);
            if (C.matches() && IsPosition(C.group(1), C.group(2))) {
                String Label = C.group(3) != null && !C.group(3).trim().isEmpty() ? C.group(3).trim() : null;
                return Result.Coordinates(Double.parseDouble(C.group(1)), Double.parseDouble(C.group(2)), Label);
            }
            // An address; with a position too, the position is the place and the address its name
            return HasPosition ? Result.Coordinates(Lat, Lon, Q) : Result.Query(Q, Q);
        }
        return HasPosition ? Result.Coordinates(Lat, Lon, null) : Result.None();
    }

    // A maps link: the position of the place, or what to search for; a short link to follow
    public static Result ParseUrl(String Url) {
        String Lower = Url.toLowerCase(java.util.Locale.ROOT);

        // The EU cookie consent page carries the real link
        if (Lower.contains("consent.google.")) {
            String Continue = Parameter(Url, "continue");
            return Continue != null ? ParseUrl(Continue) : Result.None();
        }
        if (Lower.contains("maps.app.goo.gl") || Lower.contains("goo.gl/maps")) {
            return Result.ShortLink(Url, null);
        }
        boolean Maps = Lower.contains("google.") && Lower.contains("/maps") || Lower.contains("maps.google.");
        if (!Maps) {
            return Result.None();
        }

        String Name = null;
        Matcher N = PLACE_NAME.matcher(Url);
        if (N.find()) {
            Name = Decode(N.group(1)).trim();
            if (Name.isEmpty()) {
                Name = null;
            }
        }

        Matcher Place = PLACE_POSITION.matcher(Url);
        if (Place.find() && IsPosition(Place.group(1), Place.group(2))) {
            return Result.Coordinates(Double.parseDouble(Place.group(1)), Double.parseDouble(Place.group(2)), Name);
        }

        for (String Key : new String[]{"q", "query", "destination", "daddr", "ll"}) {
            String Value = Parameter(Url, Key);
            if (Value == null || Value.trim().isEmpty()) {
                continue;
            }
            Value = Value.trim();
            Matcher C = COORDINATES.matcher(Value);
            if (C.matches() && IsPosition(C.group(1), C.group(2))) {
                return Result.Coordinates(Double.parseDouble(C.group(1)), Double.parseDouble(C.group(2)), Name);
            }
            if (!Key.equals("ll")) {
                return Result.Query(Value, Name != null ? Name : Value);
            }
        }

        Matcher Center = VIEW_CENTER.matcher(Url);
        if (Center.find() && IsPosition(Center.group(1), Center.group(2))) {
            return Result.Coordinates(Double.parseDouble(Center.group(1)), Double.parseDouble(Center.group(2)), Name);
        }
        if (Name != null) {
            return Result.Query(Name, Name);
        }
        Matcher S = SEARCH_TEXT.matcher(Url);
        if (S.find()) {
            String Text = Decode(S.group(1)).trim();
            if (!Text.isEmpty()) {
                return Result.Query(Text, Text);
            }
        }
        return Result.None();
    }
}
