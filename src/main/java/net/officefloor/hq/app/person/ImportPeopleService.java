package net.officefloor.hq.app.person;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The import box: each non-blank line {@code name,grade,terms,contact} (terms and contact may be
 * absent or blank) adds a person, in order, exactly as the person form would. Every line is checked
 * with the form's rules first; a name or contact repeated within the paste is refused. It is one
 * change, so when any line is refused nothing is stored or audited.
 */
@Service
public class ImportPeopleService {

    private static final int MAX_NAME = 100;
    private static final int MAX_CONTACT = 200;
    private static final int MAX_TERMS = 36500;

    private record Line(String name, String grade, Integer terms, String contact) {}

    private final PersonService people;
    private final SheetService sheets;

    public ImportPeopleService(PersonService people, SheetService sheets) {
        this.people = people;
        this.sheets = sheets;
    }

    @Transactional
    public List<Person> importPeople(String sheetId, String user, String text) {
        sheets.get(sheetId);
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        for (String raw : text.split("\\R")) {
            if (raw.isBlank()) continue;
            Line line = parse(raw);
            if (!names.add(line.name().toLowerCase(Locale.ROOT))) {
                throw new BadImportException("A name is repeated in the import: " + line.name());
            }
            if (line.contact() != null && !contacts.add(line.contact())) {
                throw new BadImportException("A contact is repeated in the import: " + line.contact());
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            throw new BadImportException("Nothing to import");
        }
        // The rules that need the store (names, aliases and contacts already in use) are checked by
        // each add; a refusal rolls back the people already added, and their audit records with them.
        List<Person> added = new ArrayList<>();
        for (Line line : lines) {
            added.add(people.add(sheetId, user, line.name(), line.grade(), line.terms(), line.contact()));
        }
        return added;
    }

    private static Line parse(String raw) {
        String[] parts = raw.split(",", -1);
        if (parts.length < 2 || parts.length > 4) {
            throw new BadImportException("A line needs name,grade[,terms[,contact]]: " + raw);
        }
        String name = parts[0].strip();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw new BadImportException("A line has no name, or one that is too long: " + raw);
        }
        String grade = parts[1].strip();
        if (!grade.matches("[ABC]")) {
            throw new BadImportException("A grade must be A, B or C: " + raw);
        }
        Integer terms = null;
        if (parts.length > 2 && !parts[2].isBlank()) {
            String t = parts[2].strip();
            if (!t.matches("\\d{1,9}") || Integer.parseInt(t) > MAX_TERMS) {
                throw new BadImportException("Terms must be a whole number of days from 0 to " + MAX_TERMS + ": " + raw);
            }
            terms = Integer.parseInt(t);
        }
        String contact = parts.length > 3 ? PersonService.normalContact(parts[3]) : null;
        if (contact != null && contact.length() > MAX_CONTACT) {
            throw new BadImportException("A contact is too long: " + raw);
        }
        return new Line(name, grade, terms, contact);
    }
}
