package net.officefloor.hq.app.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A steward (the delegator) gives a user the steward role from a from-date to a to-date, inclusive. */
@Entity
@Table(name = "delegation")
public class Delegation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "user_name", nullable = false)
    private String user;

    @Column(name = "delegator", nullable = false)
    private String delegator;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    protected Delegation() {}

    public Delegation(String sheetId, String user, String delegator, LocalDate from, LocalDate to) {
        this.sheetId = sheetId;
        this.user = user;
        this.delegator = delegator;
        this.from = from;
        this.to = to;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getUser() { return user; }

    public String getDelegator() { return delegator; }

    public LocalDate getFrom() { return from; }

    public LocalDate getTo() { return to; }

    /** Whether the day is inside the delegation's range, inclusive. */
    public boolean covers(LocalDate day) {
        return day != null && !day.isBefore(from) && !day.isAfter(to);
    }
}
