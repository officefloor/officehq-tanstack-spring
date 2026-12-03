package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Another name a person goes by. It shares the names' uniqueness on the sheet: compared as names
 * are ({@link Person#keyOf(String)}), it equals no name and no other alias there.
 */
@Entity
@Table(name = "person_alias")
public class PersonAlias {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sheet_id", nullable = false)
    private String sheetId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    /** The alias as kept: without surrounding spaces. */
    @Column(name = "alias", nullable = false)
    private String alias;

    /** The alias as compared: see {@link Person#keyOf(String)}. */
    @Column(name = "alias_key", nullable = false)
    private String aliasKey;

    protected PersonAlias() {
    }

    public PersonAlias(String sheetId, Long personId, String alias) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.alias = Person.clean(alias);
        this.aliasKey = Person.keyOf(alias);
    }

    public Long getId() {
        return id;
    }

    public String getSheetId() {
        return sheetId;
    }

    public Long getPersonId() {
        return personId;
    }

    public String getAlias() {
        return alias;
    }

    public String getAliasKey() {
        return aliasKey;
    }
}
