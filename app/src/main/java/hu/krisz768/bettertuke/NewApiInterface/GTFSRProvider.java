package hu.krisz768.bettertuke.NewApiInterface;

import static java.lang.Math.round;

import static hu.krisz768.bettertuke.HelperProvider.getBusAttributes;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.google.transit.realtime.GtfsRealtime;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.net.URL;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import hu.krisz768.bettertuke.Database.LineInfoRouteInfo;
import hu.krisz768.bettertuke.Database.LineInfoTravelTime;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabase;
import hu.krisz768.bettertuke.RoutePlanner.RealtimeData;
import hu.krisz768.bettertuke.api_interface.models.ActiveBusTypeRespModel;
import hu.krisz768.bettertuke.api_interface.models.BusPositionRespModel;
import hu.krisz768.bettertuke.api_interface.models.IncomingBusRespModel;
import hu.krisz768.bettertuke.api_interface.models.TrackBusRespModel;
import hu.krisz768.bettertuke.models.BusAttributes;

public class GTFSRProvider {
    private final Context ctx;
    private final  String Link = "http://menobusz.tukebusz.hu:30080/mobilapp/GTFS/RTx_positions.x";
    private final  String Link2 = "http://menobusz.tukebusz.hu:30080/mobilapp/GTFS/RTx_updates.x";
    private static Calendar LastUpdate = null;

    private static GtfsRealtime.FeedMessage OnlineData;
    private static GtfsRealtime.FeedMessage OnlineDataUpdates;

    private static final Object DelayLock = new Object();
    // Trip id -> the delay (seconds) the feed sent last. Kept while the trip is in the position
    // feed: now and then a running trip is missing from one download of the trip updates.
    private static HashMap<String, Integer> FeedDelays = new HashMap<>();
    // Trip id -> the estimated delay (seconds) of a running trip the feed has no delay for yet,
    // see GetTripDelay
    private static final HashMap<String, Integer> EstimatedDelays = new HashMap<>();

    // Delay of a running trip and whether it is only an estimate (the feed has no delay for it)
    private static final class TripDelay {
        final int Seconds;
        final boolean Estimated;

        TripDelay(int Seconds, boolean Estimated) {
            this.Seconds = Seconds;
            this.Estimated = Estimated;
        }
    }

    public GTFSRProvider(Context ctx) {
        this.ctx = ctx;
    }

    private void UpdateData () {
        Calendar Now = Calendar.getInstance();
        Now.add(Calendar.SECOND, -1);

        if (LastUpdate != null && !LastUpdate.before(Now)) {
            return;
        }

        Thread thr = new Thread(() -> {
            try {
                URL url = new URL(Link);
                GtfsRealtime.FeedMessage Positions = GtfsRealtime.FeedMessage.parseFrom(url.openStream());

                URL url2 = new URL(Link2);
                GtfsRealtime.FeedMessage Updates = GtfsRealtime.FeedMessage.parseFrom(url2.openStream());

                UpdateDelayCache(Positions, Updates);
                OnlineData = Positions;
                OnlineDataUpdates = Updates;

                LastUpdate = Calendar.getInstance();
            } catch (Exception e) {
                OnlineData = null;
                LastUpdate = null;
                log(e.toString());
            }
        });
        thr.start();
        try {
            thr.join();
        } catch (Exception ignored){

        }
    }

