package net.officefloor.hq.app.paste;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The paste box: each non-blank line {@code name,amount,date,note} adds a claim, in order, to the
 * person of that name on the sheet and opens it as the open button would (a line matching, by person,
 * date and note, one of their DRAFT claims as they stood before the paste edits that claim to the
 * line's amount and opens it instead; a line whose matches include no DRAFT is refused); a note ending in {@code " #<reference>"} gives the claim that
 * external reference (refused when already used on the sheet, or by another line, without regard to case), (matched ignoring case and surrounding spaces). The date may
 * be blank (the sheet's today), the note may be absent and may itself hold commas. Every line is
 * checked with the claim form's rules; it is one change, so when any line is refused nothing is
 * stored or audited.
 */
@Service
public class PasteClaimsService {

    /** The claim form's limits: at most 12 integer digits and 2 decimals; a note of at most 500. */
    private static final int MAX_INTEGER_DIGITS = 12;
    private static final int MAX_FRACTION_DIGITS = 2;
    private static final int MAX_NOTE = 500;
    private static final int MAX_REF = 120;

    /** A claim as it stood before the paste. */
    private record Before(Long id, Long personId, ClaimStatus status, LocalDate date, String note,
                          BigDecimal amount, String corrects, String ref) {}

    private record Line(Person person, BigDecimal amount, LocalDate date, String note, String ref) {}

    private final PersonRepository people;
    private final ClaimService claims;
    private final SheetService sheets;

    public PasteClaimsService(PersonRepository people, ClaimService claims, SheetService sheets) {
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
    }

    @Transactional
    public List<Claim> paste(String sheetId, String user, String text) {
        sheets.get(sheetId);
        List<Line> lines = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            if (!raw.isBlank()) {
                lines.add(parse(sheetId, raw));
            }
        }
        if (lines.isEmpty()) {
            throw new BadPasteException("Nothing to paste");
        }
        // The claims as they stood before the paste: a line may update one of these (never a claim
        // another line of this paste added), matched by person, date and note.
        LocalDate entryDate = sheets.get(sheetId).entryDateInForce();
        // (copied out: the stored claims change as the paste goes)
        List<Before> before = claims.list(sheetId).stream() // newest first
                .map(c -> new Before(c.getId(), c.getPersonId(), c.getStatus(), c.getDate(),
                        c.getNote() == null ? "" : c.getNote().strip(), c.getAmount(), c.getCorrects(), c.getRef()))
                .toList();
        Set<Long> used = new HashSet<>();
        List<Claim> done = new ArrayList<>();
        // Each line is added (or its DRAFT edited) and then opened exactly as the open button would;
        // any refusal rolls back the whole paste, its audit records with it.
        for (Line line : lines) {
            LocalDate on = line.date() != null ? line.date() : entryDate;
            List<Before> matches = before.stream()
                    .filter(c -> c.personId().equals(line.person().getId()))
                    .filter(c -> c.status() != ClaimStatus.VOID && c.status() != ClaimStatus.DELETED)
                    .filter(c -> on.equals(c.date()))
                    .filter(c -> line.note().equals(c.note()))
                    .toList();
            Long id;
            if (matches.isEmpty()) {
                id = claims.add(sheetId, user, line.person().getId(), line.amount(), line.date(), line.note(), null, line.ref()).getId();
            } else {
                Before draft = matches.stream()
                        .filter(c -> c.status() == ClaimStatus.DRAFT && !used.contains(c.id()))
                        .findFirst()
                        .orElseThrow(() -> new BadPasteException("No DRAFT claim of " + line.person().getName()
                                + " on " + on + " with that note to update"));
                used.add(draft.id());
                if (draft.amount().compareTo(line.amount()) != 0) {
                    claims.edit(sheetId, user, draft.id(), line.amount(), draft.date(), draft.note(),
                            draft.corrects(), line.ref() != null ? line.ref() : draft.ref());
                }
                id = draft.id();
            }
            done.add(claims.changeStatus(sheetId, user, id, ClaimStatus.OPEN));
        }
        return done;
    }

    private Line parse(String sheetId, String raw) {
        String[] parts = raw.split(",", 4);
        if (parts.length < 2) {
            throw new BadPasteException("A line needs at least a name and an amount: " + raw);
        }
        String name = parts[0].strip();
        if (name.isEmpty()) {
            throw new BadPasteException("A line has no name: " + raw);
        }
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, name)
                .orElseThrow(() -> new BadPasteException(name + " is not on the sheet"));
        BigDecimal amount = amount(parts[1].strip(), raw);
        LocalDate date = parts.length > 2 ? date(parts[2].strip(), raw) : null;
        String note = parts.length > 3 ? parts[3].strip() : "";
        // A trailing " #<reference>" is the claim's external reference, not part of its note.
        String ref = null;
        int hash = note.lastIndexOf(" #");
        if (hash >= 0 && !note.substring(hash + 2).isBlank()) {
            ref = note.substring(hash + 2).strip();
            note = note.substring(0, hash).strip();
            if (ref.length() > MAX_REF) {
                throw new BadPasteException("A reference is longer than " + MAX_REF + " characters: " + raw);
            }
        }
        if (note.length() > MAX_NOTE) {
            throw new BadPasteException("A note is longer than " + MAX_NOTE + " characters: " + raw);
        }
        return new Line(person, amount, date, note, ref);
    }

    private static BigDecimal amount(String text, String raw) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new BadPasteException("Not an amount: " + raw);
        }
        BigDecimal stripped = amount.stripTrailingZeros();
        int fraction = Math.max(stripped.scale(), 0);
        int integer = stripped.precision() - stripped.scale();
        if (fraction > MAX_FRACTION_DIGITS || integer > MAX_INTEGER_DIGITS) {
            throw new BadPasteException("An amount has more than two decimals or is too large: " + raw);
        }
        return amount.setScale(MAX_FRACTION_DIGITS);
    }

    private static LocalDate date(String text, String raw) {
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new BadPasteException("Not a date (yyyy-mm-dd): " + raw);
        }
    }
}
