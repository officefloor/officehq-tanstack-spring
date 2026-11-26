package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the sheet's pools, each (trimmed) name at most once, and their members: a person at most
 * once per pool, or another pool, each with a share percent. A pool is a member of at most one pool,
 * never contains itself through any chain, and a chain of pools is at most three deep. A pool's total
 * counts a retired member's share (one with a retirement date set, whatever the date) as given; it is
 * balanced when the total is exactly 100.00.
 * <p>
 * A pool's pot is the sheet's pot when it is a member of no pool, and otherwise its cut in the pool
 * above (none when that pool is unbalanced or has no pot). Each member of a balanced pool with a pot
 * has a cut: the pot times their share over the shares of the members with a cut added up, rounded
 * half to even to two decimals. A retired member's cut is 0.00, and so is that of a person with a
 * hold in force on the sheet's today (their share still counts in the total), so their share is
 * spread over the others in proportion to their shares; when no member is left with a cut, each is
 * 0.00, except that when every member (in its dates) is retired, none has a cut (null). The remainder (the pot less the cuts) goes to the member with the smallest non-zero
 * cut, the latest added on a tie (a member with no cut gets none); when no cut is non-zero it goes to
 * the last member with a share, so the cuts total exactly the pot.
 * <p>
 * A membership may carry a from-date and a to-date (both optional, both days included; a to-date
 * before the from-date is refused). A member whose dates do not include the sheet's today is left out
 * entirely: its share is not in the total, and it has no cut (null) and takes no part in the sharing.
 * <p>
 * Each crew is also a pool, listed after the pools (in the order the crews were added) under its
 * name: its lead and members (in the order added) are its members at equal shares, 100.00 split as
 * patrons' shares are (the remainder on the first; a person no longer on the sheet is left out). Its pot is the sheet's pot. A pool's name is never
 * a crew's.
 */
@Service
public class PoolService {

    public static final BigDecimal FULL = new BigDecimal("100.00");

    /** How many pools deep a chain of pools may go. */
    public static final int MAX_DEPTH = 3;

    /**
     * A member as shown: the person (null for a pool), or the member pool's id and name (null for a
     * person), its current name, share, whether retired, and its cut of the pool's pot (null: none).
     */
    public record MemberLine(Long personId, Long poolId, String name, BigDecimal share, boolean retired,
                             BigDecimal cut, LocalDate from, LocalDate to, boolean inForce) {}

    /** A pool as shown: its members, total share and whether it is balanced; {@code crew}: a crew's pool. */
    public record PoolLine(Long id, String name, List<MemberLine> members, BigDecimal total, boolean balanced,
                           boolean crew) {}

    private final PoolRepository pools;
    private final CrewRepository crews;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public PoolService(PoolRepository pools, CrewRepository crews, PersonRepository people, SheetService sheets,
                       Audit audit, RollupService rollup) {
        this.rollup = rollup;
        this.pools = pools;
        this.crews = crews;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<PoolLine> list(String sheetId) {
        sheets.get(sheetId);
        return lines(sheetId);
    }

    private List<PoolLine> lines(String sheetId) {
        Map<Long, Person> byId = peopleOf(sheetId);
        BigDecimal pot = sheets.get(sheetId).getPot();
        LocalDate today = sheets.today(sheetId);
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Pool> poolsById = new LinkedHashMap<>();
        all.forEach(p -> poolsById.put(p.getId(), p));
        Map<Long, Pool> parentOf = parents(all);
        Map<Long, PoolLine> done = new HashMap<>();
        for (Pool p : all) {
            lineOf(p, byId, poolsById, parentOf, pot, today, done, new HashSet<>());
        }
        List<PoolLine> result = new ArrayList<>(all.stream().map(p -> done.get(p.getId())).toList());
        for (Crew crew : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            result.add(line(crew.getId(), crew.getName(), crewMembers(crew, byId), true, byId, poolsById, pot, today));
        }
        return result;
    }

    /**
     * A crew's pool members: its lead, then its members, at equal shares, the remainder on the first;
     * a person no longer on the sheet (transferred away) is left out.
     */
    private static List<PoolMember> crewMembers(Crew crew, Map<Long, Person> byId) {
        List<Long> ids = new ArrayList<>();
        ids.add(crew.getLeadId());
        crew.getMembers().stream().map(CrewMember::getPersonId).forEach(ids::add);
        ids.removeIf(id -> !byId.containsKey(id));
        if (ids.isEmpty()) return List.of();
        long each = 10000L / ids.size();
        List<PoolMember> members = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            long hundredths = i == 0 ? 10000L - each * (ids.size() - 1) : each;
            members.add(new PoolMember(ids.get(i), BigDecimal.valueOf(hundredths, 2)));
        }
        return members;
    }

