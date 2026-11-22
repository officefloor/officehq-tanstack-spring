package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's pools. A pool's total share is the sum of its members' shares, a retired member's
 * (retirement date set, whatever the date) counting as 0.00; it is balanced when that is exactly 100.00.
 */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    /** A member as shown: the person, their share, and whether they are retired. */
    public record MemberView(long personId, String name, String share, boolean retired) {
    }

    /** A pool as shown, with its total share and whether it is balanced. */
    public record PoolView(String name, String totalShare, boolean balanced, List<MemberView> members) {
    }

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
            SheetService sheets, Audit audit) {
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The sheet's pools, in the order they were added, each with its members in the order they were added. */
    @Transactional(readOnly = true)
    public List<PoolView> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheet);
        Map<Long, Person> byId = people.findBySheetIdOrderByIdAsc(sheet).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = members
                .findByPoolIdInOrderByIdAsc(all.stream().map(Pool::getId).toList()).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId));
        return all.stream().map(p -> {
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            List<MemberView> views = new java.util.ArrayList<>();
            for (PoolMember m : byPool.getOrDefault(p.getId(), List.of())) {
                Person person = byId.get(m.getPersonId());
                boolean retired = person != null && person.getRetiredFrom() != null;
                if (!retired) {
                    total = total.add(m.getShare());
                }
                views.add(new MemberView(m.getPersonId(), person == null ? "" : person.getName(),
                        m.getShare().setScale(2).toPlainString(), retired));
            }
            return new PoolView(p.getName(), total.toPlainString(), total.compareTo(HUNDRED) == 0, views);
        }).toList();
    }

    /** Adds a pool (spaces around its name removed), writing POOL_ADDED; a blank or taken name is refused. */
    @Transactional
    public Pool add(String sheet, String user, String name) {
        sheets.today(sheet); // refuses an unknown sheet
        String n = name == null ? "" : name.strip();
        if (n.isEmpty()) {
            throw new PoolRefusedException("A pool name may not be blank");
        }
        if (pools.existsBySheetIdAndName(sheet, n)) {
            throw new PoolRefusedException(n + " is already a pool");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheet, n));
        audit.recordOnCommit("POOL_ADDED sheet=" + sheet + " by=" + user.strip() + " name=" + n);
        return saved;
    }

    /**
     * Adds a person to a pool with a share (two decimals, more than 0.00, at most 100.00), writing
     * POOL_MEMBER_ADDED; a person already in the pool or a bad share is refused.
     */
    @Transactional
    public void addMember(String sheet, String user, String poolName, Long personId, String share) {
        sheets.today(sheet); // refuses an unknown sheet
        Pool pool = pools.findBySheetIdAndName(sheet, poolName == null ? "" : poolName.strip())
                .orElseThrow(() -> new PoolRefusedException("No such pool"));
        if (personId == null) {
            throw new PoolRefusedException("Choose a person");
        }
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PoolRefusedException("No such person"));
        BigDecimal s = parseShare(share);
        if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
            throw new PoolRefusedException(person.getName() + " is already in " + pool.getName());
        }
        members.saveAndFlush(new PoolMember(pool.getId(), person.getId(), s));
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheet + " by=" + user.strip() + " pool=" + pool.getName()
                + " name=" + person.getName() + " share=" + s.toPlainString());
    }

    private static BigDecimal parseShare(String share) {
        String t = share == null ? "" : share.strip();
        if (!t.matches("\\d{1,3}(\\.\\d{1,2})?")) {
            throw new PoolRefusedException("A share is a percent with at most two decimals");
        }
        BigDecimal s = new BigDecimal(t).setScale(2, RoundingMode.UNNECESSARY);
        if (s.signum() <= 0 || s.compareTo(HUNDRED) > 0) {
            throw new PoolRefusedException("A share is more than 0.00 and at most 100.00");
        }
        return s;
    }
}
