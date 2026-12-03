package net.officefloor.hq.app.paste;

import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.claims.ClaimRequest;
import net.officefloor.hq.app.claims.ClaimService;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Paste claims: each non-blank line is name,amount,date,note — the date may be blank (the sheet's entry date
 * while one is set, else its today), the note may be absent and may hold commas — and adds a DRAFT claim, in order, for the
 * person of that name or alias on the sheet (matched as names are compared for uniqueness). Every line is
 * checked first with the claim form's rules; any refusal (an unknown name, a line the form would
 * refuse, or no lines at all) adds nothing. A note ending in " #<reference>" gives the claim that
 * external reference (not part of the note); a reference already used on the sheet, or repeated
 * within the paste, regardless of case, refuses the whole paste. It is one change: the claims and their CLAIM_ADDED
 * records commit together or not at all.
 */
@Service
public class PasteService {

    private final PersonService personService;
    private final ClaimService claims;
    private final Validator validator;

    public PasteService(PersonService personService, ClaimService claims, Validator validator) {
        this.personService = personService;
        this.claims = claims;
        this.validator = validator;
    }

    private record Line(Person person, ClaimRequest request) {
    }

    /** Adds a draft claim per line, in order; returns how many were added. */
    @Transactional
    public int paste(String sheetId, String user, String text) {
        List<Line> lines = parse(sheetId, text == null ? "" : text);
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to paste");
        }
        // each claim goes through the claim form's own rules; a refusal of any rolls back them all
        for (Line line : lines) {
            claims.add(sheetId, user, line.person().getId(), line.request());
        }
        return lines.size();
    }

    /** The lines as claims for people on the sheet, each passing the claim form's field rules; else 400. */
    private List<Line> parse(String sheetId, String text) {
        List<Line> lines = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            if (raw.isBlank()) {
                continue;
            }
            final int at = n;
            String[] f = raw.split(",", 4);
            if (f.length < 2) {
                throw refused(at, "expected name,amount,date,note");
            }
            Person person = personService.findByNameOrAlias(sheetId, f[0])
                    .orElseThrow(() -> refused(at, "no one named " + f[0].strip() + " on the sheet"));
            String note = f.length > 3 ? f[3].strip() : "";
            String ref = null;
            int hash = note.lastIndexOf(" #");
            if (hash >= 0) {
                ref = note.substring(hash + 2).strip();
                note = note.substring(0, hash).strip();
            }
            ClaimRequest request = new ClaimRequest(f[1], f.length > 2 ? f[2] : "", note, null, ref);
            if (!validator.validate(request).isEmpty()) {
                throw refused(at, "not a valid claim");
            }
            lines.add(new Line(person, request));
        }
        return lines;
    }

    private static ResponseStatusException refused(int line, String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "line " + line + ": " + why);
    }
}
