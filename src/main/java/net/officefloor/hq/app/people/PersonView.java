package net.officefloor.hq.app.people;

/** A person as the screen sees it, with the version an editor sends back when it saves. */
public record PersonView(long id, String name, String grade, long version) {

    static PersonView of(Person person) {
        return new PersonView(person.getId(), person.getName(), person.getGrade(), person.getVersion());
    }
}
