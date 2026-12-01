package net.officefloor.hq.app.people;

/**
 * A person as the screen sees it, with the version an editor sends back when it saves, and the
 * date they are retired from (null while not retired).
 */
public record PersonView(long id, String name, String grade, long version, boolean retired,
        String retiredFrom) {

    static PersonView of(Person person) {
        return new PersonView(person.getId(), person.getName(), person.getGrade(), person.getVersion(),
                person.isRetired(), person.getRetiredFrom() == null ? null : person.getRetiredFrom().toString());
    }
}
