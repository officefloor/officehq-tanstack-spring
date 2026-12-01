package net.officefloor.hq.app.people;

/** A person as the screen sees it. */
public record PersonView(long id, String name, String grade) {

    static PersonView of(Person person) {
        return new PersonView(person.getId(), person.getName(), person.getGrade());
    }
}
