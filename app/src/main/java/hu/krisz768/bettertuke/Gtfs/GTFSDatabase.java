package hu.krisz768.bettertuke.Gtfs;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import android.util.Log;

import androidx.annotation.Nullable;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import hu.krisz768.bettertuke.Database.BusStops;
import hu.krisz768.bettertuke.Database.LineInfoRoute;
import hu.krisz768.bettertuke.NewGTFS.NewGTFSDatabase;
import hu.krisz768.bettertuke.RoutePlanner.ServiceDate;

public class GTFSDatabase {
    private static SQLiteDatabase Sld;
    private final Context ctx;

    public String GetStopName (String StopId) {
        try
        {
            String EditedStopId = StopId.substring(2);
            Cursor cursor = Sld.rawQuery("SELECT stop_desc FROM stops f WHERE stop_id = " + EditedStopId +";", null);
            String Name = null;
            while(cursor.moveToNext()) {
                Name = cursor.getString(0);
            }
            cursor.close();

            if (Name == null) {
                NewGTFSDatabase Ngd = new NewGTFSDatabase(ctx);
                Name = Ngd.GetDirectionName(StopId);
            }
            return Name;
        } catch (Exception e) {
            log(e.toString());
            return "Err";
        }
    }

    public String ConvertTripId (String StartingStopId, String DepartureTime, String Date, String TripName) {
        try
        {
            StartingStopId = StartingStopId.substring(2);
            Cursor cursor = Sld.rawQuery("SELECT st.trip_id FROM stop_times as st INNER JOIN trips as t ON st.trip_id = t.trip_id INNER JOIN calendar_dates as cd ON t.service_id = cd.service_id INNER JOIN routes as r ON t.route_id = r.route_id WHERE r.route_short_name = '" + TripName + "' AND st.stop_sequence = 0 AND st.stop_id = " + StartingStopId + " AND st.departure_time = '" + DepartureTime + "' AND cd.date = '" + Date + "' AND cd.exception_type = 1;", null);
            String TripId = null;
            while(cursor.moveToNext()) {
                TripId = cursor.getString(0);
            }
            cursor.close();
            return TripId;
        } catch (Exception e) {
            log(e.toString());
            return null;
        }
    }

    public LineInfoRoute[] GetGTFSGPSRoute(String Id){
        try
        {
            Cursor cursor = Sld.rawQuery("SELECT s.shape_pt_lat, s.shape_pt_lon, s.shape_id, s.shape_pt_sequence FROM shapes as s INNER JOIN trips as t on t.shape_id = s.shape_id WHERE t.trip_id = '" + Id + "' ORDER BY s.shape_pt_sequence DESC;", null);
            List<LineInfoRoute> lineInfoRoutes = new ArrayList<>();
            while(cursor.moveToNext()) {
                lineInfoRoutes.add(new LineInfoRoute(cursor.getInt(2), Float.parseFloat(cursor.getString(1)), Float.parseFloat(cursor.getString(0))));
            }
            cursor.close();

            LineInfoRoute[] ret  = new LineInfoRoute[lineInfoRoutes.size()];
            lineInfoRoutes.toArray(ret);
            return ret;
        } catch (Exception e) {
            log(e.toString());
            return null;
        }
    }

    public String GetContinueTrip(String TripId, String CurrenStartTime){
        try
        {
            Cursor cursor = Sld.rawQuery("SELECT block_id FROM trips WHERE trip_id = '" + TripId + "';", null);
            String CTripId = null;

            String BlockId = null;
            while(cursor.moveToNext()) {
                BlockId = cursor.getString(0);
            }
            cursor.close();

            if (BlockId != null && !BlockId.isEmpty()) {
                cursor = Sld.rawQuery("SELECT t.trip_id from trips as t INNER JOIN stop_times as st ON st.trip_id = t.trip_id WHERE t.block_id = " + BlockId + " AND st.arrival_time > '" + CurrenStartTime + "' AND st.stop_sequence = 0 ORDER BY st.arrival_time LIMIT 1;", null);
                while(cursor.moveToNext()) {
                    CTripId = cursor.getString(0);
                }
                cursor.close();
            }

            return CTripId;
        } catch (Exception e) {
            log(e.toString());
            return null;
        }
    }

