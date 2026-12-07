package hu.krisz768.bettertuke.RoutePlanner;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;

/**
 * The reference of a journey (Journey.Ref, "r" of the web's docs/links.md): its rides in order,
 * date:trip:board stop:alight stop[:c] joined by ",", or "walk" for walking all the way. Shared
 * links carry it, and the planner keeps the selected journey by it: the found one with the same
 * reference, else the one rebuilt from it (JourneyPlanner.Rebuild), with a notice when it can't
 * be made any more. The web's backend (JourneyRef.php) does the same.
 */
public final class JourneyRef {
    public static final String WALK = "walk";
    private static final int MAX_RIDES = 8;

    public static final class Ride {
        public final String Date;
        public final String TripId;
        public final String BoardStop;
        public final String AlightStop;
        // The bus of the previous ride goes on as this run
        public final boolean Continued;

        Ride(String Date, String TripId, String BoardStop, String AlightStop, boolean Continued) {
            this.Date = Date;
            this.TripId = TripId;
            this.BoardStop = BoardStop;
            this.AlightStop = AlightStop;
            this.Continued = Continued;
        }
    }

    // Why a kept journey can't be made any more, in the order they count
    public static final class Notice {
        public enum Kind { MissedTransfer, NotRunning, Ended }

        public final Kind Type;
        // MissedTransfer: the lines of the two buses
        public final String FromLine;
        public final String ToLine;

        Notice(Kind Type, String FromLine, String ToLine) {
            this.Type = Type;
            this.FromLine = FromLine;
            this.ToLine = ToLine;
        }

        public static Notice NotRunning() {
            return new Notice(Kind.NotRunning, null, null);
        }
    }

    private JourneyRef() {
    }

    /** The rides of a reference (empty for walking all the way), null if it is broken */
    public static List<Ride> Parse(String Ref) {
        if (Ref == null) {
            return null;
        }
        List<Ride> Rides = new ArrayList<>();
        if (Ref.equals(WALK)) {
            return Rides;
        }
        String[] Parts = Ref.split(",", -1);
        if (Parts.length > MAX_RIDES) {
            return null;
        }
        for (int i = 0; i < Parts.length; i++) {
            String[] Fields = Parts[i].split(":", -1);
            boolean Continued = Fields.length == 5 && Fields[4].equals("c");
            if ((Fields.length != 4 && !Continued) || (Continued && i == 0) || !Fields[0].matches("\\d{8}")) {
                return null;
            }
            String[] Values = new String[3];
            for (int f = 0; f < 3; f++) {
                String Value = Decode(Fields[f + 1]);
                if (Value == null || Value.isEmpty() || Value.length() > 64) {
                    return null;
                }
                Values[f] = Value;
            }
            Rides.add(new Ride(Fields[0], Values[0], Values[1], Values[2], Continued));
        }
        return Rides;
    }

    // decodeURIComponent ('+' stays '+')
    private static String Decode(String Value) {
        try {
            return URLDecoder.decode(Value.replace("+", "%2B"), "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return null;
        }
    }

    public static String Format(List<Ride> Rides) {
        if (Rides.isEmpty()) {
            return WALK;
        }
        StringBuilder Sb = new StringBuilder();
        for (Ride R : Rides) {
            if (Sb.length() > 0) {
                Sb.append(',');
            }
            Sb.append(R.Date).append(':').append(Journey.EncodeComponent(R.TripId))
                    .append(':').append(Journey.EncodeComponent(R.BoardStop))
                    .append(':').append(Journey.EncodeComponent(R.AlightStop));
            if (R.Continued) {
                Sb.append(":c");
            }
        }
        return Sb.toString();
    }

    /**
     * Compares two references: the same journey when equal. On board (a start on a bus) the stop
     * of getting on moves with the bus, so it doesn't count there.
     */
    public static String MatchKey(String Ref, boolean OnBoard) {
        if (!OnBoard) {
            return Ref;
        }
        String[] Fields = Ref.split(":", 4);
        if (Fields.length < 4) {
            return Ref;
        }
        return Fields[0] + ":" + Fields[1] + "::" + Fields[3];
    }

    /**
     * Whether the journey can still be made (docs/links.md): null if it can. The times are the
     * live ones; a rebuilt journey's walks start when the bus before arrives, so a late bus shows
     * up as a walk ending after the next bus has left.
     */
    public static Notice NoticeOf(Journey J, int Now, int MinChangeTime) {
        Integer Ready = null;
        String PreviousLine = null;
        for (Journey.Leg L : J.DisplayLegs()) {
            if (L.Type == Journey.Leg.Kind.WALK) {
                if (Ready != null) {
                    // A walk replaces the change at the same stop
                    Ready = L.EndTime;
                }
                continue;
            }
            if (!L.Continued && Ready != null && !L.OnBoard && L.StartTime < Ready) {
                return new Notice(Notice.Kind.MissedTransfer, PreviousLine, L.Trip.LineName);
            }
            Ready = L.EndTime + MinChangeTime;
            PreviousLine = L.Trip.LineName;
        }
        if (J.ArrivalTime() < Now) {
            return new Notice(Notice.Kind.Ended, null, null);
        }
        return null;
    }
}
