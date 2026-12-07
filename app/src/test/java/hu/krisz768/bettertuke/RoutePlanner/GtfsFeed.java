package hu.krisz768.bettertuke.RoutePlanner;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

// Reads a GTFS feed (zip or unpacked directory) for the CLI. The app will build its Timetable
// from its SQLite database instead, this only has to understand the Tüke feed.
public class GtfsFeed {
    public static final class StopRow {
        public final String Id, Code, Name, Desc;
        public final double Lat, Lon;

        StopRow(String Id, String Code, String Name, String Desc, double Lat, double Lon) {
            this.Id = Id;
            this.Code = Code;
            this.Name = Name;
            this.Desc = Desc;
            this.Lat = Lat;
            this.Lon = Lon;
        }
    }

    private static final class TripRow {
        String RouteId, ServiceId, Headsign, BlockId;
        final List<int[]> Times = new ArrayList<>();      // {sequence, arrival, departure}
        final List<String> StopIds = new ArrayList<>();
    }

    private static final class CalendarRow {
        boolean[] Days = new boolean[8];                   // 1 = Monday ... 7 = Sunday
        String Start, End;
    }

    public final List<StopRow> Stops = new ArrayList<>();
    public final Map<String, String> RouteShortNames = new HashMap<>();
    private final LinkedHashMap<String, TripRow> Trips = new LinkedHashMap<>();
    private final Map<String, CalendarRow> Calendar = new HashMap<>();
    // date -> service id -> exception type (1 added, 2 removed)
    private final Map<String, Map<String, Integer>> CalendarDates = new HashMap<>();
    public String FeedStart = "", FeedEnd = "", FeedVersion = "";

    private interface RowHandler {
        void Row(Map<String, Integer> Columns, List<String> Fields);
    }

    public static GtfsFeed Load(File Path) throws IOException {
        GtfsFeed Feed = new GtfsFeed();
        if (Path.isDirectory()) {
            for (String Name : new String[]{"stops.txt", "routes.txt", "trips.txt", "stop_times.txt", "calendar.txt", "calendar_dates.txt", "feed_info.txt"}) {
                File F = new File(Path, Name);
                if (F.exists()) {
                    try (InputStream In = new FileInputStream(F)) {
                        Feed.Read(Name, In);
                    }
                }
            }
        } else {
            try (ZipFile Zip = new ZipFile(Path)) {
                // trips before stop_times, so the stop times can be attached
                for (String Name : new String[]{"stops.txt", "routes.txt", "trips.txt", "stop_times.txt", "calendar.txt", "calendar_dates.txt", "feed_info.txt"}) {
                    ZipEntry Entry = Zip.getEntry(Name);
                    if (Entry != null) {
                        try (InputStream In = Zip.getInputStream(Entry)) {
                            Feed.Read(Name, In);
                        }
                    }
                }
            }
        }
        for (TripRow T : Feed.Trips.values()) {
            // stop_times.txt is ordered, but don't rely on it
            List<Integer> Order = new ArrayList<>();
            for (int i = 0; i < T.Times.size(); i++) {
                Order.add(i);
            }
            Order.sort((a, b) -> Integer.compare(T.Times.get(a)[0], T.Times.get(b)[0]));
            List<int[]> Times = new ArrayList<>();
            List<String> Ids = new ArrayList<>();
            for (int i : Order) {
                Times.add(T.Times.get(i));
                Ids.add(T.StopIds.get(i));
            }
            T.Times.clear();
            T.Times.addAll(Times);
            T.StopIds.clear();
            T.StopIds.addAll(Ids);
        }
        return Feed;
    }

