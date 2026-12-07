package hu.krisz768.bettertuke.RoutePlanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Entry point of the planner: turns the places into access / egress stops, runs RAPTOR for
// successive departure times to get several options, and keeps the ones that aren't worse than
// another option in every respect (leaves later or at the same time, arrives earlier or at the
// same time, with no more buses).
public class JourneyPlanner {
    public enum Problem { None, NoStopNearStart, NoStopNearDestination, BusNotOnRoad, NotSupported }

    public static final class Result {
        public final List<Journey> Journeys;
        // null when the search could run
        public final String Error;
        public final Problem ErrorCode;
        public final int RouterRuns;

        private Result(List<Journey> Journeys, int RouterRuns) {
            this(Journeys, Problem.None, RouterRuns);
        }

        private Result(List<Journey> Journeys, Problem ErrorCode, int RouterRuns) {
            this.Journeys = Journeys;
            this.ErrorCode = ErrorCode;
            this.Error = ErrorCode == Problem.None ? null : ErrorText(ErrorCode);
            this.RouterRuns = RouterRuns;
        }

        private static Result Failed(Problem ErrorCode) {
            return new Result(Collections.<Journey>emptyList(), ErrorCode, 0);
        }

        private static String ErrorText(Problem ErrorCode) {
            switch (ErrorCode) {
                case NoStopNearStart: return "No stop near the start";
                case NoStopNearDestination: return "No stop near the destination";
                case BusNotOnRoad: return "The bus is not on the road or has no stops left";
                default: return "Not possible: the destination can't be a bus, arrive-by can't start on a bus";
            }
        }
    }

    private final Timetable Tt;
    private final PlannerSettings Settings;
    private final RaptorRouter Router;

    public JourneyPlanner(Timetable Tt, PlannerSettings Settings) {
        this.Tt = Tt;
        this.Settings = Settings;
        this.Router = new RaptorRouter(Tt, Settings);
    }

    public Timetable GetTimetable() {
        return Tt;
    }

    /**
     * @param DepartureTime seconds from the Timetable's base midnight; for an on-board start this
     *                      is "now"
     */
    public Result Plan(Place From, Place To, int DepartureTime) {
        if (To.Type == Place.Kind.ON_BOARD) {
            return Result.Failed(Problem.NotSupported);
        }

        List<RaptorRouter.Access> Egress = AccessOf(To);
        if (Egress.isEmpty()) {
            return Result.Failed(Problem.NoStopNearDestination);
        }

        if (From.Type == Place.Kind.ON_BOARD) {
            RaptorRouter.OnBoardStart OnBoard = OnBoardStart(From, DepartureTime);
            if (OnBoard == null) {
                return Result.Failed(Problem.BusNotOnRoad);
            }
            List<Journey> Found = Router.Run(Collections.<RaptorRouter.Access>emptyList(), Egress, DepartureTime, OnBoard, From, To);
            return new Result(KeepBest(Found), 1);
        }

        List<RaptorRouter.Access> Access = AccessOf(From);
        if (Access.isEmpty()) {
            return Result.Failed(Problem.NoStopNearStart);
        }

        List<Journey> All = new ArrayList<>();
        int Runs = 0;
        int T = DepartureTime;
        int MaxRuns = Math.max(3, Settings.MaxOptions * 3);
        int LastDeparture = DepartureTime + Settings.SearchWindow;
        while (Runs < MaxRuns && T <= LastDeparture) {
            List<Journey> Found = Router.Run(Access, Egress, T, null, From, To);
            Runs++;
            if (Found.isEmpty()) {
                break;
            }
            All.addAll(Found);
            int EarliestLeave = Timetable.INF;
            for (Journey J : Found) {
                EarliestLeave = Math.min(EarliestLeave, J.DepartureTime());
            }
            T = EarliestLeave + 1;

            // Only the journeys leaving before T are final: a run finds the fastest journey per
            // number of buses, and one leaving later (e.g. a direct bus in 3 hours) may still
            // have earlier alternatives the next runs find.
            int Final = 0;
            for (Journey J : KeepBest(All)) {
                if (J.DepartureTime() < T) {
                    Final++;
                }
            }
            if (Final >= Settings.MaxOptions) {
                break;
            }
        }
        List<Journey> InWindow = new ArrayList<>();
        for (Journey J : All) {
            if (J.DepartureTime() <= LastDeparture) {
                InWindow.add(J);
            }
        }
        All = InWindow;

        All = WithDirectWalk(All, DirectWalk(From, To, DepartureTime, false), false);

        List<Journey> Best = KeepBest(All);
        if (Best.size() > Settings.MaxOptions) {
            // The first options by departure, but the one arriving first always stays in
            Journey Fastest = Best.get(0);
            for (Journey J : Best) {
                if (J.ArrivalTime() < Fastest.ArrivalTime()) {
                    Fastest = J;
                }
            }
            List<Journey> Trimmed = new ArrayList<>(Best.subList(0, Math.max(1, Settings.MaxOptions)));
            if (!Trimmed.contains(Fastest)) {
                Trimmed.set(Trimmed.size() - 1, Fastest);
            }
            Best = Trimmed;
        }
        return new Result(Best, Runs);
    }

