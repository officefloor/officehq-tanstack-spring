package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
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
 * when its total is exactly 100.00. A member may also be another pool (at most one pool above it, no
 * cycles, a chain at most three pools deep): its pot is its cut in the pool above; the sheet's pot is
 * the pot of each pool that is a member of none.
 */
@Service
public class PoolService {

    private static final Pattern SHARE = Pattern.compile("\\d{1,3}(\\.\\d{1,2})?");
    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    /** The most pools in a chain, the top one included. */
    private static final int MAX_DEPTH = 3;

    /**
     * A member as shown: the person (or, for a pool that is a member, the pool, with person null),
     * their share, and their cut of the pool's pot (null: none).
     */
    public record Member(Person person, Pool pool, BigDecimal share, BigDecimal cut, boolean held) {

        Member(Person person, BigDecimal share, boolean held) {
            this(person, null, share, null, held);
        }

        Member(Pool pool, BigDecimal share) {
            this(null, pool, share, null, false);
        }

        /** A retired person counts 0.00; a pool never retires. */
        public boolean retired() {
            return person != null && person.isRetired();
        }

        /** Whether the member gets a cut: neither retired nor on a hold in force on the sheet's today. */
        boolean cuts() {
            return !retired() && !held;
        }

        Member withCut(BigDecimal cut) {
            return new Member(person, pool, share, cut, held);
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

    /**
     * A sheet's pools, in the order they were added, with their members and totals. A pool that is a
     * member of none has the sheet's pot; a pool that is a member of another has its cut there as its
     * pot (none when the pool above has no cuts). A balanced pool with a pot shows each member's cut.
     */
    @Transactional(readOnly = true)
    public List<PoolState> list(String sheetId) {
        Map<Long, Person> byId = new LinkedHashMap<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            byId.put(p.getId(), p);
        }
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Pool> poolsById = new LinkedHashMap<>();
        for (Pool p : all) {
            poolsById.put(p.getId(), p);
        }
        LocalDate today = sheets.today(sheetId);
        Map<Long, List<Member>> byPool = new LinkedHashMap<>();
        Map<Long, Long> parent = new HashMap<>();
        for (PoolMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            Member member = null;
            if (m.getMemberPoolId() != null) {
                Pool child = poolsById.get(m.getMemberPoolId());
                if (child != null) {
                    member = new Member(child, m.getShare());
                    parent.put(child.getId(), m.getPoolId());
                }
            } else {
                Person p = byId.get(m.getPersonId());
                if (p != null) {
                    member = new Member(p, m.getShare(), p.heldOn(today));
                }
            }
            if (member != null) {
                byPool.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(member);
            }
        }
        BigDecimal pot = sheets.settings(sheetId).pot();
        Map<Long, PoolState> states = new HashMap<>();
        for (Pool pool : all) {
            if (!parent.containsKey(pool.getId())) {
                state(pool, pot, byPool, states);
            }
        }
        // a pool left over is only reachable through a cycle (never stored): it has no pot
        return all.stream().map(pool -> states.computeIfAbsent(pool.getId(),
                k -> plain(pool, byPool.getOrDefault(pool.getId(), List.of()), null))).toList();
    }

    /** Work out a pool's state with its pot, then each member pool's with its cut as their pot. */
    private static void state(Pool pool, BigDecimal pot, Map<Long, List<Member>> byPool, Map<Long, PoolState> states) {
        if (states.containsKey(pool.getId())) {
            return;
        }
        PoolState s = plain(pool, byPool.getOrDefault(pool.getId(), List.of()), pot);
        states.put(pool.getId(), s);
        for (Member m : s.members()) {
            if (m.pool() != null) {
                state(m.pool(), m.cut(), byPool, states);
            }
        }
    }

    private static PoolState plain(Pool pool, List<Member> ms, BigDecimal pot) {
        BigDecimal total = ms.stream().filter(m -> !m.retired()).map(Member::share)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
        boolean balanced = total.compareTo(HUNDRED) == 0;
        return new PoolState(pool, balanced && pot != null ? cuts(ms, pot) : ms, total, balanced);
    }