    public TrackBusRespModel getBusLocation(String LineId) {
        UpdateData();

        GtfsRealtime.FeedMessage Positions = OnlineData;
        GtfsRealtime.FeedMessage Updates = OnlineDataUpdates;
        if (Positions == null || Updates == null) {
            return null;
        }

        GtfsRealtime.FeedEntity entityUpdate = null;
        for (GtfsRealtime.FeedEntity entity : Updates.getEntityList()) {
            if (entity.getTripUpdate().getTrip().getTripId().equals(LineId)) {
                entityUpdate = entity;
            }
        }

        Date PositionDate = new Date();

        if (entityUpdate != null) {
            PositionDate = new Date(entityUpdate.getTripUpdate().getTimestamp()*1000);
        }

        for (GtfsRealtime.FeedEntity entity : Positions.getEntityList()) {
            if (entity.getVehicle().getTrip().getTripId().equals(LineId)) {
                NewGTFSDatabase Ngd = new NewGTFSDatabase(ctx);
                TripDelay Delay = GetTripDelay(entity.getVehicle(), null, Ngd);
                String NewBusName = Ngd.GetBusNameByStop(LineId, entity.getVehicle().getStopId());
                return new TrackBusRespModel(entity.getVehicle().getVehicle().getLicensePlate().split("#")[0].replace("-",""), entity.getVehicle().getCurrentStopSequence(), entity.getVehicle().getStopId(), entity.getVehicle().getCurrentStatus() == GtfsRealtime.VehiclePosition.VehicleStopStatus.STOPPED_AT, entity.getVehicle().getPosition().getLongitude(), entity.getVehicle().getPosition().getLatitude(), Delay.Seconds / 60, Delay.Seconds % 60, Delay.Estimated, PositionDate, round(entity.getVehicle().getPosition().getSpeed()*3.6F), NewBusName);
            }
        }

        return null;
    }

    public BusPositionRespModel[] getALLBusLocation() {
        UpdateData();

        if (OnlineData == null) {
            return null;
        }

        List<BusPositionRespModel> Positions = new ArrayList<>();

        for (GtfsRealtime.FeedEntity entity : OnlineData.getEntityList()) {
            Positions.add(new BusPositionRespModel(entity.getVehicle().getPosition().getLongitude(), entity.getVehicle().getPosition().getLatitude(), entity.getVehicle().getTrip().getRouteId(),  entity.getVehicle().getTrip().getTripId(), entity.getVehicle().getStopId()));
        }

        BusPositionRespModel[] ret = new BusPositionRespModel[Positions.size()];

        Positions.toArray(ret);

        return ret;
    }

    public IncomingBusRespModel[] getNextIncomingBuses(String StopId) {
        SimpleDateFormat sdf1 = new SimpleDateFormat("yyyyMMdd", Locale.US);
        SimpleDateFormat Sdf2 = new SimpleDateFormat("HH:mm", Locale.US);
        String CurrentDate = sdf1.format(new Date());
        String CurrentTime = Sdf2.format(new Date());

        return getNextIncomingBuses(StopId, CurrentDate, CurrentTime);
    }

