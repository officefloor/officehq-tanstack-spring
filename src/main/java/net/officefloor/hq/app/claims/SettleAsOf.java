package net.officefloor.hq.app.claims;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import net.officefloor.hq.app.asof.AsOfService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * A settle as of a date: the claim's due as it stood at the end of that day, worked out as the
 * as-of view does ({@link AsOfService}) on a transaction of its own that is always rolled back.
 */
@Service
public class SettleAsOf {

    /** What the claim was at the end of the day: absent when it did not exist then. */
    public record Then(LocalDate on, BigDecimal due) {
    }

    private final AsOfService asOf;
    private final SheetService sheets;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final Dues dues;
    private final EntityManager entityManager;
    private final TransactionTemplate rolledBack;

    public SettleAsOf(AsOfService asOf, SheetService sheets, ClaimRepository claims, PersonRepository people,
            Dues dues, EntityManager entityManager, PlatformTransactionManager transactionManager) {
        this.asOf = asOf;
        this.sheets = sheets;
        this.claims = claims;
        this.people = people;
        this.dues = dues;
        this.entityManager = entityManager;
        this.rolledBack = new TransactionTemplate(transactionManager);
        this.rolledBack.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * The claim's due at the end of {@code onText}. Not a date: 400; a date after the sheet's today,
     * or a claim that did not exist then: 409.
     */
    public Then dueOn(String sheetId, long claimId, String onText) {
        LocalDate on;
        try {
            on = LocalDate.parse(onText.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + onText);
        }
        if (on.isAfter(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim cannot be settled as of a day after today");
        }
        if (!asOf.hasStateOn(sheetId, on)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the claim did not exist on " + on);
        }
        Optional<Then> then = rolledBack.execute(tx -> {
            tx.setRollbackOnly();
            asOf.putBack(sheetId, on);
            entityManager.clear();
            Optional<Claim> claim = claims.findByIdAndSheetId(claimId, sheetId);
            if (claim.isEmpty()) {
                return Optional.<Then>empty();
            }
            Person person = people.findByIdAndSheetId(claim.get().getPersonId(), sheetId).orElse(null);
            return Optional.of(new Then(on, dues.shown(sheetId, person, claim.get(), on)));
        });
        return then.orElseThrow(
                () -> new ResponseStatusException(HttpStatus.CONFLICT, "the claim did not exist on " + on));
    }
}
