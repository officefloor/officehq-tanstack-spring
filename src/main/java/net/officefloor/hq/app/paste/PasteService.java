package net.officefloor.hq.app.paste;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The paste box: each line {@code name,amount,date,note} (the note may hold commas; a blank date takes
 * the sheet's entry date, else its today; the note may be absent; a note ending in {@code " #<ref>"} gives
 * the claim that external reference, not part of the note) adds a claim for the named person and opens it as
 * the open button would, in order. A line naming a person, date and note that match one of their claims as
 * they stood before the paste (not VOID or DELETED) updates the newest matching DRAFT to its amount and opens
 * it instead; a line whose matches include no DRAFT is refused. Every line is checked with the claim form's
 * rules first; the whole paste is one change, so if any line is refused nothing is changed and nothing is written.
 */
@Service
public class PasteService {

    /** The claim form's amount rule. */
    private static final Pattern AMOUNT = Pattern.compile("-?\\d+(\\.\\d{1,2})?");
    private static final int MAX_NOTE = 1000;

    private static final int MAX_REF = 120;

    private record Line(Person person, BigDecimal amount, LocalDate date, String note, String ref) {
    }

    /** A claim as it stood before the paste. */
    private record Before(Long id, Long personId, LocalDate date, String note, ClaimStatus status) {
    }

    private final PersonRepository people;
    private final ClaimService claims;
    private final ClaimRepository claimRepo;
    private final SheetService sheets;

    public PasteService(PersonRepository people, ClaimService claims, ClaimRepository claimRepo, SheetService sheets) {
        this.people = people;
        this.claims = claims;
        this.claimRepo = claimRepo;
        this.sheets = sheets;
    }

    /** Add (or update) and open a claim per pasted line; how many lines went through. */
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
        // each line is matched against the claims as they stood before the paste (never one this paste
        // adds; never a VOID or DELETED one): a match updates the newest matching DRAFT instead of adding
        List<Before> standing = claimRepo.findListedBySheetId(sheetId).stream()
                .filter(c -> c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED)
                .map(c -> new Before(c.getId(), c.getPersonId(), c.getDate(), noteOf(c.getNote()), c.getStatus()))
                .toList();
        LocalDate defaultDate = null;
        Set<Long> taken = new HashSet<>();
        List<Long> targets = new ArrayList<>();
        n = 0;
        for (Line l : lines) {
            n++;
            LocalDate on = l.date();
            if (on == null) {
                if (defaultDate == null) {
                    defaultDate = sheets.entryDefault(sheetId);
                }
                on = defaultDate;
            }
            LocalDate date = on;
            List<Before> matches = standing.stream()
                    .filter(b -> b.personId().equals(l.person().getId()) && b.date().equals(date)
                            && b.note().equals(l.note()))
                    .toList();
            if (matches.isEmpty()) {
                targets.add(null);
                continue;
            }
            Before draft = matches.stream()
                    .filter(b -> b.status() == ClaimStatus.DRAFT && !taken.contains(b.id()))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                            "the claims a line matches include no DRAFT"));
            taken.add(draft.id());
            targets.add(draft.id());
        }
        // each line is then added (or its DRAFT edited) and opened as the open button would, in paste
        // order; any refusal (a note required, a period's cap, a permission...) rolls the whole paste back
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            Long target = targets.get(i);
            Long id;
            if (target == null) {
                id = claims.add(sheetId, l.person().getId(), l.amount(), l.date(), l.note(), null, l.ref(), by).getId();
            } else {
                Claim c = claimRepo.findByIdAndSheetId(target, sheetId).orElseThrow();
                String ref = l.ref() != null ? l.ref() : c.getRef();
                boolean changed = c.getAmount().compareTo(l.amount()) != 0 || !Objects.equals(ref, c.getRef());
                if (changed) {
                    claims.edit(sheetId, target, l.amount(), c.getDate(), c.getNote(), c.getCorrects(), ref,
                            c.getTags(), by);
                }
                id = target;
            }
            claims.changeStatus(sheetId, id, ClaimStatus.OPEN, by);
        }
        return lines.size();
    }

    private static String noteOf(String note) {
        return note == null ? "" : note.trim();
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
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, name)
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
