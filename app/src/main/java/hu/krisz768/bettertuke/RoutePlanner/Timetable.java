package hu.krisz768.bettertuke.RoutePlanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

// The network the planner searches in, built by TimetableBuilder for one base day.
// Times are seconds from the midnight of BaseDate; trips of the previous / next service day are
// included with -24 h / +24 h, so journeys around midnight work.
// Immutable: WithRealtime returns a new instance with the live times, sharing the stop data.
public class Timetable {
    public static final int INF = Integer.MAX_VALUE / 2;

    public static final class Trip {
        public final String TripId;
        public final String RouteId;
        public final String LineName;
        public final String Headsign;
        // yyyyMMdd, the same trip id runs on several days
        public final String ServiceDate;
        public final int PatternIndex;
        public final int[] StopSequence;
        final int[] ScheduledArrival;
        final int[] ScheduledDeparture;
        // Times with the live delay applied (the scheduled arrays when there is no live data).
        // Departure is INF at the stops the bus has already passed.
        final int[] Arrival;
        final int[] Departure;
        // Live state of the trip, null when the feed knows nothing about it
        public final RealtimeData.TripState Realtime;
        // Seconds applied to the scheduled times of the stops ahead
        public final int Delay;
        // First position the bus hasn't passed yet (0 without a live position)
        public final int FirstOpenPosition;
        // A bus going on as another run (the same vehicle, the passenger stays on): this trip is
        // the two runs one after the other, see TimetableBuilder.AddContinuation. null for a
        // normal trip.
        public final Trip[] Parts;
        // Position of the first stop of the second run in this trip
        public final int JunctionPosition;
        // Position in the second run = position here - SecondOffset
        public final int SecondOffset;

        Trip(String TripId, String RouteId, String LineName, String Headsign, String ServiceDate, int PatternIndex, int[] StopSequence, int[] Arrival, int[] Departure) {
            this(TripId, RouteId, LineName, Headsign, ServiceDate, PatternIndex, StopSequence, Arrival, Departure, Arrival, Departure, null, 0, 0, null, 0, 0);
        }

        private Trip(String TripId, String RouteId, String LineName, String Headsign, String ServiceDate, int PatternIndex, int[] StopSequence, int[] ScheduledArrival, int[] ScheduledDeparture, int[] Arrival, int[] Departure, RealtimeData.TripState Realtime, int Delay, int FirstOpenPosition, Trip[] Parts, int JunctionPosition, int SecondOffset) {
            this.TripId = TripId;
            this.RouteId = RouteId;
            this.LineName = LineName;
            this.Headsign = Headsign;
            this.ServiceDate = ServiceDate;
            this.PatternIndex = PatternIndex;
            this.StopSequence = StopSequence;
            this.ScheduledArrival = ScheduledArrival;
            this.ScheduledDeparture = ScheduledDeparture;
            this.Arrival = Arrival;
            this.Departure = Departure;
            this.Realtime = Realtime;
            this.Delay = Delay;
            this.FirstOpenPosition = FirstOpenPosition;
            this.Parts = Parts;
            this.JunctionPosition = JunctionPosition;
            this.SecondOffset = SecondOffset;
        }

        public boolean IsContinuation() {
            return Parts != null;
        }

