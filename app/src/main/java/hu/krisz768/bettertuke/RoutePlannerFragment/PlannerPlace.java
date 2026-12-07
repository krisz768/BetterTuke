package hu.krisz768.bettertuke.RoutePlannerFragment;

import java.io.Serializable;

// A start or destination chosen in the route planner (kept in the back stack, so serializable)
public class PlannerPlace implements Serializable {
    public enum Kind {
        // The GPS position at the time of the search
        MyLocation,
        // All platforms of a stop (BusPlaces id = stop_code)
        Stop,
        // A point on the map
        Point,
        // The bus the passenger is sitting on (start only)
        Bus
    }

    private final Kind Type;
    private final String Label;
    private final int PlaceId;
    private final double Latitude;
    private final double Longitude;
    private final String TripId;
    private final String TripDate;

    private PlannerPlace(Kind Type, String Label, int PlaceId, double Latitude, double Longitude, String TripId, String TripDate) {
        this.Type = Type;
        this.Label = Label;
        this.PlaceId = PlaceId;
        this.Latitude = Latitude;
        this.Longitude = Longitude;
        this.TripId = TripId;
        this.TripDate = TripDate;
    }

    public static PlannerPlace MyLocation(String Label) {
        return new PlannerPlace(Kind.MyLocation, Label, -1, 0, 0, null, null);
    }

    public static PlannerPlace OfStop(int PlaceId, String Name) {
        return new PlannerPlace(Kind.Stop, Name, PlaceId, 0, 0, null, null);
    }

    public static PlannerPlace OfPoint(double Latitude, double Longitude, String Label) {
        return new PlannerPlace(Kind.Point, Label, -1, Latitude, Longitude, null, null);
    }

    // TripDate: yyyyMMdd, null for the run that is on the road now
    public static PlannerPlace OfBus(String TripId, String TripDate, String Label) {
        return new PlannerPlace(Kind.Bus, Label, -1, 0, 0, TripId, TripDate);
    }

    public PlannerPlace WithLabel(String NewLabel) {
        return new PlannerPlace(Type, NewLabel, PlaceId, Latitude, Longitude, TripId, TripDate);
    }

    public Kind getType() {
        return Type;
    }

    public String getLabel() {
        return Label;
    }

    public int getPlaceId() {
        return PlaceId;
    }

    public double getLatitude() {
        return Latitude;
    }

    public double getLongitude() {
        return Longitude;
    }

    public String getTripId() {
        return TripId;
    }

    public String getTripDate() {
        return TripDate;
    }
}
