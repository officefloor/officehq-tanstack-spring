package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import net.officefloor.hq.app.history.SheetHistoryService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * A claim's due as it stood at the end of a past day, as the as-of view works it out: the sheet is put
 * in the store as it stood then (see {@link SheetHistoryService#showAsOf}), in a transaction of its own
 * that is always rolled back, and the claim's due is worked out from it exactly as it is for the sheet now.
 */
@Service
public class ClaimAsOfService {

    /** The claim's due on the day (null: n/a, no figure). */
    public record DueOn(LocalDate on, BigDecimal due) {
    }

    private final SheetHistoryService history;
    private final SheetService sheets;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RollupService rollup;
    private final TransactionTemplate transactions;

    public ClaimAsOfService(SheetHistoryService history, SheetService sheets, ClaimRepository claims,
            PersonRepository people, RollupService rollup, PlatformTransactionManager transactionManager) {
        this.history = history;
        this.sheets = sheets;
        this.claims = claims;
        this.people = people;
        this.rollup = rollup;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * The claim's due as it stood at the end of the day. Refused (422) for a day after the sheet's today,
     * and (409) when the claim did not exist then. Must be called outside any transaction of the caller's.
     */
    public DueOn dueOn(String sheetId, long claimId, LocalDate day) {
        LocalDate today = sheets.today(sheetId);
        if (day.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "A claim cannot be settled as of a date after the sheet's today");
        }
        claims.findByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        BigDecimal[] due = new BigDecimal[1];
        transactions.executeWithoutResult(status -> {
            status.setRollbackOnly();
            history.showAsOf(sheetId, day, false);
            Claim then = claims.findByIdAndSheetId(claimId, sheetId).orElseThrow(ClaimAsOfService::notThen);
            Person person = people.findByIdAndSheetId(then.getPersonId(), sheetId)
                    .orElseThrow(ClaimAsOfService::notThen);
            due[0] = rollup.due(sheetId, person, then);
        });
        return new DueOn(day, due[0]);
    }

    private static ResponseStatusException notThen() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "The claim did not exist on that date");
    }
}