    // ---- Journey planner ----
    // This feed has what the Tüke feed lacks: which runs one bus makes one after the other
    // (block_id), and route drawings for the runs whose Tüke shape doesn't fit (see
    // RoutePlannerFragment.PlannerData). Its stop ids are the Tüke ones without the "SP".

    // Service ids running on Date (yyyyMMdd): the calendar rules and the calendar_dates exceptions
    private Set<String> GetActiveServices(String Date) {
        Set<String> Active = new HashSet<>();
        String[] Days = {"monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"};
        String Day = Days[ServiceDate.DayOfWeek(Date) - 1];

        Cursor cursor = Sld.rawQuery("SELECT service_id FROM calendar WHERE " + Day + " = 1 AND start_date <= ? AND end_date >= ?;", new String[]{Date, Date});
        while (cursor.moveToNext()) {
            Active.add(cursor.getString(0).trim());
        }
        cursor.close();

        cursor = Sld.rawQuery("SELECT service_id, exception_type FROM calendar_dates WHERE date = ?;", new String[]{Date});
        while (cursor.moveToNext()) {
            if (cursor.getInt(1) == 1) {
                Active.add(cursor.getString(0).trim());
            } else if (cursor.getInt(1) == 2) {
                Active.remove(cursor.getString(0).trim());
            }
        }
        cursor.close();
        return Active;
    }

    /**
     * Runs one bus makes one after the other on Date (yyyyMMdd), the passengers can stay on. Every
     * pair as {line, first stop id ("SP..."), first departure ("HH:MM:SS")} of the first run, then
     * the same of the second one.
     */
    public List<String[]> GetContinuations(String Date) {
        List<String[]> Ret = new ArrayList<>();
        try {
            Set<String> Active = GetActiveServices(Date);
            Cursor cursor = Sld.rawQuery("SELECT t.service_id, t.block_id, r.route_short_name, st.stop_id, st.departure_time FROM trips AS t INNER JOIN routes AS r ON r.route_id = t.route_id INNER JOIN stop_times AS st ON st.trip_id = t.trip_id WHERE st.stop_sequence = 0 AND t.block_id IS NOT NULL AND t.block_id <> '' ORDER BY t.service_id, t.block_id, st.departure_time;", null);
            String PreviousBlock = null;
            String[] Previous = null;
            while (cursor.moveToNext()) {
                String Service = cursor.getString(0) == null ? "" : cursor.getString(0).trim();
                if (!Active.contains(Service)) {
                    PreviousBlock = null;
                    continue;
                }
                String Block = Service + "|" + cursor.getString(1).trim();
                String[] Run = {cursor.getString(2), "SP" + cursor.getString(3), cursor.getString(4)};
                if (Block.equals(PreviousBlock)) {
                    Ret.add(new String[]{Previous[0], Previous[1], Previous[2], Run[0], Run[1], Run[2]});
                }
                PreviousBlock = Block;
                Previous = Run;
            }
            cursor.close();
        } catch (Exception e) {
            log(e.toString());
        }
        return Ret;
    }

    /**
     * Shape of the run of a line starting at a stop at a time, {lat, lon} in order; empty when
     * this feed has no such run. Without a run starting at that very time the one with the same
     * stops is used, see FindTripWithSameStops.
     * @param StopIds   Tüke stop ids ("SP...") of the run in order
     * @param Departure "HH:MM:SS" of the run's service day
     */
    public List<double[]> GetShapeByStart(String Line, List<String> StopIds, String Departure) {
        List<double[]> Points = new ArrayList<>();
        if (StopIds.isEmpty()) {
            return Points;
        }
        try {
            String Id = WithoutPrefix(StopIds.get(0));
            Cursor cursor = Sld.rawQuery("SELECT t.trip_id FROM trips AS t INNER JOIN routes AS r ON r.route_id = t.route_id INNER JOIN stop_times AS st ON st.trip_id = t.trip_id WHERE st.stop_sequence = 0 AND st.stop_id = ? AND st.departure_time = ? AND r.route_short_name = ? LIMIT 1;", new String[]{Id, Departure, Line});
            String TripId = null;
            if (cursor.moveToNext()) {
                TripId = cursor.getString(0);
            }
            cursor.close();
            if (TripId == null) {
                TripId = FindTripWithSameStops(Line, StopIds, Departure);
            }
            if (TripId == null) {
                return Points;
            }
            cursor = Sld.rawQuery("SELECT s.shape_pt_lat, s.shape_pt_lon FROM shapes AS s INNER JOIN trips AS t ON t.shape_id = s.shape_id WHERE t.trip_id = ? ORDER BY s.shape_pt_sequence;", new String[]{TripId});
            while (cursor.moveToNext()) {
                Points.add(new double[]{cursor.getDouble(0), cursor.getDouble(1)});
            }
            cursor.close();
        } catch (Exception e) {
            log(e.toString());
        }
        return Points;
    }

