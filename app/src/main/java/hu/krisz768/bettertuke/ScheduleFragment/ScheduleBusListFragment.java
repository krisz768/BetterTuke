package hu.krisz768.bettertuke.ScheduleFragment;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.os.Parcelable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import hu.krisz768.bettertuke.Database.BusNum;
import hu.krisz768.bettertuke.HelperProvider;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabase;
import hu.krisz768.bettertuke.R;
import hu.krisz768.bettertuke.ScheduleActivity;
import hu.krisz768.bettertuke.UserDatabase.Favorite;
import hu.krisz768.bettertuke.UserDatabase.UserDatabase;

public class ScheduleBusListFragment extends Fragment {
    private static final String STOPID= "StopId";
    private String mStopId;
    // Scroll position of the list when a line was opened, restored when coming back from the back stack
    private Parcelable mScrollPosition;
    private RecyclerView.LayoutManager mLayoutManager;
    private RecyclerView mRecyclerView;
    // Line shown in the detail pane (two-pane mode), highlighted in the list
    private String mSelectedLine;
    private boolean mScrollToSelectedLine = false;
    // The share button of the title: hidden while a line is shown next to the list (two panes), so
    // only the button of the shown schedule is there (web: schedule-line-list shareShown)
    private boolean mShareShown = true;

    public ScheduleBusListFragment() {

    }

    public static ScheduleBusListFragment newInstance(String StopId) {
        ScheduleBusListFragment fragment = new ScheduleBusListFragment();
        Bundle args = new Bundle();
        args.putString(STOPID, StopId);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            mStopId = getArguments().getString(STOPID);
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_schedule_bus_list, container, false);

        if(getContext() == null) {
            return view;
        }

        View ShareButton = view.findViewById(R.id.ScheduleListShareButton);
        ShareButton.setOnClickListener(v -> {
            if (getActivity() instanceof ScheduleActivity) {
                ((ScheduleActivity) getActivity()).ShareSchedule(null, null, null);
            }
        });
        ShareButton.setVisibility(mShareShown ? View.VISIBLE : View.INVISIBLE);

        NewGTFSDatabase NDm = new NewGTFSDatabase(getContext());
        BusNum[] busNums;
        if (mStopId.equals("-1")) {
            busNums = NDm.GetActiveBusLines();
        } else{
            busNums = NDm.GetActiveBusLinesFromStop(mStopId);
            String StopName = NDm.GetStopName(mStopId);
            String StopNum = HelperProvider.GetStopDirectionString(getContext(), mStopId);

            ((TextView)view.findViewById(R.id.ScheduleTargetText)).setText(getString(R.string.BusStopNameWithNum, StopName.trim(), StopNum));
        }

        UserDatabase userDatabase = new UserDatabase(getContext());

        Favorite[] favorites = userDatabase.GetFavorites(UserDatabase.FavoriteType.Line);

        List<BusNum> favoriteBusNumList = new ArrayList<>();

        for (Favorite favorite : favorites) {
            for (BusNum busNum : busNums) {
                if (favorite.getData().equals(busNum.getLineName())) {
                    favoriteBusNumList.add(busNum);
                    break;
                }
            }
        }

        BusNum[] favoriteBusNum = new BusNum[favoriteBusNumList.size()];
        favoriteBusNumList.toArray(favoriteBusNum);

        ScheduleBusListAdapter Sbla = new ScheduleBusListAdapter(busNums, favoriteBusNum, getContext(), this);

        RecyclerView BusLineRecv = view.findViewById(R.id.ScheduleBusLineRec);
        mRecyclerView = BusLineRecv;
        mLayoutManager = new LinearLayoutManager(getActivity());
        BusLineRecv.setLayoutManager(mLayoutManager);
        BusLineRecv.setAdapter(Sbla);
        if (mScrollPosition != null) {
            mLayoutManager.onRestoreInstanceState(mScrollPosition);
        }
        ScrollToSelectedLineIfRequested();

        ItemTouchHelper.Callback callback = new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                if (target.getAdapterPosition() < favoriteBusNum.length+1 && target.getAdapterPosition() != 0) {
                    Sbla.notifyItemMoved(viewHolder.getAdapterPosition(), target.getAdapterPosition());

                    int FirstId = userDatabase.GetId(((ScheduleBusListAdapter.ViewHolderLine)viewHolder).GetName(), UserDatabase.FavoriteType.Line);
                    int SecId = userDatabase.GetId(((ScheduleBusListAdapter.ViewHolderLine)target).GetName(), UserDatabase.FavoriteType.Line);

                    userDatabase.SwapId(FirstId, SecId);
                    return true;
                } else {
                    return false;
                }
            }

            @Override
            public int getDragDirs(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                return viewHolder.getAdapterPosition() < favoriteBusNum.length+1 && viewHolder.getAdapterPosition() != 0 ? super.getDragDirs(recyclerView, viewHolder) : 0;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {

            }

            @Override
            public boolean isLongPressDragEnabled() {

                return favoriteBusNum.length > 0;
            }
        };

        ItemTouchHelper mItemTouchHelper = new ItemTouchHelper(callback);
        mItemTouchHelper.attachToRecyclerView(BusLineRecv);

        return view;
    }

    public void SetSelectedLine(String Line) {
        if (Line == null ? mSelectedLine == null : Line.equals(mSelectedLine)) {
            return;
        }

        mSelectedLine = Line;
        if (mRecyclerView != null && mRecyclerView.getAdapter() != null) {
            mRecyclerView.getAdapter().notifyItemRangeChanged(0, mRecyclerView.getAdapter().getItemCount());
        }
    }

    // Invisible, not gone: the texts of the title don't move
    public void SetShareShown(boolean Shown) {
        mShareShown = Shown;
        View view = getView();
        if (view != null) {
            view.findViewById(R.id.ScheduleListShareButton).setVisibility(Shown ? View.VISIBLE : View.INVISIBLE);
        }
    }

    // Scrolls the list to the selected line (e.g. the screen was opened on a line)
    public void ScrollToSelectedLine() {
        mScrollToSelectedLine = true;
        ScrollToSelectedLineIfRequested();
    }

    private void ScrollToSelectedLineIfRequested() {
        if (!mScrollToSelectedLine || mSelectedLine == null || mRecyclerView == null || !(mRecyclerView.getAdapter() instanceof ScheduleBusListAdapter)) {
            return;
        }
        mScrollToSelectedLine = false;

        int position = ((ScheduleBusListAdapter) mRecyclerView.getAdapter()).GetPosition(mSelectedLine);
        if (position >= 0) {
            mRecyclerView.scrollToPosition(position);
        }
    }

    public String GetSelectedLine() {
        return mSelectedLine;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mRecyclerView = null;
    }

    public void OnLineClick(String Line) {
        ScheduleActivity activity = (ScheduleActivity) getActivity();
        if (activity != null) {
            activity.runOnUiThread(() -> {
                mScrollPosition = mLayoutManager.onSaveInstanceState();
                activity.selectLine(Line);
            });
        }
    }
}