package hu.krisz768.bettertuke.RoutePlanner;

// Finds the stops of a trip on its shape (the route drawing of the database), to draw the part of
// the route a passenger rides.
//
// The nearest shape point alone is not enough: loop lines (e.g. line 1, Uránváros - ... -
// Uránváros) pass the same place twice, so a stop can be nearest to the other pass, and the
// first stop of a loop is as near to the end of the shape as to its start. Here the stops are
// matched in order: the indices never decrease along the trip, and the sum of the distances is
// minimal (dynamic programming, O(stops x shape points), a few ms for the longest trips).
public final class ShapeMatcher {
    // A stop farther than this from its point: the shape doesn't cover it (some shapes start or
    // end before the trip does), that part is drawn as a straight line between the stops
    public static final double MAX_DISTANCE = 150;

    private ShapeMatcher() {
    }

    // Approximate distance in meters (equirectangular, fine for a city)
    public static double Distance(double Lat1, double Lon1, double Lat2, double Lon2) {
        double X = Math.toRadians(Lon2 - Lon1) * Math.cos(Math.toRadians((Lat1 + Lat2) / 2));
        double Y = Math.toRadians(Lat2 - Lat1);
        return 6371000.0 * Math.sqrt(X * X + Y * Y);
    }

    /**
     * @param Shape {lat, lon} points in order
     * @param Stops {lat, lon} of the stops of the trip in order
     * @return for every stop the index of its shape point, non-decreasing; null if the shape is
     *         empty
     */
    public static int[] Match(double[][] Shape, double[][] Stops) {
        int M = Shape.length;
        int N = Stops.length;
        if (M == 0 || N == 0) {
            return null;
        }

        // Cost[j]: the smallest sum for the stops so far with the current stop at point j
        double[] Previous = new double[M];
        double[] Current = new double[M];
        // Back[k][j]: point of stop k-1 in the best match with stop k at point j
        int[][] Back = new int[N][M];

        for (int k = 0; k < N; k++) {
            double BestBefore = Double.MAX_VALUE;
            int BestIndex = 0;
            for (int j = 0; j < M; j++) {
                if (k > 0 && Previous[j] < BestBefore) {
                    // Best place of the previous stop at or before j
                    BestBefore = Previous[j];
                    BestIndex = j;
                }
                double D = Distance(Shape[j][0], Shape[j][1], Stops[k][0], Stops[k][1]);
                Current[j] = D + (k > 0 ? BestBefore : 0);
                Back[k][j] = BestIndex;
            }
            double[] Swap = Previous;
            Previous = Current;
            Current = Swap;
        }

        int J = 0;
        for (int j = 1; j < M; j++) {
            if (Previous[j] < Previous[J]) {
                J = j;
            }
        }
        int[] Ret = new int[N];
        for (int k = N - 1; k >= 0; k--) {
            Ret[k] = J;
            J = Back[k][J];
        }
        return Ret;
    }

    // Whether the stop is close enough to its matched point to trust the shape there
    public static boolean IsGoodMatch(double[][] Shape, int Index, double[] Stop) {
        return Distance(Shape[Index][0], Shape[Index][1], Stop[0], Stop[1]) <= MAX_DISTANCE;
    }
}