    /**
     * Arrive-by search: the options reaching the destination by ArrivalTime, leaving as late as
     * possible. Not for an on-board start (that one always leaves now).
     */
    public Result PlanArriveBy(Place From, Place To, int ArrivalTime) {
        return PlanArriveBy(From, To, ArrivalTime, -Timetable.INF);
    }

    /**
     * @param NotBefore journeys leaving earlier are left out (now, when planning for today)
     */
    public Result PlanArriveBy(Place From, Place To, int ArrivalTime, int NotBefore) {
        if (From.Type == Place.Kind.ON_BOARD || To.Type == Place.Kind.ON_BOARD) {
            return Result.Failed(Problem.NotSupported);
        }
        List<RaptorRouter.Access> Egress = AccessOf(To);
        if (Egress.isEmpty()) {
            return Result.Failed(Problem.NoStopNearDestination);
        }
        List<RaptorRouter.Access> Access = AccessOf(From);
        if (Access.isEmpty()) {
            return Result.Failed(Problem.NoStopNearStart);
        }

        List<Journey> All = new ArrayList<>();
        int Runs = 0;
        int T = ArrivalTime;
        int FirstArrival = ArrivalTime - Settings.SearchWindow;
        int MaxRuns = Math.max(3, Settings.MaxOptions * 3);
        while (Runs < MaxRuns && T >= FirstArrival) {
            List<Journey> Found = Router.RunReverse(Access, Egress, T, From, To);
            Runs++;
            if (Found.isEmpty()) {
                break;
            }
            All.addAll(Found);
            int LatestArrival = -Timetable.INF;
            int LatestLeave = -Timetable.INF;
            for (Journey J : Found) {
                LatestArrival = Math.max(LatestArrival, J.ArrivalTime());
                LatestLeave = Math.max(LatestLeave, J.DepartureTime());
            }
            if (LatestLeave < NotBefore) {
                // The next runs only find journeys leaving even earlier
                break;
            }
            T = LatestArrival - 1;

            // Mirror of Plan: only the journeys arriving after T are final
            int Final = 0;
            for (Journey J : KeepBest(All)) {
                if (J.ArrivalTime() > T) {
                    Final++;
                }
            }
            if (Final >= Settings.MaxOptions) {
                break;
            }
        }
        List<Journey> InWindow = new ArrayList<>();
        for (Journey J : All) {
            if (J.ArrivalTime() >= FirstArrival && J.DepartureTime() >= NotBefore) {
                InWindow.add(J);
            }
        }
        Journey Walk = DirectWalk(From, To, ArrivalTime, true);
        All = WithDirectWalk(InWindow, Walk != null && Walk.DepartureTime() >= NotBefore ? Walk : null, true);

        // The last options by departure: the ones arriving closest before the requested time
        List<Journey> Best = KeepBest(All);
        if (Best.size() > Settings.MaxOptions) {
            Best = new ArrayList<>(Best.subList(Best.size() - Math.max(1, Settings.MaxOptions), Best.size()));
        }
        return new Result(Best, Runs);
    }

