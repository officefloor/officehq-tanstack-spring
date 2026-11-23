package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The pools on each sheet and their members. */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final SheetRepository sheetRepository;
    private final Audit audit;
    private final net.officefloor.hq.app.crew.CrewRepository crews;
    private final net.officefloor.hq.app.rollup.RollupService rollup;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
            SheetService sheets, SheetRepository sheetRepository, Audit audit,
            net.officefloor.hq.app.crew.CrewRepository crews, net.officefloor.hq.app.rollup.RollupService rollup) {
        this.rollup = rollup;
        this.crews = crews;
        this.sheetRepository = sheetRepository;
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Pool> list(String sheetId) {
        return pools.findBySheetIdOrderByNameAsc(sheetId);
    }

    @Transactional(readOnly = true)
    public List<PoolMember> members(List<Pool> of) {
        if (of.isEmpty()) {
            return List.of();
        }
        return members.findByPoolIdInOrderByIdAsc(of.stream().map(Pool::getId).toList());
    }

    /** The sheet's pot, or null for none. */
    @Transactional(readOnly = true)
    public BigDecimal pot(String sheetId) {
        return sheetRepository.findById(sheetId).map(Sheet::getPot).orElse(null);
    }

    /** The sheet's today, which decides whose hold is in force. */
    @Transactional(readOnly = true)
    public java.time.LocalDate today(String sheetId) {
        return sheets.today(sheetId);
    }

    /** The cut of each member of a balanced pool, in the members' order. A member with no cut (one
     *  retired, or one with a hold in force on the sheet's today) gets 0.00; each other member gets
     *  the pot times their share over the shares of the members with a cut added up, rounded half to
     *  even to two decimals, and the remainder (the pot less those cuts) goes to the member with the
     *  smallest non-zero cut, the latest added on a tie (a member with no cut gets none); when no
     *  member has a non-zero cut it goes to the last member with a cut, so the cuts total exactly the pot.
     *  When no member is left with a cut, every cut is 0.00. {@code noCut} marks who gets none. */
    public static List<BigDecimal> cuts(BigDecimal pot, List<BigDecimal> shares, List<Boolean> noCut) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        BigDecimal counted = BigDecimal.ZERO;
        for (int i = 0; i < shares.size(); i++) {
            if (!noCut.get(i)) {
                counted = counted.add(shares.get(i));
            }
        }
        List<BigDecimal> out = new ArrayList<>();
        if (counted.signum() <= 0) {
            for (int i = 0; i < shares.size(); i++) {
                out.add(zero);
            }
            return out;
        }
        BigDecimal sum = zero;
        int smallest = -1;
        int last = -1;
        for (int i = 0; i < shares.size(); i++) {
            BigDecimal cut = noCut.get(i) ? zero
                    : pot.multiply(shares.get(i)).divide(counted, 2, RoundingMode.HALF_EVEN);
            out.add(cut);
            sum = sum.add(cut);
            if (noCut.get(i)) {
                continue;
            }
            last = i;
            if (cut.signum() != 0 && (smallest < 0 || cut.compareTo(out.get(smallest)) <= 0)) {
                smallest = i;
            }
        }
        int to = smallest >= 0 ? smallest : last;
        out.set(to, out.get(to).add(pot.setScale(2, RoundingMode.HALF_EVEN).subtract(sum)));
        return out;
    }

    /** Add a pool under its (trimmed) name. A blank name, or one already used on the sheet by a
     *  pool or a crew (a crew is a pool too), is refused. Audited as POOL_ADDED. */
    @Transactional
    public Pool add(String sheetId, String user, String name) {
        sheets.lock(sheetId, user);
        String key = name == null ? "" : name.trim();
        if (key.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A pool needs a name");
        }
        if (pools.existsBySheetIdAndName(sheetId, key)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool of that name already exists");
        }
        if (crews.existsBySheetIdAndName(sheetId, key)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A crew of that name already exists");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, key));
        audit.recordOnCommit("POOL_ADDED sheet=" + sheetId + " by=" + user + " name=" + key);
        return saved;
    }

    /** Add a person to a pool with a share percent: more than 0.00 and at most 100.00, with up to
     *  two decimals, and an optional from-date and to-date (a to-date before the from-date is refused).
     *  A person already in the pool is refused. Audited as POOL_MEMBER_ADDED, with from=<date> and
     *  to=<date> at the end when given. */
    @Transactional
    public PoolMember addMember(String sheetId, String user, String poolName, long personId, BigDecimal share,
            LocalDate from, LocalDate to) {
        sheets.lock(sheetId, user);
        net.officefloor.hq.app.rollup.RollupService.Snapshot before = rollup.snapshot(sheetId);
        Pool pool = pools.findBySheetIdAndName(sheetId, poolName == null ? "" : poolName.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool"));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        checkShare(share);
        checkDates(from, to);
        if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the pool");
        }
        BigDecimal pct = share.setScale(2, RoundingMode.UNNECESSARY);
        PoolMember saved = members.saveAndFlush(new PoolMember(pool.getId(), person.getId(), pct).dated(from, to));
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " pool=" + pool.getName()
                + " name=" + person.getName() + " share=" + pct.toPlainString() + datesField(from, to));
        // The cuts move with it, and each person's due-total is held to the cap less their cut total.
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** The deepest a chain of pools may be: a pool, a pool in it, and a pool in that. */
    public static final int MAX_DEPTH = 3;

    /** A membership's dates: a to-date before the from-date is refused. */
    private static void checkDates(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A to-date is on or after the from-date");
        }
    }

    /** The audit fields for a membership's dates: from=<date> and to=<date>, each only when given. */
    private static String datesField(LocalDate from, LocalDate to) {
        return (from == null ? "" : " from=" + from) + (to == null ? "" : " to=" + to);
    }

    private static void checkShare(BigDecimal share) {
        if (share == null || share.stripTrailingZeros().scale() > 2 || share.signum() <= 0
                || share.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A share is more than 0.00 and at most 100.00, with up to two decimals");
        }
    }

    /** Add another pool of the sheet to a pool with a share percent, as for a person. Refused when
     *  the member pool is already a member of a pool, when it is the pool itself or contains it
     *  through any chain, or when the chain of pools would be more than {@link #MAX_DEPTH} deep.
     *  Audited as POOL_MEMBER_ADDED with the member pool's name. */
    @Transactional
    public PoolMember addPoolMember(String sheetId, String user, String poolName, String memberName, BigDecimal share,
            LocalDate from, LocalDate to) {
        sheets.lock(sheetId, user);
        net.officefloor.hq.app.rollup.RollupService.Snapshot before = rollup.snapshot(sheetId);
        Pool pool = pools.findBySheetIdAndName(sheetId, poolName == null ? "" : poolName.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool"));
        Pool member = pools.findBySheetIdAndName(sheetId, memberName == null ? "" : memberName.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool"));
        checkShare(share);
        checkDates(from, to);
        if (member.getId().equals(pool.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool cannot contain itself");
        }
        if (members.findByMemberPoolId(member.getId()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That pool is already a member of a pool");
        }
        List<Pool> all = pools.findBySheetIdOrderByNameAsc(sheetId);
        Map<Long, Long> parentOf = new HashMap<>();
        Map<Long, List<Long>> childrenOf = new HashMap<>();
        for (PoolMember m : members(all)) {
            if (m.getMemberPoolId() != null) {
                parentOf.put(m.getMemberPoolId(), m.getPoolId());
                childrenOf.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(m.getMemberPoolId());
            }
        }
        // The pool and the pools above it: the member must not be among them.
        int above = 0;
        for (Long at = pool.getId(); at != null; at = parentOf.get(at)) {
            if (at.equals(member.getId()) || above > all.size()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool cannot contain itself");
            }
            above++;
        }
        if (above + height(member.getId(), childrenOf, 0) > MAX_DEPTH) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A chain of pools is at most three deep");
        }
        BigDecimal pct = share.setScale(2, RoundingMode.UNNECESSARY);
        PoolMember saved = members.saveAndFlush(PoolMember.ofPool(pool.getId(), member.getId(), pct).dated(from, to));
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " pool=" + pool.getName()
                + " name=" + member.getName() + " share=" + pct.toPlainString() + datesField(from, to));
        // The cuts move with it, and each person's due-total is held to the cap less their cut total.
        rollup.recordChanges(sheetId, user, before);
        return saved;
    }

    /** How many levels of pools a pool heads: 1 for one with no pool members. */
    private static int height(Long poolId, Map<Long, List<Long>> childrenOf, int guard) {
        int h = 1;
        if (guard > MAX_DEPTH * 4) {
            return h;
        }
        for (Long c : childrenOf.getOrDefault(poolId, List.of())) {
            h = Math.max(h, 1 + height(c, childrenOf, guard + 1));
        }
        return h;
    }
}
