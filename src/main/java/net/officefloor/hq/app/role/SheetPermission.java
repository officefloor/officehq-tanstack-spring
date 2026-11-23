package net.officefloor.hq.app.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import net.officefloor.hq.app.history.HistoryListener;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A sheet's entry in the permission matrix: the roles (comma separated codes) that may take an
 *  action; blank keeps the standing rule. */
@Entity
@EntityListeners(HistoryListener.class)
@Table(name = "sheet_permission")
public class SheetPermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "perm_action", nullable = false)
    private String action;

    @Column(name = "roles", nullable = false)
    private String roles;

    protected SheetPermission() {
    }

    public SheetPermission(String sheetId, Permission action, String roles) {
        this.sheetId = sheetId;
        this.action = action.code();
        this.roles = roles;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getAction() {
        return action;
    }

    public String getRoles() {
        return roles;
    }

    public void setRoles(String roles) {
        this.roles = roles;
    }
}
