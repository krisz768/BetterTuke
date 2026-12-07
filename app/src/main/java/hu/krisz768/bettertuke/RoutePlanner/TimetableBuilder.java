package hu.krisz768.bettertuke.RoutePlanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;

// Collects the stops and the trips of the service days around a base day (from GTFS files in the
// CLI, from the app's database later) and builds the Timetable: groups the trips into patterns
// (same stop sequence) and computes the footpaths between nearby stops.
public class TimetableBuilder {
    private final String BaseDate;

    private final List<String> StopIds = new ArrayList<>();
    private final List<String> StopCodes = new ArrayList<>();
    private final List<String> StopNames = new ArrayList<>();
    private final List<String> StopDescs = new ArrayList<>();
    private final List<double[]> StopCoords = new ArrayList<>();
    private final HashMap<String, Integer> StopIndexById = new HashMap<>();

    private static final class TripData {
        String TripId, RouteId, LineName, Headsign, ServiceDate;
        int[] Stops, Arrival, Departure, Sequence;
    }

    private final List<TripData> Trips = new ArrayList<>();
    // Run date | line | first stop id | first departure (GTFS seconds) -> the run
    private final HashMap<String, TripData> TripByStart = new HashMap<>();
    // Runs of the same bus one after the other, see AddContinuation
    private final List<TripData[]> Continuations = new ArrayList<>();
    // The second run has to start within this time after the first one ends
    private static final int MAX_CONTINUATION_WAIT = 15 * 60;

    private static String StartKey(String RunDate, String LineName, String FirstStopId, int FirstDeparture) {
        return RunDate + "|" + LineName + "|" + FirstStopId + "|" + FirstDeparture;
    }

    // BaseDate: yyyyMMdd, times of the timetable are counted from its midnight
    public TimetableBuilder(String BaseDate) {
        this.BaseDate = BaseDate;
    }

    public String GetBaseDate() {
        return BaseDate;
    }

    // Returns the index of the stop, adding a stop id twice keeps the first one
    public int AddStop(String StopId, String StopCode, String Name, String Desc, double Lat, double Lon) {
        Integer Existing = StopIndexById.get(StopId);
        if (Existing != null) {
            return Existing;
        }
        int Index = StopIds.size();
        StopIds.add(StopId);
        StopCodes.add(StopCode == null ? "" : StopCode);
        StopNames.add(Name == null ? "" : Name.trim());
        StopDescs.add(Desc == null ? "" : Desc.trim());
        StopCoords.add(new double[]{Lat, Lon});
        StopIndexById.put(StopId, Index);
        return Index;
    }

    /**
     * Adds one run of a trip.
     * @param RunDate   yyyyMMdd service day of this run, the times are relative to its midnight
     *                  (GTFS times, may be over 24:00)
     * @param Arrival     seconds, in stop sequence order
     * @return false if the trip was left out (fewer than two known stops)
     */
    public boolean AddTrip(String TripId, String RouteId, String LineName, String Headsign, String RunDate, String[] TripStopIds, int[] Arrival, int[] Departure, int[] StopSequence) {
        int Offset = ServiceDate.DaysBetween(BaseDate, RunDate) * 86400;

        int Count = 0;
        int[] Stops = new int[TripStopIds.length];
        int[] Arr = new int[TripStopIds.length];
        int[] Dep = new int[TripStopIds.length];
        int[] Seq = new int[TripStopIds.length];
        for (int i = 0; i < TripStopIds.length; i++) {
            Integer Stop = StopIndexById.get(TripStopIds[i]);
            if (Stop == null) {
                continue;
            }
            Stops[Count] = Stop;
            Arr[Count] = Arrival[i] + Offset;
            // Departure before arrival would break the scan, never trust the data on that
            Dep[Count] = Math.max(Departure[i], Arrival[i]) + Offset;
            Seq[Count] = StopSequence[i];
            Count++;
        }
        if (Count < 2) {
            return false;
        }

        TripData Data = new TripData();
        Data.TripId = TripId;
        Data.RouteId = RouteId;
        Data.LineName = LineName;
        Data.Headsign = Headsign;
        Data.ServiceDate = RunDate;
        Data.Stops = Arrays.copyOf(Stops, Count);
        Data.Arrival = Arrays.copyOf(Arr, Count);
        Data.Departure = Arrays.copyOf(Dep, Count);
        Data.Sequence = Arrays.copyOf(Seq, Count);
        Trips.add(Data);
        TripByStart.put(StartKey(RunDate, LineName, TripStopIds[0], Departure[0]), Data);
        return true;
    }