    /** The line of a pool, its pot taken from the pool above (worked out first), or the sheet's. */
    private static PoolLine lineOf(Pool pool, Map<Long, Person> byId, Map<Long, Pool> poolsById,
                                   Map<Long, Pool> parentOf, BigDecimal sheetPot, LocalDate today,
                                   Map<Long, PoolLine> done,
                                   Set<Long> visiting) {
        PoolLine known = done.get(pool.getId());
        if (known != null) return known;
        BigDecimal pot = sheetPot;
        Pool parent = parentOf.get(pool.getId());
        if (parent != null) {
            pot = null;
            if (visiting.add(pool.getId())) {
                PoolLine above = lineOf(parent, byId, poolsById, parentOf, sheetPot, today, done, visiting);
                pot = above.members().stream().filter(m -> pool.getId().equals(m.poolId()))
                        .map(MemberLine::cut).filter(Objects::nonNull).findFirst().orElse(null);
            }
        }
        PoolLine line = line(pool.getId(), pool.getName(), pool.getMembers(), false, byId, poolsById, pot, today);
        done.put(pool.getId(), line);
        return line;
    }

    /** Each member pool's id to the pool it is a member of. */
    private static Map<Long, Pool> parents(List<Pool> all) {
        Map<Long, Pool> parentOf = new HashMap<>();
        for (Pool p : all) {
            for (PoolMember m : p.getMembers()) {
                if (m.getMemberPoolId() != null) parentOf.put(m.getMemberPoolId(), p);
            }
        }
        return parentOf;
    }

    private Map<Long, Person> peopleOf(String sheetId) {
        return people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
    }

