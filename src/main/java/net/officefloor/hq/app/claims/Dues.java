package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.rates.RateRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.stereotype.Component;

/** The figures claims and people show: each claim's due and a person's due-total. */
@Component
public class Dues {

    private final RateRepository rates;
    private final SheetRepository sheets;

    public Dues(RateRepository rates, SheetRepository sheets) {
        this.rates = rates;
        this.sheets = sheets;
    }

    /** The sheet's floor: no live due is below it (1.00 for a sheet not yet stored). */
    private BigDecimal floor(String sheetId) {
        return sheets.findById(sheetId).map(Sheet::getFloor).orElse(new BigDecimal("1.00"));
    }

    /**
     * The claim's live due: its amount at the rate of its person's grade in force on the claim's
     * date (a percent), rounded half to even to two decimals, and at least the sheet's floor; null
     * (n/a) when no rate applies then.
     */
    public BigDecimal live(String sheetId, Person person, Claim claim) {
        return rates.findInForce(sheetId, person.getGrade(), claim.getDate())
                .map(rate -> claim.getAmount().multiply(rate.getRate())
                        .divide(BigDecimal.valueOf(100))
                        .setScale(2, RoundingMode.HALF_EVEN))
                .map(due -> due.max(floor(sheetId)))
                .orElse(null);
    }

    /**
     * The figure the claim shows: a settled claim's fixed due; else the figure its person's last
     * statement bound it to; else its live due. Null is n/a.
     */
    public BigDecimal figure(String sheetId, Person person, Claim claim) {
        if (claim.getStatus() == ClaimStatus.SETTLED && claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isStated()) {
            return claim.getStatedDue();
        }
        return live(sheetId, person, claim);
    }

    /** Whether the claim keeps a figure of its own, whatever the rates do. */
    private static boolean keepsFigure(Claim claim) {
        return (claim.getStatus() == ClaimStatus.SETTLED && claim.getSettledDue() != null)
                || (claim.isStated() && claim.getStatedDue() != null);
    }

    /**
     * The person's due-total: the sum of the figures of their claims that count (n/a ones add
     * nothing), 0.00 with none. Null (n/a) when their grade has no rate on the sheet's today —
     * unless a claim that counts keeps a figure of its own.
     */
    public BigDecimal total(String sheetId, Person person, List<Claim> theirs, java.time.LocalDate today) {
        List<Claim> counting = theirs.stream().filter(Claim::counts).toList();
        boolean rateToday = rates.findInForce(sheetId, person.getGrade(), today).isPresent();
        if (!rateToday && counting.stream().noneMatch(Dues::keepsFigure)) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        for (Claim claim : counting) {
            BigDecimal figure = figure(sheetId, person, claim);
            if (figure != null) {
                sum = sum.add(figure);
            }
        }
        return sum;
    }
}
