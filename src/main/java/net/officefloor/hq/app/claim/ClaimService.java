package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimService {

    /** Each person's claimed and the sheet's claimed-total. */
    public record Summary(Map<Long, BigDecimal> claimed, BigDecimal total) {
    }

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets) {
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
    }

    /** The sheet's claims, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        return claims.findBySheetIdOrderByIdDesc(sheet);
    }

    /** Each person's claimed (sum of their claims' amounts) and everyone's claimed added up. */
    @Transactional(readOnly = true)
    public Summary summary(String sheet) {
        sheets.today(sheet);
        Map<Long, BigDecimal> claimed = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Object[] row : claims.claimedByPerson(sheet)) {
            BigDecimal sum = ((BigDecimal) row[1]).setScale(2);
            claimed.put((Long) row[0], sum);
            total = total.add(sum);
        }
        return new Summary(claimed, total);
    }

    /** Adds a claim to the person; a missing date takes the sheet's today. */
    @Transactional
    public Claim add(String sheet, Long personId, BigDecimal amount, LocalDate date, String note) {
        requirePerson(sheet, personId);
        LocalDate on = date != null ? date : sheets.today(sheet);
        return claims.save(new Claim(sheet, personId, amount, on, note));
    }

    /** Changes a claim's amount, date and note; a missing date takes the sheet's today. */
    @Transactional
    public Claim update(String sheet, Long personId, Long id, BigDecimal amount, LocalDate date, String note) {
        Claim claim = claims.findByIdAndSheetIdAndPersonId(id, sheet, personId)
                .orElseThrow(() -> new ClaimNotFoundException(sheet, personId, id));
        LocalDate on = date != null ? date : sheets.today(sheet);
        claim.update(amount, on, note);
        return claim;
    }

    private void requirePerson(String sheet, Long personId) {
        if (people.findByIdAndSheetId(personId, sheet).isEmpty()) {
            throw new PersonNotFoundException(sheet, personId);
        }
    }
}
