package hu.krisz768.bettertuke.RoutePlannerFragment;

import android.content.Context;

import com.google.android.gms.maps.model.LatLng;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import hu.krisz768.bettertuke.Gtfs.GTFSDatabase;
import hu.krisz768.bettertuke.NewApiInterface.GTFSRProvider;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabase;
import hu.krisz768.bettertuke.RoutePlanner.Journey;
import hu.krisz768.bettertuke.RoutePlanner.JourneyPlanner;
import hu.krisz768.bettertuke.RoutePlanner.JourneyRef;
import hu.krisz768.bettertuke.RoutePlanner.Place;
import hu.krisz768.bettertuke.RoutePlanner.PlannerSettings;
import hu.krisz768.bettertuke.RoutePlanner.RealtimeData;
import hu.krisz768.bettertuke.RoutePlanner.ServiceDate;
import hu.krisz768.bettertuke.RoutePlanner.ShapeMatcher;
import hu.krisz768.bettertuke.RoutePlanner.Timetable;
import hu.krisz768.bettertuke.RoutePlanner.TimetableBuilder;

// Runs the journey planner for the app. The network of a day is built from the database once
// (it reads every stop time, a few hundred ms) and kept in memory, every search after that only
// adds the live data and runs RAPTOR (milliseconds). The methods block: background thread only.
public final class PlannerData {
    public static final PlannerSettings Settings = new PlannerSettings();

    private static Timetable CachedTimetable;
    private static String CachedDate;
    private static String CachedVersion;

    // The live data is reused for a while: changing the time or a place shouldn't download it again
    private static final long REALTIME_REUSE_MS = 20 * 1000;
    // Older live data is still better than none when the download fails
    private static final long REALTIME_FALLBACK_MS = 2 * 60 * 1000;
    // The download has no timeout of its own (GTFSRProvider), the search doesn't wait longer
    private static final long REALTIME_WAIT_MS = 6 * 1000;
    private static final ExecutorService RealtimeLoader = Executors.newSingleThreadExecutor();
    private static RealtimeData CachedRealtime;
    private static long CachedRealtimeAt;

    private PlannerData() {
    }

    public static final class Outcome {
        public enum Status { Ok, NoTimetable, NoLocation, InvalidPlace, Problem }

        public final Status Result;
        public final JourneyPlanner.Problem Problem;
        public final Timetable Tt;
        public final List<Journey> Journeys;
        // Live data was used (today, online)
        public final boolean Live;
        public final boolean Today;
        // Seconds from the base midnight of Tt
        public final int Now;
        public final LatLng MyLocation;
        // The chosen journey of the state (SelectedRef): its index in Journeys, -1 when there is
        // none or it can't be rebuilt (then Notice is NotRunning)
        public final int Pinned;
        // Why the chosen journey can't be made any more, null if it can
        public final JourneyRef.Notice Notice;

        private Outcome(Status Result, JourneyPlanner.Problem Problem, Timetable Tt, List<Journey> Journeys, boolean Live, boolean Today, int Now, LatLng MyLocation, int Pinned, JourneyRef.Notice Notice) {
            this.Result = Result;
            this.Problem = Problem;
            this.Tt = Tt;
            this.Journeys = Journeys;
            this.Live = Live;
            this.Today = Today;
            this.Now = Now;
            this.MyLocation = MyLocation;
            this.Pinned = Pinned;
            this.Notice = Notice;
        }

        private static Outcome Failed(Status Result) {
            return new Outcome(Result, JourneyPlanner.Problem.None, null, Collections.<Journey>emptyList(), false, false, 0, null, -1, null);
        }
    }

    public static String Today() {
        return ServiceDate.FromEpoch(System.currentTimeMillis() / 1000L);
    }

    private static synchronized Timetable GetTimetable(Context Ctx, String BaseDate) {
        NewGTFSDatabase Db = new NewGTFSDatabase(Ctx);
        String Version = Db.GetFeedVersion();
        if (CachedTimetable != null && BaseDate.equals(CachedDate) && Version.equals(CachedVersion)) {
            return CachedTimetable;
        }

        TimetableBuilder Builder = new TimetableBuilder(BaseDate);
        if (!Db.FillPlannerTimetable(Builder)) {
            return null;
        }
        AddContinuations(Ctx, Builder, BaseDate);
        Timetable Tt = Builder.Build(Settings);
        if (Tt.TripCount() == 0) {
            return null;
        }

        // Only one day is kept, it is a few MB
        CachedTimetable = Tt;
        CachedDate = BaseDate;
        CachedVersion = Version;
        return Tt;
    }

    // "13:05:00" -> seconds, -1 if broken
    private static int GtfsSeconds(String Time) {
        try {
            String[] Parts = Time.trim().split(":");
            return Integer.parseInt(Parts[0]) * 3600 + Integer.parseInt(Parts[1]) * 60 + (Parts.length > 2 ? Integer.parseInt(Parts[2]) : 0);
        } catch (Exception e) {
            return -1;
        }
    }

