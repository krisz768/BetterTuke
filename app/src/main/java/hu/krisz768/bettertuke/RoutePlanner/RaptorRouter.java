package hu.krisz768.bettertuke.RoutePlanner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// RAPTOR (Round-Based Public Transit Routing, Delling et al. 2012). Round k finds the earliest
// arrivals with at most k buses, so one run gives the fastest journey for every number of
// transfers (only those that arrive earlier than all journeys with fewer buses).
//
// Two labels per round and stop:
//  - Transit: arriving by bus
//  - Ready: when the passenger can board the next bus there (arrival + change time at the same
//    stop, arrival at another stop + walking, or the walk from the start)
// Not thread safe, one instance per thread.
final class RaptorRouter {
    // A stop reached from the start / a bus run, with the walk to / from the place
    static final class Access {
        final int Stop;
        final int Seconds;
        final int Meters;
        // The place's own stop the walk starts / ends at, -1 for a point place
        final int PlaceStop;

        Access(int Stop, int Seconds, int Meters, int PlaceStop) {
            this.Stop = Stop;
            this.Seconds = Seconds;
            this.Meters = Meters;
            this.PlaceStop = PlaceStop;
        }
    }

    // The passenger is on Trip, can get off from FirstAlight on, Now is the start time
    static final class OnBoardStart {
        final Timetable.Trip Trip;
        final int FirstAlight;
        final int Now;

        OnBoardStart(Timetable.Trip Trip, int FirstAlight, int Now) {
            this.Trip = Trip;
            this.FirstAlight = FirstAlight;
            this.Now = Now;
        }
    }

    private static final int INF = Timetable.INF;
    private static final int NEG_INF = -Timetable.INF;
    private static final byte NONE = 0;
    private static final byte ACCESS = 1;
    private static final byte SAME_STOP = 2;
    private static final byte FOOTPATH = 3;
    private static final byte EGRESS = 4;

    private final Timetable Tt;
    private final PlannerSettings Settings;
    private final int StopCount;
    private final int Rounds;

    private final int[][] TransitArrival;
    private final Timetable.Trip[][] TransitTrip;
    private final int[][] TransitBoard;
    private final int[][] TransitAlight;

    private final int[][] ReadyTime;
    private final byte[][] ReadyKind;
    // ACCESS: index in the access list, otherwise the stop the passenger came from
    private final int[][] ReadyFrom;
    // The round of the transit label the ready label was made from (labels are carried over to
    // the next rounds unchanged)
    private final int[][] ReadyFromRound;

    private final int[] BestTransit;
    private final int[] BestReady;
    private final boolean[] Marked;
    private final boolean[] NewMarked;
    private final int[] PatternStart;
    private final int[] TouchedPatterns;
    // Reverse scan: the stops of the pattern the passenger could get off at, with their ready time
    private final int[] CandidatePosition;
    private final int[] CandidateReady;

    RaptorRouter(Timetable Tt, PlannerSettings Settings) {
        this.Tt = Tt;
        this.Settings = Settings;
        StopCount = Tt.StopCount();
        Rounds = Math.max(1, Settings.MaxTransfers + 1);

        TransitArrival = new int[Rounds + 1][StopCount];
        TransitTrip = new Timetable.Trip[Rounds + 1][StopCount];
        TransitBoard = new int[Rounds + 1][StopCount];
        TransitAlight = new int[Rounds + 1][StopCount];
        ReadyTime = new int[Rounds + 1][StopCount];
        ReadyKind = new byte[Rounds + 1][StopCount];
        ReadyFrom = new int[Rounds + 1][StopCount];
        ReadyFromRound = new int[Rounds + 1][StopCount];

        BestTransit = new int[StopCount];
        BestReady = new int[StopCount];
        Marked = new boolean[StopCount];
        NewMarked = new boolean[StopCount];
        PatternStart = new int[Tt.PatternCount()];
        TouchedPatterns = new int[Tt.PatternCount()];
        Arrays.fill(PatternStart, -1);
        int Longest = 0;
        for (int p = 0; p < Tt.PatternCount(); p++) {
            Longest = Math.max(Longest, Tt.Patterns[p].Stops.length);
        }
        CandidatePosition = new int[Longest];
        CandidateReady = new int[Longest];
    }

