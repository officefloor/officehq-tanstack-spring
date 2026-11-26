package net.officefloor.hq.app.rate;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateVersionRepository extends JpaRepository<RateVersion, Long> {

    /** The rate's older versions, oldest first. */
    List<RateVersion> findByRateIdOrderByVersionAsc(Long rateId);

    /** The rate's older versions, newest first. */
    List<RateVersion> findByRateIdOrderByVersionDesc(Long rateId);
}
