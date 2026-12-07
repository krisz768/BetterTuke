package hu.krisz768.bettertuke;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import hu.krisz768.bettertuke.Gtfs.GTFSDatabase;
import hu.krisz768.bettertuke.Gtfs.GTFSDatabaseManager;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabase;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabaseManager;
import hu.krisz768.bettertuke.UserDatabase.UserDatabase;

@SuppressLint("CustomSplashScreen")
public class SplashActivity extends AppCompatActivity {
    // How long the splash screen may cover the app while the database is checked. The window of the
    // activity is not drawn while the splash screen is kept, and touching the screen then causes an
    // ANR ("no focused window") after 5 seconds, e.g. when the update check is slow on a bad network.
    private static final long MAX_SPLASH_SCREEN_MS = 2000;

    private Date StartTime;
    private volatile boolean KeepSplashScreen = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        StartTime = new Date();

        SplashScreen splashScreen = SplashScreen.installSplashScreen(this);

        super.onCreate(savedInstanceState);

        splashScreen.setKeepOnScreenCondition(() -> KeepSplashScreen);
        // Shown after the splash screen if the check takes longer
        setContentView(R.layout.fragment_loading);
        new Handler(Looper.getMainLooper()).postDelayed(() -> KeepSplashScreen = false, MAX_SPLASH_SCREEN_MS);

        AddLog("init...");

        UserDatabase userDatabase = new UserDatabase(this);

        String AdEnabled = userDatabase.GetPreference("AdEnabled");

        String LaunchCounter = userDatabase.GetPreference("LaunchCounter");
        if (LaunchCounter == null) {
            userDatabase.SetPreference("LaunchCounter", "1");
        } else {
            try {
                int Count = Integer.parseInt(LaunchCounter);
                Count++;
                userDatabase.SetPreference("LaunchCounter", Integer.toString(Count));

                if (Count > 4 && AdEnabled == null) {
                    userDatabase.SetPreference("AdEnabled", "true");
                }
            } catch (Exception e) {
                userDatabase.SetPreference("LaunchCounter", "1");
            }
        }

        if (AdEnabled != null && AdEnabled.equals("false")) {
            userDatabase.SetPreference("AdEnabled", "true");
        }

