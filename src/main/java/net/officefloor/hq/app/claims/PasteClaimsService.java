package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The paste box: lines of {@code name,amount,date,note} — the note may hold commas, the date may be blank (the
 * sheet's today) and the note may be absent — each adding a DRAFT claim, in order, for the named person on the sheet
 * (matched trimmed and ignoring case). A note ending in {@code " #<reference>"} gives the claim that external reference
 * (that part is not part of the note); a reference already used on the sheet, or by an earlier line of the paste
 * (ignoring case), refuses the paste. Every line is held to the claim form's rules: all lines are parsed first, then
 * all are added in one transaction, so any refused line refuses the whole paste and writes nothing.
 */
@Service
public class PasteClaimsService {

    private static final Pattern AMOUNT = Pattern.compile("\\s*-?\\d{1,10}(\\.\\d{1,2})?\\s*");
    private static final Pattern DATE = Pattern.compile("\\s*(\\d{4}-\\d{2}-\\d{2})?\\s*");
    private static final int MAX_NOTE = 1000;
    private static final int MAX_REF = 200;
    /** What marks the reference at the end of a note: a space and a hash. */
    private static final String REF_MARK = " #";

    private record Line(long personId, BigDecimal amount, String date, String note, String ref) {}

    private final PersonRepository people;
    private final ClaimService claimService;

    public PasteClaimsService(PersonRepository people, ClaimService claimService) {
        this.people = people;
        this.claimService = claimService;
    }

    /** Add a DRAFT claim per line; how many were added. Refused (400/409, nothing written) when any line fails. */
    @Transactional
    public int paste(String sheetId, String user, String text) {
        List<Line> lines = new ArrayList<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) continue;
            lines.add(parse(sheetId, raw));
        }
        if (lines.isEmpty()) throw refused(HttpStatus.BAD_REQUEST, "nothing to paste");
        // a reference given twice within the paste refuses it (one already on the sheet is refused by the add)
        Set<String> refs = new HashSet<>();
        for (Line l : lines) {
            if (l.ref() != null && !refs.add(Claim.keyOf(l.ref()))) {
                throw refused(HttpStatus.CONFLICT, "a reference is given twice in the paste");
            }
        }
        for (Line l : lines) {
            claimService.add(sheetId, user, l.personId(), l.amount(), l.date(), l.note(), null, l.ref());
        }
        return lines.size();
    }

    private Line parse(String sheetId, String raw) {
        String[] parts = raw.split(",", 4);
        if (parts.length < 2) throw refused(HttpStatus.BAD_REQUEST, "a line needs a name and an amount");
        String name = parts[0].trim();
        if (name.isEmpty()) throw refused(HttpStatus.BAD_REQUEST, "a line needs a name");
        if (!AMOUNT.matcher(parts[1]).matches()) throw refused(HttpStatus.BAD_REQUEST, "not an amount");
        String date = parts.length > 2 ? parts[2] : "";
        if (!DATE.matcher(date).matches()) throw refused(HttpStatus.BAD_REQUEST, "not a date");
        String note = parts.length > 3 ? parts[3].trim() : "";
        String ref = null;
        int mark = note.lastIndexOf(REF_MARK);
        if (mark >= 0) {
            String given = ClaimService.refOf(note.substring(mark + REF_MARK.length()));
            if (given != null) {
                ref = given;
                note = note.substring(0, mark).trim();
            }
        }
        if (note.length() > MAX_NOTE) throw refused(HttpStatus.BAD_REQUEST, "note too long");
        if (ref != null && ref.length() > MAX_REF) throw refused(HttpStatus.BAD_REQUEST, "reference too long");
        Person person = people.findByName(sheetId, name)
                .orElseThrow(() -> refused(HttpStatus.CONFLICT, "no one of that name on the sheet"));
        return new Line(person.getId(), new BigDecimal(parts[1].trim()), date, note, ref);
    }

    private static ResponseStatusException refused(HttpStatus status, String reason) {
        return new ResponseStatusException(status, reason);
    }
}
