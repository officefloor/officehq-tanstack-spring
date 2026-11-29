package net.officefloor.hq.app.rates;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateVersionRepository extends JpaRepository<RateVersion, Long> {

    /** The newest older version kept for a rate: the one before the version it holds now; empty when it has none. */
    Optional<RateVersion> findFirstByRateIdOrderByVersionDesc(Long rateId);
}
