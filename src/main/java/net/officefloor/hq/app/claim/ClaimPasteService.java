package net.officefloor.hq.app.claim;

import net.officefloor.hq.app.access.ViewerGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The paste box: lines of name,amount,date,note, each a DRAFT claim for the person named (a name on
 * the sheet, matched as names are compared). The date may be blank (the sheet's today); the note may
 * be absent and may hold commas. Every line is checked first by the claim form's rules; when any
 * line fails nothing is added, otherwise every claim is added, in order.
 */
@Service
public class ClaimPasteService {

    /** The claim form's amount: 0.00 or more (a paste names no correction), up to two decimals. */
    private static final Pattern AMOUNT = Pattern.compile("\\s*\\d{1,15}(\\.\\d{1,2})?\\s*");
    private static final Pattern DATE = Pattern.compile("\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*");
    private static final int MAX_NOTE = 1000;

    /** A note's end giving the claim's reference: a space, a hash, then the reference. */
    private static final Pattern REF_AT_END = Pattern.compile("(?s)(.*) #([^#]*)");

    private record Line(Person person, BigDecimal amount, LocalDate date, String note, String ref) {
    }

    private final ClaimService claims;
    private final PersonRepository people;

    private final ViewerGuard viewers;

    public ClaimPasteService(ClaimService claims, PersonRepository people, ViewerGuard viewers) {
        this.viewers = viewers;
        this.claims = claims;
        this.people = people;
    }

    /** Add a DRAFT claim per pasted line: how many were added. */
    @Transactional
    public int paste(String sheetId, String user, String text) {
        viewers.requireEditor(sheetId, user);
        List<Line> lines = new ArrayList<>();
        java.util.Set<String> refs = new java.util.HashSet<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) {
                continue;
            }
            Line line = parse(sheetId, raw);
            claims.requireAddable(sheetId, line.person(), line.amount(), line.date(), null);
            if (line.ref() != null) {
                // a reference used on the sheet, or earlier in the paste, refuses the whole paste
                claims.requireRefFree(sheetId, line.ref(), null);
                if (!refs.add(Claim.refKeyOf(line.ref()))) {
                    throw new DuplicateRefException(line.ref());
                }
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            throw new InvalidPasteException("Nothing to paste: give one line of name,amount,date,note per claim");
        }
        for (Line line : lines) {
            claims.add(sheetId, user, line.person().getId(), line.amount(), line.date(), line.note(),
                    null, line.ref());
        }
        return lines.size();
    }

    private Line parse(String sheetId, String raw) {
        String[] f = raw.split(",", 4);
        if (f.length < 2 || f[0].isBlank()) {
            throw new InvalidPasteException("Not name,amount,date,note: " + raw);
        }
        Person person = people.findBySheetIdAndNameKey(sheetId, Person.keyOf(f[0]))
                .orElseThrow(() -> new InvalidPasteException("No one named " + f[0].trim() + " on the sheet"));
        if (!AMOUNT.matcher(f[1]).matches()) {
            throw new InvalidPasteException("Not an amount of 0.00 or more with up to two decimals: " + f[1]);
        }
        BigDecimal amount = new BigDecimal(f[1].trim()).setScale(2);
        LocalDate date = null;
        if (f.length > 2 && !f[2].isBlank()) {
            if (!DATE.matcher(f[2]).matches()) {
                throw new InvalidPasteException("Not a date: " + f[2]);
            }
            try {
                date = LocalDate.parse(f[2].trim());
            } catch (DateTimeParseException e) {
                throw new InvalidPasteException("Not a date: " + f[2]);
            }
        }
        String note = f.length > 3 ? f[3] : "";
        if (note.length() > MAX_NOTE) {
            throw new InvalidPasteException("A note is at most " + MAX_NOTE + " characters");
        }
        String ref = null;
        java.util.regex.Matcher m = REF_AT_END.matcher(note.strip());
        if (m.matches() && Claim.refOf(m.group(2)) != null) {
            note = m.group(1);
            ref = Claim.refOf(m.group(2));
            if (ref.length() > 200) {
                throw new InvalidPasteException("A reference is at most 200 characters");
            }
        }
        return new Line(person, amount, date, note, ref);
    }
}
