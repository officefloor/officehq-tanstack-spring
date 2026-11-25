package net.officefloor.hq.app.pool;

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
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.asof.SheetHistory;
import net.officefloor.hq.app.period.Period;
import net.officefloor.hq.app.period.PeriodRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's pools and their members. */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    private static final Pattern SHARE = Pattern.compile("\\d{1,3}(\\.\\d{1,2})?");

    /** A member as listed: the person or the pool that is the member (exactly one is set), their
     *  share, whether it counts (a person not retired; a pool always), and their cut of their pool's
     *  pot (null: none, the pool is unbalanced or has no pot). */
    public record MemberLine(PoolMember member, Person person, Pool pool, boolean active, BigDecimal cut) {
        MemberLine(PoolMember member, Person person, Pool pool, boolean active) {
            this(member, person, pool, active, null);
        }

        /** A member whose dates do not include the sheet's today counts 0.00 toward the pool's
         *  total; a retired member's share counts as given (it is only left out of the cuts). */
        public BigDecimal counted() {
            return !active ? BigDecimal.ZERO.setScale(2) : member.getShare();
        }

        /** Whether the member is a retired person. */
        public boolean retired() { return person != null && person.isRetired(); }

        public String name() { return person != null ? person.getName() : pool.getName(); }
    }

    /** A pool with its members (in the order added) and the total of their counted shares. */
    public record PoolLine(Pool pool, List<MemberLine> members, BigDecimal total) {
        public boolean balanced() { return total.compareTo(HUNDRED) == 0; }
    }

    /** A pool member as it is known across the sheet's history: its pool and its member row. */
    public record MemberKey(Long poolId, Long memberId) {}

    /** The pools now, the names of the periods whose to-date is on or before the sheet's today (in
     *  date order), and, for each of those periods, each member's cut as it stood at the end of the
     *  period's to-date (a member with no cut then is not in the map). */
    public record Listing(List<PoolLine> lines, List<String> periods, Map<String, Map<MemberKey, BigDecimal>> history) {}

    /** How deep a chain of pools (a pool, its member pool, theirs, ...) may be. */
    private static final int MAX_DEPTH = 3;

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final SheetService sheets;
    private final Audit audit;
    private final PeriodRepository periods;
    private final SheetHistory sheetHistory;
    private final DataSource dataSource;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @PersistenceContext
    private EntityManager entityManager;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
                       CrewRepository crews, CrewMemberRepository crewMembers, SheetService sheets, Audit audit,
                       PeriodRepository periods, SheetHistory history, DataSource dataSource,
                       org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
        this.periods = periods;
        this.sheetHistory = history;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    /** The pools now, with each member's cut for every period whose to-date is on or before the
     *  sheet's today: for a closed or soft-closed period, the cut fixed when it was closed; otherwise
     *  as it stood at the end of the period's to-date: the sheet rebuilt (see {@link SheetHistory#rebuild}) as of that
     *  day, with that day as its today, inside a savepoint of this read's transaction that is always
     *  rolled back, so nothing is written. */
    @Transactional
    public Listing listWithHistory(String sheetId, String user) {
        LocalDate today = sheets.load(sheetId, user).getToday();
        List<Period> ended = periods.findBySheetIdOrderByFromDateAsc(sheetId).stream()
                .filter(p -> !p.getToDate().isAfter(today)).toList();
        List<String> names = new ArrayList<>();
        Map<String, Map<MemberKey, BigDecimal>> history = new LinkedHashMap<>();
        for (Period period : ended) {
            String name = period.getName();
            LocalDate end = period.getToDate();
            names.add(name);
            if (period.isFixed()) {
                // Closed or soft-closed: the cuts fixed at that moment.
                entityManager.flush();
                history.put(name, PoolCutFreezer.load(jdbc, period.getId()));
                continue;
            }
            Map<MemberKey, BigDecimal> cuts = new HashMap<>();
            entityManager.flush();
            // The transaction's own connection (the one the rebuild writes through), rolled back to here.
            Connection connection = DataSourceUtils.getConnection(dataSource);
            Savepoint savepoint;
            try {
                savepoint = connection.setSavepoint();
            } catch (SQLException e) {
                throw new IllegalStateException("cannot keep a savepoint", e);
            }
            try {
                entityManager.clear();
                sheetHistory.rebuild(sheetId, end);
                for (PoolLine line : list(sheetId, user)) {
                    for (MemberLine m : line.members()) {
                        if (m.cut() != null) {
                            cuts.put(new MemberKey(line.pool().getId(), m.member().getId()), m.cut());
                        }
                    }
                }
                entityManager.clear();
            } finally {
                try {
                    connection.rollback(savepoint);
                    connection.releaseSavepoint(savepoint);
                } catch (SQLException e) {
                    throw new IllegalStateException("cannot roll back to the savepoint", e);
                }
            }
            entityManager.clear();
            history.put(name, cuts);
        }
        return new Listing(list(sheetId, user), names, history);
    }

    @Transactional
    public List<PoolLine> list(String sheetId, String user) {
        var sheet = sheets.load(sheetId, user);
        BigDecimal sheetPot = sheet.getPot();
        LocalDate today = sheet.getToday();
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        List<Pool> all = new ArrayList<>(pools.findBySheetIdOrderByIdAsc(sheetId));
        Map<Long, List<PoolMember>> byPool = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId, HashMap::new, Collectors.toList()));
        addCrewPools(sheetId, byId, all, byPool);
        Map<Long, Pool> poolsById = all.stream().collect(Collectors.toMap(Pool::getId, Function.identity()));
        Map<Long, PoolLine> lines = new LinkedHashMap<>();
        Map<Long, Long> parentOf = new HashMap<>();
        for (Pool p : all) {
            List<MemberLine> ls = byPool.getOrDefault(p.getId(), List.of()).stream()
                    .filter(m -> m.getPersonId() != null ? byId.containsKey(m.getPersonId())
                            : poolsById.containsKey(m.getMemberPoolId()))
                    .map(m -> new MemberLine(m, m.getPersonId() == null ? null : byId.get(m.getPersonId()),
                            m.getMemberPoolId() == null ? null : poolsById.get(m.getMemberPoolId()),
                            m.isActiveOn(today)))
                    .toList();
            ls.stream().filter(m -> m.pool() != null).forEach(m -> parentOf.put(m.pool().getId(), p.getId()));
            BigDecimal total = ls.stream().map(MemberLine::counted)
                    .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
            lines.put(p.getId(), new PoolLine(p, ls, total));
        }
        // A pool that is a member of none has the sheet's pot; a member pool's pot is its cut in the
        // pool above. Pots flow down from the top pools.
        Map<Long, PoolLine> out = new LinkedHashMap<>(lines);
        for (Pool p : all) {
            if (!parentOf.containsKey(p.getId())) {
                spread(p.getId(), sheetPot, today, lines, out, new HashSet<>());
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Each crew (whose lead is on the sheet, or which has no lead) is also a pool, after the stored
     *  pools in the order the crews were added: named as the crew, with the lead (if any) and then the
     *  members (in the order added) as its members at equal shares, 100.00 split as patrons' shares
     *  are (each rounded half to even to two decimals, the remainder on the first). */
    private void addCrewPools(String sheetId, Map<Long, Person> byId, List<Pool> all,
                              Map<Long, List<PoolMember>> byPool) {
        Map<Long, List<CrewMember>> byCrew = crewMembers.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        for (Crew c : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            Long lead = c.getLeadPersonId();
            if (lead != null && !byId.containsKey(lead)) {
                continue;
            }
            List<Long> ids = new ArrayList<>();
            if (lead != null) {
                ids.add(lead);
            }
            byCrew.getOrDefault(c.getId(), List.of()).stream().map(CrewMember::getPersonId)
                    .filter(id -> byId.containsKey(id) && !ids.contains(id)).forEach(ids::add);
            Pool pool = Pool.ofCrew(sheetId, c.getId(), c.getName());
            List<BigDecimal> shares = equalShares(ids.size());
            List<PoolMember> ms = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) {
                ms.add(PoolMember.ofCrew(sheetId, pool.getId(), ids.get(i), shares.get(i)));
            }
            all.add(pool);
            byPool.put(pool.getId(), ms);
        }
    }

    /** 100.00 split n ways: each share rounded half to even to two decimals, the remainder (100.00
     *  less the shares added up) on the first. */
    static List<BigDecimal> equalShares(int n) {
        if (n == 0) {
            return List.of();
        }
        BigDecimal each = HUNDRED.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_EVEN);
        BigDecimal remainder = HUNDRED.subtract(each.multiply(BigDecimal.valueOf(n))).setScale(2);
        List<BigDecimal> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(i == 0 ? each.add(remainder) : each);
        }
        return out;
    }

    /** Cuts the pool's pot among its members (when it has a pot and is balanced), then passes each
     *  member pool its cut as its pot. */
    private static void spread(Long poolId, BigDecimal pot, LocalDate today, Map<Long, PoolLine> lines,
                               Map<Long, PoolLine> out, Set<Long> seen) {
        if (!seen.add(poolId)) {
            return;
        }
        PoolLine line = lines.get(poolId);
        PoolLine done = pot != null && line.balanced()
                ? new PoolLine(line.pool(), cut(line.members(), pot, today), line.total()) : line;
        out.put(poolId, done);
        for (MemberLine m : done.members()) {
            if (m.pool() != null) {
                spread(m.pool().getId(), m.cut(), today, lines, out, seen);
            }
        }
    }

    /** The members with their cuts of the pot. A person with a hold in force on the sheet's today
     *  gets no cut (0.00), and neither does a retired member: their shares are spread over the other
     *  members in proportion to those members' shares. Every other member
     *  (a pool always) has a cut: the pot times their counted share divided by the counted shares of
     *  the members with a cut added up, rounded half to even to two decimals. The remainder, the pot
     *  less the cuts added up, goes to the member with the smallest non-zero cut (the latest
     *  added on a tie; a member with no cut gets none), or, when no cut is non-zero, to the last
     *  member with a share, so the cuts total exactly the pot. When no member is left with a
     *  cut, each cuts 0.00, except when every member (whose dates include the sheet's today) is
     *  retired: then the pool shows no cuts (null). A member whose dates do not include the sheet's
     *  today has no cut (null). */
    private static List<MemberLine> cut(List<MemberLine> lines, BigDecimal pot, LocalDate today) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        List<BigDecimal> weights = new ArrayList<>();
        for (MemberLine l : lines) {
            boolean held = !l.active() || l.retired() || (l.person() != null && l.person().isHeldOn(today, today));
            weights.add(held ? zero : l.counted());
        }
        boolean allRetired = lines.stream().filter(MemberLine::active).allMatch(MemberLine::retired);
        BigDecimal base = weights.stream().reduce(zero, BigDecimal::add);
        List<BigDecimal> cuts = new ArrayList<>();
        int lastShared = -1;
        for (int i = 0; i < lines.size(); i++) {
            BigDecimal weight = weights.get(i);
            cuts.add(base.signum() == 0 ? zero : pot.multiply(weight).divide(base, 2, RoundingMode.HALF_EVEN));
            if (weight.signum() > 0) {
                lastShared = i;
            }
        }
        // The remainder goes to the member with the smallest non-zero cut (the latest added on a
        // tie); when no member has a non-zero cut, to the last member with a share.
        int smallest = -1;
        for (int i = 0; i < lines.size(); i++) {
            BigDecimal c = cuts.get(i);
            if (weights.get(i).signum() > 0 && c.signum() != 0
                    && (smallest < 0 || c.compareTo(cuts.get(smallest)) <= 0)) {
                smallest = i;
            }
        }
        int target = smallest >= 0 ? smallest : lastShared;
        if (target >= 0) {
            BigDecimal sum = cuts.stream().reduce(zero, BigDecimal::add);
            cuts.set(target, cuts.get(target).add(pot.subtract(sum)).setScale(2));
        }
        List<MemberLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            MemberLine l = lines.get(i);
            // A member whose dates do not include the sheet's today is left out: no cut at all.
            out.add(new MemberLine(l.member(), l.person(), l.pool(), l.active(), l.active() && !allRetired ? cuts.get(i) : null));
        }
        return out;
    }

    /** Adds a pool (name trimmed); refused (400) when blank and (409) when the name is taken by a pool
     *  or a crew. */
    @Transactional
    public Pool add(String sheetId, String user, String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a pool name is required");
        }
        sheets.lock(sheetId, user);
        if (pools.existsBySheetIdAndName(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that pool already exists");
        }
        if (crews.existsBySheetIdAndName(sheetId, n)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a crew has that name");
        }
        Pool saved;
        try {
            saved = pools.saveAndFlush(new Pool(sheetId, n));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "pool added meanwhile; try again");
        }
        audit.recordChange("POOL_ADDED sheet=" + sheetId + " by=" + user + " name=" + saved.getName());
        return saved;
    }

    /** Adds a person, or another pool (memberPoolId), to a pool with a share (two decimals, more
     *  than 0.00, at most 100.00); refused (400) for a bad share and (409) when the person is already
     *  in the pool, or the member pool is already a member of a pool, would contain itself through
     *  any chain, or would make a chain of pools more than three deep. The membership may carry a
     *  from-date and a to-date (yyyy-mm-dd, each optional); refused (400) for a bad date or a
     *  to-date before the from-date. A crew's pool takes no members here (its members are the crew's)
     *  and is not a member of another pool: no such pool (404). */
    @Transactional
    public PoolMember addMember(String sheetId, String user, long poolId, Long personId, Long memberPoolId,
                                String share, String from, String to) {
        if ((personId == null) == (memberPoolId == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose a person or a pool");
        }
        String s = share == null ? "" : share.trim();
        if (!SHARE.matcher(s).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share has at most two decimals");
        }
        BigDecimal value = new BigDecimal(s).setScale(2, RoundingMode.UNNECESSARY);
        if (value.signum() <= 0 || value.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share is more than 0.00 and at most 100.00");
        }
        LocalDate fromDate = date(from);
        LocalDate toDate = date(to);
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a to-date is not before the from-date");
        }
        sheets.lock(sheetId, user);
        Pool pool = pools.findById(poolId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
        String name;
        PoolMember fresh;
        if (personId != null) {
            Person person = people.findByIdAndSheetId(personId, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
            if (members.existsByPoolIdAndPersonId(poolId, personId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "that person is already in the pool");
            }
            name = person.getName();
            fresh = new PoolMember(sheetId, poolId, personId, value);
        } else {
            Pool child = pools.findById(memberPoolId).filter(p -> p.getSheetId().equals(sheetId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
            checkNesting(sheetId, pool.getId(), child.getId());
            name = child.getName();
            fresh = PoolMember.ofPool(sheetId, poolId, memberPoolId, value);
        }
        fresh.setDates(fromDate, toDate);
        PoolMember saved;
        try {
            saved = members.saveAndFlush(fresh);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "member added meanwhile; try again");
        }
        audit.recordChange("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " pool=" + pool.getName()
                + " name=" + name + " share=" + saved.getShare().toPlainString()
                + (fromDate == null ? "" : " from=" + fromDate)
                + (toDate == null ? "" : " to=" + toDate));
        return saved;
    }

    /** A date (yyyy-mm-dd), or null when blank; refused (400) when not a date. */
    private static LocalDate date(String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(v);
        } catch (java.time.format.DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a date is yyyy-mm-dd");
        }
    }

    /** Refuses (409) putting the child pool into the parent pool when the child is already a member
     *  of a pool, when the parent is the child or lies under it, or when the chain would be more
     *  than three pools deep. */
    private void checkNesting(String sheetId, Long parentId, Long childId) {
        if (members.existsByMemberPoolId(childId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that pool is already a member of a pool");
        }
        Map<Long, Long> parentOf = new HashMap<>();
        Map<Long, List<Long>> childrenOf = new HashMap<>();
        for (PoolMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            if (m.getMemberPoolId() != null) {
                parentOf.put(m.getMemberPoolId(), m.getPoolId());
                childrenOf.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(m.getMemberPoolId());
            }
        }
        // The parent and the pools above it: none may be the child.
        int above = 0;
        Set<Long> seen = new HashSet<>();
        for (Long at = parentId; at != null && seen.add(at); at = parentOf.get(at)) {
            if (at.equals(childId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool cannot contain itself");
            }
            above++;
        }
        if (above + height(childId, childrenOf, new HashSet<>()) > MAX_DEPTH) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a chain of pools is at most three deep");
        }
    }

    /** How many pools deep the chain from this pool down is (the pool alone: 1). */
    private static int height(Long poolId, Map<Long, List<Long>> childrenOf, Set<Long> seen) {
        if (!seen.add(poolId)) {
            return 0;
        }
        int deepest = 0;
        for (Long c : childrenOf.getOrDefault(poolId, List.of())) {
            deepest = Math.max(deepest, height(c, childrenOf, seen));
        }
        return 1 + deepest;
    }
}
