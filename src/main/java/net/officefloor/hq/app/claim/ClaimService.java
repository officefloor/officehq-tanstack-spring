package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rate.RateRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimService {

    private final ClaimRepository claims;
    private final PersonRepository people;
    private final RateRepository rates;
    private final SheetService sheets;
    private final Audit audit;

    public ClaimService(ClaimRepository claims, PersonRepository people, RateRepository rates,
            SheetService sheets, Audit audit) {
        this.claims = claims;
        this.people = people;
        this.rates = rates;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's claims, newest first. */
    @Transactional(readOnly = true)
    public List<Claim> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        return claims.findBySheetIdOrderByIdDesc(sheetId);
    }

    /** Add a claim for the person; a missing date takes the sheet's today. */
    @Transactional
    public Claim add(String sheetId, String user, Long personId, BigDecimal amount, LocalDate date,
            String note) {
        LocalDate today = sheets.today(sheetId);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        Claim claim = claims.saveAndFlush(new Claim(sheetId, personId, amount, date == null ? today : date, note));
        auditClaim("CLAIM_ADDED", user, person, claim);
        return claim;
    }

    /** Save a claim's editor; a missing date takes the sheet's today. */
    @Transactional
    public Claim update(String sheetId, String user, Long id, BigDecimal amount, LocalDate date,
            String note) {
        LocalDate today = sheets.today(sheetId);
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        claim.update(amount, date == null ? today : date, note);
        claims.flush();
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        auditClaim("CLAIM_EDITED", user, person, claim);
        return claim;
    }

    /** Change a claim's status; refused (writing nothing) when its current status does not allow it. */
    @Transactional
    public Claim changeStatus(String sheetId, String user, Long id, ClaimStatus next) {
        Claim claim = claims.findByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ClaimNotFoundException(sheetId, id));
        claim.changeStatus(next);
        String by = user.trim();
        if (next == ClaimStatus.SETTLED && by.equals(claim.getOpenedBy())) {
            throw new SelfSettleException(id, by);
        }
        Long number = claim.getNumber();
        if (next == ClaimStatus.OPEN) {
            number = sheets.nextClaimNumber(sheetId);
            claim.setNumber(number);
            claim.setOpenedBy(by);
        } else if (next == ClaimStatus.VOID) {
            claim.setNumber(null);
        }
        Person person = people.findByIdAndSheetId(claim.getPersonId(), sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, claim.getPersonId()));
        if (next == ClaimStatus.SETTLED) {
            // a claim bound by a statement keeps its bound figure; else its live figure now
            claim.setSettledDue(claim.isStated() ? claim.getStatedDue()
                    : liveDue(sheetId, person.getGrade(), claim));
        }
        claims.flush();
        String event = switch (next) {
            case OPEN -> "CLAIM_OPENED";
            case SETTLED -> "CLAIM_SETTLED";
            case VOID -> "CLAIM_VOIDED";
            case DRAFT -> throw new IllegalStateException();
        };
        if (next == ClaimStatus.SETTLED) {
            String due = claim.getSettledDue() == null ? "n/a" : claim.getSettledDue().toPlainString();
            auditClaim(event, user, person, claim, number, "due=" + due);
        } else {
            auditClaim(event, user, person, claim, number);
        }
        return claim;
    }

    private void auditClaim(String event, String user, Person person, Claim claim) {
        auditClaim(event, user, person, claim, claim.getNumber());
    }

    /** Records a claim change: the person's name, the amount with two decimals, the date and its number if any. */
    private void auditClaim(String event, String user, Person person, Claim claim, Long number,
            String... extra) {
        List<String> fields = new ArrayList<>();
        fields.add("person=" + person.getName());
        fields.add("amount=" + claim.getAmount().setScale(2).toPlainString());
        fields.add("date=" + claim.getDate());
        if (number != null) {
            fields.add("number=" + number);
        }
        fields.addAll(List.of(extra));
        audit.change(event, claim.getSheetId(), user, fields.toArray(String[]::new));
    }

    /** The claim's live figure: its amount at the grade's rate in force on its date; null (n/a) when none. */
    public BigDecimal liveDue(String sheetId, String grade, Claim claim) {
        return rates.findInForce(sheetId, grade, claim.getDate())
                .map(rate -> due(claim.getAmount(), rate.getPct()))
                .orElse(null);
    }

    /** The figure the claim shows: fixed when settled, bound when stated, else live; null for n/a. */
    public BigDecimal figure(String sheetId, String grade, Claim claim) {
        if (claim.getSettledDue() != null) {
            return claim.getSettledDue();
        }
        if (claim.isStated()) {
            return claim.getStatedDue();
        }
        return liveDue(sheetId, grade, claim);
    }

    /** An amount times a percent rate, divided by 100, rounded half to even to two decimals. */
    private static BigDecimal due(BigDecimal amount, BigDecimal pct) {
        return amount.multiply(pct).movePointLeft(2).setScale(2, RoundingMode.HALF_EVEN);
    }
}
