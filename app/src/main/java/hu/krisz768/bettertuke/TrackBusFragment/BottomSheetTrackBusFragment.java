package hu.krisz768.bettertuke.TrackBusFragment;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;

import androidx.fragment.app.Fragment;

import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.maps.model.LatLng;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import hu.krisz768.bettertuke.Database.BusLine;
import hu.krisz768.bettertuke.Database.BusStops;
import hu.krisz768.bettertuke.HelperProvider;
import hu.krisz768.bettertuke.MainActivity;
import hu.krisz768.bettertuke.NewApiInterface.GTFSRProvider;
import hu.krisz768.bettertuke.R;
import hu.krisz768.bettertuke.RoutePlannerFragment.PlannerPlace;
import hu.krisz768.bettertuke.ShareLinks;
import hu.krisz768.bettertuke.UserDatabase.UserDatabase;
import hu.krisz768.bettertuke.api_interface.models.TrackBusRespModel;
import hu.krisz768.bettertuke.models.BusAttributes;

public class BottomSheetTrackBusFragment extends Fragment {
    private static final String STOP = "Stop";
    private static final String LINEOBJ = "LineObj";
    private String mStop;
    private BusLine mBusLine;
    private TrackBusListFragment TrackBusFragment;
    private TextView PlateNumber;
    private TextView BusType;
    private TextView Articulated;
    private TextView Doors;
    private ImageView Electric;
    private ImageView LowFloor;
    private ImageView AirConditioner;
    private ImageView Wifi;
    private ImageView Usb;
    private TextView BusText;
    private HashMap<String, BusStops> mStopList;
    private boolean BusAttributesVisible = false;
    private ScheduledExecutorService UpdateLoop;
    private TrackBusRespModel RecentBusPosition;
    private boolean IsOldDataWarnDisplayed = false;
    private boolean FirstDataLoose = false;
    private boolean FirstBusUpdate = true;

    public BottomSheetTrackBusFragment() {

    }

    public static BottomSheetTrackBusFragment newInstance(String Stop, BusLine LineObj) {
        BottomSheetTrackBusFragment fragment = new BottomSheetTrackBusFragment();
        Bundle args = new Bundle();
        args.putString(STOP, Stop);
        args.putSerializable(LINEOBJ, LineObj);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            mStop = getArguments().getString(STOP);
            mBusLine = (BusLine) getArguments().getSerializable(LINEOBJ);
        }

        mStopList = MainActivity.GetBusStops(requireContext());

        if (mStopList == null) {
            mStopList = BusStops.GetAllStops(this.getContext());
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_bottom_sheet_track_bus, container, false);
        TextView BusNum = view.findViewById(R.id.TrackBusNumber);
        BusText = view.findViewById(R.id.TrackBusName);

        BusNum.setText(mBusLine.getRouteInfo().getLineNum());
        int WhiteColor = Color.rgb(255,255,255);
        BusNum.setTextColor(WhiteColor);

        BusText.setText(mBusLine.getRouteInfo().getLineName());

        // Planning from the bus the passenger is on: only for the run of today (live position)
        View RouteButton = view.findViewById(R.id.TrackBusRouteButton);
        if (mBusLine.getDate() != null) {
            RouteButton.setVisibility(View.GONE);
        }
        RouteButton.setOnClickListener(v -> {
            Activity activity = getActivity();
            if (activity instanceof MainActivity) {
                String Label = getString(R.string.RoutePlannerBusLabel, mBusLine.getRouteInfo().getLineNum(), mBusLine.getRouteInfo().getLineName());
                ((MainActivity) activity).OpenRoutePlanner(PlannerPlace.OfBus(mBusLine.getLineId(), null, Label), null);
            }
        });

        // The link of the run (with its day, no date means today) and the stop the user came from
        view.findViewById(R.id.TrackBusShareButton).setOnClickListener(v -> {
            String Date = mBusLine.getDate() != null ? mBusLine.getDate() : new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
            ShareLinks.Share(requireContext(), getString(R.string.BusText, mBusLine.getRouteInfo().getLineNum()), ShareLinks.Trip(mBusLine.getLineId(), Date, mStop));
        });

        findBusAttributes(view);

        if (mBusLine.getDate() == null) {
            StartUpdateThread();
        } else {
            new Thread(() -> {
                try {
                    Thread.sleep(600);
                } catch (InterruptedException ignored) {

                }
                Activity activity = getActivity();
                if  (activity != null) {
                    activity.runOnUiThread(() -> ((MainActivity)activity).BusPositionMarker(null));

                }
            }).start();


            TrackBusFragment = TrackBusListFragment.newInstance(mBusLine, mStop, null);
            getChildFragmentManager().beginTransaction()
                    .replace(R.id.BusTrackFragmentView, TrackBusFragment)
                    .commit();
        }

