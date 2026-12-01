package net.officefloor.hq.app.rates;

/**
 * A grade's rate as the screen sees it; the percent always with two decimals, the from-date as
 * yyyy-MM-dd (null when it applies from the beginning of time).
 */
public record RateView(String grade, String rate, String from) {

    static RateView of(Rate rate) {
        return new RateView(rate.getGrade(), rate.getRate().toPlainString(),
                rate.getFrom() == null ? null : rate.getFrom().toString());
    }
}