    private static String GtfsTime(int Seconds) {
        return String.format(Locale.US, "%02d:%02d:%02d", Seconds / 3600, (Seconds % 3600) / 60, Seconds % 60);
    }

    // Runs one bus makes one after the other: only the other (biokom) feed has them, matched by
    // line, first stop and departure. The passenger can stay on, like the bus tracking shows.
    private static void AddContinuations(Context Ctx, TimetableBuilder Builder, String BaseDate) {
        try {
            GTFSDatabase Other = new GTFSDatabase(Ctx);
            for (int Day = -1; Day <= 1; Day++) {
                String Date = ServiceDate.AddDays(BaseDate, Day);
                for (String[] Pair : Other.GetContinuations(Date)) {
                    int First = GtfsSeconds(Pair[2]);
                    int Second = GtfsSeconds(Pair[5]);
                    if (First >= 0 && Second >= 0) {
                        Builder.AddContinuation(Date, Pair[0], Pair[1], First, Pair[3], Pair[4], Second);
                    }
                }
            }
        } catch (Exception ignored) {
            // Without the other feed: no continuations
        }
    }

    private static RealtimeData GetRealtime(Context Ctx) {
        long Now = System.currentTimeMillis();
        synchronized (PlannerData.class) {
            if (CachedRealtime != null && Now - CachedRealtimeAt < REALTIME_REUSE_MS) {
                return CachedRealtime;
            }
        }
        try {
            Future<RealtimeData> Download = RealtimeLoader.submit(() -> new GTFSRProvider(Ctx).GetRealtimeData());
            RealtimeData Rt = Download.get(REALTIME_WAIT_MS, TimeUnit.MILLISECONDS);
            if (Rt != null) {
                synchronized (PlannerData.class) {
                    CachedRealtime = Rt;
                    CachedRealtimeAt = System.currentTimeMillis();
                }
                return Rt;
            }
        } catch (Exception ignored) {
            // Offline or too slow: the last live data if it is recent enough
        }
        synchronized (PlannerData.class) {
            return CachedRealtime != null && Now - CachedRealtimeAt < REALTIME_FALLBACK_MS ? CachedRealtime : null;
        }
    }

    // "07:45" -> seconds
    private static int ParseTime(String Time) {
        String[] Parts = Time.split(":");
        return Integer.parseInt(Parts[0]) * 3600 + Integer.parseInt(Parts[1]) * 60;
    }

    /**
     * @param MyLocation the GPS position for a MyLocation place, null if it isn't known
     */
    public static Outcome Search(Context Ctx, RoutePlannerState State, LatLng MyLocation) {
        String Today = Today();
        String BaseDate = State.getDate() != null ? State.getDate() : Today;
        boolean IsToday = BaseDate.equals(Today);

        Timetable Plain = GetTimetable(Ctx, BaseDate);
        if (Plain == null) {
            return Outcome.Failed(Outcome.Status.NoTimetable);
        }

        // The live data only matters for the buses on the road now
        RealtimeData Rt = IsToday ? GetRealtime(Ctx) : null;
        Timetable Tt = Rt != null ? Plain.WithRealtime(Rt) : Plain;
        int Now = Tt.SecondsFromEpoch(System.currentTimeMillis() / 1000L);
        int Time = State.getTime() != null ? ParseTime(State.getTime()) : Now;

        if ((State.getFrom().getType() == PlannerPlace.Kind.MyLocation || State.getTo().getType() == PlannerPlace.Kind.MyLocation) && MyLocation == null) {
            return Outcome.Failed(Outcome.Status.NoLocation);
        }
        Place From = ToPlace(Tt, State.getFrom(), MyLocation);
        Place To = ToPlace(Tt, State.getTo(), MyLocation);
        if (From == null || To == null) {
            return Outcome.Failed(Outcome.Status.InvalidPlace);
        }

        JourneyPlanner Planner = new JourneyPlanner(Tt, Settings);
        JourneyPlanner.Result Res;
        if (From.Type == Place.Kind.ON_BOARD) {
            // On the bus: always from now
            Res = Planner.Plan(From, To, Now);
        } else if (State.isArriveBy()) {
            Res = Planner.PlanArriveBy(From, To, Time, IsToday ? Now : -Timetable.INF);
        } else {
            Res = Planner.Plan(From, To, Time);
        }

        // The chosen journey stays (docs/links.md): the found one with the same reference, else
        // the one rebuilt from the reference, put among the others by departure
        List<Journey> Journeys = new ArrayList<>(Res.ErrorCode == JourneyPlanner.Problem.None ? Res.Journeys : Collections.<Journey>emptyList());
        int Pinned = -1;
        JourneyRef.Notice Notice = null;
        List<JourneyRef.Ride> Rides = JourneyRef.Parse(State.getSelectedRef());
        if (Rides != null) {
            boolean OnBoard = From.Type == Place.Kind.ON_BOARD;
            String Wanted = JourneyRef.MatchKey(JourneyRef.Format(Rides), OnBoard);
            for (int i = 0; i < Journeys.size(); i++) {
                if (JourneyRef.MatchKey(Journeys.get(i).Ref(Tt), OnBoard).equals(Wanted)) {
                    Pinned = i;
                    break;
                }
            }
            if (Pinned < 0) {
                Journey Rebuilt = Planner.Rebuild(Rides, From, To, Now, OnBoard ? Now : Time, State.isArriveBy() && !OnBoard);
                if (Rebuilt != null) {
                    Pinned = Journeys.size();
                    for (int i = 0; i < Journeys.size(); i++) {
                        if (Journeys.get(i).DepartureTime() > Rebuilt.DepartureTime()) {
                            Pinned = i;
                            break;
                        }
                    }
                    Journeys.add(Pinned, Rebuilt);
                }
            }
            Notice = Pinned < 0 ? JourneyRef.Notice.NotRunning() : JourneyRef.NoticeOf(Journeys.get(Pinned), Now, Settings.MinChangeTime);
        }

        if (Res.ErrorCode != JourneyPlanner.Problem.None && Pinned < 0) {
            return new Outcome(Outcome.Status.Problem, Res.ErrorCode, Tt, Collections.<Journey>emptyList(), Rt != null, IsToday, Now, MyLocation, -1, Notice);
        }
        return new Outcome(Outcome.Status.Ok, JourneyPlanner.Problem.None, Tt, Journeys, Rt != null, IsToday, Now, MyLocation, Pinned, Notice);
    }

