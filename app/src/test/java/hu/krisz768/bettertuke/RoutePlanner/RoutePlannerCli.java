package hu.krisz768.bettertuke.RoutePlanner;

import com.google.transit.realtime.GtfsRealtime;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

// Command line front end of the planner, to try it on the real Tüke network without the app.
// Run it with scripts/route-planner.sh (see Usage()).
public class RoutePlannerCli {
    private static final String GTFS_URL = "http://menobusz.tukebusz.hu:30080/mobilapp/GTFS/TUKE_GTFS.zip";
    private static final String POSITIONS_URL = "http://menobusz.tukebusz.hu:30080/mobilapp/GTFS/RTx_positions.x";
    private static final String UPDATES_URL = "http://menobusz.tukebusz.hu:30080/mobilapp/GTFS/RTx_updates.x";
    private static final ZoneId ZONE = ZoneId.of("Europe/Budapest");

    private final PrintStream Out;
    private final PlannerSettings Settings = new PlannerSettings();
    private final List<String> Positional = new ArrayList<>();
    private String DateArg;
    private String TimeArg;
    private boolean Live = true;
    private boolean ArriveBy;
    private String GtfsArg;
    // The other (biokom) feed, for the continuations (block_id)
    private String OldGtfsArg;
    private boolean Refresh;
    private String RtDir;
    private String SaveRt;

    private GtfsFeed Feed;
    private Timetable Tt;
    private RealtimeData Rt;
    // Seconds from the timetable's base midnight
    private int Now;
    private int QueryTime;

    private static final class UsageException extends Exception {
        private static final long serialVersionUID = 1L;

        UsageException(String Message) {
            super(Message);
        }
    }

    public RoutePlannerCli(PrintStream Out) {
        this.Out = Out;
    }

