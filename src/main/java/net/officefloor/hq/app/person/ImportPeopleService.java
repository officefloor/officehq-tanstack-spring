package net.officefloor.hq.app.person;

import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The people import box: lines of {@code name,grade,terms,contact} (terms and contact may be absent
 *  or blank; a blank grade takes the sheet's default grade), each a person added as the person form would add them, or, when the name matches a person on the
 *  sheet (by name or alias, as names are compared), that person updated as the person form would:
 *  their grade recorded from the sheet's today, their terms and contact set when the line gives them. Every line is checked with the
 *  person form's rules first, and a name or contact repeated within the paste is refused; the whole
 *  import is one change, so one refused line refuses it all and (audit being written on commit)
 *  records nothing. */
@Service
public class ImportPeopleService {

    /** How many people the import added, and how many it updated. */
    public record Result(int added, int updated) {}

    private final SheetService sheets;
    private final PersonService people;
    private final PersonRepository personRepository;
    private final PersonAliasRepository aliases;
    private final Validator validator;
    private final net.officefloor.hq.app.grade.GradeService grades;

    public ImportPeopleService(SheetService sheets, PersonService people, PersonRepository personRepository,
            PersonAliasRepository aliases, Validator validator, net.officefloor.hq.app.grade.GradeService grades) {
        this.grades = grades;
        this.sheets = sheets;
        this.people = people;
        this.personRepository = personRepository;
        this.aliases = aliases;
        this.validator = validator;
    }

    @Transactional
    public Result importPeople(String sheetId, String user, String text) {
        String defaultGrade = grades.defaultGrade(sheetId, sheets.lock(sheetId, user));
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<Long> matched = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        int number = 0;
        for (String raw : text.split("\\r?\\n|\\r")) {
            number++;
            if (raw.isBlank()) {
                continue;
            }
            PersonController.PersonRequest p = parse(number, raw, defaultGrade);
            String name = p.name().strip();
            if (!names.add(name.toUpperCase(Locale.ROOT))) {
                throw refused(HttpStatus.CONFLICT, "line " + number + ": name repeated in the import");
            }
            Person existing = people.findByNameOrAlias(sheetId, name).orElse(null);
            if (existing != null) {
                if (!matched.add(existing.getId())) {
                    throw refused(HttpStatus.CONFLICT, "line " + number + ": person repeated in the import");
                }
            } else if (people.usedInTree(sheetId, name)) {
                throw refused(HttpStatus.CONFLICT, "line " + number + ": name already in use on this sheet");
            }
            String contact = PersonService.contactKey(p.contact());
            if (contact != null) {
                if (!contacts.add(contact)) {
                    throw refused(HttpStatus.CONFLICT, "line " + number + ": contact repeated in the import");
                }
                boolean taken = existing == null
                        ? personRepository.existsBySheetIdAndContact(sheetId, contact)
                        : personRepository.existsBySheetIdAndContactAndIdNot(sheetId, contact, existing.getId());
                if (taken) {
                    throw refused(HttpStatus.CONFLICT, "line " + number + ": contact already in use on this sheet");
                }
            }
            lines.add(new Line(p, existing));
        }
        if (lines.isEmpty()) {
            throw refused(HttpStatus.BAD_REQUEST, "nothing to import");
        }
        int added = 0;
        int updated = 0;
        for (Line line : lines) {
            PersonController.PersonRequest p = line.request();
            if (line.existing() == null) {
                people.add(sheetId, user, p.name(), p.grade(), p.terms(), p.contact());
                added++;
            } else {
                Person e = line.existing();
                people.update(sheetId, user, e.getId(), e.getName(), p.grade(), null,
                        p.terms() != null ? p.terms() : e.getTerms(),
                        p.contact() != null ? p.contact() : e.getContact(), null);
                updated++;
            }
        }
        return new Result(added, updated);
    }

    /** A parsed line, and the person on the sheet it names (null: a new person). */
    private record Line(PersonController.PersonRequest request, Person existing) {}

    private PersonController.PersonRequest parse(int number, String raw, String defaultGrade) {
        String[] f = raw.split(",", -1);
        if (f.length < 2 || f.length > 4) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " needs name,grade,terms,contact");
        }
        String name = f[0].strip();
        // A blank grade takes the sheet's default grade.
        String grade = f[1].isBlank() ? defaultGrade : f[1].strip();
        String t = f.length > 2 ? f[2].strip() : "";
        String contact = f.length > 3 ? f[3].strip() : "";
        Integer terms;
        try {
            terms = t.isEmpty() ? null : Integer.valueOf(t);
        } catch (NumberFormatException e) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " has bad terms");
        }
        PersonController.PersonRequest p = new PersonController.PersonRequest(name, grade, null, terms, null,
                contact.isEmpty() ? null : contact, null, null);
        if (!validator.validate(p).isEmpty()) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " is not a valid person");
        }
        return p;
    }

    private static ResponseStatusException refused(HttpStatus status, String why) {
        return new ResponseStatusException(status, why);
    }
}