        /**
         * The two runs of one bus as one trip. When the first one ends at the stop the second one
         * starts at, that stop is one position (arrival of the first, departure of the second).
         * The trips must be of the same timetable instance (live times included).
         */
        static Trip Compose(Trip First, Trip Second, int PatternIndex, boolean Merged) {
            int N1 = First.StopCount();
            int Offset = Merged ? N1 - 1 : N1;
            int Count = Offset + Second.StopCount();

            // The second run can't leave before the bus has arrived: a late first run delays the
            // second one too, as long as the feed knows nothing about the second one yet
            int Shift = 0;
            if (Second.Realtime == null && First.Realtime != null) {
                Shift = Math.max(0, First.Arrival[N1 - 1] - Second.Departure[0]);
            }

            int[] Seq = new int[Count];
            int[] SArr = new int[Count];
            int[] SDep = new int[Count];
            int[] Arr = new int[Count];
            int[] Dep = new int[Count];
            for (int i = 0; i < Count; i++) {
                if (i < N1 && !(Merged && i == N1 - 1)) {
                    Seq[i] = First.StopSequence[i];
                    SArr[i] = First.ScheduledArrival[i];
                    SDep[i] = First.ScheduledDeparture[i];
                    Arr[i] = First.Arrival[i];
                    Dep[i] = First.Departure[i];
                } else {
                    int j = i - Offset;
                    Seq[i] = Second.StopSequence[j];
                    SArr[i] = Second.ScheduledArrival[j];
                    SDep[i] = Second.ScheduledDeparture[j];
                    Arr[i] = Second.Arrival[j] + (Second.Arrival[j] < INF ? Shift : 0);
                    Dep[i] = Second.Departure[j] < INF ? Second.Departure[j] + Shift : INF;
                    if (Merged && i == N1 - 1) {
                        // The junction: the bus arrives as the first run
                        SArr[i] = First.ScheduledArrival[i];
                        Arr[i] = First.Arrival[i];
                    }
                }
            }
            int FirstOpen = Count;
            for (int i = 0; i < Count; i++) {
                if (Dep[i] < INF) {
                    FirstOpen = i;
                    break;
                }
            }
            RealtimeData.TripState Rt = First.Realtime != null ? First.Realtime : Second.Realtime;
            int Delay = First.Realtime != null ? First.Delay : Second.Delay;
            return new Trip(First.TripId + "+" + Second.TripId, First.RouteId, First.LineName, Second.Headsign, First.ServiceDate, PatternIndex, Seq, SArr, SDep, Arr, Dep, Rt, Delay, FirstOpen, new Trip[]{First, Second}, Offset, Offset);
        }

        boolean IsMerged() {
            return Parts != null && SecondOffset == Parts[0].StopCount() - 1;
        }

        public int StopCount() {
            return StopSequence.length;
        }

        public int GetArrival(int Position) {
            return Arrival[Position];
        }

        // INF if the bus has already left this stop
        public int GetDeparture(int Position) {
            return Departure[Position];
        }

        public int GetScheduledArrival(int Position) {
            return ScheduledArrival[Position];
        }

        public int GetScheduledDeparture(int Position) {
            return ScheduledDeparture[Position];
        }

        private Trip Scheduled() {
            if (Realtime == null) {
                return this;
            }
            return new Trip(TripId, RouteId, LineName, Headsign, ServiceDate, PatternIndex, StopSequence, ScheduledArrival, ScheduledDeparture);
        }

        // Whether the live position says the bus is at the stop (false: it has left it)
        public boolean IsStoppedAt() {
            return Realtime != null && Realtime.StoppedAt;
        }

        // Position of a GTFS stop_sequence (the sequences have gaps), -1 if past the end
        public int PositionOfSequence(int Sequence) {
            for (int i = 0; i < StopSequence.length; i++) {
                if (StopSequence[i] >= Sequence) {
                    return i;
                }
            }
            return -1;
        }

        // Now: seconds from the base midnight
        private Trip WithRealtime(RealtimeData.TripState State, int Now) {
            int Count = StopSequence.length;
            int Delay = State.Delay != null ? State.Delay : 0;
            int First = 0;

            // Tüke sends the stop the bus is at (STOPPED_AT) or the one it has just left (any other
            // status, unlike the GTFS-RT spec says: checked against the timetable, the departure
            // predicted from that stop is always in the past then; the incoming bus list of the
            // app reads it the same way)
            int Position = State.CurrentStopSequence >= 0 ? PositionOfSequence(State.CurrentStopSequence) : -1;
            if (Position >= 0) {
                if (State.StoppedAt) {
                    First = Position;
                    if (Position == 0) {
                        // Waiting at the first stop: it won't leave before the scheduled time
                        Delay = Math.max(Delay, 0);
                    }
                } else {
                    First = Position + 1;
                }
                // The bus can't be at the stop it is at / heading to earlier than now. Tüke sends
                // a trip level delay only, this keeps a stale or too small value from predicting
                // the next stop in the past.
                if (First < Count) {
                    int Reference = State.StoppedAt ? ScheduledDeparture[First] : ScheduledArrival[First];
                    if (Reference + Delay < Now) {
                        Delay = Now - Reference;
                    }
                }
            }

            int[] Arr = new int[Count];
            int[] Dep = new int[Count];
            for (int i = 0; i < Count; i++) {
                Arr[i] = ScheduledArrival[i] + Delay;
                Dep[i] = i < First ? INF : ScheduledDeparture[i] + Delay;
            }

            return new Trip(TripId, RouteId, LineName, Headsign, ServiceDate, PatternIndex, StopSequence, ScheduledArrival, ScheduledDeparture, Arr, Dep, State, Delay, First, null, 0, 0);
        }
    }

