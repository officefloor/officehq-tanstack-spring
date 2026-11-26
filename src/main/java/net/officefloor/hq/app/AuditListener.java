package net.officefloor.hq.app;

import java.util.Arrays;
import java.util.Set;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Writes each {@link AuditEvent} to the audit file once the change it records has committed. A line
 * of a change made by a user acting as a steward through a delegation ends with
 * {@code for=<the steward who delegated>}, decided when the change is made; the lines that only
 * report figures (ROLLUP, TOTALS, ALERT) do not. A SNAPSHOT line, written by the user's change of
 * the sheet's today, is marked like the change itself.
 */
@Component
public class AuditListener {

    /** The lines that only report figures, never marked as made for a steward. */
    private static final Set<String> FIGURES_ONLY = Set.of("ROLLUP", "TOTALS", "ALERT");

    private final Audit audit;
    private final AccessService access;

    public AuditListener(Audit audit, AccessService access) {
        this.audit = audit;
        this.access = access;
    }

    @EventListener
    public void on(AuditEvent event) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return; // as a transactional listener: only a change made in a transaction is written
        }
        AuditEvent line = event;
        if (!FIGURES_ONLY.contains(event.event())) {
            String steward = access.actingFor(event.sheet(), event.by());
            if (steward != null) {
                String[] fields = Arrays.copyOf(event.fields(), event.fields().length + 1);
                fields[fields.length - 1] = "for=" + steward;
                line = new AuditEvent(event.event(), event.sheet(), event.by(), fields);
            }
        }
        String text = line.line();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                audit.record(text);
            }
        });
    }
}
