package net.officefloor.hq.app.plans;

/**
 * A plan as the screen sees it: two-decimal amount, yyyy-MM-dd dates, every N days or (monthly) the
 * day of the month, the other null, and how many claims it made.
 */
public record PlanView(long id, long personId, String amount, String start, Integer every, Integer day, String end, long generated) {
}