    private void Read(String Name, InputStream In) throws IOException {
        switch (Name) {
            case "stops.txt":
                Parse(In, (C, F) -> Stops.add(new StopRow(Get(C, F, "stop_id"), Get(C, F, "stop_code"), Get(C, F, "stop_name"), Get(C, F, "stop_desc"), Double.parseDouble(Get(C, F, "stop_lat")), Double.parseDouble(Get(C, F, "stop_lon")))));
                break;
            case "routes.txt":
                Parse(In, (C, F) -> RouteShortNames.put(Get(C, F, "route_id"), Get(C, F, "route_short_name")));
                break;
            case "trips.txt":
                Parse(In, (C, F) -> {
                    TripRow T = new TripRow();
                    T.RouteId = Get(C, F, "route_id");
                    T.ServiceId = Get(C, F, "service_id");
                    T.Headsign = Get(C, F, "trip_headsign");
                    T.BlockId = Get(C, F, "block_id");
                    Trips.put(Get(C, F, "trip_id"), T);
                });
                break;
            case "stop_times.txt":
                Parse(In, (C, F) -> {
                    TripRow T = Trips.get(Get(C, F, "trip_id"));
                    if (T == null) {
                        return;
                    }
                    int Arr = ParseTime(Get(C, F, "arrival_time"));
                    int Dep = ParseTime(Get(C, F, "departure_time"));
                    if (Arr < 0) {
                        Arr = Dep;
                    }
                    if (Dep < 0) {
                        Dep = Arr;
                    }
                    if (Arr < 0) {
                        return;
                    }
                    T.Times.add(new int[]{Integer.parseInt(Get(C, F, "stop_sequence")), Arr, Dep});
                    T.StopIds.add(Get(C, F, "stop_id"));
                });
                break;
            case "calendar.txt":
                Parse(In, (C, F) -> {
                    CalendarRow R = new CalendarRow();
                    String[] Days = {"monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"};
                    for (int i = 0; i < 7; i++) {
                        R.Days[i + 1] = "1".equals(Get(C, F, Days[i]));
                    }
                    R.Start = Get(C, F, "start_date");
                    R.End = Get(C, F, "end_date");
                    Calendar.put(Get(C, F, "service_id"), R);
                });
                break;
            case "calendar_dates.txt":
                Parse(In, (C, F) -> {
                    Map<String, Integer> Day = CalendarDates.get(Get(C, F, "date"));
                    if (Day == null) {
                        Day = new HashMap<>();
                        CalendarDates.put(Get(C, F, "date"), Day);
                    }
                    Day.put(Get(C, F, "service_id"), Integer.parseInt(Get(C, F, "exception_type")));
                });
                break;
            case "feed_info.txt":
                Parse(In, (C, F) -> {
                    FeedStart = Get(C, F, "feed_start_date");
                    FeedEnd = Get(C, F, "feed_end_date");
                    FeedVersion = Get(C, F, "feed_version");
                });
                break;
            default:
                break;
        }
    }

    private static String Get(Map<String, Integer> Columns, List<String> Fields, String Name) {
        Integer Index = Columns.get(Name);
        if (Index == null || Index >= Fields.size()) {
            return "";
        }
        // The Tüke feed has trailing spaces in some ids (e.g. "536__ " in calendar.txt)
        return Fields.get(Index).trim();
    }

    private static void Parse(InputStream In, RowHandler Handler) throws IOException {
        BufferedReader Reader = new BufferedReader(new InputStreamReader(In, StandardCharsets.UTF_8));
        String Header = Reader.readLine();
        if (Header == null) {
            return;
        }
        if (Header.startsWith("﻿")) {
            Header = Header.substring(1);
        }
        Map<String, Integer> Columns = new HashMap<>();
        List<String> Names = Split(Header);
        for (int i = 0; i < Names.size(); i++) {
            Columns.put(Names.get(i).trim(), i);
        }
        String Line;
        while ((Line = Reader.readLine()) != null) {
            if (Line.trim().isEmpty()) {
                continue;
            }
            Handler.Row(Columns, Split(Line));
        }
    }

    private static List<String> Split(String Line) {
        List<String> Fields = new ArrayList<>();
        StringBuilder Sb = new StringBuilder();
        boolean Quoted = false;
        for (int i = 0; i < Line.length(); i++) {
            char Ch = Line.charAt(i);
            if (Quoted) {
                if (Ch == '"') {
                    if (i + 1 < Line.length() && Line.charAt(i + 1) == '"') {
                        Sb.append('"');
                        i++;
                    } else {
                        Quoted = false;
                    }
                } else {
                    Sb.append(Ch);
                }
            } else if (Ch == '"') {
                Quoted = true;
            } else if (Ch == ',') {
                Fields.add(Sb.toString());
                Sb.setLength(0);
            } else if (Ch != '\r') {
                Sb.append(Ch);
            }
        }
        Fields.add(Sb.toString());
        return Fields;
    }

    // "25:10:00" -> seconds, -1 if empty
    static int ParseTime(String Time) {
        if (Time.isEmpty()) {
            return -1;
        }
        String[] Parts = Time.split(":");
        return Integer.parseInt(Parts[0].trim()) * 3600 + Integer.parseInt(Parts[1]) * 60 + (Parts.length > 2 ? Integer.parseInt(Parts[2]) : 0);
    }