    // Empty: INF for the forward search, NEG_INF for the reverse one
    private void Reset(int Empty) {
        for (int k = 0; k <= Rounds; k++) {
            Arrays.fill(TransitArrival[k], Empty);
            Arrays.fill(TransitTrip[k], null);
            Arrays.fill(ReadyTime[k], Empty);
            Arrays.fill(ReadyKind[k], NONE);
        }
        Arrays.fill(BestTransit, Empty);
        Arrays.fill(BestReady, Empty);
        Arrays.fill(Marked, false);
    }

    private void CarryOver(int k) {
        System.arraycopy(ReadyTime[k - 1], 0, ReadyTime[k], 0, StopCount);
        System.arraycopy(ReadyKind[k - 1], 0, ReadyKind[k], 0, StopCount);
        System.arraycopy(ReadyFrom[k - 1], 0, ReadyFrom[k], 0, StopCount);
        System.arraycopy(ReadyFromRound[k - 1], 0, ReadyFromRound[k], 0, StopCount);
        Arrays.fill(NewMarked, false);
    }

    /**
     * @param Access        stops reachable from the start (ignored when OnBoard is given)
     * @param Egress        stops the destination is reachable from
     * @param DepartureTime earliest time to leave the start
     * @return the fastest journey for each number of buses that beats the ones with fewer buses,
     *         fewest buses first
     */
    List<Journey> Run(List<Access> Access, List<Access> Egress, int DepartureTime, OnBoardStart OnBoard, Place From, Place To) {
        Reset(INF);
        List<Journey> Result = new ArrayList<>();
        int TargetBound = INF;

        if (OnBoard == null) {
            boolean Any = false;
            for (int a = 0; a < Access.size(); a++) {
                RaptorRouter.Access Ac = Access.get(a);
                int T = DepartureTime + Ac.Seconds;
                if (T < ReadyTime[0][Ac.Stop]) {
                    ReadyTime[0][Ac.Stop] = T;
                    ReadyKind[0][Ac.Stop] = ACCESS;
                    ReadyFrom[0][Ac.Stop] = a;
                    ReadyFromRound[0][Ac.Stop] = 0;
                    BestReady[Ac.Stop] = T;
                    Marked[Ac.Stop] = true;
                    Any = true;
                }
            }
            if (!Any) {
                return Result;
            }
        }

        for (int k = 1; k <= Rounds; k++) {
            CarryOver(k);

            boolean Improved = (k == 1 && OnBoard != null) ? ScanOnBoard(OnBoard, TargetBound) : ScanPatterns(k, TargetBound);
            if (!Improved) {
                break;
            }

            // Changing at the same stop or walking to a nearby one
            Arrays.fill(Marked, false);
            for (int p = 0; p < StopCount; p++) {
                if (!NewMarked[p]) {
                    continue;
                }
                int T = TransitArrival[k][p];
                Relax(k, p, T + Settings.MinChangeTime, SAME_STOP, p, TargetBound);
                int[] Targets = Tt.FootpathTargets[p];
                int[] Seconds = Tt.FootpathSeconds[p];
                for (int i = 0; i < Targets.length; i++) {
                    Relax(k, Targets[i], T + Seconds[i], FOOTPATH, p, TargetBound);
                }
            }

            // Destination
            int BestArrival = INF;
            RaptorRouter.Access BestEgress = null;
            for (RaptorRouter.Access Eg : Egress) {
                int T = TransitArrival[k][Eg.Stop];
                if (T < INF && T + Eg.Seconds < BestArrival) {
                    BestArrival = T + Eg.Seconds;
                    BestEgress = Eg;
                }
            }
            if (BestEgress != null && BestArrival < TargetBound) {
                TargetBound = BestArrival;
                Result.add(Reconstruct(k, BestEgress, Access, OnBoard, From, To));
            }
        }

        return Result;
    }

