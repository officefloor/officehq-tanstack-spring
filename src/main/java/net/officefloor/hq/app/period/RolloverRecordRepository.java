package net.officefloor.hq.app.period;

import org.springframework.data.jpa.repository.JpaRepository;

/** The last rollover of each sheet, by sheet id. */
public interface RolloverRecordRepository extends JpaRepository<RolloverRecord, String> {}
