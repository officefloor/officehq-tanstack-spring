package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's pools. A pool has a unique name and members: people of the sheet, each with a share
 * percent (two decimals, more than 0.00 and at most 100.00). A pool's total share counts a retired
 * member's share (one with a retirement date set, whatever the date) as 0.00; the pool is balanced
 * when its total is exactly 100.00.
 */
@Service
public class PoolService {

    private static final Pattern SHARE = Pattern.compile("\\d{1,3}(\\.\\d{1,2})?");
    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    /** A member as shown: the person, their share, and whether they count toward the total. */
    public record Member(Person person, BigDecimal share, BigDecimal cut) {

        Member(Person person, BigDecimal share) {
            this(person, share, null);
        }

        Member withCut(BigDecimal cut) {
            return new Member(person, share, cut);
        }
    }

    /** A pool as shown: its members (in the order added), total share and whether balanced. */
    public record PoolState(Pool pool, List<Member> members, BigDecimal total, boolean balanced) {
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

    /** A sheet's pools, in the order they were added, with their members and totals. */
    @Transactional(readOnly = true)
    public List<PoolState> list(String sheetId) {
        Map<Long, Person> byId = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByIdAsc(sheetId)) {
            byId.put(p.getId(), p);
        }
        Map<Long, List<Member>> byPool = new LinkedHashMap<>();
        for (PoolMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            Person p = byId.get(m.getPersonId());
            if (p != null) {
                byPool.computeIfAbsent(m.getPoolId(), k -> new java.util.ArrayList<>()).add(new Member(p, m.getShare()));
            }
        }
        BigDecimal pot = sheets.settings(sheetId).pot();
        return pools.findBySheetIdOrderByIdAsc(sheetId).stream().map(pool -> {
            List<Member> ms = byPool.getOrDefault(pool.getId(), List.of());
            BigDecimal total = ms.stream().filter(m -> !m.person().isRetired()).map(Member::share)
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
            boolean balanced = total.compareTo(HUNDRED) == 0;
            return new PoolState(pool, balanced && pot != null ? cuts(ms, pot) : ms, total, balanced);
        }).toList();
    }

    /**
     * Each member's cut of the pot: the pot times their share / 100, rounded half to even to two
     * decimals (a retired member cuts 0.00); the remainder (the pot minus the cuts added up) goes to
     * the member with the largest share, the earliest added on a tie, so the cuts total the pot.
     */
    static List<Member> cuts(List<Member> ms, BigDecimal pot) {
        List<Member> out = new java.util.ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        int largest = -1;
        for (int i = 0; i < ms.size(); i++) {
            Member m = ms.get(i);
            BigDecimal cut = m.person().isRetired() ? BigDecimal.ZERO.setScale(2)
                    : pot.multiply(m.share()).divide(HUNDRED, 2, RoundingMode.HALF_EVEN);
            if (!m.person().isRetired() && (largest < 0 || m.share().compareTo(ms.get(largest).share()) > 0)) {
                largest = i;
            }
            sum = sum.add(cut);
            out.add(m.withCut(cut));
        }
        if (largest >= 0) {
            Member m = out.get(largest);
            out.set(largest, m.withCut(m.cut().add(pot.subtract(sum)).setScale(2)));
        }
        return out;
    }

    /** Add a pool (name trimmed); a blank name or one already on the sheet is refused (409). */
    @Transactional
    public Pool add(String sheetId, String name, String by) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool needs a name");
        }
        sheets.load(sheetId);
        if (pools.existsBySheetIdAndName(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, n + " is already a pool");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, n));
        audit.change("POOL_ADDED", sheetId, by, "name", n);
        return saved;
    }

    /**
     * Add a person to a pool with a share; a person already in the pool, a person or pool not on the
     * sheet, or a share that is not two decimals, more than 0.00 and at most 100.00, is refused (409).
     */
    @Transactional
    public PoolMember addMember(String sheetId, Long poolId, Long personId, String share, String by) {
        Pool pool = pools.findByIdAndSheetId(poolId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such pool"));
        Person person = personId == null ? null : people.findByIdAndSheetId(personId, sheetId).orElse(null);
        if (person == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "choose a person on the sheet");
        }
        String text = share == null ? "" : share.trim();
        if (!SHARE.matcher(text).matches()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a share has at most two decimals");
        }
        BigDecimal value = new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
        if (value.signum() <= 0 || value.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a share is more than 0.00 and at most 100.00");
        }
        if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, person.getName() + " is already in the pool");
        }
        PoolMember saved = members.saveAndFlush(new PoolMember(sheetId, pool.getId(), person.getId(), value));
        audit.change("POOL_MEMBER_ADDED", sheetId, by, "pool", pool.getName(), "name", person.getName(),
                "share", value.toPlainString());
        return saved;
    }
}
