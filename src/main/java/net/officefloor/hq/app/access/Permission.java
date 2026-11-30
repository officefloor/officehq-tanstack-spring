package net.officefloor.hq.app.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/** One entry of a sheet's permission matrix: the roles (comma separated) that may take an action. */
@Entity
@Table(name = "sheet_permission")
@IdClass(Permission.Key.class)
public class Permission {

    public record Key(String sheetId, String action) implements Serializable {
        public Key() {
            this(null, null);
        }
    }

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Id
    @Column(name = "action_name")
    private String action;

    @Column(nullable = false)
    private String roles;

    protected Permission() {
    }

    public Permission(String sheetId, String action, String roles) {
        this.sheetId = sheetId;
        this.action = action;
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
