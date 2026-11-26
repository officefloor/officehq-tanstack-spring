package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * One pause of a plan: its dates on or after {@code pausedOn} and before {@code resumedOn} are
 * skipped; while {@code resumedOn} is null the plan is still paused.
 */
@Entity
@Table(name = "plan_pause")
public class PlanPause {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false)
    private Long planId;

    @Column(name = "paused_on", nullable = false)
    private LocalDate pausedOn;

    @Column(name = "resumed_on")
    private LocalDate resumedOn;

    protected PlanPause() {}

    public PlanPause(Long planId, LocalDate pausedOn) {
        this.planId = planId;
        this.pausedOn = pausedOn;
    }

    public Long getId() { return id; }

    public Long getPlanId() { return planId; }

    public LocalDate getPausedOn() { return pausedOn; }

    public LocalDate getResumedOn() { return resumedOn; }

    public void resume(LocalDate on) { this.resumedOn = on; }

    /** Whether this pause is still in force. */
    public boolean isOpen() { return resumedOn == null; }

    /** Whether the date falls within this pause. */
    public boolean skips(LocalDate date) {
        return !date.isBefore(pausedOn) && (resumedOn == null || date.isBefore(resumedOn));
    }
}
