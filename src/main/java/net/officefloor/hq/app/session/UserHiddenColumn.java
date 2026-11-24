package net.officefloor.hq.app.session;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;

/** A people-list column a user has switched off on their screen, kept per user across sheets. */
@Entity
@Table(name = "user_hidden_column")
public class UserHiddenColumn {

    @Embeddable
    public record Key(
            @Column(name = "user_name", nullable = false) String user,
            @Column(name = "col", nullable = false) String column) implements Serializable {}

    @EmbeddedId
    private Key id;

    protected UserHiddenColumn() {}

    public UserHiddenColumn(Key id) {
        this.id = id;
    }

    public Key getId() { return id; }

    public String getColumn() { return id.column(); }
}
