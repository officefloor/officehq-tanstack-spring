package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's pools, each (trimmed) name at most once, and their members: a person at most
 * once per pool, with a share percent. A pool's total counts a retired member's share (one with a
 * retirement date set, whatever the date) as 0.00; it is balanced when the total is exactly 100.00.
 */
@Service
public class PoolService {

    public static final BigDecimal FULL = new BigDecimal("100.00");

    /** A member as shown: the person, their current name, share and whether they are retired. */
    public record MemberLine(Long personId, String name, BigDecimal share, boolean retired) {}

    /** A pool as shown: its members, total share and whether it is balanced. */
    public record PoolLine(Long id, String name, List<MemberLine> members, BigDecimal total, boolean balanced) {}

    private final PoolRepository pools;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public PoolService(PoolRepository pools, PersonRepository people, SheetService sheets, Audit audit) {
        this.pools = pools;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<PoolLine> list(String sheetId) {
        sheets.get(sheetId);
        Map<Long, Person> byId = peopleOf(sheetId);
        return pools.findBySheetIdOrderByIdAsc(sheetId).stream().map(p -> line(p, byId)).toList();
    }

    private Map<Long, Person> peopleOf(String sheetId) {
        return people.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
    }

    private static PoolLine line(Pool pool, Map<Long, Person> byId) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        List<MemberLine> members = new java.util.ArrayList<>();
        for (PoolMember m : pool.getMembers()) {
            Person person = byId.get(m.getPersonId());
            boolean retired = person == null || person.isRetired();
            members.add(new MemberLine(m.getPersonId(), person == null ? "" : person.getName(), m.getShare(), retired));
            if (!retired) {
                total = total.add(m.getShare());
            }
        }
        return new PoolLine(pool.getId(), pool.getName(), members, total, total.compareTo(FULL) == 0);
    }

    /** Adds a pool (name trimmed); a name already on the sheet is refused. */
    @Transactional
    public PoolLine add(String sheetId, String user, String name) {
        sheets.lock(sheetId);
        String key = name.strip();
        if (pools.existsBySheetIdAndName(sheetId, key)) {
            throw new DuplicatePoolException(key + " is already a pool");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, key));
        audit.recordOnCommit("POOL_ADDED sheet=" + sheetId + " by=" + user.strip() + " name=" + key);
        return line(saved, peopleOf(sheetId));
    }

    /** Adds the person to the pool with the share; a person already in it is refused. */
    @Transactional
    public PoolLine addMember(String sheetId, String user, String poolName, Long personId, BigDecimal share) {
        sheets.lock(sheetId);
        String key = poolName.strip();
        Pool pool = pools.findBySheetIdAndName(sheetId, key)
                .orElseThrow(() -> new PoolNotFoundException(sheetId, key));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if (pool.getMembers().stream().anyMatch(m -> m.getPersonId().equals(personId))) {
            throw new DuplicatePoolException(person.getName() + " is already in pool " + key);
        }
        BigDecimal scaled = share.setScale(2, RoundingMode.UNNECESSARY);
        pool.getMembers().add(new PoolMember(personId, scaled));
        Pool saved = pools.saveAndFlush(pool);
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user.strip() + " pool=" + key
                + " name=" + person.getName() + " share=" + scaled.toPlainString());
        return line(saved, peopleOf(sheetId));
    }
}
