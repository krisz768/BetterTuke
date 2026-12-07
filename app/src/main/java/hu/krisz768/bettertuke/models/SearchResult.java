package hu.krisz768.bettertuke.models;

import java.io.Serializable;

public class SearchResult implements Serializable {
    private final SearchType Type;
    private final String SearchText;
    private final Object Data;

    public SearchResult(SearchType type, String searchText, Object data) {
        Type = type;
        SearchText = searchText;
        Data = data;
    }

    public SearchType getType() {
        return Type;
    }

    public String getSearchText() {
        return SearchText;
    }

    public Object getData() {
        return Data;
    }

    public enum SearchType {
        Stop,
        FavStop,
        Line,
        Map,
        // Route planner place picker: the GPS position
        MyLocation,
        // Route planner place picker: choose a stop or a point on the map
        PickOnMap,
        // Address found by the geocoder (data: AddressSearch.AddressResult)
        Address,
        // Section label inside the results (text: SearchText)
        Label,
        // Favorite place of the map (data: UserDatabase.FavoritePlace): route planning to it
        FavPlace
    }
}
