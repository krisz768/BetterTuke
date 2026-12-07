package hu.krisz768.bettertuke.RoutePlanner;

// Start or end of a journey: one or more stops (e.g. all platforms of a place), a GPS point, or
// (start only) a bus the passenger is sitting on.
public final class Place {
    public enum Kind { STOPS, POINT, ON_BOARD }

    public final Kind Type;
    public final String Label;
    final int[] Stops;
    public final double Latitude;
    public final double Longitude;
    public final String TripId;
    // yyyyMMdd service day of the trip, null: the run that is on the road now
    public final String TripDate;

    private Place(Kind Type, String Label, int[] Stops, double Latitude, double Longitude, String TripId, String TripDate) {
        this.Type = Type;
        this.Label = Label;
        this.Stops = Stops;
        this.Latitude = Latitude;
        this.Longitude = Longitude;
        this.TripId = TripId;
        this.TripDate = TripDate;
    }

    // Stop indices of the Timetable
    public static Place OfStops(String Label, int... Stops) {
        if (Stops.length == 0) {
            throw new IllegalArgumentException("No stops");
        }
        return new Place(Kind.STOPS, Label, Stops.clone(), 0, 0, null, null);
    }

    public static Place OfPoint(String Label, double Latitude, double Longitude) {
        return new Place(Kind.POINT, Label, new int[0], Latitude, Longitude, null, null);
    }

    public static Place OnBoard(String Label, String TripId, String TripDate) {
        return new Place(Kind.ON_BOARD, Label, new int[0], 0, 0, TripId, TripDate);
    }

    public int[] GetStops() {
        return Stops.clone();
    }
}
