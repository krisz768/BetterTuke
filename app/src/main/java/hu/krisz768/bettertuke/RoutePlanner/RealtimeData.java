package hu.krisz768.bettertuke.RoutePlanner;

import com.google.transit.realtime.GtfsRealtime;

import java.util.Collection;
import java.util.LinkedHashMap;

// Live state of the running trips, merged from the two GTFS-RT feeds of Tüke: vehicle positions
// (which stop the bus is at / heading to) and trip updates (trip level delay, no per stop times).
public class RealtimeData {
    public static final class TripState {
        public final String TripId;
        // yyyyMMdd service day of the trip, null when the feed doesn't tell
        public String StartDate;
        public String RouteId;
        // Seconds, positive = late. null when there is no trip update for the trip.
        public Integer Delay;
        // GTFS stop_sequence of the stop the vehicle is at (StoppedAt) or, for Tüke, has just left
        // (any other status, see Timetable.Trip.WithRealtime), -1 if unknown
        public int CurrentStopSequence = -1;
        public boolean StoppedAt;
        public String StopId;
        public boolean HasPosition;
        public double Latitude;
        public double Longitude;
        // m/s
        public float Speed;
        public long PositionTime;
        public String VehicleId;
        public String VehicleLabel;
        // e.g. "MOS-218#VOLVO 7900A#Csuklós-Alacsony"
        public String LicensePlate;

        public TripState(String TripId) {
            this.TripId = TripId;
        }

        // "MOS218", the format used elsewhere in the app
        public String PlateNumber() {
            if (LicensePlate == null) {
                return null;
            }
            return LicensePlate.split("#")[0].replace("-", "");
        }
    }

    // Epoch seconds of the feed, "now" for the live data
    public final long FeedTime;
    private final LinkedHashMap<String, TripState> Trips = new LinkedHashMap<>();

    public RealtimeData(long FeedTime) {
        this.FeedTime = FeedTime;
    }

    public TripState Put(TripState State) {
        Trips.put(State.TripId, State);
        return State;
    }

    public TripState Get(String TripId) {
        return Trips.get(TripId);
    }

    public Collection<TripState> GetTrips() {
        return Trips.values();
    }

    private TripState GetOrCreate(GtfsRealtime.TripDescriptor Trip) {
        TripState State = Trips.get(Trip.getTripId());
        if (State == null) {
            State = Put(new TripState(Trip.getTripId()));
        }
        if (Trip.hasStartDate() && !Trip.getStartDate().isEmpty()) {
            State.StartDate = Trip.getStartDate();
        }
        if (Trip.hasRouteId()) {
            State.RouteId = Trip.getRouteId();
        }
        return State;
    }

    private static void SetVehicle(TripState State, GtfsRealtime.VehicleDescriptor Vehicle) {
        if (Vehicle.hasId()) {
            State.VehicleId = Vehicle.getId();
        }
        if (Vehicle.hasLabel()) {
            State.VehicleLabel = Vehicle.getLabel();
        }
        if (Vehicle.hasLicensePlate()) {
            State.LicensePlate = Vehicle.getLicensePlate();
        }
    }

    // Either feed may be null (e.g. failed download)
    public static RealtimeData FromFeeds(GtfsRealtime.FeedMessage Positions, GtfsRealtime.FeedMessage Updates) {
        long Time = 0;
        if (Positions != null) {
            Time = Math.max(Time, Positions.getHeader().getTimestamp());
        }
        if (Updates != null) {
            Time = Math.max(Time, Updates.getHeader().getTimestamp());
        }
        if (Time == 0) {
            Time = System.currentTimeMillis() / 1000L;
        }

        RealtimeData Data = new RealtimeData(Time);

        if (Positions != null) {
            for (GtfsRealtime.FeedEntity Entity : Positions.getEntityList()) {
                if (!Entity.hasVehicle() || !Entity.getVehicle().hasTrip() || Entity.getVehicle().getTrip().getTripId().isEmpty()) {
                    continue;
                }
                GtfsRealtime.VehiclePosition Vehicle = Entity.getVehicle();
                TripState State = Data.GetOrCreate(Vehicle.getTrip());
                if (Vehicle.hasCurrentStopSequence()) {
                    State.CurrentStopSequence = Vehicle.getCurrentStopSequence();
                    State.StoppedAt = Vehicle.getCurrentStatus() == GtfsRealtime.VehiclePosition.VehicleStopStatus.STOPPED_AT;
                }
                if (Vehicle.hasStopId()) {
                    State.StopId = Vehicle.getStopId();
                }
                if (Vehicle.hasPosition()) {
                    State.HasPosition = true;
                    State.Latitude = Vehicle.getPosition().getLatitude();
                    State.Longitude = Vehicle.getPosition().getLongitude();
                    State.Speed = Vehicle.getPosition().getSpeed();
                }
                State.PositionTime = Vehicle.getTimestamp();
                if (Vehicle.hasVehicle()) {
                    SetVehicle(State, Vehicle.getVehicle());
                }
            }
        }

        if (Updates != null) {
            for (GtfsRealtime.FeedEntity Entity : Updates.getEntityList()) {
                if (!Entity.hasTripUpdate() || Entity.getTripUpdate().getTrip().getTripId().isEmpty()) {
                    continue;
                }
                GtfsRealtime.TripUpdate Update = Entity.getTripUpdate();
                TripState State = Data.GetOrCreate(Update.getTrip());
                if (Update.hasDelay()) {
                    State.Delay = Update.getDelay();
                } else {
                    // Tüke only sends the trip level delay, this is in case per stop data appears
                    for (GtfsRealtime.TripUpdate.StopTimeUpdate Stu : Update.getStopTimeUpdateList()) {
                        if (Stu.hasDeparture() && Stu.getDeparture().hasDelay()) {
                            State.Delay = Stu.getDeparture().getDelay();
                            break;
                        }
                        if (Stu.hasArrival() && Stu.getArrival().hasDelay()) {
                            State.Delay = Stu.getArrival().getDelay();
                            break;
                        }
                    }
                }
                if (Update.hasVehicle()) {
                    SetVehicle(State, Update.getVehicle());
                }
            }
        }

        return Data;
    }
}
