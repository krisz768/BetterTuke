package hu.krisz768.bettertuke.UserDatabase;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.util.Log;

import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import java.io.File;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import hu.krisz768.bettertuke.HelperProvider;
import hu.krisz768.bettertuke.R;
import hu.krisz768.bettertuke.SplashActivity;

public class UserDatabase {
    private static SQLiteDatabase Sld;
    private final Context Ctx;

    public UserDatabase (Context Ctx) {
        this.Ctx = Ctx;
        String DATABASEFILE = (new File(Ctx.getFilesDir() + "/Database", "user.db")).getAbsolutePath();

        if (Sld == null) {
            UserDatabaseHelper Dbh = new UserDatabaseHelper(Ctx, DATABASEFILE);
            Sld = Dbh.getWritableDatabase();
        }
    }

    public boolean IsFavorite(FavoriteType favoriteType, String Data) {
        try
        {
            Cursor cursor = Sld.rawQuery("SELECT count(Id) FROM Favorites WHERE Type = " + TypeToInt(favoriteType) + " AND Data = \"" + Data + "\";", null);
            int count = 0;
            while(cursor.moveToNext()) {
                count = cursor.getInt(0);
            }
            cursor.close();

            return count>0;

        } catch (Exception e) {
            log(e.toString());
            return false;
        }
    }

    public void DeleteFavorite(FavoriteType favoriteType, String Data) {
        try {
            Sld.execSQL("DELETE FROM Favorites WHERE Data = \"" + Data + "\" AND Type = " + TypeToInt(favoriteType) + ";");
        } catch (Exception e) {
            log(e.toString());
        }
    }

    public void AddFavorite(FavoriteType favoriteType, String Data, String HumanReadable) {
        Intent intent = new Intent(Ctx, SplashActivity.class);
        intent.setAction(Intent.ACTION_MAIN);
        intent.putExtra("ShortcutId", Data);

        if (favoriteType == FavoriteType.Line) {
            intent.putExtra("ShortcutType", 0);

            ShortcutInfoCompat shortcut = new ShortcutInfoCompat.Builder(Ctx, favoriteType + Data)
                    .setShortLabel(HumanReadable)
                    .setLongLabel(Ctx.getString(R.string.BusText, HumanReadable))
                    .setIcon(IconCompat.createWithBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapBus)))
                    .setIntent(intent)
                    .build();