    private void Relax(int k, int Stop, int T, byte Kind, int FromStop, int TargetBound) {
        if (T < BestReady[Stop] && T < TargetBound) {
            ReadyTime[k][Stop] = T;
            ReadyKind[k][Stop] = Kind;
            ReadyFrom[k][Stop] = FromStop;
            ReadyFromRound[k][Stop] = k;
            BestReady[Stop] = T;
            Marked[Stop] = true;
        }
    }

    private boolean ScanOnBoard(OnBoardStart OnBoard, int TargetBound) {
        boolean Improved = false;
        Timetable.Trip Trip = OnBoard.Trip;
        int[] Stops = Tt.Patterns[Trip.PatternIndex].Stops;
        for (int i = OnBoard.FirstAlight; i < Stops.length; i++) {
            int p = Stops[i];
            int A = Trip.Arrival[i];
            if (A < BestTransit[p] && A < TargetBound) {
                SetTransit(1, p, A, Trip, OnBoard.FirstAlight - 1, i);
                Improved = true;
            }
        }
        return Improved;
    }

    private void SetTransit(int k, int Stop, int Arrival, Timetable.Trip Trip, int Board, int Alight) {
        TransitArrival[k][Stop] = Arrival;
        TransitTrip[k][Stop] = Trip;
        TransitBoard[k][Stop] = Board;
        TransitAlight[k][Stop] = Alight;
        BestTransit[Stop] = Arrival;
        NewMarked[Stop] = true;
    }

    private boolean ScanPatterns(int k, int TargetBound) {
        // Patterns serving the stops improved in the previous round, from the earliest such stop
        int Touched = 0;
        for (int p = 0; p < StopCount; p++) {
            if (!Marked[p]) {
                continue;
            }
            int[] Sp = Tt.StopPatterns[p];
            for (int j = 0; j < Sp.length; j += 2) {
                int Pat = Sp[j];
                int Pos = Sp[j + 1];
                if (PatternStart[Pat] < 0) {
                    TouchedPatterns[Touched++] = Pat;
                    PatternStart[Pat] = Pos;
                } else if (Pos < PatternStart[Pat]) {
                    PatternStart[Pat] = Pos;
                }
            }
        }

        boolean Improved = false;
        int[] Ready = ReadyTime[k - 1];
        for (int t = 0; t < Touched; t++) {
            int Pat = TouchedPatterns[t];
            int Start = PatternStart[Pat];
            PatternStart[Pat] = -1;

            Timetable.Pattern P = Tt.Patterns[Pat];
            int[] Stops = P.Stops;
            Timetable.Trip Current = null;
            int Board = -1;
            for (int i = Start; i < Stops.length; i++) {
                int p = Stops[i];
                if (Current != null) {
                    int A = Current.Arrival[i];
                    if (A < BestTransit[p] && A < TargetBound) {
                        SetTransit(k, p, A, Current, Board, i);
                        Improved = true;
                    }
                }
                if (i == Stops.length - 1) {
                    break;
                }
                // Can an earlier bus be caught here?
                int R = Ready[p];
                if (R < INF && (Current == null || R <= Current.Departure[i])) {
                    Timetable.Trip Earlier = EarliestTrip(P, i, R);
                    if (Earlier != null && (Current == null || Earlier.Departure[i] < Current.Departure[i])) {
                        Current = Earlier;
                        Board = i;
                    }
                }
            }
        }
        return Improved;
    }

