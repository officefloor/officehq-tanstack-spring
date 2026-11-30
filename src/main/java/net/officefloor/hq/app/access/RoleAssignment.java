package net.officefloor.hq.app.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/** The role a user name holds on a sheet; a name with none is a clerk. */
@Entity
@Table(name = "sheet_role")
@IdClass(RoleAssignment.Key.class)
public class RoleAssignment {

    public record Key(String sheetId, String user) implements Serializable {
        public Key() {
            this(null, null);
        }
    }

    @Id
    @Column(name = "sheet_id")
    private String sheetId;

    @Id
    @Column(name = "user_name")
    private String user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    protected RoleAssignment() {
    }

    public RoleAssignment(String sheetId, String user, Role role) {
        this.sheetId = sheetId;
        this.user = user;
        this.role = role;
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getUser() {
        return user;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }
}
