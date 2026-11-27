package net.officefloor.hq.app.crew;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.pool.PoolRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CrewService {

    private final CrewRepository crews;
    private final PoolRepository pools;
    private final PersonRepository people;
    private final SheetService sheets;
    private final RollupService rollup;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public CrewService(CrewRepository crews, PoolRepository pools, PersonRepository people, SheetService sheets, RollupService rollup,
            EntityManager entityManager, ApplicationEventPublisher events) {
        this.crews = crews;
        this.pools = pools;
        this.people = people;
        this.sheets = sheets;
        this.rollup = rollup;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** The sheet's crews, by name, each with its members. */
    @Transactional(readOnly = true)
    public List<Crew> list(String sheetId) {
        sheets.get(sheetId);
        List<Crew> all = crews.findBySheetIdOrderByNameAsc(sheetId);
        all.forEach(c -> c.getMembers().size());
        return all;
    }

    /** Every person's due-total as the sheet shows it now (two decimals, or n/a), by person id. */
    @Transactional(readOnly = true)
    public Map<Long, String> dueTotals(String sheetId) {
        Map<Long, String> out = new java.util.HashMap<>();
        rollup.snapshot(sheetId).people().forEach((id, f) -> out.put(id, f.dueTotal()));
        return out;
    }

    /**
     * A crew's due-total: its lead's and its members' due-totals added up, those with none (n/a) skipped
     * (two decimals).
     */
    public static String dueTotal(Crew crew, Map<Long, String> dues) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        java.util.List<Long> ids = new java.util.ArrayList<>();
        if (crew.getLead() != null) {
            ids.add(crew.getLead().getId());
        }
        crew.getMembers().forEach(m -> ids.add(m.getPerson().getId()));
        for (Long id : ids) {
            String due = dues.get(id);
            if (due != null && !"n/a".equals(due)) {
                total = total.add(new BigDecimal(due));
            }
        }
        return total.setScale(2).toPlainString();
    }

    /** Add a crew (its name trimmed) led by a person of the sheet; a blank name, or one the sheet has for a crew or a pool, is refused. */
    @Transactional
    public Crew add(String sheetId, String name, Long leadId, String user) {
        String text = name == null ? "" : name.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A crew needs a name");
        }
        if (leadId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A crew needs a lead");
        }
        // Lock the sheet so the same name added twice at once cannot both pass the check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (crews.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The sheet already has a crew by that name");
        }
        if (pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The sheet already has a pool by that name");
        }
        Person lead = people.findByIdAndSheetId(leadId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        Crew saved = crews.saveAndFlush(new Crew(sheetId, text, lead));
        events.publishEvent(new AuditEvent("CREW_ADDED", sheetId, user.strip(), "name=" + text,
                "lead=" + lead.getName()));
        return saved;
    }

    /** Add a person of the sheet to a crew; the crew's lead, or a person already in it, is refused. */
    @Transactional
    public Crew addMember(String sheetId, String crewName, Long personId, String user) {
        if (personId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A member is a person");
        }
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        Crew crew = crews.findBySheetIdAndName(sheetId, crewName == null ? "" : crewName.strip())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such crew"));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (crew.getLead() != null && crew.getLead().getId().equals(person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The lead is not a member of their own crew");
        }
        if (crew.getMembers().stream().anyMatch(m -> m.getPerson().getId().equals(person.getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the crew");
        }
        crew.getMembers().add(new CrewMember(crew, person));
        Crew saved = crews.saveAndFlush(crew);
        events.publishEvent(new AuditEvent("CREW_MEMBER_ADDED", sheetId, user.strip(), "crew=" + crew.getName(),
                "name=" + person.getName()));
        return saved;
    }
}