    public static void main(String[] Args) {
        PrintStream Out = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8);
        RoutePlannerCli Cli = new RoutePlannerCli(Out);
        int Code;
        try {
            Code = Cli.Run(Args);
        } catch (UsageException e) {
            Out.println("Hiba: " + e.getMessage());
            Out.println("Súgó: route-planner.sh help");
            Code = 2;
        } catch (Exception e) {
            Out.println("Hiba: " + e);
            e.printStackTrace(Out);
            Code = 1;
        }
        Out.flush();
        System.exit(Code);
    }

    private void Usage() {
        Out.println("Útvonaltervező próba a valódi Tüke menetrenddel és élő adattal.\n"
                + "\n"
                + "  route-planner.sh [opciók] <honnan> <hová>   útvonal keresése\n"
                + "  route-planner.sh stops <név>                 megálló keresése\n"
                + "  route-planner.sh buses [vonal]               járművek az élő adatban\n"
                + "  route-planner.sh bench [db]                  sebességmérés véletlen megállópárokon\n"
                + "\n"
                + "Hely megadása:\n"
                + "  Árkád                megállónév (ékezet nélkül is), a hely összes kocsiállása\n"
                + "  code:279             megállóhely a stop_code alapján\n"
                + "  stop:SP27904         egy kocsiállás\n"
                + "  46.0736,18.2318      GPS-pont (szélesség,hosszúság)\n"
                + "  bus:MOS218           busz, amin ülsz (csak honnan): rendszám, trip_id,\n"
                + "                       jármű-azonosító vagy vonalszám (ha egy fut belőle)\n"
                + "\n"
                + "Opciók:\n"
                + "  --date 2026-11-16    nap (alapból ma)\n"
                + "  --time 7:45          indulás (alapból most)\n"
                + "  --arrive             a --time az érkezés ideje (legkésőbbi indulást keres)\n"
                + "  --no-live            élő adat nélkül, csak menetrend\n"
                + "  --rt-dir <mappa>     élő adat mentett fájlokból (positions.pb, updates.pb)\n"
                + "  --save-rt <mappa>    a letöltött élő adat mentése (később visszajátszható)\n"
                + "  --gtfs <zip|mappa>   menetrend fájlból (alapból letölti, naponta frissít)\n"
                + "  --old-gtfs <zip|mappa> a biokom feed a folytatólagos járatokhoz (block_id)\n"
                + "  --refresh            menetrend újratöltése most\n"
                + "  --max-walk <m>       gyaloglás a kezdő/célponttól (alap " + Settings.MaxAccessWalk + ")\n"
                + "  --transfer-walk <m>  gyaloglás átszálláskor (alap " + Settings.MaxTransferWalk + ")\n"
                + "  --max-transfers <n>  (alap " + Settings.MaxTransfers + ")\n"
                + "  --change <mp>        átszállási idő ugyanazon a megállón (alap " + Settings.MinChangeTime + ")\n"
                + "  --options <n>        találatok száma (alap " + Settings.MaxOptions + ")");
    }

    public int Run(String[] Args) throws Exception {
        ParseArgs(Args);
        if (Positional.isEmpty() || Positional.get(0).equals("help")) {
            Usage();
            return Positional.isEmpty() ? 2 : 0;
        }

        String Command = Positional.get(0);
        List<String> Rest;
        switch (Command) {
            case "plan":
            case "stops":
            case "buses":
            case "bench":
                Rest = Positional.subList(1, Positional.size());
                break;
            default:
                Command = "plan";
                Rest = Positional;
                break;
        }

        if (Command.equals("plan") && Rest.size() != 2) {
            throw new UsageException("két hely kell: <honnan> <hová> (szóközös nevet tegyél idézőjelbe)");
        }

        Load();

        switch (Command) {
            case "stops":
                return Stops(String.join(" ", Rest));
            case "buses":
                return Buses(Rest.isEmpty() ? null : Rest.get(0));
            case "bench":
                return Bench(Rest.isEmpty() ? 300 : Integer.parseInt(Rest.get(0)));
            default:
                return Plan(Rest.get(0), Rest.get(1));
        }
    }

    private void ParseArgs(String[] Args) throws UsageException {
        for (int i = 0; i < Args.length; i++) {
            String A = Args[i];
            if (!A.startsWith("--")) {
                Positional.add(A);
                continue;
            }
            switch (A) {
                case "--no-live":
                    Live = false;
                    continue;
                case "--refresh":
                    Refresh = true;
                    continue;
                case "--arrive":
                    ArriveBy = true;
                    continue;
                default:
                    break;
            }
            if (i + 1 >= Args.length) {
                throw new UsageException("hiányzó érték: " + A);
            }
            String V = Args[++i];
            try {
                switch (A) {
                    case "--date": DateArg = V; break;
                    case "--time": TimeArg = V; break;
                    case "--gtfs": GtfsArg = V; break;
                    case "--old-gtfs": OldGtfsArg = V; break;
                    case "--rt-dir": RtDir = V; break;
                    case "--save-rt": SaveRt = V; break;
                    case "--max-walk": Settings.MaxAccessWalk = Integer.parseInt(V); break;
                    case "--transfer-walk": Settings.MaxTransferWalk = Integer.parseInt(V); break;
                    case "--max-transfers": Settings.MaxTransfers = Integer.parseInt(V); break;
                    case "--change": Settings.MinChangeTime = Integer.parseInt(V); break;
                    case "--options": Settings.MaxOptions = Integer.parseInt(V); break;
                    default: throw new UsageException("ismeretlen opció: " + A);
                }
            } catch (NumberFormatException e) {
                throw new UsageException("nem szám: " + A + " " + V);
            }
        }
    }

    // ---- Loading ----

    private void Load() throws Exception {
        File GtfsFile = GtfsArg != null ? new File(GtfsArg) : CachedGtfs();
        long T0 = System.nanoTime();
        Feed = GtfsFeed.Load(GtfsFile);
        long T1 = System.nanoTime();

        if (Live) {
            Rt = LoadRealtime();
        }

        // Now: the time of the replayed feed, otherwise the clock
        long NowEpoch = (RtDir != null && Rt != null) ? Rt.FeedTime : System.currentTimeMillis() / 1000L;
        LocalDateTime NowLocal = LocalDateTime.ofInstant(Instant.ofEpochSecond(NowEpoch), ZONE);

        LocalDate Date = DateArg != null ? ParseDate(DateArg) : NowLocal.toLocalDate();
        String BaseDate = Date.format(DateTimeFormatter.BASIC_ISO_DATE);

        long T2 = System.nanoTime();
        TimetableBuilder Builder = Feed.Builder(BaseDate);
        int Continuations = OldGtfsArg != null ? GtfsFeed.Load(new File(OldGtfsArg)).AddContinuationsTo(Builder) : 0;
        Timetable Plain = Builder.Build(Settings);
        if (OldGtfsArg != null) {
            Out.println("Folytatólagos járatok: " + Continuations);
        }
        Tt = Rt != null ? Plain.WithRealtime(Rt) : Plain;
        long T3 = System.nanoTime();

        Now = Tt.SecondsFromEpoch(NowEpoch);
        if (TimeArg != null) {
            QueryTime = ParseTime(TimeArg);
        } else if (DateArg != null && !Date.equals(NowLocal.toLocalDate())) {
            throw new UsageException("más napra --time is kell");
        } else {
            QueryTime = Now;
        }

        Out.printf(Locale.US, "Menetrend: %s (érvényes %s–%s), %d megálló, %d járat a %s körüli 3 napon, %d minta, %d gyalogos kapcsolat%n",
                Feed.FeedVersion, Feed.FeedStart, Feed.FeedEnd, Tt.StopCount(), Tt.TripCount(), BaseDate, Tt.PatternCount(), Tt.FootpathCount() / 2);
        Out.printf(Locale.US, "  betöltés %.0f ms, háló felépítése %.0f ms%n", (T1 - T0) / 1e6, (T3 - T2) / 1e6);
        if (BaseDate.compareTo(Feed.FeedStart) < 0 || BaseDate.compareTo(Feed.FeedEnd) > 0) {
            Out.println("  FIGYELEM: a nap kívül esik a menetrend érvényességén");
        }
        if (Rt != null) {
            int Matched = 0;
            int WithDelay = 0;
            int WithPosition = 0;
            for (RealtimeData.TripState S : Rt.GetTrips()) {
                if (S.Delay != null) {
                    WithDelay++;
                }
                if (S.CurrentStopSequence >= 0) {
                    WithPosition++;
                }
                for (Timetable.Trip T : Tt.FindTrips(S.TripId)) {
                    if (T.Realtime == S) {
                        Matched++;
                    }
                }
            }
            long Age = System.currentTimeMillis() / 1000L - Rt.FeedTime;
            Out.printf(Locale.US, "Élő adat: %d járat (%d pozícióval, %d késéssel), %d illeszkedik a menetrendre; állapot %s%s%n",
                    Rt.GetTrips().size(), WithPosition, WithDelay, Matched, Clock(Tt.SecondsFromEpoch(Rt.FeedTime)),
                    RtDir != null ? " (mentett)" : String.format(Locale.US, " (%d mp-e)", Age));
        } else {
            Out.println("Élő adat: nincs, menetrend szerinti időkkel");
        }
    }

    private File CachedGtfs() throws IOException {
        File Dir = new File(System.getProperty("routeplanner.cache", "build/route-planner"));
        if (!Dir.isDirectory() && !Dir.mkdirs()) {
            throw new IOException("nem hozható létre: " + Dir);
        }
        File Zip = new File(Dir, "TUKE_GTFS.zip");
        boolean Old = !Zip.exists() || System.currentTimeMillis() - Zip.lastModified() > 24L * 3600 * 1000;
        if (Refresh || Old) {
            try {
                byte[] Data = Download(GTFS_URL, 60000);
                File Tmp = new File(Dir, "TUKE_GTFS.zip.tmp");
                Files.write(Tmp.toPath(), Data);
                if (!Tmp.renameTo(Zip)) {
                    Files.copy(Tmp.toPath(), Zip.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    Tmp.delete();
                }
                Out.println("Menetrend letöltve: " + Zip);
            } catch (IOException e) {
                if (!Zip.exists()) {
                    throw e;
                }
                Out.println("FIGYELEM: a menetrend frissítése nem sikerült (" + e.getMessage() + "), a régi marad");
            }
        }
        return Zip;
    }

    private RealtimeData LoadRealtime() {
        byte[] Positions = null;
        byte[] Updates = null;
        try {
            if (RtDir != null) {
                Positions = Files.readAllBytes(new File(RtDir, "positions.pb").toPath());
                Updates = Files.readAllBytes(new File(RtDir, "updates.pb").toPath());
            } else {
                Positions = Download(POSITIONS_URL, 10000);
                Updates = Download(UPDATES_URL, 10000);
            }
            if (SaveRt != null) {
                File Dir = new File(SaveRt);
                Dir.mkdirs();
                Files.write(new File(Dir, "positions.pb").toPath(), Positions);
                Files.write(new File(Dir, "updates.pb").toPath(), Updates);
                Out.println("Élő adat mentve: " + Dir);
            }
            return RealtimeData.FromFeeds(GtfsRealtime.FeedMessage.parseFrom(Positions), GtfsRealtime.FeedMessage.parseFrom(Updates));
        } catch (Exception e) {
            Out.println("FIGYELEM: élő adat nem érhető el (" + e + "), menetrend szerint számolok");
            return null;
        }
    }

    private static byte[] Download(String Url, int TimeoutMs) throws IOException {
        HttpURLConnection Conn = (HttpURLConnection) new URL(Url).openConnection();
        Conn.setConnectTimeout(TimeoutMs);
        Conn.setReadTimeout(TimeoutMs);
        try (InputStream In = Conn.getInputStream()) {
            ByteArrayOutputStream Buf = new ByteArrayOutputStream();
            byte[] Chunk = new byte[16384];
            int N;
            while ((N = In.read(Chunk)) > 0) {
                Buf.write(Chunk, 0, N);
            }
            return Buf.toByteArray();
        } finally {
            Conn.disconnect();
        }
    }

    private static LocalDate ParseDate(String S) throws UsageException {
        String Digits = S.replaceAll("[^0-9]", "");
        if (Digits.length() != 8) {
            throw new UsageException("rossz dátum: " + S);
        }
        return LocalDate.parse(Digits, DateTimeFormatter.BASIC_ISO_DATE);
    }

    private static int ParseTime(String S) throws UsageException {
        String[] Parts = S.split(":");
        try {
            int H = Integer.parseInt(Parts[0]);
            int M = Parts.length > 1 ? Integer.parseInt(Parts[1]) : 0;
            int Sec = Parts.length > 2 ? Integer.parseInt(Parts[2]) : 0;
            return H * 3600 + M * 60 + Sec;
        } catch (NumberFormatException e) {
            throw new UsageException("rossz időpont: " + S);
        }
    }

    // ---- Places ----

    private static String Normalize(String S) {
        String N = Normalizer.normalize(S.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return N.replaceAll("[^a-z0-9]+", " ").trim();
    }

    // stop_code -> stop indices, for the stops whose name matches
    private Map<String, List<Integer>> FindPlaces(String Query, boolean ExactOnly) {
        String Q = Normalize(Query);
        Map<String, List<Integer>> Exact = new LinkedHashMap<>();
        Map<String, List<Integer>> Partial = new LinkedHashMap<>();
        String[] Words = Q.split(" ");
        for (int s = 0; s < Tt.StopCount(); s++) {
            String Name = Normalize(Tt.StopName(s));
            if (Name.equals(Q)) {
                Exact.computeIfAbsent(Tt.StopCode(s), k -> new ArrayList<>()).add(s);
            } else if (!ExactOnly) {
                boolean All = true;
                for (String W : Words) {
                    if (!Name.contains(W)) {
                        All = false;
                        break;
                    }
                }
                if (All) {
                    Partial.computeIfAbsent(Tt.StopCode(s), k -> new ArrayList<>()).add(s);
                }
            }
        }
        if (!Exact.isEmpty()) {
            return Exact;
        }
        return Partial;
    }

    private Place ResolvePlace(String Arg, boolean AllowBus) throws UsageException {
        String A = Arg.trim();
        if (A.matches("-?\\d+(\\.\\d+)?\\s*,\\s*-?\\d+(\\.\\d+)?")) {
            String[] Parts = A.split(",");
            double Lat = Double.parseDouble(Parts[0].trim());
            double Lon = Double.parseDouble(Parts[1].trim());
            return Place.OfPoint(String.format(Locale.US, "pont %.5f,%.5f", Lat, Lon), Lat, Lon);
        }
        if (A.startsWith("stop:")) {
            int Stop = Tt.StopIndex(A.substring(5));
            if (Stop < 0) {
                throw new UsageException("nincs ilyen stop_id: " + A.substring(5));
            }
            return Place.OfStops(StopLabel(Stop), Stop);
        }
        if (A.startsWith("code:")) {
            int[] Stops = Tt.StopsOfCode(A.substring(5));
            if (Stops.length == 0) {
                throw new UsageException("nincs ilyen stop_code: " + A.substring(5));
            }
            return Place.OfStops(Tt.StopName(Stops[0]) + " [" + A.substring(5) + "]", Stops);
        }
        if (A.startsWith("bus:")) {
            if (!AllowBus) {
                throw new UsageException("busz csak kiindulópont lehet");
            }
            return ResolveBus(A.substring(4));
        }

        Map<String, List<Integer>> Places = FindPlaces(A, false);
        if (Places.isEmpty()) {
            throw new UsageException("nincs ilyen megálló: " + A + " (keresés: route-planner.sh stops <név>)");
        }
        if (Places.size() > 1) {
            StringBuilder Sb = new StringBuilder("több megálló illeszkedik a(z) \"" + A + "\" névre, pontosíts vagy használd a code:<kód> formát:");
            int Shown = 0;
            for (Map.Entry<String, List<Integer>> E : Places.entrySet()) {
                if (Shown++ == 15) {
                    Sb.append("\n  ...");
                    break;
                }
                Sb.append("\n  code:").append(E.getKey()).append("  ").append(Tt.StopName(E.getValue().get(0)));
            }
            throw new UsageException(Sb.toString());
        }
        Map.Entry<String, List<Integer>> E = Places.entrySet().iterator().next();
        int[] Stops = Tt.StopsOfCode(E.getKey());
        return Place.OfStops(Tt.StopName(Stops[0]) + " [" + E.getKey() + "]", Stops);
    }

    private static String NormalizePlate(String S) {
        return S.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    private Timetable.Trip LiveTrip(RealtimeData.TripState S) {
        for (Timetable.Trip T : Tt.FindTrips(S.TripId)) {
            if (T.Realtime == S) {
                return T;
            }
        }
        return null;
    }

    private Place ResolveBus(String Key) throws UsageException {
        List<RealtimeData.TripState> Matches = new ArrayList<>();
        if (Rt != null) {
            String Plate = NormalizePlate(Key);
            for (RealtimeData.TripState S : Rt.GetTrips()) {
                if (S.TripId.equals(Key) || (S.PlateNumber() != null && NormalizePlate(S.PlateNumber()).equals(Plate)) || Key.equals(S.VehicleId)) {
                    Matches.add(S);
                }
            }
            if (Matches.isEmpty()) {
                for (RealtimeData.TripState S : Rt.GetTrips()) {
                    Timetable.Trip T = LiveTrip(S);
                    if (T != null && T.LineName.equalsIgnoreCase(Key) && S.CurrentStopSequence >= 0) {
                        Matches.add(S);
                    }
                }
            }
        }
        if (Matches.size() == 1) {
            RealtimeData.TripState S = Matches.get(0);
            Timetable.Trip T = LiveTrip(S);
            String Label = "busz " + (T != null ? T.LineName + " " + T.Headsign : S.TripId) + (S.PlateNumber() != null ? " (" + S.PlateNumber() + ")" : "");
            return Place.OnBoard(Label, S.TripId, S.StartDate);
        }
        if (Matches.size() > 1) {
            StringBuilder Sb = new StringBuilder("több busz illeszkedik, add meg a rendszámot:");
            for (RealtimeData.TripState S : Matches) {
                Sb.append("\n  ").append(BusLine(S));
            }
            throw new UsageException(Sb.toString());
        }
        if (!Tt.FindTrips(Key).isEmpty()) {
            if (Rt != null) {
                Out.println("FIGYELEM: a(z) " + Key + " járat nincs az élő adatban, a menetrend szerinti helyéről tervezek");
            }
            Timetable.Trip T = Tt.FindTrips(Key).get(0);
            return Place.OnBoard("busz " + T.LineName + " " + T.Headsign, Key, null);
        }
        throw new UsageException("nem találom a buszt: " + Key + (Rt == null ? " (élő adat nélkül csak trip_id adható meg)" : " (lista: route-planner.sh buses)"));
    }

    private String StopLabel(int Stop) {
        String Desc = Tt.StopDesc(Stop);
        return Tt.StopName(Stop) + (Desc.isEmpty() ? "" : " (" + Desc + ")");
    }

    // ---- Commands ----

    private int Plan(String FromArg, String ToArg) throws UsageException {
        Place From = ResolvePlace(FromArg, true);
        Place To = ResolvePlace(ToArg, false);

        JourneyPlanner Planner = new JourneyPlanner(Tt, Settings);
        long T0 = System.nanoTime();
        if (ArriveBy && TimeArg == null) {
            throw new UsageException("az --arrive mellé --time is kell");
        }
        JourneyPlanner.Result Res = ArriveBy ? Planner.PlanArriveBy(From, To, QueryTime) : Planner.Plan(From, To, QueryTime);
        long T1 = System.nanoTime();

        Out.println();
        Out.println("Honnan: " + From.Label);
        Out.println("Hová:   " + To.Label);
        Out.println((ArriveBy ? "Érkezés eddig: " : "Indulás: ") + Tt.BaseDate.substring(0, 4) + "." + Tt.BaseDate.substring(4, 6) + "." + Tt.BaseDate.substring(6) + ". " + Clock(QueryTime)
                + String.format(Locale.US, "   (keresés %.1f ms, %d RAPTOR-futás)", (T1 - T0) / 1e6, Res.RouterRuns));

        if (From.Type == Place.Kind.ON_BOARD) {
            for (Timetable.Trip T : Tt.FindTrips(From.TripId)) {
                if (T.Realtime != null) {
                    Out.println("A busz most: " + Position(T) + ", " + DelayText(T));
                }
            }
        }
        Out.println();

        if (Res.Error != null) {
            Out.println("Nem lehet tervezni: " + Res.Error);
            return 1;
        }
        if (Res.Journeys.isEmpty()) {
            Out.println("Nincs találat a következő " + Settings.SearchWindow / 3600 + " órában.");
            return 1;
        }

        int N = 1;
        for (Journey J : Res.Journeys) {
            PrintJourney(N++, J);
            Out.println();
        }
        return 0;
    }

    private void PrintJourney(int N, Journey J) {
        String Head = J.Rides() == 0 ? "csak gyalog" : (J.Transfers() == 0 ? "átszállás nélkül" : J.Transfers() + " átszállás");
        Out.printf(Locale.US, "%d. %s → %s   %d perc, %s, %d m gyalog%n", N, Clock(J.DepartureTime()), Clock(J.ArrivalTime()), Minutes(J.Duration()), Head, J.WalkMeters());

        int PrevEnd = Timetable.INF;
        for (Journey.Leg L : J.DisplayLegs()) {
            if (L.Continued) {
                Out.printf("       a busz továbbmegy %s %s jelzéssel, maradj a buszon%n", L.Trip.LineName, L.Trip.Headsign);
            }
            if (PrevEnd != Timetable.INF && L.StartTime - PrevEnd >= 60) {
                Out.printf("       várakozás %d perc%n", Minutes(L.StartTime - PrevEnd));
            }
            if (L.Type == Journey.Leg.Kind.WALK) {
                String FromText = L.FromStop < 0 ? (J.From.Type == Place.Kind.POINT ? "kiindulási pont" : J.From.Label) : StopLabel(L.FromStop);
                String ToText = L.ToStop < 0 ? (J.To.Type == Place.Kind.POINT ? "célpont" : J.To.Label) : StopLabel(L.ToStop);
                Out.printf("   %s  gyalog %d perc, %d m: %s → %s%n", Clock(L.StartTime), Minutes(L.EndTime - L.StartTime), L.Meters, FromText, ToText);
            } else {
                Timetable.Trip T = L.Trip;
                int BoardStop = Tt.StopOf(T, L.BoardPosition);
                int AlightStop = Tt.StopOf(T, L.AlightPosition);
                String FromText = L.OnBoard ? "a buszon, " + Position(T) : StopLabel(BoardStop);
                Out.printf("   %s  %s %s: %s → %s, érkezés %s, %d megálló%n", Clock(L.StartTime), T.LineName, T.Headsign, FromText, StopLabel(AlightStop), Clock(L.EndTime), L.AlightPosition - L.BoardPosition);
                String Sched = L.OnBoard ? "" : ", menetrend szerint " + Clock(T.GetScheduledDeparture(L.BoardPosition)) + " → " + Clock(T.GetScheduledArrival(L.AlightPosition));
                Out.printf("          %s%s   [%s]%n", DelayText(T), Sched, T.TripId);
            }
            PrevEnd = L.EndTime;
        }
    }

    private String DelayText(Timetable.Trip T) {
        if (T.Realtime == null) {
            boolean ShouldRun = T.GetScheduledDeparture(0) <= Now && T.GetScheduledArrival(T.StopCount() - 1) >= Now;
            return ShouldRun ? "nincs élő adat (menetrend szerint már úton lenne)" : "élő adat még nincs";
        }
        StringBuilder Sb = new StringBuilder("élő: ");
        int D = T.Delay;
        if (Math.abs(D) < 30) {
            Sb.append("pontos");
        } else {
            Sb.append(D > 0 ? "+" : "-").append(Math.abs(D) / 60).append(':').append(String.format(Locale.US, "%02d", Math.abs(D) % 60)).append(D > 0 ? " késés" : " korábban");
        }
        if (T.Realtime.Delay == null) {
            Sb.append(" (pozícióból)");
        } else if (Math.abs(T.Realtime.Delay - D) >= 30) {
            Sb.append(" (jelentett ").append(T.Realtime.Delay).append(" mp, pozíció alapján igazítva)");
        }
        if (T.Realtime.PlateNumber() != null) {
            Sb.append(", ").append(T.Realtime.PlateNumber());
        }
        return Sb.toString();
    }

    private String Position(Timetable.Trip T) {
        RealtimeData.TripState S = T.Realtime;
        if (S == null || S.CurrentStopSequence < 0) {
            return "helye ismeretlen";
        }
        int Pos = T.PositionOfSequence(S.CurrentStopSequence);
        if (Pos < 0) {
            return "a végállomáson";
        }
        if (S.StoppedAt) {
            return "áll: " + StopLabel(Tt.StopOf(T, Pos));
        }
        // Tüke: the stop the bus has just left
        return Pos + 1 < T.StopCount() ? "úton, következő: " + StopLabel(Tt.StopOf(T, Pos + 1)) : "a végállomás felé";
    }

    private String BusLine(RealtimeData.TripState S) {
        Timetable.Trip T = LiveTrip(S);
        String Line = T != null ? String.format("%-5s %-28s", T.LineName, Cut(T.Headsign, 28)) : String.format("%-34s", "? (nincs a menetrendben)");
        String Where = T != null ? Position(T) : (S.StopId != null ? S.StopId : "");
        String Delay = T != null && Math.abs(T.Delay) >= 30 ? String.format(Locale.US, "%+d perc", Math.round(T.Delay / 60.0)) : (T != null ? "pontos" : "");
        return String.format("%s %-8s %-8s %s   [%s]", Line, S.PlateNumber() != null ? S.PlateNumber() : "-", Delay, Cut(Where, 60), S.TripId);
    }

    private static String Cut(String S, int Max) {
        return S.length() <= Max ? S : S.substring(0, Max - 1) + "…";
    }

    private int Stops(String Query) {
        Map<String, List<Integer>> Places = FindPlaces(Query, false);
        if (Places.isEmpty()) {
            Out.println("Nincs találat.");
            return 1;
        }
        for (Map.Entry<String, List<Integer>> E : Places.entrySet()) {
            Out.println("code:" + E.getKey() + "  " + Tt.StopName(E.getValue().get(0)));
            for (int s : Tt.StopsOfCode(E.getKey())) {
                Out.printf(Locale.US, "    stop:%-9s %-32s %.6f,%.6f%n", Tt.StopId(s), Tt.StopDesc(s), Tt.StopLat(s), Tt.StopLon(s));
            }
        }
        return 0;
    }

    private int Buses(String Line) {
        if (Rt == null) {
            Out.println("Nincs élő adat.");
            return 1;
        }
        List<RealtimeData.TripState> States = new ArrayList<>(Rt.GetTrips());
        States.sort((a, b) -> {
            Timetable.Trip Ta = LiveTrip(a);
            Timetable.Trip Tb = LiveTrip(b);
            String La = Ta != null ? Ta.LineName : "~";
            String Lb = Tb != null ? Tb.LineName : "~";
            return La.compareTo(Lb);
        });
        int Count = 0;
        for (RealtimeData.TripState S : States) {
            Timetable.Trip T = LiveTrip(S);
            if (Line != null && (T == null || !T.LineName.equalsIgnoreCase(Line))) {
                continue;
            }
            Out.println(BusLine(S));
            Count++;
        }
        Out.println(Count + " busz");
        return 0;
    }

    private int Bench(int Count) {
        List<String> Codes = new ArrayList<>();
        for (int s = 0; s < Tt.StopCount(); s++) {
            if (!Codes.contains(Tt.StopCode(s))) {
                Codes.add(Tt.StopCode(s));
            }
        }
        Random R = new Random(42);
        JourneyPlanner Planner = new JourneyPlanner(Tt, Settings);

        // Warm-up, so the JIT doesn't distort the first measurements
        for (int i = 0; i < 50; i++) {
            Planner.Plan(Place.OfStops("a", Tt.StopsOfCode(Codes.get(R.nextInt(Codes.size())))), Place.OfStops("b", Tt.StopsOfCode(Codes.get(R.nextInt(Codes.size())))), QueryTime);
        }

        double[] Times = new double[Count];
        int Found = 0;
        int Runs = 0;
        int Options = 0;
        for (int i = 0; i < Count; i++) {
            String A = Codes.get(R.nextInt(Codes.size()));
            String B = Codes.get(R.nextInt(Codes.size()));
            while (B.equals(A)) {
                B = Codes.get(R.nextInt(Codes.size()));
            }
            long T0 = System.nanoTime();
            JourneyPlanner.Result Res = Planner.Plan(Place.OfStops(A, Tt.StopsOfCode(A)), Place.OfStops(B, Tt.StopsOfCode(B)), QueryTime);
            Times[i] = (System.nanoTime() - T0) / 1e6;
            Runs += Res.RouterRuns;
            Options += Res.Journeys.size();
            if (!Res.Journeys.isEmpty()) {
                Found++;
            }
        }
        Arrays.sort(Times);
        Out.printf(Locale.US, "%d véletlen megállópár, %s-kor, legfeljebb %d találat%n", Count, Clock(QueryTime), Settings.MaxOptions);
        Out.printf(Locale.US, "  egy tervezés: medián %.2f ms, 95%%: %.2f ms, max %.2f ms%n", Times[Count / 2], Times[(int) (Count * 0.95)], Times[Count - 1]);
        Out.printf(Locale.US, "  átlag %.1f RAPTOR-futás és %.1f találat tervezésenként, van találat: %d%%%n", Runs / (double) Count, Options / (double) Count, Found * 100 / Count);
        return 0;
    }

    // ---- Formatting ----

    private static int Minutes(int Seconds) {
        return (int) Math.round(Seconds / 60.0);
    }

    static String Clock(int Seconds) {
        int Day = Math.floorDiv(Seconds, 86400);
        int S = Math.floorMod(Seconds, 86400);
        String Text = String.format(Locale.US, "%02d:%02d", S / 3600, (S % 3600) / 60);
        if (Day != 0) {
            Text += Day > 0 ? " (+" + Day + " nap)" : " (" + Day + " nap)";
        }
        return Text;
    }
}
