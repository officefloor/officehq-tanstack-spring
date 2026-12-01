package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The claims people make on each sheet: added to a person, edited, listed newest first. */
@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final SheetService sheets;

    public ClaimService(ClaimRepository claims, PersonRepository people, SheetService sheets) {
        this.claims = claims;
        this.people = people;
        this.sheets = sheets;
    }

    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    @Transactional
    public Claim add(String sheetId, long personId, ClaimRequest request) {
        people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        Claim claim = new Claim(sheetId, personId, amountOf(request), dateOf(sheetId, request), noteOf(request));
        return claims.saveAndFlush(claim);
    }

    @Transactional
    public Claim update(String sheetId, long claimId, ClaimRequest request) {
        Claim claim = claims.findByIdAndSheetId(claimId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such claim"));
        claim.set(amountOf(request), dateOf(sheetId, request), noteOf(request));
        return claims.saveAndFlush(claim);
    }

    /** The amount, already checked to be a number with up to two decimals, kept with two. */
    private static BigDecimal amountOf(ClaimRequest request) {
        return new BigDecimal(request.amount().strip()).setScale(2, RoundingMode.UNNECESSARY);
    }

    /** The date given, or the sheet's today when blank; anything else is refused (400). */
    private LocalDate dateOf(String sheetId, ClaimRequest request) {
        String date = request.date() == null ? "" : request.date().strip();
        if (date.isEmpty()) {
            return sheets.today(sheetId);
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + date);
        }
    }

    private static String noteOf(ClaimRequest request) {
        return request.note() == null ? "" : request.note().strip();
    }
}
