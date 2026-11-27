package net.officefloor.hq.app.person;

import jakarta.persistence.EntityManager;
import java.util.Comparator;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Merges one person of a sheet into another, after which the merged person is gone from the sheet.
 */
@Service
public class PersonMergeService {

    private final PersonRepository people;
    private final ClaimRepository claims;
    private final SheetService sheets;
    private final RollupService rollup;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public PersonMergeService(PersonRepository people, ClaimRepository claims, SheetService sheets,
            RollupService rollup, EntityManager entityManager, ApplicationEventPublisher events) {
        this.people = people;
        this.claims = claims;
        this.sheets = sheets;
        this.rollup = rollup;
        this.entityManager = entityManager;
        this.events = events;
    }

    /**
     * Merge the person ({@code id}) into another ({@code intoId}). Their claims move to the other, keeping
     * their numbers and dates, listed after the other's claims in the order they were added, each losing
     * the figure a statement bound them to; their name and aliases become the other's aliases; their patrons are
     * added to the other's (not the other themselves, no repeats), anyone naming them as patron names the
     * other instead (no repeats); their pool memberships move to the other (shares added where the other
     * is already a member), and their fixed totals for closed periods add to the other's. Their
     * statements become the other's, listed before the other's own (so the other's last statement stays
     * theirs, or, having none, becomes the merged person's last). Their holds, watchers and contact are dropped, and they leave the sheet. Merging a person into
     * themselves, or when either is retired, is refused. Followed by the rollup lines for the figures it
     * moved.
     */
    @Transactional
    public Person merge(String sheetId, Long id, Long intoId, String user) {
        sheets.get(sheetId);
        if (id.equals(intoId)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "A person cannot be merged into themselves");
        }
        // Locked in id order, so two merges of the same pair at once run one after the other.
        Long first = Math.min(id, intoId);
        Long second = Math.max(id, intoId);
        Person a = people.lockByIdAndSheetId(first, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        Person b = people.lockByIdAndSheetId(second, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        Person from = a.getId().equals(id) ? a : b;
        Person into = a.getId().equals(id) ? b : a;
        if (from.isRetired() || into.isRetired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A retired person cannot be merged");
        }
        return rollup.tracking(sheetId, user, () -> absorb(sheetId, from, into, from.getName(), user));
    }

    /**
     * The merge itself, of two people of the sheet already locked and checked, without the rollup
     * lines: the caller follows it with them. {@code fromName} is the name the merged person is
     * known by (audited, and becoming one of the other's aliases).
     */
    Person absorb(String sheetId, Person from, Person into, String fromName, String user) {
        {
            Long fromId = from.getId();
            Long toId = into.getId();

            // Claims: moved in the order they were added, each re-listed as the other's newest.
            List<Claim> moving = claims.findBySheetIdAndPersonId(sheetId, fromId).stream()
                    .sorted(Comparator.comparing(Claim::getId))
                    .toList();
            for (Claim c : moving) {
                c.moveTo(toId, claims.nextListSeq());
                claims.save(c);
            }
            claims.flush();

            // Name and aliases become the other's aliases (not the other's own name).
            List<String> known = new java.util.ArrayList<>();
            known.add(fromName);
            known.addAll(from.getAliases());
            for (String n : known) {
                if (!n.strip().equalsIgnoreCase(into.getName().strip()) && !into.getAliases().contains(n)) {
                    into.addAlias(n);
                }
            }
            people.saveAndFlush(into);

            // Patrons: the merged person's own patrons join the other's (not themselves, no repeats).
            native_("INSERT INTO person_patron (sheet_id, person_id, patron_id) "
                    + "SELECT sheet_id, :to, patron_id FROM person_patron l WHERE l.person_id = :from "
                    + "AND l.patron_id <> :to AND NOT EXISTS (SELECT 1 FROM person_patron e "
                    + "WHERE e.person_id = :to AND e.patron_id = l.patron_id) ORDER BY l.id", fromId, toId);
            native_("DELETE FROM person_patron WHERE person_id = :from", fromId, toId);
            // Anyone naming the merged person names the other instead (dropped when that would repeat
            // a patron they have, or name themselves).
            native_("DELETE FROM person_patron l WHERE l.patron_id = :from AND (l.person_id = :to "
                    + "OR EXISTS (SELECT 1 FROM person_patron e WHERE e.person_id = l.person_id "
                    + "AND e.patron_id = :to))", fromId, toId);
            native_("UPDATE person_patron SET patron_id = :to WHERE patron_id = :from", fromId, toId);

            // Pool memberships: shares added where the other is already a member, else moved.
            native_("UPDATE pool_member m SET share = share + (SELECT f.share FROM pool_member f "
                    + "WHERE f.pool_id = m.pool_id AND f.person_id = :from) WHERE m.person_id = :to "
                    + "AND EXISTS (SELECT 1 FROM pool_member f WHERE f.pool_id = m.pool_id "
                    + "AND f.person_id = :from)", fromId, toId);
            native_("DELETE FROM pool_member f WHERE f.person_id = :from AND EXISTS (SELECT 1 FROM pool_member m "
                    + "WHERE m.pool_id = f.pool_id AND m.person_id = :to)", fromId, toId);
            native_("UPDATE pool_member SET person_id = :to WHERE person_id = :from", fromId, toId);

            // Claim shares: the merged person's become the other's (added up where the other already holds
            // a share of the claim); a share of a claim that is now the other's own is dropped.
            native_("UPDATE claim_share m SET share = share + (SELECT f.share FROM claim_share f "
                    + "WHERE f.claim_id = m.claim_id AND f.person_id = :from) WHERE m.person_id = :to "
                    + "AND EXISTS (SELECT 1 FROM claim_share f WHERE f.claim_id = m.claim_id "
                    + "AND f.person_id = :from)", fromId, toId);
            native_("DELETE FROM claim_share f WHERE f.person_id = :from AND EXISTS (SELECT 1 FROM claim_share m "
                    + "WHERE m.claim_id = f.claim_id AND m.person_id = :to)", fromId, toId);
            native_("UPDATE claim_share SET person_id = :to WHERE person_id = :from", fromId, toId);
            native_("DELETE FROM claim_share WHERE person_id = :to AND claim_id IN (SELECT id FROM claim "
                    + "WHERE person_id = :to)", fromId, toId);

            // Crews: one the merged person leads is led by the other (who leaves its members); their
            // memberships move to the other unless the other already leads or is in that crew.
            native_("DELETE FROM crew_member WHERE person_id = :to AND crew_id IN (SELECT id FROM crew "
                    + "WHERE lead_id = :from)", fromId, toId);
            native_("UPDATE crew SET lead_id = :to WHERE lead_id = :from", fromId, toId);
            native_("DELETE FROM crew_member f WHERE f.person_id = :from AND (EXISTS (SELECT 1 FROM crew_member m "
                    + "WHERE m.crew_id = f.crew_id AND m.person_id = :to) OR EXISTS (SELECT 1 FROM crew c "
                    + "WHERE c.id = f.crew_id AND c.lead_id = :to))", fromId, toId);
            native_("UPDATE crew_member SET person_id = :to WHERE person_id = :from", fromId, toId);

            // Closed periods' fixed totals: added to the other's.
            native_("UPDATE period_person_total t SET total = total + (SELECT f.total FROM period_person_total f "
                    + "WHERE f.period_id = t.period_id AND f.person_id = :from), carried = carried + (SELECT "
                    + "f.carried FROM period_person_total f WHERE f.period_id = t.period_id AND f.person_id = :from) WHERE t.person_id = :to "
                    + "AND EXISTS (SELECT 1 FROM period_person_total f WHERE f.period_id = t.period_id "
                    + "AND f.person_id = :from)", fromId, toId);
            native_("DELETE FROM period_person_total f WHERE f.person_id = :from AND EXISTS (SELECT 1 "
                    + "FROM period_person_total t WHERE t.period_id = f.period_id AND t.person_id = :to)",
                    fromId, toId);
            native_("UPDATE period_person_total SET person_id = :to WHERE person_id = :from", fromId, toId);

            // Opening balances: added to the other's.
            native_("UPDATE period_opening t SET amount = amount + (SELECT f.amount FROM period_opening f "
                    + "WHERE f.period_id = t.period_id AND f.person_id = :from) WHERE t.person_id = :to "
                    + "AND EXISTS (SELECT 1 FROM period_opening f WHERE f.period_id = t.period_id "
                    + "AND f.person_id = :from)", fromId, toId);
            native_("DELETE FROM period_opening f WHERE f.person_id = :from AND EXISTS (SELECT 1 "
                    + "FROM period_opening t WHERE t.period_id = f.period_id AND t.person_id = :to)",
                    fromId, toId);
            native_("UPDATE period_opening SET person_id = :to WHERE person_id = :from", fromId, toId);

            // Plans: the merged person's plans become the other's.
            native_("UPDATE plan SET person_id = :to WHERE person_id = :from", fromId, toId);

            // Statements: the merged person's become the other's, placed before the other's own so the
            // other's last statement stays theirs (or, having none, becomes the merged person's last).
            List<Long> ordered = new java.util.ArrayList<>();
            ordered.addAll(statementIds(fromId));
            ordered.addAll(statementIds(toId));
            for (Long sid : ordered) {
                entityManager.createNativeQuery("UPDATE statement SET person_id = :to, "
                        + "list_seq = NEXT VALUE FOR statement_list_seq WHERE id = :s")
                        .setParameter("to", toId).setParameter("s", sid).executeUpdate();
            }

            // Holds, watchers, grades, aliases and the person themselves are dropped.
            native_("DELETE FROM person_watch WHERE person_id = :from", fromId, toId);
            native_("DELETE FROM person_snapshot_line WHERE person_id = :from", fromId, toId);
            entityManager.flush();
            entityManager.detach(from);
            native_("DELETE FROM person_hold WHERE person_id = :from", fromId, toId);
            native_("DELETE FROM person_retirement WHERE person_id = :from", fromId, toId);
            native_("DELETE FROM person_grade WHERE person_id = :from", fromId, toId);
            native_("DELETE FROM person_terms WHERE person_id = :from", fromId, toId);
            native_("DELETE FROM person_alias WHERE person_id = :from", fromId, toId);
            native_("DELETE FROM person WHERE id = :from", fromId, toId);
            entityManager.clear();

            events.publishEvent(new AuditEvent("PERSON_MERGED", sheetId, user.strip(),
                    "from=" + fromName, "into=" + into.getName()));
            return people.findByIdAndSheetId(toId, sheetId).orElseThrow();
        }
    }

    /** The person's statements, in their order. */
    @SuppressWarnings("unchecked")
    private List<Long> statementIds(Long personId) {
        List<Number> ids = entityManager.createNativeQuery(
                "SELECT id FROM statement WHERE person_id = :p ORDER BY list_seq, id")
                .setParameter("p", personId).getResultList();
        return ids.stream().map(Number::longValue).toList();
    }

    /** Run a native statement naming the merged person ({@code :from}) and the other ({@code :to}). */
    private void native_(String sql, Long fromId, Long toId) {
        var q = entityManager.createNativeQuery(sql);
        if (sql.contains(":from")) {
            q.setParameter("from", fromId);
        }
        if (sql.contains(":to")) {
            q.setParameter("to", toId);
        }
        q.executeUpdate();
    }
}