    /**
     * Walking all the way is only offered when no bus option is better: none arrives earlier
     * (ArriveBy: none leaves later). Then a bus option that takes as long as walking is not an
     * option.
     */
    private static List<Journey> WithDirectWalk(List<Journey> Journeys, Journey Walk, boolean ArriveBy) {
        if (Walk == null) {
            return Journeys;
        }
        for (Journey J : Journeys) {
            if (ArriveBy ? J.DepartureTime() > Walk.DepartureTime() : J.ArrivalTime() < Walk.ArrivalTime()) {
                return Journeys;
            }
        }
        List<Journey> Faster = new ArrayList<>();
        for (Journey J : Journeys) {
            if (J.Duration() < Walk.Duration()) {
                Faster.add(J);
            }
        }
        Faster.add(Walk);
        return Faster;
    }

    // Drops duplicates and dominated journeys, sorted by departure then arrival
    private static List<Journey> KeepBest(List<Journey> Journeys) {
        List<Journey> Unique = new ArrayList<>();
        Set<String> Keys = new HashSet<>();
        for (Journey J : Journeys) {
            if (Keys.add(J.Key())) {
                Unique.add(J);
            }
        }

        List<Journey> Kept = new ArrayList<>();
        for (int i = 0; i < Unique.size(); i++) {
            Journey A = Unique.get(i);
            boolean Dominated = false;
            for (int j = 0; j < Unique.size() && !Dominated; j++) {
                if (i == j) {
                    continue;
                }
                Journey B = Unique.get(j);
                boolean NotWorse = B.DepartureTime() >= A.DepartureTime() && B.ArrivalTime() <= A.ArrivalTime() && B.Rides() <= A.Rides() && B.WalkMeters() <= A.WalkMeters();
                boolean Better = B.DepartureTime() > A.DepartureTime() || B.ArrivalTime() < A.ArrivalTime() || B.Rides() < A.Rides() || B.WalkMeters() < A.WalkMeters();
                // Equal in everything: keep the first one
                Dominated = NotWorse && (Better || j < i);
            }
            if (!Dominated) {
                Kept.add(A);
            }
        }

        Kept.sort((a, b) -> a.DepartureTime() != b.DepartureTime() ? Integer.compare(a.DepartureTime(), b.DepartureTime()) : Integer.compare(a.ArrivalTime(), b.ArrivalTime()));
        return Kept;
    }