    /**
     * The run of the line with the same stops in the same order as a Tüke run, the one departing
     * the closest to Departure (on any day): its drawing fits the Tüke run. For the runs whose
     * time differs a little between the two feeds, e.g. the Sunday 7Y from Malomvölgyi út at 19:22
     * is 19:20 in this one (and the Tüke feed of 2026-11-14 has no drawing for it either).
     * null when there is no such run.
     * @param StopIds   Tüke stop ids ("SP...") of the run in order
     * @param Departure "HH:MM:SS"
     */
    @Nullable
    public String FindTripWithSameStops(String Line, List<String> StopIds, String Departure) {
        if (StopIds.isEmpty()) {
            return null;
        }
        try {
            List<String> Wanted = new ArrayList<>();
            for (String StopId : StopIds) {
                Wanted.add(WithoutPrefix(StopId));
            }
            int WantedTime = Seconds(Departure);

            // The stops of every run of the line from the same first stop, in order
            Cursor cursor = Sld.rawQuery("SELECT st.trip_id, st.stop_id, st.departure_time FROM stop_times AS st WHERE st.trip_id IN (SELECT t.trip_id FROM trips AS t INNER JOIN routes AS r ON r.route_id = t.route_id INNER JOIN stop_times AS f ON f.trip_id = t.trip_id WHERE f.stop_sequence = 0 AND f.stop_id = ? AND r.route_short_name = ?) ORDER BY st.trip_id, st.stop_sequence;", new String[]{Wanted.get(0), Line});
            String Best = null;
            int BestDifference = Integer.MAX_VALUE;
            String CurrentTrip = null;
            int CurrentDeparture = 0;
            List<String> CurrentStops = new ArrayList<>();
            while (true) {
                boolean HasRow = cursor.moveToNext();
                String TripId = HasRow ? cursor.getString(0) : null;
                if (CurrentTrip != null && !CurrentTrip.equals(TripId)) {
                    int Difference = Math.abs(CurrentDeparture - WantedTime);
                    if (Difference < BestDifference && CurrentStops.equals(Wanted)) {
                        Best = CurrentTrip;
                        BestDifference = Difference;
                    }
                }
                if (!HasRow) {
                    break;
                }
                if (!TripId.equals(CurrentTrip)) {
                    CurrentTrip = TripId;
                    CurrentStops.clear();
                    // The first row of a run is its first stop (ordered by stop_sequence)
                    CurrentDeparture = Seconds(cursor.getString(2));
                }
                CurrentStops.add(WithoutPrefix(cursor.getString(1)));
            }
            cursor.close();
            return Best;
        } catch (Exception e) {
            log(e.toString());
            return null;
        }
    }

    // "SP2402" (Tüke) / "2402" (this feed) -> "2402"
    private static String WithoutPrefix(String StopId) {
        String Id = StopId.trim();
        if (Id.startsWith("SP")) {
            Id = Id.substring(2);
        }
        try {
            return Long.toString(Long.parseLong(Id));
        } catch (NumberFormatException e) {
            return Id;
        }
    }

    // "19:22:00" -> seconds
    private static int Seconds(String Time) {
        String[] Parts = Time.trim().split(":");
        return Integer.parseInt(Parts[0]) * 3600 + Integer.parseInt(Parts[1]) * 60 + (Parts.length > 2 ? Integer.parseInt(Parts[2]) : 0);
    }

