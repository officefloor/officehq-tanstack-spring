package net.officefloor.hq.app.people;

import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import net.officefloor.hq.app.grades.GradeService;
import net.officefloor.hq.app.sheet.SheetSettings;

/**
 * Import people: each non-blank line is name,grade,terms,contact (terms and contact may be absent
 * or blank; a blank grade is the sheet's default grade, A unless set or when it is retired; a retired grade
 * given is refused as the form refuses it). A line whose name matches a person on the sheet (by name or alias, as names are
 * compared) updates that person as the person form's edit would: their grade recorded from the
 * sheet's today, their terms and contact set only when the line gives them, their name kept. Every
 * other line adds a person as the person form would. Every line is checked first with the form's
 * rules — its field rules, a name already used as a name or alias across the sheet's tree, a
 * contact already in use — and a name, person or contact repeated within the import is refused
 * too. Any refusal (or no lines at all) changes nothing (400/409). Otherwise each line is applied
 * in order, as one change: the people and their records commit together.
 */
@Service
public class ImportPeopleService {

    private final PersonService people;
    private final Validator validator;
    private final SheetSettings settings;
    private final GradeService grades;

    public ImportPeopleService(PersonService people, Validator validator, SheetSettings settings,
            GradeService grades) {
        this.grades = grades;
        this.people = people;
        this.validator = validator;
        this.settings = settings;
    }

    /** Adds or updates a person per line, in order; returns how many were added and updated. */
    @Transactional
    public ImportPeopleResult importPeople(String sheetId, String user, String text) {
        List<PersonRequest> lines = parse(text == null ? "" : text,
                grades.defaultGrade(sheetId, settings.defaultGrade(sheetId)));
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to import");
        }
        Set<String> names = new HashSet<>();
        Set<Long> matched = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        List<Optional<Person>> targets = new ArrayList<>();
        int n = 0;
        for (PersonRequest line : lines) {
            n++;
            Optional<Person> existing = people.findByNameOrAlias(sheetId, line.name());
            if (!names.add(Person.keyOf(line.name()))
                    || existing.isPresent() && !matched.add(existing.get().getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "person " + n + ": name repeated");
            }
            String contact = line.contactValue();
            if (contact != null && !contacts.add(contact)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "person " + n + ": contact repeated");
            }
            if (existing.isPresent()) {
                Person person = existing.get();
                people.requireEditable(sheetId, person.getId(), person.getName(),
                        contact != null ? contact : person.getContact());
            } else {
                people.requireAddable(sheetId, line.name(), contact);
            }
            targets.add(existing);
        }
        // each goes through the person form's own add or edit; a refusal of any rolls back them all
        int added = 0;
        int updated = 0;
        for (int i = 0; i < lines.size(); i++) {
            PersonRequest line = lines.get(i);
            Optional<Person> existing = targets.get(i);
            if (existing.isPresent()) {
                Person person = existing.get();
                Integer terms = line.termsValue() != null ? line.termsValue() : person.getTerms();
                String contact = line.contactValue() != null ? line.contactValue() : person.getContact();
                people.update(sheetId, user, person.getId(), person.getVersion(), person.getName(),
                        line.grade(), "", terms, contact);
                updated++;
            } else {
                people.add(sheetId, user, line.name(), line.grade(), line.termsValue(), line.contactValue());
                added++;
            }
        }
        return new ImportPeopleResult(added, updated);
    }

    /** The lines as person forms, each passing the form's field rules; else 400. */
    private List<PersonRequest> parse(String text, String defaultGrade) {
        List<PersonRequest> lines = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", 4);
            if (f.length < 2) {
                throw refused(n, "expected name,grade,terms,contact");
            }
            PersonRequest request = new PersonRequest(f[0].strip(),
                    f[1].isBlank() ? defaultGrade : f[1].strip(), null, null,
                    f.length > 2 ? f[2] : "", null, f.length > 3 ? f[3] : "", null);
            if (!validator.validate(request).isEmpty()) {
                throw refused(n, "not a valid person");
            }
            lines.add(request);
        }
        return lines;
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
