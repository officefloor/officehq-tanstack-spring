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
 *  or blank), each a person added as the person form would add them. Every line is checked with the
 *  person form's rules first, and a name or contact repeated within the paste is refused; the whole
 *  import is one change, so one refused line refuses it all and (audit being written on commit)
 *  records nothing. */
@Service
public class ImportPeopleService {

    /** How many people the import added. */
    public record Result(int added) {}

    private final SheetService sheets;
    private final PersonService people;
    private final PersonRepository personRepository;
    private final PersonAliasRepository aliases;
    private final Validator validator;

    public ImportPeopleService(SheetService sheets, PersonService people, PersonRepository personRepository,
            PersonAliasRepository aliases, Validator validator) {
        this.sheets = sheets;
        this.people = people;
        this.personRepository = personRepository;
        this.aliases = aliases;
        this.validator = validator;
    }

    @Transactional
    public Result importPeople(String sheetId, String user, String text) {
        sheets.lock(sheetId, user);
        List<PersonController.PersonRequest> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        int number = 0;
        for (String raw : text.split("\\r?\\n|\\r")) {
            number++;
            if (raw.isBlank()) {
                continue;
            }
            PersonController.PersonRequest p = parse(number, raw);
            String name = p.name().strip();
            if (!names.add(name.toUpperCase(Locale.ROOT))) {
                throw refused(HttpStatus.CONFLICT, "line " + number + ": name repeated in the import");
            }
            if (personRepository.existsBySheetIdAndNameIgnoreCase(sheetId, name)
                    || aliases.existsBySheetIdAndAliasIgnoreCase(sheetId, name)
                    || people.usedInTree(sheetId, name)) {
                throw refused(HttpStatus.CONFLICT, "line " + number + ": name already in use on this sheet");
            }
            String contact = PersonService.contactKey(p.contact());
            if (contact != null) {
                if (!contacts.add(contact)) {
                    throw refused(HttpStatus.CONFLICT, "line " + number + ": contact repeated in the import");
                }
                if (personRepository.existsBySheetIdAndContact(sheetId, contact)) {
                    throw refused(HttpStatus.CONFLICT, "line " + number + ": contact already in use on this sheet");
                }
            }
            lines.add(p);
        }
        if (lines.isEmpty()) {
            throw refused(HttpStatus.BAD_REQUEST, "nothing to import");
        }
        for (PersonController.PersonRequest p : lines) {
            people.add(sheetId, user, p.name(), p.grade(), p.terms(), p.contact());
        }
        return new Result(lines.size());
    }

    private PersonController.PersonRequest parse(int number, String raw) {
        String[] f = raw.split(",", -1);
        if (f.length < 2 || f.length > 4) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " needs name,grade,terms,contact");
        }
        String name = f[0].strip();
        String grade = f[1].strip();
        String t = f.length > 2 ? f[2].strip() : "";
        String contact = f.length > 3 ? f[3].strip() : "";
        Integer terms;
        try {
            terms = t.isEmpty() ? null : Integer.valueOf(t);
        } catch (NumberFormatException e) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " has bad terms");
        }
        PersonController.PersonRequest p = new PersonController.PersonRequest(name, grade, null, terms,
                contact.isEmpty() ? null : contact, null);
        if (!validator.validate(p).isEmpty()) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " is not a valid person");
        }
        return p;
    }

    private static ResponseStatusException refused(HttpStatus status, String why) {
        return new ResponseStatusException(status, why);
    }
}
