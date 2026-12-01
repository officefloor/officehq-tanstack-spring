package net.officefloor.hq.app.pool;

import net.officefloor.hq.app.rollup.RollupService;
import org.springframework.context.annotation.Lazy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonNotFoundException;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PoolService {

    /** A share percent: up to two decimals. */
    private static final Pattern SHARE = Pattern.compile("\\s*\\d{1,3}(\\.\\d{1,2})?\\s*");

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    /** How deep a chain of pools may be: a pool in a pool in a pool, and no deeper. */
    private static final int MAX_DEPTH = 3;

    /** A member as listed: the person (or, for a pool that is a member, null and the pool's name in
     *  memberPool), their share, whether they are retired (so get no cut, their share spread over the
     *  members with a cut, as a held member's is), and their cut ('' when
     *  none). held: a hold of the person is in force on the sheet's today, so they get no cut and their
     *  share is spread over the members with a cut. dated: the membership's dates include the sheet's
     *  today; a member outside them is left out entirely (no total, no balance, no cut). */
    public record Member(Long personId, String memberPool, String name, BigDecimal share, boolean retired,
            BigDecimal cut, boolean held, boolean dated, LocalDate from, LocalDate to) {

        public Member(Long personId, String memberPool, String name, BigDecimal share, boolean retired,
                BigDecimal cut) {
            this(personId, memberPool, name, share, retired, cut, false, true, null, null);
        }

        /** Whether the member gets a cut: in the pool on the sheet's today, not retired and not held. */
        boolean hasCut() {
            return dated && !retired && !held;
        }
    }

    /** A pool as listed: its members in the order they joined, the total of their counted shares,
     *  whether that total is exactly 100.00, and whether it is a crew (its lead and members at equal
     *  shares, kept from the crew rather than added as members). */
    public record Listed(String name, List<Member> members, BigDecimal totalShare, boolean balanced, boolean crew) {

        public Listed(String name, List<Member> members, BigDecimal totalShare, boolean balanced) {
            this(name, members, totalShare, balanced, false);
        }
    }

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;
    private final RollupService rollup;

    public PoolService(PoolRepository pools, PoolMemberRepository members, CrewRepository crews,
            CrewMemberRepository crewMembers, PersonRepository people, SheetService sheets, ViewerGuard viewers,
            Audit audit, @Lazy RollupService rollup) {
        this.rollup = rollup;
        this.pools = pools;
        this.members = members;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.people = people;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's pools in the order they were added, each with its members, total share and balance.
     *  A retired member (any retirement date set) counts their share as given toward the total, but
     *  gets no cut: it is spread over the members with a cut. A pool that is a member
     *  of none shares out the sheet's pot; a pool that is a member of another shares out its cut there
     *  (so none when the pool above has no cuts). */
    @Transactional(readOnly = true)
    public List<Listed> list(String sheetId) {
        LocalDate today = sheets.today(sheetId); // refuses a sheet never loaded
        BigDecimal pot = sheets.pot(sheetId);
        Map<Long, Person> byId = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Pool> poolById = all.stream().collect(Collectors.toMap(Pool::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId));
        Map<Long, Long> parentOf = new HashMap<>();
        Map<Long, List<Member>> listedBy = new LinkedHashMap<>();
        Map<Long, BigDecimal> totals = new HashMap<>();
        for (Pool pool : all) {
            List<Member> listed = new ArrayList<>();
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            for (PoolMember m : byPool.getOrDefault(pool.getId(), List.of())) {
                if (m.getMemberPoolId() != null) {
                    Pool inner = poolById.get(m.getMemberPoolId());
                    if (inner == null) {
                        continue;
                    }
                    parentOf.put(inner.getId(), pool.getId());
                    boolean dated = m.isMemberOn(today);
                    listed.add(new Member(null, inner.getName(), inner.getName(), m.getShare(), false, null,
                            false, dated, m.getFromDate(), m.getToDate()));
                    if (dated) {
                        total = total.add(m.getShare());
                    }
                    continue;
                }
                Person person = byId.get(m.getPersonId());
                if (person == null) {
                    continue;
                }
                boolean dated = m.isMemberOn(today);
                listed.add(new Member(person.getId(), null, person.getName(), m.getShare(), person.isRetired(),
                        null, person.isHeldOn(today), dated, m.getFromDate(), m.getToDate()));
                if (dated) {
                    total = total.add(m.getShare());
                }
            }
            listedBy.put(pool.getId(), listed);
            totals.put(pool.getId(), total);
        }
        Map<Long, List<Member>> withCuts = new HashMap<>();
        List<Listed> out = new ArrayList<>();
        for (Pool pool : all) {
            BigDecimal total = totals.get(pool.getId());
            out.add(new Listed(pool.getName(), cutsOf(pool.getId(), pot, parentOf, poolById, listedBy, totals,
                    withCuts, new HashSet<>()), total, total.compareTo(HUNDRED) == 0));
        }
        out.addAll(crewPools(sheetId, today, pot, byId));
        return out;
    }

    /** Each crew as a pool, after the sheet's own pools, in the order the crews were added: its lead
     *  then its members in the order they joined, at equal shares of 100.00 (each rounded half to even,
     *  the remainder on the lead), sharing out the sheet's pot as any pool that is a member of none. */
    private List<Listed> crewPools(String sheetId, LocalDate today, BigDecimal pot, Map<Long, Person> byId) {
        Map<Long, List<CrewMember>> byCrew = crewMembers.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        List<Listed> out = new ArrayList<>();
        for (Crew crew : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            List<Person> in = new ArrayList<>();
            Person lead = byId.get(crew.getLeadId());
            if (lead != null) {
                in.add(lead);
            }
            for (CrewMember m : byCrew.getOrDefault(crew.getId(), List.of())) {
                Person p = byId.get(m.getPersonId());
                if (p != null && !in.contains(p)) {
                    in.add(p);
                }
            }
            List<Member> listed = new ArrayList<>();
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            if (!in.isEmpty()) {
                BigDecimal each = HUNDRED.divide(BigDecimal.valueOf(in.size()), 2, RoundingMode.HALF_EVEN);
                BigDecimal remainder = HUNDRED.subtract(each.multiply(BigDecimal.valueOf(in.size())));
                for (int i = 0; i < in.size(); i++) {
                    Person p = in.get(i);
                    BigDecimal share = i == 0 ? each.add(remainder) : each;
                    listed.add(new Member(p.getId(), null, p.getName(), share, p.isRetired(), null,
                            p.isHeldOn(today), true, null, null));
                    total = total.add(share);
                }
            }
            boolean balanced = total.compareTo(HUNDRED) == 0;
            out.add(new Listed(crew.getName(), balanced && pot != null ? withCuts(listed, pot) : listed, total,
                    balanced, true));
        }
        return out;
    }

    /** The pool's members with their cuts of its pot (the sheet's pot for a pool that is a member of
     *  none, else its cut in the pool above), worked out once per pool. */
    private List<Member> cutsOf(Long poolId, BigDecimal sheetPot, Map<Long, Long> parentOf,
            Map<Long, Pool> poolById, Map<Long, List<Member>> listedBy, Map<Long, BigDecimal> totals,
            Map<Long, List<Member>> done, Set<Long> visiting) {
        List<Member> known = done.get(poolId);
        if (known != null) {
            return known;
        }
        List<Member> listed = listedBy.get(poolId);
        if (!visiting.add(poolId)) {
            return listed; // a loop in the store: no cuts
        }
        BigDecimal pot = sheetPot;
        Long parent = parentOf.get(poolId);
        if (parent != null) {
            pot = null;
            String name = poolById.get(poolId).getName();
            for (Member m : cutsOf(parent, sheetPot, parentOf, poolById, listedBy, totals, done, visiting)) {
                if (m.personId() == null && name.equals(m.memberPool())) {
                    pot = m.cut();
                }
            }
        }
        boolean balanced = totals.get(poolId).compareTo(HUNDRED) == 0;
        List<Member> result = balanced && pot != null ? withCuts(listed, pot) : listed;
        done.put(poolId, result);
        return result;
    }

    /** The members with their cuts of the pot: the pot times their share divided by the shares of the
     *  members with a cut (neither retired nor held) added up, rounded half to even to two decimals (a
     *  retired or held member's 0.00); the remainder (the pot minus the cuts) goes to the member with the
     *  smallest non-zero cut, the latest added on a tie (or, when no cut is non-zero, the last member
     *  with a cut), so the cuts total exactly the pot. When
     *  no member has a cut, each shows 0.00 — unless every member in the pool on the sheet's today is
     *  retired, when the pool shows no cuts. */
    private static List<Member> withCuts(List<Member> listed, BigDecimal pot) {
        if (listed.stream().anyMatch(Member::dated)
                && listed.stream().filter(Member::dated).allMatch(Member::retired)) {
            return listed;
        }
        BigDecimal[] cuts = new BigDecimal[listed.size()];
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        BigDecimal counted = BigDecimal.ZERO;
        for (Member m : listed) {
            if (m.hasCut()) {
                counted = counted.add(m.share());
            }
        }
        int smallest = -1;
        int last = -1;
        for (int i = 0; i < listed.size(); i++) {
            Member m = listed.get(i);
            cuts[i] = !m.hasCut() || counted.signum() == 0 ? BigDecimal.ZERO.setScale(2)
                    : pot.multiply(m.share()).divide(counted, 2, RoundingMode.HALF_EVEN);
            sum = sum.add(cuts[i]);
            if (m.hasCut()) {
                last = i;
                if (cuts[i].signum() != 0 && (smallest < 0 || cuts[i].compareTo(cuts[smallest]) <= 0)) {
                    smallest = i;
                }
            }
        }
        int takes = smallest >= 0 ? smallest : last;
        if (takes >= 0) {
            cuts[takes] = cuts[takes].add(pot.subtract(sum));
        }
        List<Member> out = new ArrayList<>();
        for (int i = 0; i < listed.size(); i++) {
            Member m = listed.get(i);
            out.add(new Member(m.personId(), m.memberPool(), m.name(), m.share(), m.retired(),
                    m.dated() ? cuts[i] : null, m.held(), m.dated(), m.from(), m.to()));
        }
        return out;
    }

    /** Add a pool (its name trimmed); a blank name, one the sheet already has, or a crew's name is refused. */
    @Transactional
    public Pool add(String sheetId, String user, String name) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new InvalidPoolException("A pool's name cannot be blank");
        }
        if (pools.existsBySheetIdAndName(sheetId, n)) {
            throw new InvalidPoolException(n + " is already a pool");
        }
        if (crews.existsBySheetIdAndName(sheetId, n)) {
            throw new InvalidPoolException(n + " is a crew, so already a pool");
        }
        Pool pool;
        try {
            pool = pools.saveAndFlush(new Pool(sheetId, n));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidPoolException(n + " is already a pool");
        }
        audit.change("POOL_ADDED", sheetId, user, "name=" + n);
        return pool;
    }

    /** Add a member to a pool with a share percent (more than 0.00, at most 100.00, up to two
     *  decimals): a person (personId), or another pool (memberPool, its name). A person already in the
     *  pool is refused; so is a pool that is the pool itself, already a member of a pool, one that
     *  contains this pool through any chain, or one that would make a chain of pools more than three
     *  deep. */
    @Transactional
    public PoolMember addMember(String sheetId, String user, String poolName, Long personId, String memberPool,
            String share, String from, String to) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String n = poolName == null ? "" : poolName.trim();
        Pool pool = pools.findBySheetIdAndName(sheetId, n).orElseThrow(() -> new PoolNotFoundException(n));
        String mp = memberPool == null ? "" : memberPool.trim();
        if (personId == null && mp.isEmpty()) {
            throw new InvalidPoolException("A member needs a person or a pool");
        }
        if (personId != null && !mp.isEmpty()) {
            throw new InvalidPoolException("A member is a person or a pool, not both");
        }
        Person person = null;
        Pool inner = null;
        if (personId != null) {
            person = people.findByIdAndSheetId(personId, sheetId)
                    .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        } else {
            inner = pools.findBySheetIdAndName(sheetId, mp).orElseThrow(() -> new PoolNotFoundException(mp));
        }
        if (share == null || !SHARE.matcher(share).matches()) {
            throw new InvalidPoolException("Not a share percent with up to two decimals: " + share);
        }
        BigDecimal s = new BigDecimal(share.trim()).setScale(2);
        if (s.signum() <= 0 || s.compareTo(HUNDRED) > 0) {
            throw new InvalidPoolException("A share must be more than 0.00 and at most 100.00: " + s);
        }
        LocalDate fromDate = date(from, "from");
        LocalDate toDate = date(to, "to");
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new InvalidPoolException("A membership's to-date cannot be before its from-date");
        }
        String memberName = person != null ? person.getName() : inner.getName();
        if (person != null && members.existsByPoolIdAndPersonId(pool.getId(), personId)) {
            throw new InvalidPoolException(memberName + " is already in " + n);
        }
        if (inner != null) {
            checkNesting(sheetId, pool, inner);
        }
        // the cuts follow the members, and the cap covers each person's due-total plus their cut total
        RollupService.Snapshot before = rollup.capture(sheetId);
        PoolMember member = person != null ? new PoolMember(sheetId, pool.getId(), personId, s)
                : PoolMember.ofPool(sheetId, pool.getId(), inner.getId(), s);
        member.setDates(fromDate, toDate);
        try {
            member = members.saveAndFlush(member);
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidPoolException(memberName + " is already in a pool");
        }
        List<String> fields = new ArrayList<>(List.of("pool=" + n, "name=" + memberName, "share=" + s.toPlainString()));
        if (fromDate != null) {
            fields.add("from=" + fromDate);
        }
        if (toDate != null) {
            fields.add("to=" + toDate);
        }
        audit.change("POOL_MEMBER_ADDED", sheetId, user, fields.toArray(String[]::new));
        rollup.record(sheetId, user, before);
        return member;
    }

    /** An optional YYYY-MM-DD date: null when blank; anything else is refused. */
    private static LocalDate date(String value, String which) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            return null;
        }
        if (!v.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new InvalidPoolException("Not a " + which + "-date YYYY-MM-DD: " + v);
        }
        try {
            return LocalDate.parse(v);
        } catch (java.time.format.DateTimeParseException e) {
            throw new InvalidPoolException("Not a " + which + "-date YYYY-MM-DD: " + v);
        }
    }

    /** Refuse putting inner into outer when inner is outer, is already a member of a pool, contains
     *  outer through any chain, or the chain would be more than three pools deep. */
    private void checkNesting(String sheetId, Pool outer, Pool inner) {
        if (outer.getId().equals(inner.getId())) {
            throw new InvalidPoolException("A pool cannot be a member of itself");
        }
        Map<Long, Long> parentOf = new HashMap<>();
        Map<Long, List<Long>> childrenOf = new HashMap<>();
        for (PoolMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            if (m.getMemberPoolId() != null) {
                parentOf.put(m.getMemberPoolId(), m.getPoolId());
                childrenOf.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(m.getMemberPoolId());
            }
        }
        if (parentOf.containsKey(inner.getId())) {
            throw new InvalidPoolException(inner.getName() + " is already a member of a pool");
        }
        int depth = 1; // outer's level, counting from a pool that is a member of none
        Set<Long> seen = new HashSet<>();
        for (Long at = outer.getId(); at != null && seen.add(at); at = parentOf.get(at)) {
            if (at.equals(inner.getId())) {
                throw new InvalidPoolException(inner.getName() + " already contains " + outer.getName());
            }
            if (!at.equals(outer.getId())) {
                depth++;
            }
        }
        if (depth + height(inner.getId(), childrenOf, new HashSet<>()) > MAX_DEPTH) {
            throw new InvalidPoolException("A chain of pools can be at most " + MAX_DEPTH + " deep");
        }
    }

    /** How many levels of pools the pool heads: 1 for a pool with no pools in it. */
    private static int height(Long poolId, Map<Long, List<Long>> childrenOf, Set<Long> seen) {
        if (!seen.add(poolId)) {
            return 1;
        }
        int below = 0;
        for (Long child : childrenOf.getOrDefault(poolId, List.of())) {
            below = Math.max(below, height(child, childrenOf, seen));
        }
        return 1 + below;
    }
}
