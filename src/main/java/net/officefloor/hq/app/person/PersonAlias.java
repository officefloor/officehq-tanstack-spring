package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Another name a person is known by: kept trimmed, and by the key names are compared by. */
@Embeddable
public class PersonAlias {

    @Column(name = "alias", nullable = false)
    private String alias;

    @Column(name = "alias_key", nullable = false)
    private String aliasKey;

    protected PersonAlias() {
    }

    public PersonAlias(String alias) {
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
