package hu.krisz768.bettertuke.RoutePlannerFragment;

import android.content.Context;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

import hu.krisz768.bettertuke.RoutePlanner.LocationLink;
import hu.krisz768.bettertuke.SearchFragment.AddressSearch;

// Turns a place handed to the app from outside (a geo: link opened with it, a text shared from
// Google Maps) into a route planner destination: follows a short maps link to the real one, finds
// an address with the geocoder, and names a bare position by its address.
// Blocks (network): background thread only.
public final class LocationLinkResolver {
    public enum Status { Ok, NotFound, OutsideArea }

    public static final class Outcome {
        public final Status Result;
        public final PlannerPlace Place;

        private Outcome(Status Result, PlannerPlace Place) {
            this.Result = Result;
            this.Place = Place;
        }
    }

    private static final int MAX_REDIRECTS = 5;
    private static final int TIMEOUT_MS = 6000;

    private LocationLinkResolver() {
    }

    /**
     * @param DefaultLabel name of a position without a name or an address (e.g. offline)
     */
    public static Outcome Resolve(Context Ctx, String Link, String DefaultLabel) {
        LocationLink.Result R = LocationLink.Parse(Link);
        String Label = R.Label;

        // maps.app.goo.gl/...: the redirect leads to the long link with the position
        for (int i = 0; i < MAX_REDIRECTS && R.Type == LocationLink.Kind.SHORT_LINK; i++) {
            String Next = FollowRedirect(R.Url);
            if (Next == null) {
                break;
            }
            LocationLink.Result Expanded = LocationLink.ParseUrl(Next);
            R = Expanded.Type == LocationLink.Kind.NONE ? LocationLink.Result.ShortLink(Next, Label) : Expanded.WithLabelIfMissing(Label);
        }

        double Lat;
        double Lon;
        String Name;
        if (R.Type == LocationLink.Kind.COORDINATES) {
            Lat = R.Latitude;
            Lon = R.Longitude;
            Name = R.Label;
        } else if (R.Type == LocationLink.Kind.QUERY) {
            // Only searched in the area of the network (Pécs)
            List<AddressSearch.AddressResult> Found = AddressSearch.Search(Ctx, R.Query);
            if (Found.isEmpty()) {
                return new Outcome(Status.NotFound, null);
            }
            Lat = Found.get(0).Latitude;
            Lon = Found.get(0).Longitude;
            Name = R.Label != null ? R.Label : Found.get(0).Label();
        } else {
            return new Outcome(Status.NotFound, null);
        }

        if (!AddressSearch.IsInNetworkArea(Ctx, Lat, Lon)) {
            return new Outcome(Status.OutsideArea, null);
        }
        if (Name == null) {
            Name = AddressSearch.Reverse(Ctx, Lat, Lon);
        }
        return new Outcome(Status.Ok, PlannerPlace.OfPoint(Lat, Lon, Name != null ? Name : DefaultLabel));
    }

    // Where a link redirects to, null if it doesn't (or offline)
    private static String FollowRedirect(String Url) {
        HttpURLConnection Connection = null;
        try {
            Connection = (HttpURLConnection) new URL(Url).openConnection();
            Connection.setInstanceFollowRedirects(false);
            Connection.setConnectTimeout(TIMEOUT_MS);
            Connection.setReadTimeout(TIMEOUT_MS);
            int Code = Connection.getResponseCode();
            if (Code >= 300 && Code < 400) {
                String Location = Connection.getHeaderField("Location");
                if (Location != null) {
                    return new URL(new URL(Url), Location).toString();
                }
            }
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (Connection != null) {
                Connection.disconnect();
            }
        }
    }
}
