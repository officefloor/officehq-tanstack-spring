package net.officefloor.hq.app.audit;

import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * A claim's timeline: the sheet's audit lines about the claim, newest first, each as the file holds
 * it. A numbered claim's lines are those carrying {@code number=<its number>}; a claim with no
 * number's are those naming its person, amount and date together and carrying no number (a line
 * with a number is about the numbered claim it names). It writes nothing.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class ClaimTimelineController {

    private final Audit audit;
    private final ClaimRepository claims;
    private final PersonRepository people;

    public ClaimTimelineController(Audit audit, ClaimRepository claims, PersonRepository people) {
        this.audit = audit;
        this.claims = claims;
        this.people = people;
    }

    @GetMapping("/claims/{claimId}/timeline")
    @Transactional(readOnly = true)
    public List<String> timeline(@PathVariable String sheetId, @PathVariable long claimId) {
        String sheet = sheetId.trim();
        Claim claim = claims.findByIdAndSheetId(claimId, sheet)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        if (claim.getNumber() != null && !claim.getNumber().isBlank()) {
            return audit.linesWith(sheet, List.of("number=" + claim.getNumber()), List.of());
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheet)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        return audit.linesWith(sheet, List.of(
                "person=" + person.getName(),
                "amount=" + claim.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                "date=" + claim.getDate()), List.of("number"));
    }
}
