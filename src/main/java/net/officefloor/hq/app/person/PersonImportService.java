package net.officefloor.hq.app.person;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The people import box: lines of name,grade,terms,contact (terms and contact may be absent or
 * blank; the contact keeps any further commas; a blank grade takes the sheet's default grade, A when
 * that is blank). Every line is checked first with the person form's
 * rules, and a name or contact repeated within the paste (or two lines naming the same person)
 * refuses it; then each line is applied in order. A line whose name matches a person on the sheet
 * (by name or alias, ignoring case) updates that person exactly as the edit form would: the grade is
 * recorded from the sheet's today, and terms and contact are set when the line gives them. Every
 * other line adds a person exactly as the form adds them. The whole import is one transaction, so a
 * refused line changes no one and writes no audit record.
 */
@Service
public class PersonImportService {

    private static final int MAX_TEXT = 200;
    private static final int MAX_TERMS = 36500;

    private record Line(String name, String grade, Integer terms, String contact) {
    }

    /** How many lines added a person and how many updated one. */
    public record Outcome(int added, int updated) {
    }

    private final PersonService people;
    private final PersonRepository repository;
    private final SheetRepository sheets;

    public PersonImportService(PersonService people, PersonRepository repository, SheetRepository sheets) {
        this.people = people;
        this.repository = repository;
        this.sheets = sheets;
    }

    @Transactional
    public Outcome importPeople(String sheetId, String user, String text) {
        String defaultGrade = sheets.findById(sheetId).map(Sheet::gradeForNewPerson).orElse("A");
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            if (!raw.isBlank()) {
                lines.add(parse(raw, defaultGrade));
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
        // Which person, if any, each line names; two lines naming one person refuse the import.
        List<Long> targets = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Line l : lines) {
            Long id = repository.findBySheetIdAndNameOrAlias(sheetId, l.name()).map(Person::getId).orElse(null);
            if (id != null && !seen.add(id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A person is named twice in the import");
            }
            targets.add(id);
        }
        // The person service applies the rest of the form's rules (writer, names and aliases in use on
        // the sheet or its tree, contacts in use); any refusal rolls the whole import back.
        int added = 0;
        int updated = 0;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            Long id = targets.get(i);
            if (id == null) {
                people.add(sheetId, user, l.name(), l.grade(), l.terms(), l.contact());
                added++;
            } else {
                Person p = repository.findByIdAndSheetId(id, sheetId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
                people.update(sheetId, user, id, p.getVersion(), p.getName(), l.grade(), null,
                        l.terms() != null ? l.terms() : p.getTerms(),
                        l.contact() != null ? l.contact() : p.getContact());
                updated++;
            }
        }
        return new Outcome(added, updated);
    }

    private static Line parse(String raw, String defaultGrade) {
        String[] parts = raw.split(",", 4);
        if (parts.length < 2) {
            throw refused("A line needs at least a name and a grade");
        }
        String name = parts[0].trim();
        if (name.isEmpty() || name.length() > MAX_TEXT) {
            throw refused("A line needs a name of at most 200 characters");
        }
        String grade = parts[1].trim();
        if (grade.isEmpty()) {
            grade = defaultGrade;
        }
        if (!grade.matches("[A-Z]{1,3}")) {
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
