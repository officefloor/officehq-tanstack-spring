package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.List;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The paste box: lines of name,amount,date,note, each a DRAFT claim for the named person. The date
 * may be blank (the sheet's today), the note may be absent and may hold commas. Every line is checked
 * with the claim form's rules; the whole paste is one transaction, so a refused line adds nothing and
 * writes no audit record. A note may end with {@code " #<reference>"}: that part is the claim's external
 * reference, not part of the note; a reference already used on the sheet, or by an earlier line of the
 * paste, compared without regard to case, refuses the whole paste.
 */
@Service
public class PasteService {

    private static final int MAX_NOTE = 1000;
    private static final int MAX_REF = 200;
    private static final int MAX_INTEGER_DIGITS = 12;
    private static final int MAX_FRACTION_DIGITS = 2;

    private record Line(Person person, BigDecimal amount, LocalDate date, String note, String ref) {
    }

    private final PersonRepository people;
    private final ClaimService claims;

    public PasteService(PersonRepository people, ClaimService claims) {
        this.people = people;
        this.claims = claims;
    }

    @Transactional
    public int paste(String sheetId, String user, String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            if (raw.isBlank()) {
                continue;
            }
            lines.add(parse(sheetId, raw));
        }
        if (lines.isEmpty()) {
            throw refused("Nothing to add");
        }
        Set<String> refs = new HashSet<>();
        for (Line l : lines) {
            if (l.ref() != null && !refs.add(l.ref().toLowerCase(Locale.ROOT))) {
                throw ClaimService.refUsed();
            }
        }
        // The claim service applies the rest of the claim form's rules (retirement, closed periods,
        // corrections); any refusal rolls the whole paste back.
        for (Line l : lines) {
            claims.add(sheetId, user, l.person().getId(), l.amount(), l.date(), l.note(), null, l.ref());
        }
        return lines.size();
    }

    private Line parse(String sheetId, String raw) {
        String[] parts = raw.split(",", 4);
        if (parts.length < 2) {
            throw refused("A line needs at least a name and an amount");
        }
        String name = parts[0].trim();
        if (name.isEmpty()) {
            throw refused("A line needs a name");
        }
        Person person = people.findBySheetIdAndNameIgnoreCase(sheetId, name)
                .orElseThrow(() -> refused("No one named " + name + " is on the sheet"));
        BigDecimal amount = amount(parts[1].trim());
        LocalDate date = parts.length < 3 || parts[2].isBlank() ? null : date(parts[2].trim());
        String note = parts.length < 4 ? "" : parts[3].trim();
        String ref = null;
        int hash = note.lastIndexOf(" #");
        if (hash >= 0 && !note.substring(hash + 2).isBlank()) {
            ref = note.substring(hash + 2).trim();
            note = note.substring(0, hash).trim();
        }
        if (ref != null && ref.length() > MAX_REF) {
            throw refused("A reference is too long");
        }
        if (note.length() > MAX_NOTE) {
            throw refused("A note is too long");
        }
        return new Line(person, amount, date, note, ref);
    }

    private static BigDecimal amount(String text) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw refused("Not an amount: " + text);
        }
        BigDecimal stripped = amount.stripTrailingZeros();
        int fraction = Math.max(stripped.scale(), 0);
        int integer = stripped.precision() - stripped.scale();
        if (fraction > MAX_FRACTION_DIGITS || integer > MAX_INTEGER_DIGITS) {
            throw refused("An amount has at most two decimals");
        }
        return amount;
    }

    private static LocalDate date(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw refused("Not a date: " + text);
        }
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
