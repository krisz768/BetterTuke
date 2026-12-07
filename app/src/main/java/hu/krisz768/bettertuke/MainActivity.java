package hu.krisz768.bettertuke;

import androidx.activity.BackEventCompat;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;
import androidx.window.layout.WindowMetricsCalculator;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.TypeEvaluator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.Property;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.Dot;
import com.google.android.gms.maps.model.Gap;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.PatternItem;
import com.google.android.gms.maps.model.PolylineOptions;
import com.google.android.gms.tasks.CancellationToken;
import com.google.android.gms.tasks.OnTokenCanceledListener;
import com.google.android.gms.tasks.Task;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.color.utilities.DynamicColor;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.search.SearchBar;
import com.google.android.material.search.SearchView;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.appupdate.AppUpdateOptions;
import com.google.android.play.core.install.InstallStateUpdatedListener;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.InstallStatus;
import com.google.android.play.core.install.model.UpdateAvailability;
import com.google.android.ump.ConsentForm;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import hu.krisz768.bettertuke.Database.BusLine;
import hu.krisz768.bettertuke.Database.BusNum;
import hu.krisz768.bettertuke.Database.BusPlaces;
import hu.krisz768.bettertuke.Database.BusStops;
import hu.krisz768.bettertuke.Database.LineInfoTravelTime;
import hu.krisz768.bettertuke.IncomingBusFragment.BottomSheetIncomingBusFragment;
import hu.krisz768.bettertuke.NearStops.BottomSheetNearStops;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabase;
import hu.krisz768.bettertuke.RoutePlannerFragment.BottomSheetRoutePlannerFragment;
import hu.krisz768.bettertuke.RoutePlannerFragment.LocationLinkResolver;
import hu.krisz768.bettertuke.RoutePlannerFragment.PlannerData;
import hu.krisz768.bettertuke.RoutePlannerFragment.PlannerPlace;
import hu.krisz768.bettertuke.RoutePlannerFragment.RoutePlannerState;
import hu.krisz768.bettertuke.SearchFragment.AddressSearch;
import hu.krisz768.bettertuke.SearchFragment.SearchViewFragment;
import hu.krisz768.bettertuke.TrackBusFragment.BottomSheetTrackBusFragment;
import hu.krisz768.bettertuke.UserDatabase.Favorite;
import hu.krisz768.bettertuke.UserDatabase.UserDatabase;
import hu.krisz768.bettertuke.api_interface.models.BusPositionRespModel;
import hu.krisz768.bettertuke.models.BackStack;
import hu.krisz768.bettertuke.models.IncomBusBackStack;
import hu.krisz768.bettertuke.models.LatLngInterpolator;
import hu.krisz768.bettertuke.models.MarkerDescriptor;
import hu.krisz768.bettertuke.models.ScheduleBackStack;
import hu.krisz768.bettertuke.models.SearchResult;
import hu.krisz768.bettertuke.models.SwitchBackStack;

public class MainActivity extends AppCompatActivity {
    private FusedLocationProviderClient fusedLocationClient;
    private BottomSheetBehavior<View> bottomSheetBehavior;
    private BottomSheetBehavior.BottomSheetCallback BottomSheetCallback;
    private SearchView searchView;
    private SearchViewFragment Svf;
    private Integer CurrentPlace = -1;
    private String CurrentStop = "-1";
    private String CurrentBusTrack = "-1";
    private BusLine busLine;
    private LatLng SelectedPlace;
    private IncomBusBackStack IncomBusMode = new IncomBusBackStack("", "", false);
    private GoogleMap googleMap;
    public static HashMap<Integer, BusPlaces> busPlaces;
    public static  HashMap<String, BusStops> busStops;

    // The lists are loaded in onCreate. Screens restored after the process was killed (without
    // MainActivity being created) load them on demand.
    public static synchronized HashMap<String, BusStops> GetBusStops(Context ctx) {
        if (busStops == null) {
            busStops = BusStops.GetAllStops(ctx.getApplicationContext());
        }
        return busStops;
    }

    public static synchronized HashMap<Integer, BusPlaces> GetBusPlaces(Context ctx) {
        if (busPlaces == null) {
            busPlaces = BusPlaces.getAllBusPlaces(ctx.getApplicationContext());
        }
        return busPlaces;
    }
    private final List<BackStack> backStack = new ArrayList<>();
    private boolean smallMarkerMode = false;
    private boolean IsBackButtonHalfExpanded = true;
    private Marker BusMarker;
    private HashMap<String, Marker> AllBusMarker;
    private boolean UserTouchedMap = false;
    private ObjectAnimator MarkerAnimator;
    private HashMap<String,ObjectAnimator> AllMarkerAnimator;
    // The stop markers whose icon depends on the zoom level (see UpdateZoomIcons)
    private final List<Marker> PlaceMarkers = new ArrayList<>();
    private Integer ShortcutType;
    private String ShortcutData;
    // A link of the website (App Links, see SplashActivity) to open when the map is ready
    private String PendingAppLink;
    /** The website offer was shown (ShowWebPromoOnce) */
    public static final String WEB_PROMO_PREF = "WebPromoShown";
    // A link opened a screen of the map: the closest stop of the GPS does not replace it
    private boolean SkipStartupStop = false;
    private boolean OnStartFragmentError = false;
    private boolean IsMapInitialized = false;
    private ConsentInformation consentInformation;
    private final AtomicBoolean isMobileAdsInitializeCalled = new AtomicBoolean(false);
    private ActivityResultLauncher activityResultLauncher;
    private AppUpdateManager appUpdateManager;
    private int MapTopPadding = 0;
    private int BottomInset = 0;

    // Route planner: open while PlannerState isn't null. The bar with the places replaces the
    // search bar, the sheet shows BottomSheetRoutePlannerFragment, the map the selected option.
    private RoutePlannerState PlannerState;
    private PlannerData.MapData PlannerMap;
    // The search view picks a place for the planner: true start, false destination, null no
    private Boolean PickerForFrom;
    // Choosing a planner place on the map (a stop or any point): true start, false destination,
    // null no. The map shows every stop meanwhile, see StartMapPick.
    private Boolean MapPickForFrom;
    // The sheet state before the map pick, restored when it is cancelled
    private int MapPickSheetState = BottomSheetBehavior.STATE_HALF_EXPANDED;

    // Phone: draggable bottom sheet over the map.
    // SidePanel (tablet, unfolded foldable): the screen is split 50/50, the draggable bottom sheet is
    // on the start half, the map with the search bar on the end half.
    // Tabletop (foldable half opened with a horizontal fold, "Flex mode"): the map is on the top half,
    // the bottom sheet fills the whole width below the fold and can not be moved or closed.
    private enum LayoutMode {
        Phone,
        SidePanel,
        Tabletop
    }

    private LayoutMode CurrentLayoutMode = LayoutMode.Phone;
    private TabletopPostureTracker PostureTracker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Bundle b = getIntent().getExtras();

        if (b != null) {
            ShortcutType = b.getInt("ShortcutType");
            ShortcutData = b.getString("ShortcutId");
            PendingAppLink = b.getString("AppLink");
            // Not again when the activity is created again with the same intent
            getIntent().removeExtra("AppLink");
        }

        setTheme();

        HelperProvider.RenderAllBitmap(this);

        busStops = BusStops.GetAllStops(this);
        busPlaces = BusPlaces.getAllBusPlaces(this);

