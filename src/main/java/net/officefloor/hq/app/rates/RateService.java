package net.officefloor.hq.app.rates;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.people.Grade;
import net.officefloor.hq.app.rollup.Rollup;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RateService {

    private final RateRepository rates;
    private final net.officefloor.hq.app.people.SheetGradeRepository sheetGrades;
    private final SheetService sheets;
    private final Rollup rollup;
    private final ApplicationEventPublisher events;
    private final RateChain chain;
    private final RateVersionRepository versions;
    private final net.officefloor.hq.app.claims.ClaimRepository claims;

    public RateService(net.officefloor.hq.app.people.SheetGradeRepository sheetGrades, RateRepository rates, SheetService sheets, Rollup rollup, ApplicationEventPublisher events, RateChain chain,
                       RateVersionRepository versions, net.officefloor.hq.app.claims.ClaimRepository claims) {
        this.claims = claims;
        this.versions = versions;
        this.chain = chain;
        this.rates = rates;
        this.sheetGrades = sheetGrades;
        this.sheets = sheets;
        this.rollup = rollup;
        this.events = events;
    }

    /** The sheet's rates, by grade and then from-date (one with no from-date first); a grade without one has no rate. */
    @Transactional(readOnly = true)
    public List<Rate> list(String sheetId) {
        return rates.findBySheetIdOrderByGradeAsc(sheetId).stream()
                .sorted(Comparator.comparing(Rate::getGrade)
                        .thenComparing(Rate::getFrom, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }

    /** Refused (422, nothing written) unless {@code grade} is one of the sheet's grades. */
    public void requireGrade(String sheetId, Grade grade) {
        if (!net.officefloor.hq.app.people.GradeService.isGradeOf(sheetGrades, sheetId, grade)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "no such grade on the sheet");
        }
    }

    /** The sheet, then the ancestors whose rates it falls back on, nearest first. */
    @Transactional(readOnly = true)
    public List<String> chain(String sheetId) {
        return chain.chain(sheetId);
    }

    /** Set the rate for a grade from a from-date (null: from the beginning) through a
     *  to-date (null: until the next one; before the from-date is refused); one already set for that grade and
     *  from-date is kept as an older version and the new value becomes its newest version, the one in force. */
    @Transactional
    public Rate set(String sheetId, String user, Grade grade, LocalDate from, LocalDate to, BigDecimal rate) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "to-date before from-date");
        }
        requireGrade(sheetId, grade);
        sheets.load(sheetId, user);
        Rollup.Snapshot before = rollup.snapshot(sheetId);
        Rate r = (from == null
                ? rates.findBySheetIdAndGradeAndFromDateIsNull(sheetId, grade)
                : rates.findBySheetIdAndGradeAndFromDate(sheetId, grade, from))
                .orElse(null);
        if (r == null) {
            r = new Rate(sheetId, grade, from, rate);
        } else {
            versions.save(RateVersion.of(r));
            r.nextVersion();
        }
        r.setRate(rate);
        r.setTo(to);
        // saved with a from-date on or after the sheet's today: forward-only, applying only to claims added after it
        // (one saved forward-only again keeps the place it was first saved at, so no claim on the sheet loses it)
        if (from != null && !from.isBefore(sheets.today(sheetId))) {
            if (r.getForwardSeq() == null) r.setForwardSeq(claims.nextAddedSeq());
        } else {
            r.setForwardSeq(null);
        }
        Rate saved = rates.saveAndFlush(r);
        events.publishEvent(RateChanged.set(user, saved));
        rollup.audit(sheetId, user, before);
        return saved;
    }
}
