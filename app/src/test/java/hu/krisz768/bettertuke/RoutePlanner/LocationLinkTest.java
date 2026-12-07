package hu.krisz768.bettertuke.RoutePlanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class LocationLinkTest {
    private static void AssertPosition(LocationLink.Result R, double Lat, double Lon, String Label) {
        assertEquals(LocationLink.Kind.COORDINATES, R.Type);
        assertEquals(Lat, R.Latitude, 1e-9);
        assertEquals(Lon, R.Longitude, 1e-9);
        assertEquals(Label, R.Label);
    }

    // ---- geo: ----

    @Test
    public void GeoPosition() {
        AssertPosition(LocationLink.Parse("geo:46.0736,18.2318"), 46.0736, 18.2318, null);
        AssertPosition(LocationLink.Parse("geo:46.0736,18.2318?z=17"), 46.0736, 18.2318, null);
        AssertPosition(LocationLink.Parse("geo:46.0736,18.2318;u=35"), 46.0736, 18.2318, null);
    }

    @Test
    public void GeoPositionInQueryWithLabel() {
        AssertPosition(LocationLink.Parse("geo:0,0?q=46.0736,18.2318(Árkád)"), 46.0736, 18.2318, "Árkád");
        AssertPosition(LocationLink.Parse("geo:0,0?q=46.0736%2C18.2318%28%C3%81rk%C3%A1d%29"), 46.0736, 18.2318, "Árkád");
    }

    @Test
    public void GeoAddress() {
        LocationLink.Result R = LocationLink.Parse("geo:0,0?q=R%C3%A1k%C3%B3czi+%C3%BAt+15%2C+P%C3%A9cs");
        assertEquals(LocationLink.Kind.QUERY, R.Type);
        assertEquals("Rákóczi út 15, Pécs", R.Query);
    }

    @Test
    public void GeoPositionAndAddress() {
        // The position is the place, the address its name
        AssertPosition(LocationLink.Parse("geo:46.07,18.23?q=Rákóczi út 15"), 46.07, 18.23, "Rákóczi út 15");
    }

    @Test
    public void GeoWithoutPlace() {
        assertEquals(LocationLink.Kind.NONE, LocationLink.Parse("geo:0,0").Type);
    }

    // ---- Google Maps ----

    @Test
    public void SharedPlaceWithShortLink() {
        LocationLink.Result R = LocationLink.Parse("Zsolnay Kulturális Negyed\nPécs, Felsővámház u. 52, 7630\nhttps://maps.app.goo.gl/AbCdEf123");
        assertEquals(LocationLink.Kind.SHORT_LINK, R.Type);
        assertEquals("https://maps.app.goo.gl/AbCdEf123", R.Url);
        assertEquals("Zsolnay Kulturális Negyed", R.Label);
    }

    @Test
    public void OnlyShortLink() {
        LocationLink.Result R = LocationLink.Parse("https://maps.app.goo.gl/AbCdEf123");
        assertEquals(LocationLink.Kind.SHORT_LINK, R.Type);
        assertNull(R.Label);
    }

    @Test
    public void LongLinkUsesThePlacePosition() {
        // The exact place (!3d/!4d) wins over the center of the map view (@)
        String Url = "https://www.google.com/maps/place/Zsolnay+Kultur%C3%A1lis+Negyed/@46.0790,18.2470,17z/data=!3m1!4b1!4m6!3m5!1s0x0:0x0!8m2!3d46.0795126!4d18.2490231!16s";
        AssertPosition(LocationLink.ParseUrl(Url), 46.0795126, 18.2490231, "Zsolnay Kulturális Negyed");
    }

    @Test
    public void LongLinkViewCenter() {
        AssertPosition(LocationLink.ParseUrl("https://www.google.com/maps/@46.0736,18.2318,15z"), 46.0736, 18.2318, null);
    }

    @Test
    public void LinkWithQueryParameters() {
        AssertPosition(LocationLink.ParseUrl("https://maps.google.com/?q=46.0736,18.2318"), 46.0736, 18.2318, null);
        AssertPosition(LocationLink.ParseUrl("https://www.google.com/maps/dir/?api=1&destination=46.0736%2C18.2318"), 46.0736, 18.2318, null);
        LocationLink.Result R = LocationLink.ParseUrl("https://www.google.com/maps/search/?api=1&query=Pécs+Árkád");
        assertEquals(LocationLink.Kind.QUERY, R.Type);
        assertEquals("Pécs Árkád", R.Query);
    }

    @Test
    public void PlaceNameWithoutPosition() {
        LocationLink.Result R = LocationLink.ParseUrl("https://www.google.com/maps/place/Pécsi+Állatkert");
        assertEquals(LocationLink.Kind.QUERY, R.Type);
        assertEquals("Pécsi Állatkert", R.Query);
    }

    @Test
    public void ConsentPageCarriesTheLink() {
        String Url = "https://consent.google.com/m?continue=https://www.google.com/maps/place/Kert/data%3D!4m2!3m1!8m2!3d46.0358!4d18.2296%3Fentry%3Dtts&gl=HU";
        AssertPosition(LocationLink.ParseUrl(Url), 46.0358, 18.2296, "Kert");
    }

    @Test
    public void SharedTextLabelForLongLink() {
        LocationLink.Result R = LocationLink.Parse("Árkád Pécs\nhttps://www.google.com/maps/@46.0736,18.2318,15z");
        AssertPosition(R, 46.0736, 18.2318, "Árkád Pécs");
    }

    // ---- Plain text ----

    @Test
    public void PlainPositionAndAddress() {
        AssertPosition(LocationLink.Parse("46.0736, 18.2318"), 46.0736, 18.2318, null);
        LocationLink.Result R = LocationLink.Parse("Rákóczi út 15\nPécs");
        assertEquals(LocationLink.Kind.QUERY, R.Type);
        assertEquals("Rákóczi út 15, Pécs", R.Query);
        assertEquals("Rákóczi út 15", R.Label);
        // House number and the next number aren't a position
        assertEquals(LocationLink.Kind.QUERY, LocationLink.Parse("Ady Endre u. 5, 12").Type);
    }

    @Test
    public void OtherLinkIsNotAPlace() {
        assertEquals(LocationLink.Kind.QUERY, LocationLink.Parse("Nézd meg: https://example.com/x").Type);
        assertEquals(LocationLink.Kind.NONE, LocationLink.Parse("https://example.com/x").Type);
        assertEquals(LocationLink.Kind.NONE, LocationLink.Parse("  ").Type);
    }
}
