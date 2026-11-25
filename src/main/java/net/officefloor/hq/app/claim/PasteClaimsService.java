package net.officefloor.hq.app.claim;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The paste box: lines of {@code name,amount,date,note} (the note may hold commas and may be
 *  absent; a blank date takes the sheet's today), each a DRAFT claim for the named person on the
 *  sheet (by name or alias, matched trimmed, ignoring case, as names are compared). A note ending in
 *  {@code " #<reference>"} gives the claim that external reference, which is not part of the note. Every line is checked with the
 *  claim form's rules; the whole paste is one change, so one refused line refuses it all and (audit
 *  being written on commit) records nothing.
 *
 *  Each pasted claim then goes OPEN, opened by the user as the open button would (unnumbered until
 *  settled); any refusal the open button gives refuses the whole paste. A line whose person, date and
 *  note match one of the person's claims as they stood before the paste (not void or deleted)
 *  updates that claim instead: the newest such DRAFT is edited to the line's amount (when it
 *  differs) and opened; a line whose matches include no DRAFT refuses the paste. */
@Service
public class PasteClaimsService {

    /** How many claims the paste added. */
    public record Result(int added) {}

    /** A claim as it stood before the paste. */
    private record Before(long id, Long personId, LocalDate date, String note, ClaimStatus status, long listOrder,
            BigDecimal amount, String corrects, String ref) {}

    private record Line(int number, Person person, ClaimController.ClaimRequest claim) {}

    private final SheetService sheets;
    private final PersonService people;
    private final ClaimService claimService;
    private final Validator validator;

    public PasteClaimsService(SheetService sheets, PersonService people, ClaimService claimService,
            Validator validator) {
        this.sheets = sheets;
        this.people = people;
        this.claimService = claimService;
        this.validator = validator;
    }

    @Transactional
    public Result paste(String sheetId, String user, String text) {
        LocalDate today = sheets.lock(sheetId, user).defaultClaimDate();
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
        // The claims as they stood before the paste: a line may match only one of these (never a
        // claim another line of this paste added), and never a void or deleted one.
        List<Before> before = claimService.list(sheetId, user).stream()
                .filter(c -> c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED)
                .map(c -> new Before(c.getId(), c.getPersonId(), c.getDate(), c.getNote() == null ? "" : c.getNote().strip(),
                        c.getStatus(), c.getListOrder() == null ? 0L : c.getListOrder(), c.getAmount(), c.getCorrects(), c.getRef()))
                .toList();
        Set<Long> used = new HashSet<>();
        // The rules that depend on the sheet (closed periods, retirement, the open button's rules) are
        // checked as each is added and opened; one refusal rolls back the whole paste.
        for (Line l : lines) {
            ClaimController.ClaimRequest c = l.claim();
            LocalDate date = c.date() != null ? c.date() : today;
            String note = c.note() == null ? "" : c.note().strip();
            List<Before> matches = before.stream()
                    .filter(m -> m.personId().equals(l.person().getId()) && date.equals(m.date()) && note.equals(m.note()))
                    .toList();
            long id;
            if (matches.isEmpty()) {
                id = claimService.add(sheetId, user, l.person().getId(), c.amount(), c.date(), c.note(), null,
                        c.ref()).getId();
            } else {
                // The newest DRAFT among the matches (one not already taken by an earlier line).
                Before draft = matches.stream()
                        .filter(m -> m.status() == ClaimStatus.DRAFT && !used.contains(m.id()))
                        .max(Comparator.comparingLong(Before::listOrder).thenComparingLong(Before::id))
                        .orElseThrow(() -> refused(HttpStatus.CONFLICT,
                                "line " + l.number() + " matches a claim that is not a draft"));
                used.add(draft.id());
                if (draft.amount().compareTo(c.amount()) != 0) {
                    claimService.update(sheetId, user, draft.id(), c.amount(), draft.date(), draft.note(),
                            draft.corrects(), draft.ref());
                }
                id = draft.id();
            }
            claimService.changeStatus(sheetId, user, id, ClaimStatus.OPEN);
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
        Person person = people.findByNameOrAlias(sheetId, name)
                .orElseThrow(() -> refused(HttpStatus.NOT_FOUND, "line " + number + ": no such person"));
        return new Line(number, person, claim);
    }

    private static ResponseStatusException refused(HttpStatus status, String why) {
        return new ResponseStatusException(status, why);
    }
}
