package net.officefloor.hq.app.statement;

import java.time.LocalDate;
import net.officefloor.hq.app.history.SheetHistory;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Statements taken as of a date on or before the sheet's today. The figures are worked out in a
 * transaction of their own that puts the sheet back as it stood at the end of the date (see
 * {@link SheetHistory}) and is then rolled back; the statement is then taken with them.
 */
@Service
public class StatementAsOfService {

    private final StatementService statements;
    private final SheetHistory history;
    private final SheetService sheets;
    private final TransactionTemplate rolledBack;

    public StatementAsOfService(StatementService statements, SheetHistory history, SheetService sheets,
            PlatformTransactionManager transactions) {
        this.statements = statements;
        this.history = history;
        this.sheets = sheets;
        this.rolledBack = new TransactionTemplate(transactions);
        this.rolledBack.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Take a statement for the person as of the date; a date after the sheet's today is refused (400). */
    public Statement take(String sheetId, String user, long personId, LocalDate asOf) {
        LocalDate today = sheets.today(sheetId, user);
        if (asOf.isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A statement can be taken as of a date on or before the sheet's today (" + today + ").");
        }
        StatementService.Figures figures = rolledBack.execute(status -> {
            status.setRollbackOnly();
            return statements.figuresAsOf(sheetId, user, personId, history.restore(sheetId, asOf));
        });
        return statements.takeAsOf(sheetId, user, personId, asOf, figures);
    }
}