    /**
     * Each member's cut of the pot: the pot times their share divided by the shares of the members
     * with a cut added up, rounded half to even to two decimals (a retired member, or a person on a
     * hold in force on the sheet's today, cuts 0.00 and their share is spread over the others); the
     * remainder (the pot minus the cuts added up) goes to the member with a cut with the largest share,
     * the earliest added on a tie, so the cuts total the pot. With no member left with a cut, each
     * cuts 0.00.
     */
    static List<Member> cuts(List<Member> ms, BigDecimal pot) {
        List<Member> out = new java.util.ArrayList<>();
        BigDecimal shares = ms.stream().filter(Member::cuts).map(Member::share)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sum = BigDecimal.ZERO;
        int largest = -1;
        for (int i = 0; i < ms.size(); i++) {
            Member m = ms.get(i);
            BigDecimal cut = !m.cuts() ? BigDecimal.ZERO.setScale(2)
                    : pot.multiply(m.share()).divide(shares, 2, RoundingMode.HALF_EVEN);
            if (m.cuts() && (largest < 0 || m.share().compareTo(ms.get(largest).share()) > 0)) {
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
     * Add a member to a pool with a share: a person, or (memberPoolId set) another pool of the sheet.
     * Refused (409): a person already in the pool, a person or pool not on the sheet, a share that is
     * not two decimals, more than 0.00 and at most 100.00; and for a pool, one already a member of a
     * pool, one that would contain itself through any chain, or one that would make a chain of pools
     * more than three deep.
     */
    @Transactional
    public PoolMember addMember(String sheetId, Long poolId, Long personId, Long memberPoolId, String share, String by) {
        Pool pool = pools.findByIdAndSheetId(poolId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "no such pool"));
        Person person = null;
        Pool child = null;
        if (memberPoolId != null) {
            child = pools.findByIdAndSheetId(memberPoolId, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "choose a pool on the sheet"));
        } else {
            person = personId == null ? null : people.findByIdAndSheetId(personId, sheetId).orElse(null);
            if (person == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "choose a person on the sheet");
            }
        }
        String text = share == null ? "" : share.trim();
        if (!SHARE.matcher(text).matches()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a share has at most two decimals");
        }
        BigDecimal value = new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
        if (value.signum() <= 0 || value.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a share is more than 0.00 and at most 100.00");
        }
        PoolMember saved;
        String name;
        if (child != null) {
            checkNesting(sheetId, pool, child);
            saved = members.saveAndFlush(PoolMember.ofPool(sheetId, pool.getId(), child.getId(), value));
            name = child.getName();
        } else {
            if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, person.getName() + " is already in the pool");
            }
            saved = members.saveAndFlush(new PoolMember(sheetId, pool.getId(), person.getId(), value));
            name = person.getName();
        }
        audit.change("POOL_MEMBER_ADDED", sheetId, by, "pool", pool.getName(), "name", name,
                "share", value.toPlainString());
        return saved;
    }

    /** Refuse making {@code child} a member of {@code pool} when it breaks the nesting rules. */
    private void checkNesting(String sheetId, Pool pool, Pool child) {
        Map<Long, Long> parent = new HashMap<>();
        Map<Long, List<Long>> children = new HashMap<>();
        for (PoolMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            if (m.getMemberPoolId() != null) {
                parent.put(m.getMemberPoolId(), m.getPoolId());
                children.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(m.getMemberPoolId());
            }
        }
        if (parent.containsKey(child.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, child.getName() + " is already a member of a pool");
        }
        // the pools from `pool` up to the top, `pool` first
        int above = 0;
        Set<Long> seen = new HashSet<>();
        for (Long p = pool.getId(); p != null && seen.add(p); p = parent.get(p)) {
            if (p.equals(child.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool cannot contain itself");
            }
            above++;
        }
        if (above + height(child.getId(), children, new HashSet<>()) > MAX_DEPTH) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a chain of pools is at most " + MAX_DEPTH + " deep");
        }
    }

    /** How many levels of pools a pool heads: 1 for one with no member pools. */
    private static int height(Long pool, Map<Long, List<Long>> children, Set<Long> seen) {
        if (!seen.add(pool)) {
            return 0;
        }
        int h = 0;
        for (Long c : children.getOrDefault(pool, List.of())) {
            h = Math.max(h, height(c, children, seen));
        }
        return h + 1;
    }
}
