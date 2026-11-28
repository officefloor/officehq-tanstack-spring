package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.rates.RateRepository;
import net.officefloor.hq.app.settings.Setting;
import net.officefloor.hq.app.settings.SettingRepository;
import org.springframework.stereotype.Component;

/** The figure a claim shows and totals, worked out from the claim, its person and the sheet's rates. */
@Component
public class ClaimFigures {

    private final RateRepository rates;
    private final SettingRepository settings;

    public ClaimFigures(RateRepository rates, SettingRepository settings) {
        this.rates = rates;
        this.settings = settings;
    }

    /** The sheet's floor: the least live due a claim has (1.00 until set). */
    public BigDecimal floor(String sheetId) {
        String v = settings.findById(new Setting.Key(sheetId, Setting.FLOOR)).map(Setting::getValue).orElse(null);
        return new BigDecimal(v == null ? Setting.DEFAULT_FLOOR : v);
    }

    /** Whether the claim counts in the live totals (claimed, due-totals, the sheet's totals, a period's total): an OPEN or
     *  SETTLED claim, except an OPEN one of a person on hold. */
    public static boolean countsLive(Person person, Claim claim) {
        if (!claim.getStatus().counts()) return false;
        return !(person.isHeld() && claim.getStatus() == ClaimStatus.OPEN);
    }

    /** The due fixed when the claim was settled; otherwise the figure its person's latest statement bound it to;
     *  otherwise its live due, raised to the sheet's floor. Null when that figure is n/a. */
    public BigDecimal figureOf(String sheetId, Person person, Claim claim) {
        if (claim.getSettledDue() != null) return claim.getSettledDue();
        if (claim.isStated()) return claim.getStatedDue();
        return dueOn(sheetId, person, claim);
    }

    /** The claim's live due: its amount at the person's grade's rate in force on the claim's date, rounded half to even,
     *  and at least the sheet's floor; null when no rate of the grade applies on that date. */
    private BigDecimal dueOn(String sheetId, Person person, Claim claim) {
        BigDecimal amount = claim.getAmount();
        return rates.inForce(sheetId, person.getGrade(), claim.getDate())
                .map(r -> amount.multiply(r.getRate()).movePointLeft(2).setScale(2, RoundingMode.HALF_EVEN))
                .map(due -> due.max(floor(sheetId)))
                .orElse(null);
    }
}
