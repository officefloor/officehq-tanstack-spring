package net.officefloor.hq.app.plans;

/**
 * A plan as the screen sees it: two-decimal amount, yyyy-MM-dd dates, every N days or (monthly) the
 * day of the month, the other null, how many claims it made, and its next (up to five) plan dates
 * after the sheet's today (dates inside a pause left out), comma and space separated, and whether
 * it is paused now, and the changes of its amount, oldest first.
 */
public record PlanView(long id, long personId, String amount, String start, Integer every, Integer day, String end, long generated, String nextDates, boolean paused, java.util.List<PlanChangeView> changes) {
}
