package net.officefloor.hq.app.rates;

/**
 * A grade's rate as the screen sees it; the percent always with two decimals, the from-date as
 * yyyy-MM-dd (null when it applies from the beginning of time), the to-date likewise (null: none), and
 * how many versions it has (the newest, shown, being in force).
 */
public record RateView(String grade, String rate, String from, String to, int versions, Long forwardAfter) {

    public RateView(String grade, String rate, String from, String to, int versions) {
        this(grade, rate, from, to, versions, null);
    }

    static RateView of(Rate rate) {
        return new RateView(rate.getGrade(), rate.getRate().toPlainString(),
                rate.getFrom() == null ? null : rate.getFrom().toString(),
                rate.getTo() == null ? null : rate.getTo().toString(),
                rate.getVersions(), rate.getForwardAfter());
    }
}
