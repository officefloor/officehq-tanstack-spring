package net.officefloor.hq.app.sheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A sheet's parent sheet (not dated): one row per sheet that names one. */
@Entity
@Table(name = "sheet_parent")
public class SheetParent {

    @Id
    @Column(name = "child_id", nullable = false)
    private String childId;

    @Column(name = "parent_id", nullable = false)
    private String parentId;

    protected SheetParent() {
    }

    public SheetParent(String childId, String parentId) {
        this.childId = childId;
        this.parentId = parentId;
    }

    public String getChildId() {
        return childId;
    }

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }
}
