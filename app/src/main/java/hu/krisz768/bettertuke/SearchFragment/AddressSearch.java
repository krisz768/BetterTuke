package hu.krisz768.bettertuke.SearchFragment;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;

import java.io.Serializable;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import hu.krisz768.bettertuke.Database.BusStops;
import hu.krisz768.bettertuke.MainActivity;

// Address search of the search bar and the route planner fields: the Android geocoder (free, no
// API key, but online), limited to the area of the Tüke network (Pécs and the villages its lines
// reach). The results come after the stops and lines.
public final class AddressSearch {
    public static final class AddressResult implements Serializable {
        // "Rákóczi út 15"
        public final String Title;
        // "7621 Pécs"
        public final String Subtitle;
        public final double Latitude;
        public final double Longitude;

        AddressResult(String Title, String Subtitle, double Latitude, double Longitude) {
            this.Title = Title;
            this.Subtitle = Subtitle;
            this.Latitude = Latitude;
            this.Longitude = Longitude;
        }

        public String Label() {
            return Subtitle.isEmpty() ? Title : Title + ", " + Subtitle;
        }
    }

    // Around the area of the network, about 1 km
    private static final double MARGIN_DEGREES = 0.01;
    // When the stops aren't loaded: Pécs
    private static final double[] PECS = {46.00, 18.12, 46.14, 18.36};
    private static final int MAX_RESULTS = 8;

    // minLat, minLon, maxLat, maxLon
    private static double[] Bounds;

    private AddressSearch() {
    }

    public static boolean IsAvailable() {
        return Geocoder.isPresent();
    }

    private static synchronized double[] NetworkBounds(Context Ctx) {
        if (Bounds == null) {
            HashMap<String, BusStops> Stops = MainActivity.GetBusStops(Ctx);
            if (Stops == null || Stops.isEmpty()) {
                return PECS;
            }
            double MinLat = Double.MAX_VALUE, MinLon = Double.MAX_VALUE, MaxLat = -Double.MAX_VALUE, MaxLon = -Double.MAX_VALUE;
            for (BusStops Stop : Stops.values()) {
                MinLat = Math.min(MinLat, Stop.getGpsLatitude());
                MinLon = Math.min(MinLon, Stop.getGpsLongitude());
                MaxLat = Math.max(MaxLat, Stop.getGpsLatitude());
                MaxLon = Math.max(MaxLon, Stop.getGpsLongitude());
            }
            Bounds = new double[]{MinLat - MARGIN_DEGREES, MinLon - MARGIN_DEGREES, MaxLat + MARGIN_DEGREES, MaxLon + MARGIN_DEGREES};
        }
        return Bounds;
    }

    private static String Normalize(String Text) {
        return Normalizer.normalize(Text, Normalizer.Form.NFD).replaceAll("\\p{InCombiningDiacriticalMarks}+", "").toLowerCase(Locale.ROOT);
    }

    private static boolean Inside(double[] B, double Lat, double Lon) {
        return Lat >= B[0] && Lat <= B[2] && Lon >= B[1] && Lon <= B[3];
    }

    // Whether a place is in the area of the Tüke network
    public static boolean IsInNetworkArea(Context Ctx, double Lat, double Lon) {
        return Inside(NetworkBounds(Ctx), Lat, Lon);
    }

    // "Rákóczi út 15" / "7621 Pécs", null when the result is only the town itself
    private static AddressResult ToResult(Address A) {
        String Title;
        if (A.getThoroughfare() != null) {
            Title = A.getThoroughfare() + (A.getSubThoroughfare() != null ? " " + A.getSubThoroughfare() : "");
        } else if (A.getFeatureName() != null && !A.getFeatureName().equals(A.getLocality())) {
            // A named place, e.g. a building
            Title = A.getFeatureName();
        } else {
            return null;
        }
        String Subtitle = A.getLocality() != null ? A.getLocality() : "";
        if (A.getPostalCode() != null) {
            Subtitle = (A.getPostalCode() + " " + Subtitle).trim();
        }
        return new AddressResult(Title, Subtitle, A.getLatitude(), A.getLongitude());
    }

    /**
     * The address of a position, e.g. "Rákóczi út 15, 7621 Pécs"; null when unknown / offline.
     * Blocks (network): background thread only.
     */
    @SuppressWarnings("deprecation")
    public static String Reverse(Context Ctx, double Lat, double Lon) {
        if (!Geocoder.isPresent()) {
            return null;
        }
        try {
            List<Address> Found = new Geocoder(Ctx, Locale.forLanguageTag("hu-HU")).getFromLocation(Lat, Lon, 1);
            if (Found != null && !Found.isEmpty()) {
                AddressResult Result = ToResult(Found.get(0));
                return Result != null ? Result.Label() : null;
            }
        } catch (Exception ignored) {
            // Offline: no address
        }
        return null;
    }

    /**
     * Blocks (network): background thread only. Empty list when nothing is found or the
     * geocoder isn't available / offline.
     */
    @SuppressWarnings("deprecation")
    public static List<AddressResult> Search(Context Ctx, String Query) {
        List<AddressResult> Ret = new ArrayList<>();
        if (!Geocoder.isPresent()) {
            return Ret;
        }
        double[] B = NetworkBounds(Ctx);

        // Without the town the geocoder may prefer a street of the same name elsewhere
        String Text = Query.trim();
        if (!Normalize(Text).contains("pecs")) {
            Text += ", Pécs";
        }

        try {
            // The listener version is API 33+, this one is fine on a background thread
            List<Address> Found = new Geocoder(Ctx, Locale.forLanguageTag("hu-HU")).getFromLocationName(Text, MAX_RESULTS, B[0], B[1], B[2], B[3]);
            if (Found == null) {
                return Ret;
            }
            Set<String> Seen = new HashSet<>();
            for (Address A : Found) {
                if (!A.hasLatitude() || !A.hasLongitude()) {
                    continue;
                }
                // The box is only a hint for the geocoder
                if (!Inside(B, A.getLatitude(), A.getLongitude())) {
                    continue;
                }
                AddressResult Result = ToResult(A);
                if (Result != null && Seen.add(Result.Title + "|" + Result.Subtitle)) {
                    Ret.add(Result);
                }
            }
        } catch (Exception ignored) {
            // Offline or the geocoder service failed: no addresses
        }
        return Ret;
    }
}
