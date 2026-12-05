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
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewMember;
import net.officefloor.hq.app.crew.CrewMemberRepository;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A sheet's pools and their members. A pool's total share counts each member's share, a retired
 * member's (one with a retirement date set, whatever the date) as given; it is balanced when the total
 * is exactly 100.00. With a pot set on the sheet, each member of a balanced pool shows a cut: the pot
 * times their share divided by 100, rounded half to even to two decimals;
 * what is left over (the pot less the cuts added up) goes to the member with the smallest non-zero cut,
 * the latest added on a tie (a member with no cut gets none; when no cut is non-zero it goes to the last
 * member with a cut), so the cuts total exactly the pot. An unbalanced pool, or no pot, has no cuts.
 * A retired person, or a person with a hold in force on the sheet's today (one whose dates include
 * today), has a cut of 0.00 and their share is spread over the members with a cut: each member's cut is the pot times their share
 * divided by the shares of the members with a cut added up (each shows 0.00 when none is left with one).
 * A hold or a retirement leaves the pool's total share and balance as they are. A pool whose every
 * member is retired shows no cuts.
 * A member may be another pool, with a share like a person's: a pool is a member of at most one pool,
 * never (through any chain) of itself, and a chain of pools is at most three deep. A pool that is a
 * member of another has no pot of its own: its pot is its cut in the pool above. The sheet's pot is
 * the pot of each pool that is a member of none.
 * A membership may carry a from-date and a to-date (both optional, inclusive). A member whose dates do
 * not include the sheet's today is left out entirely: its share is not in the pool's total nor its
 * balance, and it has no cut (it is still listed, with no cut shown).
 * A crew is also a pool: it is listed after the pools (crews in the order added) under its name,
 * with the lead and then the members (in the order added) as its members at equal shares (100.00
 * split as patrons' shares are: each share rounded half to even to two decimals, the remainder on
 * the lead), and shares out the sheet's pot like any pool that is a member of none. A pool and a
 * crew never share a name.
 */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    private static final Pattern SHARE = Pattern.compile("\\d{1,3}(\\.\\d{1,2})?");

    /**
     * A member as the screen shows it: a person (personId set) or a pool (poolId set); cut is two
     * decimals, null when the pool has none. history is the member's cut for each period whose
     * to-date is on or before the sheet's today, or that is closed: as fixed at its close when
     * closed, else at the end of the period (see {@link PoolHistoryService}).
     */
    public record MemberSummary(Long personId, Long poolId, String name, String share, boolean retired, String cut,
            boolean held, String from, String to, boolean current, List<PeriodCut> history) {
        MemberSummary(Long personId, Long poolId, String name, String share, boolean retired, String cut,
                boolean held, String from, String to, boolean current) {
            this(personId, poolId, name, share, retired, cut, held, from, to, current, List.of());
        }

        MemberSummary withCut(String c) {
            return new MemberSummary(personId, poolId, name, share, retired, current ? c : null, held, from, to,
                    current, history);
        }

        MemberSummary withHistory(List<PeriodCut> h) {
            return new MemberSummary(personId, poolId, name, share, retired, cut, held, from, to, current, h);
        }
    }

    /** A member's cut as it stood at the end of a period (named), null when there was none. */
    public record PeriodCut(String period, String cut) {
    }

    /**
     * A pool with its members, total share and whether it is balanced; crew is true for a crew shown
     * as a pool (its id is then the crew's id, and its members follow the crew).
     */
    public record PoolSummary(long id, String name, List<MemberSummary> members, String totalShare,
            boolean balanced, boolean crew) {
    }

    /** How deep a chain of pools (a pool, a pool in it, ...) may be. */
    static final int MAX_DEPTH = 3;

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final Audit audit;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
            SheetService sheets, SheetRepository sheetRows, CrewRepository crews, CrewMemberRepository crewMembers,
            Audit audit) {
        this.pools = pools;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /**
     * The sheet's pools, in the order they were added, each with its members in the order added. A
     * pool that is a member of none shares out the sheet's pot; a pool that is a member of another
     * shares out its cut in that pool (none when that pool has no cuts).
     */
    @Transactional
    public List<PoolSummary> list(String sheetId, String user) {
        return summaries(sheets.load(sheetId, user));
    }

    /** The sheet's pools and crews as pools, as the stored rows stand (within the caller's transaction). */
    public List<PoolSummary> summaries(Sheet sheet) {
        String sheetId = sheet.getId();
        BigDecimal pot = sheet.getPot();
        LocalDate today = sheet.getToday();
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Pool> poolById = all.stream().collect(Collectors.toMap(Pool::getId, Function.identity()));
        Map<Long, Person> byId = people.findBySheetIdOrderByListPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<MemberSummary>> byPool = new LinkedHashMap<>();
        Map<Long, Long> parentOf = new HashMap<>();
        for (Pool p : all) {
            byPool.put(p.getId(), new ArrayList<>());
        }
        if (!all.isEmpty()) {
            for (PoolMember m : members.findByPoolIdInOrderByIdAsc(byPool.keySet())) {
                String share = m.getShare().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
                if (m.getMemberPoolId() != null) {
                    Pool sub = poolById.get(m.getMemberPoolId());
                    if (sub == null) {
                        continue;
                    }
                    parentOf.put(sub.getId(), m.getPoolId());
                    byPool.get(m.getPoolId()).add(new MemberSummary(null, sub.getId(), sub.getName(), share, false,
                            null, false, dateOf(m.getFromDate()), dateOf(m.getToDate()), m.covers(today)));
                    continue;
                }
                Person person = byId.get(m.getPersonId());
                if (person == null) {
                    continue;
                }
                byPool.get(m.getPoolId()).add(new MemberSummary(person.getId(), null, person.getName(), share,
                        person.isRetired(), null, today != null && person.getHolds().stream().anyMatch(h -> h.covers(today)),
                        dateOf(m.getFromDate()), dateOf(m.getToDate()), m.covers(today)));
            }
        }
        Map<Long, PoolSummary> done = new HashMap<>();
        for (Pool p : all) {
            summarise(p.getId(), poolById, byPool, parentOf, pot, done, new HashSet<>());
        }
        List<PoolSummary> out = new ArrayList<>(all.stream().map(p -> done.get(p.getId())).toList());
        out.addAll(crewPools(sheetId, byId, pot, today));
        return out;
    }

    /**
     * Each member's cut (by {@link #memberKey}) as the sheet stands now, for the members with a cut:
     * what closing a period fixes.
     */
    public Map<String, BigDecimal> cutsNow(Sheet sheet) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (PoolSummary pool : summaries(sheet)) {
            for (MemberSummary m : pool.members()) {
                if (m.cut() != null) {
                    out.put(memberKey(pool, m), new BigDecimal(m.cut()));
                }
            }
        }
        return out;
    }

    /**
     * Each person's cut total in cents (by person id) as the sheet stands now: their cuts across
     * every pool (and crew) they are a member of, added up; a person with no cut is left out.
     */
    public Map<Long, Long> personCutCents(Sheet sheet) {
        Map<Long, Long> out = new HashMap<>();
        for (PoolSummary pool : summaries(sheet)) {
            for (MemberSummary m : pool.members()) {
                if (m.personId() != null && m.cut() != null) {
                    out.merge(m.personId(), new BigDecimal(m.cut()).movePointRight(2).longValueExact(), Long::sum);
                }
            }
        }
        return out;
    }

    /** A member's line: its pool (or crew) and the person or pool it is. */
    public static String memberKey(PoolSummary pool, MemberSummary m) {
        return (pool.crew() ? "crew-" : "pool-") + pool.id() + "/"
                + (m.poolId() != null ? "pool-" + m.poolId() : "person-" + m.personId());
    }

    /**
     * The sheet's crews as pools: the lead then the members, at equal shares of 100.00 (the
     * remainder on the lead), sharing out the sheet's pot.
     */
    private List<PoolSummary> crewPools(String sheetId, Map<Long, Person> byId, BigDecimal pot, LocalDate today) {
        List<Crew> all = crews.findBySheetIdOrderByIdAsc(sheetId);
        if (all.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Person>> byCrew = new LinkedHashMap<>();
        for (Crew c : all) {
            List<Person> list = new ArrayList<>();
            Person lead = byId.get(c.getLeadId());
            if (lead != null) {
                list.add(lead);
            }
            byCrew.put(c.getId(), list);
        }
        for (CrewMember m : crewMembers.findBySheetIdOrderByIdAsc(sheetId)) {
            Person p = byId.get(m.getPersonId());
            List<Person> list = byCrew.get(m.getCrewId());
            if (p != null && list != null && !list.contains(p)) {
                list.add(p);
            }
        }
        List<PoolSummary> out = new ArrayList<>();
        for (Crew c : all) {
            List<Person> people = byCrew.get(c.getId());
            // a crew whose lead is gone (moved away) shares among its members alone, as on the crews list
            List<BigDecimal> shares = people.isEmpty() ? List.of() : equalShares(people.size());
            List<MemberSummary> list = new ArrayList<>();
            for (int i = 0; i < people.size(); i++) {
                Person person = people.get(i);
                list.add(new MemberSummary(person.getId(), null, person.getName(), shares.get(i).toPlainString(),
                        person.isRetired(),
                        null, today != null && person.getHolds().stream().anyMatch(h -> h.covers(today)), null, null,
                        true));
            }
            out.add(shareOut(c.getId(), c.getName(), list, pot, true));
        }
        return out;
    }

    /**
     * 100.00 split equally over count members, each rounded half to even to two decimals, the
     * remainder on the first (the lead).
     */
    static List<BigDecimal> equalShares(int count) {
        BigDecimal each = HUNDRED.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_EVEN);
        List<BigDecimal> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add(each);
        }
        out.set(0, each.add(HUNDRED.subtract(each.multiply(BigDecimal.valueOf(count)))).setScale(2));
        return out;
    }

    /** The pool's summary, its pool above summarised first (its pot is its cut there). */
    private static PoolSummary summarise(long poolId, Map<Long, Pool> poolById, Map<Long, List<MemberSummary>> byPool,
            Map<Long, Long> parentOf, BigDecimal sheetPot, Map<Long, PoolSummary> done, Set<Long> visiting) {
        PoolSummary known = done.get(poolId);
        if (known != null) {
            return known;
        }
        BigDecimal pot = sheetPot;
        Long parent = parentOf.get(poolId);
        if (parent != null) {
            pot = null;
            if (visiting.add(poolId)) {
                PoolSummary above = summarise(parent, poolById, byPool, parentOf, sheetPot, done, visiting);
                for (MemberSummary m : above.members()) {
                    if (m.poolId() != null && m.poolId() == poolId && m.cut() != null) {
                        pot = new BigDecimal(m.cut());
                    }
                }
            }
        }
        PoolSummary summary = shareOut(poolId, poolById.get(poolId).getName(), byPool.get(poolId), pot, false);
        done.put(poolId, summary);
        return summary;
    }

    /** A pool's summary: its total share, balance, and (balanced, with a pot) the members' cuts. */
    private static PoolSummary shareOut(long poolId, String name, List<MemberSummary> list, BigDecimal pot,
            boolean crew) {
        BigDecimal total = list.stream().filter(MemberSummary::current).map(m -> new BigDecimal(m.share()))
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
        boolean balanced = total.compareTo(HUNDRED) == 0;
        // a pool whose every (current) member is a retired person shows no cuts
        boolean allRetired = list.stream().anyMatch(MemberSummary::current)
                && list.stream().filter(MemberSummary::current).allMatch(MemberSummary::retired);
        List<MemberSummary> shown = balanced && pot != null && !allRetired ? withCuts(list, pot) : list;
        return new PoolSummary(poolId, name, shown, total.toPlainString(), balanced, crew);
    }

    /**
     * The members (in the order added) each with their cut of the pot; the cuts total exactly the pot.
     * A retired member, or a person with a hold in force on the sheet's today, has no cut (0.00): the
     * pot is shared over the members with a cut in proportion to their shares. When no member is left
     * with a cut, each shows 0.00. A member whose dates do not include today has no cut at all (null).
     */
    private static List<MemberSummary> withCuts(List<MemberSummary> list, BigDecimal pot) {
        BigDecimal[] cuts = new BigDecimal[list.size()];
        BigDecimal sharing = list.stream().filter(PoolService::hasCut).map(m -> new BigDecimal(m.share()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sum = BigDecimal.ZERO;
        int smallest = -1;
        int last = -1;
        for (int i = 0; i < list.size(); i++) {
            MemberSummary m = list.get(i);
            BigDecimal share = new BigDecimal(m.share());
            cuts[i] = !hasCut(m) ? BigDecimal.ZERO.setScale(2)
                    : pot.multiply(share).divide(sharing, 2, RoundingMode.HALF_EVEN);
            sum = sum.add(cuts[i]);
            if (!hasCut(m)) {
                continue;
            }
            last = i;
            // the smallest non-zero cut among the members cutting, the latest added on a tie
            if (cuts[i].signum() != 0 && (smallest < 0 || cuts[i].compareTo(cuts[smallest]) <= 0)) {
                smallest = i;
            }
        }
        int takes = smallest >= 0 ? smallest : last;
        if (takes >= 0) {
            cuts[takes] = cuts[takes].add(pot.subtract(sum));
        }
        List<MemberSummary> out = new ArrayList<>(list.size());
        // when no member has a cut, each shows 0.00
        for (int i = 0; i < list.size(); i++) {
            out.add(list.get(i).withCut(cuts[i].setScale(2, RoundingMode.UNNECESSARY).toPlainString()));
        }
        return out;
    }

    /**
     * Whether the member takes a cut: its dates include today, not retired, and not a person with a
     * hold in force today.
     */
    private static boolean hasCut(MemberSummary m) {
        return m.current() && !m.retired() && !m.held();
    }

    /**
     * Add a pool (name trimmed); refused (422) when blank or too long, (409) when the name is taken by
     * a pool or a crew.
     */
    @Transactional
    public Pool add(String sheetId, String user, String name) {
        String text = name == null ? "" : name.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A pool needs a name.");
        }
        if (text.length() > 200) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The pool name is too long.");
        }
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        if (pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool already has that name.");
        }
        if (crews.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A crew already has that name.");
        }
        Pool saved;
        try {
            saved = pools.saveAndFlush(new Pool(sheetId, text));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool already has that name.");
        }
        audit.change("POOL_ADDED", sheetId, user, "name=" + saved.getName());
        return saved;
    }

    /**
     * Add a person to a pool with a share (at most two decimals, more than 0.00 and at most 100.00);
     * refused (422) for a bad share, (409) when the person is already in the pool, (404) when the pool
     * or person is not on the sheet.
     */
    @Transactional
    public void addMember(String sheetId, String user, long poolId, long personId, String share, String from,
            String to) {
        BigDecimal value = parseShare(share);
        LocalDate fromDate = parseDate(from);
        LocalDate toDate = parseDate(to);
        checkDates(fromDate, toDate);
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Pool pool = pools.findByIdAndSheetId(poolId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool."));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person."));
        if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the pool.");
        }
        try {
            members.saveAndFlush(new PoolMember(sheetId, pool.getId(), person.getId(), value).during(fromDate, toDate));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the pool.");
        }
        audit.change("POOL_MEMBER_ADDED", sheetId, user, memberFields(pool.getName(), person.getName(), value,
                fromDate, toDate));
    }

    /**
     * Add a pool to a pool with a share; refused (422) for a bad share, (409) when the pool is already
     * a member of a pool, would contain itself through any chain, or the chain would be more than
     * three deep, (404) when either pool is not on the sheet.
     */
    @Transactional
    public void addPoolMember(String sheetId, String user, long poolId, long memberPoolId, String share,
            String from, String to) {
        BigDecimal value = parseShare(share);
        LocalDate fromDate = parseDate(from);
        LocalDate toDate = parseDate(to);
        checkDates(fromDate, toDate);
        sheets.load(sheetId, user);
        sheetRows.lockById(sheetId);
        Pool pool = pools.findByIdAndSheetId(poolId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool."));
        Pool member = pools.findByIdAndSheetId(memberPoolId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool."));
        if (pool.getId().equals(member.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool cannot contain itself.");
        }
        if (members.findByMemberPoolId(member.getId()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That pool is already a member of a pool.");
        }
        Map<Long, Long> parentOf = new HashMap<>();
        Map<Long, List<Long>> childrenOf = new HashMap<>();
        List<Long> ids = pools.findBySheetIdOrderByIdAsc(sheetId).stream().map(Pool::getId).toList();
        for (PoolMember m : members.findByPoolIdInOrderByIdAsc(ids)) {
            if (m.getMemberPoolId() != null) {
                parentOf.put(m.getMemberPoolId(), m.getPoolId());
                childrenOf.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(m.getMemberPoolId());
            }
        }
        // the pools above (and including) the pool; the member must not be among them
        int above = 0;
        Set<Long> seen = new HashSet<>();
        for (Long at = pool.getId(); at != null && seen.add(at); at = parentOf.get(at)) {
            if (at.equals(member.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool cannot contain itself.");
            }
            above++;
        }
        if (above + height(member.getId(), childrenOf, new HashSet<>()) > MAX_DEPTH) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A chain of pools is at most three deep.");
        }
        try {
            members.saveAndFlush(PoolMember.ofPool(sheetId, pool.getId(), member.getId(), value).during(fromDate, toDate));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That pool is already a member of a pool.");
        }
        audit.change("POOL_MEMBER_ADDED", sheetId, user, memberFields(pool.getName(), member.getName(), value,
                fromDate, toDate));
    }

    /** How many pools deep the chain below (and including) the pool goes. */
    private static int height(Long poolId, Map<Long, List<Long>> childrenOf, Set<Long> seen) {
        if (!seen.add(poolId)) {
            return 0;
        }
        int deepest = 0;
        for (Long child : childrenOf.getOrDefault(poolId, List.of())) {
            deepest = Math.max(deepest, height(child, childrenOf, seen));
        }
        return 1 + deepest;
    }

    /** POOL_MEMBER_ADDED's fields: pool, name, share, then from=<date> and to=<date> when given. */
    private static String[] memberFields(String pool, String name, BigDecimal share, LocalDate from, LocalDate to) {
        List<String> out = new ArrayList<>(List.of("pool=" + pool, "name=" + name, "share=" + share.toPlainString()));
        if (from != null) {
            out.add("from=" + from);
        }
        if (to != null) {
            out.add("to=" + to);
        }
        return out.toArray(String[]::new);
    }

    private static String dateOf(LocalDate d) {
        return d == null ? null : d.toString();
    }

    /** A date as yyyy-mm-dd, null when blank; refused (422) when not a date. */
    private static LocalDate parseDate(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (java.time.format.DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A date is yyyy-mm-dd.");
        }
    }

    /** Refused (422) when the to-date is before the from-date. */
    private static void checkDates(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A to-date is never before the from-date.");
        }
    }

    private static BigDecimal parseShare(String share) {
        String text = share == null ? "" : share.trim();
        if (!SHARE.matcher(text).matches()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A share is a percent with at most two decimals.");
        }
        BigDecimal value = new BigDecimal(text).setScale(2, RoundingMode.UNNECESSARY);
        if (value.signum() <= 0 || value.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A share is more than 0.00 and at most 100.00.");
        }
        return value;
    }
}