        String FirstStart = userDatabase.GetPreference("FirstStartComplete");
        if (FirstStart != null && FirstStart.equals("true")){
            new Thread(this::CheckForUpdates).start();
        } else {
            // A new install: the website offer is only for the users of older versions
            userDatabase.SetPreference(MainActivity.WEB_PROMO_PREF, "true");
            ShowSetupScreen();
        }
    }

    private void CheckForUpdates() {
        AddLog("Check is database exist...\n(" + (new File(getFilesDir() + "/Database", "track.db")).getAbsolutePath() + ")");

        Context ctx = getApplicationContext();

        boolean UpdateGTFS = false;

        GTFSDatabaseManager gtfsDatabaseManager = new GTFSDatabaseManager(ctx);
        if (gtfsDatabaseManager.CheckForUpdate()){
            AddLog("Updating gtfs...");
            UpdateGTFS = true;
        }

        NewGTFSDatabaseManager NgtfsDatabaseManager = new NewGTFSDatabaseManager(ctx);
        if (NgtfsDatabaseManager.CheckForUpdate() || !NgtfsDatabaseManager.IsDatabaseValid()){
            AddLog("Updating new gtfs...");
            StartUpdate(true, UpdateGTFS);
        } else {
            if (UpdateGTFS) {
                StartUpdate(false, true);
            } else {
                AddLog("Database is up to date!");

                // Databases downloaded by older versions have no indexes yet
                new NewGTFSDatabase(ctx).CreateIndexes();
                new GTFSDatabase(ctx).CreateIndexes();

                StartMain();
            }

        }
    }

    // A place from outside: a geo: link opened with the app, or a text shared to it (e.g. a place
    // from Google Maps). MainActivity opens the route planner to it.
    private String LocationLinkOfIntent() {
        Intent I = getIntent();
        if (I == null) {
            return null;
        }
        if (Intent.ACTION_VIEW.equals(I.getAction()) && I.getData() != null && "geo".equalsIgnoreCase(I.getData().getScheme())) {
            return I.getDataString();
        }
        if (Intent.ACTION_SEND.equals(I.getAction()) && AppLinkOfIntent() == null) {
            CharSequence Text = I.getCharSequenceExtra(Intent.EXTRA_TEXT);
            String Subject = I.getStringExtra(Intent.EXTRA_SUBJECT);
            StringBuilder Sb = new StringBuilder();
            if (Subject != null && (Text == null || !Text.toString().contains(Subject))) {
                Sb.append(Subject).append('\n');
            }
            if (Text != null) {
                Sb.append(Text);
            }
            return Sb.length() == 0 ? null : Sb.toString();
        }
        return null;
    }

    private void AddLocationLink(Intent Next) {
        String Link = LocationLinkOfIntent();
        if (Link != null) {
            Next.putExtra("LocationLink", Link);
            // Into the app's own task, not the one of the app that shared the place, and reusing
            // the main screen if it is open
            Next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }
    }

    // A link of the website (App Links, see ShareLinks): MainActivity opens its screen, after the
    // database check like the links above
    private void AddAppLink(Intent Next) {
        String Link = AppLinkOfIntent();
        if (Link != null) {
            Next.putExtra("AppLink", Link);
            // Into the app's own task, reusing the main screen if it is open (onNewIntent)
            Next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }
    }

    private static final Pattern URL = Pattern.compile("https?://\\S+");

    // The website link the app is opened with, or one shared to it (a share of this app or the
    // website: a title and the link), which opens its screen and not the route planner
    private String AppLinkOfIntent() {
        Intent I = getIntent();
        if (I == null) {
            return null;
        }
        if (Intent.ACTION_VIEW.equals(I.getAction())) {
            return ShareLinks.IsAppLink(I.getData()) ? I.getDataString() : null;
        }
        if (Intent.ACTION_SEND.equals(I.getAction())) {
            CharSequence Text = I.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (Text != null) {
                Matcher M = URL.matcher(Text);
                while (M.find()) {
                    if (ShareLinks.IsAppLink(Uri.parse(M.group()))) {
                        return M.group();
                    }
                }
            }
        }
        return null;
    }

    private void StartMain() {
        Date FinishDate = new Date();
        if (FinishDate.getTime() - StartTime.getTime() < 500 && !(Build.VERSION.SDK_INT < 31)) {
            try {
                Thread.sleep(500 - (FinishDate.getTime() - StartTime.getTime()));
            }catch (Exception ignored) {

            }
        }

        Intent mainIntent = new Intent(this, MainActivity.class);

        Bundle b = getIntent().getExtras();

        if (b != null) {
            mainIntent.putExtra("ShortcutType", b.getInt("ShortcutType"));
            mainIntent.putExtra("ShortcutId", b.getString("ShortcutId"));
        }
        AddLocationLink(mainIntent);
        AddAppLink(mainIntent);

        startActivity(mainIntent);
    }

    private void StartUpdate(boolean BaseDB, boolean GTFSDB) {
        Date FinishDate = new Date();
        if (FinishDate.getTime() - StartTime.getTime() < 500 && !(Build.VERSION.SDK_INT < 31)) {
            try {
                Thread.sleep(500 - (FinishDate.getTime() - StartTime.getTime()));
            }catch (Exception ignored) {

            }
        }

        Intent updateIntent = new Intent(this, UpdateAndOnboarding.class);

        int Update = (BaseDB ? 1 : 0 ) + (GTFSDB ? 2 : 0 );

        updateIntent.putExtra("Update", true);
        updateIntent.putExtra("UpdateType", Update);

        Bundle b = getIntent().getExtras();

        if (b != null) {
            updateIntent.putExtra("ShortcutType", b.getInt("ShortcutType"));
            updateIntent.putExtra("ShortcutId", b.getString("ShortcutId"));
        }
        AddLocationLink(updateIntent);
        AddAppLink(updateIntent);

        startActivity(updateIntent);
    }

    private void ShowSetupScreen() {
        Date FinishDate = new Date();
        if (FinishDate.getTime() - StartTime.getTime() < 500 && !(Build.VERSION.SDK_INT < 31)) {
            try {
                Thread.sleep(500 - (FinishDate.getTime() - StartTime.getTime()));
            }catch (Exception ignored) {

            }
        }

        Intent mainIntent = new Intent(this, UpdateAndOnboarding.class);
        AddLocationLink(mainIntent);
        AddAppLink(mainIntent);
        startActivity(mainIntent);
    }

    private void AddLog(String LogText) {
        if (BuildConfig.DEBUG) {
            Log.i("Init", LogText);
        }
    }

}