package net.officefloor.hq.app.paste;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Paste claims: each line {@code name,amount,date,note} (the note may hold commas or be absent; a
 * blank date is the sheet's entry date when set, else its today) adds a DRAFT claim, in order, for the person of that name
 * (matched as names are compared). Every line is checked under the claim form's rules and the whole
 * paste is one change: if any line is refused, nothing is added and nothing is written. A note
 * ending in {@code " #<reference>"} gives the claim that external reference (not part of the note);
 * a reference already used on the sheet, or earlier in the paste, compared without regard to case,
 * refuses the paste.
 */
@Service
public class PasteService {

    /** An amount as the claim form takes it: up to 12 digits before the point and 2 after. */
    private static final Pattern AMOUNT = Pattern.compile("-?\\d{1,12}(\\.\\d{1,2})?");
    private static final int MAX_NOTE = 1000;
    private static final int MAX_REF = 120;
    /** A note ending in a space, a hash and the reference. */
    private static final Pattern NOTE_REF = Pattern.compile("(.*) #(.*)", Pattern.DOTALL);

    private record Line(Person person, BigDecimal amount, LocalDate date, String note, String ref) {
    }

    private final PersonRepository people;
    private final ClaimService claims;
    private final RollupService rollup;
    private final ClaimRepository claimRefs;

    public PasteService(PersonRepository people, ClaimService claims, RollupService rollup,
            ClaimRepository claimRefs) {
        this.claimRefs = claimRefs;
        this.people = people;
        this.claims = claims;
        this.rollup = rollup;
    }

    /** Adds a DRAFT claim per pasted line; the number added. */
    @Transactional
    public int paste(String sheet, String user, String text) {
        return rollup.change(sheet, user, () -> {
            List<Line> lines = parse(sheet, text);
            for (Line l : lines) {
                claims.add(sheet, user, l.person().getId(), l.amount(), l.date(), l.note(), null, l.ref());
            }
            return lines.size();
        });
    }

    private List<Line> parse(String sheet, String text) {
        List<Line> lines = new ArrayList<>();
        Set<String> refs = new HashSet<>();
        String[] all = (text == null ? "" : text).split("\\r?\\n");
        for (int i = 0; i < all.length; i++) {
            final int n = i + 1;
            String raw = all[i];
            if (raw.isBlank()) {
                continue;
            }
            String[] f = raw.split(",", 4);
            if (f.length < 2) {
                throw new PasteRefusedException("Line " + n + " needs a name and an amount");
            }
            String name = f[0].strip();
            if (name.isEmpty()) {
                throw new PasteRefusedException("Line " + n + " has no name");
            }
            Person person = people.findBySheetIdAndNameKey(sheet, Person.keyOf(name))
                    .orElseThrow(() -> new PasteRefusedException("Line " + n + " names no one on the sheet"));
            String a = f[1].strip();
            if (!AMOUNT.matcher(a).matches()) {
                throw new PasteRefusedException("Line " + n + " has no amount with up to two decimals");
            }
            LocalDate date = null;
            if (f.length > 2 && !f[2].isBlank()) {
                try {
                    date = LocalDate.parse(f[2].strip());
                } catch (DateTimeParseException e) {
                    throw new PasteRefusedException("Line " + n + " has no date of the form YYYY-MM-DD");
                }
            }
            String note = f.length > 3 ? f[3] : "";
            String ref = null;
            Matcher m = NOTE_REF.matcher(note.strip());
            if (m.matches() && Claim.normalRef(m.group(2)) != null) {
                note = m.group(1);
                ref = Claim.normalRef(m.group(2));
                if (ref.length() > MAX_REF) {
                    throw new PasteRefusedException("Line " + n + " has a reference that is too long");
                }
                if (!refs.add(Claim.refKeyOf(ref)) || claimRefs.existsBySheetIdAndRefKey(sheet, Claim.refKeyOf(ref))) {
                    throw new PasteRefusedException("Line " + n + " has a reference already used on the sheet");
                }
            }
            if (note.length() > MAX_NOTE) {
                throw new PasteRefusedException("Line " + n + " has a note that is too long");
            }
            lines.add(new Line(person, new BigDecimal(a), date, note, ref));
        }
        if (lines.isEmpty()) {
            throw new PasteRefusedException("Paste at least one line");
        }
        return lines;
    }
}
