package net.officefloor.hq.app.columns;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

/** The people-list columns a signed-in user has switched off on a sheet. */
@Entity
@Table(name = "user_columns")
@IdClass(UserColumns.Key.class)
public class UserColumns {

    /** The composite key: the sheet and the user. */
    public static class Key implements Serializable {
        private String sheetId;
        private String userName;

        protected Key() {
        }

        public Key(String sheetId, String userName) {
            this.sheetId = sheetId;
            this.userName = userName;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(sheetId, k.sheetId) && Objects.equals(userName, k.userName);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sheetId, userName);
        }
    }

    @Id
    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Id
    @Column(name = "user_name", nullable = false)
    private String userName;

    /** The switched-off column ids, comma separated; blank for none. */
    @Column(name = "hidden", nullable = false)
    private String hidden;

    protected UserColumns() {
    }

    public UserColumns(String sheetId, String userName, String hidden) {
        this.sheetId = sheetId;
        this.userName = userName;
        this.hidden = hidden;
    }

    public String getHidden() {
        return hidden;
    }

    public void setHidden(String hidden) {
        this.hidden = hidden;
    }
}
