package hu.krisz768.bettertuke.SearchFragment;

import static android.view.View.GONE;
import static android.view.View.INVISIBLE;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import hu.krisz768.bettertuke.Database.BusNum;
import hu.krisz768.bettertuke.Database.BusPlaces;
import hu.krisz768.bettertuke.HelperProvider;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabase;
import hu.krisz768.bettertuke.R;
import hu.krisz768.bettertuke.UserDatabase.UserDatabase;
import hu.krisz768.bettertuke.models.SearchResult;

public class SearchAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder>{
    private SearchResult[] Results;
    private final Context ctx;
    private final SearchViewFragment Callback;
    private boolean Fav;
    // Route planner place picker: "My location" and "Choose on map" on top, no lines
    private final boolean Picker;

    public static class ViewHolderStop extends RecyclerView.ViewHolder {
        private final ImageView icon;
        private final TextView StopName;
        private final View view;
        private String StopId;

        public ViewHolderStop(View view) {
            super(view);
            icon = view.findViewById(R.id.SearchStopIcon);
            StopName = view.findViewById(R.id.SearchBusStopName);
            this.view = view;
        }

        public void setData(BusPlaces stop, SearchViewFragment Callback) {
            icon.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapStopSelected));
            StopName.setText(stop.getName());
            view.setOnClickListener(view -> Callback.OnResultClick(new SearchResult(SearchResult.SearchType.Stop, "", stop)));
        }

        public void setFavData(String StopId, Context ctx, SearchViewFragment Callback) {
            this.StopId = StopId;
            icon.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapStopSelected));

            NewGTFSDatabase Dm = new NewGTFSDatabase(ctx);

            String StopName = Dm.GetStopName(StopId);
            String StopNum = HelperProvider.GetStopDirectionString(ctx,StopId);

            this.StopName.setText(ctx.getString(R.string.BusStopNameWithNum, StopName.trim(), StopNum));



            view.setOnClickListener(view -> Callback.OnResultClick(new SearchResult(SearchResult.SearchType.FavStop, "", StopId)));
        }

        public void setMyLocation(Context ctx, SearchViewFragment Callback) {
            StopId = null;
            icon.setImageResource(R.drawable.ic_route_my_location);
            TypedValue typedValue = new TypedValue();
            ctx.getTheme().resolveAttribute(androidx.appcompat.R.attr.colorPrimary, typedValue, true);
            icon.setImageTintList(ColorStateList.valueOf(typedValue.resourceId != 0 ? ContextCompat.getColor(ctx, typedValue.resourceId) : typedValue.data));
            StopName.setText(R.string.RoutePlannerMyLocation);
            view.setOnClickListener(view -> Callback.OnResultClick(new SearchResult(SearchResult.SearchType.MyLocation, "", null)));
        }

        public void setPickOnMap(Context ctx, SearchViewFragment Callback) {
            StopId = null;
            icon.setImageResource(R.drawable.ic_route_pick_on_map);
            TypedValue typedValue = new TypedValue();
            ctx.getTheme().resolveAttribute(androidx.appcompat.R.attr.colorPrimary, typedValue, true);
            icon.setImageTintList(ColorStateList.valueOf(typedValue.resourceId != 0 ? ContextCompat.getColor(ctx, typedValue.resourceId) : typedValue.data));
            StopName.setText(R.string.RoutePlannerPickOnMap);
            view.setOnClickListener(view -> Callback.OnResultClick(new SearchResult(SearchResult.SearchType.PickOnMap, "", null)));
        }

        public void setFavoritePlace(UserDatabase.FavoritePlace Place, SearchViewFragment Callback) {
            StopId = null;
            icon.setImageTintList(null);
            icon.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.LocationPin));
            StopName.setText(Place.Label);
            view.setOnClickListener(view -> Callback.OnResultClick(new SearchResult(SearchResult.SearchType.FavPlace, Place.Label, Place)));
            view.setOnLongClickListener(view -> {
                Callback.OnFavoritePlaceLongClick(Place);
                return true;
            });
        }

        public void setAddress(AddressSearch.AddressResult Address, Context ctx, SearchViewFragment Callback) {
            StopId = null;
            icon.setImageResource(R.drawable.ic_route_place);
            TypedValue typedValue = new TypedValue();
            ctx.getTheme().resolveAttribute(androidx.appcompat.R.attr.colorPrimary, typedValue, true);
            icon.setImageTintList(ColorStateList.valueOf(typedValue.resourceId != 0 ? ContextCompat.getColor(ctx, typedValue.resourceId) : typedValue.data));
            StopName.setText(Address.Label());
            view.setOnClickListener(view -> Callback.OnResultClick(new SearchResult(SearchResult.SearchType.Address, Address.Label(), Address)));
        }

        public String GetStopId() {
            return StopId;
        }
    }

    public static class ViewHolderLine extends RecyclerView.ViewHolder {
        private final TextView Number;
        private final TextView Description;
        private final View view;

        public ViewHolderLine(View view) {
            super(view);
            Number = view.findViewById(R.id.ScheduleLineNum);
            Description = view.findViewById(R.id.SearchBusStopName);
            this.view = view;
        }

        public void setData(BusNum busNum, Context ctx, SearchViewFragment Callback) {
            TypedValue typedValue = new TypedValue();
            ctx.getTheme().resolveAttribute(com.google.android.material.R.attr.colorOnPrimary, typedValue, true);

            Number.setTextColor(ContextCompat.getColor(ctx, typedValue.resourceId));
            Number.setText(busNum.getLineName());
            Description.setText(busNum.getLineDesc());

            view.setOnClickListener(view -> Callback.OnResultClick(new SearchResult(SearchResult.SearchType.Line, "", busNum)));
        }
    }

    public static class ViewHolderLabel extends RecyclerView.ViewHolder {
        private final TextView Label;

        public ViewHolderLabel(View view) {
            super(view);
            Label = view.findViewById(R.id.labelText);
        }

        public void setData(String LabelText) {
            Label.setText(LabelText);
        }
    }

    public SearchAdapter(SearchResult[] Results, Context ctx, SearchViewFragment Callback, boolean Picker) {
        this.Results = Results;
        this.ctx = ctx;
        this.Callback = Callback;
        this.Fav = true;
        this.Picker = Picker;
    }

    // Rows before the favorites that can't be moved: the label (and "My location", "Choose on
    // map" in the picker)
    public int FixedRows() {
        if (!Fav) {
            return 0;
        }
        return Picker ? 3 : 1;
    }

    public void UpdateResults(SearchResult[] Results, boolean Fav) {
        this.Results = Results;
        this.Fav = Fav;
    }

    @Override
    public int getItemViewType(int position) {
        if (Fav) {
            if (Picker && position == 0) {
                return 4;
            } else if (Picker && position == 1) {
                return 8;
            } else if (position == FixedRows() - 1) {
                return -1;
            } else {
                return Results[position - FixedRows()].getType() == SearchResult.SearchType.FavPlace ? 7 : 1;
            }
        } else {
            switch (Results[position].getType()) {
                case Stop:
                    return 0;
                case Line:
                    return 2;
                case Map:
                    return 3;
                case Address:
                    return 5;
                case Label:
                    return 6;
            }
        }

        return 0;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup viewGroup, int viewType) {
        switch (viewType) {
            case 0:
            case 1:
            case 4:
            case 5:
            case 7:
            case 8:
                View StopView = LayoutInflater.from(viewGroup.getContext())
                        .inflate(R.layout.search_stop_recview, viewGroup, false);

                return new SearchAdapter.ViewHolderStop(StopView);

            case 2:
                View LineView = LayoutInflater.from(viewGroup.getContext())
                        .inflate(R.layout.schedule_line_list_recview, viewGroup, false);

                return new SearchAdapter.ViewHolderLine(LineView);
            case -1:
            default:
                View ErrView = LayoutInflater.from(viewGroup.getContext())
                        .inflate(R.layout.recview_label, viewGroup, false);

                return new SearchAdapter.ViewHolderLabel(ErrView);
        }
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder viewHolder, final int position) {
        switch (viewHolder.getItemViewType()) {
            case -1:
                ((ViewHolderLabel)viewHolder).setData(ctx.getString(R.string.FavoriteText));
                break;
            case 0:
                ((ViewHolderStop)viewHolder).setData((BusPlaces) Results[position].getData(), Callback);
                break;
            case 1:
                ((ViewHolderStop)viewHolder).setFavData((String)Results[position - FixedRows()].getData(), ctx, Callback);
                break;
            case 4:
                ((ViewHolderStop)viewHolder).setMyLocation(ctx, Callback);
                break;
            case 8:
                ((ViewHolderStop)viewHolder).setPickOnMap(ctx, Callback);
                break;
            case 5:
                ((ViewHolderStop)viewHolder).setAddress((AddressSearch.AddressResult) Results[position].getData(), ctx, Callback);
                break;
            case 6:
                ((ViewHolderLabel)viewHolder).setData(Results[position].getSearchText());
                break;
            case 7:
                ((ViewHolderStop)viewHolder).setFavoritePlace((UserDatabase.FavoritePlace) Results[position - FixedRows()].getData(), Callback);
                break;
            case 2:
                ((ViewHolderLine)viewHolder).setData((BusNum) Results[position].getData(), ctx, Callback);
                break;
        }
    }

    @Override
    public int getItemCount() {
        if (Fav) {
            return Results.length + FixedRows();
        } else {
            return Results.length;
        }
    }
}