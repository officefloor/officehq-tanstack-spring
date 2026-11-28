package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.rollup.RollupService;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's pools. A pool has a unique name and members: people of the sheet, each with a share
 * percent (two decimals, more than 0.00 and at most 100.00). A pool's total share counts every member's
 * share as given, a retired member's (one with a retirement date set, whatever the date) included; the
 * pool is balanced when its total is exactly 100.00. A retired member is left out of the cuts. A member may also be another pool (at most one pool above it, no
 * cycles, a chain at most three pools deep): its pot is its cut in the pool above; the sheet's pot is
 * the pot of each pool that is a member of none. A membership may carry a from-date and a to-date
 * (both inclusive, either optional): a member whose dates do not include the sheet's today is left out
 * entirely — not in the total share, not in the balance, and no cut.
 *
 * <p>A crew is also a pool: it is listed after the sheet's own pools (in the order the crews were
 * added) under the crew's name, with the lead and then the members (in the order added) as its members
 * at equal shares of 100.00 (each rounded half to even, the remainder on the lead). It is a member of
 * no pool, so it has the sheet's pot, and its cuts are worked out as any pool's. Its members follow the
 * crew's, so none is added to it directly. A pool's name is never a crew's, nor a crew's a pool's.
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
    public record Member(Person person, Pool pool, BigDecimal share, BigDecimal cut, boolean held,
            LocalDate from, LocalDate to, boolean active) {

        Member(Person person, BigDecimal share, boolean held, PoolMember m, LocalDate today) {
            this(person, null, share, null, held, m.getFromDate(), m.getToDate(), m.activeOn(today));
        }

        Member(Pool pool, BigDecimal share, PoolMember m, LocalDate today) {
            this(null, pool, share, null, false, m.getFromDate(), m.getToDate(), m.activeOn(today));
        }

        /** A retired person is left out of the cuts (their share still counts in the total); a pool never retires. */
        public boolean retired() {
            return person != null && person.isRetired();
        }

        /** Whether the member counts in the total share: dated in on the sheet's today. */
        boolean counts() {
            return active;
        }

        /** Whether the member gets a cut: counted, not retired and not on a hold in force on the sheet's today. */
        boolean cuts() {
            return counts() && !retired() && !held;
        }

        Member withCut(BigDecimal cut) {
            return new Member(person, pool, share, cut, held, from, to, active);
        }
    }

    /**
     * A pool as shown: its members (in the order added), total share and whether balanced. For a crew
     * shown as a pool, {@code crew} is the crew and {@code pool} is null.
     */
    public record PoolState(Pool pool, Crew crew, List<Member> members, BigDecimal total, boolean balanced) {

        public Long id() {
            return pool != null ? pool.getId() : crew.getId();
        }

        public String name() {
            return pool != null ? pool.getName() : crew.getName();
        }
    }

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;
    private final RollupService rollup;

    public PoolService(PoolRepository pools, PoolMemberRepository members, CrewRepository crews,
            CrewMemberRepository crewMembers, PersonRepository people, SheetService sheets, Audit audit,
            RollupService rollup) {
        this.rollup = rollup;
        this.pools = pools;
        this.members = members;
        this.crews = crews;
        this.crewMembers = crewMembers;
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
        return list(rows(sheetId, sheets.today(sheetId)));
    }

    /**
     * Everything the pools are worked out from: the sheet's people (in list order), pools, pool members,
     * crews and crew members (each in the order added), its pot, and the day standing as its today.
     */
    public record Rows(List<Person> people, List<Pool> pools, List<PoolMember> members, List<Crew> crews,
            List<CrewMember> crewMembers, BigDecimal pot, LocalDate today) {
    }

    /** The sheet's rows as they stand, with a day standing as its today. */
    @Transactional(readOnly = true)
    public Rows rows(String sheetId, LocalDate today) {
        return new Rows(people.findBySheetIdOrderByPositionAscIdAsc(sheetId), pools.findBySheetIdOrderByIdAsc(sheetId),
                members.findBySheetIdOrderByIdAsc(sheetId), crews.findBySheetIdOrderByIdAsc(sheetId),
                crewMembers.findBySheetIdOrderByIdAsc(sheetId), sheets.settings(sheetId).pot(), today);
    }

    /** The pools as worked out from a sheet's rows (see {@link #list(String)}). */
    public static List<PoolState> list(Rows rows) {
        Map<Long, Person> byId = new LinkedHashMap<>();
        for (Person p : rows.people()) {
            byId.put(p.getId(), p);
        }
        List<Pool> all = rows.pools();
        Map<Long, Pool> poolsById = new LinkedHashMap<>();
        for (Pool p : all) {
            poolsById.put(p.getId(), p);
        }
        LocalDate today = rows.today();
        Map<Long, List<Member>> byPool = new LinkedHashMap<>();
        Map<Long, Long> parent = new HashMap<>();
        for (PoolMember m : rows.members()) {
            Member member = null;
            if (m.getMemberPoolId() != null) {
                Pool child = poolsById.get(m.getMemberPoolId());
                if (child != null) {
                    member = new Member(child, m.getShare(), m, today);
                    parent.put(child.getId(), m.getPoolId());
                }
            } else {
                Person p = byId.get(m.getPersonId());
                if (p != null) {
                    member = new Member(p, m.getShare(), p.heldOn(today), m, today);
                }
            }
            if (member != null) {
                byPool.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(member);
            }
        }
        BigDecimal pot = rows.pot();
        Map<Long, PoolState> states = new HashMap<>();
        for (Pool pool : all) {
            if (!parent.containsKey(pool.getId())) {
                state(pool, pot, byPool, states);
            }
        }
        // a pool left over is only reachable through a cycle (never stored): it has no pot
        List<PoolState> out = new ArrayList<>(all.stream().map(pool -> states.computeIfAbsent(pool.getId(),
                k -> plain(pool, byPool.getOrDefault(pool.getId(), List.of()), null))).toList());
        out.addAll(crewPools(rows, byId, pot, today));
        return out;
    }

    /** The sheet's crews as pools, in the order the crews were added, each with the sheet's pot. */
    private static List<PoolState> crewPools(Rows rows, Map<Long, Person> byId, BigDecimal pot, LocalDate today) {
        Map<Long, List<Person>> membersOf = new LinkedHashMap<>();
        for (CrewMember m : rows.crewMembers()) {
            Person p = byId.get(m.getPersonId());
            if (p != null) {
                membersOf.computeIfAbsent(m.getCrewId(), k -> new ArrayList<>()).add(p);
            }
        }
        List<PoolState> out = new ArrayList<>();
        for (Crew c : rows.crews()) {
            List<Person> ps = new ArrayList<>();
            Person lead = byId.get(c.getLeadId());
            if (lead != null) {
                ps.add(lead);
            }
            for (Person p : membersOf.getOrDefault(c.getId(), List.of())) {
                if (!ps.contains(p)) {
                    ps.add(p);
                }
            }
            List<BigDecimal> shares = equalShares(ps.size());
            List<Member> ms = new ArrayList<>();
            for (int i = 0; i < ps.size(); i++) {
                Person p = ps.get(i);
                ms.add(new Member(p, null, shares.get(i), null, p.heldOn(today), null, null, true));
            }
            out.add(plain(null, c, ms, pot));
        }
        return out;
    }

    /**
     * Equal shares of 100.00 for a number of members, in order: each 100.00 / count rounded half to
     * even to two decimals, the remainder (100.00 less the shares added up) on the first.
     */
    static List<BigDecimal> equalShares(int count) {
        if (count <= 0) {
            return List.of();
        }
        BigDecimal each = HUNDRED.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_EVEN);
        List<BigDecimal> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add(each);
        }
        out.set(0, HUNDRED.subtract(each.multiply(BigDecimal.valueOf(count))).add(each).setScale(2));
        return out;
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
        return plain(pool, null, ms, pot);
    }

    private static PoolState plain(Pool pool, Crew crew, List<Member> ms, BigDecimal pot) {
        BigDecimal total = ms.stream().filter(Member::counts).map(Member::share)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
        boolean balanced = total.compareTo(HUNDRED) == 0;
        return new PoolState(pool, crew, balanced && pot != null ? cuts(ms, pot) : ms, total, balanced);
    }

    /**
     * Each member's cut of the pot: the pot times their share divided by the shares of the members
     * with a cut added up, rounded half to even to two decimals (a retired member, or a person on a
     * hold in force on the sheet's today, cuts 0.00 and their share is spread over the others); the
     * remainder (the pot minus the cuts added up) goes to the member with the smallest non-zero cut,
     * the latest added on a tie (a member with no cut gets none; with no non-zero cut it goes to the
     * last member with a cut), so the cuts total the pot. With no member left with a cut, each
     * cuts 0.00 — unless every member counted is retired: then there are no cuts (each null). A member
     * whose dates leave them out on the sheet's today has no cut (null).
     */
    static List<Member> cuts(List<Member> ms, BigDecimal pot) {
        if (ms.stream().filter(Member::counts).allMatch(Member::retired)) {
            return ms;
        }
        List<Member> out = new java.util.ArrayList<>();
        BigDecimal shares = ms.stream().filter(Member::cuts).map(Member::share)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sum = BigDecimal.ZERO;
        int target = -1;
        int last = -1;
        for (int i = 0; i < ms.size(); i++) {
            Member m = ms.get(i);
            if (!m.active()) {
                out.add(m);
                continue;
            }
            BigDecimal cut = !m.cuts() ? BigDecimal.ZERO.setScale(2)
                    : pot.multiply(m.share()).divide(shares, 2, RoundingMode.HALF_EVEN);
            if (m.cuts()) {
                last = i;
                if (cut.signum() != 0 && (target < 0 || cut.compareTo(out.get(target).cut()) <= 0)) {
                    target = i;
                }
            }
            sum = sum.add(cut);
            out.add(m.withCut(cut));
        }
        int largest = target >= 0 ? target : last;
        if (largest >= 0) {
            Member m = out.get(largest);
            out.set(largest, m.withCut(m.cut().add(pot.subtract(sum)).setScale(2)));
        }
        return out;
    }

    /** Add a pool (name trimmed); a blank name, or one already a pool or a crew on the sheet, is refused (409). */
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
        if (crews.existsBySheetIdAndName(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, n + " is already a crew");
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
     * more than three deep; a from- or to-date that is not yyyy-mm-dd, or a to-date before the from-date.
     */
    @Transactional
    public PoolMember addMember(String sheetId, Long poolId, Long personId, Long memberPoolId, String share,
            String from, String to, String by) {
        // a member's cut moves the cuts, which the cap covers
        RollupService.Snapshot before = rollup.snapshot(sheetId);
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
        LocalDate fromDate = date(from, "from-date");
        LocalDate toDate = date(to, "to-date");
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a to-date is not before the from-date");
        }
        PoolMember saved;
        String name;
        if (child != null) {
            checkNesting(sheetId, pool, child);
            PoolMember m = PoolMember.ofPool(sheetId, pool.getId(), child.getId(), value);
            m.setDates(fromDate, toDate);
            saved = members.saveAndFlush(m);
            name = child.getName();
        } else {
            if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, person.getName() + " is already in the pool");
            }
            PoolMember m = new PoolMember(sheetId, pool.getId(), person.getId(), value);
            m.setDates(fromDate, toDate);
            saved = members.saveAndFlush(m);
            name = person.getName();
        }
        List<String> fields = new ArrayList<>(List.of("pool", pool.getName(), "name", name, "share", value.toPlainString()));
        if (fromDate != null) {
            fields.add("from");
            fields.add(fromDate.toString());
        }
        if (toDate != null) {
            fields.add("to");
            fields.add(toDate.toString());
        }
        audit.change("POOL_MEMBER_ADDED", sheetId, by, fields.toArray(String[]::new));
        rollup.report(sheetId, by, before);
        return saved;
    }

    /** A typed date (yyyy-mm-dd), or null when blank; one that is not a date is refused (409). */
    private static LocalDate date(String text, String what) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(t);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a " + what + " is yyyy-mm-dd");
        }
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
