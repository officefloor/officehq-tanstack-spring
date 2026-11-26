package net.officefloor.hq.app.person;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.access.AccessService;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimLog;
import net.officefloor.hq.app.claim.ClaimLogRepository;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Transfers a person of one sheet to another sheet, after which they are gone from the first.
 */
@Service
public class PersonTransferService {

    private final PersonRepository people;
    private final PersonService personService;
    private final ClaimRepository claims;
    private final ClaimLogRepository logs;
    private final ClaimService claimService;
    private final SheetService sheets;
    private final AccessService access;
    private final RollupService rollup;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public PersonTransferService(PersonRepository people, ClaimRepository claims, ClaimLogRepository logs,
            ClaimService claimService, SheetService sheets, AccessService access, RollupService rollup,
            EntityManager entityManager, ApplicationEventPublisher events, PersonService personService) {
        this.people = people;
        this.personService = personService;
        this.claims = claims;
        this.logs = logs;
        this.claimService = claimService;
        this.sheets = sheets;
        this.access = access;
        this.rollup = rollup;
        this.entityManager = entityManager;
        this.events = events;
    }

    /**
     * Transfer the person ({@code id}) to the sheet {@code toSheet} (loaded, so started empty, if never
     * used). They arrive with every grade they were given (with its from-date), their terms, contact and
     * aliases, and their claims with status, dates, notes, tags, frozen (settled) figures, logs and
     * comments. Each claim that had a number takes the next number of the other sheet, in the order the
     * claims were opened (by the sheet's today when each was opened, then by the order they were added);
     * a figure a statement bound is lost, their statements are not carried (the count starts at 0), nor
     * are claim references or settle batches. They leave this sheet entirely: patron links (either way),
     * pool memberships, holds, watches, statements and closed periods' fixed totals are dropped, and the
     * numbers their claims had in a period series are retired here. Refused for a retired person, this
     * sheet's own id (or none), a sheet the user may not change, and when the person's name, an alias or
     * their contact is already a name, alias or contact on the other sheet. This sheet writes
     * PERSON_TRANSFERRED to=, then its rollup lines; the other sheet PERSON_TRANSFERRED from=, then its.
     */
    @Transactional
    public void transfer(String sheetId, Long id, String toSheet, String user) {
        sheets.get(sheetId);
        String target = toSheet == null ? "" : toSheet.strip();
        if (target.isEmpty() || target.length() > 200) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Name the sheet to transfer to");
        }
        if (target.equals(sheetId)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "A person cannot be transferred to their own sheet");
        }
        Person person = people.lockByIdAndSheetId(id, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (person.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A retired person cannot be transferred");
        }
        sheets.load(target, user.strip());
        access.requireEditor(target, user);

        // Nothing the person is known by may already be on the other sheet.
        List<String> names = new ArrayList<>();
        names.add(person.getName());
        names.addAll(person.getAliases());
        for (String n : names) {
            if (!people.findBySheetIdAndNameIgnoreCase(target, n).isEmpty()
                    || !people.findBySheetIdAndAliasIgnoreCase(target, n).isEmpty()
                    || personService.usedInTree(target, n, person.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, n + " is already on sheet " + target);
            }
        }
        if (person.getContact() != null && !people.findBySheetIdAndContact(target, person.getContact()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The contact is already on sheet " + target);
        }

        String name = person.getName();
        String by = user.strip();
        rollup.tracking(target, user, () -> {
            rollup.tracking(sheetId, user, () -> {
                move(sheetId, target, person);
                events.publishEvent(new AuditEvent("PERSON_TRANSFERRED", sheetId, by, "name=" + name, "to=" + target));
                return null;
            });
            events.publishEvent(new AuditEvent("PERSON_TRANSFERRED", target, by, "name=" + name, "from=" + sheetId));
            return null;
        });
    }

    private void move(String sheetId, String target, Person person) {
        Long pid = person.getId();
        List<Claim> moving = claims.findBySheetIdAndPersonId(sheetId, pid);

        // The order the numbered claims were opened: the sheet's today of their first OPEN, then as added.
        Map<Long, LocalDate> openedOn = new HashMap<>();
        for (Claim c : moving) {
            for (ClaimLog l : logs.findBySheetIdAndClaimIdOrderByIdAsc(sheetId, c.getId())) {
                if (l.getStatus() == ClaimStatus.OPEN) {
                    openedOn.put(c.getId(), l.getDate());
                    break;
                }
            }
        }
        List<Long> numbered = moving.stream()
                .filter(c -> c.getNumber() != null)
                .sorted(Comparator.comparing((Claim c) -> openedOn.getOrDefault(c.getId(), c.getDate()))
                        .thenComparing(Claim::getId))
                .map(Claim::getId)
                .toList();

        // The numbers they had in a period series here are never given out again.
        for (Claim c : moving) {
            if (c.getNumberSeries() != null && c.getNumberSeq() != null) {
                claims.retireNumber(sheetId, c.getNumberSeries(), c.getNumberSeq());
            }
        }
        entityManager.flush();
        entityManager.clear();

        // Everything tying the person to this sheet is dropped.
        native_("DELETE FROM person_patron WHERE person_id = :p OR patron_id = :p", pid, null);
        native_("DELETE FROM pool_member WHERE person_id = :p", pid, null);
        native_("DELETE FROM person_watch WHERE person_id = :p", pid, null);
        native_("DELETE FROM person_hold WHERE person_id = :p", pid, null);
        native_("DELETE FROM statement WHERE person_id = :p", pid, null);
        native_("DELETE FROM period_person_total WHERE person_id = :p", pid, null);

        // The person, their claims, logs and comments move to the other sheet.
        // They join the other sheet's list at the end.
        long last = people.maxPosition(target);
        entityManager.createNativeQuery("UPDATE person SET sheet_id = :t, origin_sheet = :o, position = :pos WHERE id = :p")
                .setParameter("t", target).setParameter("o", sheetId).setParameter("pos", last + 1).setParameter("p", pid).executeUpdate();
        native_("UPDATE claim_log SET sheet_id = :t WHERE claim_id IN (SELECT id FROM claim WHERE person_id = :p)",
                pid, target);
        native_("UPDATE claim_comment SET sheet_id = :t WHERE claim_id IN (SELECT id FROM claim WHERE person_id = :p)",
                pid, target);
        native_("UPDATE claim SET sheet_id = :t, ref = NULL, stated = FALSE, stated_due = NULL, locked_by = NULL, "
                + "settle_batch = NULL, claim_number = NULL, number_series = NULL, number_seq = NULL "
                + "WHERE person_id = :p", pid, target);
        entityManager.clear();

        // Each numbered claim takes the other sheet's next number, in the order they were opened.
        Map<String, String> renumbered = new HashMap<>();
        Map<Long, String> oldNumbers = new HashMap<>();
        moving.forEach(c -> oldNumbers.put(c.getId(), c.getNumber()));
        for (Long cid : numbered) {
            Claim c = claims.findByIdAndSheetId(cid, target).orElseThrow();
            claimService.assignNextNumber(target, c);
            renumbered.put(oldNumbers.get(cid), c.getNumber());
            claims.saveAndFlush(c);
        }
        for (Claim c : claims.findBySheetIdAndPersonId(target, pid)) {
            if (c.getCorrects() != null) {
                c.setCorrects(renumbered.get(c.getCorrects()));
            }
            if (c.getSplitFrom() != null) {
                c.setSplitFrom(renumbered.get(c.getSplitFrom()));
            }
            claimService.recordTags(target, c.getTags());
            claims.save(c);
        }
        claims.flush();
    }

    /** Run a native statement naming the person ({@code :p}) and the other sheet ({@code :t}). */
    private void native_(String sql, Long personId, String target) {
        var q = entityManager.createNativeQuery(sql);
        if (sql.contains(":p")) {
            q.setParameter("p", personId);
        }
        if (sql.contains(":t")) {
            q.setParameter("t", target);
        }
        q.executeUpdate();
    }
}