    /**
     * Builds a journey again from its reference (JourneyRef.Parse, docs/links.md): the trips with
     * their live times, the walks as the planner walks them. A walk between two buses starts when
     * the first one arrives, so a delay shows up in the times (JourneyRef.NoticeOf tells it).
     * @param Rides empty: walking all the way
     * @param Now seconds from the base midnight
     * @param Time a walk-only journey's departure (ArriveBy: arrival)
     * @return null if a trip doesn't run on its day or doesn't pass its stops (NotRunning)
     */
    public Journey Rebuild(List<JourneyRef.Ride> Rides, Place From, Place To, int Now, int Time, boolean ArriveBy) {
        boolean OnBoardStart = From.Type == Place.Kind.ON_BOARD;
        if (Rides.isEmpty()) {
            return OnBoardStart ? null : DirectWalk(From, To, Time, ArriveBy);
        }

        // The trip and {board, alight} per ride; a run the bus goes on as (Continued) is merged
        // into the trip of the continuation, like the router finds it
        List<Timetable.Trip> Trips = new ArrayList<>();
        List<int[]> Positions = new ArrayList<>();
        for (JourneyRef.Ride R : Rides) {
            Timetable.Trip Trip = null;
            for (Timetable.Trip T : Tt.FindTrips(R.TripId)) {
                if (T.ServiceDate.equals(R.Date)) {
                    Trip = T;
                    break;
                }
            }
            int BoardStop = Tt.StopIndex(R.BoardStop);
            int AlightStop = Tt.StopIndex(R.AlightStop);
            if (Trip == null || BoardStop < 0 || AlightStop < 0) {
                return null;
            }
            // The shortest ride between the two stops (a loop line passes a stop twice)
            int Board = -1;
            int Alight = -1;
            int LastBoard = -1;
            for (int p = 0; p < Trip.StopCount(); p++) {
                int Stop = Tt.StopOf(Trip, p);
                if (Stop == AlightStop && LastBoard >= 0 && (Board < 0 || p - LastBoard < Alight - Board)) {
                    Board = LastBoard;
                    Alight = p;
                }
                if (Stop == BoardStop) {
                    LastBoard = p;
                }
            }
            if (Board < 0) {
                return null;
            }
            int Last = Trips.size() - 1;
            if (R.Continued && Last >= 0) {
                Timetable.Trip Through = Tt.ContinuationOf(Trips.get(Last));
                if (Through != null && Through.Parts[1] == Trip) {
                    Trips.set(Last, Through);
                    Positions.set(Last, new int[]{Positions.get(Last)[0], Alight + Through.SecondOffset});
                    continue;
                }
                // Without the continuation in the timetable: a change at the same stop
            }
            Trips.add(Trip);
            Positions.add(new int[]{Board, Alight});
        }

        if (OnBoardStart) {
            // Where the bus is now: the next stop of the on-board start, if it is the same bus (the
            // positions of a first run are the first positions of its continuation)
            RaptorRouter.OnBoardStart Start = OnBoardStart(From, Now);
            Timetable.Trip Trip = Trips.get(0);
            int[] P = Positions.get(0);
            if (Start != null && (Start.Trip == Trip || (Start.Trip.Parts != null && Start.Trip.Parts[0] == Trip))) {
                int Current = Start.FirstAlight - 1;
                if (Current > P[0] && Current < P[1]) {
                    Positions.set(0, new int[]{Current, P[1]});
                }
            }
        }

        List<Journey.Leg> Legs = new ArrayList<>();
        for (int i = 0; i < Trips.size(); i++) {
            Timetable.Trip Trip = Trips.get(i);
            int Board = Positions.get(i)[0];
            int Alight = Positions.get(i)[1];
            int BoardStop = Tt.StopOf(Trip, Board);
            boolean OnBoard = i == 0 && OnBoardStart;
            int Departure = Trip.GetDeparture(Board);
            if (Departure >= Timetable.INF) {
                // The bus has left the stop: when it left, about
                Departure = Trip.GetScheduledDeparture(Board) + Trip.Delay;
            }
            int Start = OnBoard ? Now : Departure;
            if (i == 0) {
                RaptorRouter.Access Walk = OnBoard ? null : PlaceWalk(From, BoardStop);
                if (Walk != null) {
                    Legs.add(Journey.Leg.Walk(Walk.PlaceStop, BoardStop, Start - Walk.Seconds, Start, Walk.Meters));
                }
            } else {
                int AlightStop = Tt.StopOf(Trips.get(i - 1), Positions.get(i - 1)[1]);
                if (AlightStop != BoardStop) {
                    int Arrived = Legs.get(Legs.size() - 1).EndTime;
                    int[] Walk = TransferWalk(AlightStop, BoardStop);
                    Legs.add(Journey.Leg.Walk(AlightStop, BoardStop, Arrived, Arrived + Walk[0], Walk[1]));
                }
            }
            Legs.add(Journey.Leg.Ride(Trip, Board, Alight, Start, Trip.GetArrival(Alight), OnBoard));
        }

        int Last = Trips.size() - 1;
        int AlightStop = Tt.StopOf(Trips.get(Last), Positions.get(Last)[1]);
        RaptorRouter.Access Walk = PlaceWalk(To, AlightStop);
        if (Walk != null) {
            int Arrived = Legs.get(Legs.size() - 1).EndTime;
            Legs.add(Journey.Leg.Walk(AlightStop, Walk.PlaceStop, Arrived, Arrived + Walk.Seconds, Walk.Meters));
        }
        return new Journey(From, To, Legs);
    }

