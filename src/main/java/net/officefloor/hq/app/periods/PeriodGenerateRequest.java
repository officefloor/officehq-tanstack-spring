package net.officefloor.hq.app.periods;

/** The generate form: a from- and to-date (yyyy-MM-dd; blank from: the sheet's today). */
public record PeriodGenerateRequest(String from, String to) {
}
