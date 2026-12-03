package net.officefloor.hq.app.rates;

/** The rate import box: lines of grade,rate,from,to (from and to may be absent or blank). */
public record RateImportRequest(String text) {
}
