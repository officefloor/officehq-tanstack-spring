package net.officefloor.hq.app.template;

import java.math.BigDecimal;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sheet's claim templates: a claim added from one takes its amount and note at that moment. */
@Service
public class ClaimTemplateService {

    private final ClaimTemplateRepository templates;
    private final SheetService sheets;
    private final Audit audit;

    public ClaimTemplateService(ClaimTemplateRepository templates, SheetService sheets, Audit audit) {
        this.templates = templates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's claim templates, by name. */
    @Transactional(readOnly = true)
    public List<ClaimTemplate> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return templates.findBySheetIdOrderByNameAsc(sheet);
    }

    /**
     * Saves the template (its name with surrounding spaces removed), replacing one of that name,
     * writing TEMPLATE_SAVED. A blank name, or an amount the claim form refuses (negative — a
     * template corrects nothing — or more than two decimals), is refused.
     */
    @Transactional
    public ClaimTemplate save(String sheet, String user, String name, BigDecimal amount, String note) {
        sheets.today(sheet); // refuses an unknown sheet
        String n = name == null ? "" : name.strip();
        if (n.isEmpty()) {
            throw new ClaimTemplateRefusedException("A template needs a name");
        }
        if (amount == null || amount.signum() < 0 || Math.max(amount.stripTrailingZeros().scale(), 0) > 2) {
            throw new ClaimTemplateRefusedException("A template's amount is 0 or more, with up to two decimals");
        }
        String t = note == null ? "" : note;
        ClaimTemplate saved = templates.findBySheetIdAndName(sheet, n)
                .map(existing -> {
                    existing.update(amount, t);
                    return existing;
                })
                .orElseGet(() -> new ClaimTemplate(sheet, n, amount, t));
        saved = templates.saveAndFlush(saved);
        audit.recordOnCommit("TEMPLATE_SAVED sheet=" + sheet + " by=" + user.strip() + " name=" + n
                + " amount=" + saved.getAmount().toPlainString() + " note=" + t);
        return saved;
    }

    /** The sheet's template of that name; refused when there is none. */
    @Transactional(readOnly = true)
    public ClaimTemplate require(String sheet, String name) {
        String n = name == null ? "" : name.strip();
        return templates.findBySheetIdAndName(sheet, n)
                .orElseThrow(() -> new ClaimTemplateRefusedException("No template " + n + " on this sheet"));
    }
}