    public GTFSBusLineData GetLineData (String TripId) {
        try
        {
            Cursor cursor = Sld.rawQuery("SELECT r.route_short_name, st.departure_time, st.stop_id FROM stop_times as st INNER JOIN trips as t ON st.trip_id = t.trip_id INNER JOIN routes as r ON t.route_id = r.route_id WHERE st.stop_sequence = 0 AND st.trip_id = '" + TripId + "';", null);
            GTFSBusLineData busLineData = null;
            while(cursor.moveToNext()) {
                busLineData = new GTFSBusLineData(cursor.getString(0), cursor.getString(1),cursor.getString(2));
            }
            cursor.close();
            return busLineData;
        } catch (Exception e) {
            log(e.toString());
            return null;
        }
    }

    // Indexes for the columns the queries filter / join on, see NewGTFSDatabase.CreateIndexes
    public void CreateIndexes() {
        try {
            Sld.execSQL("CREATE INDEX IF NOT EXISTS idx_stop_times_trip ON stop_times (trip_id, stop_sequence);");
            Sld.execSQL("CREATE INDEX IF NOT EXISTS idx_stop_times_stop ON stop_times (stop_id);");
            Sld.execSQL("CREATE INDEX IF NOT EXISTS idx_trips_block ON trips (block_id);");
            Sld.execSQL("CREATE INDEX IF NOT EXISTS idx_calendar_dates_service ON calendar_dates (service_id);");
            Sld.execSQL("CREATE INDEX IF NOT EXISTS idx_shapes_shape ON shapes (shape_id);");
        } catch (Exception e) {
            log(e.toString());
        }
    }

    // Coordinates of all stops by stop id, in one query (instead of one query per stop)
    public HashMap<Long, float[]> GetAllStopCoords() {
        HashMap<Long, float[]> coords = new HashMap<>();
        try {
            Cursor cursor = Sld.rawQuery("SELECT stop_id, stop_lat, stop_lon FROM stops;", null);
            while (cursor.moveToNext()) {
                float latitude = cursor.getFloat(1);
                float longitude = cursor.getFloat(2);
                if (latitude != 0 && longitude != 0) {
                    coords.put(cursor.getLong(0), new float[]{latitude, longitude});
                }
            }
            cursor.close();
        } catch (Exception e) {
            log(e.toString());
        }
        return coords;
    }

    public void UpdateStopCoords (BusStops BusStop) {
        try
        {
            String StopId = BusStop.getId().substring(2);
            Cursor cursor = Sld.rawQuery("SELECT stop_lat, stop_lon FROM stops WHERE stop_id = \"" + StopId + "\";", null);
            Float GpsLatitude = null;
            Float GpsLongitude = null;

            while(cursor.moveToNext()) {
                //busLineData = new GTFSBusLineData(cursor.getString(0), cursor.getString(1),cursor.getString(2));
                GpsLatitude = cursor.getFloat(0);
                GpsLongitude = cursor.getFloat(1);
            }

            if (GpsLatitude != null && GpsLatitude != 0 && GpsLongitude != 0) {
                BusStop.SetCoords(GpsLongitude, GpsLatitude);
            }

            cursor.close();
        } catch (Exception e) {
            log(e.toString());
        }
    }

    public static void DeleteDatabase(Context Ctx) {
        File Database = new File(Ctx.getFilesDir() + "/Database", "GTFS.db");
        try {
            // Close the shared connection, otherwise it would keep using the deleted file, and
            // delete the journal / write-ahead log files with the database
            synchronized (GTFSDatabase.class) {
                if (Sld != null) {
                    Sld.close();
                    Sld = null;
                }
            }
            SQLiteDatabase.deleteDatabase(Database);
        } catch (Exception e) {
            Log.e("DatabaseManager", e.toString());
        }
    }

    public GTFSDatabase (Context Ctx) {
        String DATABASEFILE = (new File(Ctx.getFilesDir() + "/Database", "GTFS.db")).getAbsolutePath();

        synchronized (GTFSDatabase.class) {
            if (Sld == null || !Sld.isOpen()) {
                GTFSDatabaseHelper Dbh = new GTFSDatabaseHelper(Ctx, DATABASEFILE);
                Sld = Dbh.getWritableDatabase();
            }
        }

        this.ctx = Ctx;
    }