    private static Place ToPlace(Timetable Tt, PlannerPlace P, LatLng MyLocation) {
        switch (P.getType()) {
            case MyLocation:
                return Place.OfPoint(P.getLabel(), MyLocation.latitude, MyLocation.longitude);
            case Point:
                return Place.OfPoint(P.getLabel(), P.getLatitude(), P.getLongitude());
            case Bus:
                return Place.OnBoard(P.getLabel(), P.getTripId(), P.getTripDate());
            case Stop:
            default:
                int[] Stops = Tt.StopsOfCode(String.valueOf(P.getPlaceId()));
                return Stops.length == 0 ? null : Place.OfStops(P.getLabel(), Stops);
        }
    }

    // ---- Map ----

    public static final class BusMarker {
        public final String TripId;
        public final String LineName;
        public final LatLng Position;

        BusMarker(String TripId, String LineName, LatLng Position) {
            this.TripId = TripId;
            this.LineName = LineName;
            this.Position = Position;
        }
    }

    // What MainActivity draws for the selected journey
    public static final class MapData {
        public final List<List<LatLng>> BusLines = new ArrayList<>();
        public final List<List<LatLng>> WalkLines = new ArrayList<>();
        // Stops the passenger gets on / off at (marker click: the stop's screen)
        public final List<String> StopIds = new ArrayList<>();
        public final List<LatLng> StopPositions = new ArrayList<>();
        // Start / destination point (null when it is a stop)
        public LatLng FromPoint;
        public LatLng ToPoint;
        public final List<BusMarker> Buses = new ArrayList<>();
    }

    private static LatLng StopPosition(Timetable Tt, int Stop) {
        return new LatLng(Tt.StopLat(Stop), Tt.StopLon(Stop));
    }

    private static LatLng PlacePosition(Place P) {
        return new LatLng(P.Latitude, P.Longitude);
    }

    private static void AddStop(MapData Data, Timetable Tt, int Stop) {
        String Id = Tt.StopId(Stop);
        if (!Data.StopIds.contains(Id)) {
            Data.StopIds.add(Id);
            Data.StopPositions.add(StopPosition(Tt, Stop));
        }
    }

    private static void AddPoint(List<LatLng> Line, double Lat, double Lon) {
        LatLng Last = Line.isEmpty() ? null : Line.get(Line.size() - 1);
        if (Last == null || Last.latitude != Lat || Last.longitude != Lon) {
            Line.add(new LatLng(Lat, Lon));
        }
    }

