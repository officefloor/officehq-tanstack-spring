package net.officefloor.hq.app.column;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One column of the people list that one user has switched off on their screen, on a sheet. */
@Entity
@Table(name = "hidden_column")
public class HiddenColumn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "user_name", nullable = false)
    private String user;

    @Column(name = "column_key", nullable = false)
    private String column;

    protected HiddenColumn() {}

    public HiddenColumn(String sheetId, String user, String column) {
        this.sheetId = sheetId;
        this.user = user;
        this.column = column;
    }

    public Long getId() { return id; }

    public String getSheetId() { return sheetId; }

    public String getUser() { return user; }

    public String getColumn() { return column; }
}
