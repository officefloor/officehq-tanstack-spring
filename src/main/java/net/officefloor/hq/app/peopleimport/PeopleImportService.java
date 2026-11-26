package net.officefloor.hq.app.peopleimport;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Import people: lines of {@code name,grade,terms,contact} (terms and contact may be absent or blank),
 * blank lines skipped. Every line is checked first by the person form's rules, and a name (ignoring case)
 * or contact repeated within the paste refuses it; then each person is added in order, as the person form
 * adds them, in one transaction: if any line is refused nothing is added and nothing is audited.
 */
@Service
public class PeopleImportService {

    private static final int MAX_TEXT = 200;
    private static final int MAX_TERMS = 36500;

    /** One parsed line. */
    record Line(String name, String grade, Integer terms, String contact) {
    }

    private final PersonService people;
    private final SheetService sheets;

    public PeopleImportService(PersonService people, SheetService sheets) {
        this.people = people;
        this.sheets = sheets;
    }

    /** Adds a person per line; returns how many were added. */
    @Transactional
    public int importPeople(String sheetId, String text, String user) {
        sheets.get(sheetId);
        List<Line> lines = parse(text);
        for (Line l : lines) {
            try {
                people.add(sheetId, l.name(), l.grade(), l.terms(), l.contact(), user);
            } catch (ResponseStatusException e) {
                throw refused("Line for " + l.name() + " refused: " + e.getReason());
            }
        }
        return lines.size();
    }

    private List<Line> parse(String text) {
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n|\\r")) {
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", -1);
            if (f.length < 2 || f.length > 4) {
                throw refused("A line needs a name and a grade, then optional terms and contact");
            }
            String name = f[0].strip();
            if (name.isEmpty() || f[0].length() > MAX_TEXT) {
                throw refused("Invalid name");
            }
            String grade = f[1].strip();
            if (!grade.matches("[ABC]")) {
                throw refused("Invalid grade: " + grade);
            }
            Integer terms = null;
            if (f.length > 2 && !f[2].isBlank()) {
                String t = f[2].strip();
                if (!t.matches("\\d{1,9}") || Integer.parseInt(t) > MAX_TERMS) {
                    throw refused("Invalid terms: " + t);
                }
                terms = Integer.parseInt(t);
            }
            String contact = null;
            if (f.length > 3 && !f[3].isBlank()) {
                if (f[3].length() > MAX_TEXT) {
                    throw refused("Contact too long");
                }
                contact = f[3].strip();
                if (!contacts.add(contact.toLowerCase(Locale.ROOT))) {
                    throw refused("The contact " + contact + " is repeated in the paste");
                }
            }
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw refused("The name " + name + " is repeated in the paste");
            }
            lines.add(new Line(name, grade, terms, contact));
        }
        if (lines.isEmpty()) {
            throw refused("Nothing to import");
        }
        return lines;
    }

    private static ResponseStatusException refused(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }
}