    /**
     * The ridden part of a trip: a route drawing of the databases between the stops (matched in
     * order, so loop lines take the right pass), a straight line where it doesn't cover the stops.
     * Both feeds have drawings: the Tüke one (by the trip's shape_id) misses a part of the route of
     * about every fifth variant, the other one (used by the bus tracking too) mostly has those;
     * the one covering the ridden stops better is used.
     */
    private static List<LatLng> RideLine(NewGTFSDatabase Db, GTFSDatabase Other, Timetable Tt, Timetable.Trip Trip, int From, int To) {
        int Count = Trip.StopCount();
        double[][] Stops = new double[Count][];
        for (int i = 0; i < Count; i++) {
            int Stop = Tt.StopOf(Trip, i);
            Stops[i] = new double[]{Tt.StopLat(Stop), Tt.StopLon(Stop)};
        }

        List<double[][]> Candidates = new ArrayList<>();
        Candidates.add(Db.GetTripShape(Trip.TripId).toArray(new double[0][]));
        // Departure of the run on its own service day, as the feed has it
        int Departure = Trip.GetScheduledDeparture(0) - ServiceDate.DaysBetween(Tt.BaseDate, Trip.ServiceDate) * 86400;
        List<String> StopIds = new ArrayList<>();
        for (int i = 0; i < Count; i++) {
            StopIds.add(Tt.StopId(Tt.StopOf(Trip, i)));
        }
        Candidates.add(Other.GetShapeByStart(Trip.LineName, StopIds, GtfsTime(Departure)).toArray(new double[0][]));

        double[][] Shape = null;
        int[] Index = null;
        int BestUncovered = Integer.MAX_VALUE;
        double BestDistance = Double.MAX_VALUE;
        for (double[][] Candidate : Candidates) {
            if (Candidate.length < 2) {
                continue;
            }
            int[] Matched = ShapeMatcher.Match(Candidate, Stops);
            int Uncovered = 0;
            double Distance = 0;
            for (int k = From; k <= To; k++) {
                if (!ShapeMatcher.IsGoodMatch(Candidate, Matched[k], Stops[k])) {
                    Uncovered++;
                }
                Distance += ShapeMatcher.Distance(Candidate[Matched[k]][0], Candidate[Matched[k]][1], Stops[k][0], Stops[k][1]);
            }
            if (Uncovered < BestUncovered || (Uncovered == BestUncovered && Distance < BestDistance)) {
                BestUncovered = Uncovered;
                BestDistance = Distance;
                Shape = Candidate;
                Index = Matched;
            }
        }

        List<LatLng> Line = new ArrayList<>();
        for (int k = From; k < To; k++) {
            boolean UseShape = Index != null && Index[k + 1] > Index[k]
                    && ShapeMatcher.IsGoodMatch(Shape, Index[k], Stops[k])
                    && ShapeMatcher.IsGoodMatch(Shape, Index[k + 1], Stops[k + 1]);
            if (UseShape) {
                for (int j = Index[k]; j <= Index[k + 1]; j++) {
                    AddPoint(Line, Shape[j][0], Shape[j][1]);
                }
            } else {
                AddPoint(Line, Stops[k][0], Stops[k][1]);
                AddPoint(Line, Stops[k + 1][0], Stops[k + 1][1]);
            }
        }
        return Line;
    }

    public static MapData BuildMap(Context Ctx, Timetable Tt, Journey J) {
        MapData Data = new MapData();
        NewGTFSDatabase Db = new NewGTFSDatabase(Ctx);
        GTFSDatabase Other = new GTFSDatabase(Ctx);

        if (J.From.Type == Place.Kind.POINT) {
            Data.FromPoint = PlacePosition(J.From);
        }
        if (J.To.Type == Place.Kind.POINT) {
            Data.ToPoint = PlacePosition(J.To);
        }

        // A continuation as its runs: each run has its own route drawing
        List<Journey.Leg> Legs = J.DisplayLegs();
        for (int i = 0; i < Legs.size(); i++) {
            Journey.Leg L = Legs.get(i);
            if (L.Type == Journey.Leg.Kind.WALK) {
                List<LatLng> Line = new ArrayList<>();
                Line.add(L.FromStop >= 0 ? StopPosition(Tt, L.FromStop) : PlacePosition(J.From));
                Line.add(L.ToStop >= 0 ? StopPosition(Tt, L.ToStop) : PlacePosition(J.To));
                Data.WalkLines.add(Line);
                continue;
            }

            Timetable.Trip Trip = L.Trip;
            boolean StaysOn = i + 1 < Legs.size() && Legs.get(i + 1).Continued;
            // Where the bus goes on as another run, the passenger doesn't get off
            if (!L.Continued) {
                AddStop(Data, Tt, Tt.StopOf(Trip, L.BoardPosition));
            }
            if (!StaysOn) {
                AddStop(Data, Tt, Tt.StopOf(Trip, L.AlightPosition));
            }

            Data.BusLines.add(RideLine(Db, Other, Tt, Trip, L.BoardPosition, L.AlightPosition));

            if (Trip.Realtime != null && Trip.Realtime.HasPosition) {
                Data.Buses.add(new BusMarker(Trip.TripId, Trip.LineName, new LatLng(Trip.Realtime.Latitude, Trip.Realtime.Longitude)));
            }
        }
        return Data;
    }
}
