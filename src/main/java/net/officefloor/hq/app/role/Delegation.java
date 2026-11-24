package net.officefloor.hq.app.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A steward's delegation of the steward role to a user, from a date to a date (both inclusive,
 *  by the sheet's today). */
@Entity
@Table(name = "delegation")
public class Delegation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    /** The steward who delegated. */
    @Column(name = "steward", nullable = false)
    private String steward;

    /** The user the role is delegated to. */
    @Column(name = "user_name", nullable = false)
    private String userName;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date", nullable = false)
    private LocalDate toDate;

    protected Delegation() {}

    public Delegation(String sheetId, String steward, String userName, LocalDate fromDate, LocalDate toDate) {
        this.sheetId = sheetId;
        this.steward = steward;
        this.userName = userName;
        this.fromDate = fromDate;
        this.toDate = toDate;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getSteward() { return steward; }

    public String getUserName() { return userName; }

    public LocalDate getFromDate() { return fromDate; }

    public LocalDate getToDate() { return toDate; }

    /** Whether the date is inside the delegation's range. */
    public boolean covers(LocalDate date) {
        return date != null && !date.isBefore(fromDate) && !date.isAfter(toDate);
    }
}
