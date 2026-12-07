package hu.krisz768.bettertuke.RoutePlanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.transit.realtime.GtfsRealtime;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

// A small made-up network (stops on a north-south line, 0.01° ≈ 1.1 km apart):
//
//   A ── B ── C ·F ── D ── E
//
//   L1: A 08:00 → B 08:05 → C 08:10, every 10 minutes 08:00–08:30
//   L2: C 08:15 → D 08:25, every 10 minutes 08:15–08:35
//   L3: F 08:14 → E 08:30 and 08:44 → 09:00 (F is 145 m from C: change by walking)
//   L4: A 08:01 → B 08:10 → C 08:25 → D 08:40, slow but direct
public class JourneyPlannerTest {
    private static final String BASE = "20261116";
    private static final String PREVIOUS = "20261115";

    private static int T(int Hour, int Minute) {
        return Hour * 3600 + Minute * 60;
    }

    private static final class Net {
        final Timetable Tt;
        final int A, B, C, D, E, F;

        Net(Timetable Tt) {
            this.Tt = Tt;
            A = Tt.StopIndex("A");
            B = Tt.StopIndex("B");
            C = Tt.StopIndex("C");
            D = Tt.StopIndex("D");
            E = Tt.StopIndex("E");
            F = Tt.StopIndex("F");
        }

        Place Stop(int Index) {
            return Place.OfStops(Tt.StopId(Index), Index);
        }
    }

    private static void Trip(TimetableBuilder Builder, String Id, String Line, String Date, String[] Stops, int... Times) {
        int[] Seq = new int[Stops.length];
        for (int i = 0; i < Stops.length; i++) {
            // GTFS sequences have gaps, the planner must not assume 1, 2, 3...
            Seq[i] = i * 2 + 1;
        }
        Builder.AddTrip(Id, Line, Line, "to " + Stops[Stops.length - 1], Date, Stops, Times, Times, Seq);
    }

    private static Net Build(PlannerSettings Settings) {
        TimetableBuilder Builder = new TimetableBuilder(BASE);
        Builder.AddStop("A", "1", "A", "", 46.00, 18.00);
        Builder.AddStop("B", "2", "B", "", 46.01, 18.00);
        Builder.AddStop("C", "3", "C", "", 46.02, 18.00);
        Builder.AddStop("F", "6", "F", "", 46.0213, 18.00);
        Builder.AddStop("D", "4", "D", "", 46.03, 18.00);
        Builder.AddStop("E", "5", "E", "", 46.04, 18.00);

        for (int M = 0; M <= 30; M += 10) {
            Trip(Builder, String.format("L1_08%02d", M), "1", BASE, new String[]{"A", "B", "C"}, T(8, M), T(8, M + 5), T(8, M + 10));
        }
        for (int M = 15; M <= 35; M += 10) {
            Trip(Builder, String.format("L2_08%02d", M), "2", BASE, new String[]{"C", "D"}, T(8, M), T(8, M + 10));
        }
        Trip(Builder, "L3_0814", "3", BASE, new String[]{"F", "E"}, T(8, 14), T(8, 30));
        Trip(Builder, "L3_0844", "3", BASE, new String[]{"F", "E"}, T(8, 44), T(9, 0));
        Trip(Builder, "L4_0801", "4", BASE, new String[]{"A", "B", "C", "D"}, T(8, 1), T(8, 10), T(8, 25), T(8, 40));
        // Previous service day, after midnight
        Trip(Builder, "N1_2430", "N1", PREVIOUS, new String[]{"A", "B", "C"}, T(24, 30), T(24, 45), T(25, 0));
        return new Net(Builder.Build(Settings));
    }

    private static List<Journey> Plan(Net N, PlannerSettings Settings, Timetable Tt, Place From, Place To, int Time) {
        JourneyPlanner.Result Res = new JourneyPlanner(Tt, Settings).Plan(From, To, Time);
        assertNull(Res.Error);
        return Res.Journeys;
    }

