package hu.krisz768.bettertuke.RoutePlannerFragment;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import hu.krisz768.bettertuke.HelperProvider;
import hu.krisz768.bettertuke.R;
import hu.krisz768.bettertuke.RoutePlanner.Journey;
import hu.krisz768.bettertuke.RoutePlanner.JourneyRef;
import hu.krisz768.bettertuke.RoutePlanner.Place;
import hu.krisz768.bettertuke.RoutePlanner.Timetable;

// Options of the route planner. Every card shows the times, the legs (line badges colored by the
// live state like in the other lists) and a summary; the selected one also its steps as a
// timeline, where a bus opens the bus tracking and a stop the stop's departures.
public class RouteJourneyAdapter extends RecyclerView.Adapter<RouteJourneyAdapter.ViewHolder> {
    public interface Callback {
        void OnJourneyClick(int Index);

        void OnTripClick(Timetable.Trip Trip);

        void OnStopClick(String StopId);
    }

    private final Context Ctx;
    private final Callback Cb;
    private Timetable Tt;
    // The direction texts of the platforms (StopLabel), by stop id
    private final HashMap<String, String> StopDirections = new HashMap<>();
    private List<Journey> Journeys = new ArrayList<>();
    // Seconds from the base midnight of Tt
    private int Now;
    private int Selected;
    // The chosen journey that can't be made any more (index, -1: none) and why
    private int NoticeIndex = -1;
    private JourneyRef.Notice Notice;

    public RouteJourneyAdapter(Context Ctx, Callback Cb) {
        this.Ctx = Ctx;
        this.Cb = Cb;
    }

    public void SetData(Timetable Tt, List<Journey> Journeys, int Now, int Selected, int NoticeIndex, JourneyRef.Notice Notice) {
        this.Tt = Tt;
        this.Journeys = Journeys;
        this.Now = Now;
        this.Selected = Selected;
        this.NoticeIndex = Notice != null ? NoticeIndex : -1;
        this.Notice = Notice;
        notifyDataSetChanged();
    }

    // Why the chosen journey can't be made any more (docs/links.md of the web project)
    public static String NoticeText(Context Ctx, JourneyRef.Notice Notice) {
        switch (Notice.Type) {
            case MissedTransfer:
                return Ctx.getString(R.string.RoutePlannerNoticeMissedTransfer, Notice.FromLine, Notice.ToLine);
            case NotRunning:
                return Ctx.getString(R.string.RoutePlannerNoticeNotRunning);
            case Ended:
            default:
                return Ctx.getString(R.string.RoutePlannerNoticeEnded);
        }
    }

