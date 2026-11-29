package net.officefloor.hq.app.plans;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A pause of a plan: from the day it was paused to the day it was resumed (null while still paused). A plan date on
 *  or after the paused day and before the resumed day is skipped. */
@Entity
@Table(name = "plan_pause")
public class PlanPause {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false)
    private long planId;

    @Column(name = "paused_on", nullable = false)
    private LocalDate pausedOn;

    @Column(name = "resumed_on")
    private LocalDate resumedOn;

    protected PlanPause() {}

    public PlanPause(long planId, LocalDate pausedOn) {
        this.planId = planId;
        this.pausedOn = pausedOn;
    }

    /** Whether a plan date falls in this pause. */
    public boolean skips(LocalDate d) {
        return !d.isBefore(pausedOn) && (resumedOn == null || d.isBefore(resumedOn));
    }

    public boolean isOpen() { return resumedOn == null; }

    public void resume(LocalDate on) { this.resumedOn = on; }

    public Long getId() { return id; }
    public long getPlanId() { return planId; }
    public LocalDate getPausedOn() { return pausedOn; }
    public LocalDate getResumedOn() { return resumedOn; }
}
