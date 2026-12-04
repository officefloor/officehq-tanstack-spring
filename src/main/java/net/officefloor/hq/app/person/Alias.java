package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Another name a person goes by: stored trimmed, with its comparison form as a name's. */
@Embeddable
public class Alias {

    @Column(name = "alias", nullable = false)
    private String alias;

    @Column(name = "alias_key", nullable = false)
    private String aliasKey;

    protected Alias() {
    }

    public Alias(String alias) {
        this.alias = alias.trim();
        this.aliasKey = Person.keyOf(alias);
    }

    public String getAlias() {
        return alias;
    }

    public String getAliasKey() {
        return aliasKey;
    }
}