    // The walk between a place and a stop of a rebuilt journey, as AccessOf walks it: null when
    // the stop is one of the place's own (or the place is a bus)
    private RaptorRouter.Access PlaceWalk(Place P, int Stop) {
        if (P.Type == Place.Kind.POINT) {
            double Meters = Settings.WalkMeters(PlannerSettings.DistanceMeters(P.Latitude, P.Longitude, Tt.StopLats[Stop], Tt.StopLons[Stop]));
            return new RaptorRouter.Access(Stop, Settings.WalkSeconds(Meters), (int) Math.round(Meters), -1);
        }
        if (P.Type != Place.Kind.STOPS) {
            return null;
        }
        for (int PlaceStop : P.Stops) {
            if (PlaceStop == Stop) {
                return null;
            }
        }
        RaptorRouter.Access Best = null;
        for (int PlaceStop : P.Stops) {
            int[] Walk = TransferWalk(PlaceStop, Stop);
            if (Best == null || Walk[0] < Best.Seconds) {
                Best = new RaptorRouter.Access(Stop, Walk[0], Walk[1], PlaceStop);
            }
        }
        return Best;
    }

    // {seconds, meters} of the walk between two stops: the footpath, or (further than a footpath
    // goes) the straight line estimate
    private int[] TransferWalk(int From, int To) {
        int Index = Tt.FootpathIndex(From, To);
        if (Index >= 0) {
            return new int[]{Tt.FootpathSeconds[From][Index], Tt.FootpathMeters[From][Index]};
        }
        double Meters = Settings.WalkMeters(PlannerSettings.DistanceMeters(Tt.StopLats[From], Tt.StopLons[From], Tt.StopLats[To], Tt.StopLons[To]));
        return new int[]{Math.max(Settings.MinWalkTime, Settings.WalkSeconds(Meters)), (int) Math.round(Meters)};
    }

    // Stops of a place with the walk to them. Stops: the place's platforms (no walk) and the stops
    // within transfer distance of them. Point: the stops within walking distance (the nearest
    // ones further away if there are none).
    private List<RaptorRouter.Access> AccessOf(Place P) {
        Map<Integer, RaptorRouter.Access> ByStop = new HashMap<>();
        if (P.Type == Place.Kind.STOPS) {
            for (int Stop : P.Stops) {
                ByStop.put(Stop, new RaptorRouter.Access(Stop, 0, 0, Stop));
            }
            for (int Stop : P.Stops) {
                int[] Targets = Tt.FootpathTargets[Stop];
                for (int i = 0; i < Targets.length; i++) {
                    RaptorRouter.Access Old = ByStop.get(Targets[i]);
                    if (Old == null || Old.Seconds > Tt.FootpathSeconds[Stop][i]) {
                        ByStop.put(Targets[i], new RaptorRouter.Access(Targets[i], Tt.FootpathSeconds[Stop][i], Tt.FootpathMeters[Stop][i], Stop));
                    }
                }
            }
        } else if (P.Type == Place.Kind.POINT) {
            List<RaptorRouter.Access> Fallback = new ArrayList<>();
            for (int Stop = 0; Stop < Tt.StopCount(); Stop++) {
                double Meters = Settings.WalkMeters(PlannerSettings.DistanceMeters(P.Latitude, P.Longitude, Tt.StopLats[Stop], Tt.StopLons[Stop]));
                RaptorRouter.Access Ac = new RaptorRouter.Access(Stop, Settings.WalkSeconds(Meters), (int) Math.round(Meters), -1);
                if (Meters <= Settings.MaxAccessWalk) {
                    ByStop.put(Stop, Ac);
                } else if (Meters <= Settings.FallbackAccessWalk) {
                    Fallback.add(Ac);
                }
            }
            if (ByStop.isEmpty()) {
                Fallback.sort((a, b) -> Integer.compare(a.Meters, b.Meters));
                for (int i = 0; i < Math.min(5, Fallback.size()); i++) {
                    ByStop.put(Fallback.get(i).Stop, Fallback.get(i));
                }
            }
        }
        return new ArrayList<>(ByStop.values());
    }

