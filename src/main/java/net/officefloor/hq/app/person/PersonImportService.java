package net.officefloor.hq.app.person;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.officefloor.hq.app.grade.GradeService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The people import box: each line {@code name,grade,terms,contact} (terms and contact may be absent or
 * blank; a blank grade is the sheet's default grade; blank lines are skipped) is applied in order. A line whose name matches a person on the sheet
 * (by name or alias, as names are compared) updates that person as the person form would: their grade
 * is recorded from the sheet's today, and their terms and contact are set when the line gives them (kept
 * otherwise). Any other line adds a person, as the person form would. Every line is checked with the
 * person form's rules first, a name, contact or person repeated within the paste being refused; the whole
 * import is one change, so if any line is refused nothing is added or updated and nothing is written.
 */
@Service
public class PersonImportService {

    private static final int MAX_NAME = 200;
    private static final int MAX_CONTACT = 200;

    private record Line(String name, String grade, Integer terms, String contact) {
    }

    private final PersonService people;
    private final PersonRepository repository;
    private final GradeService sheets;

    public PersonImportService(PersonService people, PersonRepository repository, GradeService sheets) {
        this.sheets = sheets;
        this.people = people;
        this.repository = repository;
    }

    /** What an import did: how many people it added and how many it updated. */
    public record Result(int added, int updated) {
    }

    /** Add or update a person per pasted line. */
    @Transactional
    public Result importPeople(String sheetId, String text, String by) {
        List<Line> lines = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        int n = 0;
        String defaultGrade = null;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            Line l = parse(raw, n);
            if (l.grade() == null) {
                if (defaultGrade == null) {
                    defaultGrade = sheets.defaultGrade(sheetId);
                }
                l = new Line(l.name(), defaultGrade, l.terms(), l.contact());
            }
            if (!names.add(PersonService.key(l.name()))) {
                throw refused(n, l.name() + " is repeated in the paste");
            }
            if (l.contact() != null && !contacts.add(l.contact())) {
                throw refused(n, l.contact() + " is repeated in the paste");
            }
            lines.add(l);
        }
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to import");
        }
        // match every line to the person it names before anything changes, so one line's change cannot
        // alter which person a later line means
        List<Person> matches = new ArrayList<>();
        Set<Long> matched = new HashSet<>();
        n = 0;
        for (Line l : lines) {
            n++;
            Person p = repository.findBySheetIdAndNameOrAlias(sheetId, l.name()).orElse(null);
            if (p != null && !matched.add(p.getId())) {
                throw refused(n, p.getName() + " is named twice in the paste");
            }
            matches.add(p);
        }
        // the sheet's own rules (names, aliases, contacts in use) are checked as each is applied; a refusal
        // rolls the whole import back, writing nothing
        int added = 0;
        int updated = 0;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            Person p = matches.get(i);
            if (p == null) {
                people.add(sheetId, l.name(), l.grade(), l.terms(), l.contact(), by);
                added++;
            } else {
                people.edit(sheetId, p.getId(), p.getVersion(), p.getName(), l.grade(), null,
                        l.terms() != null ? l.terms() : p.getTerms(),
                        l.contact() != null ? l.contact() : p.getContact(), by);
                updated++;
            }
        }
        return new Result(added, updated);
    }

    private static Line parse(String raw, int n) {
        String[] f = raw.split(",", 4);
        if (f.length < 2) {
            throw refused(n, "a line is name,grade,terms,contact");
        }
        String name = f[0].trim();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw refused(n, "a name is required, up to " + MAX_NAME + " characters");
        }
        String grade = f[1].trim();
        if (grade.isEmpty()) {
            grade = null;
        } else if (!grade.matches("[A-Z]{1,3}")) {
            throw refused(n, "the grade must be one of the sheet's grades, or blank for the sheet's default grade");
        }
        Integer terms = null;
        if (f.length > 2 && !f[2].isBlank()) {
            String t = f[2].trim();
            if (!t.matches("\\d{1,5}") || Integer.parseInt(t) > 36500) {
                throw refused(n, "terms must be 0 to 36500 days, or blank");
            }
            terms = Integer.valueOf(t);
        }
        String contact = null;
        if (f.length > 3 && !f[3].isBlank()) {
            if (f[3].length() > MAX_CONTACT) {
                throw refused(n, "the contact is too long");
            }
            contact = f[3].trim().toLowerCase(Locale.ROOT);
        }
        return new Line(name, grade, terms, contact);
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