    /**
     * The bus of the first run goes on as the second one (block of the GTFS feed): passengers can
     * stay on, the planner gives it as one ride. The runs are given by their line, first stop and
     * first departure (GTFS seconds of RunDate), as the continuation data comes from another feed.
     * @return false if a run isn't found or they don't follow each other at the same place
     */
    public boolean AddContinuation(String RunDate, String FirstLine, String FirstStopId, int FirstDeparture, String SecondLine, String SecondStopId, int SecondDeparture) {
        TripData A = TripByStart.get(StartKey(RunDate, FirstLine, FirstStopId, FirstDeparture));
        TripData B = TripByStart.get(StartKey(RunDate, SecondLine, SecondStopId, SecondDeparture));
        if (A == null || B == null || A == B) {
            return false;
        }
        int End = A.Stops[A.Stops.length - 1];
        int Start = B.Stops[0];
        boolean SamePlace = End == Start || (!StopCodes.get(End).isEmpty() && StopCodes.get(End).equals(StopCodes.get(Start)));
        int Wait = B.Departure[0] - A.Arrival[A.Arrival.length - 1];
        if (!SamePlace || Wait < 0 || Wait > MAX_CONTINUATION_WAIT) {
            return false;
        }
        Continuations.add(new TripData[]{A, B});
        return true;
    }