    public static final class Pattern {
        // Stop indices in order. A stop can occur twice (loop lines).
        public final int[] Stops;
        // Sorted by the scheduled departure from the first stop
        final Trip[] Trips;

        Pattern(int[] Stops, Trip[] Trips) {
            this.Stops = Stops;
            this.Trips = Trips;
        }

        public int TripCount() {
            return Trips.length;
        }
    }

    public final String BaseDate;
    public final long BaseMidnightEpoch;

    final String[] StopIds;
    final String[] StopCodes;
    final String[] StopNames;
    final String[] StopDescs;
    final double[] StopLats;
    final double[] StopLons;
    private final HashMap<String, Integer> StopIndexById;

    final Pattern[] Patterns;
    // Stop -> {pattern, position, pattern, position, ...}
    final int[][] StopPatterns;
    // Walking between stops (symmetric)
    final int[][] FootpathTargets;
    final int[][] FootpathSeconds;
    final int[][] FootpathMeters;

    private final HashMap<String, List<Trip>> TripsById;
    // First run -> the trip of it going on as its continuation
    private final IdentityHashMap<Trip, Trip> ContinuationByFirst;
    // The live data applied, null for the plain timetable
    public final RealtimeData Realtime;

    Timetable(String BaseDate, String[] StopIds, String[] StopCodes, String[] StopNames, String[] StopDescs, double[] StopLats, double[] StopLons, HashMap<String, Integer> StopIndexById, Pattern[] Patterns, int[][] StopPatterns, int[][] FootpathTargets, int[][] FootpathSeconds, int[][] FootpathMeters, RealtimeData Realtime) {
        this.BaseDate = BaseDate;
        this.BaseMidnightEpoch = ServiceDate.MidnightEpoch(BaseDate);
        this.StopIds = StopIds;
        this.StopCodes = StopCodes;
        this.StopNames = StopNames;
        this.StopDescs = StopDescs;
        this.StopLats = StopLats;
        this.StopLons = StopLons;
        this.StopIndexById = StopIndexById;
        this.Patterns = Patterns;
        this.StopPatterns = StopPatterns;
        this.FootpathTargets = FootpathTargets;
        this.FootpathSeconds = FootpathSeconds;
        this.FootpathMeters = FootpathMeters;
        this.Realtime = Realtime;

        TripsById = new HashMap<>();
        ContinuationByFirst = new IdentityHashMap<>();
        for (Pattern P : Patterns) {
            for (Trip T : P.Trips) {
                if (T.Parts != null) {
                    ContinuationByFirst.put(T.Parts[0], T);
                }
                List<Trip> Instances = TripsById.get(T.TripId);
                if (Instances == null) {
                    Instances = new ArrayList<>(1);
                    TripsById.put(T.TripId, Instances);
                }
                Instances.add(T);
            }
        }
    }

