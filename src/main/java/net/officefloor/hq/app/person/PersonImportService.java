package net.officefloor.hq.app.person;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import net.officefloor.hq.app.access.ViewerGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The import box: lines of name,grade,terms,contact (terms and contact may be absent or blank), each a
 * person added as the person form adds them. Every line is checked first by the form's rules, and a
 * name or contact repeated within the import is refused; when any line fails nothing is added,
 * otherwise every person is added, in order.
 */
@Service
public class PersonImportService {

    private static final Pattern GRADE = Pattern.compile("\\s*[ABC]\\s*");
    private static final Pattern TERMS = Pattern.compile("\\s*(\\d{1,5})?\\s*");
    private static final int MAX = 200;

    private record Line(String name, String grade, Integer terms, String contact) {
    }

    private final PersonService people;
    private final ViewerGuard viewers;

    public PersonImportService(PersonService people, ViewerGuard viewers) {
        this.people = people;
        this.viewers = viewers;
    }

    /** Add a person per imported line, all or none: how many were added. */
    @Transactional
    public int importPeople(String sheetId, String user, String text) {
        viewers.requireEditor(sheetId, user);
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) {
                continue;
            }
            Line line = parse(raw);
            if (!names.add(Person.keyOf(line.name()))) {
                throw new InvalidImportException("The name " + line.name().trim() + " is given twice");
            }
            String contact = Person.contactOf(line.contact());
            if (contact != null && !contacts.add(contact)) {
                throw new InvalidImportException("The contact " + contact + " is given twice");
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            throw new InvalidImportException("Nothing to import: give one line of name,grade,terms,contact per person");
        }
        // each add checks the name, aliases and contact against the sheet (and its tree); a refusal
        // rolls the whole import back, and the audit lines are written only once it commits
        for (Line line : lines) {
            people.add(sheetId, user, line.name(), line.grade(), line.terms(), line.contact());
        }
        return lines.size();
    }

    private Line parse(String raw) {
        String[] f = raw.split(",", -1);
        if (f.length < 2 || f.length > 4 || f[0].isBlank()) {
            throw new InvalidImportException("Not name,grade,terms,contact: " + raw);
        }
        if (f[0].length() > MAX) {
            throw new InvalidImportException("A name is at most " + MAX + " characters");
        }
        if (!GRADE.matcher(f[1]).matches()) {
            throw new InvalidImportException("Not a grade of A, B or C: " + f[1]);
        }
        String terms = f.length > 2 ? f[2] : "";
        if (!TERMS.matcher(terms).matches()) {
            throw new InvalidImportException("Not terms in days: " + terms);
        }
        String contact = f.length > 3 ? f[3] : "";
        if (contact.length() > MAX) {
            throw new InvalidImportException("A contact is at most " + MAX + " characters");
        }
        return new Line(f[0], f[1].trim(), PersonController.parseTerms(terms), contact);
    }
}
