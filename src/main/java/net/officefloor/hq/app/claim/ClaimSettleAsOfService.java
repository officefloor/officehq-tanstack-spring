package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.locks.ReentrantLock;
import net.officefloor.hq.app.history.SheetHistory;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Settling a claim as of a date on or before the sheet's today. The frozen figure is the claim's due
 * as it stood at the end of the date, worked out in a transaction of its own that puts the sheet back
 * as of the date (see {@link SheetHistory}, as the as-of view does) and is then rolled back; the
 * claim is then settled with it.
 */
@Service
public class ClaimSettleAsOfService {

    private final ClaimService claimService;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetHistory history;
    private final SheetService sheets;
    private final TransactionTemplate rolledBack;

    public ClaimSettleAsOfService(ClaimService claimService, ClaimRepository claims, PersonRepository people,
            SheetHistory history, SheetService sheets, PlatformTransactionManager transactions) {
        this.claimService = claimService;
        this.claims = claims;
        this.people = people;
        this.history = history;
        this.sheets = sheets;
        this.rolledBack = new TransactionTemplate(transactions);
        this.rolledBack.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Holds the due worked out as of the date (null for n/a). */
    private record Due(BigDecimal value) {
    }

    /**
     * Settle the claim as of {@code on}: a date after the sheet's today is refused (400), a claim that
     * did not exist at the end of that date (409); otherwise it is settled as an ordinary settle would,
     * its due frozen at the figure as of the date.
     */
    public Claim settle(String sheetId, String user, long id, LocalDate on) {
        LocalDate today = sheets.today(sheetId, user);
        if (on.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A claim can be settled as of a date on or before the sheet's today (" + today + ").");
        }
        claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such claim"));
        ReentrantLock lock = history.lockFor(sheetId);
        lock.lock();
        Due due;
        try {
            due = rolledBack.execute(status -> {
                status.setRollbackOnly();
                SheetHistory.AsOf asOf = history.restore(sheetId, on);
                if (!asOf.claims().contains(id)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "The claim did not exist on " + on + ".");
                }
                Claim then = claims.findByIdAndSheetId(id, sheetId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                                "The claim did not exist on " + on + "."));
                Person person = people.findByIdAndSheetId(then.getPersonId(), sheetId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                                "The claim's person was not on the sheet on " + on + "."));
                return new Due(claimService.shown(sheetId, user, person, then));
            });
        } finally {
            lock.unlock();
        }
        return claimService.settleAsOf(sheetId, user, id, on, due.value());
    }
}
