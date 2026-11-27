package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * A pause of a plan: from the day it was paused up to (not including) the day it was resumed, or with
 * no end while it has not been resumed. The plan's dates in it are skipped, not postponed.
 */
@Entity
@Table(name = "plan_pause")
public class PlanPause {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false, updatable = false)
    private Long planId;

    @Column(name = "paused_on", nullable = false, updatable = false)
    private LocalDate pausedOn;

    @Column(name = "resumed_on")
    private LocalDate resumedOn;

    protected PlanPause() {
    }

    public PlanPause(Long planId, LocalDate pausedOn) {
        this.planId = planId;
        this.pausedOn = pausedOn;
    }

    public Long getPlanId() {
        return planId;
    }

    public LocalDate getPausedOn() {
        return pausedOn;
    }

    public LocalDate getResumedOn() {
        return resumedOn;
    }

    /** Whether the plan is still paused by this pause (not resumed yet). */
    public boolean isOpen() {
        return resumedOn == null;
    }

    public void resume(LocalDate on) {
        this.resumedOn = on;
    }

    /** Whether a plan date falls in this pause: on or after the pause day and before the resume day. */
    public boolean covers(LocalDate date) {
        return !date.isBefore(pausedOn) && (resumedOn == null || date.isBefore(resumedOn));
    }
}