    private static PoolLine line(Long id, String name, List<PoolMember> all, boolean crew, Map<Long, Person> byId,
                                 Map<Long, Pool> poolsById, BigDecimal pot, LocalDate today) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        boolean[] retired = new boolean[all.size()];
        boolean[] held = new boolean[all.size()];
        boolean[] out = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            PoolMember m = all.get(i);
            if (m.getMemberPoolId() != null) {
                retired[i] = !poolsById.containsKey(m.getMemberPoolId());
            } else {
                Person person = byId.get(m.getPersonId());
                retired[i] = person == null || person.isRetired();
                held[i] = person != null && person.heldOn(today);
            }
            out[i] = !m.inForceOn(today);
            if (!out[i]) {
                total = total.add(m.getShare());
            }
        }
        boolean balanced = total.compareTo(FULL) == 0;
        BigDecimal[] cuts = balanced && pot != null ? cuts(all, retired, held, out, pot) : new BigDecimal[all.size()];
        List<MemberLine> members = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            PoolMember m = all.get(i);
            if (m.getMemberPoolId() != null) {
                Pool member = poolsById.get(m.getMemberPoolId());
                members.add(new MemberLine(null, m.getMemberPoolId(), member == null ? "" : member.getName(),
                        m.getShare(), retired[i], cuts[i], m.getFrom(), m.getTo(), !out[i]));
            } else {
                Person person = byId.get(m.getPersonId());
                members.add(new MemberLine(m.getPersonId(), null, person == null ? "" : person.getName(),
                        m.getShare(), retired[i], cuts[i], m.getFrom(), m.getTo(), !out[i]));
            }
        }
        return new PoolLine(id, name, members, total, balanced, crew);
    }
    /**
     * Each member's cut of the pot (members in the order added): the pot times their share over the
     * shares of the members with a cut (neither retired nor held today) added up, half to even to two
     * decimals, a retired or held member's 0.00; the remainder goes to the member with the smallest
     * non-zero cut, the latest added on a tie, or with no non-zero cut to the last member with a share. With no member left with a cut, each is 0.00, unless
     * every member is retired, when none has a cut (null). A member out of its dates today has no cut (null).
     */
    private static BigDecimal[] cuts(List<PoolMember> all, boolean[] retired, boolean[] held, boolean[] out,
                                     BigDecimal pot) {
        BigDecimal[] cuts = new BigDecimal[all.size()];
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        BigDecimal shares = BigDecimal.ZERO;
        for (int i = 0; i < all.size(); i++) {
            if (!out[i] && !retired[i] && !held[i]) shares = shares.add(all.get(i).getShare());
        }
        boolean anyActive = false;
        for (int i = 0; i < all.size(); i++) {
            if (!out[i] && !retired[i]) anyActive = true;
        }
        if (!anyActive) return cuts;
        int smallest = -1;
        int lastShared = -1;
        for (int i = 0; i < all.size(); i++) {
            if (out[i]) continue;
            BigDecimal share = all.get(i).getShare();
            if (retired[i] || held[i] || shares.signum() == 0) {
                cuts[i] = BigDecimal.ZERO.setScale(2);
            } else {
                cuts[i] = pot.multiply(share).divide(shares, 2, RoundingMode.HALF_EVEN);
                if (share.signum() != 0) lastShared = i;
                if (cuts[i].signum() != 0
                        && (smallest < 0 || cuts[i].abs().compareTo(cuts[smallest].abs()) <= 0)) {
                    smallest = i;
                }
            }
            sum = sum.add(cuts[i]);
        }
        int to = smallest >= 0 ? smallest : lastShared;
        if (to >= 0) {
            cuts[to] = cuts[to].add(pot.setScale(2, RoundingMode.HALF_EVEN).subtract(sum));
        }
        return cuts;
    }

    /**
     * The key a member's cut is kept under: its pool ({@code pool-<id>} or {@code crew-<id>}), then the
     * member ({@code p<person id>} or {@code pool-<pool name>}).
     */
    public static String memberKey(PoolLine pool, MemberLine member) {
        return (pool.crew() ? "crew-" : "pool-") + pool.id() + "-"
                + (member.poolId() == null ? "p" + member.personId() : "pool-" + member.name());
    }

    /** Every pool member's cut as it stands now (by {@link #memberKey}); a member with no cut is left out. */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> cutsNow(String sheetId) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (PoolLine pool : lines(sheetId)) {
            for (MemberLine m : pool.members()) {
                if (m.cut() != null) out.put(memberKey(pool, m), m.cut());
            }
        }
        return out;
    }

    /**
     * Each person's cut total as it stands now (by person id): their cuts across every pool and crew
     * they are a member of, added up; a member with no cut adds nothing, and a person with none is left out.
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> cutTotals(String sheetId) {
        Map<Long, BigDecimal> out = new HashMap<>();
        for (PoolLine pool : lines(sheetId)) {
            for (MemberLine m : pool.members()) {
                if (m.personId() != null && m.cut() != null) out.merge(m.personId(), m.cut(), BigDecimal::add);
            }
        }
        return out;
    }

    /** Adds a pool (name trimmed); a name already on the sheet, as a pool or a crew, is refused. */
    @Transactional
    public PoolLine add(String sheetId, String user, String name) {
        sheets.lock(sheetId);
        String key = name.strip();
        if (pools.existsBySheetIdAndName(sheetId, key)) {
            throw new DuplicatePoolException(key + " is already a pool");
        }
        if (crews.existsBySheetIdAndName(sheetId, key)) {
            throw new DuplicatePoolException(key + " is already a crew");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, key));
        audit.recordOnCommit("POOL_ADDED sheet=" + sheetId + " by=" + user.strip() + " name=" + key);
        return lineNamed(sheetId, saved.getId());
    }

    /** Adds the person to the pool with the share; a person already in it is refused. */
    @Transactional
    public PoolLine addMember(String sheetId, String user, String poolName, Long personId, BigDecimal share,
                              LocalDate from, LocalDate to) {
        checkDates(from, to);
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Pool pool = poolNamed(sheetId, poolName);
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if (pool.getMembers().stream().anyMatch(m -> personId.equals(m.getPersonId()))) {
            throw new DuplicatePoolException(person.getName() + " is already in pool " + pool.getName());
        }
        BigDecimal scaled = share.setScale(2, RoundingMode.UNNECESSARY);
        pool.getMembers().add(new PoolMember(personId, scaled).during(from, to));
        Pool saved = pools.saveAndFlush(pool);
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user.strip() + " pool=" + pool.getName()
                + " name=" + person.getName() + " share=" + scaled.toPlainString() + datesOf(from, to));
        rollup.recordChanges(sheetId, user, before);
        return lineNamed(sheetId, saved.getId());
    }

    /**
     * Adds another pool to the pool with the share. Refused when the member pool is already a member
     * of a pool, when it is the pool itself or contains it through any chain, or when the chain of
     * pools would be more than {@link #MAX_DEPTH} deep.
     */
    @Transactional
    public PoolLine addPoolMember(String sheetId, String user, String poolName, String memberName, BigDecimal share,
                                  LocalDate from, LocalDate to) {
        checkDates(from, to);
        sheets.lock(sheetId);
        RollupService.Snapshot before = rollup.snapshot(sheetId);
        Pool pool = poolNamed(sheetId, poolName);
        Pool member = poolNamed(sheetId, memberName);
        Map<Long, Pool> parentOf = parents(pools.findBySheetIdOrderByIdAsc(sheetId));
        Map<Long, Pool> poolsById = new HashMap<>();
        pools.findBySheetIdOrderByIdAsc(sheetId).forEach(p -> poolsById.put(p.getId(), p));
        if (parentOf.containsKey(member.getId())) {
            throw new PoolNestingException(member.getName() + " is already a member of a pool");
        }
        int above = 0;
        for (Pool p = pool; p != null; p = parentOf.get(p.getId())) {
            if (p.getId().equals(member.getId())) {
                throw new PoolNestingException(pool.getName() + " cannot contain itself");
            }
            above++;
            if (above > MAX_DEPTH + 1) break;
        }
        if (above + height(member, poolsById, 0) > MAX_DEPTH) {
            throw new PoolNestingException("A chain of pools is at most " + MAX_DEPTH + " deep");
        }
        BigDecimal scaled = share.setScale(2, RoundingMode.UNNECESSARY);
        pool.getMembers().add(PoolMember.ofPool(member.getId(), scaled).during(from, to));
        Pool saved = pools.saveAndFlush(pool);
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user.strip() + " pool=" + pool.getName()
                + " name=" + member.getName() + " share=" + scaled.toPlainString() + datesOf(from, to));
        rollup.recordChanges(sheetId, user, before);
        return lineNamed(sheetId, saved.getId());
    }

    /** A to-date before the from-date is refused. */
    private static void checkDates(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new BadPoolMemberDatesException("A membership's to-date cannot be before its from-date");
        }
    }

    /** The audit's date fields, each only when given. */
    private static String datesOf(LocalDate from, LocalDate to) {
        return (from == null ? "" : " from=" + from) + (to == null ? "" : " to=" + to);
    }

    /** How many pools deep the pool goes, itself included. */
    private static int height(Pool pool, Map<Long, Pool> poolsById, int guard) {
        int deepest = 0;
        if (guard <= MAX_DEPTH + 1) {
            for (PoolMember m : pool.getMembers()) {
                Pool child = m.getMemberPoolId() == null ? null : poolsById.get(m.getMemberPoolId());
                if (child != null) deepest = Math.max(deepest, height(child, poolsById, guard + 1));
            }
        }
        return 1 + deepest;
    }

    private Pool poolNamed(String sheetId, String name) {
        String key = name.strip();
        return pools.findBySheetIdAndName(sheetId, key).orElseThrow(() -> new PoolNotFoundException(sheetId, key));
    }

    private PoolLine lineNamed(String sheetId, Long poolId) {
        return lines(sheetId).stream().filter(l -> !l.crew() && l.id().equals(poolId)).findFirst().orElseThrow();
    }
}
