package net.officefloor.hq.app.rates;

/** A grade's rate as the screen sees it; the percent always with two decimals. */
public record RateView(String grade, String rate) {

    static RateView of(Rate rate) {
        return new RateView(rate.getGrade(), rate.getRate().toPlainString());
    }
}