    public Timetable Build(PlannerSettings Settings) {
        int StopCount = StopIds.size();
        double[] Lats = new double[StopCount];
        double[] Lons = new double[StopCount];
        for (int i = 0; i < StopCount; i++) {
            Lats[i] = StopCoords.get(i)[0];
            Lons[i] = StopCoords.get(i)[1];
        }

        // Patterns
        LinkedHashMap<String, List<TripData>> ByStops = new LinkedHashMap<>();
        for (TripData T : Trips) {
            String Key = Arrays.toString(T.Stops);
            List<TripData> Group = ByStops.get(Key);
            if (Group == null) {
                Group = new ArrayList<>();
                ByStops.put(Key, Group);
            }
            Group.add(T);
        }

        List<Timetable.Pattern> Patterns = new ArrayList<>();
        IdentityHashMap<TripData, Timetable.Trip> TripOf = new IdentityHashMap<>();
        List<List<int[]>> PatternsOfStop = new ArrayList<>(StopCount);
        for (int i = 0; i < StopCount; i++) {
            PatternsOfStop.add(new ArrayList<>());
        }

        int PatternIndex = 0;
        for (List<TripData> Group : ByStops.values()) {
            Group.sort((a, b) -> Integer.compare(a.Departure[0], b.Departure[0]));
            int[] Stops = Group.get(0).Stops;
            Timetable.Trip[] PatternTrips = new Timetable.Trip[Group.size()];
            for (int t = 0; t < Group.size(); t++) {
                TripData D = Group.get(t);
                PatternTrips[t] = new Timetable.Trip(D.TripId, D.RouteId, D.LineName, D.Headsign, D.ServiceDate, PatternIndex, D.Sequence, D.Arrival, D.Departure);
                TripOf.put(D, PatternTrips[t]);
            }
            Patterns.add(new Timetable.Pattern(Stops, PatternTrips));
            for (int Pos = 0; Pos < Stops.length; Pos++) {
                PatternsOfStop.get(Stops[Pos]).add(new int[]{PatternIndex, Pos});
            }
            PatternIndex++;
        }

        // Continuations: the two runs as one trip, in patterns of their own (the runs stay too,
        // for the passengers getting on / off before the junction)
        LinkedHashMap<String, List<TripData[]>> ContinuationsByStops = new LinkedHashMap<>();
        HashMap<String, int[]> ContinuationStops = new HashMap<>();
        java.util.Set<String> Added = new java.util.HashSet<>();
        for (TripData[] Pair : Continuations) {
            if (!Added.add(Pair[0].TripId + "@" + Pair[0].ServiceDate + "+" + Pair[1].TripId + "@" + Pair[1].ServiceDate)) {
                continue;
            }
            boolean Merged = Pair[0].Stops[Pair[0].Stops.length - 1] == Pair[1].Stops[0];
            int N1 = Pair[0].Stops.length;
            int Offset = Merged ? N1 - 1 : N1;
            int[] Stops = new int[Offset + Pair[1].Stops.length];
            System.arraycopy(Pair[0].Stops, 0, Stops, 0, N1);
            System.arraycopy(Pair[1].Stops, 0, Stops, Offset, Pair[1].Stops.length);
            String Key = Arrays.toString(Stops) + (Merged ? "M" : "");
            List<TripData[]> Group = ContinuationsByStops.get(Key);
            if (Group == null) {
                Group = new ArrayList<>();
                ContinuationsByStops.put(Key, Group);
                ContinuationStops.put(Key, Stops);
            }
            Group.add(Pair);
        }
        for (java.util.Map.Entry<String, List<TripData[]>> Entry : ContinuationsByStops.entrySet()) {
            List<TripData[]> Group = Entry.getValue();
            Group.sort((a, b) -> Integer.compare(a[0].Departure[0], b[0].Departure[0]));
            int[] Stops = ContinuationStops.get(Entry.getKey());
            boolean Merged = Entry.getKey().endsWith("M");
            Timetable.Trip[] PatternTrips = new Timetable.Trip[Group.size()];
            for (int t = 0; t < Group.size(); t++) {
                PatternTrips[t] = Timetable.Trip.Compose(TripOf.get(Group.get(t)[0]), TripOf.get(Group.get(t)[1]), PatternIndex, Merged);
            }
            Patterns.add(new Timetable.Pattern(Stops, PatternTrips));
            for (int Pos = 0; Pos < Stops.length; Pos++) {
                PatternsOfStop.get(Stops[Pos]).add(new int[]{PatternIndex, Pos});
            }
            PatternIndex++;
        }

        int[][] StopPatterns = new int[StopCount][];
        for (int s = 0; s < StopCount; s++) {
            List<int[]> Entries = PatternsOfStop.get(s);
            StopPatterns[s] = new int[Entries.size() * 2];
            for (int i = 0; i < Entries.size(); i++) {
                StopPatterns[s][i * 2] = Entries.get(i)[0];
                StopPatterns[s][i * 2 + 1] = Entries.get(i)[1];
            }
        }

        // Footpaths: every pair within walking distance, and the platforms of the same place
        List<List<int[]>> Paths = new ArrayList<>(StopCount);
        for (int i = 0; i < StopCount; i++) {
            Paths.add(new ArrayList<>());
        }
        for (int a = 0; a < StopCount; a++) {
            for (int b = a + 1; b < StopCount; b++) {
                double Meters = Settings.WalkMeters(PlannerSettings.DistanceMeters(Lats[a], Lons[a], Lats[b], Lons[b]));
                boolean SamePlace = !StopCodes.get(a).isEmpty() && StopCodes.get(a).equals(StopCodes.get(b));
                if (Meters <= Settings.MaxTransferWalk || (SamePlace && Meters <= Settings.MaxAccessWalk)) {
                    int Seconds = Math.max(Settings.MinWalkTime, Settings.WalkSeconds(Meters));
                    int M = (int) Math.round(Meters);
                    Paths.get(a).add(new int[]{b, Seconds, M});
                    Paths.get(b).add(new int[]{a, Seconds, M});
                }
            }
        }
        int[][] Targets = new int[StopCount][];
        int[][] Seconds = new int[StopCount][];
        int[][] Meters = new int[StopCount][];
        for (int s = 0; s < StopCount; s++) {
            List<int[]> Entries = Paths.get(s);
            Targets[s] = new int[Entries.size()];
            Seconds[s] = new int[Entries.size()];
            Meters[s] = new int[Entries.size()];
            for (int i = 0; i < Entries.size(); i++) {
                Targets[s][i] = Entries.get(i)[0];
                Seconds[s][i] = Entries.get(i)[1];
                Meters[s][i] = Entries.get(i)[2];
            }
        }

        return new Timetable(BaseDate, StopIds.toArray(new String[0]), StopCodes.toArray(new String[0]), StopNames.toArray(new String[0]), StopDescs.toArray(new String[0]), Lats, Lons, new HashMap<>(StopIndexById), Patterns.toArray(new Timetable.Pattern[0]), StopPatterns, Targets, Seconds, Meters, null);
    }
}
