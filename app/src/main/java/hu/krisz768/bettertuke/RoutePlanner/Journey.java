package hu.krisz768.bettertuke.RoutePlanner;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

// One option found by the planner: walking and bus legs in order. Waiting is not a leg, it is the
// gap between two legs. Times are seconds from the Timetable's base midnight.
public final class Journey {
    public static final class Leg {
        public enum Kind { WALK, RIDE }

        public final Kind Type;
        public final int StartTime;
        public final int EndTime;

        // WALK: stop indices, -1 = the start / destination point of the journey
        public final int FromStop;
        public final int ToStop;
        public final int Meters;

        // RIDE
        public final Timetable.Trip Trip;
        public final int BoardPosition;
        public final int AlightPosition;
        // The passenger is already on this bus at the start of the journey
        public final boolean OnBoard;
        // The bus of the previous leg goes on as this run, the passenger stays on (DisplayLegs)
        public final boolean Continued;

        private Leg(Kind Type, int StartTime, int EndTime, int FromStop, int ToStop, int Meters, Timetable.Trip Trip, int BoardPosition, int AlightPosition, boolean OnBoard, boolean Continued) {
            this.Type = Type;
            this.StartTime = StartTime;
            this.EndTime = EndTime;
            this.FromStop = FromStop;
            this.ToStop = ToStop;
            this.Meters = Meters;
            this.Trip = Trip;
            this.BoardPosition = BoardPosition;
            this.AlightPosition = AlightPosition;
            this.OnBoard = OnBoard;
            this.Continued = Continued;
        }

        static Leg Walk(int FromStop, int ToStop, int StartTime, int EndTime, int Meters) {
            return new Leg(Kind.WALK, StartTime, EndTime, FromStop, ToStop, Meters, null, -1, -1, false, false);
        }

        static Leg Ride(Timetable.Trip Trip, int BoardPosition, int AlightPosition, int StartTime, int EndTime, boolean OnBoard) {
            return new Leg(Kind.RIDE, StartTime, EndTime, -1, -1, 0, Trip, BoardPosition, AlightPosition, OnBoard, false);
        }

        // Number of stops ridden
        public int StopCount() {
            return AlightPosition - BoardPosition;
        }
    }

    public final Place From;
    public final Place To;
    public final List<Leg> Legs;

    Journey(Place From, Place To, List<Leg> Legs) {
        this.From = From;
        this.To = To;
        this.Legs = Collections.unmodifiableList(Legs);
    }

    /**
     * The legs to show: a ride on a continuation (one bus running two trips one after the other)
     * becomes the rides of its runs, the second one Continued. Rides(), Transfers() count the
     * continuation as one ride, as the passenger doesn't change.
     */
    public List<Leg> DisplayLegs() {
        List<Leg> Ret = new ArrayList<>();
        for (Leg L : Legs) {
            if (L.Type != Leg.Kind.RIDE || L.Trip.Parts == null) {
                Ret.add(L);
                continue;
            }
            Timetable.Trip Through = L.Trip;
            Timetable.Trip First = Through.Parts[0];
            Timetable.Trip Second = Through.Parts[1];
            int LastOfFirst = First.StopCount() - 1;
            int Junction = Through.JunctionPosition;
            int Offset = Through.SecondOffset;
            if (L.AlightPosition <= LastOfFirst) {
                // Off before the second run
                Ret.add(new Leg(Leg.Kind.RIDE, L.StartTime, L.EndTime, -1, -1, 0, First, L.BoardPosition, L.AlightPosition, L.OnBoard, false));
            } else if (L.BoardPosition >= Junction) {
                // On the second run only
                Ret.add(new Leg(Leg.Kind.RIDE, L.StartTime, L.EndTime, -1, -1, 0, Second, L.BoardPosition - Offset, L.AlightPosition - Offset, L.OnBoard, false));
            } else {
                Ret.add(new Leg(Leg.Kind.RIDE, L.StartTime, Through.Arrival[LastOfFirst], -1, -1, 0, First, L.BoardPosition, LastOfFirst, L.OnBoard, false));
                Ret.add(new Leg(Leg.Kind.RIDE, Through.Departure[Junction], L.EndTime, -1, -1, 0, Second, Junction - Offset, L.AlightPosition - Offset, false, true));
            }
        }
        return Ret;
    }

    public int DepartureTime() {
        return Legs.get(0).StartTime;
    }

    public int ArrivalTime() {
        return Legs.get(Legs.size() - 1).EndTime;
    }

    public int Duration() {
        return ArrivalTime() - DepartureTime();
    }

    public int Rides() {
        int Count = 0;
        for (Leg L : Legs) {
            if (L.Type == Leg.Kind.RIDE) {
                Count++;
            }
        }
        return Count;
    }

    public int Transfers() {
        return Math.max(0, Rides() - 1);
    }

    public int WalkMeters() {
        int Sum = 0;
        for (Leg L : Legs) {
            Sum += L.Meters;
        }
        return Sum;
    }

    /**
     * Reference of the journey in the links (r of the web's docs/links.md): the displayed rides as
     * date:trip:board stop:alight stop, ":c" when the bus of the previous ride goes on as this run,
     * joined by ",". "walk" without a ride. Two journeys are the same if their refs are equal.
     */
    public String Ref(Timetable Tt) {
        StringBuilder Sb = new StringBuilder();
        for (Leg L : DisplayLegs()) {
            if (L.Type != Leg.Kind.RIDE) {
                continue;
            }
            if (Sb.length() > 0) {
                Sb.append(',');
            }
            Sb.append(L.Trip.ServiceDate)
                    .append(':').append(EncodeComponent(L.Trip.TripId))
                    .append(':').append(EncodeComponent(Tt.StopId(Tt.StopOf(L.Trip, L.BoardPosition))))
                    .append(':').append(EncodeComponent(Tt.StopId(Tt.StopOf(L.Trip, L.AlightPosition))));
            if (L.Continued) {
                Sb.append(":c");
            }
        }
        return Sb.length() == 0 ? "walk" : Sb.toString();
    }

    // encodeURIComponent of JavaScript (UTF-8), so ':' and ',' can't occur in the fields of Ref.
    // Here and not in ShareLinks: this package is also built without the app (route-planner.sh).
    public static String EncodeComponent(String Value) {
        StringBuilder Sb = new StringBuilder();
        for (byte B : Value.getBytes(StandardCharsets.UTF_8)) {
            char C = (char) (B & 0xFF);
            if ((C >= 'A' && C <= 'Z') || (C >= 'a' && C <= 'z') || (C >= '0' && C <= '9') || "-_.!~*'()".indexOf(C) >= 0) {
                Sb.append(C);
            } else {
                Sb.append('%').append(String.format(Locale.US, "%02X", B & 0xFF));
            }
        }
        return Sb.toString();
    }

    // Identifies the same journey found by two searches
    String Key() {
        StringBuilder Sb = new StringBuilder();
        for (Leg L : Legs) {
            if (L.Type == Leg.Kind.RIDE) {
                Sb.append('R').append(L.Trip.TripId).append('@').append(L.Trip.ServiceDate).append(':').append(L.BoardPosition).append('-').append(L.AlightPosition);
            } else {
                Sb.append('W').append(L.FromStop).append('-').append(L.ToStop);
            }
            Sb.append('|');
        }
        return Sb.toString();
    }
}
