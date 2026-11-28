package net.officefloor.hq.app.plan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * A pause of a plan: from the day it was paused to the day it was resumed (or still running when not
 * resumed). Plan dates on or after the pause and before the resume are skipped.
 */
@Entity
@Table(name = "plan_pause")
public class PlanPause {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "plan_id", nullable = false)
    private Long planId;

    @Column(name = "paused_on", nullable = false)
    private LocalDate pausedOn;

    @Column(name = "resumed_on")
    private LocalDate resumedOn;

    protected PlanPause() {
    }

    public PlanPause(String sheetId, Long planId, LocalDate pausedOn) {
        this.sheetId = sheetId;
        this.planId = planId;
        this.pausedOn = pausedOn;
    }

    public Long getId() {
        return id;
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

    /** Whether the plan is still paused (not yet resumed). */
    public boolean isOpen() {
        return resumedOn == null;
    }

    public void resume(LocalDate on) {
        this.resumedOn = on;
    }

    /** Whether a plan date falls within this pause: on or after the pause, before the resume. */
    public boolean skips(LocalDate date) {
        return !date.isBefore(pausedOn) && (resumedOn == null || date.isBefore(resumedOn));
    }
}
