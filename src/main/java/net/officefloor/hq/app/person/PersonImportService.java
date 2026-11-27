package net.officefloor.hq.app.person;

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
 * The people import box: each line {@code name,grade,terms,contact} (terms and contact may be absent or
 * blank; blank lines are skipped) adds a person, in order, as the person form would. Every line is
 * checked with the person form's rules first, a name or contact repeated within the paste being refused;
 * the whole import is one change, so if any line is refused nothing is added and nothing is written.
 */
@Service
public class PersonImportService {

    private static final int MAX_NAME = 200;
    private static final int MAX_CONTACT = 200;

    private record Line(String name, String grade, Integer terms, String contact) {
    }

    private final PersonService people;

    public PersonImportService(PersonService people) {
        this.people = people;
    }

    /** Add a person per pasted line; how many were added. */
    @Transactional
    public int importPeople(String sheetId, String text, String by) {
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            Line l = parse(raw, n);
            if (!names.add(PersonService.key(l.name()))) {
                throw refused(n, l.name() + " is repeated in the paste");
            }
            if (l.contact() != null && !contacts.add(l.contact())) {
                throw refused(n, l.contact() + " is repeated in the paste");
            }
            lines.add(l);
        }
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to import");
        }
        // the sheet's own rules (names, aliases, contacts in use) are checked as each is added; a refusal
        // rolls the whole import back, writing nothing
        for (Line l : lines) {
            people.add(sheetId, l.name(), l.grade(), l.terms(), l.contact(), by);
        }
        return lines.size();
    }

    private static Line parse(String raw, int n) {
        String[] f = raw.split(",", 4);
        if (f.length < 2) {
            throw refused(n, "a line is name,grade,terms,contact");
        }
        String name = f[0].trim();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw refused(n, "a name is required, up to " + MAX_NAME + " characters");
        }
        String grade = f[1].trim();
        if (!grade.matches("[ABC]")) {
            throw refused(n, "the grade must be A, B or C");
        }
        Integer terms = null;
        if (f.length > 2 && !f[2].isBlank()) {
            String t = f[2].trim();
            if (!t.matches("\\d{1,5}") || Integer.parseInt(t) > 36500) {
                throw refused(n, "terms must be 0 to 36500 days, or blank");
            }
            terms = Integer.valueOf(t);
        }
        String contact = null;
        if (f.length > 3 && !f[3].isBlank()) {
            if (f[3].length() > MAX_CONTACT) {
                throw refused(n, "the contact is too long");
            }
            contact = f[3].trim().toLowerCase(Locale.ROOT);
        }
        return new Line(name, grade, terms, contact);
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