    public IncomingBusRespModel[] getNextIncomingBuses(String StopId, String SDate,  String STime) {
        UpdateData();

        GtfsRealtime.FeedMessage Positions = OnlineData;
        if (Positions == null || OnlineDataUpdates == null) {
            return null;
        }

        NewGTFSDatabase NDm = new NewGTFSDatabase(ctx);
        List<IncomingBusRespModel> BusList = new ArrayList<>(List.of(NDm.GetOfflineDepartureTimes(StopId, SDate, STime)));
        List<IncomingBusRespModel> RemovableBusList = new ArrayList<>();


        for (IncomingBusRespModel Bus : BusList) {
            GtfsRealtime.VehiclePosition Vehicle = null;
            for (GtfsRealtime.FeedEntity entity : Positions.getEntityList()) {
                if (entity.getVehicle().getTrip().getTripId().equals((Bus.getLineId()))) {
                    Vehicle = entity.getVehicle();
                }
            }
            if (Vehicle == null) {
                continue;
            }

            LineInfoTravelTime[] Stops = NDm.GetBusLineTravelTimeById(Bus.getLineId());
            Bus.setDelay(GetTripDelay(Vehicle, Stops, NDm).Seconds / 60);

            boolean StoppedAt = Vehicle.getCurrentStatus() == GtfsRealtime.VehiclePosition.VehicleStopStatus.STOPPED_AT;
            if (Vehicle.getStopId().equals(StopId) && StoppedAt) {
                Bus.setAtStop();
            }

            if (Stops == null) {
                continue;
            }
            // Passed the stop. With any status other than STOPPED_AT Tüke sends the stop the bus
            // has just left.
            for (LineInfoTravelTime Litt : Stops) {
                if (Litt.getStopId().equals(StopId) && (Litt.getOrder() < Vehicle.getCurrentStopSequence() || (Litt.getOrder() == Vehicle.getCurrentStopSequence() && !StoppedAt))) {
                    RemovableBusList.add(Bus);
                    break;
                }
            }
        }

        for (GtfsRealtime.FeedEntity entity : Positions.getEntityList()) {
            boolean Found = false;

            for (IncomingBusRespModel Bus : BusList) {
                if (entity.getVehicle().getTrip().getTripId().equals((Bus.getLineId()))) {
                    Found = true;
                }
            }

            if (!Found) {
                String TripId = entity.getVehicle().getTrip().getTripId();
                if (NDm.IsStopInBusRoute(TripId, StopId)) {
                    LineInfoTravelTime[] Stops = NDm.GetBusLineTravelTimeById(TripId);
                    if (Stops == null) {
                        continue;
                    }
                    TripDelay Delay = null;

                    // The last stop is left out: the trip ends there, see GetOfflineDepartureTimes
                    for (int i = 0; i < Stops.length - 1; i++) {
                        LineInfoTravelTime Litt = Stops[i];
                        if (Litt.getStopId().equals(StopId)){
                            if ( (Litt.getOrder() > entity.getVehicle().getCurrentStopSequence()) || ((Litt.getOrder() == entity.getVehicle().getCurrentStopSequence()) && entity.getVehicle().getCurrentStatus() == GtfsRealtime.VehiclePosition.VehicleStopStatus.STOPPED_AT)) {
                                Calendar ArriveTime = (Calendar) Calendar.getInstance();
                                String[] TimeParts = Litt.getArriveTime().split(":");
                                ArriveTime.set(Calendar.HOUR_OF_DAY, Integer.parseInt(TimeParts[0]));
                                ArriveTime.set(Calendar.MINUTE, Integer.parseInt(TimeParts[1]));

                                if (Delay == null) {
                                    Delay = GetTripDelay(entity.getVehicle(), Stops, NDm);
                                }
                                ArriveTime.add(Calendar.MINUTE, Delay.Seconds / 60);

                                Calendar CompareTime = (Calendar) Calendar.getInstance();
                                String[] CompareTimeParts = STime.split(":");
                                CompareTime.set(Calendar.HOUR_OF_DAY, Integer.parseInt(CompareTimeParts[0]));
                                CompareTime.set(Calendar.MINUTE, Integer.parseInt(CompareTimeParts[1]));

                                long diff = ArriveTime.getTime().getTime() - CompareTime.getTime().getTime();

                                int RemainingMin = (int) (diff / 1000) / 60;

                                if (RemainingMin >= 0 && RemainingMin < 91) {
                                    LineInfoRouteInfo RouteInfo = NDm.GetBusLineRouteInfoById(TripId);
                                    if (RouteInfo != null) {
                                        BusList.add(new IncomingBusRespModel(RouteInfo.getLineNum(), RouteInfo.getLineName(), ArriveTime.getTime(), TripId, RemainingMin, (Litt.getOrder() == entity.getVehicle().getCurrentStopSequence()) && entity.getVehicle().getCurrentStatus() == GtfsRealtime.VehiclePosition.VehicleStopStatus.STOPPED_AT, StopId));
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        BusList.removeAll(RemovableBusList);
        BusList.sort(new Comparator<IncomingBusRespModel>() {
            @Override
            public int compare(IncomingBusRespModel o1, IncomingBusRespModel o2) {
                return o1.getRemainingMin() - o2.getRemainingMin();
            }
        });

        IncomingBusRespModel[] ret = new IncomingBusRespModel[BusList.size()];
        BusList.toArray(ret);
        return ret;
    }

    // Live state of all running trips for the journey planner, null without live data.
    // Blocks on the download, call it on a background thread.
    @Nullable
    public RealtimeData GetRealtimeData() {
        UpdateData();

        GtfsRealtime.FeedMessage Positions = OnlineData;
        GtfsRealtime.FeedMessage Updates = OnlineDataUpdates;
        if (Positions == null || Updates == null) {
            return null;
        }
        RealtimeData Data = RealtimeData.FromFeeds(Positions, Updates);
        // A trip missing from this download of the updates: the delay the feed sent last for it.
        // Trips that never had one keep Delay == null, the planner estimates those itself.
        synchronized (DelayLock) {
            for (RealtimeData.TripState State : Data.GetTrips()) {
                if (State.Delay == null) {
                    State.Delay = FeedDelays.get(State.TripId);
                }
            }
        }
        return Data;
    }

    // Tüke sends the trip update (the delay) of a trip only once the bus has reached its second or
    // third stop, until then the trip looked on time even when the bus was still waiting at the
    // first stop well after its departure time. Without a delay from the feed it is estimated
    // like the route planner does (Timetable.Trip.WithRealtime): the bus can't leave the stop it
    // is at and can't reach the stop it is heading to earlier than now, so the delay is at least
    // the time since the scheduled time of that stop. The largest estimate is kept for the trip
    // (the bus left the first stop late: still late on the way to the next one).
    // Stops: the stop times of the trip, null to look them up when needed.
    private TripDelay GetTripDelay(GtfsRealtime.VehiclePosition Vehicle, @Nullable LineInfoTravelTime[] Stops, NewGTFSDatabase Ngd) {
        String TripId = Vehicle.getTrip().getTripId();
        int Estimate = 0;
        synchronized (DelayLock) {
            Integer Known = FeedDelays.get(TripId);
            if (Known != null) {
                return new TripDelay(Known, false);
            }
            Integer Previous = EstimatedDelays.get(TripId);
            if (Previous != null) {
                Estimate = Previous;
            }
        }

        if (Stops == null) {
            Stops = Ngd.GetBusLineTravelTimeById(TripId);
        }
        if (Stops != null && Vehicle.hasCurrentStopSequence()) {
            int Position = -1;
            for (int i = 0; i < Stops.length; i++) {
                if (Stops[i].getOrder() >= Vehicle.getCurrentStopSequence()) {
                    Position = i;
                    break;
                }
            }
            if (Position >= 0) {
                // With any status other than STOPPED_AT the bus has left the stop (Tüke)
                int Next = Vehicle.getCurrentStatus() == GtfsRealtime.VehiclePosition.VehicleStopStatus.STOPPED_AT ? Position : Position + 1;
                if (Next < Stops.length) {
                    // arrival_time == departure_time in the Tüke timetable
                    long Scheduled = ScheduledEpochSeconds(Vehicle.getTrip().getStartDate(), Stops[Next].getArriveTime());
                    if (Scheduled > 0) {
                        Estimate = (int) Math.max(Estimate, FeedEpochSeconds() - Scheduled);
                    }
                }
            }
        }

        synchronized (DelayLock) {
            EstimatedDelays.put(TripId, Estimate);
        }
        return new TripDelay(Estimate, true);
    }

    // Called with every new download, before it is used
    private static void UpdateDelayCache(GtfsRealtime.FeedMessage Positions, GtfsRealtime.FeedMessage Updates) {
        HashSet<String> Running = new HashSet<>();
        for (GtfsRealtime.FeedEntity Entity : Positions.getEntityList()) {
            Running.add(Entity.getVehicle().getTrip().getTripId());
        }

        HashMap<String, Integer> Delays = new HashMap<>();
        for (GtfsRealtime.FeedEntity Entity : Updates.getEntityList()) {
            if (Entity.hasTripUpdate() && Entity.getTripUpdate().hasDelay()) {
                Delays.put(Entity.getTripUpdate().getTrip().getTripId(), Entity.getTripUpdate().getDelay());
            }
        }

        synchronized (DelayLock) {
            for (String TripId : Running) {
                Integer Last = FeedDelays.get(TripId);
                if (Last != null && !Delays.containsKey(TripId)) {
                    Delays.put(TripId, Last);
                }
            }
            FeedDelays = Delays;
            // Finished trips and the ones that have a delay from the feed now
            EstimatedDelays.keySet().retainAll(Running);
            EstimatedDelays.keySet().removeAll(Delays.keySet());
        }
    }

    // "Now" of the live data, epoch seconds
    private static long FeedEpochSeconds() {
        GtfsRealtime.FeedMessage Positions = OnlineData;
        if (Positions != null && Positions.getHeader().getTimestamp() > 0) {
            return Positions.getHeader().getTimestamp();
        }
        return System.currentTimeMillis() / 1000L;
    }

    // ServiceDate: yyyyMMdd (today when empty), Time: GTFS time (can be over 24:00:00).
    // Epoch seconds, -1 if it can't be parsed.
    private static long ScheduledEpochSeconds(String ServiceDate, String Time) {
        try {
            Calendar Noon = Calendar.getInstance();
            if (ServiceDate != null && ServiceDate.length() == 8) {
                Noon.setTime(Objects.requireNonNull(new SimpleDateFormat("yyyyMMdd", Locale.US).parse(ServiceDate)));
            } else {
                Noon.setTimeInMillis(FeedEpochSeconds() * 1000L);
            }
            // GTFS times are counted from noon minus 12 hours (the same as midnight, except on
            // the days of the clock change)
            Noon.set(Calendar.HOUR_OF_DAY, 12);
            Noon.set(Calendar.MINUTE, 0);
            Noon.set(Calendar.SECOND, 0);
            Noon.set(Calendar.MILLISECOND, 0);

            String[] Parts = Time.split(":");
            int Seconds = Integer.parseInt(Parts[0].trim()) * 3600 + Integer.parseInt(Parts[1]) * 60 + (Parts.length > 2 ? Integer.parseInt(Parts[2]) : 0);
            return Noon.getTimeInMillis() / 1000L - 12 * 3600 + Seconds;
        } catch (Exception e) {
            return -1;
        }
    }

    @Nullable
    public Boolean getIsBusHasStarted(String LineId) {
        UpdateData();

        if (OnlineData == null) {
            return null;
        }

        for (GtfsRealtime.FeedEntity entity : OnlineData.getEntityList()) {
            if (entity.getVehicle().getTrip().getTripId().equals(LineId)) {
                return true;
            }
        }

        return false;
    }

    public ActiveBusTypeRespModel[] GetActiveBuses() {
        UpdateData();

        if (OnlineData == null) {
            return null;
        }

        ArrayList<ActiveBusTypeRespModel> Resp = new ArrayList<>();

        for (GtfsRealtime.FeedEntity entity : OnlineData.getEntityList()) {
            BusAttributes busAttributes = getBusAttributes(ctx, entity.getVehicle().getVehicle().getLicensePlate().split("#")[0].replace("-",""));
            boolean Found = false;

            for (int i = 0; i < Resp.size(); i++) {
                if (Resp.get(i).getBusTypeName().equals(busAttributes.getType())) {
                    Resp.get(i).AddTripId(entity.getVehicle().getTrip().getTripId(), busAttributes.getPlateNumber(), entity.getVehicle().getStopId());
                    Found = true;
                    break;
                }
            }

            if (!Found) {
                Resp.add(new ActiveBusTypeRespModel(busAttributes.getType(), entity.getVehicle().getTrip().getTripId(), busAttributes.getPlateNumber(), entity.getVehicle().getStopId()));
            }
        }

        ActiveBusTypeRespModel[] ret = new ActiveBusTypeRespModel[Resp.size()];
        Resp.toArray(ret);

        return ret;
    }

    private void log (String msg) {
        Log.e("GTFSR", msg);
    }
}
