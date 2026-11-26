package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A sheet's parent sheet: the sheet whose rates it falls back on (see {@link SheetParentRepository}). */
@Entity
@Table(name = "sheet_parent")
public class SheetParent {

    @Id
    @Column(name = "child_sheet")
    private String childSheet;

    @Column(name = "parent_sheet", nullable = false)
    private String parentSheet;

    protected SheetParent() {
    }

    public SheetParent(String childSheet, String parentSheet) {
        this.childSheet = childSheet;
        this.parentSheet = parentSheet;
    }

    public String getChildSheet() {
        return childSheet;
    }

    public String getParentSheet() {
        return parentSheet;
    }

    public void setParentSheet(String parentSheet) {
        this.parentSheet = parentSheet;
    }
}
