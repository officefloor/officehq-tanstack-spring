package net.officefloor.hq.app.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/** The role a user name has on a sheet. A name with none is a clerk. */
@Entity
@Table(name = "sheet_role")
@IdClass(SheetRole.Key.class)
public class SheetRole {

    public record Key(String sheetId, String userName) implements Serializable {
        public Key() {
            this(null, null);
        }
    }

    @Id
    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Id
    @Column(name = "user_name", nullable = false)
    private String userName;

    /** The role's code: clerk, steward, viewer or restricted. */
    @Column(name = "role", nullable = false)
    private String role;

    protected SheetRole() {
    }

    public SheetRole(String sheetId, String userName, Role role) {
        this.sheetId = sheetId;
        this.userName = userName;
        this.role = role.code();
    }

    public String getSheetId() {
        return sheetId;
    }

    public String getUserName() {
        return userName;
    }

    public Role getRole() {
        return Role.parse(role).orElse(Role.CLERK);
    }

    public void setRole(Role role) {
        this.role = role.code();
    }
}
