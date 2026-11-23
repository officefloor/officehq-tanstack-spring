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
 * The people import box: lines of name,grade,terms,contact (terms and contact may be absent or
 * blank; the contact keeps any further commas). Every line is checked first with the person form's
 * rules, and a name or contact repeated within the paste refuses it; then each person is added in
 * order exactly as the form adds them. The whole import is one transaction, so a refused line adds
 * no one and writes no audit record.
 */
@Service
public class PersonImportService {

    private static final int MAX_TEXT = 200;
    private static final int MAX_TERMS = 36500;

    private record Line(String name, String grade, Integer terms, String contact) {
    }

    private final PersonService people;

    public PersonImportService(PersonService people) {
        this.people = people;
    }

    @Transactional
    public int importPeople(String sheetId, String user, String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            if (!raw.isBlank()) {
                lines.add(parse(raw));
            }
        }
        if (lines.isEmpty()) {
            throw refused("Nothing to import");
        }
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        for (Line l : lines) {
            if (!names.add(l.name().toLowerCase(Locale.ROOT))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A name is repeated in the import");
            }
            if (l.contact() != null && !contacts.add(l.contact().trim().toLowerCase(Locale.ROOT))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A contact is repeated in the import");
            }
        }
        // The person service applies the rest of the form's rules (writer, names and aliases in use on
        // the sheet or its tree, contacts in use); any refusal rolls the whole import back.
        for (Line l : lines) {
            people.add(sheetId, user, l.name(), l.grade(), l.terms(), l.contact());
        }
        return lines.size();
    }

    private static Line parse(String raw) {
        String[] parts = raw.split(",", 4);
        if (parts.length < 2) {
            throw refused("A line needs at least a name and a grade");
        }
        String name = parts[0].trim();
        if (name.isEmpty() || name.length() > MAX_TEXT) {
            throw refused("A line needs a name of at most 200 characters");
        }
        String grade = parts[1].trim();
        if (!grade.matches("[ABC]")) {
            throw refused("Not a grade: " + grade);
        }
        Integer terms = null;
        if (parts.length >= 3 && !parts[2].isBlank()) {
            String t = parts[2].trim();
            if (!t.matches("\\d{1,5}") || Integer.parseInt(t) > MAX_TERMS) {
                throw refused("Not terms: " + t);
            }
            terms = Integer.parseInt(t);
        }
        String contact = parts.length >= 4 && !parts[3].isBlank() ? parts[3] : null;
        if (contact != null && contact.length() > MAX_TEXT) {
            throw refused("A contact is too long");
        }
        return new Line(name, grade, terms, contact);
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
