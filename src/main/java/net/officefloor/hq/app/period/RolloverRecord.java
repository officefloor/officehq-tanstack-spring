package net.officefloor.hq.app.period;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The last rollover made on a sheet: who made it and on which sheet-today, the fiscal year it
 *  rolled over, the periods it generated and the opening balances it added to the new year's first
 *  period. Kept so that rollover can be undone; removed once it is. */
@Entity
@Table(name = "rollover_record")
public class RolloverRecord {

    @Id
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

    @Column(name = "first_period_id")
    private Long firstPeriodId;

    @Column(name = "openings", nullable = false)
    private String openings;

    protected RolloverRecord() {}

    public RolloverRecord(String sheetId, String madeBy, LocalDate madeOn, int fy, List<Long> periodIds,
            Long firstPeriodId, Map<Long, BigDecimal> openings) {
        this.sheetId = sheetId;
        this.madeBy = madeBy;
        this.madeOn = madeOn;
        this.fy = fy;
        this.periodIds = periodIds.stream().map(String::valueOf).collect(Collectors.joining(" "));
        this.firstPeriodId = firstPeriodId;
        this.openings = openings.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue().setScale(2).toPlainString())
                .collect(Collectors.joining(" "));
    }

    public String getSheetId() { return sheetId; }

    public String getMadeBy() { return madeBy; }

    public LocalDate getMadeOn() { return madeOn; }

    public int getFy() { return fy; }

    public Long getFirstPeriodId() { return firstPeriodId; }

    /** The ids of the periods the rollover generated. */
    public List<Long> getPeriodIds() {
        return Arrays.stream(periodIds.split(" ")).filter(s -> !s.isBlank()).map(Long::valueOf).toList();
    }

    /** The amounts the rollover added to each person's opening balance (by person id). */
    public Map<Long, BigDecimal> getOpenings() {
        Map<Long, BigDecimal> map = new LinkedHashMap<>();
        for (String part : openings.split(" ")) {
            if (part.isBlank()) {
                continue;
            }
            int eq = part.indexOf('=');
            map.put(Long.valueOf(part.substring(0, eq)), new BigDecimal(part.substring(eq + 1)));
        }
        return map;
    }
}
