package net.officefloor.hq.app.person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One alias of a person: another name they go by, unique on the sheet among names and aliases. */
@Entity
@Table(name = "person_alias")
public class PersonAlias {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "alias", nullable = false)
    private String alias;

    protected PersonAlias() {
    }

    PersonAlias(String alias) {
        this.alias = alias;
    }

    public Long getId() {
        return id;
    }

    public String getAlias() {
        return alias;
    }
}