    public Set<String> ActiveServices(String Date) {
        Set<String> Active = new HashSet<>();
        int Day = ServiceDate.DayOfWeek(Date);
        for (Map.Entry<String, CalendarRow> E : Calendar.entrySet()) {
            CalendarRow R = E.getValue();
            if (R.Days[Day] && R.Start.compareTo(Date) <= 0 && R.End.compareTo(Date) >= 0) {
                Active.add(E.getKey());
            }
        }
        Map<String, Integer> Exceptions = CalendarDates.get(Date);
        if (Exceptions != null) {
            for (Map.Entry<String, Integer> E : Exceptions.entrySet()) {
                if (E.getValue() == 1) {
                    Active.add(E.getKey());
                } else if (E.getValue() == 2) {
                    Active.remove(E.getKey());
                }
            }
        }
        return Active;
    }

    // Trips of BaseDate and of the days before (only those running past midnight) and after
    public Timetable Build(String BaseDate, PlannerSettings Settings) {
        return Builder(BaseDate).Build(Settings);
    }

    /**
     * Continuations of this feed (the other, biokom one: it has block_id) added to the builder of
     * the Tüke feed, matched by line, first stop ("SP" + id) and departure, like the app does.
     * @return the number of continuations added
     */
    public int AddContinuationsTo(TimetableBuilder Builder) {
        int Added = 0;
        for (int Offset = -1; Offset <= 1; Offset++) {
            String Date = ServiceDate.AddDays(Builder.GetBaseDate(), Offset);
            Set<String> Active = ActiveServices(Date);
            Map<String, List<TripRow>> Blocks = new HashMap<>();
            for (TripRow T : Trips.values()) {
                if (T.BlockId != null && !T.BlockId.isEmpty() && Active.contains(T.ServiceId) && !T.Times.isEmpty()) {
                    Blocks.computeIfAbsent(T.ServiceId + "|" + T.BlockId, k -> new ArrayList<>()).add(T);
                }
            }
            for (List<TripRow> Block : Blocks.values()) {
                Block.sort((a, b) -> Integer.compare(a.Times.get(0)[2], b.Times.get(0)[2]));
                for (int i = 0; i + 1 < Block.size(); i++) {
                    TripRow A = Block.get(i);
                    TripRow B = Block.get(i + 1);
                    if (Builder.AddContinuation(Date, Line(A), "SP" + A.StopIds.get(0), A.Times.get(0)[2], Line(B), "SP" + B.StopIds.get(0), B.Times.get(0)[2])) {
                        Added++;
                    }
                }
            }
        }
        return Added;
    }

    private String Line(TripRow T) {
        return RouteShortNames.containsKey(T.RouteId) ? RouteShortNames.get(T.RouteId) : T.RouteId;
    }

    // The builder with the stops and the trips of the days around BaseDate
    public TimetableBuilder Builder(String BaseDate) {
        TimetableBuilder Builder = new TimetableBuilder(BaseDate);
        for (StopRow S : Stops) {
            Builder.AddStop(S.Id, S.Code, S.Name, S.Desc, S.Lat, S.Lon);
        }
        for (int Offset = -1; Offset <= 1; Offset++) {
            String Date = ServiceDate.AddDays(BaseDate, Offset);
            Set<String> Active = ActiveServices(Date);
            for (Map.Entry<String, TripRow> E : Trips.entrySet()) {
                TripRow T = E.getValue();
                if (!Active.contains(T.ServiceId) || T.Times.size() < 2) {
                    continue;
                }
                int Count = T.Times.size();
                if (Offset == -1 && T.Times.get(Count - 1)[1] < 86400) {
                    continue;
                }
                String[] StopIds = T.StopIds.toArray(new String[0]);
                int[] Arr = new int[Count];
                int[] Dep = new int[Count];
                int[] Seq = new int[Count];
                for (int i = 0; i < Count; i++) {
                    Seq[i] = T.Times.get(i)[0];
                    Arr[i] = T.Times.get(i)[1];
                    Dep[i] = T.Times.get(i)[2];
                }
                String Line = RouteShortNames.containsKey(T.RouteId) ? RouteShortNames.get(T.RouteId) : T.RouteId;
                // The headsign starts with the line number ("21 Baromfifeldolgozó"), like the app strips it
                String Headsign = T.Headsign.startsWith(Line + " ") ? T.Headsign.substring(Line.length() + 1) : T.Headsign;
                Builder.AddTrip(E.getKey(), T.RouteId, Line, Headsign, Date, StopIds, Arr, Dep, Seq);
            }
        }
        return Builder;
    }

    public int TripCount() {
        return Trips.size();
    }
}
