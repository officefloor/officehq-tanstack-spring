package net.officefloor.hq.app.sheet;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimSequenceRepository extends JpaRepository<ClaimSequence, ClaimSequence.Key> {
}
