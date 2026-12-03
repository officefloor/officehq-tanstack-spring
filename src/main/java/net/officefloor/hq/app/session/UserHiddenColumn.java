package net.officefloor.hq.app.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;

/** A people-list column a user has switched off on their screen for a sheet. */
@Entity
@Table(name = "user_hidden_column")
@IdClass(UserHiddenColumn.Key.class)
public class UserHiddenColumn {

    @Id
    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Id
    @Column(name = "user_name", nullable = false)
    private String userName;

    @Id
    @Column(name = "column_key", nullable = false)
    private String columnKey;

    protected UserHiddenColumn() {
    }

    public UserHiddenColumn(String sheetId, String userName, String columnKey) {
        this.sheetId = sheetId;
        this.userName = userName;
        this.columnKey = columnKey;
    }

    public String getColumnKey() {
        return columnKey;
    }

    /** The composite key. */
    public static class Key implements Serializable {
        private String sheetId;
        private String userName;
        private String columnKey;

        public Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(sheetId, k.sheetId) && Objects.equals(userName, k.userName)
                    && Objects.equals(columnKey, k.columnKey);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sheetId, userName, columnKey);
        }
    }
}
