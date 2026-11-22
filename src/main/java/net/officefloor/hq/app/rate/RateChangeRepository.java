package net.officefloor.hq.app.rate;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RateChangeRepository extends JpaRepository<RateChange, Long> {

    /** The sheet's rate changes, in the order they were made. */
    List<RateChange> findBySheetIdOrderByIdAsc(String sheetId);

    /** The next mark in the order claims are added and forward-only rates are saved. */
    @Query(value = "select next value for claim_added_seq", nativeQuery = true)
    long nextAddedSeq();
}
