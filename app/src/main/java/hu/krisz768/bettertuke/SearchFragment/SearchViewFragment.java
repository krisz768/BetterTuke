package hu.krisz768.bettertuke.SearchFragment;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

import hu.krisz768.bettertuke.MainActivity;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabase;
import hu.krisz768.bettertuke.R;
import hu.krisz768.bettertuke.UserDatabase.Favorite;
import hu.krisz768.bettertuke.UserDatabase.UserDatabase;
import hu.krisz768.bettertuke.models.SearchResult;

public class SearchViewFragment extends Fragment {
    private static final String ALLITEM = "AllItem";
    private static final String PICKER = "Picker";
    private SearchResult[] mAllItem;
    private boolean mPicker;
    private SearchAdapter searchAdapter;
    private boolean Fav;

    // Addresses are searched a moment after typing stops (online), then put below the stops and lines
    private static final long ADDRESS_DELAY_MS = 450;
    private static final int ADDRESS_MIN_LENGTH = 3;
    private final Handler AddressHandler = new Handler(Looper.getMainLooper());
    private Runnable PendingAddressSearch;
    // Results of an older text arriving late are dropped
    private int AddressGeneration = 0;

    public SearchViewFragment() {

    }

    public static SearchViewFragment newInstance(SearchResult[] AllItem) {
        return newInstance(AllItem, false);
    }

    // Picker: choosing a place for the route planner ("My location" on top of the favorites)
    public static SearchViewFragment newInstance(SearchResult[] AllItem, boolean Picker) {
        SearchViewFragment fragment = new SearchViewFragment();
        Bundle args = new Bundle();
        args.putSerializable(ALLITEM, AllItem);
        args.putBoolean(PICKER, Picker);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            mAllItem = (SearchResult[]) getArguments().getSerializable(ALLITEM);
            mPicker = getArguments().getBoolean(PICKER);
        }

