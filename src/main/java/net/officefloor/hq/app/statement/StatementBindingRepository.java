package net.officefloor.hq.app.statement;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatementBindingRepository extends JpaRepository<StatementBinding, Long> {

    /** The person's last binding made while the sheet's today was on or before the date, if any. */
    Optional<StatementBinding> findFirstBySheetIdAndPersonIdAndRecordedOnLessThanEqualOrderByIdDesc(
            String sheetId, Long personId, LocalDate date);

    /** Every binding of the person's claims. */
    List<StatementBinding> findBySheetIdAndPersonId(String sheetId, Long personId);
}