    // Linear search: with live delays the trips of a pattern can overtake each other, so the
    // usual binary search on a FIFO order isn't safe. A pattern has only a few dozen trips.
    private static Timetable.Trip EarliestTrip(Timetable.Pattern P, int Position, int Ready) {
        Timetable.Trip Best = null;
        int BestDep = INF;
        for (Timetable.Trip T : P.Trips) {
            int D = T.Departure[Position];
            if (D >= Ready && D < BestDep) {
                BestDep = D;
                Best = T;
            }
        }
        return Best;
    }

    // ---- Reverse search (arrive by) ----
    //
    // The mirror image of Run: the labels are the latest times instead of the earliest ones.
    //  - Transit: the latest departure from the stop by bus that still gets to the destination
    //  - Ready: the latest time the passenger has to be at the stop (arrived by bus or on foot)
    // Rounds count the buses from the destination backwards.

    /**
     * @param ArrivalTime latest arrival at the destination
     * @return the journeys leaving the start as late as possible, one per number of buses that
     *         beats the ones with fewer buses, fewest buses first
     */
    List<Journey> RunReverse(List<Access> Access, List<Access> Egress, int ArrivalTime, Place From, Place To) {
        Reset(NEG_INF);
        List<Journey> Result = new ArrayList<>();
        // Latest departure from the start found so far
        int TargetBound = NEG_INF;

        boolean Any = false;
        for (int e = 0; e < Egress.size(); e++) {
            RaptorRouter.Access Eg = Egress.get(e);
            int T = ArrivalTime - Eg.Seconds;
            if (T > ReadyTime[0][Eg.Stop]) {
                ReadyTime[0][Eg.Stop] = T;
                ReadyKind[0][Eg.Stop] = EGRESS;
                ReadyFrom[0][Eg.Stop] = e;
                ReadyFromRound[0][Eg.Stop] = 0;
                BestReady[Eg.Stop] = T;
                Marked[Eg.Stop] = true;
                Any = true;
            }
        }
        if (!Any) {
            return Result;
        }

        for (int k = 1; k <= Rounds; k++) {
            CarryOver(k);

            if (!ScanPatternsReverse(k, TargetBound)) {
                break;
            }

            // Before boarding: arrive at the same stop a change time earlier, or walk from a nearby one
            Arrays.fill(Marked, false);
            for (int p = 0; p < StopCount; p++) {
                if (!NewMarked[p]) {
                    continue;
                }
                int T = TransitArrival[k][p];
                RelaxReverse(k, p, T - Settings.MinChangeTime, SAME_STOP, p, TargetBound);
                int[] Targets = Tt.FootpathTargets[p];
                int[] Seconds = Tt.FootpathSeconds[p];
                for (int i = 0; i < Targets.length; i++) {
                    RelaxReverse(k, Targets[i], T - Seconds[i], FOOTPATH, p, TargetBound);
                }
            }

            // Start
            int BestLeave = NEG_INF;
            RaptorRouter.Access BestAccess = null;
            for (RaptorRouter.Access Ac : Access) {
                int T = TransitArrival[k][Ac.Stop];
                if (T > NEG_INF && T - Ac.Seconds > BestLeave) {
                    BestLeave = T - Ac.Seconds;
                    BestAccess = Ac;
                }
            }
            if (BestAccess != null && BestLeave > TargetBound) {
                TargetBound = BestLeave;
                Result.add(ReconstructReverse(k, BestAccess, Egress, From, To));
            }
        }

        return Result;
    }

    private void RelaxReverse(int k, int Stop, int T, byte Kind, int FromStop, int TargetBound) {
        if (T > BestReady[Stop] && T > TargetBound) {
            ReadyTime[k][Stop] = T;
            ReadyKind[k][Stop] = Kind;
            ReadyFrom[k][Stop] = FromStop;
            ReadyFromRound[k][Stop] = k;
            BestReady[Stop] = T;
            Marked[Stop] = true;
        }
    }

