package hu.krisz768.bettertuke.RoutePlanner;

// Tunable parameters of the journey planner. Distances are estimated walking distances
// (straight line times WalkDetourFactor), times are in seconds.
public class PlannerSettings {
    // 4.5 km/h
    public double WalkSpeed = 1.25;
    // There is no street network in the app, the walking distance is the straight line distance
    // times this factor. Pécs is hilly in places (Mecsek side), so it is on the careful side.
    public double WalkDetourFactor = 1.3;
    // Walking between two stops when changing buses
    public int MaxTransferWalk = 400;
    // Walking from the start point to the first stop / from the last stop to the destination
    public int MaxAccessWalk = 800;
    // When no stop is within MaxAccessWalk, the nearest stops are still used up to this distance
    public int FallbackAccessWalk = 2500;
    // A walk-only journey is offered up to this distance
    public int MaxDirectWalk = 2000;
    // Changing buses at the same stop
    public int MinChangeTime = 60;
    // Shortest walk between two stops (e.g. platforms of the same place across the street)
    public int MinWalkTime = 60;
    public int MaxTransfers = 3;
    public int MaxOptions = 5;
    // Departures are searched in this window after the requested time
    public int SearchWindow = 2 * 3600;

    public double WalkMeters(double StraightMeters) {
        return StraightMeters * WalkDetourFactor;
    }

    public int WalkSeconds(double WalkMeters) {
        return (int) Math.ceil(WalkMeters / WalkSpeed);
    }

    public static double DistanceMeters(double Lat1, double Lon1, double Lat2, double Lon2) {
        double DLat = Math.toRadians(Lat2 - Lat1);
        double DLon = Math.toRadians(Lon2 - Lon1);
        double A = Math.sin(DLat / 2) * Math.sin(DLat / 2) + Math.cos(Math.toRadians(Lat1)) * Math.cos(Math.toRadians(Lat2)) * Math.sin(DLon / 2) * Math.sin(DLon / 2);
        return 6371000.0 * 2 * Math.atan2(Math.sqrt(A), Math.sqrt(1 - A));
    }
}
