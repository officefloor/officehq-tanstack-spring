package net.officefloor.hq.app.pool;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final PoolRepository pools;
    private final PersonRepository people;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public PoolService(PoolRepository pools, PersonRepository people, SheetService sheets,
            EntityManager entityManager, ApplicationEventPublisher events) {
        this.pools = pools;
        this.people = people;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    /** The sheet's pools, by name, each with its members. */
    @Transactional(readOnly = true)
    public List<Pool> list(String sheetId) {
        sheets.get(sheetId);
        List<Pool> all = pools.findBySheetIdOrderByNameAsc(sheetId);
        all.forEach(p -> p.getMembers().size());
        return all;
    }

    /** The sheet's pot (two decimals), or null when it has none. */
    @Transactional(readOnly = true)
    public BigDecimal pot(String sheetId) {
        return sheets.get(sheetId).getPot();
    }

    /** Add a pool (its name trimmed); a blank name, or one the sheet already has, is refused. */
    @Transactional
    public Pool add(String sheetId, String name, String user) {
        String text = name == null ? "" : name.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A pool needs a name");
        }
        // Lock the sheet so the same name added twice at once cannot both pass the check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The sheet already has a pool by that name");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, text));
        events.publishEvent(new AuditEvent("POOL_ADDED", sheetId, user.strip(), "name=" + text));
        return saved;
    }

    /**
     * Add a person of the sheet to a pool with a share percent: more than 0.00 and at most 100.00, with at
     * most two decimals. A person already in the pool is refused.
     */
    @Transactional
    public Pool addMember(String sheetId, String poolName, Long personId, BigDecimal share, String user) {
        if (share.scale() > 2 || share.signum() <= 0 || share.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A share is more than 0.00 and at most 100.00, with at most two decimals");
        }
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        Pool pool = pools.findBySheetIdAndName(sheetId, poolName == null ? "" : poolName.strip())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool"));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (pool.getMembers().stream().anyMatch(m -> m.getPerson().getId().equals(person.getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the pool");
        }
        BigDecimal scaled = share.setScale(2);
        pool.getMembers().add(new PoolMember(pool, person, scaled));
        Pool saved = pools.saveAndFlush(pool);
        events.publishEvent(new AuditEvent("POOL_MEMBER_ADDED", sheetId, user.strip(), "pool=" + pool.getName(),
                "name=" + person.getName(), "share=" + scaled.toPlainString()));
        return saved;
    }

    /** The shares counted toward the pool's total, a retired member's as none. */
    public static BigDecimal totalShare(Pool pool) {
        return pool.getMembers().stream().map(PoolMember::getCountedShare).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2);
    }

    /**
     * Each member's cut of the pot, by member id; empty when the pool is not balanced or there is no pot.
     * A cut is the pot times the counted share (a retired member's none) over 100, rounded half to even to
     * two decimals; the remainder (the pot less the cuts added up) goes to the member with the largest
     * counted share, the earliest added on a tie, so the cuts total exactly the pot.
     */
    public static Map<Long, BigDecimal> cuts(Pool pool, BigDecimal pot) {
        Map<Long, BigDecimal> out = new HashMap<>();
        if (pot == null || !balanced(pool)) {
            return out;
        }
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        PoolMember largest = null;
        for (PoolMember m : pool.getMembers()) {
            BigDecimal cut = pot.multiply(m.getCountedShare()).divide(HUNDRED, 2, RoundingMode.HALF_EVEN);
            out.put(m.getId(), cut);
            total = total.add(cut);
            if (largest == null || m.getCountedShare().compareTo(largest.getCountedShare()) > 0) {
                largest = m;
            }
        }
        if (largest != null) {
            out.put(largest.getId(), out.get(largest.getId()).add(pot.setScale(2).subtract(total)));
        }
        return out;
    }

    /** Whether the counted shares total exactly 100.00. */
    public static boolean balanced(Pool pool) {
        return totalShare(pool).compareTo(HUNDRED) == 0;
    }
}