    // A copy with the live delays and positions applied. Trips are matched by trip id and the
    // service day of the feed. Data == null gives the plain timetable back.
    public Timetable WithRealtime(RealtimeData Data) {
        int Now = Data == null ? 0 : SecondsFromEpoch(Data.FeedTime);
        Pattern[] NewPatterns = new Pattern[Patterns.length];
        // Old trip -> new one, the continuations are composed of the new runs afterwards
        IdentityHashMap<Trip, Trip> NewOf = new IdentityHashMap<>();
        for (int p = 0; p < Patterns.length; p++) {
            Trip[] Trips = Patterns[p].Trips;
            if (Trips.length > 0 && Trips[0].Parts != null) {
                continue;
            }
            Trip[] NewTrips = new Trip[Trips.length];
            for (int t = 0; t < Trips.length; t++) {
                Trip Base = Trips[t].Scheduled();
                RealtimeData.TripState State = Data == null ? null : Data.Get(Base.TripId);
                if (State != null && (State.StartDate == null || State.StartDate.equals(Base.ServiceDate))) {
                    NewTrips[t] = Base.WithRealtime(State, Now);
                } else {
                    NewTrips[t] = Base;
                }
                NewOf.put(Trips[t], NewTrips[t]);
            }
            NewPatterns[p] = new Pattern(Patterns[p].Stops, NewTrips);
        }
        for (int p = 0; p < Patterns.length; p++) {
            Trip[] Trips = Patterns[p].Trips;
            if (Trips.length == 0 || Trips[0].Parts == null) {
                continue;
            }
            Trip[] NewTrips = new Trip[Trips.length];
            for (int t = 0; t < Trips.length; t++) {
                Trip Old = Trips[t];
                NewTrips[t] = Trip.Compose(NewOf.get(Old.Parts[0]), NewOf.get(Old.Parts[1]), p, Old.IsMerged());
            }
            NewPatterns[p] = new Pattern(Patterns[p].Stops, NewTrips);
        }
        return new Timetable(BaseDate, StopIds, StopCodes, StopNames, StopDescs, StopLats, StopLons, StopIndexById, NewPatterns, StopPatterns, FootpathTargets, FootpathSeconds, FootpathMeters, Data);
    }

    public int SecondsFromEpoch(long EpochSeconds) {
        return (int) (EpochSeconds - BaseMidnightEpoch);
    }

    public long ToEpoch(int Seconds) {
        return BaseMidnightEpoch + Seconds;
    }

    public int StopCount() {
        return StopIds.length;
    }

    public int StopIndex(String StopId) {
        Integer Index = StopIndexById.get(StopId);
        return Index == null ? -1 : Index;
    }

    public String StopId(int Stop) {
        return StopIds[Stop];
    }

    public String StopCode(int Stop) {
        return StopCodes[Stop];
    }

    public String StopName(int Stop) {
        return StopNames[Stop];
    }

    // e.g. "Uránváros felé", may be empty
    public String StopDesc(int Stop) {
        return StopDescs[Stop];
    }

    public double StopLat(int Stop) {
        return StopLats[Stop];
    }

    public double StopLon(int Stop) {
        return StopLons[Stop];
    }

    public int PatternCount() {
        return Patterns.length;
    }

    public Pattern GetPattern(int Index) {
        return Patterns[Index];
    }

    public int StopOf(Trip T, int Position) {
        return Patterns[T.PatternIndex].Stops[Position];
    }

    // All stops of a place (the platforms sharing the stop_code)
    public int[] StopsOfCode(String Code) {
        List<Integer> Found = new ArrayList<>();
        for (int i = 0; i < StopCodes.length; i++) {
            if (StopCodes[i].equals(Code)) {
                Found.add(i);
            }
        }
        int[] Ret = new int[Found.size()];
        for (int i = 0; i < Ret.length; i++) {
            Ret[i] = Found.get(i);
        }
        return Ret;
    }

    // The trip of a run going on as its continuation (the same bus), null if it doesn't
    public Trip ContinuationOf(Trip FirstRun) {
        return ContinuationByFirst.get(FirstRun);
    }

    // Instances of a trip id on the included service days
    public List<Trip> FindTrips(String TripId) {
        List<Trip> Instances = TripsById.get(TripId);
        return Instances == null ? Collections.<Trip>emptyList() : Instances;
    }

    // Index of the footpath From -> To in the arrays of From, -1 if there is none
    public int FootpathIndex(int From, int To) {
        int[] Targets = FootpathTargets[From];
        for (int i = 0; i < Targets.length; i++) {
            if (Targets[i] == To) {
                return i;
            }
        }
        return -1;
    }

    public int FootpathMeters(int From, int To) {
        int Index = FootpathIndex(From, To);
        return Index < 0 ? -1 : FootpathMeters[From][Index];
    }

    public int TripCount() {
        int Count = 0;
        for (Pattern P : Patterns) {
            Count += P.Trips.length;
        }
        return Count;
    }

    public int FootpathCount() {
        int Count = 0;
        for (int[] Targets : FootpathTargets) {
            Count += Targets.length;
        }
        return Count;
    }
}