        Context ctx = getContext();

        if (ctx != null) {
            UserDatabase userDatabase = new UserDatabase(ctx);
            String AdEnabled = userDatabase.GetPreference("AdEnabled");
            AdView mAdView = view.findViewById(R.id.adView1_5);
            if (AdEnabled != null && AdEnabled.equals("true") && HelperProvider.IsAdConsentOk()){

                AdRequest adRequest = new AdRequest.Builder().build();
                mAdView.loadAd(adRequest);
            }else {
                mAdView.setVisibility(View.GONE);
            }
        }



        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        StartUpdateThread();
    }

    @Override
    public void onStop() {
        super.onStop();
        UpdateLoop.shutdown();
    }

    private void StartUpdateThread() {
        if (UpdateLoop != null) {
            if (!UpdateLoop.isShutdown()){
                return;
            }
        }

        GTFSRProvider GTFSRProvider_ = new GTFSRProvider(this.getActivity());

        UpdateLoop = Executors.newScheduledThreadPool(1);
        UpdateLoop.scheduleWithFixedDelay(() -> GetBusPosition(GTFSRProvider_), 0, 2, TimeUnit.SECONDS);
    }

    @SuppressLint("UseCompatLoadingForDrawables")
    private void GetBusPosition(GTFSRProvider GTFSRProvider_) {
        try {
            if (mBusLine.getDate() != null) {
                UpdateLoop.shutdown();
                return;
            }

            TrackBusRespModel BusPosition = GTFSRProvider_.getBusLocation(mBusLine.getLineId());
            if (getView() == null) {
                return;
            }
            TextView BusNum = getView().findViewById(R.id.TrackBusNumber);

            Activity activity = getActivity();

            if (BusPosition != null) {
                FirstDataLoose = true;
                if (activity != null) {
                    if (BusPosition.getBusNameByStop() != null) {
                        BusText.setText(BusPosition.getBusNameByStop());
                    }

                    Calendar calendar = Calendar.getInstance();
                    calendar.add(Calendar.MINUTE, -1);
                    if (BusPosition.getLastUpdate().after(calendar.getTime())) {
                        activity.runOnUiThread(() -> BusNum.setBackground(activity.getDrawable(R.drawable.bus_number_background_active)));
                        IsOldDataWarnDisplayed = false;
                    } else {
                        activity.runOnUiThread(() -> {
                            BusNum.setBackground(activity.getDrawable(R.drawable.bus_number_background_warn));
                            if (!IsOldDataWarnDisplayed) {
                                Toast.makeText(activity ,R.string.TrackOldDataWarm, Toast.LENGTH_LONG).show();
                                IsOldDataWarnDisplayed = true;
                            }
                        });
                    }

                }
                if (!BusAttributesVisible) {
                    if (activity != null){
                        activity.runOnUiThread(() -> showBusAttributes(HelperProvider.getBusAttributes(activity,BusPosition.getLicensePlateNumber())));

                        BusAttributesVisible = true;
                    }
                }
            } else {
                if (FirstDataLoose) {
                    FirstDataLoose = false;
                    return;
                }
                if (activity != null) {
                    BusAttributesVisible = false;
                    activity.runOnUiThread(() -> BusNum.setBackground(activity.getDrawable(R.drawable.bus_number_background_inactive)));

                    activity.runOnUiThread(this::hideBusAttributes);

                    if (FirstBusUpdate) {
                        BusStops SelectedStop = null;
                        BusStops FirstStop = null;

                        for (BusStops busStops : mStopList.values()) {
                            if (busStops.getId().equals(mStop)) {
                                SelectedStop = busStops;
                            }
                            if (busStops.getId().equals(mBusLine.getStops()[0].getStopId())) {
                                FirstStop = busStops;
                            }
                        }

                        final BusStops FSelectedStop = SelectedStop;
                        final BusStops FFirstStop = FirstStop;

                        if (SelectedStop != null && FirstStop != null) {
                            activity.runOnUiThread(() -> ((MainActivity)activity).ZoomClose(new LatLng(FSelectedStop.getGpsLatitude(), FSelectedStop.getGpsLongitude()), new LatLng(FFirstStop.getGpsLatitude(), FFirstStop.getGpsLongitude())));
                        }
                    }

                    if (mBusLine.getCTrip() != null) {
                        Calendar Now = Calendar.getInstance();
                        int CurrentHour = Now.get(Calendar.HOUR_OF_DAY);
                        int CurrentMinute = Now.get(Calendar.MINUTE);

                        if ((mBusLine.getDepartureHour() == CurrentHour && CurrentMinute > mBusLine.getDepartureMinute()) || mBusLine.getDepartureHour() < CurrentHour) {
                            Boolean IsCBusStarted = GTFSRProvider_.getIsBusHasStarted(mBusLine.getCTrip().getLineId());

                            if (IsCBusStarted != null && IsCBusStarted) {
                                activity.runOnUiThread(() -> ((MainActivity)activity).TrackBus(mBusLine.getCTrip().getLineId(), mBusLine.getDate()));
                            }
                        }
                    }
                }
            }

            if (activity != null) {
                activity.runOnUiThread(() -> {
                    if (TrackBusFragment != null) {
                        ((MainActivity)activity).BusPositionMarker(BusPosition != null ? new LatLng(BusPosition.getGpsLatitude(), BusPosition.getGpsLongitude()) : null);
                    }
                });
            }

            if (TrackBusFragment == null) {
                TrackBusFragment = TrackBusListFragment.newInstance(mBusLine, mStop, BusPosition);
                getChildFragmentManager().beginTransaction()
                        .replace(R.id.BusTrackFragmentView, TrackBusFragment)
                        .commit();
            } else if (activity != null){
                activity.runOnUiThread(() -> {
                    if (TrackBusFragment != null) {
                        TrackBusFragment.UpdateData(BusPosition);
                        MainActivity mainActivity = (MainActivity)getActivity();
                        if (mainActivity != null) {
                            if (((MainActivity)getActivity()).IsBottomSheetHalfExpanded()) {
                                TrackBusFragment.scrollSmoothTo();
                            }

                            if (RecentBusPosition != null && BusPosition != null) {
                                if (RecentBusPosition.getStopNumber() != BusPosition.getStopNumber()) {
                                    if (!((MainActivity)getActivity()).isUserTouchedMap()) {
                                        ((MainActivity)getActivity()).ZoomTo(new LatLng(BusPosition.getGpsLatitude(), BusPosition.getGpsLongitude()));
                                    }
                                }
                            }
                            RecentBusPosition = BusPosition;
                        }
                    }
                });
            }
        } catch (Exception e) {
            Log.e("Update bus pos error", e.toString());
        }

        FirstBusUpdate = false;
    }

    private void findBusAttributes(View view)
    {
        try {
            PlateNumber = view.findViewById(R.id.PlateNumber);
            BusType = view.findViewById(R.id.BusType);
            Articulated = view.findViewById(R.id.Articulated);
            Doors = view.findViewById(R.id.Doors);
            Electric = view.findViewById(R.id.Electric);
            LowFloor = view.findViewById(R.id.LowFloor);
            AirConditioner = view.findViewById(R.id.AirConditioner);
            Wifi = view.findViewById(R.id.Wifi);
            Usb = view.findViewById(R.id.Usb);

            Electric.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.Electric));
            LowFloor.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.LowFloor));
            AirConditioner.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.AirConditioner));
            Wifi.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.Wifi));
            Usb.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.Usb));
        } catch (Exception ignored) {

        }
    }

    private void showBusAttributes(BusAttributes busAttributes)
    {
        try {
            PlateNumber.setText(busAttributes.getPlateNumber());

            if(busAttributes.getDoors()==-1)
                return;

            BusType.setText(busAttributes.getType());

            if(busAttributes.getArticulated()==0)
                Articulated.setText(getString(R.string.SoloBus));
            else if(busAttributes.getArticulated()==1)
                Articulated.setText(getString(R.string.ArticulatedBus));
            else if(busAttributes.getArticulated()==2)
                Articulated.setText(getString(R.string.MidiBus));
            Doors.setText(getString(R.string.BusDoorNumberText, busAttributes.getDoors()));

            if(busAttributes.getPropulsion()==1)
                Electric.setVisibility(View.VISIBLE);
            if(busAttributes.isLowFloor())
                LowFloor.setVisibility(View.VISIBLE);
            if(busAttributes.isAirConditioner())
                AirConditioner.setVisibility(View.VISIBLE);
            if(busAttributes.isWifi())
                Wifi.setVisibility(View.VISIBLE);
            if(busAttributes.isUsb())
                Usb.setVisibility(View.VISIBLE);
        } catch (Exception ignored) {

        }
    }

    private void hideBusAttributes()
    {
        PlateNumber.setText("");
        BusType.setText("");
        Articulated.setText("");
        Doors.setText("");
        Electric.setVisibility(View.GONE);
        LowFloor.setVisibility(View.GONE);
        AirConditioner.setVisibility(View.GONE);
        Wifi.setVisibility(View.GONE);
        Usb.setVisibility(View.GONE);
    }
}