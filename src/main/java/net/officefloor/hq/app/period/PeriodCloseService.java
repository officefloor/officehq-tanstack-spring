package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.Role;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Closes a period, fixing its due-total at that moment. */
@Service
public class PeriodCloseService {

    private final PeriodService periods;
    private final PeriodRepository repository;
    private final DueService dues;
    private final SheetService sheets;
    private final AccessService access;
    private final Audit audit;

    public PeriodCloseService(PeriodService periods, PeriodRepository repository, DueService dues,
            SheetService sheets, AccessService access, Audit audit) {
        this.access = access;
        this.periods = periods;
        this.repository = repository;
        this.dues = dues;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** Closes the period, fixing its due-total; refused when it is already closed. Writes PERIOD_CLOSED. */
    @Transactional
    public Period close(String sheet, String user, String name) {
        sheets.lock(sheet);
        Period period = periods.require(sheet, name);
        if (period.isClosed()) {
            throw new PeriodRefusedException("The period " + name + " is already closed");
        }
        BigDecimal total = dues.dues(sheet).periods().getOrDefault(name, BigDecimal.ZERO).setScale(2);
        period.close(total);
        repository.flush();
        audit.recordOnCommit("PERIOD_CLOSED sheet=" + sheet + " by=" + user.strip() + " period=" + name
                + " total=" + total.toPlainString());
        return period;
    }

    /**
     * Reopens a closed period, making its due-total live again; refused when the user is not a
     * steward or the period is not closed. Writes PERIOD_REOPENED.
     */
    @Transactional
    public Period reopen(String sheet, String user, String name) {
        sheets.lock(sheet);
        Period period = periods.require(sheet, name);
        if (access.roleOf(sheet, user) != Role.steward) {
            throw new PeriodRefusedException("Only a steward can reopen the period " + name);
        }
        if (!period.isClosed()) {
            throw new PeriodRefusedException("The period " + name + " is not closed");
        }
        period.reopen();
        repository.flush();
        audit.recordOnCommit("PERIOD_REOPENED sheet=" + sheet + " by=" + user.strip() + " period=" + name);
        return period;
    }
}
