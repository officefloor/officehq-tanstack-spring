package net.officefloor.hq.app.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The roles that may take an action on a sheet, as a comma separated list (null: the standing rule). */
@Entity
@Table(name = "sheet_permission")
public class SheetPermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "action", nullable = false)
    private String action;

    @Column(name = "roles")
    private String roles;

    protected SheetPermission() {
    }

    public SheetPermission(String sheetId, String action, String roles) {
        this.sheetId = sheetId;
        this.action = action;
        this.roles = roles;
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
