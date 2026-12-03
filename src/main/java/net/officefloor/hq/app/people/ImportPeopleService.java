package net.officefloor.hq.app.people;

import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Import people: each non-blank line is name,grade,terms,contact (terms and contact may be absent
 * or blank). Every line is checked first with the person form's rules — its field rules, a name
 * already used as a name or alias across the sheet's tree, a contact already in use — and a name
 * or contact repeated within the import is refused too. Any refusal (or no lines at all) adds
 * nothing (400/409). Otherwise each person is added in order exactly as the person form would add
 * them, as one change: the people and their records commit together.
 */
@Service
public class ImportPeopleService {

    private final PersonService people;
    private final Validator validator;

    public ImportPeopleService(PersonService people, Validator validator) {
        this.people = people;
        this.validator = validator;
    }

    /** Adds a person per line, in order; returns how many were added. */
    @Transactional
    public int importPeople(String sheetId, String user, String text) {
        List<PersonRequest> lines = parse(text == null ? "" : text);
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to import");
        }
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        int n = 0;
        for (PersonRequest line : lines) {
            n++;
            if (!names.add(Person.keyOf(line.name()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "person " + n + ": name repeated");
            }
            String contact = line.contactValue();
            if (contact != null && !contacts.add(contact)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "person " + n + ": contact repeated");
            }
            people.requireAddable(sheetId, line.name(), contact);
        }
        // each goes through the person form's own add; a refusal of any rolls back them all
        for (PersonRequest line : lines) {
            people.add(sheetId, user, line.name(), line.grade(), line.termsValue(), line.contactValue());
        }
        return lines.size();
    }

    /** The lines as person forms, each passing the form's field rules; else 400. */
    private List<PersonRequest> parse(String text) {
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
            PersonRequest request = new PersonRequest(f[0].strip(), f[1].strip(), null, null,
                    f.length > 2 ? f[2] : "", f.length > 3 ? f[3] : "");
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
