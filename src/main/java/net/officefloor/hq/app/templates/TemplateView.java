package net.officefloor.hq.app.templates;

import java.math.RoundingMode;

/** A claim template as the screen sees it; the amount has two decimals. */
public record TemplateView(String name, String amount, String note) {

    static TemplateView of(ClaimTemplate t) {
        return new TemplateView(t.getName(), t.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                t.getNote());
    }
}