    public void SetSelected(int Index) {
        int Old = Selected;
        Selected = Index;
        notifyItemChanged(Old);
        notifyItemChanged(Index);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        private final MaterialCardView Card;
        private final TextView Times;
        private final TextView Duration;
        private final ChipGroup Legs;
        private final TextView Summary;
        private final TextView Notice;
        private final LinearLayout Steps;

        public ViewHolder(View view) {
            super(view);
            Card = view.findViewById(R.id.RouteJourneyCard);
            Times = view.findViewById(R.id.RouteJourneyTimes);
            Duration = view.findViewById(R.id.RouteJourneyDuration);
            Legs = view.findViewById(R.id.RouteJourneyLegs);
            Summary = view.findViewById(R.id.RouteJourneySummary);
            Notice = view.findViewById(R.id.RouteJourneyNotice);
            Steps = view.findViewById(R.id.RouteJourneySteps);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup Parent, int ViewType) {
        return new ViewHolder(LayoutInflater.from(Parent.getContext()).inflate(R.layout.route_journey_item, Parent, false));
    }

    @Override
    public int getItemCount() {
        return Journeys.size();
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder Holder, int Position) {
        Journey J = Journeys.get(Position);
        boolean IsSelected = Position == Selected;

        Holder.Times.setText(Clock(J.DepartureTime()) + " – " + Clock(J.ArrivalTime()));
        Holder.Duration.setText(Ctx.getString(R.string.RoutePlannerMinutes, Minutes(J.Duration())));
        BuildLegs(Holder.Legs, J);
        Holder.Summary.setText(SummaryText(J));
        if (Position == NoticeIndex && Notice != null) {
            Holder.Notice.setVisibility(View.VISIBLE);
            Holder.Notice.setText(NoticeText(Ctx, Notice));
        } else {
            Holder.Notice.setVisibility(View.GONE);
        }

        Holder.Card.setStrokeWidth(IsSelected ? Dp(2) : 0);
        Holder.Card.setOnClickListener(v -> {
            int Index = Holder.getBindingAdapterPosition();
            if (Index != RecyclerView.NO_POSITION) {
                Cb.OnJourneyClick(Index);
            }
        });

        if (IsSelected) {
            Holder.Steps.setVisibility(View.VISIBLE);
            BuildSteps(Holder.Steps, J);
        } else {
            Holder.Steps.setVisibility(View.GONE);
            Holder.Steps.removeAllViews();
        }
    }

    // ---- Texts ----

    private int Dp(int Value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, Value, Ctx.getResources().getDisplayMetrics()));
    }

    private static int Minutes(int Seconds) {
        return Math.max(0, Math.round(Seconds / 60f));
    }

    // 07:45, with the day when it isn't the base day (e.g. after midnight)
    static String Clock(int Seconds) {
        int Day = Math.floorDiv(Seconds, 86400);
        int S = Math.floorMod(Seconds, 86400);
        String Text = String.format(Locale.US, "%02d:%02d", S / 3600, (S % 3600) / 60);
        if (Day != 0) {
            Text += Day > 0 ? " +" + Day : " " + Day;
        }
        return Text;
    }

    // StopLabel: "name (direction)", the platform by the direction text of the other screens
    // (the stop board, the schedule: GetStopDirectionString, the Biokom stop_desc, else the Tuke
    // one), the same at getting on and off. Read once per platform.
    private String StopLabel(int Stop) {
        String Id = Tt.StopId(Stop);
        String Direction = StopDirections.get(Id);
        if (Direction == null) {
            Direction = HelperProvider.GetStopDirectionString(Ctx, Id);
            // "-" / "Err": the databases don't know the platform
            Direction = Direction == null || Direction.equals("-") || Direction.equals("Err") ? "" : Direction.trim();
            StopDirections.put(Id, Direction);
        }
        return Direction.isEmpty() ? Tt.StopName(Stop) : Tt.StopName(Stop) + " (" + Direction + ")";
    }

    private boolean ShouldRun(Timetable.Trip T) {
        return T.GetScheduledDeparture(0) <= Now && T.GetScheduledArrival(T.StopCount() - 1) >= Now;
    }

    // The badge colors of the incoming bus list: live (on the road), should be on the road but
    // there is no live data, not started yet
    private int BadgeBackground(Timetable.Trip T) {
        if (T.Realtime != null) {
            return R.drawable.bus_number_background_active;
        }
        if (ShouldRun(T)) {
            return R.drawable.bus_number_background_miss;
        }
        return R.drawable.bus_number_background_inactive;
    }

    private String LiveText(Timetable.Trip T) {
        if (T.Realtime == null) {
            return Ctx.getString(ShouldRun(T) ? R.string.RoutePlannerNoLiveData : R.string.RoutePlannerScheduled);
        }
        int DelayMinutes = Math.round(T.Delay / 60f);
        if (T.Realtime.Delay == null) {
            // Tüke sends the delay only once the bus has reached its second or third stop, until
            // then T.Delay is the planner's lower estimate (the bus can't leave / reach its stop
            // earlier than now), not a confirmed "on time"
            if (DelayMinutes > 0) {
                return Ctx.getString(R.string.RoutePlannerLateAtLeast, DelayMinutes);
            }
            boolean AtFirstStop = T.Realtime.StoppedAt && T.Realtime.CurrentStopSequence >= 0 && T.Realtime.CurrentStopSequence <= 1;
            return Ctx.getString(AtFirstStop ? R.string.RoutePlannerWaitingToDepart : R.string.RoutePlannerNoDelayYet);
        }
        if (DelayMinutes == 0) {
            return Ctx.getString(R.string.RoutePlannerOnTime);
        }
        return DelayMinutes > 0 ? Ctx.getString(R.string.RoutePlannerLate, DelayMinutes) : Ctx.getString(R.string.RoutePlannerEarly, -DelayMinutes);
    }

    // Live: the trip whose live data is shown (the run before, for the second run of a
    // continuation the feed knows nothing about yet: it is the same bus)
    private void StyleBadge(TextView Badge, Timetable.Trip T, Timetable.Trip Live) {
        Badge.setText(T.LineName);
        Badge.setTextColor(Color.WHITE);
        Badge.setBackground(ContextCompat.getDrawable(Ctx, BadgeBackground(Live)));
    }

    private static Timetable.Trip LiveSource(Journey.Leg L, Journey.Leg Previous) {
        if (L.Continued && L.Trip.Realtime == null && Previous != null && Previous.Type == Journey.Leg.Kind.RIDE) {
            return Previous.Trip;
        }
        return L.Trip;
    }

    private String SummaryText(Journey J) {
        if (J.Rides() == 0) {
            return Ctx.getString(R.string.RoutePlannerWalkOnly) + " · " + J.WalkMeters() + " m";
        }

        StringBuilder Sb = new StringBuilder();
        for (Journey.Leg L : J.Legs) {
            if (L.Type == Journey.Leg.Kind.RIDE) {
                if (L.OnBoard) {
                    Sb.append(Ctx.getString(R.string.RoutePlannerOnBoard));
                } else {
                    Sb.append(Ctx.getString(R.string.RoutePlannerDepartFrom, Clock(L.StartTime), Tt.StopName(Tt.StopOf(L.Trip, L.BoardPosition))));
                }
                break;
            }
        }
        Sb.append(" · ");
        Sb.append(J.Transfers() == 0 ? Ctx.getString(R.string.RoutePlannerDirect) : Ctx.getResources().getQuantityString(R.plurals.RoutePlannerTransfers, J.Transfers(), J.Transfers()));
        if (J.WalkMeters() > 0) {
            Sb.append(" · ").append(Ctx.getString(R.string.RoutePlannerWalkMeters, J.WalkMeters()));
        }
        return Sb.toString();
    }

    // ---- Leg row of the card ----

    private static final int TRANSFER_NONE = 0;
    // Walk to another platform of the same stop (e.g. across the street)
    private static final int TRANSFER_PLATFORM = 1;
    // Walk to a different stop
    private static final int TRANSFER_OTHER_STOP = 2;

    // What kind of change the walk at Index is (only a walk between two buses is a change)
    private int TransferKind(List<Journey.Leg> Legs, int Index) {
        Journey.Leg L = Legs.get(Index);
        if (L.Type != Journey.Leg.Kind.WALK || Index == 0 || Index == Legs.size() - 1 || L.FromStop < 0 || L.ToStop < 0) {
            return TRANSFER_NONE;
        }
        if (Legs.get(Index - 1).Type != Journey.Leg.Kind.RIDE || Legs.get(Index + 1).Type != Journey.Leg.Kind.RIDE) {
            return TRANSFER_NONE;
        }
        String From = Tt.StopCode(L.FromStop);
        return !From.isEmpty() && From.equals(Tt.StopCode(L.ToStop)) ? TRANSFER_PLATFORM : TRANSFER_OTHER_STOP;
    }

    private int TransferColor(int Kind) {
        return ThemeColor(Kind == TRANSFER_OTHER_STOP ? androidx.appcompat.R.attr.colorError : com.google.android.material.R.attr.colorTertiary);
    }

    private void BuildLegs(ChipGroup Group, Journey J) {
        Group.removeAllViews();
        LayoutInflater Inflater = LayoutInflater.from(Ctx);
        boolean First = true;
        // A continuation as its runs: both line numbers
        List<Journey.Leg> Legs = J.DisplayLegs();
        for (int i = 0; i < Legs.size(); i++) {
            Journey.Leg L = Legs.get(i);
            int Transfer = TransferKind(Legs, i);
            if (L.Type == Journey.Leg.Kind.WALK && J.Rides() > 0 && L.EndTime - L.StartTime < 60 && Transfer == TRANSFER_NONE) {
                // A very short walk at the start / end is not worth a chip
                continue;
            }
            if (!First) {
                ImageView Next = new ImageView(Ctx);
                Next.setImageResource(R.drawable.ic_route_next);
                Next.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                Next.setLayoutParams(new ViewGroup.LayoutParams(Dp(16), Dp(28)));
                Group.addView(Next);
            }
            First = false;

            if (L.Type == Journey.Leg.Kind.WALK) {
                TextView Walk = (TextView) Inflater.inflate(R.layout.route_leg_walk, Group, false);
                Walk.setText(String.valueOf(Math.max(1, Minutes(L.EndTime - L.StartTime))));
                if (Transfer != TRANSFER_NONE) {
                    // The change needs walking to another platform / stop: stands out like in the steps
                    int Color = TransferColor(Transfer);
                    Walk.setTextColor(Color);
                    TextViewCompat.setCompoundDrawableTintList(Walk, ColorStateList.valueOf(Color));
                }
                Group.addView(Walk);
            } else {
                TextView Badge = (TextView) Inflater.inflate(R.layout.route_leg_bus, Group, false);
                StyleBadge(Badge, L.Trip, LiveSource(L, i > 0 ? Legs.get(i - 1) : null));
                Group.addView(Badge);
            }
        }
    }

    // ---- Steps (timeline) of the selected card ----

    private static final int NO_TIME = Integer.MIN_VALUE;

    /**
     * @param Time2 a second time under the first (arrival and departure of a change), or NO_TIME
     * @param Role  e.g. "Get on", "Get off 11:48 · get on 11:52", null for none
     */
    private View AddStopRow(LinearLayout Steps, int Time, int Time2, String Name, String Role, int IconBitmap, int IconResource, int IconTint, final String StopId) {
        View Row = LayoutInflater.from(Ctx).inflate(R.layout.route_step_stop, Steps, false);
        ((TextView) Row.findViewById(R.id.RouteStepTime)).setText(Time == NO_TIME ? "" : Clock(Time));
        if (Time2 != NO_TIME) {
            TextView Second = Row.findViewById(R.id.RouteStepTime2);
            Second.setVisibility(View.VISIBLE);
            Second.setText(Clock(Time2));
        }
        ((TextView) Row.findViewById(R.id.RouteStepName)).setText(Name);
        if (Role != null) {
            TextView RoleText = Row.findViewById(R.id.RouteStepRole);
            RoleText.setVisibility(View.VISIBLE);
            RoleText.setText(Role);
        }
        ImageView Icon = Row.findViewById(R.id.RouteStepIcon);
        if (IconBitmap >= 0) {
            Icon.setImageBitmap(HelperProvider.getBitmap(HelperProvider.Bitmaps.values()[IconBitmap]));
        } else {
            Icon.setImageResource(IconResource);
            Icon.setImageTintList(ColorStateList.valueOf(ThemeColor(IconTint)));
        }
        if (StopId != null) {
            Row.setOnClickListener(v -> Cb.OnStopClick(StopId));
        } else {
            Row.setClickable(false);
            Row.setBackground(null);
        }
        Steps.addView(Row);
        return Row;
    }

    private int ThemeColor(int Attr) {
        TypedValue Value = new TypedValue();
        Ctx.getTheme().resolveAttribute(Attr, Value, true);
        return Value.resourceId != 0 ? ContextCompat.getColor(Ctx, Value.resourceId) : Value.data;
    }

    // Trip: a bus (click: bus tracking, Live: whose live data to show); null: walking, with
    // Transfer the warning of a change
    private View AddLegRow(LinearLayout Steps, Timetable.Trip Trip, Timetable.Trip Live, String Title, String Detail, int Transfer) {
        View Row = LayoutInflater.from(Ctx).inflate(R.layout.route_step_leg, Steps, false);
        TextView Badge = Row.findViewById(R.id.RouteStepBadge);
        ImageView WalkIcon = Row.findViewById(R.id.RouteStepWalkIcon);
        TextView TitleText = Row.findViewById(R.id.RouteStepTitle);
        if (Trip != null) {
            Badge.setVisibility(View.VISIBLE);
            StyleBadge(Badge, Trip, Live);
            Row.setOnClickListener(v -> Cb.OnTripClick(Trip));
        } else {
            WalkIcon.setVisibility(View.VISIBLE);
            if (Transfer != TRANSFER_NONE) {
                int Color = TransferColor(Transfer);
                WalkIcon.setImageResource(R.drawable.ic_route_warning);
                WalkIcon.setImageTintList(ColorStateList.valueOf(Color));
                TitleText.setTextColor(Color);
            } else {
                WalkIcon.setImageTintList(ColorStateList.valueOf(ThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)));
            }
            Row.setClickable(false);
            Row.setBackground(null);
            // Walking: a lighter line of the timeline
            Row.findViewById(R.id.RouteStepLine).setAlpha(0.5f);
        }
        TitleText.setText(Title);
        TextView DetailText = Row.findViewById(R.id.RouteStepDetail);
        if (Detail != null && !Detail.isEmpty()) {
            DetailText.setVisibility(View.VISIBLE);
            DetailText.setText(Detail);
        }
        Steps.addView(Row);
        return Row;
    }

    private String PointLabel(Place P) {
        return P.Label != null ? P.Label : "";
    }

    private String WaitSuffix(int Seconds) {
        return Seconds >= 60 ? " · " + Ctx.getString(R.string.RoutePlannerWait, Minutes(Seconds)) : "";
    }

    private void BuildSteps(LinearLayout Steps, Journey J) {
        Steps.removeAllViews();
        int StopIcon = HelperProvider.Bitmaps.MapStopSelected.ordinal();
        // The pin of a long press on the map, like on the map of the planner
        int PinIcon = HelperProvider.Bitmaps.LocationPin.ordinal();
        String GetOn = Ctx.getString(R.string.RoutePlannerBoard);
        String GetOff = Ctx.getString(R.string.RoutePlannerAlight);
        // A continuation as its runs, the second one Continued (the passenger stays on)
        List<Journey.Leg> Legs = J.DisplayLegs();
        int Count = Legs.size();

        for (int i = 0; i < Count; i++) {
            Journey.Leg L = Legs.get(i);
            Journey.Leg Prev = i > 0 ? Legs.get(i - 1) : null;
            Journey.Leg Next = i + 1 < Count ? Legs.get(i + 1) : null;

            if (L.Type == Journey.Leg.Kind.WALK) {
                if (Prev == null) {
                    // Start of the journey
                    if (L.FromStop < 0) {
                        AddStopRow(Steps, L.StartTime, NO_TIME, PointLabel(J.From), null, PinIcon, 0, 0, null);
                    } else {
                        AddStopRow(Steps, L.StartTime, NO_TIME, StopLabel(L.FromStop), null, StopIcon, 0, 0, Tt.StopId(L.FromStop));
                    }
                }

                int WalkMinutes = Math.max(1, Minutes(L.EndTime - L.StartTime));
                int Transfer = TransferKind(Legs, i);
                if (Transfer == TRANSFER_PLATFORM) {
                    AddLegRow(Steps, null, null, Ctx.getString(R.string.RoutePlannerOtherPlatform), Ctx.getString(R.string.RoutePlannerOtherPlatformDetail, StopLabel(L.ToStop), WalkMinutes), Transfer);
                } else if (Transfer == TRANSFER_OTHER_STOP) {
                    AddLegRow(Steps, null, null, Ctx.getString(R.string.RoutePlannerOtherStop), Ctx.getString(R.string.RoutePlannerOtherStopDetail, StopLabel(L.ToStop), L.Meters, WalkMinutes), Transfer);
                } else {
                    AddLegRow(Steps, null, null, Ctx.getString(R.string.RoutePlannerWalkStep, WalkMinutes, L.Meters), null, TRANSFER_NONE);
                }

                if (L.ToStop < 0) {
                    AddStopRow(Steps, L.EndTime, NO_TIME, PointLabel(J.To), null, PinIcon, 0, 0, null);
                } else if (Next == null) {
                    AddStopRow(Steps, L.EndTime, NO_TIME, StopLabel(L.ToStop), null, StopIcon, 0, 0, Tt.StopId(L.ToStop));
                }
                // Otherwise the bus after the walk shows the stop, with its departure
                continue;
            }

            Timetable.Trip Trip = L.Trip;
            int Board = Tt.StopOf(Trip, L.BoardPosition);
            int Alight = Tt.StopOf(Trip, L.AlightPosition);

            // Getting on: unless the previous bus stopped at the same platform (that row shows both)
            boolean SamePlatformAsPrevious = Prev != null && Prev.Type == Journey.Leg.Kind.RIDE && Tt.StopOf(Prev.Trip, Prev.AlightPosition) == Board;
            if (L.OnBoard) {
                AddStopRow(Steps, L.StartTime, NO_TIME, Ctx.getString(R.string.RoutePlannerOnBoardNow, StopLabel(Tt.StopOf(Trip, L.BoardPosition + 1))), null, HelperProvider.Bitmaps.MapBus.ordinal(), 0, 0, null);
            } else if (!SamePlatformAsPrevious && !L.Continued) {
                int Wait = Prev != null ? L.StartTime - Prev.EndTime : 0;
                AddStopRow(Steps, L.StartTime, NO_TIME, StopLabel(Board), GetOn + WaitSuffix(Wait), StopIcon, 0, 0, Tt.StopId(Board));
            }

            int StopCount = L.AlightPosition - L.BoardPosition;
            Timetable.Trip Live = LiveSource(L, Prev);
            StringBuilder Detail = new StringBuilder();
            Detail.append(StopCount == 1 ? Ctx.getString(R.string.RoutePlannerRideStepOne) : Ctx.getString(R.string.RoutePlannerRideStep, StopCount));
            Detail.append(" · ").append(LiveText(Live));
            if (Live.Realtime != null && Live.Realtime.PlateNumber() != null) {
                Detail.append(" · ").append(Live.Realtime.PlateNumber());
            }
            AddLegRow(Steps, Trip, Live, Trip.Headsign, Detail.toString(), TRANSFER_NONE);

            // Getting off; the bus going on as another run: stay on; a change on the same
            // platform: arrival and departure in one row
            boolean SamePlatformAsNext = Next != null && Next.Type == Journey.Leg.Kind.RIDE && Tt.StopOf(Next.Trip, Next.BoardPosition) == Alight;
            if (Next != null && Next.Continued) {
                String Role = Ctx.getString(R.string.RoutePlannerStayOn, Next.Trip.LineName, Next.Trip.Headsign) + WaitSuffix(Next.StartTime - L.EndTime);
                AddStopRow(Steps, L.EndTime, Next.StartTime, StopLabel(Alight), Role, HelperProvider.Bitmaps.MapBus.ordinal(), 0, 0, null);
            } else if (SamePlatformAsNext) {
                String Role = Ctx.getString(R.string.RoutePlannerChangeHere, Clock(L.EndTime), Clock(Next.StartTime)) + WaitSuffix(Next.StartTime - L.EndTime);
                AddStopRow(Steps, L.EndTime, Next.StartTime, StopLabel(Alight), Role, StopIcon, 0, 0, Tt.StopId(Alight));
            } else {
                AddStopRow(Steps, L.EndTime, NO_TIME, StopLabel(Alight), GetOff, StopIcon, 0, 0, Tt.StopId(Alight));
            }
        }
    }
}
