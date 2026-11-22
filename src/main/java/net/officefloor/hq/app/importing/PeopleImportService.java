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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import people: each line {@code name,grade,terms,contact} (terms and contact may be absent or
 * blank; blank lines are skipped) adds a person, in order, exactly as the person form would add
 * them, each change followed by its own rollup. Every line is checked first under the person
 * form's rules, and a name or contact repeated within the import is refused too: if any line is
 * refused, nothing is added and nothing is written.
 */
@Service
public class PeopleImportService {

    private static final int MAX_NAME = 200;
    private static final int MAX_CONTACT = 200;
    /** Terms as the person form takes them: blank, or a whole number of days 0 to 9999. */
    private static final Pattern TERMS = Pattern.compile("\\d{1,4}");

    private record Line(String name, Grade grade, Integer terms, String contact) {
    }

    private final PersonService people;
    private final RollupService rollup;

    public PeopleImportService(PersonService people, RollupService rollup) {
        this.people = people;
        this.rollup = rollup;
    }

    /** Adds a person per imported line; the number added. */
    @Transactional
    public int importPeople(String sheet, String user, String text) {
        List<Line> lines = parse(sheet, text);
        for (Line l : lines) {
            rollup.change(sheet, user, () -> people.add(sheet, user, l.name(), l.grade(), l.terms(), l.contact()));
        }
        return lines.size();
    }

    private List<Line> parse(String sheet, String text) {
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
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
                grade = Grade.valueOf(f[1].strip());
            } catch (IllegalArgumentException e) {
                throw new ImportRefusedException("Line " + n + " has no grade A, B or C");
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
            try {
                people.requireAddable(sheet, name, contact);
            } catch (RuntimeException e) {
                throw new ImportRefusedException("Line " + n + ": " + e.getMessage());
            }
            lines.add(new Line(name, grade, terms, contact));
        }
        if (lines.isEmpty()) {
            throw new ImportRefusedException("Import at least one line");
        }
        return lines;
    }
}
