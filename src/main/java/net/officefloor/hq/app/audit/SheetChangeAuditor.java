package net.officefloor.hq.app.audit;

import net.officefloor.hq.app.Audit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Writes each sheet change to the audit file only after its transaction commits, so a change that
 * is refused — by any rule, including one enforced by the store at flush or commit — writes nothing.
 */
@Component
public class SheetChangeAuditor {

    private final Audit audit;

    public SheetChangeAuditor(Audit audit) {
        this.audit = audit;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(SheetChange change) {
        audit.record(change.line());
    }
}