    private RaptorRouter.OnBoardStart OnBoardStart(Place From, int Now) {
        Timetable.Trip Trip = null;
        for (Timetable.Trip T : Tt.FindTrips(From.TripId)) {
            if (From.TripDate != null) {
                if (T.ServiceDate.equals(From.TripDate)) {
                    Trip = T;
                }
            } else if (T.Realtime != null) {
                Trip = T;
                break;
            } else if (T.GetArrival(T.StopCount() - 1) >= Now && (Trip == null || T.GetDeparture(0) < Trip.GetDeparture(0))) {
                // Without live data: the run that hasn't finished yet
                Trip = T;
            }
        }
        if (Trip == null) {
            return null;
        }

        int FirstAlight;
        if (Trip.Realtime != null && Trip.Realtime.CurrentStopSequence >= 0 && Trip.PositionOfSequence(Trip.Realtime.CurrentStopSequence) >= 0) {
            // At the stop: the next one is the first to get off at. Has left it (FirstOpenPosition
            // is the next stop already): that one.
            FirstAlight = Trip.FirstOpenPosition + (Trip.Realtime.StoppedAt ? 1 : 0);
        } else {
            // No live position: where the timetable (with the delay, if known) says the bus is
            FirstAlight = Trip.StopCount();
            for (int i = 0; i < Trip.StopCount(); i++) {
                if (Trip.GetArrival(i) > Now) {
                    FirstAlight = i;
                    break;
                }
            }
        }
        FirstAlight = Math.max(1, FirstAlight);
        if (FirstAlight >= Trip.StopCount()) {
            return null;
        }
        // When the bus goes on as another run, the passenger can stay on: the positions of the
        // run are the first positions of the continuation
        Timetable.Trip Through = Tt.ContinuationOf(Trip);
        if (Through != null) {
            Trip = Through;
        }
        return new RaptorRouter.OnBoardStart(Trip, FirstAlight, Now);
    }

    // Time: the departure, or with ArriveBy the arrival
    private Journey DirectWalk(Place From, Place To, int Time, boolean ArriveBy) {
        double Best = Double.MAX_VALUE;
        int FromStop = -1;
        int ToStop = -1;
        int[] FromStops = From.Type == Place.Kind.POINT ? new int[]{-1} : From.Stops;
        int[] ToStops = To.Type == Place.Kind.POINT ? new int[]{-1} : To.Stops;
        for (int A : FromStops) {
            for (int B : ToStops) {
                double Lat1 = A < 0 ? From.Latitude : Tt.StopLats[A];
                double Lon1 = A < 0 ? From.Longitude : Tt.StopLons[A];
                double Lat2 = B < 0 ? To.Latitude : Tt.StopLats[B];
                double Lon2 = B < 0 ? To.Longitude : Tt.StopLons[B];
                double D = PlannerSettings.DistanceMeters(Lat1, Lon1, Lat2, Lon2);
                if (D < Best) {
                    Best = D;
                    FromStop = A;
                    ToStop = B;
                }
            }
        }
        double Meters = Settings.WalkMeters(Best);
        if (Meters > Settings.MaxDirectWalk) {
            return null;
        }
        int Seconds = Settings.WalkSeconds(Meters);
        int Start = ArriveBy ? Time - Seconds : Time;
        List<Journey.Leg> Legs = new ArrayList<>();
        Legs.add(Journey.Leg.Walk(FromStop, ToStop, Start, Start + Seconds, (int) Math.round(Meters)));
        return new Journey(From, To, Legs);
    }
}
