package net.officefloor.hq.app.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * The steward role delegated by a steward (the delegator) to a user name for a from-date to a
 * to-date, inclusive, by the sheet's today.
 */
@Entity
@Table(name = "delegation")
public class Delegation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "user_name", nullable = false)
    private String userName;

    @Column(name = "delegator", nullable = false)
    private String delegator;

    @Column(name = "from_date", nullable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false)
    private LocalDate to;

    protected Delegation() {
    }

    public Delegation(String sheetId, String userName, String delegator, LocalDate from, LocalDate to) {
        this.sheetId = sheetId;
        this.userName = userName;
        this.delegator = delegator;
        this.from = from;
        this.to = to;
    }

    public Long getId() {
        return id;
    }

    public String getUserName() {
        return userName;
    }

    public String getDelegator() {
        return delegator;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether the date is inside the delegation's range, both ends included. */
    public boolean covers(LocalDate on) {
        return on != null && !on.isBefore(from) && !on.isAfter(to);
    }
}
