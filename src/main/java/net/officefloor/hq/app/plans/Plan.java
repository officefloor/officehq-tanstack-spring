package net.officefloor.hq.app.plans;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A person's plan: an amount, a start date, every N days (N at least 1) and an end date not before the start. */
@Entity
@Table(name = "plan")
public class Plan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private long personId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "every_days", nullable = false)
    private int everyDays;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    protected Plan() {}

    public Plan(String sheetId, long personId, BigDecimal amount, LocalDate startDate, int everyDays, LocalDate endDate) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.amount = amount;
        this.startDate = startDate;
        this.everyDays = everyDays;
        this.endDate = endDate;
    }

    /** The plan's dates up to its end and {@code upTo}: the start, then every N days. */
    public List<LocalDate> datesUpTo(LocalDate upTo) {
        LocalDate last = endDate.isBefore(upTo) ? endDate : upTo;
        List<LocalDate> out = new ArrayList<>();
        for (LocalDate d = startDate; !d.isAfter(last); d = d.plusDays(everyDays)) out.add(d);
        return out;
    }

    public Long getId() { return id; }
    public String getSheetId() { return sheetId; }
    public long getPersonId() { return personId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getStartDate() { return startDate; }
    public int getEveryDays() { return everyDays; }
    public LocalDate getEndDate() { return endDate; }
}
