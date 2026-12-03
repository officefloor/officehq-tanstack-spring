package net.officefloor.hq.app.crews;

import java.util.List;

/** A crew as the screen sees it: its name, its lead and its members in the order added. */
public record CrewView(Long id, String name, Person lead, List<Person> members) {

    /** A person of the crew: their id and name. */
    public record Person(Long id, String name) {
    }
}
