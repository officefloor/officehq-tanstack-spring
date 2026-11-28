package net.officefloor.hq.app.audit;

import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.settings.SettingService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Writes each sheet change to the audit file only after its transaction commits, so a change that
 * is refused — by any rule, including one enforced by the store at flush or commit — writes nothing.
 * The line is worked out when the change is made: a change made by a user acting in a steward's
 * delegated role (on the sheet's today) ends with {@code for=<the steward who delegated>}, unless the
 * line only reports figures.
 */
@Component
public class SheetChangeAuditor {

    private final Audit audit;
    private final SettingService settings;

    public SheetChangeAuditor(Audit audit, SettingService settings) {
        this.audit = audit;
        this.settings = settings;
    }

    @EventListener
    public void on(SheetChange change) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return; // as an after-commit listener: no transaction, no line
        String line = change.line();
        if (!change.reportsFigures()) {
            line += settings.delegatorOf(change.sheetId(), change.user()).map(by -> " for=" + by).orElse("");
        }
        String entry = line;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                audit.record(entry);
            }
        });
    }
}
