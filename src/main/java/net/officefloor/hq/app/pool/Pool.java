package net.officefloor.hq.app.pool;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One of a sheet's pools: a trimmed name, at most once per sheet. */
@Entity
@Table(name = "pool")
public class Pool {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "name", nullable = false)
    private String name;

    /** Set on a crew's pool, which is not stored: it is made from the crew when the pools are listed. */
    @jakarta.persistence.Transient
    private boolean crew;

    protected Pool() {}

    /** A crew as a pool (not stored): its id is the crew's id negated, so it never meets a stored pool's. */
    public static Pool ofCrew(String sheetId, Long crewId, String name) {
        Pool p = new Pool(sheetId, name);
        p.id = -crewId;
        p.crew = true;
        return p;
    }

    /** Whether this is a crew's pool. */
    public boolean isCrew() { return crew; }

    public Pool(String sheetId, String name) {
        this.sheetId = sheetId;
        this.name = name;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getName() { return name; }
}
