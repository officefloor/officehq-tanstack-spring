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
 * absent or blank; a blank grade is the sheet's default grade) is applied in order, exactly as the person form would: a line whose name matches
 * a person on the sheet (by name or alias, ignoring case and surrounding spaces) edits that person
 * (their grade recorded from the sheet's today, their terms and contact set when the line gives
 * them, else kept); any other line adds a person. Every line is checked with the form's rules
 * first; a name or contact repeated within the paste is refused, as is a person matched twice. It
 * is one change, so when any line is refused nothing is stored or audited.
 */
@Service
public class ImportPeopleService {

    private static final int MAX_NAME = 100;
    private static final int MAX_CONTACT = 200;
    private static final int MAX_TERMS = 36500;

    private record Line(String name, String grade, Integer terms, String contact) {}

    /** How many people an import added, and how many it updated. */
    public record Outcome(int added, int updated) {}

    private final PersonService people;
    private final PersonRepository repository;
    private final SheetService sheets;

    public ImportPeopleService(PersonService people, PersonRepository repository, SheetService sheets) {
        this.people = people;
        this.repository = repository;
        this.sheets = sheets;
    }

    @Transactional
    public Outcome importPeople(String sheetId, String user, String text) {
        String defaultGrade = sheets.get(sheetId).defaultGradeOrA();
        List<String> grades = sheets.get(sheetId).gradeList();
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        for (String raw : text.split("\\R")) {
            if (raw.isBlank()) continue;
            Line line = parse(raw, defaultGrade, grades);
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
        // each add or edit; a refusal rolls back the changes already made, and their audit records.
        Set<Long> matched = new HashSet<>();
        int added = 0;
        int updated = 0;
        for (Line line : lines) {
            Person existing = repository.findBySheetIdAndNameOrAlias(sheetId, line.name()).orElse(null);
            if (existing == null) {
                people.add(sheetId, user, line.name(), line.grade(), line.terms(), line.contact());
                added++;
            } else {
                if (!matched.add(existing.getId())) {
                    throw new BadImportException("A person is named twice in the import: " + existing.getName());
                }
                people.edit(sheetId, user, existing.getId(), null, existing.getName(), line.grade(), null,
                        line.terms() != null ? line.terms() : existing.getTerms(),
                        line.contact() != null ? line.contact() : existing.getContact());
                updated++;
            }
        }
        return new Outcome(added, updated);
    }

    private static Line parse(String raw, String defaultGrade, List<String> grades) {
        String[] parts = raw.split(",", -1);
        if (parts.length < 2 || parts.length > 4) {
            throw new BadImportException("A line needs name,grade[,terms[,contact]]: " + raw);
        }
        String name = parts[0].strip();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw new BadImportException("A line has no name, or one that is too long: " + raw);
        }
        String grade = parts[1].isBlank() ? defaultGrade : parts[1].strip();
        if (!grades.contains(grade)) {
            throw new BadImportException("A grade must be one of the sheet's grades: " + raw);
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
