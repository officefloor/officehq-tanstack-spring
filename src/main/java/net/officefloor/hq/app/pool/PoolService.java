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
 * <p>
 * Each member of a balanced pool, while the sheet has a pot, has a cut: the pot times their share
 * over 100, rounded half to even to two decimals (a retired member's is 0.00). The remainder (the pot
 * less the cuts) goes to the member with the largest share, the earliest added on a tie, so the cuts
 * total exactly the pot.
 */
@Service
public class PoolService {

    public static final BigDecimal FULL = new BigDecimal("100.00");

    /**
     * A member as shown: the person, their current name, share, whether they are retired, and their
     * cut of the sheet's pot (null: none, the pool is unbalanced or the sheet has no pot).
     */
    public record MemberLine(Long personId, String name, BigDecimal share, boolean retired, BigDecimal cut) {}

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
        BigDecimal pot = sheets.get(sheetId).getPot();
        return pools.findBySheetIdOrderByIdAsc(sheetId).stream().map(p -> line(p, byId, pot)).toList();
    }

    private Map<Long, Person> peopleOf(String sheetId) {
        return people.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
    }

    private static PoolLine line(Pool pool, Map<Long, Person> byId, BigDecimal pot) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        List<PoolMember> all = pool.getMembers();
        boolean[] retired = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            Person person = byId.get(all.get(i).getPersonId());
            retired[i] = person == null || person.isRetired();
            if (!retired[i]) {
                total = total.add(all.get(i).getShare());
            }
        }
        boolean balanced = total.compareTo(FULL) == 0;
        BigDecimal[] cuts = balanced && pot != null ? cuts(all, retired, pot) : new BigDecimal[all.size()];
        List<MemberLine> members = new java.util.ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            PoolMember m = all.get(i);
            Person person = byId.get(m.getPersonId());
            members.add(new MemberLine(m.getPersonId(), person == null ? "" : person.getName(), m.getShare(),
                    retired[i], cuts[i]));
        }
        return new PoolLine(pool.getId(), pool.getName(), members, total, balanced);
    }

    /**
     * Each member's cut of the pot (members in the order added): the pot times their share over 100,
     * half to even to two decimals, a retired member's 0.00; the remainder goes to the (not retired)
     * member with the largest share, the earliest added on a tie.
     */
    private static BigDecimal[] cuts(List<PoolMember> all, boolean[] retired, BigDecimal pot) {
        BigDecimal[] cuts = new BigDecimal[all.size()];
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        int largest = -1;
        for (int i = 0; i < all.size(); i++) {
            BigDecimal share = all.get(i).getShare();
            if (retired[i]) {
                cuts[i] = BigDecimal.ZERO.setScale(2);
            } else {
                cuts[i] = pot.multiply(share).divide(FULL.setScale(0), 2, RoundingMode.HALF_EVEN);
                if (largest < 0 || share.compareTo(all.get(largest).getShare()) > 0) {
                    largest = i;
                }
            }
            sum = sum.add(cuts[i]);
        }
        if (largest >= 0) {
            cuts[largest] = cuts[largest].add(pot.setScale(2, RoundingMode.HALF_EVEN).subtract(sum));
        }
        return cuts;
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
        return line(saved, peopleOf(sheetId), sheets.get(sheetId).getPot());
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
        return line(saved, peopleOf(sheetId), sheets.get(sheetId).getPot());
    }
}