        Fav = true;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_search_view, container, false);

        RecyclerView recyclerView = view.findViewById(R.id.SearchResultRecView);
        RecyclerView.LayoutManager mLayoutManager = new LinearLayoutManager(getActivity());
        recyclerView.setLayoutManager(mLayoutManager);

        searchAdapter = new SearchAdapter(GetFavoriteStops(), getContext(), this, mPicker);
        recyclerView.setAdapter(searchAdapter);

        if (getContext() == null) {
            return view;
        }

        UserDatabase userDatabase = new UserDatabase(getContext());

        ItemTouchHelper.Callback callback = new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                // Only the favorite stops can be reordered
                if (target.getAdapterPosition() >= searchAdapter.FixedRows() && target.getItemViewType() == 1 && viewHolder.getItemViewType() == 1) {
                    searchAdapter.notifyItemMoved(viewHolder.getAdapterPosition(), target.getAdapterPosition());

                    int FirstId = userDatabase.GetId(((SearchAdapter.ViewHolderStop)viewHolder).GetStopId(), UserDatabase.FavoriteType.Stop);
                    int SecId = userDatabase.GetId(((SearchAdapter.ViewHolderStop)target).GetStopId(), UserDatabase.FavoriteType.Stop);

                    userDatabase.SwapId(FirstId, SecId);
                    return true;
                } else {
                    return false;
                }
            }

            @Override
            public int getDragDirs(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                return viewHolder.getAdapterPosition() >= searchAdapter.FixedRows() && viewHolder.getItemViewType() == 1 ? super.getDragDirs(recyclerView, viewHolder) : 0;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {

            }

            @Override
            public boolean isLongPressDragEnabled() {
                return Fav;
            }
        };

        ItemTouchHelper mItemTouchHelper = new ItemTouchHelper(callback);
        mItemTouchHelper.attachToRecyclerView(recyclerView);

        return view;
    }

    private SearchResult[] GetFavoriteStops() {
        if (getContext() == null) {
            return new SearchResult[0];
        }

        UserDatabase userDatabase = new UserDatabase(getContext());

        Favorite[] favorites = userDatabase.GetFavorites(UserDatabase.FavoriteType.Stop);

        List<SearchResult> searchResultList = new ArrayList<>();

        // Favorite places: in the route planner's picker above the favorite stops, in the normal
        // search under them
        List<SearchResult> placeList = new ArrayList<>();
        for (UserDatabase.FavoritePlace Place : userDatabase.GetFavoritePlaces()) {
            placeList.add(new SearchResult(SearchResult.SearchType.FavPlace, Place.Label, Place));
        }
        if (mPicker) {
            searchResultList.addAll(placeList);
        }

        for (Favorite favorite : favorites) {
            NewGTFSDatabase Dm = new NewGTFSDatabase(getContext());

            String StopName = Dm.GetStopName(favorite.getData());

            if (!(StopName.isEmpty() || StopName.equals("Err"))) {
                searchResultList.add(new SearchResult(SearchResult.SearchType.FavStop, "", favorite.getData()));
            }
        }

        if (!mPicker) {
            searchResultList.addAll(placeList);
        }

        SearchResult[] searchResults = new SearchResult[searchResultList.size()];
        searchResultList.toArray(searchResults);

        return searchResults;
    }

    // Long press on a favorite place: remove it from the favorites
    public void OnFavoritePlaceLongClick(UserDatabase.FavoritePlace Place) {
        if (getContext() == null) {
            return;
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(getContext())
                .setTitle(Place.Label)
                .setMessage(R.string.FavoritePlaceDeleteQuestion)
                .setPositiveButton(R.string.Delete, (dialog, which) -> {
                    new UserDatabase(getContext()).DeleteFavoritePlace(Place.Latitude, Place.Longitude);
                    if (searchAdapter != null && Fav) {
                        searchAdapter.UpdateResults(GetFavoriteStops(), true);
                        searchAdapter.notifyDataSetChanged();
                    }
                })
                .setNegativeButton(R.string.Cancel, null)
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        CancelAddressSearch();
    }

    private void CancelAddressSearch() {
        AddressGeneration++;
        if (PendingAddressSearch != null) {
            AddressHandler.removeCallbacks(PendingAddressSearch);
            PendingAddressSearch = null;
        }
    }

    private void ScheduleAddressSearch(String Text, SearchResult[] Local) {
        Context Ctx = getContext();
        if (Ctx == null || Text.trim().length() < ADDRESS_MIN_LENGTH || !AddressSearch.IsAvailable()) {
            return;
        }
        final Context AppCtx = Ctx.getApplicationContext();
        final int Gen = AddressGeneration;
        PendingAddressSearch = () -> new Thread(() -> {
            List<AddressSearch.AddressResult> Found = AddressSearch.Search(AppCtx, Text);
            AddressHandler.post(() -> ShowAddresses(Gen, Local, Found));
        }).start();
        AddressHandler.postDelayed(PendingAddressSearch, ADDRESS_DELAY_MS);
    }

    @SuppressLint("NotifyDataSetChanged")
    private void ShowAddresses(int Gen, SearchResult[] Local, List<AddressSearch.AddressResult> Found) {
        if (Gen != AddressGeneration || searchAdapter == null || !isAdded() || Found.isEmpty()) {
            return;
        }
        List<SearchResult> Combined = new ArrayList<>(java.util.Arrays.asList(Local));
        Combined.add(new SearchResult(SearchResult.SearchType.Label, getString(R.string.RoutePlannerAddresses), null));
        for (AddressSearch.AddressResult Address : Found) {
            Combined.add(new SearchResult(SearchResult.SearchType.Address, Address.Label(), Address));
        }
        searchAdapter.UpdateResults(Combined.toArray(new SearchResult[0]), false);
        searchAdapter.notifyDataSetChanged();
    }

    @SuppressLint("NotifyDataSetChanged")
    public void OnSearchTextChanged(String text) {
        CancelAddressSearch();
        if (searchAdapter != null) {
            if (text.equals("")) {
                Fav = true;
                searchAdapter.UpdateResults(GetFavoriteStops(), true);
                searchAdapter.notifyDataSetChanged();
                return;
            }

            Fav = false;
            List<SearchResult> ResultsList = new ArrayList<>();

            for (SearchResult searchResult : mAllItem) {
                if (Normalizer.normalize(searchResult.getSearchText(), Normalizer.Form.NFD).replaceAll("\\p{InCombiningDiacriticalMarks}+", "").toLowerCase().contains(Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{InCombiningDiacriticalMarks}+", "").toLowerCase())) {
                    ResultsList.add(searchResult);
                }
            }

            SearchResult[] Results = new SearchResult[ResultsList.size()];
            ResultsList.toArray(Results);

            searchAdapter.UpdateResults(Results, false);
            searchAdapter.notifyDataSetChanged();

            ScheduleAddressSearch(text, Results);
        }
    }

    public void OnResultClick(SearchResult searchResult) {
        if (getActivity() != null) {
            ((MainActivity)getActivity()).OnSearchResultClick(searchResult);
        }
    }
}