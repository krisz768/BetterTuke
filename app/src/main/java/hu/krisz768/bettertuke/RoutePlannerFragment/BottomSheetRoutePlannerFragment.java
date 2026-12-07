package hu.krisz768.bettertuke.RoutePlannerFragment;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import hu.krisz768.bettertuke.Database.BusPlaces;
import hu.krisz768.bettertuke.MainActivity;
import hu.krisz768.bettertuke.R;
import hu.krisz768.bettertuke.RoutePlanner.Journey;
import hu.krisz768.bettertuke.RoutePlanner.JourneyRef;
import hu.krisz768.bettertuke.RoutePlanner.ServiceDate;
import hu.krisz768.bettertuke.RoutePlanner.Timetable;
import hu.krisz768.bettertuke.ShareLinks;

// Bottom sheet of the route planner: leave / arrive and the time on top, the options below.
// The places come from the planner bar of MainActivity, which also keeps the state.
public class BottomSheetRoutePlannerFragment extends Fragment implements RouteJourneyAdapter.Callback {
    // With live data (today) the search runs again regularly, like the departure lists
    private static final int REFRESH_SECONDS = 30;

    private RouteJourneyAdapter Adapter;
    private ScheduledExecutorService UpdateLoop;
    // Results of an older search arriving late are dropped
    private int Generation = 0;
    private PlannerData.Outcome LastOutcome;
    private boolean ZoomOnNextMap = true;
    // The options shown (the outcome's, with the kept version of the chosen one if the search
    // can't build it any more) and the selected one
    private List<Journey> Shown = new ArrayList<>();
    private int SelectedIndex = 0;
    // The last version of the chosen option (RoutePlannerState.SelectedRef) and its reference: shown
    // with a notice when it can't be built any more, so a chosen journey never disappears
    private Journey PinnedJourney;
    private String PinnedFor;

    public BottomSheetRoutePlannerFragment() {
    }

    public static BottomSheetRoutePlannerFragment newInstance() {
        return new BottomSheetRoutePlannerFragment();
    }

    @Nullable
    private MainActivity Main() {
        Activity A = getActivity();
        return A instanceof MainActivity ? (MainActivity) A : null;
    }

    @Nullable
    private RoutePlannerState State() {
        MainActivity M = Main();
        return M == null ? null : M.GetPlannerState();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_bottom_sheet_route_planner, container, false);

        RecyclerView Results = view.findViewById(R.id.RoutePlannerResults);
        Results.setLayoutManager(new LinearLayoutManager(getContext()));
        Adapter = new RouteJourneyAdapter(requireContext(), this);
        Results.setAdapter(Adapter);
        Results.setItemAnimator(null);

