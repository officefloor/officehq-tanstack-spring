package net.officefloor.hq.app.plans;

/** A plan as the screen sees it: two-decimal amount, yyyy-MM-dd dates, and how many claims it made. */
public record PlanView(long id, long personId, String amount, String start, int every, String end, long generated) {
}
