package net.officefloor.hq.app.paste;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The paste box: each line {@code name,amount,date,note} (the note may hold commas; a blank date takes
 * the sheet's entry date, else its today; the note may be absent; a note ending in {@code " #<ref>"} gives
 * the claim that external reference, not part of the note) adds a DRAFT claim for the named person, in order. Every
 * line is checked with the claim form's rules first; the whole paste is one change, so if any line is
 * refused nothing is added and nothing is written.
 */
@Service
public class PasteService {

    /** The claim form's amount rule. */
    private static final Pattern AMOUNT = Pattern.compile("-?\\d+(\\.\\d{1,2})?");
    private static final int MAX_NOTE = 1000;

    private static final int MAX_REF = 120;

    private record Line(Person person, BigDecimal amount, LocalDate date, String note, String ref) {
    }

    private final PersonRepository people;
    private final ClaimService claims;

    public PasteService(PersonRepository people, ClaimService claims) {
        this.people = people;
        this.claims = claims;
    }

    /** Add a DRAFT claim per pasted line; how many were added. */
    @Transactional
    public int paste(String sheetId, String text, String by) {
        List<Line> lines = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            lines.add(parse(sheetId, raw, n));
        }
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to paste");
        }
        // the service's own rules (closed period, retirement, corrections) are checked as each is added;
        // a refusal rolls the whole paste back
        for (Line l : lines) {
            claims.add(sheetId, l.person().getId(), l.amount(), l.date(), l.note(), null, l.ref(), by);
        }
        return lines.size();
    }

    private Line parse(String sheetId, String raw, int n) {
        String[] f = raw.split(",", 4);
        if (f.length < 2) {
            throw refused(n, "a line is name,amount,date,note");
        }
        String name = f[0].trim();
        if (name.isEmpty()) {
            throw refused(n, "a name is required");
        }
        Person person = people.findBySheetIdAndNameIgnoreCase(sheetId, name)
                .orElseThrow(() -> refused(n, name + " is not on the sheet"));
        String amountText = f[1].trim();
        if (!AMOUNT.matcher(amountText).matches()) {
            throw refused(n, "the amount must have up to two decimals");
        }
        BigDecimal amount = new BigDecimal(amountText).setScale(2, RoundingMode.UNNECESSARY);
        LocalDate date = null;
        if (f.length > 2 && !f[2].isBlank()) {
            try {
                date = LocalDate.parse(f[2].trim());
            } catch (DateTimeParseException e) {
                throw refused(n, "the date must be yyyy-mm-dd");
            }
        }
        String note = f.length > 3 ? f[3].trim() : "";
        String ref = null;
        // a note ending in " #<reference>" gives the claim that reference, which is not part of the note
        int hash = note.lastIndexOf(" #");
        if (hash >= 0 && !note.substring(hash + 2).isBlank()) {
            ref = note.substring(hash + 2).trim();
            note = note.substring(0, hash).trim();
            if (ref.length() > MAX_REF) {
                throw refused(n, "the reference is too long");
            }
        }
        if (note.length() > MAX_NOTE) {
            throw refused(n, "the note is too long");
        }
        return new Line(person, amount, date, note, ref);
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
