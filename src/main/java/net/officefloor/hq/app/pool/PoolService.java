package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.patron.PatronService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's pools. A pool's total share is the sum of its members' shares, a retired member's
 * (retirement date set, whatever the date) counting as given; it is balanced when that is exactly 100.00.
 * When the sheet has a pot, each member of a balanced pool has a cut: the pot times their share
 * divided by 100, rounded half to even to two decimals; the remainder,
 * the pot minus the cuts added up, goes to the member with the smallest non-zero cut (the latest added
 * on a tie; a pool with no non-zero cut gives it to the last member with a share in the cuts), so the
 * cuts total exactly the pot. An unbalanced pool, or no pot, has no cuts (blank).
 * A person with a hold in force on the sheet's today (a hold whose dates include today) has no cut
 * (0.00): their share is spread over the members with a cut, each member's cut then being the pot
 * times their share divided by the shares of the members with a cut added up, rounded half to even,
 * the remainder as above among them (every cut 0.00 when no member has a cut). The
 * pool's total share and balance are unchanged by a hold.
 * A retired member is left out of the cuts the same way (cut 0.00, their share spread over the members
 * with a cut); a pool whose every member (in its dates) is retired has no cuts (blank).
 * A member may be another pool (never retired): a pool that is a member of another has its cut there
 * as its pot; the sheet's pot is the pot of a pool that is a member of none.
 * A membership may carry a from-date and a to-date (each optional); a member whose dates do not include
 * the sheet's today is left out entirely: not in the total share, not in the balance, and no cut (blank).
 * Every crew is also a pool, listed after the stored pools (crews in the order added) under the crew's
 * name: its lead then its members, sharing 100.00 equally as patrons' shares are (the remainder on the
 * lead), and it has cuts like any pool; a crew with no lead (its lead left the sheet)
 * is its members alone. A pool and a crew may not share a name.
 */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    /** Pools chained inside one another are at most this many deep. */
    private static final int MAX_DEPTH = 3;

    /**
     * A member as shown: the person (null for a pool member), the member pool's name (null for a
     * person), the name, its share, whether retired, its cut (blank: none), its from-date and to-date
     * (null: none), whether its dates include the sheet's today, and its cuts fixed when periods were
     * closed or soft-closed (by period id; blank: none then).
     */
    public record MemberView(Long personId, String pool, String name, String share, boolean retired, String cut,
            LocalDate from, LocalDate to, boolean current, Map<Long, String> fixedCuts) {
    }

    /** A pool as shown, with its total share, whether it is balanced, and whether it is a crew's. */
    public record PoolView(String name, String totalShare, boolean balanced, List<MemberView> members,
            boolean crew) {
    }

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final PeriodPoolCutRepository fixed;
    private final SheetService sheets;
    private final Audit audit;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
            CrewRepository crews, CrewMemberRepository crewMembers, PeriodPoolCutRepository fixed,
            SheetService sheets, Audit audit) {
        this.fixed = fixed;
        this.pools = pools;
        this.members = members;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /**
     * The sheet's pools, in the order they were added, each with its members in the order they were
     * added. A pool that is a member of none has the sheet's pot; a pool that is a member of another
     * has its cut there as its pot (none when the pool above has no cuts).
     */
    @Transactional(readOnly = true)
    public List<PoolView> list(String sheet) {
        sheets.today(sheet); // refuses an unknown sheet
        BigDecimal pot = sheets.pot(sheet);
        LocalDate today = sheets.today(sheet);
        List<Pool> all = new ArrayList<>(pools.findBySheetIdOrderByIdAsc(sheet));
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheet).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = new HashMap<>(members
                .findByPoolIdInOrderByIdAsc(all.stream().map(Pool::getId).toList()).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId)));
        addCrewPools(sheet, all, byPool, byId.keySet());
        Map<Long, Pool> poolById = all.stream().collect(Collectors.toMap(Pool::getId, Function.identity()));

        Map<Long, boolean[]> retiredOf = new HashMap<>();
        Map<Long, boolean[]> heldOf = new HashMap<>();
        Map<Long, boolean[]> outOf = new HashMap<>();
        Map<Long, BigDecimal> totalOf = new HashMap<>();
        Map<Long, PoolMember> membershipOf = new HashMap<>();
        for (Pool p : all) {
            List<PoolMember> ms = byPool.getOrDefault(p.getId(), List.of());
            boolean[] retired = new boolean[ms.size()];
            boolean[] held = new boolean[ms.size()];
            boolean[] out = new boolean[ms.size()];
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            for (int i = 0; i < ms.size(); i++) {
                PoolMember m = ms.get(i);
                out[i] = !m.coversDate(today);
                if (m.getMemberPoolId() != null) {
                    membershipOf.put(m.getMemberPoolId(), m);
                } else {
                    Person person = byId.get(m.getPersonId());
                    retired[i] = person != null && person.getRetiredFrom() != null;
                    held[i] = person != null && person.isHeldOn(today);
                }
                if (!out[i]) {
                    total = total.add(m.getShare());
                }
            }
            retiredOf.put(p.getId(), retired);
            outOf.put(p.getId(), out);
            heldOf.put(p.getId(), held);
            totalOf.put(p.getId(), total);
        }

        // the cuts fixed when periods were closed or soft-closed: by pool name, then member key, then period id
        Map<String, Map<String, Map<Long, String>>> fixedOf = new HashMap<>();
        for (PeriodPoolCut c : fixed.findBySheetId(sheet)) {
            fixedOf.computeIfAbsent(c.getPoolName(), k -> new HashMap<>())
                    .computeIfAbsent(c.getMemberKey(), k -> new HashMap<>()).put(c.getPeriodId(), c.getCut());
        }

        Map<Long, BigDecimal[]> cutsOf = new HashMap<>();
        for (Pool p : all) {
            cutsFor(p.getId(), pot, byPool, retiredOf, heldOf, outOf, totalOf, membershipOf, cutsOf, 0);
        }

        return all.stream().map(p -> {
            List<PoolMember> ms = byPool.getOrDefault(p.getId(), List.of());
            boolean[] retired = retiredOf.get(p.getId());
            BigDecimal total = totalOf.get(p.getId());
            BigDecimal[] cuts = cutsOf.get(p.getId());
            boolean[] out = outOf.get(p.getId());
            List<MemberView> views = new ArrayList<>();
            for (int i = 0; i < ms.size(); i++) {
                PoolMember m = ms.get(i);
                String cut = cuts == null || cuts[i] == null ? "" : cuts[i].toPlainString();
                String share = m.getShare().setScale(2).toPlainString();
                Map<String, Map<Long, String>> fixedInPool = fixedOf.getOrDefault(p.getName(), Map.of());
                if (m.getMemberPoolId() != null) {
                    Pool inner = poolById.get(m.getMemberPoolId());
                    String n = inner == null ? "" : inner.getName();
                    views.add(new MemberView(null, n, n, share, false, cut, m.getFromDate(), m.getToDate(), !out[i],
                            fixedInPool.getOrDefault(memberKey(null, n), Map.of())));
                } else {
                    Person person = byId.get(m.getPersonId());
                    views.add(new MemberView(m.getPersonId(), null, person == null ? "" : person.getName(), share,
                            retired[i], cut, m.getFromDate(), m.getToDate(), !out[i],
                            fixedInPool.getOrDefault(memberKey(m.getPersonId(), null), Map.of())));
                }
            }
            return new PoolView(p.getName(), total.toPlainString(), total.compareTo(HUNDRED) == 0, views,
                    p.getId() < 0);
        }).toList();
    }

    /** A member's key among its pool's fixed cuts: "person:<id>" for a person, "pool:<name>" for a pool. */
    static String memberKey(Long personId, String pool) {
        return personId != null ? "person:" + personId : "pool:" + pool;
    }

    /**
     * Fixes (afresh) every pool member's cut for the period as it stands now: the cut each pool shows
     * (blank when the pool shows none or the member is out of its dates), kept until the period reopens.
     */
    @Transactional
    public void fixCuts(String sheet, Long periodId) {
        fixed.deleteByPeriodId(periodId);
        fixed.flush();
        for (PoolView p : list(sheet)) {
            for (MemberView m : p.members()) {
                String cut = p.balanced() && m.current() ? m.cut() : "";
                fixed.save(new PeriodPoolCut(sheet, periodId, p.name(), memberKey(m.personId(), m.pool()), cut));
            }
        }
        fixed.flush();
    }

    /** Makes the period's pool cuts live again: drops those fixed for it. */
    @Transactional
    public void unfixCuts(Long periodId) {
        fixed.deleteByPeriodId(periodId);
        fixed.flush();
    }

    /**
     * Adds each crew as a pool (not stored, keyed by the crew's id negated so it never meets a stored
     * pool's): the lead then the members, 100.00 split equally as patrons' shares are, the remainder
     * on the lead.
     */
    private void addCrewPools(String sheet, List<Pool> all, Map<Long, List<PoolMember>> byPool,
            java.util.Set<Long> onSheet) {
        List<Crew> cs = crews.findBySheetIdOrderByIdAsc(sheet);
        if (cs.isEmpty()) {
            return;
        }
        Map<Long, List<CrewMember>> byCrew = crewMembers
                .findByCrewIdInOrderByIdAsc(cs.stream().map(Crew::getId).toList()).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        for (Crew c : cs) {
            Long key = -c.getId();
            all.add(Pool.ofCrew(key, sheet, c.getName()));
            List<Long> ids = new ArrayList<>();
            if (c.getLeadId() != null) {
                ids.add(c.getLeadId());
            }
            byCrew.getOrDefault(c.getId(), List.of()).forEach(m -> ids.add(m.getPersonId()));
            ids.removeIf(id -> !onSheet.contains(id));
            List<PoolMember> ms = new ArrayList<>();
            for (PatronService.PatronShare s : PatronService.shares(ids)) {
                ms.add(new PoolMember(key, s.patronId(), s.share()));
            }
            byPool.put(key, ms);
        }
    }

    /** The cuts of a pool (null: none), worked out once its pot is known from the pool above, if any. */
    private static BigDecimal[] cutsFor(Long poolId, BigDecimal sheetPot, Map<Long, List<PoolMember>> byPool,
            Map<Long, boolean[]> retiredOf, Map<Long, boolean[]> heldOf, Map<Long, boolean[]> outOf,
            Map<Long, BigDecimal> totalOf, Map<Long, PoolMember> membershipOf, Map<Long, BigDecimal[]> cutsOf,
            int depth) {
        if (cutsOf.containsKey(poolId)) {
            return cutsOf.get(poolId);
        }
        BigDecimal pot;
        PoolMember membership = membershipOf.get(poolId);
        if (membership == null) {
            pot = sheetPot;
        } else if (depth > MAX_DEPTH * 2) {
            pot = null; // a guard only: chains are refused before they could loop
        } else {
            BigDecimal[] above = cutsFor(membership.getPoolId(), sheetPot, byPool, retiredOf, heldOf, outOf, totalOf,
                    membershipOf, cutsOf, depth + 1);
            pot = null;
            if (above != null) {
                List<PoolMember> aboveMembers = byPool.getOrDefault(membership.getPoolId(), List.of());
                int at = aboveMembers.indexOf(membership);
                pot = at < 0 ? null : above[at]; // null too when the membership is out of its dates
            }
        }
        List<PoolMember> ms = byPool.getOrDefault(poolId, List.of());
        BigDecimal[] cuts = pot != null && totalOf.get(poolId).compareTo(HUNDRED) == 0
                ? cuts(pot, ms, retiredOf.get(poolId), heldOf.get(poolId), outOf.get(poolId))
                : null;
        cutsOf.put(poolId, cuts);
        return cuts;
    }

    /**
     * The cuts of a balanced pool's members (in the order added): the pot times each share divided by
     * the shares of the members with a cut added up (100 when none is held), rounded half to even to
     * two decimals; a retired or held member's is 0.00. The remainder goes to the member with the
     * smallest non-zero cut, the latest added on a tie; with no non-zero cut, to the last member with a cut. No member with a cut: every cut is 0.00.
     * A member out of its dates is left out and has no cut at all (null). Every member (in its dates)
     * retired: no cuts at all (null).
     */
    private static BigDecimal[] cuts(BigDecimal pot, List<PoolMember> ms, boolean[] retired, boolean[] held,
            boolean[] out) {
        BigDecimal[] cuts = new BigDecimal[ms.size()];
        boolean allRetired = true;
        for (int i = 0; i < ms.size(); i++) {
            if (!out[i] && !retired[i]) {
                allRetired = false;
            }
        }
        if (allRetired) {
            return cuts;
        }
        BigDecimal denominator = BigDecimal.ZERO.setScale(2);
        for (int i = 0; i < ms.size(); i++) {
            if (!retired[i] && !held[i] && !out[i]) {
                denominator = denominator.add(ms.get(i).getShare());
            }
        }
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        int smallest = -1;
        int lastWithCut = -1;
        for (int i = 0; i < ms.size(); i++) {
            BigDecimal share = ms.get(i).getShare();
            if (out[i]) {
                cuts[i] = null;
                continue;
            }
            boolean hasCut = !retired[i] && !held[i] && denominator.signum() > 0;
            cuts[i] = !hasCut ? BigDecimal.ZERO.setScale(2)
                    : pot.multiply(share).divide(denominator, 2, RoundingMode.HALF_EVEN);
            sum = sum.add(cuts[i]);
            if (hasCut) {
                lastWithCut = i;
                if (cuts[i].signum() != 0 && (smallest < 0 || cuts[i].compareTo(cuts[smallest]) <= 0)) {
                    smallest = i;
                }
            }
        }
        int to = smallest >= 0 ? smallest : lastWithCut;
        if (to >= 0) {
            cuts[to] = cuts[to].add(pot.setScale(2).subtract(sum));
        }
        return cuts;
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
        if (crews.existsBySheetIdAndName(sheet, n)) {
            throw new PoolRefusedException(n + " is already a crew");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheet, n));
        audit.recordOnCommit("POOL_ADDED sheet=" + sheet + " by=" + user.strip() + " name=" + n);
        return saved;
    }

    /**
     * Adds a member to a pool with a share (two decimals, more than 0.00, at most 100.00), writing
     * POOL_MEMBER_ADDED: a person (personId), or another pool (memberPool, by name). A person already in
     * the pool or a bad share is refused; so is a pool already a member of a pool, one that would
     * contain itself through any chain, or one making a chain of pools more than three deep. The
     * membership may carry a from-date and a to-date (each optional, written at the end of the record
     * when given); a to-date before the from-date is refused.
     */
    @Transactional
    public void addMember(String sheet, String user, String poolName, Long personId, String memberPool,
            String share, LocalDate from, LocalDate to) {
        sheets.today(sheet); // refuses an unknown sheet
        if (from != null && to != null && to.isBefore(from)) {
            throw new PoolRefusedException("A to-date may not be before the from-date");
        }
        Pool pool = pools.findBySheetIdAndName(sheet, poolName == null ? "" : poolName.strip())
                .orElseThrow(() -> new PoolRefusedException("No such pool"));
        String inner = memberPool == null ? "" : memberPool.strip();
        if (!inner.isEmpty()) {
            if (personId != null) {
                throw new PoolRefusedException("Choose a person or a pool, not both");
            }
            addPoolMember(sheet, user, pool, inner, share, from, to);
            return;
        }
        if (personId == null) {
            throw new PoolRefusedException("Choose a person");
        }
        Person person = people.findByIdAndSheetId(personId, sheet)
                .orElseThrow(() -> new PoolRefusedException("No such person"));
        BigDecimal s = parseShare(share);
        if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
            throw new PoolRefusedException(person.getName() + " is already in " + pool.getName());
        }
        PoolMember m = new PoolMember(pool.getId(), person.getId(), s);
        m.setDates(from, to);
        members.saveAndFlush(m);
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheet + " by=" + user.strip() + " pool=" + pool.getName()
                + " name=" + person.getName() + " share=" + s.toPlainString() + dates(from, to));
    }

    private void addPoolMember(String sheet, String user, Pool pool, String innerName, String share,
            LocalDate from, LocalDate to) {
        Pool inner = pools.findBySheetIdAndName(sheet, innerName)
                .orElseThrow(() -> new PoolRefusedException("No such pool"));
        BigDecimal s = parseShare(share);
        if (inner.getId().equals(pool.getId())) {
            throw new PoolRefusedException("A pool cannot contain itself");
        }
        if (members.findByMemberPoolId(inner.getId()).isPresent()) {
            throw new PoolRefusedException(inner.getName() + " is already a member of a pool");
        }
        // the chain above the pool, the pool itself first: it may not hold the member pool
        int above = 0;
        Long at = pool.getId();
        for (int guard = 0; at != null && guard <= MAX_DEPTH * 2; guard++) {
            if (at.equals(inner.getId())) {
                throw new PoolRefusedException("A pool cannot contain itself through a chain of pools");
            }
            above++;
            at = members.findByMemberPoolId(at).map(PoolMember::getPoolId).orElse(null);
        }
        if (above + height(inner.getId(), 0) > MAX_DEPTH) {
            throw new PoolRefusedException("A chain of pools is at most " + MAX_DEPTH + " deep");
        }
        PoolMember m = PoolMember.ofPool(pool.getId(), inner.getId(), s);
        m.setDates(from, to);
        members.saveAndFlush(m);
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheet + " by=" + user.strip() + " pool=" + pool.getName()
                + " name=" + inner.getName() + " share=" + s.toPlainString() + dates(from, to));
    }

    /** The audit fields for a membership's dates: from= and to=, each only when given. */
    private static String dates(LocalDate from, LocalDate to) {
        return (from == null ? "" : " from=" + from) + (to == null ? "" : " to=" + to);
    }

    /** How many pools deep the chain below a pool goes, the pool itself counting one. */
    private int height(Long poolId, int depth) {
        if (depth > MAX_DEPTH * 2) {
            return depth;
        }
        int most = 0;
        for (PoolMember m : members.findByPoolIdInOrderByIdAsc(List.of(poolId))) {
            if (m.getMemberPoolId() != null) {
                most = Math.max(most, height(m.getMemberPoolId(), depth + 1));
            }
        }
        return 1 + most;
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
