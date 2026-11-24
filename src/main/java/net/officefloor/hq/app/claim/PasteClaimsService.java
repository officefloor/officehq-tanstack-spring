package net.officefloor.hq.app.claim;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The paste box: lines of {@code name,amount,date,note} (the note may hold commas and may be
 *  absent; a blank date takes the sheet's today), each a DRAFT claim for the named person on the
 *  sheet (matched trimmed, ignoring case, as names are compared). A note ending in
 *  {@code " #<reference>"} gives the claim that external reference, which is not part of the note. Every line is checked with the
 *  claim form's rules; the whole paste is one change, so one refused line refuses it all and (audit
 *  being written on commit) records nothing. */
@Service
public class PasteClaimsService {

    /** How many claims the paste added. */
    public record Result(int added) {}

    private record Line(Person person, ClaimController.ClaimRequest claim) {}

    private final SheetService sheets;
    private final PersonRepository people;
    private final ClaimService claimService;
    private final Validator validator;

    public PasteClaimsService(SheetService sheets, PersonRepository people, ClaimService claimService,
            Validator validator) {
        this.sheets = sheets;
        this.people = people;
        this.claimService = claimService;
        this.validator = validator;
    }

    @Transactional
    public Result paste(String sheetId, String user, String text) {
        sheets.lock(sheetId, user);
        // Parse and check the form's rules for every line before adding any.
        List<Line> lines = new ArrayList<>();
        int number = 0;
        for (String raw : text.split("\\r?\\n|\\r")) {
            number++;
            if (raw.isBlank()) {
                continue;
            }
            lines.add(parse(sheetId, number, raw));
        }
        if (lines.isEmpty()) {
            throw refused(HttpStatus.BAD_REQUEST, "nothing to paste");
        }
        // The rules that depend on the sheet (closed periods, retirement) are checked as each is
        // added; one refusal rolls back the whole paste.
        for (Line l : lines) {
            claimService.add(sheetId, user, l.person().getId(), l.claim().amount(), l.claim().date(),
                    l.claim().note(), null, l.claim().ref());
        }
        return new Result(lines.size());
    }

    private Line parse(String sheetId, int number, String raw) {
        String[] f = raw.split(",", 4);
        if (f.length < 2) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " needs a name and an amount");
        }
        String name = f[0].strip();
        BigDecimal amount;
        LocalDate date;
        try {
            amount = new BigDecimal(f[1].strip());
            String d = f.length > 2 ? f[2].strip() : "";
            date = d.isEmpty() ? null : LocalDate.parse(d);
        } catch (NumberFormatException | DateTimeParseException e) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " has a bad amount or date");
        }
        String note = f.length > 3 ? f[3].strip() : "";
        String ref = null;
        int hash = note.lastIndexOf(" #");
        if (hash >= 0 && !note.substring(hash + 2).isBlank()) {
            ref = note.substring(hash + 2).strip();
            note = note.substring(0, hash).strip();
        }
        ClaimController.ClaimRequest claim = new ClaimController.ClaimRequest(amount, date, note, null, ref, null);
        Set<ConstraintViolation<ClaimController.ClaimRequest>> bad = validator.validate(claim);
        if (!bad.isEmpty()) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " is not a valid claim");
        }
        if (name.isEmpty()) {
            throw refused(HttpStatus.BAD_REQUEST, "line " + number + " needs a name");
        }
        Person person = people.findFirstBySheetIdAndNameIgnoreCase(sheetId, name)
                .orElseThrow(() -> refused(HttpStatus.NOT_FOUND, "line " + number + ": no such person"));
        return new Line(person, claim);
    }

    private static ResponseStatusException refused(HttpStatus status, String why) {
        return new ResponseStatusException(status, why);
    }
}