            ShortcutManagerCompat.pushDynamicShortcut(Ctx, shortcut);
        } else if (favoriteType == FavoriteType.Stop) {
            intent.putExtra("ShortcutType", 1);

            ShortcutInfoCompat shortcut = new ShortcutInfoCompat.Builder(Ctx, favoriteType + Data)
                    .setShortLabel(HumanReadable)
                    .setLongLabel(HumanReadable)
                    .setIcon(IconCompat.createWithBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.MapStopSelected)))
                    .setIntent(intent)
                    .build();

            ShortcutManagerCompat.pushDynamicShortcut(Ctx, shortcut);
        }

        try {
            Sld.execSQL("INSERT INTO Favorites (Type, Data) VALUES (" + TypeToInt(favoriteType) + ",\"" + Data + "\");");
        } catch (Exception e) {
            log(e.toString());
        }
    }

    public enum FavoriteType {
        Stop,
        Line,
        // A point of the map, for the route planner (see the FavoritePlace methods)
        Place
    }

    private int TypeToInt(FavoriteType favoriteType) {
        switch (favoriteType) {
            case Line:
                return 0;
            case Stop:
                return 1;
            case Place:
                return 2;
        }
        return -1;
    }

    // ---- Favorite places: points of the map to plan a route to ----
    // Data: "lat,lon|name", the position with 6 decimals identifies the place

    public static final class FavoritePlace implements Serializable {
        public final int Id;
        public final double Latitude;
        public final double Longitude;
        public final String Label;

        FavoritePlace(int Id, double Latitude, double Longitude, String Label) {
            this.Id = Id;
            this.Latitude = Latitude;
            this.Longitude = Longitude;
            this.Label = Label;
        }

        // Opens the route planner to the place (through the splash screen, like a geo: link)
        public Intent RouteIntent(Context Ctx) {
            Intent intent = new Intent(Ctx, SplashActivity.class);
            intent.setAction(Intent.ACTION_VIEW);
            intent.setData(Uri.parse("geo:0,0?q=" + PlaceKey(Latitude, Longitude) + "(" + Uri.encode(Label) + ")"));
            return intent;
        }

        public String ShortcutId() {
            return "Place" + PlaceKey(Latitude, Longitude);
        }
    }

    private static String PlaceKey(double Lat, double Lon) {
        return String.format(Locale.US, "%.6f,%.6f", Lat, Lon);
    }

    public boolean IsFavoritePlace(double Lat, double Lon) {
        try {
            Cursor cursor = Sld.rawQuery("SELECT count(Id) FROM Favorites WHERE Type = " + TypeToInt(FavoriteType.Place) + " AND Data LIKE ?;", new String[]{PlaceKey(Lat, Lon) + "|%"});
            int count = 0;
            if (cursor.moveToNext()) {
                count = cursor.getInt(0);
            }
            cursor.close();
            return count > 0;
        } catch (Exception e) {
            log(e.toString());
            return false;
        }
    }

    public void AddFavoritePlace(double Lat, double Lon, String Label) {
        if (IsFavoritePlace(Lat, Lon)) {
            return;
        }
        FavoritePlace Place = new FavoritePlace(-1, Lat, Lon, Label);
        try {
            Sld.execSQL("INSERT INTO Favorites (Type, Data) VALUES (" + TypeToInt(FavoriteType.Place) + ", ?);", new Object[]{PlaceKey(Lat, Lon) + "|" + Label});
        } catch (Exception e) {
            log(e.toString());
            return;
        }
        // Like the other favorites: a shortcut of the app icon, which can be put on the home screen
        ShortcutInfoCompat shortcut = new ShortcutInfoCompat.Builder(Ctx, Place.ShortcutId())
                .setShortLabel(Label)
                .setLongLabel(Ctx.getString(R.string.PlaceShortcutLongLabel, Label))
                .setIcon(IconCompat.createWithBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.LocationPin)))
                .setIntent(Place.RouteIntent(Ctx))
                .build();
        ShortcutManagerCompat.pushDynamicShortcut(Ctx, shortcut);
    }

    public void DeleteFavoritePlace(double Lat, double Lon) {
        try {
            Sld.execSQL("DELETE FROM Favorites WHERE Type = " + TypeToInt(FavoriteType.Place) + " AND Data LIKE ?;", new Object[]{PlaceKey(Lat, Lon) + "|%"});
            ShortcutManagerCompat.removeDynamicShortcuts(Ctx, Collections.singletonList(new FavoritePlace(-1, Lat, Lon, "").ShortcutId()));
        } catch (Exception e) {
            log(e.toString());
        }
    }

    public List<FavoritePlace> GetFavoritePlaces() {
        List<FavoritePlace> Places = new ArrayList<>();
        for (Favorite F : GetFavorites(FavoriteType.Place)) {
            try {
                String Data = F.getData();
                int Bar = Data.indexOf('|');
                String[] Position = Data.substring(0, Bar).split(",");
                Places.add(new FavoritePlace(F.getId(), Double.parseDouble(Position[0]), Double.parseDouble(Position[1]), Data.substring(Bar + 1)));
            } catch (Exception e) {
                log(e.toString());
            }
        }
        return Places;
    }

    public Favorite[] GetFavorites (FavoriteType favoriteType) {
        try
        {
            Cursor cursor = Sld.rawQuery("SELECT Id, Data FROM Favorites WHERE Type = " + TypeToInt(favoriteType) + " ORDER BY Id ASC;", null);
            List<Favorite> favoritesList = new ArrayList<>();
            while(cursor.moveToNext()) {
                favoritesList.add(new Favorite(cursor.getInt(0), cursor.getString(1)));
            }
            cursor.close();

            Favorite[] favorites = new Favorite[favoritesList.size()];

            favoritesList.toArray(favorites);

            return favorites;

        } catch (Exception e) {
            log(e.toString());
            return new Favorite[0];
        }
    }

    public void SwapId(int First, int Sec) {
        try {
            Sld.execSQL("update Favorites set Id = (case when Id = " + First + " then " + (Sec*-1) + " else " + (First*-1) + " end) where id in (" + First + "," + Sec + ");");
            Sld.execSQL("update Favorites set Id = - Id where Id < 0;");
        } catch (Exception e) {
            log(e.toString());
        }
    }

    public int GetId(String Data, FavoriteType favoriteType) {
        try
        {
            Cursor cursor = Sld.rawQuery("SELECT Id FROM Favorites WHERE Type = " + TypeToInt(favoriteType) + " AND Data = \"" + Data + "\";", null);
            int Id = -1;
            if (cursor.moveToNext()) {
                Id = cursor.getInt(0);
            }
            cursor.close();

            return Id;

        } catch (Exception e) {
            log(e.toString());
            return -1;
        }
    }

    public String GetPreference(String Id) {
        try
        {
            Cursor cursor = Sld.rawQuery("SELECT Value FROM Preferences WHERE Id = '" + Id + "';", null);
            String Data = null;
            while(cursor.moveToNext()) {
                Data = cursor.getString(0);
            }
            cursor.close();

            return Data;

        } catch (Exception e) {
            log(e.toString());
            return null;
        }
    }

    public void SetPreference(String Id, String Value) {
        try
        {
            if (IsPreferenceExist(Id)) {
                Sld.execSQL("update Preferences set Value = \"" + Value + "\" where Id = \"" + Id + "\";");
            } else {
                Sld.execSQL("INSERT INTO Preferences (Id, Value) VALUES (\"" + Id + "\", \"" + Value + "\");");
            }

        } catch (Exception e) {
            log(e.toString());
        }
    }

    private boolean IsPreferenceExist(String Id) {
        try
        {
            Cursor cursor = Sld.rawQuery("SELECT Value FROM Preferences WHERE Id = \"" + Id + "\";", null);
            String Data = null;
            while(cursor.moveToNext()) {
                Data = cursor.getString(0);
            }
            cursor.close();

            return Data!=null;

        } catch (Exception e) {
            log(e.toString());
            return false;
        }
    }

    private void log (String msg) {
        Log.e("UserDatabaseManager", msg);
    }
}