    private boolean ScanPatternsReverse(int k, int TargetBound) {
        // Patterns serving the stops improved in the previous round, from the latest such stop
        int Touched = 0;
        for (int p = 0; p < StopCount; p++) {
            if (!Marked[p]) {
                continue;
            }
            int[] Sp = Tt.StopPatterns[p];
            for (int j = 0; j < Sp.length; j += 2) {
                int Pat = Sp[j];
                int Pos = Sp[j + 1];
                if (PatternStart[Pat] < 0) {
                    TouchedPatterns[Touched++] = Pat;
                    PatternStart[Pat] = Pos;
                } else if (Pos > PatternStart[Pat]) {
                    PatternStart[Pat] = Pos;
                }
            }
        }

        boolean Improved = false;
        int[] Ready = ReadyTime[k - 1];
        for (int t = 0; t < Touched; t++) {
            int Pat = TouchedPatterns[t];
            int End = PatternStart[Pat];
            PatternStart[Pat] = -1;

            Timetable.Pattern P = Tt.Patterns[Pat];
            int[] Stops = P.Stops;
            Timetable.Trip Current = null;
            int Alight = -1;
            int Candidates = 0;
            for (int i = End; i >= 0; i--) {
                int p = Stops[i];
                if (Current != null && Current.Departure[i] >= INF) {
                    // The bus has already passed this stop (live position), it can't be boarded
                    // here or before. Unlike in the forward search the latest bus at the stop
                    // getting off isn't the best for every earlier stop: choose again from the
                    // buses that can still be boarded here.
                    Current = null;
                    int BestDep = NEG_INF;
                    for (Timetable.Trip T : P.Trips) {
                        int D = T.Departure[i];
                        if (D >= INF || D <= BestDep) {
                            continue;
                        }
                        for (int c = 0; c < Candidates; c++) {
                            if (T.Arrival[CandidatePosition[c]] <= CandidateReady[c]) {
                                BestDep = D;
                                Current = T;
                                Alight = CandidatePosition[c];
                                break;
                            }
                        }
                    }
                }
                if (Current != null) {
                    int D = Current.Departure[i];
                    if (D < INF && D > BestTransit[p] && D > TargetBound) {
                        SetTransit(k, p, D, Current, i, Alight);
                        Improved = true;
                    }
                }
                if (i == 0) {
                    break;
                }
                // Can a later bus be used, getting off here?
                int R = Ready[p];
                if (R > NEG_INF) {
                    CandidatePosition[Candidates] = i;
                    CandidateReady[Candidates] = R;
                    Candidates++;
                    if (Current == null || R >= Current.Arrival[i]) {
                        Timetable.Trip Later = LatestTrip(P, i, R);
                        if (Later != null && (Current == null || Later.Arrival[i] > Current.Arrival[i])) {
                            Current = Later;
                            Alight = i;
                        }
                    }
                }
            }
        }
        return Improved;
    }

    // The trip arriving at Position latest, but not after Ready (and not at a stop it has passed)
    private static Timetable.Trip LatestTrip(Timetable.Pattern P, int Position, int Ready) {
        Timetable.Trip Best = null;
        int BestArr = NEG_INF;
        for (Timetable.Trip T : P.Trips) {
            int A = T.Arrival[Position];
            if (A <= Ready && A > BestArr && Position >= T.FirstOpenPosition) {
                BestArr = A;
                Best = T;
            }
        }
        return Best;
    }