    private static Journey Fastest(List<Journey> Journeys) {
        Journey Best = null;
        for (Journey J : Journeys) {
            if (Best == null || J.ArrivalTime() < Best.ArrivalTime()) {
                Best = J;
            }
        }
        assertNotNull(Best);
        return Best;
    }

    private static List<String> TripIds(Journey J) {
        List<String> Ids = new ArrayList<>();
        for (Journey.Leg L : J.Legs) {
            if (L.Type == Journey.Leg.Kind.RIDE) {
                Ids.add(L.Trip.TripId);
            }
        }
        return Ids;
    }

    private static RealtimeData.TripState Live(RealtimeData Rt, String TripId, Integer Delay, int Sequence, boolean StoppedAt) {
        RealtimeData.TripState S = Rt.Put(new RealtimeData.TripState(TripId));
        S.StartDate = BASE;
        S.Delay = Delay;
        S.CurrentStopSequence = Sequence;
        S.StoppedAt = StoppedAt;
        return S;
    }

    @Test
    public void DirectRide() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        List<Journey> Js = Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.C), T(7, 58));

        Journey First = Js.get(0);
        assertEquals(T(8, 0), First.DepartureTime());
        assertEquals(T(8, 10), First.ArrivalTime());
        assertEquals(1, First.Rides());
        assertEquals(List.of("L1_0800"), TripIds(First));
    }

    @Test
    public void NextOptionsInDepartureOrderWithoutDominatedOnes() {
        PlannerSettings S = new PlannerSettings();
        S.MaxOptions = 3;
        Net N = Build(S);
        List<Journey> Js = Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.C), T(7, 58));

        // L4 08:01 → 08:25 is left out: L1 08:10 leaves later and arrives earlier
        assertEquals(3, Js.size());
        assertEquals(T(8, 0), Js.get(0).DepartureTime());
        assertEquals(T(8, 10), Js.get(1).DepartureTime());
        assertEquals(T(8, 20), Js.get(2).DepartureTime());
    }

    @Test
    public void TransferAndFewerTransfersOption() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        List<Journey> Js = Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.D), T(7, 58));

        Journey First = Js.get(0);
        assertEquals(List.of("L1_0800", "L2_0815"), TripIds(First));
        assertEquals(T(8, 25), First.ArrivalTime());
        assertEquals(1, First.Transfers());

        boolean HasDirect = false;
        for (Journey J : Js) {
            if (TripIds(J).equals(List.of("L4_0801"))) {
                HasDirect = true;
                assertEquals(T(8, 40), J.ArrivalTime());
            }
        }
        assertTrue("the slower direct bus is an option too", HasDirect);
    }

    @Test
    public void FastestOptionKeptWhenTrimming() {
        PlannerSettings S = new PlannerSettings();
        S.MaxOptions = 1;
        Net N = Build(S);
        // First by departure: L4 at 08:01 → 08:40; the fastest leaves at 08:06 → 08:28 (see below)
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(7, 59)));
        Live(Rt, "L1_0800", 360, 1, true);
        Live(Rt, "L2_0815", 180, 1, true);
        List<Journey> Js = Plan(N, S, N.Tt.WithRealtime(Rt), N.Stop(N.A), N.Stop(N.D), T(7, 59));
        assertEquals(1, Js.size());
        assertEquals(T(8, 28), Js.get(0).ArrivalTime());
    }

    @Test
    public void ChangeTimeRespected() {
        PlannerSettings S = new PlannerSettings();
        S.MinChangeTime = 6 * 60;
        Net N = Build(S);
        List<Journey> Js = Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.D), T(7, 58));

        // 08:10 at C + 6 minutes: the 08:15 is missed, the 08:25 gets there at 08:35
        assertEquals(T(8, 35), Fastest(Js).ArrivalTime());
    }

    @Test
    public void WalkingTransferToNearbyStop() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        Journey J = Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.E), T(7, 58)).get(0);

        assertEquals(3, J.Legs.size());
        assertEquals(Journey.Leg.Kind.WALK, J.Legs.get(1).Type);
        assertEquals(N.C, J.Legs.get(1).FromStop);
        assertEquals(N.F, J.Legs.get(1).ToStop);
        assertEquals(List.of("L1_0800", "L3_0814"), TripIds(J));
        assertEquals(T(8, 30), J.ArrivalTime());
    }

    @Test
    public void LiveDelayBreaksConnection() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);

        // By the timetable: B 08:05 → C 08:10, change to the 08:15
        assertEquals(T(8, 25), Fastest(Plan(N, S, N.Tt, N.Stop(N.B), N.Stop(N.D), T(8, 4))).ArrivalTime());

        // 6 minutes late, has left A (heading to B): C at 08:16, the 08:15 is gone
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 4)));
        Live(Rt, "L1_0800", 360, 1, false);
        Timetable LiveTt = N.Tt.WithRealtime(Rt);
        Journey J = Fastest(Plan(N, S, LiveTt, N.Stop(N.B), N.Stop(N.D), T(8, 4)));
        assertEquals(T(8, 35), J.ArrivalTime());
        assertFalse(TripIds(J).contains("L2_0815"));
    }

    @Test
    public void LiveDelayMakesConnection() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);

        // Both late: L1 leaves A at 08:06 (C 08:16), L2 waits at C until 08:18
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(7, 59)));
        Live(Rt, "L1_0800", 360, 1, true);
        Live(Rt, "L2_0815", 180, 1, true);
        Timetable LiveTt = N.Tt.WithRealtime(Rt);

        // (the first option by departure is L4 at 08:01, slower)
        Journey J = Fastest(Plan(N, S, LiveTt, N.Stop(N.A), N.Stop(N.D), T(7, 59)));
        assertEquals(List.of("L1_0800", "L2_0815"), TripIds(J));
        assertEquals(T(8, 6), J.DepartureTime());
        assertEquals(T(8, 28), J.ArrivalTime());
    }

    @Test
    public void PassedStopIsNotBoardable() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);

        // The 08:00 is already at B: from A the next one is the 08:10
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 5)));
        Live(Rt, "L1_0800", 0, 3, true);
        Journey J = Plan(N, S, N.Tt.WithRealtime(Rt), N.Stop(N.A), N.Stop(N.C), T(7, 59)).get(0);
        assertEquals(List.of("L1_0810"), TripIds(J));
    }

    @Test
    public void StaleDelayIsCorrectedByPosition() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);

        // Reported on time, but at 08:09 it has left A and is still heading to B (due 08:05): at
        // least 4 minutes late
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 9)));
        Live(Rt, "L1_0800", 0, 1, false);
        Timetable LiveTt = N.Tt.WithRealtime(Rt);
        Timetable.Trip Trip = LiveTt.FindTrips("L1_0800").get(0);
        assertEquals(240, Trip.Delay);
        assertEquals(T(8, 9), Trip.GetDeparture(1));
        assertEquals(Timetable.INF, Trip.GetDeparture(0));
    }

    @Test
    public void InTransitMeansTheStopWasLeft() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // Tüke: not STOPPED_AT with the sequence of B = the bus has left B, heading to C
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 6)));
        Live(Rt, "L1_0800", 0, 3, false);
        Timetable.Trip Trip = N.Tt.WithRealtime(Rt).FindTrips("L1_0800").get(0);
        assertEquals(2, Trip.FirstOpenPosition);
        assertEquals(Timetable.INF, Trip.GetDeparture(1));

        Journey J = Plan(N, S, N.Tt.WithRealtime(Rt), Place.OnBoard("bus", "L1_0800", null), N.Stop(N.D), T(8, 6)).get(0);
        // The next stop (the first to get off at) is C, not B
        assertEquals(2, J.Legs.get(0).AlightPosition);
        assertEquals(1, J.Legs.get(0).BoardPosition);
    }

    @Test
    public void BusFasterThanWalkingNoWalkOnlyOption() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // A → B: 19 minutes walking (08:17), the 08:00 bus is there at 08:05
        for (Journey J : Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.B), T(7, 58))) {
            assertTrue(J.Rides() > 0);
        }
    }

    // ---- Continuations (one bus running two trips one after the other) ----

    //   L5: A 09:00 → B 09:05 → C 09:10, the bus goes on as L6 at 09:10: C → D 09:20
    //   L6: C 09:30 → D 09:40 too
    private static Net BuildContinuation(PlannerSettings Settings, boolean WithContinuation) {
        TimetableBuilder Builder = new TimetableBuilder(BASE);
        Builder.AddStop("A", "1", "A", "", 46.00, 18.00);
        Builder.AddStop("B", "2", "B", "", 46.01, 18.00);
        Builder.AddStop("C", "3", "C", "", 46.02, 18.00);
        Builder.AddStop("F", "6", "F", "", 46.0213, 18.00);
        Builder.AddStop("D", "4", "D", "", 46.03, 18.00);
        Builder.AddStop("E", "5", "E", "", 46.04, 18.00);
        Trip(Builder, "L5_0900", "5", BASE, new String[]{"A", "B", "C"}, T(9, 0), T(9, 5), T(9, 10));
        Trip(Builder, "L6_0910", "6", BASE, new String[]{"C", "D"}, T(9, 10), T(9, 20));
        Trip(Builder, "L6_0930", "6", BASE, new String[]{"C", "D"}, T(9, 30), T(9, 40));
        if (WithContinuation) {
            assertTrue(Builder.AddContinuation(BASE, "5", "A", T(9, 0), "6", "C", T(9, 10)));
            // Not the same bus: 20 minutes later
            assertFalse(Builder.AddContinuation(BASE, "5", "A", T(9, 0), "6", "C", T(9, 30)));
        }
        return new Net(Builder.Build(Settings));
    }

    @Test
    public void ContinuationIsOneRideWithoutChangeTime() {
        PlannerSettings S = new PlannerSettings();
        Net N = BuildContinuation(S, true);
        Journey J = Fastest(Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.D), T(8, 58)));
        assertEquals(T(9, 20), J.ArrivalTime());
        assertEquals(1, J.Rides());
        assertEquals(0, J.Transfers());

        List<Journey.Leg> Shown = J.DisplayLegs();
        assertEquals(2, Shown.size());
        assertEquals("L5_0900", Shown.get(0).Trip.TripId);
        assertEquals(0, Shown.get(0).BoardPosition);
        assertEquals(2, Shown.get(0).AlightPosition);
        assertFalse(Shown.get(0).Continued);
        assertEquals("L6_0910", Shown.get(1).Trip.TripId);
        assertEquals(0, Shown.get(1).BoardPosition);
        assertEquals(1, Shown.get(1).AlightPosition);
        assertTrue(Shown.get(1).Continued);
    }

    @Test
    public void WithoutContinuationTheChangeTakesTime() {
        PlannerSettings S = new PlannerSettings();
        Net N = BuildContinuation(S, false);
        // 09:10 at C + 1 minute: the 09:10 is gone, the next one is at 09:30
        assertEquals(T(9, 40), Fastest(Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.D), T(8, 58))).ArrivalTime());
    }

    @Test
    public void ContinuationRunsStayUsableAlone() {
        PlannerSettings S = new PlannerSettings();
        Net N = BuildContinuation(S, true);
        // Off before the junction / on after it: shown as the run itself
        Journey ToC = Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.C), T(8, 58)).get(0);
        assertEquals(T(9, 10), ToC.ArrivalTime());
        assertEquals("L5_0900", ToC.DisplayLegs().get(0).Trip.TripId);
        Journey FromC = Plan(N, S, N.Tt, N.Stop(N.C), N.Stop(N.D), T(9, 5)).get(0);
        assertEquals(T(9, 20), FromC.ArrivalTime());
        assertEquals("L6_0910", FromC.DisplayLegs().get(0).Trip.TripId);
    }

    @Test
    public void OnBoardStaysOnTheContinuingBus() {
        PlannerSettings S = new PlannerSettings();
        Net N = BuildContinuation(S, true);
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(9, 5)));
        Live(Rt, "L5_0900", 0, 3, true);
        Journey J = Fastest(Plan(N, S, N.Tt.WithRealtime(Rt), Place.OnBoard("bus", "L5_0900", null), N.Stop(N.D), T(9, 5)));
        assertEquals(T(9, 20), J.ArrivalTime());
        List<Journey.Leg> Shown = J.DisplayLegs();
        assertTrue(Shown.get(0).OnBoard);
        assertTrue(Shown.get(1).Continued);
    }

    @Test
    public void LateFirstRunDelaysTheContinuation() {
        PlannerSettings S = new PlannerSettings();
        Net N = BuildContinuation(S, true);
        // L5 is 5 minutes late (at C 09:15): the bus leaves as L6 at 09:15, not 09:10
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 59)));
        Live(Rt, "L5_0900", 300, 1, true);
        Journey J = Fastest(Plan(N, S, N.Tt.WithRealtime(Rt), N.Stop(N.A), N.Stop(N.D), T(8, 59)));
        assertEquals(T(9, 25), J.ArrivalTime());
        assertEquals(0, J.Transfers());
    }

    @Test
    public void PointToPoint() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // ~300 m south of A, ~200 m east of C
        Place From = Place.OfPoint("home", 45.9973, 18.00);
        Place To = Place.OfPoint("work", 46.02, 18.0026);
        Journey J = Plan(N, S, N.Tt, From, To, T(7, 50)).get(0);

        assertEquals(3, J.Legs.size());
        Journey.Leg Walk1 = J.Legs.get(0);
        Journey.Leg Walk2 = J.Legs.get(2);
        assertEquals(Journey.Leg.Kind.WALK, Walk1.Type);
        assertEquals(-1, Walk1.FromStop);
        assertEquals(N.A, Walk1.ToStop);
        assertEquals(List.of("L1_0800"), TripIds(J));
        assertEquals(N.C, Walk2.FromStop);
        assertEquals(-1, Walk2.ToStop);
        // Leaves home just in time for the 08:00
        assertEquals(T(8, 0), Walk1.EndTime);
        assertEquals(T(8, 0) - S.WalkSeconds(Walk1.Meters), J.DepartureTime(), 1);
        assertEquals(T(8, 10) + Walk2.EndTime - Walk2.StartTime, J.ArrivalTime());
    }

    @Test
    public void PointToStopAndStopToPoint() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        Place Home = Place.OfPoint("home", 45.9973, 18.00);

        Journey There = Plan(N, S, N.Tt, Home, N.Stop(N.E), T(7, 50)).get(0);
        assertEquals(List.of("L1_0800", "L3_0814"), TripIds(There));
        assertEquals(-1, There.Legs.get(0).FromStop);

        Place Work = Place.OfPoint("work", 46.02, 18.0026);
        Journey Back = Plan(N, S, N.Tt, N.Stop(N.A), Work, T(7, 50)).get(0);
        assertEquals(List.of("L1_0800"), TripIds(Back));
        Journey.Leg Last = Back.Legs.get(Back.Legs.size() - 1);
        assertEquals(Journey.Leg.Kind.WALK, Last.Type);
        assertEquals(-1, Last.ToStop);
    }

    @Test
    public void NoStopNearPointUsesNearestOnes() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // 1.5 km west of A: further than MaxAccessWalk, but A is still the nearest stop
        Place Far = Place.OfPoint("far", 46.00, 17.9806);
        Journey J = Plan(N, S, N.Tt, Far, N.Stop(N.C), T(7, 30)).get(0);
        assertEquals(N.A, J.Legs.get(0).ToStop);
    }

    @Test
    public void OnBoardWithLivePosition() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 5)));
        Live(Rt, "L1_0800", 0, 3, true);
        Timetable LiveTt = N.Tt.WithRealtime(Rt);

        Journey J = Plan(N, S, LiveTt, Place.OnBoard("bus", "L1_0800", BASE), N.Stop(N.D), T(8, 5)).get(0);
        Journey.Leg First = J.Legs.get(0);
        assertTrue(First.OnBoard);
        assertEquals(T(8, 5), First.StartTime);
        // Sitting on it at B: gets off at C, not before
        assertEquals(1, First.BoardPosition);
        assertEquals(2, First.AlightPosition);
        assertEquals(List.of("L1_0800", "L2_0815"), TripIds(J));
        assertEquals(T(8, 25), J.ArrivalTime());
    }

    @Test
    public void OnBoardLateBusUsesLiveTimes() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // 6 minutes late, has left A (heading to B): C at 08:16, the 08:15 to D is missed
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 9)));
        Live(Rt, "L1_0800", 360, 1, false);

        List<Journey> Js = Plan(N, S, N.Tt.WithRealtime(Rt), Place.OnBoard("bus", "L1_0800", null), N.Stop(N.D), T(8, 9));
        Journey J = Fastest(Js);
        // Has left A: B is the first stop to get off at
        assertEquals(0, J.Legs.get(0).BoardPosition);
        assertEquals(List.of("L1_0800", "L2_0825"), TripIds(J));
        assertEquals(T(8, 35), J.ArrivalTime());
    }

    @Test
    public void OnBoardWithoutLiveData() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // By the timetable the 08:00 has left B at 08:06, the next stop is C
        Journey J = Plan(N, S, N.Tt, Place.OnBoard("bus", "L1_0800", null), N.Stop(N.D), T(8, 6)).get(0);
        assertEquals(2, J.Legs.get(0).AlightPosition);
        assertEquals(T(8, 25), J.ArrivalTime());
    }

    @Test
    public void OnBoardFinishedTripIsAnError() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        JourneyPlanner.Result Res = new JourneyPlanner(N.Tt, S).Plan(Place.OnBoard("bus", "L1_0800", null), N.Stop(N.D), T(9, 0));
        assertNotNull(Res.Error);
    }

    @Test
    public void TripOfPreviousDayAfterMidnight() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        Journey J = Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.C), T(0, 20)).get(0);
        assertEquals(List.of("N1_2430"), TripIds(J));
        assertEquals(T(0, 30), J.DepartureTime());
        assertEquals(T(1, 0), J.ArrivalTime());
    }

    @Test
    public void WalkOnlyWhenNoBus() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // A → B is 1.1 km (1.45 km walking), no bus at 23:00
        List<Journey> Js = Plan(N, S, N.Tt, N.Stop(N.A), N.Stop(N.B), T(23, 0));
        assertEquals(1, Js.size());
        assertEquals(0, Js.get(0).Rides());
        assertEquals(T(23, 0) + S.WalkSeconds(Js.get(0).WalkMeters()), Js.get(0).ArrivalTime(), 1);
    }

    @Test
    public void PlatformsOfSamePlaceAreOnePlace() {
        PlannerSettings S = new PlannerSettings();
        TimetableBuilder Builder = new TimetableBuilder(BASE);
        Builder.AddStop("X1", "9", "X", "north", 46.00, 18.00);
        Builder.AddStop("X2", "9", "X", "south", 46.0004, 18.00);
        Builder.AddStop("Y", "8", "Y", "", 46.02, 18.00);
        Trip(Builder, "T1", "1", BASE, new String[]{"X2", "Y"}, T(8, 0), T(8, 10));
        Timetable Tt = Builder.Build(S);

        Place X = Place.OfStops("X", Tt.StopsOfCode("9"));
        Journey J = new JourneyPlanner(Tt, S).Plan(X, Place.OfStops("Y", Tt.StopIndex("Y")), T(7, 59)).Journeys.get(0);
        // Boards at the other platform without a walk leg: the place is both
        assertEquals(1, J.Legs.size());
        assertEquals(T(8, 0), J.DepartureTime());
    }

    private static List<Journey> PlanArriveBy(PlannerSettings Settings, Timetable Tt, Place From, Place To, int Time) {
        JourneyPlanner.Result Res = new JourneyPlanner(Tt, Settings).PlanArriveBy(From, To, Time);
        assertNull(Res.Error);
        return Res.Journeys;
    }

    private static Journey Last(List<Journey> Journeys) {
        assertFalse(Journeys.isEmpty());
        return Journeys.get(Journeys.size() - 1);
    }

    @Test
    public void ArriveByLeavesAsLateAsPossible() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // By 08:30 at D: the 08:10 + 08:25 arrives at 08:35, too late; L4 at 08:40 too
        List<Journey> Js = PlanArriveBy(S, N.Tt, N.Stop(N.A), N.Stop(N.D), T(8, 30));
        Journey J = Last(Js);
        assertEquals(List.of("L1_0800", "L2_0815"), TripIds(J));
        assertEquals(T(8, 0), J.DepartureTime());
        assertEquals(T(8, 25), J.ArrivalTime());
        for (Journey Other : Js) {
            assertTrue(Other.ArrivalTime() <= T(8, 30));
        }
    }

    @Test
    public void ArriveByOptionsInDepartureOrder() {
        PlannerSettings S = new PlannerSettings();
        S.MaxOptions = 3;
        Net N = Build(S);
        // By 08:40 at C: L1 08:30 (→08:40), 08:20, 08:10; L4 08:01 → 08:25 is dominated
        List<Journey> Js = PlanArriveBy(S, N.Tt, N.Stop(N.A), N.Stop(N.C), T(8, 40));
        assertEquals(3, Js.size());
        assertEquals(T(8, 10), Js.get(0).DepartureTime());
        assertEquals(T(8, 20), Js.get(1).DepartureTime());
        assertEquals(T(8, 30), Js.get(2).DepartureTime());
    }

    @Test
    public void ArriveByWithWalkingTransferAndPoints() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        Place Home = Place.OfPoint("home", 45.9973, 18.00);
        Journey J = Last(PlanArriveBy(S, N.Tt, Home, N.Stop(N.E), T(8, 35)));
        assertEquals(List.of("L1_0800", "L3_0814"), TripIds(J));
        assertEquals(Journey.Leg.Kind.WALK, J.Legs.get(0).Type);
        assertEquals(Journey.Leg.Kind.WALK, J.Legs.get(2).Type);
        assertEquals(N.C, J.Legs.get(2).FromStop);
        assertEquals(N.F, J.Legs.get(2).ToStop);
        // Leaves home just in time for the 08:00
        assertEquals(T(8, 0), J.Legs.get(0).EndTime);
        assertEquals(T(8, 30), J.ArrivalTime());
    }

    @Test
    public void ArriveByUsesLiveDelays() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        // L2 08:25 is 8 minutes late: arrives at D at 08:43, not by 08:40
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 0)));
        Live(Rt, "L2_0825", 480, 1, true);
        List<Journey> Js = PlanArriveBy(S, N.Tt.WithRealtime(Rt), N.Stop(N.A), N.Stop(N.D), T(8, 40));
        for (Journey Other : Js) {
            assertFalse(TripIds(Other).contains("L2_0825"));
        }
        // By the timetable L1 08:10 + L2 08:25 would be the latest; with the delay: L1 08:10 to
        // C, then the slow L4 from there (08:25 → 08:40)
        Journey J = Last(Js);
        assertEquals(List.of("L1_0810", "L4_0801"), TripIds(J));
        assertEquals(T(8, 10), J.DepartureTime());
        assertEquals(T(8, 40), J.ArrivalTime());

        Journey Plain = Last(PlanArriveBy(S, N.Tt, N.Stop(N.A), N.Stop(N.D), T(8, 40)));
        assertEquals(List.of("L1_0810", "L2_0825"), TripIds(Plain));
    }

    @Test
    public void ArriveByFallsBackWhenLatestBusHasPassedTheStart() {
        PlannerSettings S = new PlannerSettings();
        // Direct buses only (with a change L4 08:01 → B, then the 08:10 is even later)
        S.MaxTransfers = 0;
        Net N = Build(S);
        // The 08:10 is at B already: it gets to C by 08:22, but it can't be boarded at A anymore.
        // From A the latest one is the 08:00 (only the reverse search can miss this).
        RealtimeData Rt = new RealtimeData(N.Tt.ToEpoch(T(8, 15)));
        Live(Rt, "L1_0810", 0, 3, true);
        Journey J = Last(PlanArriveBy(S, N.Tt.WithRealtime(Rt), N.Stop(N.A), N.Stop(N.C), T(8, 22)));
        assertEquals(List.of("L1_0800"), TripIds(J));
    }

    @Test
    public void ArriveByFromBusIsAnError() {
        PlannerSettings S = new PlannerSettings();
        Net N = Build(S);
        assertNotNull(new JourneyPlanner(N.Tt, S).PlanArriveBy(Place.OnBoard("bus", "L1_0800", null), N.Stop(N.D), T(9, 0)).Error);
    }

    @Test
    public void RealtimeFromFeeds() {
        GtfsRealtime.FeedMessage Positions = GtfsRealtime.FeedMessage.newBuilder()
                .setHeader(GtfsRealtime.FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(1794735948L))
                .addEntity(GtfsRealtime.FeedEntity.newBuilder().setId("1").setVehicle(GtfsRealtime.VehiclePosition.newBuilder()
                        .setTrip(GtfsRealtime.TripDescriptor.newBuilder().setTripId("536_1314_104000_V").setStartDate("20261115").setRouteId("1"))
                        .setPosition(GtfsRealtime.Position.newBuilder().setLatitude(46.068527f).setLongitude(18.206793f))
                        .setCurrentStopSequence(6)
                        .setCurrentStatus(GtfsRealtime.VehiclePosition.VehicleStopStatus.STOPPED_AT)
                        .setStopId("SP15303")
                        .setVehicle(GtfsRealtime.VehicleDescriptor.newBuilder().setId("185").setLicensePlate("MOS-218#VOLVO 7900A#Csuklós-Alacsony"))))
                .build();
        GtfsRealtime.FeedMessage Updates = GtfsRealtime.FeedMessage.newBuilder()
                .setHeader(GtfsRealtime.FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(1794735940L))
                .addEntity(GtfsRealtime.FeedEntity.newBuilder().setId("1").setTripUpdate(GtfsRealtime.TripUpdate.newBuilder()
                        .setTrip(GtfsRealtime.TripDescriptor.newBuilder().setTripId("536_1314_104000_V").setStartDate("20261115"))
                        .setDelay(87)))
                .build();

        RealtimeData Rt = RealtimeData.FromFeeds(Positions, Updates);
        assertEquals(1794735948L, Rt.FeedTime);
        RealtimeData.TripState S = Rt.Get("536_1314_104000_V");
        assertNotNull(S);
        assertEquals("20261115", S.StartDate);
        assertEquals(Integer.valueOf(87), S.Delay);
        assertEquals(6, S.CurrentStopSequence);
        assertTrue(S.StoppedAt);
        assertEquals("MOS218", S.PlateNumber());
        assertEquals(1, Rt.GetTrips().size());
    }
}
