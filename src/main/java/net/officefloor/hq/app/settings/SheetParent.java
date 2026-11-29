package net.officefloor.hq.app.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A sheet's parent sheet (the {@link Setting#PARENT} setting): the sheet whose rates it falls back on. Kept apart from
 *  the sheet's own rows, so it is not part of the sheet as it stood on a past day. */
@Entity
@Table(name = "sheet_parent")
public class SheetParent {

    @Id
    @Column(name = "child_id")
    private String childId;

    @Column(name = "parent_id", nullable = false)
    private String parentId;

    protected SheetParent() {}

    public SheetParent(String childId, String parentId) {
        this.childId = childId;
        this.parentId = parentId;
    }

    public String getChildId() { return childId; }
    public String getParentId() { return parentId; }

    public void setParentId(String parentId) { this.parentId = parentId; }
}
