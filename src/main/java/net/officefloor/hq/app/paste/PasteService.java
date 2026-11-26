package net.officefloor.hq.app.paste;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Paste claims: lines of {@code name,amount,date,note} each add a DRAFT claim, in order, for the
 * person of that name on the sheet (ignoring case and surrounding spaces). The date may be blank (the sheet's
 * entry date, else its today); the note may hold commas, or be absent. Every line is checked first by the claim
 * form's rules and all are added in one transaction: if any line is refused, nothing is added and
 * nothing is audited. A note ending in {@code " #<reference>"} gives the claim that external reference (not part of
 * its note), checked as the claim form checks it: one already used on the sheet, or repeated within the paste
 * (without regard to case), refuses the paste.
 */
@Service
public class PasteService {

    private static final String AMOUNT = "\\s*-?\\d{1,12}(\\.\\d{1,2})?\\s*";
    private static final int MAX_NOTE = 2000;

    /** One parsed line. */
    record Line(Person person, BigDecimal amount, LocalDate date, String note, String ref) {
    }

    private final PersonRepository people;
    private final ClaimService claims;
    private final SheetService sheets;
    private final PersonService personService;

    public PasteService(PersonRepository people, ClaimService claims, SheetService sheets, PersonService personService) {
        this.personService = personService;
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
    }

    /** Adds a claim per line; returns how many were added. */
    @Transactional
    public int paste(String sheetId, String text, String user) {
        sheets.get(sheetId);
        List<Line> lines = parse(sheetId, text);
        for (Line l : lines) {
            claims.add(sheetId, l.person().getId(), l.amount(), l.date(), l.note(), null, l.ref(), user);
        }
        return lines.size();
    }

    private List<Line> parse(String sheetId, String text) {
        List<Line> lines = new ArrayList<>();
        java.util.Set<String> refs = new java.util.HashSet<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n|\\r")) {
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", 4);
            if (f.length < 2) {
                throw refused("A line needs a name and an amount");
            }
            String name = f[0].strip();
            Person person = personService.findByNameOrAlias(sheetId, name)
                    .orElseThrow(() -> refused("No such person: " + name));
            if (!f[1].matches(AMOUNT)) {
                throw refused("Invalid amount: " + f[1].strip());
            }
            BigDecimal amount = new BigDecimal(f[1].strip()).setScale(2);
            LocalDate date = null;
            if (f.length > 2 && !f[2].isBlank()) {
                try {
                    date = LocalDate.parse(f[2].strip());
                } catch (DateTimeParseException e) {
                    throw refused("Invalid date: " + f[2].strip());
                }
            }
            String note = f.length > 3 ? f[3] : "";
            if (note.length() > MAX_NOTE) {
                throw refused("Note too long");
            }
            String ref = null;
            String stripped = note.strip();
            int mark = stripped.lastIndexOf(" #");
            if (mark >= 0) {
                ref = ClaimService.cleanRef(stripped.substring(mark + 2));
                if (ref != null) {
                    note = stripped.substring(0, mark);
                    if (!refs.add(ref.toLowerCase(java.util.Locale.ROOT))) {
                        throw refused("The reference " + ref + " is repeated in the paste");
                    }
                    try {
                        claims.requireRefUnused(sheetId, ref, null);
                    } catch (ResponseStatusException e) {
                        throw refused("The reference " + ref + " is already used on the sheet");
                    }
                }
            }
            lines.add(new Line(person, amount, date, note, ref));
        }
        if (lines.isEmpty()) {
            throw refused("Nothing to paste");
        }
        return lines;
    }

    private static ResponseStatusException refused(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }
}
