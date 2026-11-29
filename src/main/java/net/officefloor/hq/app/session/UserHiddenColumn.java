package net.officefloor.hq.app.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

/** A people-list column a user has switched off on their screen. */
@Entity
@Table(name = "user_hidden_column")
@IdClass(UserHiddenColumn.Key.class)
public class UserHiddenColumn {

    public static class Key implements Serializable {
        private String user;
        private String column;

        protected Key() {}

        public Key(String user, String column) {
            this.user = user;
            this.column = column;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(user, k.user) && Objects.equals(column, k.column);
        }

        @Override
        public int hashCode() { return Objects.hash(user, column); }
    }

    @Id
    @Column(name = "user_name", nullable = false)
    private String user;

    @Id
    @Column(name = "column_key", nullable = false)
    private String column;

    protected UserHiddenColumn() {}

    public UserHiddenColumn(String user, String column) {
        this.user = user;
        this.column = column;
    }

    public String getUser() { return user; }
    public String getColumn() { return column; }
}
