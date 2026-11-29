package net.officefloor.hq.app.people;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Another name a person is found by on the sheet: unique among the sheet's names and aliases, ignoring case. */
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

    /** The alias, without surrounding spaces. */
    @Column(name = "alias", nullable = false)
    private String alias;

    protected PersonAlias() {}

    public PersonAlias(String sheetId, Long personId, String alias) {
        this.sheetId = sheetId;
        this.personId = personId;
        this.alias = alias;
    }

    public Long getId() { return id; }
    /** Move the alias, as its person is transferred, to {@code sheetId}. */
    void transferTo(String sheetId) { this.sheetId = sheetId; }
    public String getSheetId() { return sheetId; }
    public Long getPersonId() { return personId; }
    public String getAlias() { return alias; }
}
