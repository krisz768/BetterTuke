package hu.krisz768.bettertuke.RoutePlannerFragment;

import java.io.Serializable;

// What the route planner shows: the places and the time. MainActivity keeps it while the planner
// is open and puts a copy in the back stack, so going back from a bus / stop opened from the
// planner brings the same search back.
public class RoutePlannerState implements Serializable {
    private PlannerPlace From;
    private PlannerPlace To;
    // false: leave at the time, true: arrive by the time
    private boolean ArriveBy;
    // yyyyMMdd and HH:mm; null: now
    private String Date;
    private String Time;
    // Journey.Ref of the option the user has chosen (or an opened link brought, r), null: not
    // chosen yet (the default one). The planner keeps it while the search stays the same
    // (docs/links.md of the web project).
    private String SelectedRef;

    public RoutePlannerState(PlannerPlace From, PlannerPlace To) {
        this.From = From;
        this.To = To;
    }

    public RoutePlannerState Copy() {
        RoutePlannerState Ret = new RoutePlannerState(From, To);
        Ret.ArriveBy = ArriveBy;
        Ret.Date = Date;
        Ret.Time = Time;
        Ret.SelectedRef = SelectedRef;
        return Ret;
    }

    public PlannerPlace getFrom() {
        return From;
    }

    public void setFrom(PlannerPlace from) {
        From = from;
        SelectedRef = null;
    }

    public PlannerPlace getTo() {
        return To;
    }

    public void setTo(PlannerPlace to) {
        To = to;
        SelectedRef = null;
    }

    // Same place with a new name (e.g. the address of a map point): the results stay
    public void RelabelFrom(PlannerPlace from) {
        From = from;
    }

    public void RelabelTo(PlannerPlace to) {
        To = to;
    }

    public void Swap() {
        PlannerPlace Old = From;
        From = To;
        // A bus can only be the start
        To = Old != null && Old.getType() == PlannerPlace.Kind.Bus ? null : Old;
        SelectedRef = null;
    }

    public boolean isArriveBy() {
        return ArriveBy;
    }

    public String getDate() {
        return Date;
    }

    public String getTime() {
        return Time;
    }

    // Date / Time null: now (only for leaving)
    public void setTime(boolean arriveBy, String date, String time) {
        ArriveBy = arriveBy;
        Date = date;
        Time = time;
        SelectedRef = null;
    }

    public boolean IsNow() {
        return Time == null;
    }

    public String getSelectedRef() {
        return SelectedRef;
    }

    public void setSelectedRef(String selectedRef) {
        SelectedRef = selectedRef;
    }
}
