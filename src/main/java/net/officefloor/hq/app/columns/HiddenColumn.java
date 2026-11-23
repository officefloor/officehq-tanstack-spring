package net.officefloor.hq.app.columns;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A people-list column a user has switched off on a sheet. */
@Entity
@Table(name = "user_column_hidden")
public class HiddenColumn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "user_name", nullable = false)
    private String userName;

    @Column(name = "column_name", nullable = false)
    private String columnName;

    protected HiddenColumn() {
    }

    public HiddenColumn(String sheetId, String userName, String columnName) {
        this.sheetId = sheetId;
        this.userName = userName;
        this.columnName = columnName;
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getUserName() {
        return userName;
    }

    public String getColumnName() {
        return columnName;
    }
}
