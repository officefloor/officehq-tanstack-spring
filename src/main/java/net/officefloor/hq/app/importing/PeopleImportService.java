package net.officefloor.hq.app.importing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import net.officefloor.hq.app.person.Grade;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import people: each line {@code name,grade,terms,contact} (a blank grade is the sheet's default
 * grade; terms and contact may be absent or blank; blank lines are skipped) adds a person, or updates the person whose name or alias it
 * matches, in order, exactly as the person form would, each change followed by its own rollup. Every line is checked first under the person
 * form's rules, and a name or contact repeated within the import is refused too: if any line is
 * refused, nothing is added and nothing is written.
 */
@Service
public class PeopleImportService {

    private static final int MAX_NAME = 200;
    private static final int MAX_CONTACT = 200;
    /** Terms as the person form takes them: blank, or a whole number of days 0 to 9999. */
    private static final Pattern TERMS = Pattern.compile("\\d{1,4}");

    /** A parsed line; {@code personId} is the person it updates, or null when it adds. */
    private record Line(String name, Grade grade, Integer terms, String contact, Long personId) {
    }

    /** How many people were added and how many updated. */
    public record Result(int added, int updated) {
    }

    private final PersonService people;
    private final RollupService rollup;
    private final SheetService sheets;

    public PeopleImportService(PersonService people, RollupService rollup, SheetService sheets) {
        this.people = people;
        this.rollup = rollup;
        this.sheets = sheets;
    }

    /**
     * Adds a person per imported line, or updates the person the line's name matches (by name or
     * alias): their grade from the sheet's today, and their terms and contact when the line gives
     * them, exactly as the person form would. How many were added and how many updated.
     */
    @Transactional
    public Result importPeople(String sheet, String user, String text) {
        List<Line> lines = parse(sheet, text);
        int added = 0;
        int updated = 0;
        for (Line l : lines) {
            if (l.personId() == null) {
                rollup.change(sheet, user, () -> people.add(sheet, user, l.name(), l.grade(), l.terms(), l.contact()));
                added++;
            } else {
                rollup.change(sheet, user, () -> {
                    Person p = people.get(sheet, l.personId());
                    Integer terms = l.terms() != null ? l.terms() : p.termsOn(sheets.today(sheet));
                    return people.update(sheet, user, p.getId(), p.getVersion(), p.getName(), l.grade(), null,
                            terms, l.contact(), l.contact() != null);
                });
                updated++;
            }
        }
        return new Result(added, updated);
    }

    private List<Line> parse(String sheet, String text) {
        List<Line> lines = new ArrayList<>();
        Grade defaultGrade = sheets.defaultGrade(sheet);
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        Set<Long> updating = new HashSet<>();
        String[] all = (text == null ? "" : text).split("\\r?\\n");
        for (int i = 0; i < all.length; i++) {
            int n = i + 1;
            String raw = all[i];
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", -1);
            if (f.length < 2 || f.length > 4) {
                throw new ImportRefusedException("Line " + n + " must read name,grade,terms,contact");
            }
            String name = f[0].strip();
            if (name.isEmpty() || name.length() > MAX_NAME) {
                throw new ImportRefusedException("Line " + n + " needs a name of up to " + MAX_NAME + " characters");
            }
            Grade grade;
            try {
                String g = f[1].strip();
                grade = g.isEmpty() ? defaultGrade : Grade.valueOf(g);
            } catch (IllegalArgumentException e) {
                throw new ImportRefusedException("Line " + n + " has no grade of the sheet");
            }
            Integer terms = null;
            String t = f.length > 2 ? f[2].strip() : "";
            if (!t.isEmpty()) {
                if (!TERMS.matcher(t).matches()) {
                    throw new ImportRefusedException("Line " + n + " has terms that are not 0 to 9999 days");
                }
                terms = Integer.valueOf(t);
            }
            String contact = Person.contactOf(f.length > 3 ? f[3] : null);
            if (contact != null && contact.length() > MAX_CONTACT) {
                throw new ImportRefusedException("Line " + n + " has a contact that is too long");
            }
            if (!names.add(Person.keyOf(name))) {
                throw new ImportRefusedException("Line " + n + " repeats a name given earlier in the import");
            }
            if (contact != null && !contacts.add(contact)) {
                throw new ImportRefusedException("Line " + n + " repeats a contact given earlier in the import");
            }
            Long personId = people.findByNameOrAlias(sheet, name).map(Person::getId).orElse(null);
            if (personId != null && !updating.add(personId)) {
                throw new ImportRefusedException("Line " + n + " names a person given earlier in the import");
            }
            if (personId == null || PersonService.choosesGrade(people.get(sheet, personId), grade, null, sheets.today(sheet))) {
                try {
                    people.requireGradeOpen(sheet, grade);
                } catch (RuntimeException e) {
                    throw new ImportRefusedException("Line " + n + ": " + e.getMessage());
                }
            }
            try {
                if (personId == null) {
                    people.requireAddable(sheet, name, contact);
                } else {
                    people.requireEditable(sheet, personId, contact);
                }
            } catch (RuntimeException e) {
                throw new ImportRefusedException("Line " + n + ": " + e.getMessage());
            }
            lines.add(new Line(name, grade, terms, contact, personId));
        }
        if (lines.isEmpty()) {
            throw new ImportRefusedException("Import at least one line");
        }
        return lines;
    }
}
