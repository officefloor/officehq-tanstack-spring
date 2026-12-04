package net.officefloor.hq.app.plans;

/** A change of a plan's amount as the screen sees it: yyyy-MM-dd date and two-decimal amount. */
public record PlanChangeView(String date, String amount) {
}