        MaterialButtonToggleGroup Mode = view.findViewById(R.id.RoutePlannerTimeMode);
        Mode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                OnModeChanged(checkedId == R.id.RoutePlannerArrive);
            }
        });

        view.findViewById(R.id.RoutePlannerTimeButton).setOnClickListener(this::OnTimeButtonClick);

        UpdateHeader(view);
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        ZoomOnNextMap = true;
        Search(true);
        StartUpdateLoop();
    }

    @Override
    public void onStop() {
        super.onStop();
        if (UpdateLoop != null) {
            UpdateLoop.shutdown();
            UpdateLoop = null;
        }
    }

    private void StartUpdateLoop() {
        if (UpdateLoop != null) {
            return;
        }
        UpdateLoop = Executors.newScheduledThreadPool(1);
        UpdateLoop.scheduleWithFixedDelay(() -> {
            Activity A = getActivity();
            PlannerData.Outcome Last = LastOutcome;
            if (A != null && Last != null && Last.Today) {
                A.runOnUiThread(() -> Search(false));
            }
        }, REFRESH_SECONDS, REFRESH_SECONDS, TimeUnit.SECONDS);
    }

    // Called by MainActivity when a place changes
    public void Refresh() {
        ZoomOnNextMap = true;
        UpdateHeader(getView());
        Search(true);
    }

    // ---- Header ----

    private void UpdateHeader(@Nullable View view) {
        RoutePlannerState S = State();
        if (view == null || S == null) {
            return;
        }
        boolean FromBus = S.getFrom() != null && S.getFrom().getType() == PlannerPlace.Kind.Bus;

        MaterialButtonToggleGroup Mode = view.findViewById(R.id.RoutePlannerTimeMode);
        int Wanted = S.isArriveBy() && !FromBus ? R.id.RoutePlannerArrive : R.id.RoutePlannerDepart;
        if (Mode.getCheckedButtonId() != Wanted) {
            Mode.check(Wanted);
        }
        view.findViewById(R.id.RoutePlannerArrive).setEnabled(!FromBus);

        Button TimeButton = view.findViewById(R.id.RoutePlannerTimeButton);
        TimeButton.setEnabled(!FromBus);
        TimeButton.setText(FromBus || S.IsNow() ? getString(R.string.RoutePlannerNow) : TimeText(S.getDate(), S.getTime()));
        // After the layout pass the widths are known
        view.post(this::FitTimeButton);
    }

    // The time button next to leave / arrive, or below it (end aligned) when the two don't fit
    // in one line, e.g. with a date on a narrow phone
    private void FitTimeButton() {
        View view = getView();
        if (view == null) {
            return;
        }
        View Header = view.findViewById(R.id.RoutePlannerHeader);
        View Mode = view.findViewById(R.id.RoutePlannerTimeMode);
        View TimeButton = view.findViewById(R.id.RoutePlannerTimeButton);
        int Available = Header.getWidth() - Header.getPaddingLeft() - Header.getPaddingRight();
        if (Available <= 0 || Mode.getWidth() == 0) {
            return;
        }
        int Gap = Math.round(8 * getResources().getDisplayMetrics().density);
        TimeButton.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        boolean Fits = Mode.getWidth() + Gap + TimeButton.getMeasuredWidth() <= Available;

        ConstraintLayout.LayoutParams Params = (ConstraintLayout.LayoutParams) TimeButton.getLayoutParams();
        int TopToTop = Fits ? ConstraintLayout.LayoutParams.PARENT_ID : ConstraintLayout.LayoutParams.UNSET;
        int TopToBottom = Fits ? ConstraintLayout.LayoutParams.UNSET : R.id.RoutePlannerTimeMode;
        if (Params.topToTop != TopToTop || Params.topToBottom != TopToBottom) {
            Params.topToTop = TopToTop;
            Params.topToBottom = TopToBottom;
            TimeButton.setLayoutParams(Params);
        }
    }

    private static String TimeText(String Date, String Time) {
        if (Date == null || Date.equals(PlannerData.Today())) {
            return Time;
        }
        return Date.substring(4, 6) + ". " + Date.substring(6, 8) + ". " + Time;
    }

    private void OnModeChanged(boolean ArriveBy) {
        MainActivity M = Main();
        RoutePlannerState S = State();
        if (M == null || S == null || S.isArriveBy() == ArriveBy) {
            return;
        }
        if (ArriveBy && S.IsNow()) {
            // Arriving "now" makes no sense: half an hour from now, rounded up to 5 minutes
            Calendar Cal = Calendar.getInstance();
            Cal.add(Calendar.MINUTE, 30 + (5 - Cal.get(Calendar.MINUTE) % 5) % 5);
            M.SetPlannerTime(true, new SimpleDateFormat("yyyyMMdd", Locale.US).format(Cal.getTime()), String.format(Locale.US, "%02d:%02d", Cal.get(Calendar.HOUR_OF_DAY), Cal.get(Calendar.MINUTE)));
        } else {
            M.SetPlannerTime(ArriveBy, S.getDate(), S.getTime());
        }
        UpdateHeader(getView());
        Search(true);
    }

    private void OnTimeButtonClick(View Anchor) {
        RoutePlannerState S = State();
        if (S == null) {
            return;
        }
        if (S.isArriveBy()) {
            PickDate();
            return;
        }
        PopupMenu Popup = new PopupMenu(requireContext(), Anchor);
        Popup.getMenu().add(Menu.NONE, 1, 0, R.string.RoutePlannerNow);
        Popup.getMenu().add(Menu.NONE, 2, 1, R.string.RoutePlannerPickTime);
        Popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                MainActivity M = Main();
                if (M != null) {
                    M.SetPlannerTime(false, null, null);
                    UpdateHeader(getView());
                    Search(true);
                }
            } else {
                PickDate();
            }
            return true;
        });
        Popup.show();
    }

    private void PickDate() {
        RoutePlannerState S = State();
        long Selection = System.currentTimeMillis();
        if (S != null && S.getDate() != null) {
            try {
                SimpleDateFormat Utc = new SimpleDateFormat("yyyyMMdd", Locale.US);
                Utc.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date Parsed = Utc.parse(S.getDate());
                if (Parsed != null) {
                    Selection = Parsed.getTime();
                }
            } catch (Exception ignored) {
            }
        }
        MaterialDatePicker<Long> DatePicker = MaterialDatePicker.Builder.datePicker().setTitleText(getString(R.string.SelectDate)).setSelection(Selection).build();
        DatePicker.addOnPositiveButtonClickListener(selection -> {
            SimpleDateFormat Utc = new SimpleDateFormat("yyyyMMdd", Locale.US);
            Utc.setTimeZone(TimeZone.getTimeZone("UTC"));
            PickTime(Utc.format(new Date(selection)));
        });
        DatePicker.show(getChildFragmentManager(), "RoutePlannerDate");
    }

    private void PickTime(String Date) {
        RoutePlannerState S = State();
        Calendar Now = Calendar.getInstance();
        int Hour = Now.get(Calendar.HOUR_OF_DAY);
        int Minute = Now.get(Calendar.MINUTE);
        if (S != null && S.getTime() != null) {
            Hour = Integer.parseInt(S.getTime().split(":")[0]);
            Minute = Integer.parseInt(S.getTime().split(":")[1]);
        }
        MaterialTimePicker TimePicker = new MaterialTimePicker.Builder().setTimeFormat(TimeFormat.CLOCK_24H).setTitleText(getString(R.string.SelectTime)).setInputMode(MaterialTimePicker.INPUT_MODE_CLOCK).setHour(Hour).setMinute(Minute).build();
        TimePicker.addOnPositiveButtonClickListener(v -> {
            MainActivity M = Main();
            RoutePlannerState Current = State();
            if (M == null || Current == null) {
                return;
            }
            M.SetPlannerTime(Current.isArriveBy(), Date, String.format(Locale.US, "%02d:%02d", TimePicker.getHour(), TimePicker.getMinute()));
            UpdateHeader(getView());
            Search(true);
        });
        TimePicker.show(getChildFragmentManager(), "RoutePlannerTime");
    }

    // ---- Search ----

    private void ShowMessage(String Text, boolean Progress) {
        View view = getView();
        if (view == null) {
            return;
        }
        view.findViewById(R.id.RoutePlannerMessageBox).setVisibility(View.VISIBLE);
        ((ProgressBar) view.findViewById(R.id.RoutePlannerProgress)).setVisibility(Progress ? View.VISIBLE : View.GONE);
        TextView Message = view.findViewById(R.id.RoutePlannerMessage);
        Message.setText(Text);
        Message.setVisibility(Text == null ? View.GONE : View.VISIBLE);
        view.findViewById(R.id.RoutePlannerResults).setVisibility(View.GONE);
    }

    private void Search(boolean ShowProgress) {
        RoutePlannerState S = State();
        MainActivity M = Main();
        if (S == null || M == null || getView() == null) {
            return;
        }
        final int Gen = ++Generation;

        if (S.getFrom() == null || S.getTo() == null) {
            LastOutcome = null;
            ShowMessage(getString(R.string.RoutePlannerSelectPlaces), false);
            getView().findViewById(R.id.RoutePlannerInfo).setVisibility(View.GONE);
            M.SetPlannerMap(null, false);
            return;
        }
        if (ShowProgress) {
            ShowMessage(null, true);
        }

        final RoutePlannerState Copy = S.Copy();
        boolean NeedsLocation = Copy.getFrom().getType() == PlannerPlace.Kind.MyLocation || Copy.getTo().getType() == PlannerPlace.Kind.MyLocation;
        if (NeedsLocation) {
            GetMyLocation(Location -> RunSearch(Gen, Copy, Location));
        } else {
            RunSearch(Gen, Copy, null);
        }
    }

    private void RunSearch(int Gen, RoutePlannerState S, @Nullable LatLng Location) {
        final Context Ctx = getContext();
        if (Ctx == null) {
            return;
        }
        final Context AppCtx = Ctx.getApplicationContext();
        new Thread(() -> {
            PlannerData.Outcome Result;
            try {
                Result = PlannerData.Search(AppCtx, S, Location);
            } catch (Exception e) {
                Result = null;
            }
            final PlannerData.Outcome Outcome = Result;
            Activity A = getActivity();
            if (A != null) {
                A.runOnUiThread(() -> {
                    if (Gen == Generation && getView() != null) {
                        ShowOutcome(Outcome);
                    }
                });
            }
        }).start();
    }

    private void ShowOutcome(@Nullable PlannerData.Outcome Outcome) {
        View view = getView();
        MainActivity M = Main();
        RoutePlannerState S = State();
        if (view == null || M == null || S == null) {
            return;
        }
        LastOutcome = Outcome;

        TextView Info = view.findViewById(R.id.RoutePlannerInfo);
        Info.setVisibility(View.GONE);

        if (Outcome == null) {
            ShowMessage(getString(R.string.RoutePlannerError), false);
            M.SetPlannerMap(null, false);
            return;
        }

        switch (Outcome.Result) {
            case NoTimetable:
                ShowMessage(getString(R.string.RoutePlannerNoTimetable), false);
                M.SetPlannerMap(null, false);
                return;
            case NoLocation:
                ShowMessage(getString(R.string.RoutePlannerNoLocation), false);
                M.SetPlannerMap(null, false);
                return;
            case InvalidPlace:
                ShowMessage(getString(R.string.RoutePlannerInvalidPlace), false);
                M.SetPlannerMap(null, false);
                return;
            default:
                break;
        }

        // The chosen option stays (docs/links.md of the web project): the search finds or rebuilds
        // it; if it can't, the version shown last is kept among the others by departure
        String Ref = S.getSelectedRef();
        List<Journey> Journeys = new ArrayList<>(Outcome.Journeys);
        int Selected = -1;
        // The card with the notice: only the chosen journey (found, rebuilt or kept) gets it
        int NoticeIndex = -1;
        String PinNotice = null;
        if (Ref != null && Outcome.Notice != null && Outcome.Pinned < 0) {
            if (PinnedJourney != null && Ref.equals(PinnedFor)) {
                Selected = Journeys.size();
                for (int i = 0; i < Journeys.size(); i++) {
                    if (Journeys.get(i).DepartureTime() > PinnedJourney.DepartureTime()) {
                        Selected = i;
                        break;
                    }
                }
                Journeys.add(Selected, PinnedJourney);
                NoticeIndex = Selected;
            } else {
                // A shared journey that doesn't run: the other options, with the notice above them
                PinNotice = RouteJourneyAdapter.NoticeText(requireContext(), Outcome.Notice);
            }
        } else if (Ref != null && Outcome.Pinned >= 0) {
            Selected = Outcome.Pinned;
            NoticeIndex = Selected;
        }

        if (Outcome.Result == PlannerData.Outcome.Status.Problem && Selected < 0) {
            int Text;
            switch (Outcome.Problem) {
                case NoStopNearStart: Text = R.string.RoutePlannerNoStopNearStart; break;
                case NoStopNearDestination: Text = R.string.RoutePlannerNoStopNearDestination; break;
                case BusNotOnRoad: Text = R.string.RoutePlannerBusNotRunning; break;
                default: Text = R.string.RoutePlannerError; break;
            }
            ShowMessage(getString(Text), false);
            M.SetPlannerMap(null, false);
            return;
        }

        // Only the warning when there is no live data today (no line about the live data)
        List<String> InfoLines = new ArrayList<>();
        if (Outcome.Today && !(Outcome.Live && Outcome.Tt.Realtime != null)) {
            InfoLines.add(getString(R.string.RoutePlannerOfflineInfo));
        }
        if (PinNotice != null) {
            InfoLines.add(PinNotice);
        }

        if (Journeys.isEmpty()) {
            ShowMessage(PinNotice != null ? PinNotice : getString(S.isArriveBy() && S.getFrom().getType() != PlannerPlace.Kind.Bus ? R.string.RoutePlannerNoResultArrive : R.string.RoutePlannerNoResult), false);
            M.SetPlannerMap(null, false);
            return;
        }
        if (!InfoLines.isEmpty()) {
            Info.setVisibility(View.VISIBLE);
            Info.setText(TextUtils.join("\n", InfoLines));
        }

        view.findViewById(R.id.RoutePlannerMessageBox).setVisibility(View.GONE);
        view.findViewById(R.id.RoutePlannerResults).setVisibility(View.VISIBLE);

        if (Selected < 0) {
            // Nothing chosen yet: the first option, or arriving by a time the last one (leaving latest)
            Selected = S.isArriveBy() ? Journeys.size() - 1 : 0;
        } else if (Ref != null) {
            PinnedJourney = Journeys.get(Selected);
            PinnedFor = Ref;
        }
        Shown = Journeys;
        SelectedIndex = Selected;
        Adapter.SetData(Outcome.Tt, Journeys, Outcome.Now, Selected, NoticeIndex, Outcome.Notice);
        ((RecyclerView) view.findViewById(R.id.RoutePlannerResults)).scrollToPosition(Selected);
        UpdateMap(Outcome, Journeys.get(Selected));
    }

    private void UpdateMap(PlannerData.Outcome Outcome, Journey J) {
        final boolean Zoom = ZoomOnNextMap;
        ZoomOnNextMap = false;
        Context Ctx = getContext();
        if (Ctx == null) {
            return;
        }
        final Context AppCtx = Ctx.getApplicationContext();
        final int Gen = Generation;
        new Thread(() -> {
            PlannerData.MapData Data;
            try {
                Data = PlannerData.BuildMap(AppCtx, Outcome.Tt, J);
            } catch (Exception e) {
                Data = null;
            }
            final PlannerData.MapData Result = Data;
            Activity A = getActivity();
            if (A != null) {
                A.runOnUiThread(() -> {
                    MainActivity M = Main();
                    if (M != null && Gen == Generation) {
                        M.SetPlannerMap(Result, Zoom);
                    }
                });
            }
        }).start();
    }

    // ---- Share ----

    /**
     * The share button of the planner bar: the search with the selected option (r). The link has
     * a date and a time (the departure of the option when the search is for now), and instead of
     * "my location" the stop the option starts / ends at, the recipient is somewhere else.
     */
    public void Share() {
        RoutePlannerState S = State();
        View view = getView();
        if (S == null || view == null) {
            return;
        }
        PlannerPlace From = S.getFrom();
        PlannerPlace To = S.getTo();
        String Date = S.getDate() != null ? S.getDate() : PlannerData.Today();
        String Time = S.getTime();
        String Ref = null;

        // The list is hidden while a changed search runs, the last results are of the old one then
        PlannerData.Outcome Outcome = LastOutcome;
        boolean ResultsShown = view.findViewById(R.id.RoutePlannerResults).getVisibility() == View.VISIBLE;
        if (ResultsShown && Outcome != null && Outcome.Tt != null && SelectedIndex < Shown.size()) {
            Timetable Tt = Outcome.Tt;
            Journey Selected = Shown.get(SelectedIndex);
            Ref = Selected.Ref(Tt);

            Journey.Leg FirstRide = null;
            Journey.Leg LastRide = null;
            for (Journey.Leg L : Selected.DisplayLegs()) {
                if (L.Type == Journey.Leg.Kind.RIDE) {
                    if (FirstRide == null) {
                        FirstRide = L;
                    }
                    LastRide = L;
                }
            }
            if (FirstRide != null && From != null && From.getType() == PlannerPlace.Kind.MyLocation) {
                From = StopPlace(Tt, Tt.StopOf(FirstRide.Trip, FirstRide.BoardPosition), From);
            }
            if (LastRide != null && To != null && To.getType() == PlannerPlace.Kind.MyLocation) {
                To = StopPlace(Tt, Tt.StopOf(LastRide.Trip, LastRide.AlightPosition), To);
            }

            if (Time == null) {
                Calendar Departure = Calendar.getInstance(ServiceDate.TIME_ZONE, Locale.US);
                Departure.setTimeInMillis(Tt.ToEpoch(Selected.DepartureTime()) * 1000L);
                Date = ServiceDate.FromEpoch(Departure.getTimeInMillis() / 1000L);
                Time = String.format(Locale.US, "%02d:%02d", Departure.get(Calendar.HOUR_OF_DAY), Departure.get(Calendar.MINUTE));
            }
        }

        String Title = From != null && To != null ? From.getLabel() + " → " + To.getLabel() : getString(R.string.RoutePlanner);
        ShareLinks.Share(requireContext(), Title, ShareLinks.Plan(From, To, S.isArriveBy(), Date, Time, Ref));
    }

    // The whole stop (place) of a platform, Fallback if it has no place id
    private PlannerPlace StopPlace(Timetable Tt, int Stop, PlannerPlace Fallback) {
        try {
            int PlaceId = Integer.parseInt(Tt.StopCode(Stop));
            BusPlaces Place = MainActivity.GetBusPlaces(requireContext()).get(PlaceId);
            return PlannerPlace.OfStop(PlaceId, Place != null ? Place.getName().trim() : Tt.StopName(Stop));
        } catch (NumberFormatException e) {
            return Fallback;
        }
    }

    // ---- Adapter callbacks ----

    @Override
    public void OnJourneyClick(int Index) {
        MainActivity M = Main();
        PlannerData.Outcome Outcome = LastOutcome;
        if (M == null || Outcome == null || Index >= Shown.size()) {
            return;
        }
        // Chosen: kept from now on (a refresh running now still has the old choice: dropped)
        Generation++;
        Journey J = Shown.get(Index);
        String Ref = J.Ref(Outcome.Tt);
        M.SetPlannerSelectedRef(Ref);
        PinnedJourney = J;
        PinnedFor = Ref;
        SelectedIndex = Index;
        Adapter.SetSelected(Index);
        ZoomOnNextMap = true;
        UpdateMap(Outcome, J);
    }

    @Override
    public void OnTripClick(Timetable.Trip Trip) {
        MainActivity M = Main();
        if (M != null) {
            M.TrackBus(Trip.TripId, Trip.ServiceDate);
        }
    }

    @Override
    public void OnStopClick(String StopId) {
        MainActivity M = Main();
        if (M != null) {
            M.SelectStop(StopId, true);
        }
    }

    // ---- Location ----

    private interface LocationCallback {
        void Done(@Nullable LatLng Location);
    }

    @SuppressLint("MissingPermission")
    private void GetMyLocation(LocationCallback Callback) {
        Activity A = getActivity();
        if (A == null || (ActivityCompat.checkSelfPermission(A, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(A, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)) {
            Callback.Done(null);
            return;
        }
        com.google.android.gms.location.FusedLocationProviderClient Client = LocationServices.getFusedLocationProviderClient(A);
        Client.getLastLocation().addOnSuccessListener(Last -> {
            if (Last != null && System.currentTimeMillis() - Last.getTime() < 2 * 60 * 1000) {
                Callback.Done(new LatLng(Last.getLatitude(), Last.getLongitude()));
                return;
            }
            Client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, new CancellationTokenSource().getToken())
                    .addOnSuccessListener(Current -> {
                        if (Current != null) {
                            Callback.Done(new LatLng(Current.getLatitude(), Current.getLongitude()));
                        } else {
                            Callback.Done(Last != null ? new LatLng(Last.getLatitude(), Last.getLongitude()) : null);
                        }
                    })
                    .addOnFailureListener(e -> Callback.Done(Last != null ? new LatLng(Last.getLatitude(), Last.getLongitude()) : null));
        }).addOnFailureListener(e -> Callback.Done(null));
    }
}
