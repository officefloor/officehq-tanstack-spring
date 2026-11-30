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
 * The paste box: lines of name,amount,date,note, each an OPEN claim for the person named (a name on
 * the sheet, matched as names are compared). The date may be blank (the sheet's today); the note may
 * be absent and may hold commas. Every line is checked first by the claim form's rules; then, in
 * order, each claim is added (or the DRAFT it matches edited) and opened as the open button would.
 * When any line or open is refused nothing is written.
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
    private final net.officefloor.hq.app.sheet.SheetService sheets;

    public ClaimPasteService(ClaimService claims, PersonRepository people, ViewerGuard viewers,
            net.officefloor.hq.app.sheet.SheetService sheets) {
        this.sheets = sheets;
        this.viewers = viewers;
        this.claims = claims;
        this.people = people;
    }

    /**
     * Add and open a claim per pasted line, or edit and open the DRAFT it matches: how many lines went
     * through. A line matches a claim of its person with the same date and note as the claims stood
     * before the paste (never a VOID or DELETED one, never one another line of the paste added); a
     * line whose matches hold no DRAFT is refused. Any refusal refuses the whole paste.
     */
    @Transactional
    public int paste(String sheetId, String user, String text) {
        viewers.requireEditor(sheetId, user);
        LocalDate defaultDate = sheets.claimDefaultDate(sheetId);
        List<Claim> before = claims.list(sheetId).stream()
                .filter(c -> c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED)
                .sorted(java.util.Comparator.comparing(Claim::getId).reversed())
                .toList();
        List<Line> lines = new ArrayList<>();
        List<Claim> targets = new ArrayList<>();
        java.util.Set<Long> taken = new java.util.HashSet<>();
        java.util.Set<String> refs = new java.util.HashSet<>();
        for (String raw : (text == null ? "" : text).split("\\r?\\n")) {
            if (raw.isBlank()) {
                continue;
            }
            Line line = parse(sheetId, raw);
            LocalDate on = line.date() == null ? defaultDate : line.date();
            List<Claim> matches = before.stream()
                    .filter(c -> c.getPersonId().equals(line.person().getId()))
                    .filter(c -> on.equals(c.getDate()))
                    .filter(c -> line.note().equals(c.getNote() == null ? "" : c.getNote()))
                    .toList();
            Claim target = null;
            if (!matches.isEmpty()) {
                target = matches.stream()
                        .filter(c -> c.getStatus() == ClaimStatus.DRAFT && !taken.contains(c.getId()))
                        .findFirst()
                        .orElseThrow(() -> new InvalidPasteException(
                                "Matches no DRAFT claim of " + line.person().getName() + ": " + raw));
                taken.add(target.getId());
            } else {
                claims.requireAddable(sheetId, line.person(), line.amount(), line.date(), null);
            }
            if (line.ref() != null) {
                // a reference used on the sheet, or earlier in the paste, refuses the whole paste
                claims.requireRefFree(sheetId, line.ref(), target == null ? null : target.getId());
                if (!refs.add(Claim.refKeyOf(line.ref()))) {
                    throw new DuplicateRefException(line.ref());
                }
            }
            lines.add(line);
            targets.add(target);
        }
        if (lines.isEmpty()) {
            throw new InvalidPasteException("Nothing to paste: give one line of name,amount,date,note per claim");
        }
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            Claim target = targets.get(i);
            Long id;
            if (target == null) {
                id = claims.add(sheetId, user, line.person().getId(), line.amount(), line.date(), line.note(),
                        null, line.ref()).getId();
            } else {
                id = target.getId();
                if (target.getAmount().compareTo(line.amount()) != 0) {
                    claims.update(sheetId, user, id, line.amount(), target.getDate(), target.getNote(),
                            target.getCorrects(), line.ref());
                }
            }
            claims.changeStatus(sheetId, user, id, ClaimStatus.OPEN);
        }
        return lines.size();
    }

    private Line parse(String sheetId, String raw) {
        String[] f = raw.split(",", 4);
        if (f.length < 2 || f[0].isBlank()) {
            throw new InvalidPasteException("Not name,amount,date,note: " + raw);
        }
        Person person = people.findBySheetIdAndNameOrAlias(sheetId, f[0])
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
