package net.officefloor.hq.app.sheet;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates a new, empty sheet in a transaction of its own, so that losing a race with another user
 * loading the same new id at the same moment does not spoil the caller's transaction.
 */
@Component
class SheetCreator {

    private final SheetRepository sheets;

    SheetCreator(SheetRepository sheets) {
        this.sheets = sheets;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void create(String id, String user) {
        // The only read of the real clock: a new sheet's today starts as the real date.
        sheets.saveAndFlush(new Sheet(id, user, Instant.now(), LocalDate.now()));
    }
}
