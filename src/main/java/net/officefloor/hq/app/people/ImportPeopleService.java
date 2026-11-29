package net.officefloor.hq.app.people;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The people import box: lines of {@code name,grade,terms,contact} (terms and contact may be absent or blank), each
 * (a blank grade: the sheet's default grade) adding a person, in order, exactly as the person form would (PERSON_ADDED with the same fields) — or, when the name
 * matches a person on the sheet (by name or alias, ignoring case), updating them as the person form would
 * (PERSON_EDITED): grade from the sheet's today, terms and contact set only when the line gives them. Every line is held
 * to the person form's rules, and a name or contact given twice within the paste (trimmed, ignoring case) refuses it:
 * all lines are parsed first, then all are added in one transaction, so any refused line writes nothing.
 */
@Service
public class ImportPeopleService {

    private static final int MAX_NAME = 200;
    private static final int MAX_CONTACT = 200;
    private static final int MAX_TERMS = 20;

    private record Line(String name, Grade grade, String terms, String contact) {}

    private final PersonService people;
    private final SheetGradeRepository sheetGrades;
    private final net.officefloor.hq.app.settings.SettingService settings;

    public ImportPeopleService(PersonService people, net.officefloor.hq.app.settings.SettingService settings,
                               SheetGradeRepository sheetGrades) {
        this.sheetGrades = sheetGrades;
        this.settings = settings;
        this.people = people;
    }

    /** How many lines added a person and how many updated one already on the sheet. */
    public record Result(int added, int updated) {}

    /** Add a person per line, or update the person on the sheet the line names (by name or alias); how many were
     *  added and updated. Refused (400/409, nothing written) when any line fails. */
    @Transactional
    public Result importPeople(String sheetId, String user, String text) {
        List<Line> lines = new ArrayList<>();
        Grade defaultGrade = settings.defaultGrade(sheetId);
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) continue;
            lines.add(parse(raw, defaultGrade));
        }
        if (lines.isEmpty()) throw refused(HttpStatus.BAD_REQUEST, "nothing to import");
        for (Line l : lines) {
            if (!GradeService.isGradeOf(sheetGrades, sheetId, l.grade())) throw refused(HttpStatus.BAD_REQUEST, "not a grade");
        }
        Set<String> names = new HashSet<>();
        Set<String> contacts = new HashSet<>();
        for (Line l : lines) {
            if (!names.add(l.name().toLowerCase(Locale.ROOT))) {
                throw refused(HttpStatus.CONFLICT, "a name is given twice in the paste");
            }
            if (l.contact() != null && !contacts.add(l.contact().trim().toLowerCase(Locale.ROOT))) {
                throw refused(HttpStatus.CONFLICT, "a contact is given twice in the paste");
            }
        }
        // the person each line updates (null: the line adds); one person named twice (by name and alias) refuses it
        List<Person> matches = new ArrayList<>();
        Set<Long> matched = new HashSet<>();
        for (Line l : lines) {
            Person p = people.findByNameOrAlias(sheetId, l.name()).orElse(null);
            if (p != null && !matched.add(p.getId())) {
                throw refused(HttpStatus.CONFLICT, "a person is named twice in the paste");
            }
            matches.add(p);
        }
        int added = 0;
        int updated = 0;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            Person p = matches.get(i);
            if (p == null) {
                people.add(sheetId, user, l.name(), l.grade(), l.terms(), l.contact());
                added++;
            } else {
                // as the person form would save them: name kept, grade from the sheet's today, terms and contact set
                // only when the line gives them
                Person current = people.findById(sheetId, p.getId());
                String terms = l.terms() != null ? l.terms()
                        : PersonService.termsText(current.getTerms());
                String contact = l.contact() != null ? l.contact() : current.getContact();
                people.update(sheetId, user, current.getId(), current.getVersion(), current.getName(), l.grade(),
                        null, terms, contact);
                updated++;
            }
        }
        return new Result(added, updated);
    }

    private Line parse(String raw, Grade defaultGrade) {
        String[] parts = raw.split(",", 4);
        if (parts.length < 2) throw refused(HttpStatus.BAD_REQUEST, "a line needs a name and a grade");
        String name = parts[0].trim();
        if (name.isEmpty() || name.length() > MAX_NAME) throw refused(HttpStatus.BAD_REQUEST, "a line needs a name");
        Grade grade;
        try {
            grade = parts[1].isBlank() ? defaultGrade : Grade.valueOf(parts[1].trim());
        } catch (IllegalArgumentException e) {
            throw refused(HttpStatus.BAD_REQUEST, "not a grade");
        }
        String terms = parts.length > 2 ? parts[2] : "";
        if (terms.length() > MAX_TERMS || !(terms.isBlank() || terms.trim().matches("\\d{1,4}"))) {
            throw refused(HttpStatus.BAD_REQUEST, "the terms are a number of days");
        }
        String contact = parts.length > 3 ? parts[3] : "";
        if (contact.length() > MAX_CONTACT) throw refused(HttpStatus.BAD_REQUEST, "contact too long");
        return new Line(name, grade, terms.isBlank() ? null : terms.trim(), contact.isBlank() ? null : contact);
    }

    private static ResponseStatusException refused(HttpStatus status, String reason) {
        return new ResponseStatusException(status, reason);
    }
}
