package net.officefloor.hq.app.period;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** A year-end rollover made on a sheet: what it generated and set, so it can be undone. */
@Entity
@Table(name = "rollover")
public class Rollover {

    /** An opening balance the rollover added: to a person's opening for a period. */
    public record Opening(long periodId, long personId, BigDecimal amount) {
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "made_by", nullable = false)
    private String madeBy;

    @Column(name = "made_on", nullable = false)
    private LocalDate madeOn;

    @Column(name = "fy", nullable = false)
    private int fy;

    @Column(name = "period_ids", nullable = false)
    private String periodIds;

    @Lob
    @Column(name = "openings", nullable = false)
    private String openings;

    @Column(name = "undone", nullable = false)
    private boolean undone;

    protected Rollover() {
    }

    public Rollover(String sheetId, String madeBy, LocalDate madeOn, int fy, List<Long> periodIds,
            List<Opening> openings) {
        this.sheetId = sheetId;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.fy = fy;
        this.periodIds = periodIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        this.openings = openings.stream()
                .map(o -> o.periodId() + ":" + o.personId() + ":" + o.amount().toPlainString())
                .collect(Collectors.joining(";"));
    }

    public Long getId() {
        return id;
    }

    public String getMadeBy() {
        return madeBy;
    }

    public LocalDate getMadeOn() {
        return madeOn;
    }

    public int getFy() {
        return fy;
    }

    public boolean isUndone() {
        return undone;
    }

    public void markUndone() {
        this.undone = true;
    }

    /** The ids of the periods the rollover generated. */
    public List<Long> getPeriodIds() {
        if (periodIds.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(periodIds.split(",")).map(Long::valueOf).toList();
    }

    /** The opening balances the rollover added, in order. */
    public List<Opening> getOpenings() {
        List<Opening> out = new ArrayList<>();
        if (openings.isEmpty()) {
            return out;
        }
        for (String part : openings.split(";")) {
            String[] f = part.split(":");
            out.add(new Opening(Long.parseLong(f[0]), Long.parseLong(f[1]), new BigDecimal(f[2])));
        }
        return out;
    }
}
