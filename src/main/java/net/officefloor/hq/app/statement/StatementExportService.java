package net.officefloor.hq.app.statement;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A person's statement export: a header line {@code number,date,amount,figure,status}, then one line
 * per claim of theirs bound by their last statement, oldest first (the reverse of the claim list),
 * with the figure as the claim shows it ("n/a" where unknown). A value holding a comma, a quote or a
 * line break is wrapped in double quotes with inner quotes doubled; every line ends with a line feed.
 */
@Service
public class StatementExportService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final DueService dues;
    private final SheetService sheets;

    public StatementExportService(ClaimRepository claims, PersonRepository people, DueService dues,
            SheetService sheets) {
        this.claims = claims;
        this.people = people;
        this.dues = dues;
        this.sheets = sheets;
    }

    @Transactional(readOnly = true)
    public String csv(String sheet, Long personId) {
        sheets.today(sheet); // refuses an unknown sheet
        people.findByIdAndSheetId(personId, sheet).orElseThrow(() -> new PersonNotFoundException(sheet, personId));
        Map<Long, BigDecimal> figures = dues.dues(sheet).claims();
        List<Claim> mine = new ArrayList<>(claims.listNewestFirst(sheet).stream()
                .filter(c -> personId.equals(c.getPersonId()) && c.isStated())
                .toList());
        Collections.reverse(mine);
        StringBuilder out = new StringBuilder("number,date,amount,figure,status\n");
        for (Claim c : mine) {
            BigDecimal figure = figures.get(c.getId());
            out.append(field(c.getNumber() == null ? "" : c.getNumber())).append(',')
                    .append(c.getDate()).append(',')
                    .append(c.getAmount().setScale(2).toPlainString()).append(',')
                    .append(figure == null ? "n/a" : figure.setScale(2).toPlainString()).append(',')
                    .append(c.getStatus().name()).append('\n');
        }
        return out.toString();
    }

    static String field(String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }
}