    private Journey ReconstructReverse(int Round, RaptorRouter.Access Access, List<RaptorRouter.Access> Egress, Place From, Place To) {
        List<Journey.Leg> Legs = new ArrayList<>();
        int Stop = Access.Stop;
        int k = Round;

        int Leave = TransitArrival[k][Stop];
        if (Access.Seconds > 0 || From.Type == Place.Kind.POINT) {
            // Arrive at the stop just in time
            Legs.add(Journey.Leg.Walk(Access.PlaceStop, Stop, Leave - Access.Seconds, Leave, Access.Meters));
        }

        while (true) {
            Timetable.Trip Trip = TransitTrip[k][Stop];
            int Board = TransitBoard[k][Stop];
            int Alight = TransitAlight[k][Stop];
            int Arrival = Trip.Arrival[Alight];
            Legs.add(Journey.Leg.Ride(Trip, Board, Alight, Trip.Departure[Board], Arrival, false));

            int AlightStop = Tt.Patterns[Trip.PatternIndex].Stops[Alight];
            int r = k - 1;
            byte Kind = ReadyKind[r][AlightStop];
            if (Kind == EGRESS) {
                RaptorRouter.Access Eg = Egress.get(ReadyFrom[r][AlightStop]);
                if (Eg.Seconds > 0 || To.Type == Place.Kind.POINT) {
                    Legs.add(Journey.Leg.Walk(AlightStop, Eg.PlaceStop, Arrival, Arrival + Eg.Seconds, Eg.Meters));
                }
                break;
            }

            int NextStop = ReadyFrom[r][AlightStop];
            int NextRound = ReadyFromRound[r][AlightStop];
            if (Kind == FOOTPATH) {
                int Index = Tt.FootpathIndex(AlightStop, NextStop);
                Legs.add(Journey.Leg.Walk(AlightStop, NextStop, Arrival, Arrival + Tt.FootpathSeconds[AlightStop][Index], Tt.FootpathMeters[AlightStop][Index]));
            } else if (Kind != SAME_STOP) {
                throw new IllegalStateException("Broken label at stop " + Tt.StopId(AlightStop));
            }
            Stop = NextStop;
            k = NextRound;
        }

        return new Journey(From, To, Legs);
    }

    private Journey Reconstruct(int Round, RaptorRouter.Access Egress, List<RaptorRouter.Access> Access, OnBoardStart OnBoard, Place From, Place To) {
        List<Journey.Leg> Legs = new ArrayList<>();
        int Stop = Egress.Stop;
        int k = Round;

        int AtStop = TransitArrival[k][Stop];
        if (Egress.Seconds > 0 || To.Type == Place.Kind.POINT) {
            Legs.add(Journey.Leg.Walk(Stop, Egress.PlaceStop, AtStop, AtStop + Egress.Seconds, Egress.Meters));
        }

        while (true) {
            Timetable.Trip Trip = TransitTrip[k][Stop];
            int Board = TransitBoard[k][Stop];
            int Alight = TransitAlight[k][Stop];
            boolean IsOnBoard = OnBoard != null && k == 1;
            int Start = IsOnBoard ? OnBoard.Now : Trip.Departure[Board];
            Legs.add(Journey.Leg.Ride(Trip, Board, Alight, Start, Trip.Arrival[Alight], IsOnBoard));
            if (IsOnBoard) {
                break;
            }

            int BoardStop = Tt.Patterns[Trip.PatternIndex].Stops[Board];
            int r = k - 1;
            byte Kind = ReadyKind[r][BoardStop];
            if (Kind == ACCESS) {
                RaptorRouter.Access Ac = Access.get(ReadyFrom[r][BoardStop]);
                if (Ac.Seconds > 0 || From.Type == Place.Kind.POINT) {
                    // Leave as late as possible
                    Legs.add(Journey.Leg.Walk(Ac.PlaceStop, BoardStop, Start - Ac.Seconds, Start, Ac.Meters));
                }
                break;
            }

            int FromStop = ReadyFrom[r][BoardStop];
            int FromRound = ReadyFromRound[r][BoardStop];
            if (Kind == FOOTPATH) {
                int WalkStart = TransitArrival[FromRound][FromStop];
                Legs.add(Journey.Leg.Walk(FromStop, BoardStop, WalkStart, ReadyTime[r][BoardStop], Tt.FootpathMeters(FromStop, BoardStop)));
            } else if (Kind != SAME_STOP) {
                throw new IllegalStateException("Broken label at stop " + Tt.StopId(BoardStop));
            }
            Stop = FromStop;
            k = FromRound;
        }

        Collections.reverse(Legs);
        return new Journey(From, To, Legs);
    }
}
