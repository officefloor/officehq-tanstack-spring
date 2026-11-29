package net.officefloor.hq.app.people;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The people import box: lines of {@code name,grade,terms,contact} (terms and contact may be absent or blank), each
 * adding a person, in order, exactly as the person form would (PERSON_ADDED with the same fields). Every line is held
 * to the person form's rules, and a name or contact given twice within the paste (trimmed, ignoring case) refuses it:
 * all lines are parsed first, then all are added in one transaction, so any refused line writes nothing.
 */
@Service
public class ImportPeopleService {

    private static final int MAX_NAME = 200;
    private static final int MAX_CONTACT = 200;
    private static final int MAX_TERMS = 20;

    private record Line(String name, Grade grade, String terms, String contact) {}

    private final PersonService people;

    public ImportPeopleService(PersonService people) {
        this.people = people;
    }

    /** Add a person per line; how many were added. Refused (400/409, nothing written) when any line fails. */
    @Transactional
    public int importPeople(String sheetId, String user, String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) continue;
            lines.add(parse(raw));
        }
        if (lines.isEmpty()) throw refused(HttpStatus.BAD_REQUEST, "nothing to import");
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        for (Line l : lines) {
            if (!names.add(l.name().toLowerCase(Locale.ROOT))) {
                throw refused(HttpStatus.CONFLICT, "a name is given twice in the paste");
            }
            if (l.contact() != null && !contacts.add(l.contact().trim().toLowerCase(Locale.ROOT))) {
                throw refused(HttpStatus.CONFLICT, "a contact is given twice in the paste");
            }
        }
        for (Line l : lines) {
            people.add(sheetId, user, l.name(), l.grade(), l.terms(), l.contact());
        }
        return lines.size();
    }

    private Line parse(String raw) {
        String[] parts = raw.split(",", 4);
        if (parts.length < 2) throw refused(HttpStatus.BAD_REQUEST, "a line needs a name and a grade");
        String name = parts[0].trim();
        if (name.isEmpty() || name.length() > MAX_NAME) throw refused(HttpStatus.BAD_REQUEST, "a line needs a name");
        Grade grade;
        try {
            grade = Grade.valueOf(parts[1].trim());
        } catch (IllegalArgumentException e) {
            throw refused(HttpStatus.BAD_REQUEST, "not a grade");
        }
        String terms = parts.length > 2 ? parts[2] : "";
        if (terms.length() > MAX_TERMS || !(terms.isBlank() || terms.trim().matches("\\d{1,4}"))) {
            throw refused(HttpStatus.BAD_REQUEST, "the terms are a number of days");
        }
        String contact = parts.length > 3 ? parts[3] : "";
        if (contact.length() > MAX_CONTACT) throw refused(HttpStatus.BAD_REQUEST, "contact too long");
        return new Line(name, grade, terms.isBlank() ? null : terms.trim(), contact.isBlank() ? null : contact);
    }

    private static ResponseStatusException refused(HttpStatus status, String reason) {
        return new ResponseStatusException(status, reason);
    }
}