        EdgeToEdge.enable(this);

        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.MainActivityViewLayout), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            boolean insetsChanged = MapTopPadding != systemBars.top || BottomInset != systemBars.bottom;
            MapTopPadding = systemBars.top;
            BottomInset = systemBars.bottom;

            // Keep the search bar, buttons and bottom sheet out from under side system bars and
            // cutouts (e.g. the 3-button navigation bar is on the side in landscape)
            Insets sides = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(sides.left, 0, sides.right, 0);

            UpdatePanelLayout();
            if (insetsChanged) {
                // The sizes depend on the insets, which may arrive after a configuration change
                SetBottomsheetParamsAfterLayout();
            }

            return insets;
        });

        View bottomSheet = findViewById(R.id.standard_bottom_sheet);
        bottomSheetBehavior = BottomSheetBehavior.from(bottomSheet);

        SetupBackButton();

        SetupBottomSheet();

        SetupSearchView();

        findViewById(R.id.ShowScheduleButton).setOnClickListener(view -> ShowSchedule("-1", null, null, null, false));

        findViewById(R.id.PosButton).setOnClickListener(view -> SelectPosUserPos());

        findViewById(R.id.RoutePlannerButton).setOnClickListener(view -> OpenRoutePlanner(MyLocationPlace(), null));
        findViewById(R.id.RoutePlannerBar).addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (top != oldTop || bottom != oldBottom) {
                v.post(() -> {
                    UpdateSheetExpandedOffset();
                    SetBottomsheetParams();
                });
            }
        });
        findViewById(R.id.RoutePlannerBack).setOnClickListener(view -> CloseRoutePlanner());
        findViewById(R.id.RoutePlannerFrom).setOnClickListener(view -> OpenPlacePicker(true));
        findViewById(R.id.RoutePlannerTo).setOnClickListener(view -> OpenPlacePicker(false));
        findViewById(R.id.RoutePlannerMapPickCancel).setOnClickListener(view -> CancelMapPick());
        findViewById(R.id.RoutePlannerSwap).setOnClickListener(view -> {
            if (PlannerState != null) {
                EndMapPick();
                PlannerState.Swap();
                UpdatePlannerBar();
                RefreshPlannerSheet();
            }
        });
        // The results (the selected option) are in the sheet
        findViewById(R.id.RoutePlannerShare).setOnClickListener(view -> {
            Fragment Current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainerView2);
            if (Current instanceof BottomSheetRoutePlannerFragment) {
                ((BottomSheetRoutePlannerFragment) Current).Share();
            }
        });

        UserDatabase userDatabase = new UserDatabase(this);
        String AllBusVisible = userDatabase.GetPreference("AllBusVisible");
        findViewById(R.id.AllBusVisibilityToggle).setOnClickListener(view -> ToggleAllBusVisibility());
        if (AllBusVisible == null || AllBusVisible.equals("true")) {
            ((FloatingActionButton)findViewById(R.id.AllBusVisibilityToggle)).setImageResource(R.drawable.baseline_disabled_visible_24);
        }

        findViewById(R.id.PosButton).setVisibility(View.GONE);

        InitializeConsentWindow();

        SetupGoogleMap();

        CheckForUpdates();

        // Tabletop posture ("Flex mode") of foldables: map on the top half, sheet on the bottom half
        PostureTracker = new TabletopPostureTracker(this, this::ApplyLayoutMode);

        ApplyLayoutMode();

        UpdateBackCallback();

        // Opened on something (a link, a shortcut, a place): the website offer waits for a normal start
        boolean OpenedOnContent = PendingAppLink != null || ShortcutData != null || getIntent().getStringExtra("LocationLink") != null;

        HandleLocationLink(getIntent());

        if (savedInstanceState == null && !OpenedOnContent) {
            ShowWebPromoOnce();
        }
    }

    // "PécsLines everywhere": the website (iPhone, iPad, computer) is offered once to the users who
    // update from an older version. New installs don't get it (SplashActivity sets it at the first
    // start).
    private void ShowWebPromoOnce() {
        UserDatabase userDatabase = new UserDatabase(this);
        if ("true".equals(userDatabase.GetPreference(WEB_PROMO_PREF))) {
            return;
        }
        userDatabase.SetPreference(WEB_PROMO_PREF, "true");
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.WebPromoTitle)
                .setMessage(R.string.WebPromoText)
                .setNeutralButton(R.string.WebPromoShare, (dialog, which) -> ShareLinks.Share(this, getString(R.string.WebPromoShareText), ShareLinks.BASE_URL))
                .setPositiveButton(R.string.Ok, null)
                .show();
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        HandleLocationLink(intent);

        String AppLink = intent.getStringExtra("AppLink");
        if (AppLink != null) {
            intent.removeExtra("AppLink");
            if (IsMapInitialized) {
                OpenAppLink(AppLink);
            } else {
                // The map callback opens it
                PendingAppLink = AppLink;
            }
        }
    }

    // A place from outside (a geo: link opened with the app, a text shared from Google Maps, see
    // SplashActivity): the route planner from the user's position to it
    private void HandleLocationLink(@Nullable Intent intent) {
        String Link = intent != null ? intent.getStringExtra("LocationLink") : null;
        if (Link == null || Link.trim().isEmpty()) {
            return;
        }
        // Not again when the activity is created again with the same intent
        intent.removeExtra("LocationLink");

        OpenLocationLink(Link);
    }

    private void OpenLocationLink(String Link) {
        final Context AppCtx = getApplicationContext();
        final String DefaultLabel = getString(R.string.RoutePlannerMapPoint);
        new Thread(() -> {
            LocationLinkResolver.Outcome Result = LocationLinkResolver.Resolve(AppCtx, Link, DefaultLabel);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (Result.Result == LocationLinkResolver.Status.Ok) {
                    OpenRoutePlanner(MyLocationPlace(), Result.Place);
                } else {
                    Toast.makeText(this, Result.Result == LocationLinkResolver.Status.OutsideArea ? R.string.LocationLinkOutside : R.string.LocationLinkError, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void CheckForUpdates () {
        activityResultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartIntentSenderForResult(),
                (ActivityResultCallback<ActivityResult>) result -> {
                    if (result.getResultCode() != RESULT_OK) {

                    }
                });
        appUpdateManager = AppUpdateManagerFactory.create(this);
        Task<AppUpdateInfo> appUpdateInfoTask = appUpdateManager.getAppUpdateInfo();
        appUpdateInfoTask.addOnSuccessListener(appUpdateInfo -> {
            if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) {
                appUpdateManager.startUpdateFlowForResult(
                        appUpdateInfo,
                        activityResultLauncher,
                        AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build());
            }
        });

        InstallStateUpdatedListener listener = state -> {
            if (state.installStatus() == InstallStatus.DOWNLOADED) {
                popupSnackbarForCompleteUpdate();
            }
        };

        appUpdateManager.registerListener(listener);

    }

    private void popupSnackbarForCompleteUpdate() {
        Snackbar snackbar =
                Snackbar.make(
                        findViewById(R.id.MainActivityViewLayout),
                        R.string.UpdateReadyToInstall,
                        Snackbar.LENGTH_INDEFINITE);
        snackbar.setAction(R.string.UpdateReadyToInstallButton, view -> appUpdateManager.completeUpdate());
        snackbar.show();
    }

    private void InitializeConsentWindow() {
        UserDatabase userDatabase = new UserDatabase(this);

        String AdEnabled = userDatabase.GetPreference("AdEnabled");
        if (AdEnabled != null && AdEnabled.equals("true")){
            ConsentRequestParameters params = new ConsentRequestParameters
                .Builder()
                .setTagForUnderAgeOfConsent(false)
                .build();

            consentInformation = UserMessagingPlatform.getConsentInformation(this);
            consentInformation.requestConsentInfoUpdate(
                this,
                params,
                (ConsentInformation.OnConsentInfoUpdateSuccessListener) () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(
                        this,
                        (ConsentForm.OnConsentFormDismissedListener) loadAndShowError -> {
                            if (consentInformation.canRequestAds()) {
                                InitializeAds();
                            }
                        }
                ),
                (ConsentInformation.OnConsentInfoUpdateFailureListener) requestConsentError -> {
            });

            if (consentInformation.canRequestAds()) {
                InitializeAds();
            }
        }
    }

    private void InitializeAds() {
        if (isMobileAdsInitializeCalled.getAndSet(true)) {
            return;
        }

        HelperProvider.AdConsentOk();

        MobileAds.initialize(this, initializationStatus -> {
        });
    }

    private void setTheme() {
        if (Build.VERSION.SDK_INT < 31) {
            setTheme(R.style.DefaultPre12);
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        View bottomSheet = findViewById(R.id.standard_bottom_sheet);

        // E.g. folding / unfolding: switch between the bottom sheet and the side panel layout
        ApplyLayoutMode();

        /*bottomSheet.post(() -> {
            SetupBottomSheet();

            bottomSheetBehavior.setHideable(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);
        });*/

        bottomSheet.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                bottomSheet.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                SetupBottomSheet();

                if (!IsFixedPanel()) {
                    bottomSheetBehavior.setHideable(IsSheetHideable());
                }
            }
        });


        /*final FragmentContainerView fragmentView = findViewById(R.id.fragmentContainerView2);

        ViewGroup.LayoutParams params = fragmentView.getLayoutParams();
        if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED) {
            DisplayMetrics displayMetrics = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);

            int displayHeight = Math.round(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    newConfig.screenHeightDp,
                    displayMetrics
            ));
            params.height = Math.round(displayHeight * bottomSheetBehavior.getHalfExpandedRatio());
        } else if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_EXPANDED) {
            params.height = bottomSheetBehavior.getMaxHeight();

        } else if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_HALF_EXPANDED) {
            DisplayMetrics displayMetrics = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);

            int displayHeight = Math.round(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    newConfig.screenHeightDp,
                    displayMetrics
            ));
            params.height = Math.round(displayHeight * bottomSheetBehavior.getHalfExpandedRatio());
        }

        fragmentView.setLayoutParams(params);*/
    }

    public void ChangeStop(String Id) {
        AddBackStack();

        CurrentStop = Id;
        ZoomToMarker();
        MarkerRenderer();
    }

    private void SetupGoogleMap() {
        SupportMapFragment mapFragment = (SupportMapFragment) getSupportFragmentManager()
                .findFragmentById(R.id.map);

        final Context ctx = this;

        assert mapFragment != null;
        mapFragment.getMapAsync(googleMap_ -> {
            googleMap = googleMap_;
            IsMapInitialized = true;

            googleMap.getUiSettings().setZoomControlsEnabled(false);
            googleMap.getUiSettings().setMyLocationButtonEnabled(false);

            MapStyleOptions style = new MapStyleOptions(HelperProvider.GetMapTheme(ctx));
            googleMap.setMapStyle(style);

            googleMap.setOnMarkerClickListener(marker -> {
                MarkerClickListener(marker);
                return true;
            });

            googleMap.setOnCameraMoveStartedListener(i -> {
                if (i == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) {
                    UserTouchedMap = true;
                }
            });

            googleMap.setOnCameraMoveListener(() -> {
                final float ZoomLevel = googleMap.getCameraPosition().zoom;
                if (ZoomLevel > 13.7) {
                    if (!smallMarkerMode) {
                        smallMarkerMode = true;
                        UpdateZoomIcons();
                    }
                } else {
                    if (smallMarkerMode) {
                        smallMarkerMode = false;
                        UpdateZoomIcons();
                    }
                }
            });

            googleMap.setOnMapLongClickListener(this::OnMapLongClickListener);
            googleMap.setOnMapClickListener(this::OnMapClickListener);

            boolean GetClosestStop = true;

            if (ShortcutType != null && ShortcutData != null) {
                if (ShortcutType == 0) {
                    SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMdd", Locale.US);
                    Date date = new Date();

                    ShowSchedule("-1", ShortcutData, "V", formatter.format(date),true);
                } else {
                    SelectStop(ShortcutData, false);
                    GetClosestStop = false;
                }
            }

            if (PendingAppLink != null) {
                String Link = PendingAppLink;
                PendingAppLink = null;
                if (OpenAppLink(Link)) {
                    GetClosestStop = false;
                }
            }

            if (ActivityCompat.checkSelfPermission(getApplicationContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(getApplicationContext(), Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(MainActivity.this,
                        new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);

                MarkerRenderer();
            } else {
                MarkerRenderer();

                googleMap.setMyLocationEnabled(true);
                findViewById(R.id.PosButton).setVisibility(View.VISIBLE);
                if (GetClosestStop) {
                    GetClosestStop();
                }
            }
        });
    }

    @SuppressLint("MissingPermission")
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        for (int i = 0; i < permissions.length; i++) {
            if (permissions[i].equals("android.permission.ACCESS_FINE_LOCATION")) {
                if (grantResults[i] != -1) {
                    if (IsMapInitialized) {
                        googleMap.setMyLocationEnabled(true);
                    }

                    findViewById(R.id.PosButton).setVisibility(View.VISIBLE);
                    if (!SkipStartupStop) {
                        GetClosestStop();
                    }
                } else if (busLine == null && CurrentPlace == -1 && !SkipStartupStop) {
                    GPSErr();
                }
                SkipStartupStop = false;
            }
        }
    }

    private void GPSErr() {
        final LatLng Pecs = new LatLng(46.0707, 18.2331);

        CameraPosition cameraPosition = new CameraPosition.Builder()
                .target(Pecs).zoom(12).build();

        if(IsMapInitialized) {
            googleMap.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPosition));
        }

        if (IsFixedPanel()) {
            // The panel stays visible, show the hint in it instead of the GPS loading screen
            if (!getSupportFragmentManager().isStateSaved()) {
                getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragmentContainerView2, InfoFragment.newInstance(getString(R.string.GPSHint), -1))
                        .commit();
            }
        } else {
            bottomSheetBehavior.setHideable(true);
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        }

        Toast.makeText(this, R.string.GPSHint, Toast.LENGTH_LONG).show();
    }

    private void MarkerClickListener(Marker marker) {
        MarkerDescriptor Md = (MarkerDescriptor) marker.getTag();

        assert Md != null;
        if (MapPickForFrom != null) {
            OnMapPickMarkerClick(marker, Md);
            return;
        }
        if (Md.getType() == MarkerDescriptor.Types.Stop) {
            SelectStop(Md.getId(), true);
        } else if (Md.getType() == MarkerDescriptor.Types.Place) {
            SelectPlace(Integer.parseInt(Md.getId()));
        } else if (Md.getType() == MarkerDescriptor.Types.Bus){
            if (!Md.getId().equals("-1")) {
                Date now = new Date();
                SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMdd", Locale.US);

                TrackBus(Md.getId(), formatter.format(now));
            } else {
                ZoomTo(BusMarker.getPosition());
                SetSheetState(BottomSheetBehavior.STATE_HALF_EXPANDED);
                UserTouchedMap = false;
            }
        } else {
            ZoomTo(SelectedPlace);
        }
    }

    public void SelectStop(String StopId, boolean SaveBack) {
        if (SaveBack) {
            AddBackStack();
        }
        LeavePlannerMode();

        if (!CurrentBusTrack.equals("-1")) {
            CurrentBusTrack = "-1";
            busLine = null;
        }

        if (SelectedPlace != null) {
            SelectedPlace = null;
        }

        CurrentStop = StopId;

        BusStops Stop = busStops.get(StopId);
        if (Stop != null) {
            CurrentPlace = Stop.getPlace();
        }

        ZoomToMarker();

        IncomBusMode = new IncomBusBackStack("", "", false);
        ShowBottomSheetIncomingBuses();
        MarkerRenderer();
    }

    public void SelectPlace(int PlaceId) {
        AddBackStack();
        LeavePlannerMode();

        if (!CurrentBusTrack.equals("-1")) {
            CurrentBusTrack = "-1";
            busLine = null;
        }

        if (SelectedPlace != null) {
            SelectedPlace = null;
        }

        CurrentPlace = PlaceId;
        CurrentStop = DefaultStopOfPlace(PlaceId);

        ZoomToMarker();

        IncomBusMode = new IncomBusBackStack("", "", false);
        ShowBottomSheetIncomingBuses();
        MarkerRenderer();
    }

    // The platform a stop opens with: the first favorite one, else the first one ("-1": all, if
    // it has none)
    private String DefaultStopOfPlace(int PlaceId) {
        List<String> StopIds = new ArrayList<>();

        for (BusStops value : busStops.values()) {
            if (value.getPlace() == PlaceId) {
                StopIds.add(value.getId());
            }
        }

        if (StopIds.isEmpty()) {
            return "-1";
        }

        UserDatabase userDatabase = new UserDatabase(this);

        String Ret = StopIds.get(0);
        int FavId = Integer.MAX_VALUE;

        for (int i = 0; i < StopIds.size(); i++) {
            if (userDatabase.IsFavorite(UserDatabase.FavoriteType.Stop, StopIds.get(i))) {
                int tFavId = userDatabase.GetId(StopIds.get(i), UserDatabase.FavoriteType.Stop);
                if (FavId > tFavId) {
                    Ret = StopIds.get(i);
                    FavId = tFavId;
                }
            }
        }

        return Ret;
    }

    private void ZoomToMarker() {
        if (CurrentStop.equals("-1") && CurrentPlace == -1)
            return;

        if (CurrentStop.equals("-1"))  {
            BusPlaces CurrentPlaceObject = busPlaces.get(CurrentPlace);

            if (CurrentPlaceObject != null) {
                CameraPosition cameraPosition = new CameraPosition.Builder()
                        .target(new LatLng(CurrentPlaceObject.getGpsLatitude(), CurrentPlaceObject.getGpsLongitude())).zoom(17.5F).build();

                if (IsMapInitialized) {
                    googleMap.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPosition));
                }
            }
        } else {
            BusStops CurrentStopObject = busStops.get(CurrentStop);

            if (CurrentStopObject != null) {
                CameraPosition cameraPosition = new CameraPosition.Builder()
                        .target(new LatLng(CurrentStopObject.getGpsLatitude(), CurrentStopObject.getGpsLongitude())).zoom(17.5F).build();

                if (IsMapInitialized) {
                    googleMap.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPosition));
                }
            }
        }
    }

    private void MarkerRenderer() {
        if (!IsMapInitialized)
            return;

        // The animations would keep moving the markers removed by clear()
        CancelMarkerAnimations();
        PlaceMarkers.clear();
        googleMap.clear();

        if (DetermineMode() == Mode.RoutePlanner) {
            // clear() removed them, the planner doesn't draw them again
            BusMarker = null;
            AllBusMarker = null;
            if (MapPickForFrom != null) {
                RenderMapPickStops();
            } else {
                RenderPlannerMap();
            }
            return;
        }

        if (busLine == null) {
            BusMarker = null;
        }
        if (BusMarker != null) {
            BitmapDescriptor BusBitmap = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapBus));
            MarkerOptions BusMarkerOption = new MarkerOptions().position(new LatLng(BusMarker.getPosition().latitude, BusMarker.getPosition().longitude)).icon(BusBitmap);
            CreateBusMarker(BusMarkerOption);
        }

        UserDatabase userDatabase = new UserDatabase(this);

        String AllBusVisible = userDatabase.GetPreference("AllBusVisible");

        Mode CurrentMode = DetermineMode();

        if ((CurrentMode != Mode.IncBus && CurrentMode != Mode.NearStops) || !(AllBusVisible == null || AllBusVisible.equals("true"))) {
            AllBusMarker = null;
        }
        if (AllBusMarker != null) {
            HashMap<String, Marker> allBusMarker = AllBusMarker;
            AllBusMarker = new HashMap<>();
            for (String busMarker : allBusMarker.keySet()) {
                BitmapDescriptor BusBitmap;
                if (!smallMarkerMode) {
                    BusBitmap = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.AllBusSmallLabel));
                } else {
                    BusBitmap = BitmapDescriptorFactory.fromBitmap(HelperProvider.GetBusBitmap(busMarker, "-",this));
                }

                Marker marker = allBusMarker.get(busMarker);

                if (marker == null)
                    continue;

                MarkerOptions BusMarkerOption = new MarkerOptions().position(new LatLng(marker.getPosition().latitude, marker.getPosition().longitude)).icon(BusBitmap);
                CreateAllBusMarker(busMarker, BusMarkerOption);
            }
        }

        BitmapDescriptor StopSelected = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapStopSelected));
        BitmapDescriptor StopNotSelected = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapStopNotSelected));
        BitmapDescriptor Place;
        if (smallMarkerMode) {
            Place = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapSmallPlace));
        } else {
            Place = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapPlace));
        }

        if (CurrentBusTrack.equals("-1")) {
            if (SelectedPlace != null) {
                BitmapDescriptor PlaceSelected = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.LocationPin));

                Marker marker = googleMap.addMarker(new MarkerOptions().position(new LatLng(SelectedPlace.latitude, SelectedPlace.longitude)).icon(PlaceSelected));
                assert marker != null;
                marker.setTag(new MarkerDescriptor(MarkerDescriptor.Types.PinPoint, "-1"));
                marker.setZIndex(Float.MAX_VALUE);
            }

            for (BusPlaces busPlace : busPlaces.values()) {
                if (busPlace.getId() == CurrentPlace) {
                    for (BusStops busStop : busStops.values()) {
                        if (busStop.getPlace() == CurrentPlace) {

                            BitmapDescriptor icon;
                            if ((busStop.getId().equals(CurrentStop) || CurrentStop.equals("-1")) && SelectedPlace == null) {
                                icon = StopSelected;
                            } else {
                                icon = StopNotSelected;
                            }

                            Marker marker = googleMap.addMarker(new MarkerOptions().position(new LatLng(busStop.getGpsLatitude(), busStop.getGpsLongitude())).icon(icon));
                            assert marker != null;
                            marker.setTag(new MarkerDescriptor(MarkerDescriptor.Types.Stop, busStop.getId()));
                        }
                    }
                } else {
                    Marker marker = googleMap.addMarker(new MarkerOptions().position(new LatLng(busPlace.getGpsLatitude(), busPlace.getGpsLongitude())).icon(Place));
                    assert marker != null;
                    marker.setTag(new MarkerDescriptor(MarkerDescriptor.Types.Place, Integer.toString(busPlace.getId())));
                    PlaceMarkers.add(marker);
                }
            }
        } else {
            for (int i = 0; i < busLine.getStops().length; i++) {
                BusStops busStop = busStops.get(busLine.getStops()[i].getStopId());
                if (busStop == null) {
                    continue;
                }
                BitmapDescriptor icon;
                if (CurrentStop.equals(busStop.getId())) {
                    icon = StopSelected;
                } else {
                    icon = StopNotSelected;
                }

                Marker marker = googleMap.addMarker(new MarkerOptions().position(new LatLng(busStop.getGpsLatitude(), busStop.getGpsLongitude())).icon(icon));
                assert marker != null;
                marker.setTag(new MarkerDescriptor(MarkerDescriptor.Types.Stop, busStop.getId()));
            }

            PolylineOptions lineOptions = new PolylineOptions();
            ArrayList<LatLng> points = new ArrayList<>();

            for (int i = 0; i < busLine.getRoute().length; i++) {
                LatLng position = new LatLng(busLine.getRoute()[i].getGpsLatitude(), busLine.getRoute()[i].getGpsLongitude());
                points.add(position);
            }

            lineOptions.addAll(points);
            lineOptions.width(12);

            TypedValue typedValue = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.colorPrimary, typedValue, true);
            ContextCompat.getColor(this, typedValue.resourceId);

            lineOptions.color(ContextCompat.getColor(this, typedValue.resourceId));
            lineOptions.geodesic(true);

            googleMap.addPolyline(lineOptions);
        }
    }

    // The zoom level crossed the limit of the large / small icons: only the icons of the markers
    // change. The map is not cleared and drawn again in the middle of a camera move (the zoom of
    // a stop selection crosses it right after MarkerRenderer).
    private void UpdateZoomIcons() {
        if (!IsMapInitialized) {
            return;
        }
        BitmapDescriptor PlaceIcon = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(smallMarkerMode ? HelperProvider.Bitmaps.MapSmallPlace : HelperProvider.Bitmaps.MapPlace));
        for (Marker Place : PlaceMarkers) {
            Place.setIcon(PlaceIcon);
        }
        if (AllBusMarker != null) {
            for (String TripId : AllBusMarker.keySet()) {
                Marker Bus = AllBusMarker.get(TripId);
                if (Bus == null) {
                    continue;
                }
                if (smallMarkerMode) {
                    Bus.setIcon(BitmapDescriptorFactory.fromBitmap(HelperProvider.GetBusBitmap(TripId, "-", this)));
                } else {
                    Bus.setIcon(BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.AllBusSmallLabel)));
                }
            }
        }
    }

    private void CancelMarkerAnimations() {
        if (MarkerAnimator != null) {
            MarkerAnimator.cancel();
            MarkerAnimator = null;
        }
        if (AllMarkerAnimator != null) {
            for (ObjectAnimator Animator : AllMarkerAnimator.values()) {
                if (Animator != null) {
                    Animator.cancel();
                }
            }
            AllMarkerAnimator.clear();
        }
    }

    private void GetClosestStop() {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        try {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                return;
            }

            final LatLng Pecs = new LatLng(46.0707, 18.2331);

            CameraPosition cameraPosition = new CameraPosition.Builder()
                    .target(Pecs).zoom(12).build();

            if (IsMapInitialized) {
                googleMap.moveCamera(CameraUpdateFactory.newCameraPosition(cameraPosition));
            }

            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, new CancellationToken() {
                @NonNull
                @Override
                public CancellationToken onCanceledRequested(@NonNull OnTokenCanceledListener onTokenCanceledListener) {
                    return this;
                }

                @Override
                public boolean isCancellationRequested() {
                    return false;
                }
            }).addOnSuccessListener(location -> {
                if (PlannerState != null) {
                    // The route planner was opened in the meantime
                    return;
                }
                if (location != null && busLine == null && CurrentPlace == -1) {
                    GetStartupStop(location);
                } else if (busLine == null && CurrentPlace == -1) {
                    GPSErr();
                }
            });
        } catch (Exception e) {
            Log.e("Main", e.toString());
        }
    }

    private void GetStartupStop(Location location)
    {
        UserDatabase userDatabase = new UserDatabase(this);
        Favorite[] favoriteStops = userDatabase.GetFavorites(UserDatabase.FavoriteType.Stop);

        float Closest = Float.MAX_VALUE;
        String ClosestId = "-1";
        BusStops ClosestStop = null;

        for (BusStops busStop : busStops.values()) {
            Location stopLocation = new Location("");
            stopLocation.setLongitude(busStop.getGpsLongitude());
            stopLocation.setLatitude(busStop.getGpsLatitude());

            float Distance = location.distanceTo(stopLocation);
            if (Distance < 17.5F && Closest > Distance) {
                Closest = Distance;
                ClosestId = busStop.getId();
                ClosestStop = busStop;
            }
        }

        if (!ClosestId.equals("-1")) {
            SelectStop(ClosestId, false);
            ZoomClose(new LatLng(ClosestStop.getGpsLatitude(), ClosestStop.getGpsLongitude()), new LatLng(location.getLatitude(), location.getLongitude()));
            return;
        }

        for (Favorite favoriteStop : favoriteStops) {
            BusStops busStop = busStops.get(favoriteStop.getData());

            if (busStop == null) {
                continue;
            }

            Location stopLocation = new Location("");
            stopLocation.setLongitude(busStop.getGpsLongitude());
            stopLocation.setLatitude(busStop.getGpsLatitude());

            float Distance = location.distanceTo(stopLocation);
            if (Distance < 500 && Distance < Closest) {
                Closest = Distance;
                ClosestId = busStop.getId();
                ClosestStop = busStop;
            }
        }

        if (!ClosestId.equals("-1")) {
            SelectStop(ClosestId, false);
            ZoomClose(new LatLng(ClosestStop.getGpsLatitude(), ClosestStop.getGpsLongitude()), new LatLng(location.getLatitude(), location.getLongitude()));
        } else {
            for (BusStops busStop : busStops.values()) {
                Location stopLocation = new Location("");
                stopLocation.setLongitude(busStop.getGpsLongitude());
                stopLocation.setLatitude(busStop.getGpsLatitude());

                float Distance = location.distanceTo(stopLocation);
                if (Distance < Closest) {
                    Closest = Distance;
                    ClosestId = busStop.getId();
                    ClosestStop = busStop;
                }
            }

            SelectStop(ClosestId,false);
            if (ClosestStop != null && Closest < 10000) {
                ZoomClose(new LatLng(ClosestStop.getGpsLatitude(), ClosestStop.getGpsLongitude()), new LatLng(location.getLatitude(), location.getLongitude()));
            }
        }
    }

    public void ZoomClose(LatLng location, LatLng location2) {
        try {
            LatLng First = new LatLng(Math.min(location.latitude, location2.latitude), Math.min(location.longitude, location2.longitude));
            LatLng Second = new LatLng(Math.max(location.latitude, location2.latitude), Math.max(location.longitude, location2.longitude));

            Location _location1 = new Location("");
            _location1.setLongitude(location.longitude);
            _location1.setLatitude(location.latitude);

            Location _location2 = new Location("");
            _location2.setLongitude(location2.longitude);
            _location2.setLatitude(location2.latitude);

            if (_location1.distanceTo(_location2) < 150) {
                ZoomTo(location);
                return;
            }

            LatLngBounds Bounds = new LatLngBounds(First, Second);

            DisplayMetrics displayMetrics = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);

            int dp20 = Math.round(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    20,
                    displayMetrics
            ));

            if (IsMapInitialized) {
                googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(Bounds, dp20 * 4));
            }
        } catch (Exception e) {
            if (BusMarker != null) {
                ZoomTo(location2);
            } else {
                ZoomToMarker();
            }
        }
    }

    private void SetupBottomSheet() {
        final FragmentContainerView fragmentView = findViewById(R.id.fragmentContainerView2);
        final FloatingActionButton ScheduleButton = findViewById(R.id.ShowScheduleButton);

        DisplayMetrics displayMetrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);

        int dp20 = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                20,
                displayMetrics
        ));

        if (BottomSheetCallback == null) {
            BottomSheetCallback = new BottomSheetBehavior.BottomSheetCallback() {

                @Override
                public void onStateChanged(@NonNull View bottomSheet, int newState) {
                    SetBottomsheetParams(newState);
                }

                @Override
                public void onSlide(@NonNull View bottomSheet, float slideOffset) {
                    if (IsFixedPanel()) {
                        return;
                    }

                    ViewGroup.LayoutParams params = fragmentView.getLayoutParams();
                    ConstraintLayout.LayoutParams params2 = (ConstraintLayout.LayoutParams) ScheduleButton.getLayoutParams();

                    float CalculatedHalfExpanded = bottomSheet.getMeasuredHeight() * bottomSheetBehavior.getHalfExpandedRatio();
                    float CalculatedCurrent = ((bottomSheet.getMeasuredHeight()-(bottomSheetBehavior.getPeekHeight()+BottomInset))*slideOffset)+bottomSheetBehavior.getPeekHeight() + BottomInset;

                    // Expanded, the sheet stops below the route planner bar
                    int ExpandedOffset = bottomSheetBehavior.getExpandedOffset();
                    if (CalculatedCurrent < CalculatedHalfExpanded) {
                        if (IsSheetBesideMap()) {
                            SetMapPadding(MapTop(), BottomInset);
                            params2.bottomMargin = dp20 + BottomInset;
                        } else {
                            int CalculatedHeight = Math.round(((bottomSheet.getMeasuredHeight()-(bottomSheetBehavior.getPeekHeight() + BottomInset))*slideOffset)+bottomSheetBehavior.getPeekHeight() + BottomInset);
                            SetMapPadding(MapTop(), CalculatedHeight);
                            params2.bottomMargin = CalculatedHeight + dp20;
                        }
                    } else if (slideOffset != 1){
                        params.height = Math.round(((bottomSheet.getMeasuredHeight() - ExpandedOffset - (bottomSheetBehavior.getPeekHeight() + BottomInset))*slideOffset)+bottomSheetBehavior.getPeekHeight() + BottomInset);
                    } else {
                        params.height = bottomSheet.getHeight() - BottomInset - ExpandedOffset;
                    }

                    fragmentView.setLayoutParams(params);
                    ScheduleButton.setLayoutParams(params2);
                }
            };
            bottomSheetBehavior.addBottomSheetCallback(BottomSheetCallback);
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);

            int height = displayMetrics.heightPixels / 10;
            bottomSheetBehavior.setPeekHeight(height);

            bottomSheetBehavior.setMaxHeight(height);
            bottomSheetBehavior.setHideable(false);

            if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                ConstraintLayout.LayoutParams params2 = (ConstraintLayout.LayoutParams) ScheduleButton.getLayoutParams();
                params2.bottomMargin = dp20 + BottomInset;
                ScheduleButton.setLayoutParams(params2);
            } else {
                ConstraintLayout.LayoutParams params2 = (ConstraintLayout.LayoutParams) ScheduleButton.getLayoutParams();
                params2.bottomMargin = height + dp20;
                ScheduleButton.setLayoutParams(params2);
            }

            GPSLoadFragment InBusFragment = GPSLoadFragment.newInstance();
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragmentContainerView2, InBusFragment)
                    .commit();
        } else {
            int height = (int) Math.floor(displayMetrics.heightPixels - BottomInset / 2.35);

            float Ratio = 0.425F;

            int MinHeight = Math.round(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    180,
                    displayMetrics
            ));


            if (MinHeight > height) {
                Ratio = ((float)MinHeight)/((float)displayMetrics.heightPixels);
                height = MinHeight;
            }

            bottomSheetBehavior.setFitToContents(false);
            bottomSheetBehavior.setHalfExpandedRatio(Ratio);

            SetBottomsheetParams();
            /*ConstraintLayout.LayoutParams params2 = (ConstraintLayout.LayoutParams) ScheduleButton.getLayoutParams();

            if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_EXPANDED) {
                if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    if(IsMapInitialized) {
                        googleMap.setPadding(0, (dp20 * 4) + MapTopPadding, 0, 0);
                    }
                    params2.bottomMargin = dp20 + BottomInset;
                } else {
                    if(IsMapInitialized) {
                        googleMap.setPadding(0, (dp20 * 4) + MapTopPadding, 0, height);
                    }
                    params2.bottomMargin = height + dp20;

                    Log.e("TESZT4", "SetupBott " + height);
                }

                ScheduleButton.setLayoutParams(params2);
            } else if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_HALF_EXPANDED){
                if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    if(IsMapInitialized) {
                        googleMap.setPadding(0, (dp20 * 4) + MapTopPadding, 0, 0);
                    }
                    params2.bottomMargin = dp20 + BottomInset;
                } else {
                    if(IsMapInitialized) {
                        googleMap.setPadding(0, (dp20 * 4) + MapTopPadding, 0, height + BottomInset);
                    }
                    params2.bottomMargin = height + dp20 + BottomInset;
                }

                ScheduleButton.setLayoutParams(params2);
            } else if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED){
                if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    if(IsMapInitialized) {
                        googleMap.setPadding(0, (dp20 * 4) + MapTopPadding, 0, 0);
                    }
                    params2.bottomMargin = dp20 + BottomInset;
                } else {
                    if(IsMapInitialized) {
                        googleMap.setPadding(0, (dp20 * 4) + MapTopPadding, 0, bottomSheetBehavior.getPeekHeight() + BottomInset);
                    }
                    params2.bottomMargin = bottomSheetBehavior.getPeekHeight() + dp20 + BottomInset;
                }

                ScheduleButton.setLayoutParams(params2);
            }*/
        }
    }

    private void ShowBottomSheetIncomingBuses() {
        BottomSheetSetNormalParams(65);

        try{
            BottomSheetIncomingBusFragment InBusFragment = BottomSheetIncomingBusFragment.newInstance(CurrentPlace, CurrentStop, IncomBusMode);
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragmentContainerView2, InBusFragment)
                    .commit();

        }catch (Exception ignored) {
            OnStartFragmentError = true;
        }
    }

    public void TrackBus(String Id, String Date) {
        if (!(busLine != null && busLine.getCTrip() != null && busLine.getCTrip().getLineId().equals(Id))) {
            AddBackStack();
        }

        SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMdd", Locale.US);
        Date parsedDate = null;

        try {
            parsedDate = formatter.parse(Date);
        } catch (Exception ignored) {

        }

        busLine = BusLine.BusLinesByLineId(Id, true, parsedDate, this);
        if (busLine == null) {
            Toast.makeText(this, R.string.DatabaseError, Toast.LENGTH_LONG).show();
            return;
        }
        LeavePlannerMode();

        if (SelectedPlace != null) {
            SelectedPlace = null;
        }

        CurrentBusTrack = Id;
        if (Date != null) {

            java.util.Date date = new Date();
            if (!Date.equals(formatter.format(date))) {
                busLine.setDate(Date);
            }
        }

        if (BusMarker != null) {
            if(MarkerAnimator != null) {
                MarkerAnimator.cancel();
            }
            BusMarker.remove();
            BusMarker = null;
        }

        if (AllBusMarker != null) {
            List<String> DeletableMarkers = new ArrayList<>();
            for (String key : AllBusMarker.keySet()) {
                if (AllMarkerAnimator != null && AllMarkerAnimator.containsKey(key)) {
                    ObjectAnimator objectAnimator = AllMarkerAnimator.get(key);

                    if (objectAnimator != null) {
                        objectAnimator.cancel();
                    }
                }

                Marker marker = AllBusMarker.get(key);

                if (marker == null)
                    continue;

                marker.remove();
                DeletableMarkers.add(key);
            }
            for (String key : DeletableMarkers) {
                AllBusMarker.remove(key);
            }
        }

        boolean ZoomToFirst = true;

        for (int i = 0; i < busLine.getStops().length; i++) {
            if (busLine.getStops()[i].getStopId().equals(CurrentStop)) {
                ZoomToFirst = false;

            }
        }

        if (ZoomToFirst) {
            BusStops busStop = busStops.get(busLine.getStops()[0].getStopId());
            if (busStop != null) {
                ZoomTo(new LatLng(busStop.getGpsLatitude(), busStop.getGpsLongitude()));
            }
        }

        MarkerRenderer();
        ShowBottomSheetTrackBus();
    }

    private void BottomSheetSetNormalParams(int HeaderInDp) {
        IsBackButtonHalfExpanded = bottomSheetBehavior.getState() != BottomSheetBehavior.STATE_EXPANDED;
        UpdateBackCallback();

        DisplayMetrics displayMetrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);
        int dp20 = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                20,
                displayMetrics
        ));

        int HeaderInPx = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                HeaderInDp,
                displayMetrics
        ));

        int MinHeight = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                180,
                displayMetrics
        ));

        int height = (int) Math.floor(displayMetrics.heightPixels / 2.35);

        float Ratio = 0.425F;

        if (MinHeight > height) {
            height = MinHeight;
            Ratio = ((float)MinHeight)/((float)displayMetrics.heightPixels);
        }

        bottomSheetBehavior.setFitToContents(false);
        bottomSheetBehavior.setHalfExpandedRatio(Ratio);

        bottomSheetBehavior.setMaxHeight(-1);
        if (!IsFixedPanel()) {
            bottomSheetBehavior.setHideable(IsSheetHideable());
        }

        bottomSheetBehavior.setPeekHeight(HeaderInPx);

        if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED || bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_HIDDEN) {
            SetSheetState(BottomSheetBehavior.STATE_HALF_EXPANDED);
        }

        /*final View Fc = findViewById(R.id.fragmentContainerView2);
        final FloatingActionButton ScheduleButton = findViewById(R.id.ShowScheduleButton);

        ViewGroup.LayoutParams params = Fc.getLayoutParams();
        ConstraintLayout.LayoutParams params2 = (ConstraintLayout.LayoutParams) ScheduleButton.getLayoutParams();

        if (bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED || bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_HALF_EXPANDED) {
            params.height = height;
        } else {
            params.height = getWindow().getDecorView().getHeight();
        }

        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            if(IsMapInitialized) {
                googleMap.setPadding(0, (dp20 * 4) + MapTopPadding, 0, 0);
            }
            params2.bottomMargin = dp20;
        } else {
            if(IsMapInitialized) {
                googleMap.setPadding(0, (dp20 * 4) + MapTopPadding, 0, height);
            }
            params2.bottomMargin = height + dp20;
        }
        Fc.setLayoutParams(params);
        ScheduleButton.setLayoutParams(params2);*/
        SetBottomsheetParamsAfterLayout();
    }

    // The max height / peek height set above only take effect on the next layout pass, so the
    // bottom sheet's measured height is stale right now. If the state doesn't change (e.g. it is
    // already EXPANDED), no BottomSheetCallback fires to fix the sizes later, so wait for the layout.
    private void SetBottomsheetParamsAfterLayout() {
        View bottomSheet = findViewById(R.id.standard_bottom_sheet);

        bottomSheet.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight, int oldBottom) {
                v.removeOnLayoutChangeListener(this);
                v.post(() -> SetBottomsheetParams());
            }
        });
        bottomSheet.requestLayout();
    }

    private void ShowBottomSheetTrackBus() {
        BottomSheetSetNormalParams(TRACK_SHEET_HEADER_DP);

        BottomSheetTrackBusFragment TrackBusFragment = BottomSheetTrackBusFragment.newInstance( CurrentStop, busLine);
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragmentContainerView2, TrackBusFragment)
                .commit();
    }

    public void BusPositionMarker(LatLng BusPosition) {
        Log.e("TAG", "BusPositionMarker: " + (BusPosition==null));
        if (busLine != null) {
            if (BusPosition != null && IsMapInitialized) {
                BitmapDescriptor BusBitmap = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapBus));
                if (BusMarker == null) {
                    UserTouchedMap = false;

                    MarkerOptions BusMarkerOption = new MarkerOptions().position(new LatLng(BusPosition.latitude, BusPosition.longitude)).icon(BusBitmap);
                    CreateBusMarker(BusMarkerOption);

                    boolean ZoomToLast = true;

                    for (int i = 0; i < busLine.getStops().length; i++) {
                        if (busLine.getStops()[i].getStopId().equals(CurrentStop)) {
                            ZoomToLast = false;
                        }
                    }

                    BusStops busStop;

                    if (ZoomToLast) {
                        busStop = busStops.get(busLine.getStops()[busLine.getStops().length - 1].getStopId());

                    } else {
                        busStop  = busStops.get(CurrentStop);
                    }

                    if (busStop != null) {
                        ZoomClose(new LatLng(busStop.getGpsLatitude(), busStop.getGpsLongitude()), new LatLng(BusPosition.latitude, BusPosition.longitude));
                    }
                } else {
                    animateMarker(BusMarker, BusPosition, new LatLngInterpolator.Linear());
                    if (!UserTouchedMap && IsMapInitialized) {
                        LatLngBounds currentScreen = googleMap.getProjection().getVisibleRegion().latLngBounds;

                        if(!currentScreen.contains(BusPosition)) {
                            ZoomTo(BusPosition);
                        }
                    }
                }
            } else {
                if (BusMarker != null) {
                    if(MarkerAnimator != null) {
                        MarkerAnimator.cancel();
                    }
                    BusMarker.remove();
                    BusMarker = null;
                }
            }
        } else {
            if (BusMarker != null) {
                if(MarkerAnimator != null) {
                    MarkerAnimator.cancel();
                }
                BusMarker.remove();
                BusMarker = null;
            }
        }
    }

    public void BusPositionMarkers(BusPositionRespModel[] Positions) {
        Mode CurrenMode = DetermineMode();

        if (CurrenMode != Mode.IncBus && CurrenMode != Mode.NearStops) {
            return;
        }

        UserDatabase userDatabase = new UserDatabase(this);

        String AllBusVisible = userDatabase.GetPreference("AllBusVisible");
        if (!(AllBusVisible == null || AllBusVisible.equals("true"))) {
            return;
        }

        if (AllBusMarker == null) {
            AllBusMarker = new HashMap<>();
        }

        List<String> UpdatedKeys = new ArrayList<>();
        for (BusPositionRespModel Position : Positions) {

            UpdatedKeys.add(Position.getTripId());
            if (!AllBusMarker.containsKey(Position.getTripId())) {
                BitmapDescriptor BusBitmap;
                if (!smallMarkerMode) {
                    BusBitmap = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.AllBusSmallLabel));
                    HelperProvider.GetBusBitmap(Position.getTripId(), Position.getLineNum(), this);
                } else {
                    BusBitmap = BitmapDescriptorFactory.fromBitmap(HelperProvider.GetBusBitmap(Position.getTripId(), Position.getLineNum(), this));
                }
                MarkerOptions BusMarkerOption = new MarkerOptions().position(new LatLng(Position.getGpsLatitude(), Position.getGpsLongitude())).icon(BusBitmap);
                CreateAllBusMarker(Position.getTripId(), BusMarkerOption);
            } else {
                animateALlMarker(Position.getTripId(), AllBusMarker.get(Position.getTripId()), new LatLng(Position.getGpsLatitude(), Position.getGpsLongitude()), new LatLngInterpolator.Linear());
            }
        }

        List<String> DeletableMarkers = new ArrayList<>();
        for (String key : AllBusMarker.keySet()) {
            if (!UpdatedKeys.contains(key)) {
                if (AllMarkerAnimator != null && AllMarkerAnimator.containsKey(key)) {
                    ObjectAnimator objectAnimator = AllMarkerAnimator.get(key);

                    if (objectAnimator != null) {
                        objectAnimator.cancel();
                    }
                }

                Marker marker = AllBusMarker.get(key);
                if (marker == null)
                    continue;

                marker.remove();
                DeletableMarkers.add(key);
            }
        }
        for (String key : DeletableMarkers) {
            AllBusMarker.remove(key);
        }
    }

    private void CreateAllBusMarker(String TripId, MarkerOptions option) {
        if (IsMapInitialized) {
            Marker NewMarker = googleMap.addMarker(option);
            if (NewMarker == null)
                return;
            NewMarker.setTag(new MarkerDescriptor(MarkerDescriptor.Types.Bus, TripId));
            NewMarker.setZIndex(Float.MAX_VALUE);
            AllBusMarker.put(TripId, NewMarker);
        }

    }

    // Animatable marker position. Implemented explicitly instead of
    // Property.of(Marker.class, LatLng.class, "position"): that looks up getPosition()/setPosition()
    // by name via reflection, which fails in the R8-optimized release build.
    private static final Property<Marker, LatLng> MARKER_POSITION = new Property<Marker, LatLng>(LatLng.class, "position") {
        @Override
        public LatLng get(Marker marker) {
            return marker.getPosition();
        }

        @Override
        public void set(Marker marker, LatLng value) {
            marker.setPosition(value);
        }
    };

    private void animateALlMarker(String TripId, Marker marker, LatLng finalPosition, final LatLngInterpolator latLngInterpolator) {
        if (AllMarkerAnimator == null) {
            AllMarkerAnimator = new HashMap<>();
        }

        ObjectAnimator objectAnimator = AllMarkerAnimator.get(TripId);

        if(AllMarkerAnimator.containsKey(TripId) && objectAnimator != null) {
            objectAnimator.cancel();
        }

        TypeEvaluator<LatLng> typeEvaluator = latLngInterpolator::interpolate;
        ObjectAnimator markerAnimator = ObjectAnimator.ofObject(marker, MARKER_POSITION, typeEvaluator, finalPosition);
        markerAnimator.setDuration(500);
        markerAnimator.start();

        AllMarkerAnimator.put(TripId, markerAnimator);
    }

    private void animateMarker(Marker marker, LatLng finalPosition, final LatLngInterpolator latLngInterpolator) {
        if(MarkerAnimator != null) {
            MarkerAnimator.cancel();
        }

        TypeEvaluator<LatLng> typeEvaluator = latLngInterpolator::interpolate;
        MarkerAnimator = ObjectAnimator.ofObject(marker, MARKER_POSITION, typeEvaluator, finalPosition);
        MarkerAnimator.setDuration(500);
        MarkerAnimator.start();
    }

    public void ZoomTo(LatLng Position) {
        // E.g. a marker of a place that is not selected anymore
        if (Position == null) {
            return;
        }

        CameraPosition cameraPosition = new CameraPosition.Builder()
                .target(Position).zoom(15).build();

        if(IsMapInitialized) {
            googleMap.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPosition));
        }
    }

    private void CreateBusMarker(MarkerOptions option) {
        if (IsMapInitialized) {
            BusMarker = googleMap.addMarker(option);
        }

        assert BusMarker != null;
        BusMarker.setTag(new MarkerDescriptor(MarkerDescriptor.Types.Bus, "-1"));
        BusMarker.setZIndex(Float.MAX_VALUE);
    }

    // Whether the bottom sheet content is partly visible (the side panel counts as such too, its
    // list can always be scrolled to the current item)
    public boolean IsBottomSheetHalfExpanded() {
        return IsFixedPanel() || bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_HALF_EXPANDED || bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED;
    }

    // ---- Back navigation / predictive back ----

    private enum BackAction {
        // Nothing to go back to inside the app: the callback is disabled and the system handles
        // back (with the predictive back-to-home animation)
        None,
        // Close the search view (on Android 13+ the SearchView handles its own predictive back)
        Search,
        // Stop choosing a route planner place on the map
        CancelMapPick,
        // Collapsed / hidden bottom sheet -> half expanded
        ExpandSheet,
        // Expanded bottom sheet -> half expanded
        CollapseSheet,
        // Go back to the previous bottom sheet mode stored in backStack
        PreviousMode
    }

    private OnBackPressedCallback MainBackCallback;
    private BackAction GestureBackAction = BackAction.None;
    private boolean IsBackGestureInProgress = false;
    // Predictive back between bottom sheet modes (the sheet content shrinks while swiping)
    private PredictiveBackContentAnimation ModeBackAnimation;

    private void SetupBackButton() {
        ModeBackAnimation = new PredictiveBackContentAnimation(findViewById(R.id.fragmentContainerView2), true);

        MainBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackStarted(@NonNull BackEventCompat backEvent) {
                ModeBackAnimation.CompletePending();

                IsBackGestureInProgress = true;
                GestureBackAction = DetermineBackAction();

                if (GestureBackAction == BackAction.CollapseSheet) {
                    bottomSheetBehavior.startBackProgress(backEvent);
                } else if (GestureBackAction == BackAction.PreviousMode) {
                    ModeBackAnimation.Start();
                }
            }

            @Override
            public void handleOnBackProgressed(@NonNull BackEventCompat backEvent) {
                if (GestureBackAction == BackAction.CollapseSheet) {
                    bottomSheetBehavior.updateBackProgress(backEvent);
                } else if (GestureBackAction == BackAction.PreviousMode) {
                    ModeBackAnimation.Update(backEvent);
                }
            }

            @Override
            public void handleOnBackPressed() {
                boolean fromGesture = IsBackGestureInProgress;
                BackAction action;

                if (fromGesture) {
                    action = GestureBackAction;
                } else {
                    // Button navigation / no gesture events
                    ModeBackAnimation.CompletePending();
                    action = DetermineBackAction();
                }

                IsBackGestureInProgress = false;
                GestureBackAction = BackAction.None;

                DoBack(action, fromGesture);
            }

            @Override
            public void handleOnBackCancelled() {
                if (GestureBackAction == BackAction.CollapseSheet) {
                    bottomSheetBehavior.cancelBackProgress();
                } else if (GestureBackAction == BackAction.PreviousMode) {
                    ModeBackAnimation.Cancel();
                }

                IsBackGestureInProgress = false;
                GestureBackAction = BackAction.None;
            }
        };

        getOnBackPressedDispatcher().addCallback(this, MainBackCallback);
    }

    private BackAction DetermineBackAction() {
        if (searchView != null && searchView.isShowing()) {
            return BackAction.Search;
        }

        if (MapPickForFrom != null) {
            return BackAction.CancelMapPick;
        }

        int state = bottomSheetBehavior.getState();

        // The fixed panel of the large screen / tabletop layouts can not be collapsed / expanded
        if (!IsFixedPanel() && (state == BottomSheetBehavior.STATE_HIDDEN || state == BottomSheetBehavior.STATE_COLLAPSED) && !CurrentStop.equals("-1")) {
            return BackAction.ExpandSheet;
        }

        if (!IsFixedPanel() && state == BottomSheetBehavior.STATE_EXPANDED && IsBackButtonHalfExpanded) {
            return BackAction.CollapseSheet;
        }

        if (!backStack.isEmpty()) {
            return BackAction.PreviousMode;
        }

        return BackAction.None;
    }

    // Has to be called whenever something DetermineBackAction() depends on changes. The system only
    // shows the back-to-home animation if no back callback is enabled when the gesture starts.
    private void UpdateBackCallback() {
        if (MainBackCallback != null) {
            MainBackCallback.setEnabled(DetermineBackAction() != BackAction.None);
        }
    }

    private void DoBack(BackAction action, boolean fromGesture) {
        switch (action) {
            case Search:
                searchView.hide();
                break;
            case CancelMapPick:
                CancelMapPick();
                break;
            case ExpandSheet:
                bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);
                break;
            case CollapseSheet:
                if (fromGesture) {
                    // Scale the sheet back to normal while it slides down
                    bottomSheetBehavior.cancelBackProgress();
                }
                bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);
                break;
            case PreviousMode:
                if (fromGesture) {
                    ModeBackAnimation.Finish(() -> {
                        RestorePrevState();
                        UpdateBackCallback();
                    });
                } else {
                    RestorePrevState();
                }
                break;
            case None:
                // The callback should have been disabled, let the system handle back
                MainBackCallback.setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                return;
        }

        UpdateBackCallback();
    }

    private void PushBackStack(BackStack entry) {
        backStack.add(entry);
        UpdateBackCallback();
    }

    private void RestorePrevState() {
        if (backStack.isEmpty()) {
            UpdateBackCallback();
            return;
        }

        BackStack PrevState = backStack.get(backStack.size() - 1);

        ScheduleBackStack scheduleBackStack = PrevState.getScheduleBackStack();
        if (scheduleBackStack != null) {
            ShowSchedule(scheduleBackStack.getStopId(), scheduleBackStack.getLineNum(), scheduleBackStack.getDirection(), scheduleBackStack.getDate(), scheduleBackStack.isPreSelected());

            backStack.remove(backStack.size() - 1);

            RestorePrevState();
            return;
        }

        if (PrevState.getActiveBusType() != null) {
            ShowActiveBusActivity(PrevState.getActiveBusType());

            backStack.remove(backStack.size() - 1);

            RestorePrevState();
            return;
        }

        if (PrevState.getSwitchBackStack() != null) {
            OpenSwitchActivity(PrevState.getSwitchBackStack().getTripID(), PrevState.getSwitchBackStack().getStopID(), PrevState.getSwitchBackStack().getCurrentStopID(), PrevState.getSwitchBackStack().getDate());

            backStack.remove(backStack.size() - 1);

            RestorePrevState();
            return;
        }

        CurrentPlace = PrevState.getCurrentPlace();
        CurrentStop = PrevState.getCurrentStop();
        CurrentBusTrack = PrevState.getCurrentBusTrack();
        busLine = PrevState.getBusLine();
        SelectedPlace = PrevState.getSelectedPlace();
        IncomBusMode = PrevState.getIncomBusMode();
        PlannerState = PrevState.getPlannerState() != null ? PrevState.getPlannerState().Copy() : null;
        PlannerMap = null;
        MapPickForFrom = null;

        backStack.remove(backStack.size() - 1);

        ApplyPlannerUi();

        if (BusMarker != null) {
            if(MarkerAnimator != null) {
                MarkerAnimator.cancel();
            }
            BusMarker.remove();
            BusMarker = null;
        }

        if (AllBusMarker != null) {
            List<String> DeletableMarkers = new ArrayList<>();
            for (String key : AllBusMarker.keySet()) {
                if (AllMarkerAnimator != null && AllMarkerAnimator.containsKey(key)) {
                    ObjectAnimator objectAnimator = AllMarkerAnimator.get(key);

                    if (objectAnimator != null) {
                        objectAnimator.cancel();
                    }
                }

                Marker marker = AllBusMarker.get(key);

                if (marker == null)
                    continue;

                marker.remove();
                DeletableMarkers.add(key);
            }
            for (String key : DeletableMarkers) {
                AllBusMarker.remove(key);
            }
        }

        switch (DetermineMode()) {
            case IncBus:
                ShowBottomSheetIncomingBuses();
                ZoomToMarker();
                break;
            case TrackBus:
                ShowBottomSheetTrackBus();

                break;
            case NearStops:
                ShowBottomSheetNearStops();
                ZoomTo(SelectedPlace);
                break;
            case RoutePlanner:
                ShowBottomSheetRoutePlanner();
                break;
            case None:
                // Nothing was selected before (e.g. the planner was opened without GPS)
                ShowBottomSheetNoSelection();
                break;
        }

        IsBackButtonHalfExpanded = PrevState.isBackButtonCollapse();

        MarkerRenderer();

        UpdateBackCallback();
    }

    private Mode DetermineMode() {
        if (PlannerState != null) {
            return Mode.RoutePlanner;
        } else if (CurrentStop.equals("-1") && CurrentPlace == -1) {
            return Mode.None;
        } else if (SelectedPlace != null) {
            return Mode.NearStops;
        } else if (!CurrentBusTrack.equals("-1")) {
            return Mode.TrackBus;
        } else {
            return Mode.IncBus;
        }
    }

    private enum Mode {
        None,
        IncBus,
        TrackBus,
        NearStops,
        RoutePlanner
    }

    private void AddBackStack() {
        PushBackStack(new BackStack(CurrentPlace, CurrentStop, CurrentBusTrack, busLine, null, IsBackButtonHalfExpanded, SelectedPlace, IncomBusMode, null, null, PlannerState != null ? PlannerState.Copy() : null));
    }

    public void ShowActiveBusActivity(String BusType) {
        Intent AbIntent = new Intent(this, ActiveBusActivity.class);

        if (BusType != null) {
            AbIntent.putExtra("BusType", BusType);
        }

        ActiveBusResultLaunch.launch(AbIntent);
    }

    public void ShowSchedule(String StopId, String LineNum, String Direction, String Date, boolean PreSelected) {
        Intent scheduleIntent = new Intent(this, ScheduleActivity.class);
        scheduleIntent.putExtra("StopId", StopId);
        scheduleIntent.putExtra("LineNum", LineNum);
        scheduleIntent.putExtra("Direction", Direction);
        scheduleIntent.putExtra("Date", Date);
        scheduleIntent.putExtra("PreSelected", PreSelected);
        scheduleResultLaunch.launch(scheduleIntent);
    }

    ActivityResultLauncher<Intent> scheduleResultLaunch = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    if (result.getData() != null && result.getData().getExtras() != null) {
                        TrackBus(result.getData().getExtras().getString("ScheduleId"), result.getData().getExtras().getString("ScheduleDate"));
                        PushBackStack(new BackStack(null, null, null, null, new ScheduleBackStack(result.getData().getExtras().getString("LineNum"), result.getData().getExtras().getString("Direction"), result.getData().getExtras().getString("ScheduleDate"), result.getData().getExtras().getString("StopId"), result.getData().getExtras().getBoolean("PreSelected")), false, null, null, null, null));
                    }
                }
            });

    ActivityResultLauncher<Intent> ActiveBusResultLaunch = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    if (result.getData() != null && result.getData().getExtras() != null) {
                        TrackBus(result.getData().getExtras().getString("ScheduleId"), result.getData().getExtras().getString("ScheduleDate"));
                        PushBackStack(new BackStack(null, null, null, null, null, false, null, null, result.getData().getExtras().getString("BusType"), null));
                    }
                }
            });

    ActivityResultLauncher<Intent> switchResultLaunch = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    if (result.getData() != null && result.getData().getExtras() != null) {
                        TrackBus(result.getData().getExtras().getString("TrackId"), result.getData().getExtras().getString("Date"));
                        PushBackStack(new BackStack(null, null, null, null, null, false, null, null, null, new SwitchBackStack(result.getData().getExtras().getString("TripId"), result.getData().getExtras().getString("StopId"), result.getData().getExtras().getString("CurrentStopId"), result.getData().getExtras().getString("Date"))));
                    }
                }
            });

    private void SetupSearchView() {
        searchView = findViewById(R.id.search_view);
        SearchBar searchBar = findViewById(R.id.search_bar);

        searchBar.setOnMenuItemClickListener(item -> {
            int itemId = item.getItemId();
            if (itemId == R.id.AboutUsButton) {
                ShowAbout();
                return true;
            } else if (itemId == R.id.ActiveBusButton) {
                ShowActiveBusActivity(null);
                return true;
            } else if (itemId == R.id.PrivacyButton) {
                ShowPrivacySettings();
                return true;
            }
            return false;
        });

        /*Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
        searchBar.setPadding(0, 1, 0,0);*/

        searchView.setupWithSearchBar(searchBar);

        searchView.addTransitionListener(
                (searchView, previousState, newState) -> {
                    UpdateBackCallback();

                    if (newState == SearchView.TransitionState.HIDDEN && PickerForFrom != null) {
                        // End of picking a place for the route planner
                        PickerForFrom = null;
                        searchView.setHint(R.string.Search);
                        searchView.getEditText().setText("");
                        ApplyPlannerUi();
                        searchView.post(this::ApplyPlannerUi);
                    }

                    if (newState == SearchView.TransitionState.SHOWING) {
                        List<SearchResult> AllItemList = new ArrayList<>();

                        for (BusPlaces busPlace : busPlaces.values()) {
                            AllItemList.add(new SearchResult(SearchResult.SearchType.Stop, busPlace.getName(), busPlace));
                        }

                        // The place picker of the route planner offers only places
                        if (PickerForFrom == null) {
                            NewGTFSDatabase Dm = new NewGTFSDatabase(this);

                            BusNum[] busNums = Dm.GetActiveBusLines();

                            for (BusNum busNum : busNums) {
                                AllItemList.add(new SearchResult(SearchResult.SearchType.Line, busNum.getLineName(), busNum));
                            }
                        }

                        SearchResult[] AllItem = new SearchResult[AllItemList.size()];

                        AllItemList.toArray(AllItem);

                        Svf = SearchViewFragment.newInstance(AllItem, PickerForFrom != null);

                        getSupportFragmentManager().beginTransaction()
                                .replace(R.id.SearchViewFragmentContainer, Svf)
                                .commit();
                    }
                });

        searchView.getEditText().addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence charSequence, int i, int i1, int i2) {

            }

            @Override
            public void onTextChanged(CharSequence charSequence, int i, int i1, int i2) {
                if (Svf != null) {
                    Svf.OnSearchTextChanged(charSequence.toString());
                }
            }

            @Override
            public void afterTextChanged(Editable editable) {

            }
        });
    }

    public void OnSearchResultClick(SearchResult searchResult) {
        if (PickerForFrom != null) {
            boolean ForFrom = PickerForFrom;
            searchView.hide();
            OnPlannerPlacePicked(searchResult, ForFrom);
            return;
        }

        searchView.hide();

        if (searchResult.getType() == SearchResult.SearchType.Line) {
            SimpleDateFormat formatter = new SimpleDateFormat("yyyyMMdd", Locale.US);
            Date date = new Date();
            ShowSchedule("-1", ((BusNum) searchResult.getData()).getLineName(), "V", formatter.format(date), true);
        } else if (searchResult.getType() == SearchResult.SearchType.FavStop) {
            SelectStop((String) searchResult.getData(), true);
        } else if (searchResult.getType() == SearchResult.SearchType.Stop) {
            SelectPlace(((BusPlaces) searchResult.getData()).getId());
        } else if (searchResult.getType() == SearchResult.SearchType.FavPlace) {
            // A favorite place: route planning to it
            UserDatabase.FavoritePlace Place = (UserDatabase.FavoritePlace) searchResult.getData();
            OpenRoutePlanner(MyLocationPlace(), PlannerPlace.OfPoint(Place.Latitude, Place.Longitude, Place.Label));
        } else if (searchResult.getType() == SearchResult.SearchType.Address) {
            // An address: the stops near it, like a long press on the map
            AddressSearch.AddressResult Found = (AddressSearch.AddressResult) searchResult.getData();
            OnMapLongClickListener(new LatLng(Found.Latitude, Found.Longitude));
        }
    }

    private void OnMapLongClickListener(LatLng latLng) {
        if (PlannerState != null) {
            if (MapPickForFrom != null) {
                OnMapPickPoint(latLng);
            } else {
                ShowPlannerPointDialog(latLng);
            }
            return;
        }

        ShowNearStops(latLng);
    }

    // The stops around a point (long click on the map, a link)
    private void ShowNearStops(LatLng latLng) {
        AddBackStack();
        LeavePlannerMode();

        if (!CurrentBusTrack.equals("-1")) {
            CurrentBusTrack = "-1";
            busLine = null;
        }

        SelectedPlace = latLng;

        MarkerRenderer();

        ZoomTo(latLng);

        ShowBottomSheetNearStops();
    }

    private void ShowBottomSheetNearStops() {
        try {
            BottomSheetSetNormalParams(65);

            BottomSheetNearStops NearStopFragment = BottomSheetNearStops.newInstance(SelectedPlace.latitude, SelectedPlace.longitude, busStops, busPlaces);
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragmentContainerView2, NearStopFragment)
                    .commit();
        } catch (Exception ignored) {

        }
    }

    public String getAddressFromLatLng(LatLng latLng) {
        Geocoder gcd = new Geocoder(getBaseContext(), Locale.getDefault());

        List<Address> addresses;
        try {
            addresses = gcd.getFromLocation(latLng.latitude, latLng.longitude, 1);

            if (addresses != null && !addresses.isEmpty()) {
                return addresses.get(0).getAddressLine(0).split(",")[1];
            } else {
                return latLng.latitude + ", " + latLng.longitude;
            }
        } catch (Exception e) {
            return latLng.latitude + ", " + latLng.longitude;
        }
    }

    private void ToggleAllBusVisibility() {
        UserDatabase userDatabase = new UserDatabase(this);

        String AllBusVisible = userDatabase.GetPreference("AllBusVisible");
        if (AllBusVisible == null || AllBusVisible.equals("true")) {
            userDatabase.SetPreference("AllBusVisible", "false");
            ((FloatingActionButton)findViewById(R.id.AllBusVisibilityToggle)).setImageResource(R.drawable.baseline_visibility_24);
        } else {
            userDatabase.SetPreference("AllBusVisible", "true");
            ((FloatingActionButton)findViewById(R.id.AllBusVisibilityToggle)).setImageResource(R.drawable.baseline_disabled_visible_24);
        }

        if (DetermineMode() == Mode.IncBus) {
            ShowBottomSheetIncomingBuses();
            MarkerRenderer();
        }

        if (DetermineMode() == Mode.NearStops) {
            ShowBottomSheetNearStops();
            MarkerRenderer();
        }
    }

    private void SelectPosUserPos() {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        fusedLocationClient.getLastLocation()
                .addOnSuccessListener(this, location -> {
                    if (location != null) {
                        if (PlannerState != null) {
                            // Route planner: only show where the user is
                            ZoomTo(new LatLng(location.getLatitude(), location.getLongitude()));
                        } else {
                            OnMapLongClickListener(new LatLng(location.getLatitude(), location.getLongitude()));
                        }
                    }
                });
    }

    public void SetUserTouchedMap(boolean value){
        UserTouchedMap = value;
    }

    public boolean isUserTouchedMap() {
        return UserTouchedMap;
    }

    public void IncBusSelectedDate(IncomBusBackStack Data) {
        AddBackStack();

        IncomBusMode = Data;
    }

    @Override
    protected void onResume() {
        super.onResume();

        UpdateBackCallback();

        if (OnStartFragmentError) {
            ShowBottomSheetIncomingBuses();
            OnStartFragmentError = false;
        }
    }

    public void CollapseBottomSheet() {
        SetSheetState(BottomSheetBehavior.STATE_HALF_EXPANDED);
    }

    private void ShowAbout() {
        MaterialAlertDialogBuilder welcomeAlert  = new MaterialAlertDialogBuilder(this);
        welcomeAlert.setMessage(R.string.AboutText);
        welcomeAlert.setTitle(R.string.AboutUsMenu);
        welcomeAlert.setPositiveButton(R.string.Ok,null);
        welcomeAlert.setCancelable(false);
        welcomeAlert.create().show();
    }

    private boolean isPrivacyOptionsRequired() {
        try {
            return consentInformation.getPrivacyOptionsRequirementStatus()
                    == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
        } catch (Exception e) {
            return false;
        }
    }

    private void ShowPrivacySettings() {
        if (isPrivacyOptionsRequired()) {
            UserMessagingPlatform.showPrivacyOptionsForm(
                    this,
                    formError -> {
                    }
            );
        } else {
            Toast.makeText(this, R.string.PrivacySettingsNotAvailable, Toast.LENGTH_LONG).show();
        }
    }

    public void OpenSwitchActivity(String TripID, String StopID, String CurrentStopID, String Date) {
        Intent SwitchIntent = new Intent(this, SwitchActivity.class);
        SwitchIntent.putExtra("StopId", StopID);
        SwitchIntent.putExtra("CurrentStopId", CurrentStopID);
        SwitchIntent.putExtra("TripId", TripID);
        SwitchIntent.putExtra("Date", Date);
        switchResultLaunch.launch(SwitchIntent);
    }

    // ---- Links of the website (App Links, the format is in ShareLinks / docs/links.md) ----

    /**
     * Opens the screen of a link. Broken or unknown parameters fall back to the defaults, a broken
     * main id (or an unknown path) to the normal start. Returns true if a screen of the map was
     * opened, the closest stop of the GPS must not replace it then.
     */
    private boolean OpenAppLink(String Link) {
        try {
            Uri Url = Uri.parse(Link);
            if (!ShareLinks.IsAppLink(Url)) {
                return false;
            }
            List<String> Segments = Url.getPathSegments();
            String Screen = Segments.isEmpty() ? "" : Segments.get(0);
            boolean Shown = false;
            switch (Screen) {
                case "":
                    OpenHomeLink(Url);
                    break;
                case "stop":
                    Shown = Segments.size() > 1 && OpenStopLink(Segments.get(1), Url);
                    break;
                case "trip":
                    Shown = Segments.size() > 1 && OpenTripLink(Segments.get(1), Url);
                    break;
                case "near":
                    Shown = OpenNearLink(Url);
                    break;
                case "plan":
                    Shown = OpenPlanLink(Url);
                    break;
                // Screens over the map, the map starts as usual under them
                case "schedule":
                    OpenScheduleLink(Url);
                    break;
                case "active": {
                    String Type = Url.getQueryParameter("type");
                    ShowActiveBusActivity(Type != null && !Type.trim().isEmpty() ? Type : null);
                    break;
                }
                case "switch":
                    OpenSwitchLink(Url);
                    break;
            }
            if (Shown) {
                SkipStartupStop = true;
            }
            return Shown;
        } catch (RuntimeException e) {
            Log.e("Main", "App link: " + e);
            return false;
        }
    }

    private String Today() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    // /?link=<place>: the route planner to it, as a geo: link (the web's share target sends the
    // shared url as linkurl)
    private void OpenHomeLink(Uri Url) {
        List<String> Parts = new ArrayList<>();
        for (String Name : new String[]{"link", "linkurl"}) {
            String Value = Url.getQueryParameter(Name);
            if (Value != null && !Value.trim().isEmpty()) {
                Parts.add(Value);
            }
        }
        if (!Parts.isEmpty()) {
            OpenLocationLink(TextUtils.join(" ", Parts));
        }
    }

    // /stop/<place>?platform=<stop>|all&date&time
    private boolean OpenStopLink(String PlaceValue, Uri Url) {
        int PlaceId;
        try {
            PlaceId = Integer.parseInt(PlaceValue);
        } catch (NumberFormatException e) {
            return false;
        }
        if (busPlaces.get(PlaceId) == null) {
            return false;
        }

        String Platform = Url.getQueryParameter("platform");
        String StopId;
        if ("all".equals(Platform)) {
            StopId = "-1";
        } else {
            BusStops Stop = Platform != null ? busStops.get(Platform) : null;
            StopId = Stop != null && Stop.getPlace() == PlaceId ? Stop.getId() : DefaultStopOfPlace(PlaceId);
        }

        // Only together, as the web reads them
        String Date = Url.getQueryParameter("date");
        String Time = Url.getQueryParameter("time");
        boolean CustomTime = ShareLinks.IsValidDate(Date) && ShareLinks.IsValidTime(Time);

        // As SelectStop, with any platform and the time of the link
        AddBackStack();
        LeavePlannerMode();

        if (!CurrentBusTrack.equals("-1")) {
            CurrentBusTrack = "-1";
            busLine = null;
        }
        SelectedPlace = null;

        CurrentPlace = PlaceId;
        CurrentStop = StopId;

        ZoomToMarker();

        IncomBusMode = CustomTime ? new IncomBusBackStack(Date, Time, true) : new IncomBusBackStack("", "", false);
        ShowBottomSheetIncomingBuses();
        MarkerRenderer();
        return true;
    }

    // /trip/<trip>?date&stop
    private boolean OpenTripLink(String TripId, Uri Url) {
        // The id ends up in SQL queries
        if (!ShareLinks.IsValidId(TripId) || BusLine.BusLinesByLineId(TripId, false, null, this) == null) {
            return false;
        }
        String Date = Url.getQueryParameter("date");
        if (!ShareLinks.IsValidDate(Date)) {
            Date = Today();
        }

        // The platform the sender came from: highlighted, and back leads to its buses (as in the app)
        String StopId = Url.getQueryParameter("stop");
        BusStops Stop = StopId != null ? busStops.get(StopId) : null;
        if (Stop != null) {
            AddBackStack();
            LeavePlannerMode();
            if (!CurrentBusTrack.equals("-1")) {
                CurrentBusTrack = "-1";
                busLine = null;
            }
            SelectedPlace = null;
            CurrentPlace = Stop.getPlace();
            CurrentStop = Stop.getId();
            IncomBusMode = new IncomBusBackStack("", "", false);
        }

        TrackBus(TripId, Date);
        return true;
    }

    // /near?lat&lon
    private boolean OpenNearLink(Uri Url) {
        double Lat;
        double Lon;
        try {
            Lat = Double.parseDouble(Url.getQueryParameter("lat"));
            Lon = Double.parseDouble(Url.getQueryParameter("lon"));
        } catch (NullPointerException | NumberFormatException e) {
            return false;
        }
        if (Double.isNaN(Lat) || Double.isNaN(Lon) || Math.abs(Lat) > 90 || Math.abs(Lon) > 180) {
            return false;
        }
        ShowNearStops(new LatLng(Lat, Lon));
        return true;
    }

    // /plan?from&to&arrive&date&time&r
    private boolean OpenPlanLink(Uri Url) {
        String MyLocationLabel = getString(R.string.RoutePlannerMyLocation);
        String PointLabel = getString(R.string.RoutePlannerMapPoint);
        PlannerPlace From = ShareLinks.DecodePlace(Url.getQueryParameter("from"), busPlaces, MyLocationLabel, PointLabel);
        PlannerPlace To = ShareLinks.DecodePlace(Url.getQueryParameter("to"), busPlaces, MyLocationLabel, PointLabel);
        // "me" is the one who opens it, if the app may know the position
        if (From != null && From.getType() == PlannerPlace.Kind.MyLocation) {
            From = MyLocationPlace();
        }
        if (To != null && To.getType() == PlannerPlace.Kind.MyLocation) {
            To = MyLocationPlace();
        }
        // A bus can only be the start
        if (To != null && To.getType() == PlannerPlace.Kind.Bus) {
            To = null;
        }

        boolean ArriveBy = "1".equals(Url.getQueryParameter("arrive"));
        String Date = Url.getQueryParameter("date");
        String Time = Url.getQueryParameter("time");
        if (!ShareLinks.IsValidTime(Time)) {
            // Now (only for leaving)
            ArriveBy = false;
            Date = null;
            Time = null;
        } else if (!ShareLinks.IsValidDate(Date)) {
            Date = PlannerData.Today();
        }

        OpenRoutePlanner(From, To);
        // Before the sheet reads them: its fragment is created after the commit of OpenRoutePlanner
        SetPlannerTime(ArriveBy, Date, Time);
        String Ref = Url.getQueryParameter("r");
        if (PlannerState != null && ShareLinks.IsValidRef(Ref)) {
            PlannerState.setSelectedRef(Ref);
        }
        return true;
    }

    // /schedule?stop&line&dir&date&pre
    private void OpenScheduleLink(Uri Url) {
        String StopId = Url.getQueryParameter("stop");
        if (StopId == null || !busStops.containsKey(StopId)) {
            StopId = "-1";
        }

        // A known line only, the name ends up in SQL queries
        String LineNum = Url.getQueryParameter("line");
        boolean KnownLine = false;
        if (LineNum != null) {
            for (BusNum Line : new NewGTFSDatabase(this).GetActiveBusLines()) {
                if (LineNum.equals(Line.getLineName())) {
                    KnownLine = true;
                    break;
                }
            }
        }
        if (!KnownLine) {
            ShowSchedule(StopId, null, null, null, false);
            return;
        }

        String Direction = "O".equals(Url.getQueryParameter("dir")) ? "O" : "V";
        String Date = Url.getQueryParameter("date");
        if (!ShareLinks.IsValidDate(Date)) {
            Date = Today();
        }
        ShowSchedule(StopId, LineNum, Direction, Date, "1".equals(Url.getQueryParameter("pre")));
    }

    // /switch?trip&stop&current&date
    private void OpenSwitchLink(Uri Url) {
        String TripId = Url.getQueryParameter("trip");
        String StopId = Url.getQueryParameter("stop");
        BusStops Stop = StopId != null ? busStops.get(StopId) : null;
        // The id ends up in SQL queries
        if (Stop == null || !ShareLinks.IsValidId(TripId)) {
            return;
        }
        // The screen needs a run through the stop
        BusLine Line = BusLine.BusLinesByLineId(TripId, false, null, this);
        if (Line == null || Line.getStops() == null) {
            return;
        }
        boolean StopOnLine = false;
        for (LineInfoTravelTime LineStop : Line.getStops()) {
            if (StopId.equals(LineStop.getStopId())) {
                StopOnLine = true;
                break;
            }
        }
        if (!StopOnLine) {
            return;
        }

        // A platform of the same stop, else the one of the run
        String CurrentStopId = Url.getQueryParameter("current");
        BusStops Current = CurrentStopId != null ? busStops.get(CurrentStopId) : null;
        if (Current == null || Current.getPlace() != Stop.getPlace()) {
            CurrentStopId = StopId;
        }

        // null: the run of today (live)
        String Date = Url.getQueryParameter("date");
        if (!ShareLinks.IsValidDate(Date) || Date.equals(Today())) {
            Date = null;
        }
        OpenSwitchActivity(TripId, StopId, CurrentStopId, Date);
    }


    // ---- Route planner ----

    private boolean HasLocationPermission() {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    // "My location" as a planner place, null without location permission
    @Nullable
    public PlannerPlace MyLocationPlace() {
        return HasLocationPermission() ? PlannerPlace.MyLocation(getString(R.string.RoutePlannerMyLocation)) : null;
    }

    /**
     * Opens the route planner (entry points: main screen button, stop sheet, bus tracking, map
     * point). Back (or the back button of the planner bar) returns to the screen it was opened from.
     */
    public void OpenRoutePlanner(@Nullable PlannerPlace From, @Nullable PlannerPlace To) {
        if (searchView != null && searchView.isShowing()) {
            searchView.hide();
        }
        if (PlannerState == null) {
            AddBackStack();
        }
        PlannerState = new RoutePlannerState(From, To);
        PlannerMap = null;
        MapPickForFrom = null;

        if (BusMarker != null) {
            if (MarkerAnimator != null) {
                MarkerAnimator.cancel();
            }
            BusMarker.remove();
            BusMarker = null;
        }

        ApplyPlannerUi();
        ShowBottomSheetRoutePlanner();
        MarkerRenderer();
        UpdateBackCallback();

        // Ask for the missing place right away
        if (From == null || To == null) {
            final boolean ForFrom = From == null;
            findViewById(R.id.RoutePlannerBar).postDelayed(() -> {
                if (PlannerState != null && (ForFrom ? PlannerState.getFrom() : PlannerState.getTo()) == null) {
                    OpenPlacePicker(ForFrom);
                }
            }, 300);
        }
    }

    // The back button of the planner bar: back to the screen the planner was opened from
    private void CloseRoutePlanner() {
        if (PlannerState == null) {
            return;
        }
        if (searchView.isShowing()) {
            searchView.hide();
        }
        if (backStack.isEmpty()) {
            LeavePlannerMode();
            ShowBottomSheetNoSelection();
            MarkerRenderer();
            UpdateBackCallback();
            return;
        }
        RestorePrevState();
    }

    // Another screen replaces the planner (its state is in the back stack already)
    private void LeavePlannerMode() {
        if (PlannerState == null) {
            return;
        }
        PlannerState = null;
        PlannerMap = null;
        PickerForFrom = null;
        MapPickForFrom = null;
        if (searchView != null && searchView.isShowing()) {
            searchView.hide();
        }
        ApplyPlannerUi();
    }

    private void ApplyPlannerUi() {
        boolean Active = PlannerState != null;
        findViewById(R.id.RoutePlannerBar).setVisibility(Active ? View.VISIBLE : View.GONE);
        // Invisible, not gone: the search view (the place picker) animates from its position
        findViewById(R.id.search_bar).setVisibility(Active ? View.INVISIBLE : View.VISIBLE);
        findViewById(R.id.AllBusVisibilityToggle).setVisibility(Active ? View.GONE : View.VISIBLE);
        findViewById(R.id.RoutePlannerButton).setVisibility(Active ? View.GONE : View.VISIBLE);
        UpdatePlannerBar();
        UpdateSheetExpandedOffset();
    }

    private void UpdatePlannerBar() {
        if (PlannerState == null) {
            return;
        }
        TextView From = findViewById(R.id.RoutePlannerFrom);
        TextView To = findViewById(R.id.RoutePlannerTo);
        boolean PickingFrom = MapPickForFrom != null && MapPickForFrom;
        boolean PickingTo = MapPickForFrom != null && !MapPickForFrom;
        // The field being chosen on the map is empty with "Choose on map" in it
        From.setText(PlannerState.getFrom() != null && !PickingFrom ? PlannerState.getFrom().getLabel() : "");
        To.setText(PlannerState.getTo() != null && !PickingTo ? PlannerState.getTo().getLabel() : "");
        From.setHint(PickingFrom ? R.string.RoutePlannerPickOnMap : R.string.RoutePlannerFromHint);
        To.setHint(PickingTo ? R.string.RoutePlannerPickOnMap : R.string.RoutePlannerToHint);
        findViewById(R.id.RoutePlannerMapPickHint).setVisibility(MapPickForFrom != null ? View.VISIBLE : View.GONE);
    }

    // Phone layout: the expanded sheet stops below the planner bar instead of covering it
    private void UpdateSheetExpandedOffset() {
        if (bottomSheetBehavior == null || IsFixedPanel()) {
            return;
        }
        int Offset = 0;
        View Bar = findViewById(R.id.RoutePlannerBar);
        if (PlannerState != null && CurrentLayoutMode == LayoutMode.Phone && Bar.getHeight() > 0) {
            View Coordinator = findViewById(R.id.coordinatorLayout);
            int dp4 = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 4, getResources().getDisplayMetrics()));
            Offset = Math.max(0, Bar.getBottom() + dp4 - Coordinator.getTop());
        }
        if (bottomSheetBehavior.getExpandedOffset() != Offset) {
            bottomSheetBehavior.setExpandedOffset(Offset);
            SetBottomsheetParamsAfterLayout();
        }
    }

    // Top padding of the map: below the search bar, or below the planner bar
    private int MapTop() {
        int dp20 = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 20, getResources().getDisplayMetrics()));
        View Bar = findViewById(R.id.RoutePlannerBar);
        if (PlannerState != null && Bar.getHeight() > 0) {
            return Bar.getBottom() + dp20 / 2;
        }
        return (dp20 * 4) + MapTopPadding;
    }

    // Header height visible in the collapsed sheet (margin under the drag handle + time row)
    private static final int PLANNER_SHEET_HEADER_DP = 96;

    // Bus tracking: margin under the drag handle (18) + the route and share buttons in a column (94)
    private static final int TRACK_SHEET_HEADER_DP = 112;

    private void ShowBottomSheetRoutePlanner() {
        BottomSheetSetNormalParams(PLANNER_SHEET_HEADER_DP);
        try {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragmentContainerView2, BottomSheetRoutePlannerFragment.newInstance())
                    .commit();
        } catch (Exception ignored) {
            OnStartFragmentError = true;
        }
    }

    // Back from the planner to "nothing selected" (it was opened before the GPS found a stop)
    private void ShowBottomSheetNoSelection() {
        BottomSheetSetNormalParams(65);
        try {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragmentContainerView2, InfoFragment.newInstance(getString(R.string.GPSHint), -1))
                    .commit();
        } catch (Exception ignored) {
        }
        GetClosestStop();
    }

    private void RefreshPlannerSheet() {
        Fragment Current = getSupportFragmentManager().findFragmentById(R.id.fragmentContainerView2);
        if (Current instanceof BottomSheetRoutePlannerFragment) {
            ((BottomSheetRoutePlannerFragment) Current).Refresh();
        } else if (PlannerState != null) {
            ShowBottomSheetRoutePlanner();
        }
    }

    @Nullable
    public RoutePlannerState GetPlannerState() {
        return PlannerState;
    }

    public void SetPlannerTime(boolean ArriveBy, @Nullable String Date, @Nullable String Time) {
        if (PlannerState != null) {
            PlannerState.setTime(ArriveBy, Date, Time);
        }
    }

    // The option the user has chosen (Journey.Ref): kept from now on, see RoutePlannerState
    public void SetPlannerSelectedRef(@Nullable String Ref) {
        if (PlannerState != null) {
            PlannerState.setSelectedRef(Ref);
        }
    }

    // The selected option on the map (null: nothing to show)
    public void SetPlannerMap(@Nullable PlannerData.MapData Data, boolean Zoom) {
        if (PlannerState == null) {
            return;
        }
        PlannerMap = Data;
        MarkerRenderer();
        if (Zoom && Data != null) {
            ZoomToPlannerMap(Data);
        }
    }

    private int ResolveColor(int Attr) {
        TypedValue Value = new TypedValue();
        getTheme().resolveAttribute(Attr, Value, true);
        return Value.resourceId != 0 ? ContextCompat.getColor(this, Value.resourceId) : Value.data;
    }

    private void RenderPlannerMap() {
        PlannerData.MapData Data = PlannerMap;
        if (Data == null) {
            return;
        }

        int BusColor = ResolveColor(androidx.appcompat.R.attr.colorPrimary);
        int WalkColor = ResolveColor(com.google.android.material.R.attr.colorOnSurfaceVariant);
        float Density = getResources().getDisplayMetrics().density;

        for (List<LatLng> Line : Data.BusLines) {
            googleMap.addPolyline(new PolylineOptions().addAll(Line).width(5 * Density).color(BusColor).geodesic(true));
        }
        List<PatternItem> Dotted = Arrays.asList(new Dot(), new Gap(6 * Density));
        for (List<LatLng> Line : Data.WalkLines) {
            googleMap.addPolyline(new PolylineOptions().addAll(Line).width(4 * Density).color(WalkColor).pattern(Dotted));
        }

        BitmapDescriptor StopIcon = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapStopSelected));
        for (int i = 0; i < Data.StopIds.size(); i++) {
            Marker Stop = googleMap.addMarker(new MarkerOptions().position(Data.StopPositions.get(i)).icon(StopIcon));
            if (Stop != null) {
                Stop.setTag(new MarkerDescriptor(MarkerDescriptor.Types.Stop, Data.StopIds.get(i)));
            }
        }

        // The pin of a long press on the map, for the start / destination point too
        BitmapDescriptor Pin = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.LocationPin));
        if (Data.FromPoint != null) {
            Marker From = googleMap.addMarker(new MarkerOptions().position(Data.FromPoint).icon(Pin));
            if (From != null) {
                From.setTag(new MarkerDescriptor(MarkerDescriptor.Types.PinPoint, "-1"));
                From.setZIndex(Float.MAX_VALUE - 1);
            }
        }
        if (Data.ToPoint != null) {
            Marker To = googleMap.addMarker(new MarkerOptions().position(Data.ToPoint).icon(Pin));
            if (To != null) {
                To.setTag(new MarkerDescriptor(MarkerDescriptor.Types.PinPoint, "-1"));
                To.setZIndex(Float.MAX_VALUE - 1);
            }
        }

        // Live position of the buses of the option (click: bus tracking)
        for (PlannerData.BusMarker Bus : Data.Buses) {
            Marker BusMarkerOnMap = googleMap.addMarker(new MarkerOptions().position(Bus.Position).icon(BitmapDescriptorFactory.fromBitmap(HelperProvider.GetBusBitmap(Bus.TripId, Bus.LineName, this))));
            if (BusMarkerOnMap != null) {
                BusMarkerOnMap.setTag(new MarkerDescriptor(MarkerDescriptor.Types.Bus, Bus.TripId));
                BusMarkerOnMap.setZIndex(Float.MAX_VALUE);
            }
        }
    }

    private void ZoomToPlannerMap(PlannerData.MapData Data) {
        if (!IsMapInitialized) {
            return;
        }
        LatLngBounds.Builder Bounds = LatLngBounds.builder();
        int Count = 0;
        for (List<LatLng> Line : Data.BusLines) {
            for (LatLng Point : Line) {
                Bounds.include(Point);
                Count++;
            }
        }
        for (List<LatLng> Line : Data.WalkLines) {
            for (LatLng Point : Line) {
                Bounds.include(Point);
                Count++;
            }
        }
        if (Count == 0) {
            return;
        }
        try {
            int dp48 = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 48, getResources().getDisplayMetrics()));
            googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(Bounds.build(), dp48));
        } catch (Exception ignored) {
            // The map is not laid out yet
        }
    }

    // The search view as the place picker of the planner
    private void OpenPlacePicker(boolean ForFrom) {
        if (PlannerState == null || searchView == null || searchView.isShowing()) {
            return;
        }
        EndMapPick();
        PickerForFrom = ForFrom;
        searchView.setHint(ForFrom ? R.string.RoutePlannerFromHint : R.string.RoutePlannerToHint);
        searchView.getEditText().setText("");
        searchView.show();
    }

    private void OnPlannerPlacePicked(SearchResult Picked, boolean ForFrom) {
        if (PlannerState == null) {
            return;
        }

        PlannerPlace Place = null;
        switch (Picked.getType()) {
            case PickOnMap:
                StartMapPick(ForFrom);
                return;
            case MyLocation:
                if (!HasLocationPermission()) {
                    ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
                }
                Place = PlannerPlace.MyLocation(getString(R.string.RoutePlannerMyLocation));
                break;
            case Stop:
                BusPlaces BusPlace = (BusPlaces) Picked.getData();
                Place = PlannerPlace.OfStop(BusPlace.getId(), BusPlace.getName());
                break;
            case FavPlace:
                UserDatabase.FavoritePlace Favorite = (UserDatabase.FavoritePlace) Picked.getData();
                Place = PlannerPlace.OfPoint(Favorite.Latitude, Favorite.Longitude, Favorite.Label);
                break;
            case Address:
                AddressSearch.AddressResult Found = (AddressSearch.AddressResult) Picked.getData();
                Place = PlannerPlace.OfPoint(Found.Latitude, Found.Longitude, Found.Label());
                break;
            case FavStop:
                // A favorite is a platform: plan from / to the whole stop
                BusStops Stop = busStops.get((String) Picked.getData());
                BusPlaces StopPlace = Stop != null ? busPlaces.get(Stop.getPlace()) : null;
                if (StopPlace != null) {
                    Place = PlannerPlace.OfStop(StopPlace.getId(), StopPlace.getName());
                }
                break;
            default:
                break;
        }
        if (Place == null) {
            return;
        }

        if (ForFrom) {
            PlannerState.setFrom(Place);
        } else {
            PlannerState.setTo(Place);
        }
        UpdatePlannerBar();
        RefreshPlannerSheet();
    }

    // Long press on the map while the planner is open
    private void ShowPlannerPointDialog(LatLng latLng) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.RoutePlannerMapPoint)
                .setItems(new CharSequence[]{getString(R.string.RoutePlannerFromHere), getString(R.string.RoutePlannerToHere)}, (dialog, which) -> SetPlannerPoint(latLng, which == 0))
                .show();
    }

    private void SetPlannerPoint(LatLng latLng, boolean ForFrom) {
        if (PlannerState == null) {
            return;
        }
        final PlannerPlace Point = PlannerPlace.OfPoint(latLng.latitude, latLng.longitude, getString(R.string.RoutePlannerMapPoint));
        if (ForFrom) {
            PlannerState.setFrom(Point);
        } else {
            PlannerState.setTo(Point);
        }
        UpdatePlannerBar();
        RefreshPlannerSheet();

        // The address as the name of the point (network, so in the background)
        new Thread(() -> {
            String Address = getAddressFromLatLng(latLng);
            runOnUiThread(() -> {
                if (PlannerState == null || Address == null || Address.trim().isEmpty() || Address.equals(latLng.latitude + ", " + latLng.longitude)) {
                    return;
                }
                if (ForFrom && PlannerState.getFrom() == Point) {
                    PlannerState.RelabelFrom(Point.WithLabel(Address.trim()));
                } else if (!ForFrom && PlannerState.getTo() == Point) {
                    PlannerState.RelabelTo(Point.WithLabel(Address.trim()));
                }
                UpdatePlannerBar();
            });
        }).start();
    }

    // "Choose on map" of the place picker: the map shows every stop, a tap on one of them picks
    // the stop, a tap (or long press) anywhere else the point. Back or the cancel button of the
    // planner bar ends it without a change.
    private void StartMapPick(boolean ForFrom) {
        if (PlannerState == null) {
            return;
        }
        int State = bottomSheetBehavior.getState();
        MapPickSheetState = State == BottomSheetBehavior.STATE_COLLAPSED || State == BottomSheetBehavior.STATE_EXPANDED ? State : BottomSheetBehavior.STATE_HALF_EXPANDED;
        MapPickForFrom = ForFrom;
        UpdatePlannerBar();
        // Out of the way of the map
        SetSheetState(BottomSheetBehavior.STATE_COLLAPSED);
        MarkerRenderer();
        UpdateBackCallback();
    }

    // Leaves the map pick (if it is on), the sheet stays as it is
    private void EndMapPick() {
        if (MapPickForFrom == null) {
            return;
        }
        MapPickForFrom = null;
        UpdatePlannerBar();
        MarkerRenderer();
        UpdateBackCallback();
    }

    private void CancelMapPick() {
        if (MapPickForFrom == null) {
            return;
        }
        EndMapPick();
        SetSheetState(MapPickSheetState);
    }

    private void OnMapClickListener(LatLng latLng) {
        if (PlannerState != null && MapPickForFrom != null) {
            OnMapPickPoint(latLng);
        }
    }

    private void OnMapPickPoint(LatLng latLng) {
        if (PlannerState == null || MapPickForFrom == null) {
            return;
        }
        boolean ForFrom = MapPickForFrom;
        EndMapPick();
        SetPlannerPoint(latLng, ForFrom);
        SetSheetState(BottomSheetBehavior.STATE_HALF_EXPANDED);
    }

    private void OnMapPickMarkerClick(Marker marker, MarkerDescriptor Md) {
        if (PlannerState == null || MapPickForFrom == null) {
            return;
        }
        BusPlaces Picked = null;
        if (Md.getType() == MarkerDescriptor.Types.Place) {
            try {
                Picked = busPlaces.get(Integer.parseInt(Md.getId()));
            } catch (NumberFormatException ignored) {
            }
        } else if (Md.getType() == MarkerDescriptor.Types.Stop) {
            // A platform: the whole stop, like a favorite stop in the picker
            BusStops Stop = busStops.get(Md.getId());
            Picked = Stop != null ? busPlaces.get(Stop.getPlace()) : null;
        }
        if (Picked == null) {
            // Not a stop: the point under it
            OnMapPickPoint(marker.getPosition());
            return;
        }

        boolean ForFrom = MapPickForFrom;
        EndMapPick();
        PlannerPlace Place = PlannerPlace.OfStop(Picked.getId(), Picked.getName());
        if (ForFrom) {
            PlannerState.setFrom(Place);
        } else {
            PlannerState.setTo(Place);
        }
        UpdatePlannerBar();
        RefreshPlannerSheet();
        SetSheetState(BottomSheetBehavior.STATE_HALF_EXPANDED);
    }

    // Every stop for the map pick, the same markers as the main map without a selection
    private void RenderMapPickStops() {
        BitmapDescriptor PlaceIcon = BitmapDescriptorFactory.fromBitmap(HelperProvider.getBitmap(smallMarkerMode ? HelperProvider.Bitmaps.MapSmallPlace : HelperProvider.Bitmaps.MapPlace));
        for (BusPlaces busPlace : busPlaces.values()) {
            Marker marker = googleMap.addMarker(new MarkerOptions().position(new LatLng(busPlace.getGpsLatitude(), busPlace.getGpsLongitude())).icon(PlaceIcon));
            if (marker != null) {
                marker.setTag(new MarkerDescriptor(MarkerDescriptor.Types.Place, Integer.toString(busPlace.getId())));
                PlaceMarkers.add(marker);
            }
        }
    }

    // ---- Large screen layout ----

    // In the tabletop layout the sheet is always expanded and can not be moved
    private boolean IsFixedPanel() {
        return CurrentLayoutMode == LayoutMode.Tabletop;
    }

    // The sheet is next to the map (tablet split view, landscape phone): the map and its buttons
    // don't have to move up with the sheet
    private boolean IsSheetBesideMap() {
        return CurrentLayoutMode == LayoutMode.SidePanel || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    // The sheet can be swiped away only on landscape phones, where it covers the map
    private boolean IsSheetHideable() {
        return CurrentLayoutMode == LayoutMode.Phone && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    // Map padding. In the split view the start half of the map is covered by the sheet, so the
    // camera centers on the other half.
    private void SetMapPadding(int top, int bottom) {
        if (!IsMapInitialized) {
            return;
        }

        int left = 0;
        int right = 0;

        if (CurrentLayoutMode == LayoutMode.SidePanel) {
            View panel = findViewById(R.id.coordinatorLayout);
            View map = findViewById(R.id.map);

            if (map.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
                right = Math.max(0, map.getRight() - panel.getLeft());
            } else {
                left = Math.max(0, panel.getRight() - map.getLeft());
            }
        }

        googleMap.setPadding(left, top, right, bottom);
    }

    // Sheet state changes only apply to the phone layout
    private void SetSheetState(int state) {
        if (IsFixedPanel()) {
            return;
        }
        bottomSheetBehavior.setState(state);
    }

    private LayoutMode DetermineLayoutMode() {
        if (PostureTracker != null && PostureTracker.IsTabletop()) {
            return LayoutMode.Tabletop;
        }
        if (ListDetailController.IsTwoPane(getResources().getConfiguration())) {
            return LayoutMode.SidePanel;
        }
        return LayoutMode.Phone;
    }

    // Switches between the phone, the side panel and the tabletop layout if needed. Called on
    // configuration changes (folding / unfolding) and on tabletop posture changes.
    private void ApplyLayoutMode() {
        LayoutMode mode = DetermineLayoutMode();
        LayoutMode previous = CurrentLayoutMode;

        if (mode == previous) {
            // Same mode (the layout XML is the phone layout), only the sizes may have changed
            UpdatePanelLayout();
            if (IsFixedPanel()) {
                SetBottomsheetParamsAfterLayout();
            }
            return;
        }
        CurrentLayoutMode = mode;

        boolean fixed = IsFixedPanel();
        boolean wasFixed = previous == LayoutMode.Tabletop;

        findViewById(R.id.drag_handle).setVisibility(fixed ? View.GONE : View.VISIBLE);

        if (fixed && !wasFixed) {
            bottomSheetBehavior.setDraggable(false);
            bottomSheetBehavior.setHideable(false);
            bottomSheetBehavior.setFitToContents(false);
            bottomSheetBehavior.setExpandedOffset(0);
            bottomSheetBehavior.setMaxHeight(-1);
            bottomSheetBehavior.setShouldRemoveExpandedCorners(false);
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            IsBackButtonHalfExpanded = false;
        } else if (!fixed && wasFixed) {
            bottomSheetBehavior.setDraggable(true);
            bottomSheetBehavior.setShouldRemoveExpandedCorners(true);
            RestoreBottomSheet();
        } else {
            // Phone <-> split view: the sheet stays draggable, only its place changes
            bottomSheetBehavior.setHideable(IsSheetHideable() || bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_HIDDEN);
        }

        UpdatePanelLayout();
        SetBottomsheetParamsAfterLayout();
        UpdateBackCallback();
    }

    // Back to the bottom sheet after the side panel / tabletop layout (e.g. the foldable was folded)
    private void RestoreBottomSheet() {
        bottomSheetBehavior.setHideable(IsSheetHideable());

        switch (DetermineMode()) {
            case IncBus:
            case NearStops:
                BottomSheetSetNormalParams(65);
                bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);
                break;
            case TrackBus:
                BottomSheetSetNormalParams(TRACK_SHEET_HEADER_DP);
                bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);
                break;
            case RoutePlanner:
                BottomSheetSetNormalParams(PLANNER_SHEET_HEADER_DP);
                bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);
                break;
            default:
                // Nothing selected yet (GPS loading screen), like after the start
                int height = getResources().getDisplayMetrics().heightPixels / 10;
                bottomSheetBehavior.setPeekHeight(height);
                bottomSheetBehavior.setMaxHeight(height);
                bottomSheetBehavior.setHideable(false);
                bottomSheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
                break;
        }
    }

    // Top and bottom edge of the fold in the coordinates of the root layout (tabletop posture only)
    @Nullable
    private int[] GetFoldPosition() {
        Rect hinge = PostureTracker != null ? PostureTracker.GetHingeBounds() : null;
        if (hinge == null) {
            return null;
        }

        View root = findViewById(R.id.MainActivityViewLayout);
        int[] location = new int[2];
        root.getLocationInWindow(location);
        int height = root.getHeight() > 0 ? root.getHeight() : getWindow().getDecorView().getHeight();

        int top = Math.max(0, Math.min(height, hinge.top - location[1]));
        int bottom = Math.max(top, Math.min(height, hinge.bottom - location[1]));
        return new int[]{top, bottom};
    }

    // Position of the search bar and the bottom sheet / panel.
    // The search view always fills the whole screen (also in the split view): the Material expand
    // animation measures the search bar position from the search view's parent, so a search view
    // that does not start at the parent's start edge animates to the wrong place.
    private void UpdatePanelLayout() {
        View root = findViewById(R.id.MainActivityViewLayout);
        View coordinator = findViewById(R.id.coordinatorLayout);
        View searchBarContainer = findViewById(R.id.search_bar_cont);

        ConstraintLayout.LayoutParams sheetParams = (ConstraintLayout.LayoutParams) coordinator.getLayoutParams();
        ConstraintLayout.LayoutParams barParams = (ConstraintLayout.LayoutParams) searchBarContainer.getLayoutParams();

        // The sheet may use the whole width (no Material max width), in the split view its
        // container is half of the screen
        bottomSheetBehavior.setMaxWidth(-1);

        sheetParams.setMarginStart(0);
        sheetParams.topToBottom = ConstraintLayout.LayoutParams.UNSET;

        if (CurrentLayoutMode == LayoutMode.SidePanel) {
            // Current window width (the views may not be laid out with the new size yet)
            int windowWidth = WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(this).getBounds().width();
            int contentWidth = Math.max(0, windowWidth - root.getPaddingLeft() - root.getPaddingRight());
            int half = contentWidth / 2;

            // Sheet on the start half, from the top (below the status bar) to the bottom
            sheetParams.width = half;
            sheetParams.height = ConstraintLayout.LayoutParams.MATCH_PARENT;
            sheetParams.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
            sheetParams.topToTop = ConstraintLayout.LayoutParams.UNSET;
            sheetParams.bottomToBottom = ConstraintLayout.LayoutParams.UNSET;
            sheetParams.topMargin = MapTopPadding;

            // Search bar on the map half
            barParams.width = contentWidth - half;
            barParams.startToStart = ConstraintLayout.LayoutParams.UNSET;
            barParams.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
        } else {
            barParams.width = ConstraintLayout.LayoutParams.MATCH_PARENT;
            barParams.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
            barParams.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;

            sheetParams.width = ConstraintLayout.LayoutParams.MATCH_PARENT;
            sheetParams.startToStart = ConstraintLayout.LayoutParams.UNSET;

            int[] fold = CurrentLayoutMode == LayoutMode.Tabletop ? GetFoldPosition() : null;

            if (fold != null) {
                // Tabletop: the sheet fills the whole width below the fold
                sheetParams.height = 0;
                sheetParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
                sheetParams.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
                sheetParams.topMargin = fold[1];
            } else {
                sheetParams.height = ConstraintLayout.LayoutParams.MATCH_PARENT;
                sheetParams.topToTop = ConstraintLayout.LayoutParams.UNSET;
                sheetParams.bottomToBottom = ConstraintLayout.LayoutParams.UNSET;
                sheetParams.topMargin = MapTopPadding;
            }
        }

        searchBarContainer.setLayoutParams(barParams);
        coordinator.setLayoutParams(sheetParams);

        // The route planner bar takes the place of the search bar
        View plannerBar = findViewById(R.id.RoutePlannerBar);
        ConstraintLayout.LayoutParams plannerParams = (ConstraintLayout.LayoutParams) plannerBar.getLayoutParams();
        int dp12 = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12, getResources().getDisplayMetrics()));
        plannerParams.topMargin = MapTopPadding + dp12 / 2;
        if (CurrentLayoutMode == LayoutMode.SidePanel) {
            plannerParams.width = barParams.width - 2 * dp12;
            plannerParams.startToStart = ConstraintLayout.LayoutParams.UNSET;
        } else {
            plannerParams.width = 0;
            plannerParams.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
        }
        plannerParams.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
        plannerBar.setLayoutParams(plannerParams);
        UpdateSheetExpandedOffset();
    }

    public void SetBottomsheetParams() {
        SetBottomsheetParams(bottomSheetBehavior.getState());
    }

    public void SetBottomsheetParams(int newState) {

        View bottomSheet = findViewById(R.id.standard_bottom_sheet);
        final FragmentContainerView fragmentView = findViewById(R.id.fragmentContainerView2);
        final FloatingActionButton ScheduleButton = findViewById(R.id.ShowScheduleButton);

        DisplayMetrics displayMetrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);

        int dp20 = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                20,
                displayMetrics
        ));

        ViewGroup.LayoutParams params = fragmentView.getLayoutParams();
        ConstraintLayout.LayoutParams params2 = (ConstraintLayout.LayoutParams) ScheduleButton.getLayoutParams();

        int mapTop = MapTop();
        int[] fold = IsFixedPanel() ? GetFoldPosition() : null;

        if (fold != null) {
            // Tabletop: the sheet fills the part below the fold, the map and its buttons are above it
            if (bottomSheet.getHeight() > 0) {
                params.height = bottomSheet.getHeight() - BottomInset;
            }

            View map = findViewById(R.id.map);
            int belowFold = Math.max(0, map.getBottom() - fold[0]);
            params2.bottomMargin = belowFold + dp20;
            SetMapPadding(mapTop, belowFold);
        } else if (newState == BottomSheetBehavior.STATE_HALF_EXPANDED) {
            IsBackButtonHalfExpanded = true;

            params.height = Math.round(bottomSheet.getMeasuredHeight() * bottomSheetBehavior.getHalfExpandedRatio());

            if (IsSheetBesideMap()) {
                SetMapPadding(mapTop, BottomInset);
                params2.bottomMargin = dp20 + BottomInset;
            } else {
                SetMapPadding(mapTop, params.height);
                params2.bottomMargin = params.height + dp20;
            }

        } else if (newState == BottomSheetBehavior.STATE_EXPANDED) {
            params.height = bottomSheet.getHeight() - BottomInset - bottomSheetBehavior.getExpandedOffset();

            if (IsSheetBesideMap()) {
                SetMapPadding(mapTop, BottomInset);
                params2.bottomMargin = dp20 + BottomInset;
            }
        } else if (newState == BottomSheetBehavior.STATE_COLLAPSED || newState == BottomSheetBehavior.STATE_HIDDEN) {
            if (IsSheetBesideMap()) {
                SetMapPadding(mapTop, BottomInset);
                params2.bottomMargin = dp20 + BottomInset;
            } else if (newState == BottomSheetBehavior.STATE_COLLAPSED) {
                SetMapPadding(mapTop, bottomSheetBehavior.getPeekHeight() + BottomInset);
                params2.bottomMargin = bottomSheetBehavior.getPeekHeight() + dp20 + BottomInset;
            }
        }

        fragmentView.setLayoutParams(params);
        ScheduleButton.setLayoutParams(params2);

        UpdateBackCallback();
    }
}