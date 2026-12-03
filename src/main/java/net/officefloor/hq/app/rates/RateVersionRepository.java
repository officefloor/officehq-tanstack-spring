package net.officefloor.hq.app.rates;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateVersionRepository extends JpaRepository<RateVersion, Long> {

    /** The rate's versions, oldest first. */
    List<RateVersion> findByRateIdOrderByVersionAsc(Long rateId);
}
