package net.officefloor.hq.app.period;

import java.math.BigDecimal;
import net.officefloor.hq.app.Audit;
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
    private final Audit audit;

    public PeriodCloseService(PeriodService periods, PeriodRepository repository, DueService dues,
            SheetService sheets, Audit audit) {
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
}
