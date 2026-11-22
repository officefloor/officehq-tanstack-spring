package net.officefloor.hq.app.rollover;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** A rollover made on a sheet: who, on which sheet-today, and the periods and opening balances it made. */
@Entity
@Table(name = "rollover_log")
public class RolloverLog {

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
    private String fy;

    @Column(name = "period_ids", nullable = false)
    private String periodIds;

    @Column(name = "opening_ids", nullable = false)
    private String openingIds;

    @Column(name = "undone", nullable = false)
    private boolean undone;

    protected RolloverLog() {
    }

    public RolloverLog(String sheetId, String madeBy, LocalDate madeOn, String fy, List<Long> periodIds,
            List<Long> openingIds) {
        this.sheetId = sheetId;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.fy = fy;
        this.periodIds = join(periodIds);
        this.openingIds = join(openingIds);
    }

    public String getMadeBy() {
        return madeBy;
    }

    public LocalDate getMadeOn() {
        return madeOn;
    }

    public String getFy() {
        return fy;
    }

    public List<Long> getPeriodIds() {
        return split(periodIds);
    }

    public List<Long> getOpeningIds() {
        return split(openingIds);
    }

    public boolean isUndone() {
        return undone;
    }

    public void markUndone() {
        this.undone = true;
    }

    private static String join(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static List<Long> split(String ids) {
        return ids.isBlank() ? List.of() : Arrays.stream(ids.split(",")).map(Long::valueOf).toList();
    }
}
