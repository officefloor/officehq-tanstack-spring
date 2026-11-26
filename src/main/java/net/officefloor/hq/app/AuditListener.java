package net.officefloor.hq.app;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Writes each {@link AuditEvent} to the audit file once the change it records has committed. */
@Component
public class AuditListener {

    private final Audit audit;

    public AuditListener(Audit audit) {
        this.audit = audit;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(AuditEvent event) {
        audit.record(event.line());
    }
}
