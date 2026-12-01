package net.officefloor.hq.app.people;

import java.util.List;

/**
 * A person as the screen sees it, with the version an editor sends back when it saves, and the
 * date they are retired from (null while not retired), whether they are on hold, and the names of
 * their patrons (sorted).
 */
public record PersonView(long id, String name, String grade, long version, boolean retired,
        String retiredFrom, boolean held, List<String> patrons) {

    static PersonView of(Person person, List<String> patrons) {
        return new PersonView(person.getId(), person.getName(), person.getGrade(), person.getVersion(),
                person.isRetired(), person.getRetiredFrom() == null ? null : person.getRetiredFrom().toString(),
                person.isHeld(), patrons);
    }
}