    public void InsertRoutes(String fileContent) {
        String[] Lines = fileContent.split("\n");
        Sld.beginTransaction();
        SQLiteStatement stmt = Sld.compileStatement("INSERT INTO routes (route_id, route_short_name, route_long_name, route_type, route_color, route_text_color) VALUES (?, ?, ?, ?, ?, ?);");
       for (int i = 1; i< Lines.length; i++) {
           String[] Data= Lines[i].split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1);

           try {
               stmt.bindLong(1, Long.parseLong(Data[0]));
               stmt.bindString(2, Data[2]);
               stmt.bindString(3, Data[3].replaceAll("\"", ""));
               stmt.bindString(4, Data[4]);
               stmt.bindString(5, Data[5]);
               stmt.bindString(6, Data[6]);

               stmt.executeInsert();
               stmt.clearBindings();
           } catch (Exception e) {
               log(e.toString());
           }
       }
        Sld.setTransactionSuccessful();
        Sld.endTransaction();
    }

    public void InsertCalendar(String fileContent) {
        String[] Lines = fileContent.split("\n");
        SQLiteStatement stmt = Sld.compileStatement("INSERT INTO calendar (service_id, monday, tuesday, wednesday, thursday, friday, saturday, sunday, start_date, end_date) VALUES (?,?,?,?,?,?,?,?,?,?)");
        Sld.beginTransaction();
        for (int i = 1; i< Lines.length; i++) {
            String[] Data= Lines[i].split(",(?=(?:[^']*'[^']*')*[^']*$)", -1);

            try {
                stmt.bindString(1, Data[0]);
                stmt.bindLong(2, Long.parseLong(Data[1]));
                stmt.bindLong(3, Long.parseLong(Data[2]));
                stmt.bindLong(4, Long.parseLong(Data[3]));
                stmt.bindLong(5, Long.parseLong(Data[4]));
                stmt.bindLong(6, Long.parseLong(Data[5]));
                stmt.bindLong(7, Long.parseLong(Data[6]));
                stmt.bindLong(8, Long.parseLong(Data[7]));
                stmt.bindLong(9, Long.parseLong(Data[8]));
                stmt.bindLong(10, Long.parseLong(Data[9]));

                stmt.executeInsert();
                stmt.clearBindings();
            } catch (Exception e) {
                log(e.toString());
            }
        }
        Sld.setTransactionSuccessful();
        Sld.endTransaction();
    }

    public void InsertCalendarDates(String fileContent) {
        String[] Lines = fileContent.split("\n");
        Sld.beginTransaction();
        SQLiteStatement stmt = Sld.compileStatement("INSERT INTO calendar_dates (service_id, date, exception_type) VALUES (?,?,?)");
        for (int i = 1; i< Lines.length; i++) {
            String[] Data= Lines[i].split(",(?=(?:[^']*'[^']*')*[^']*$)", -1);

            try {
                stmt.bindString(1, Data[0]);
                stmt.bindLong(2, Long.parseLong(Data[1]));
                stmt.bindLong(3, Long.parseLong(Data[2]));

                stmt.executeInsert();
                stmt.clearBindings();
            } catch (Exception e) {
                log(e.toString());
            }
        }
        Sld.setTransactionSuccessful();
        Sld.endTransaction();
    }

    public void InsertShapes(String fileContent) {
        String[] Lines = fileContent.split("\n");
        Sld.beginTransaction();
        SQLiteStatement stmt = Sld.compileStatement("INSERT INTO shapes (shape_id, shape_pt_lat, shape_pt_lon, shape_pt_sequence, shape_dist_traveled) VALUES (?,?,?,?,?)");
        for (int i = 1; i< Lines.length; i++) {
            String[] Data= Lines[i].split(",(?=(?:[^']*'[^']*')*[^']*$)", -1);

            try {
                stmt.bindLong(1, Long.parseLong(Data[0]));
                stmt.bindString(2, Data[1]);
                stmt.bindString(3, Data[2]);
                stmt.bindString(4, Data[3]);
                stmt.bindString(5, Data[4]);
                stmt.executeInsert();
                stmt.clearBindings();
            } catch (Exception e) {
                log(e.toString());
            }
        }

        Sld.setTransactionSuccessful();
        Sld.endTransaction();
    }

    public void InsertStopTimes(String fileContent) {
        String[] Lines = fileContent.split("\n");
        Sld.beginTransaction();
        SQLiteStatement stmt = Sld.compileStatement("INSERT INTO stop_times (trip_id, arrival_time, departure_time, stop_id, stop_sequence, stop_headsign, pickup_type, drop_off_type) VALUES (?,?,?,?,?,?,?,?)");
        for (int i = 1; i< Lines.length; i++) {
            String[] Data= Lines[i].split(",(?=(?:[^']*'[^']*')*[^']*$)", -1);

            try {
                stmt.bindString(1, Data[0]);
                stmt.bindString(2, Data[1]);
                stmt.bindString(3, Data[2]);
                stmt.bindLong(4, Long.parseLong(Data[3]));
                stmt.bindLong(5, Long.parseLong(Data[4]));
                stmt.bindString(6, "");
                stmt.bindString(7, Data[6]);
                stmt.bindString(8, Data[7]);

                stmt.executeInsert();
                stmt.clearBindings();
            } catch (Exception e) {
                log(e.toString());
            }
        }
        Sld.setTransactionSuccessful();
        Sld.endTransaction();
    }

    public void InsertStops(String fileContent) {
        String[] Lines = fileContent.split("\n");
        Sld.beginTransaction();
        SQLiteStatement stmt = Sld.compileStatement("INSERT INTO stops (stop_id, stop_name, stop_desc, stop_lat, stop_lon, location_type, parent_station) VALUES (?,?,?,?,?,?,?)");
        for (int i = 1; i< Lines.length; i++) {
            String[] Data= Lines[i].split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1);

            try {
                stmt.bindLong(1, Long.parseLong(Data[0]));
                stmt.bindString(2, Data[1].replaceAll("\"", ""));
                stmt.bindString(3, Data[2].replaceAll("\"", ""));
                stmt.bindString(4, Data[3]);
                stmt.bindString(5, Data[4]);
                stmt.bindString(6, Data[5]);
                stmt.bindString(7, Data[6]);

                stmt.executeInsert();
                stmt.clearBindings();
            } catch (Exception e) {
                log(e.toString());
            }
        }
        Sld.setTransactionSuccessful();
        Sld.endTransaction();
    }

    public void InsertTransfers(String fileContent) {
        String[] Lines = fileContent.split("\n");
        Sld.beginTransaction();
        SQLiteStatement stmt = Sld.compileStatement("INSERT INTO transfers (from_stop_id, to_stop_id, from_route_id, to_route_id, transfer_type) VALUES (?,?,?,?,?)");
        for (int i = 1; i< Lines.length; i++) {
            String[] Data= Lines[i].split(",(?=(?:[^']*'[^']*')*[^']*$)", -1);

            try {
                stmt.bindLong(1, Long.parseLong(Data[0]));
                stmt.bindLong(2, Long.parseLong(Data[1]));
                stmt.bindString(3, Data[2]);
                stmt.bindString(4, Data[3]);
                stmt.bindLong(5, Long.parseLong(Data[4]));

                stmt.executeInsert();
                stmt.clearBindings();
            } catch (Exception e) {
                log(e.toString());
            }
        }
        Sld.setTransactionSuccessful();
        Sld.endTransaction();
    }

    public void InsertTrips(String fileContent) {
        String[] Lines = fileContent.split("\n");
        Sld.beginTransaction();
        SQLiteStatement stmt = Sld.compileStatement("INSERT INTO trips (route_id, service_id, trip_id, shape_id, block_id, trip_headsign, bikes_allowed) VALUES (?,?,?,?,?,?,?)");
        for (int i = 1; i< Lines.length; i++) {
            String[] Data= Lines[i].split(",(?=(?:[^']*'[^']*')*[^']*$)", -1);

            try {
                stmt.bindLong(1, Long.parseLong(Data[0]));
                stmt.bindString(2, Data[1]);
                stmt.bindString(3, Data[2]);
                stmt.bindString(4, Data[3]);
                stmt.bindString(5, Data[4]);
                stmt.bindString(6, Data[5].replaceAll("'", ""));
                stmt.bindString(7, Data[6]);

                stmt.executeInsert();
                stmt.clearBindings();
            } catch (Exception e) {
                log(e.toString());
            }
        }
        Sld.setTransactionSuccessful();
        Sld.endTransaction();
    }

    private void log (String msg) {
        Log.e("GTFSDatabase", msg);
    }
}
