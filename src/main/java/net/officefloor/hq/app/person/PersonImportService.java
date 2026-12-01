package net.officefloor.hq.app.person;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.grade.GradeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The import box: lines of name,grade,terms,contact (terms and contact may be absent or blank), each a
 * person added as the person form adds them — or, when the name matches a person on the sheet (by name
 * or alias, as names are compared), that person updated as the person editor saves them: the grade
 * recorded from the sheet's today, and the terms and contact set when the line gives them. Every line
 * is checked first (a blank grade is the sheet's default grade, A while that grade is retired) by the form's rules, and a name, person or contact repeated within the import is
 * refused; when any line fails nothing is imported, otherwise every line is applied, in order.
 */
@Service
public class PersonImportService {

    private static final Pattern GRADE = Pattern.compile("\\s*([A-Z]{1,3})?\\s*");
    private static final Pattern TERMS = Pattern.compile("\\s*(\\d{1,5})?\\s*");
    private static final int MAX = 200;

    private record Line(String name, String grade, Integer terms, String contact) {
    }

    /** How many people an import added, and how many it updated. */
    public record Result(int added, int updated) {
    }

    private final PersonService people;
    private final PersonRepository repository;
    private final ViewerGuard viewers;
    private final AccessService access;
    private final GradeService grades;

    public PersonImportService(PersonService people, PersonRepository repository, ViewerGuard viewers,
            AccessService access, GradeService grades) {
        this.grades = grades;
        this.access = access;
        this.people = people;
        this.repository = repository;
        this.viewers = viewers;
    }

    /** Add or update a person per imported line, all or none: how many were added and updated. */
    @Transactional
    public Result importPeople(String sheetId, String user, String text) {
        viewers.requireEditor(sheetId, user);
        String defaultGrade = grades.choosableDefault(sheetId, access.defaultGrade(sheetId));
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) {
                continue;
            }
            Line line = parse(raw, defaultGrade);
            if (!grades.isGrade(sheetId, line.grade())) {
                throw new InvalidImportException("Not a grade of the sheet: " + line.grade());
            }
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
        // a line naming a person on the sheet (by name or alias) updates them as their editor would
        Set<Long> matched = new HashSet<>();
        int added = 0;
        int updated = 0;
        for (Line line : lines) {
            Person existing = repository.findBySheetIdAndNameOrAlias(sheetId, line.name()).orElse(null);
            if (existing == null) {
                people.add(sheetId, user, line.name(), line.grade(), line.terms(), line.contact());
                added++;
                continue;
            }
            if (!matched.add(existing.getId())) {
                throw new InvalidImportException("The person " + existing.getName() + " is given twice");
            }
            Integer terms = line.terms() != null ? line.terms() : existing.getTerms();
            String contact = Person.contactOf(line.contact()) != null ? line.contact() : existing.getContact();
            people.update(sheetId, user, existing.getId(), existing.getVersion(), existing.getName(),
                    line.grade(), null, line.terms() != null, terms, null, contact, null);
            updated++;
        }
        return new Result(added, updated);
    }

    private Line parse(String raw, String defaultGrade) {
        String[] f = raw.split(",", -1);
        if (f.length < 2 || f.length > 4 || f[0].isBlank()) {
            throw new InvalidImportException("Not name,grade,terms,contact: " + raw);
        }
        if (f[0].length() > MAX) {
            throw new InvalidImportException("A name is at most " + MAX + " characters");
        }
        if (!GRADE.matcher(f[1]).matches()) {
            throw new InvalidImportException("Not a grade: " + f[1]);
        }
        String terms = f.length > 2 ? f[2] : "";
        if (!TERMS.matcher(terms).matches()) {
            throw new InvalidImportException("Not terms in days: " + terms);
        }
        String contact = f.length > 3 ? f[3] : "";
        if (contact.length() > MAX) {
            throw new InvalidImportException("A contact is at most " + MAX + " characters");
        }
        return new Line(f[0], f[1].isBlank() ? defaultGrade : f[1].trim(), PersonController.parseTerms(terms), contact);
    }
}
