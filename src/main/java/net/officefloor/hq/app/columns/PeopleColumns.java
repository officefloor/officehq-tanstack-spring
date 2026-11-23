package net.officefloor.hq.app.columns;

import java.util.List;

/** The people-list columns a user may switch off. */
public final class PeopleColumns {

    public static final List<String> ALL = List.of("claimed", "due-total", "excess", "statement-count",
            "stated-total", "statement-date", "overdue-count", "overdue-total", "patrons", "backing", "hold",
            "retired", "terms", "contact", "aliases");

    private PeopleColumns() {
    }
}
