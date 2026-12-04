package net.officefloor.hq.app.pools;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.crews.Crew;
import net.officefloor.hq.app.crews.CrewMember;
import net.officefloor.hq.app.crews.CrewMemberRepository;
import net.officefloor.hq.app.crews.CrewRepository;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's pools. A pool's name is trimmed, not blank (400) and used once on a sheet (409). A
 * member is a person of the sheet with a share of at most two decimals, more than 0.00 and at most
 * 100.00 (400); a person already in the pool is refused (409). A person may be in several pools.
 * A pool's total counts every member's share as given, a retired member's (retirement date set,
 * whatever the date) included; it is balanced when the total is exactly 100.00.
 * <p>
 * Each member of a balanced pool has a cut of the sheet's pot: the pot times their share divided by
 * 100, rounded half to even to two decimals. The remainder, the pot less
 * the cuts added up, goes to the member with the smallest non-zero cut, the latest added on a tie
 * (a member with no cut gets none; a pool with no non-zero cut gives it to the last member with a
 * share), so the cuts total exactly the pot. An unbalanced pool, or no pot, has no cuts.
 * <p>
 * A retired person, or a person with a hold in force on the sheet's today, has no cut (0.00): their
 * share is spread over the members with a cut, each getting the pot times their share divided by
 * the shares of the members with a cut added up (the remainder as above; all 0.00 when none has a
 * cut). A pool whose every member (in force) is retired has no cuts at all. The pool's total and
 * balance are unchanged by a retirement or a hold.
 * <p>
 * A member may instead be another pool, with a share like a person's (never retired). A pool is a
 * member of at most one pool, cannot contain itself through any chain, and a chain of pools is at
 * most three deep (each 409). A pool that is a member of another has no pot of its own: its pot is
 * its cut in the pool above (none when that pool has no cuts). The sheet's pot is the pot of a pool
 * that is a member of none.
 * <p>
 * A membership may carry a from-date and a to-date (inclusive, either open; a to-date before the
 * from-date is 400). A member whose dates do not include the sheet's today is left out entirely:
 * not in the total share, not in the balance, and no cut (shown as none).
 * <p>
 * A crew is also a pool, listed after the pools (crews in the order added) under the crew's name:
 * its members are the lead then the crew's members in the order added, at equal shares of 100.00
 * (each rounded half to even to two decimals, the remainder on the lead). It is a member of no
 * pool, has the sheet's pot and its cuts are worked as any pool's; members cannot be added to it
 * here (it is shown with {@code crew} set). A pool cannot take a crew's name, nor a crew a pool's.
 */
@Service
public class PoolService {

    private static final Pattern SHARE = Pattern.compile("\\d{1,3}(\\.\\d{1,2})?");
    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    /** The most levels a chain of pools may have. */
    private static final int MAX_DEPTH = 3;

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;
    private final SheetService sheets;
    private final Audit audit;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
            CrewRepository crews, CrewMemberRepository crewMembers, SheetService sheets, Audit audit) {
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<PoolView> views(String sheetId) {
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Pool> poolById = all.stream().collect(Collectors.toMap(Pool::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = new HashMap<>();
        for (PoolMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            boolean known = m.getMemberPoolId() != null ? poolById.containsKey(m.getMemberPoolId())
                    : byId.containsKey(m.getPersonId());
            if (known) {
                byPool.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(m);
            }
        }
        // a pool's total, balance and cuts, worked from the top: a pool that is a member of none has
        // the sheet's pot; one that is a member has its cut in the pool above as its pot
        Map<Long, BigDecimal> totals = new HashMap<>();
        Map<Long, List<BigDecimal>> cutsByPool = new HashMap<>();
        Map<Long, BigDecimal> potOf = new HashMap<>();
        Set<Long> nested = new HashSet<>();
        byPool.values().forEach(list -> list.stream().map(PoolMember::getMemberPoolId)
                .filter(Objects::nonNull).forEach(nested::add));
        BigDecimal pot = sheets.load(sheetId).getPot();
        LocalDate today = sheets.today(sheetId);
        Deque<Long> todo = new ArrayDeque<>();
        for (Pool pool : all) {
            if (!nested.contains(pool.getId())) {
                potOf.put(pool.getId(), pot);
                todo.add(pool.getId());
            }
        }
        Set<Long> done = new HashSet<>();
        while (!todo.isEmpty()) {
            Long id = todo.poll();
            if (!done.add(id)) {
                continue;
            }
            List<PoolMember> all0 = byPool.getOrDefault(id, List.of());
            List<PoolMember> list = inForce(all0, today);
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            for (PoolMember m : list) {
                total = total.add(m.getShare());
            }
            totals.put(id, total);
            BigDecimal own = potOf.get(id);
            boolean allRetired = !list.isEmpty() && list.stream().allMatch(m -> retired(m, byId));
            List<BigDecimal> inForceCuts = total.compareTo(HUNDRED) == 0 && own != null && !allRetired
                    ? cuts(own, list, byId, today) : null;
            // the cuts in the order of all members, null for a member left out by its dates
            List<BigDecimal> cuts = null;
            if (inForceCuts != null) {
                cuts = new ArrayList<>();
                int at = 0;
                for (PoolMember m : all0) {
                    cuts.add(m.isInForceOn(today) ? inForceCuts.get(at++) : null);
                }
            }
            cutsByPool.put(id, cuts);
            for (int i = 0; i < all0.size(); i++) {
                Long child = all0.get(i).getMemberPoolId();
                if (child != null) {
                    potOf.put(child, cuts == null ? null : cuts.get(i));
                    todo.add(child);
                }
            }
        }
        List<PoolView> out = new ArrayList<>();
        for (Pool pool : all) {
            List<PoolMember> list = byPool.getOrDefault(pool.getId(), List.of());
            BigDecimal total = totals.get(pool.getId());
            if (total == null) { // unreachable from the top (cannot happen, loops are refused)
                total = BigDecimal.ZERO.setScale(2);
                for (PoolMember m : inForce(list, today)) {
                    total = total.add(m.getShare());
                }
            }
            List<BigDecimal> cuts = cutsByPool.get(pool.getId());
            List<PoolView.Member> shown = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                PoolMember m = list.get(i);
                String share = m.getShare().setScale(2).toPlainString();
                String cut = cuts == null || cuts.get(i) == null ? null : cuts.get(i).toPlainString();
                String from = m.getFromDate() == null ? null : m.getFromDate().toString();
                String to = m.getToDate() == null ? null : m.getToDate().toString();
                if (m.getMemberPoolId() != null) {
                    shown.add(new PoolView.Member(null, m.getMemberPoolId(),
                            poolById.get(m.getMemberPoolId()).getName(), share, false, cut, from, to));
                } else {
                    Person person = byId.get(m.getPersonId());
                    shown.add(new PoolView.Member(person.getId(), null, person.getName(), share,
                            person.isRetired(), cut, from, to));
                }
            }
            out.add(new PoolView(pool.getId(), pool.getName(), shown, total.setScale(2).toPlainString(),
                    total.compareTo(HUNDRED) == 0, false));
        }
        out.addAll(crewPools(sheetId, byId, pot, today));
        return out;
    }

    /**
     * Each person's cut total: their cuts (as {@link #views} shows them) across every pool and crew
     * they are a member of, added up; a person with no cut is not in the map.
     */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> cutTotals(String sheetId) {
        Map<Long, BigDecimal> out = new HashMap<>();
        for (PoolView pool : views(sheetId)) {
            for (PoolView.Member m : pool.members()) {
                if (m.personId() != null && m.cut() != null) {
                    out.merge(m.personId(), new BigDecimal(m.cut()), BigDecimal::add);
                }
            }
        }
        return out;
    }

    /** Each crew as a pool: the lead and the members at equal shares, with the sheet's pot. */
    private List<PoolView> crewPools(String sheetId, Map<Long, Person> byId, BigDecimal pot, LocalDate today) {
        Map<Long, List<Long>> membersOf = new HashMap<>();
        for (CrewMember m : crewMembers.findBySheetIdOrderByIdAsc(sheetId)) {
            if (byId.containsKey(m.getPersonId())) {
                membersOf.computeIfAbsent(m.getCrewId(), k -> new ArrayList<>()).add(m.getPersonId());
            }
        }
        List<PoolView> out = new ArrayList<>();
        for (Crew crew : crews.findBySheetIdOrderByIdAsc(sheetId)) {
            List<Long> ids = new ArrayList<>();
            if (byId.containsKey(crew.getLeadPersonId())) {
                ids.add(crew.getLeadPersonId());
            }
            for (Long id : membersOf.getOrDefault(crew.getId(), List.of())) {
                if (!ids.contains(id)) {
                    ids.add(id);
                }
            }
            List<PoolMember> list = new ArrayList<>();
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            if (!ids.isEmpty()) {
                BigDecimal n = BigDecimal.valueOf(ids.size());
                BigDecimal each = HUNDRED.divide(n, 2, RoundingMode.HALF_EVEN);
                BigDecimal remainder = HUNDRED.subtract(each.multiply(n));
                for (int i = 0; i < ids.size(); i++) {
                    BigDecimal share = (i == 0 ? each.add(remainder) : each).setScale(2);
                    list.add(new PoolMember(sheetId, crew.getId(), ids.get(i), share));
                    total = total.add(share);
                }
            }
            boolean balanced = total.compareTo(HUNDRED) == 0;
            boolean allRetired = !list.isEmpty() && list.stream().allMatch(m -> retired(m, byId));
            List<BigDecimal> cuts = balanced && pot != null && !allRetired ? cuts(pot, list, byId, today) : null;
            List<PoolView.Member> shown = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                Person person = byId.get(list.get(i).getPersonId());
                shown.add(new PoolView.Member(person.getId(), null, person.getName(),
                        list.get(i).getShare().toPlainString(), person.isRetired(),
                        cuts == null ? null : cuts.get(i).toPlainString(), null, null));
            }
            out.add(new PoolView(crew.getId(), crew.getName(), shown, total.toPlainString(), balanced, true));
        }
        return out;
    }

    /** The members whose dates include {@code today}, in the order given. */
    private static List<PoolMember> inForce(List<PoolMember> list, LocalDate today) {
        return list.stream().filter(m -> m.isInForceOn(today)).toList();
    }

    /** Whether a member is a retired person (a pool as a member never is). */
    private static boolean retired(PoolMember m, Map<Long, Person> byId) {
        return m.getPersonId() != null && byId.get(m.getPersonId()).isRetired();
    }

    /** Whether a member is a person with a hold in force on {@code today} (a pool never is). */
    private static boolean held(PoolMember m, Map<Long, Person> byId, LocalDate today) {
        return m.getPersonId() != null && byId.get(m.getPersonId()).isHeldOn(today);
    }

    /**
     * The cuts of a balanced pool's members (in the order given, the order added) of its pot. A
     * member has a cut unless retired or a person with a hold in force on the sheet's today (0.00):
     * the pot times their share divided by the shares of the members with a cut added up, half to
     * even to two decimals; the remainder goes to the member with the smallest non-zero cut, the
     * latest on a tie (to the last member with a cut when every cut is 0.00). When no member has a cut, each is 0.00.
     */
    private static List<BigDecimal> cuts(BigDecimal pot, List<PoolMember> shown, Map<Long, Person> byId,
            LocalDate today) {
        BigDecimal base = BigDecimal.ZERO.setScale(2);
        for (PoolMember m : shown) {
            if (!retired(m, byId) && !held(m, byId, today)) {
                base = base.add(m.getShare());
            }
        }
        List<BigDecimal> cuts = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        int smallest = -1;
        int lastWithShare = -1;
        for (int i = 0; i < shown.size(); i++) {
            PoolMember m = shown.get(i);
            BigDecimal share = m.getShare();
            BigDecimal cut = BigDecimal.ZERO.setScale(2);
            if (base.signum() > 0 && !retired(m, byId) && !held(m, byId, today)) {
                cut = pot.multiply(share).divide(base, 2, RoundingMode.HALF_EVEN);
                lastWithShare = i;
                if (cut.signum() != 0 && (smallest < 0 || cut.compareTo(cuts.get(smallest)) <= 0)) {
                    smallest = i;
                }
            }
            cuts.add(cut);
            sum = sum.add(cut);
        }
        int to = smallest >= 0 ? smallest : lastWithShare;
        if (to >= 0) {
            cuts.set(to, cuts.get(to).add(pot.subtract(sum)));
        }
        return cuts;
    }

    @Transactional
    public Pool add(String sheetId, String user, String name) {
        String text = name == null ? "" : name.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a pool's name cannot be blank");
        }
        sheets.lock(sheetId);
        if (crews.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a crew by that name is already on the sheet");
        }
        if (pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool by that name is already on the sheet");
        }
        Pool added;
        try {
            added = pools.saveAndFlush(new Pool(sheetId, text));
        } catch (DataIntegrityViolationException raced) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool by that name is already on the sheet");
        }
        audit.recordOnCommit("POOL_ADDED sheet=" + sheetId + " by=" + user + " name=" + added.getName());
        return added;
    }

    @Transactional
    public PoolMember addMember(String sheetId, String user, Long poolId, Long personId, Long memberPoolId,
            String share, String from, String to) {
        BigDecimal amount = parseShare(share);
        LocalDate fromDate = parseDate(from);
        LocalDate toDate = parseDate(to);
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "the to-date is before the from-date");
        }
        sheets.lock(sheetId);
        Pool pool = pools.findById(poolId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
        if ((personId == null) == (memberPoolId == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose a person or a pool");
        }
        if (memberPoolId != null) {
            return addPoolMember(sheetId, user, pool, memberPoolId, amount, fromDate, toDate);
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
            throw alreadyIn();
        }
        PoolMember added;
        try {
            PoolMember m = new PoolMember(sheetId, pool.getId(), person.getId(), amount);
            m.setDates(fromDate, toDate);
            added = members.saveAndFlush(m);
        } catch (DataIntegrityViolationException raced) {
            throw alreadyIn();
        }
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " pool=" + pool.getName()
                + " name=" + person.getName() + " share=" + amount.toPlainString() + dated(fromDate, toDate));
        return added;
    }

    /**
     * Add a pool as a member: it is a member of at most one pool, cannot contain the pool it joins
     * through any chain (nor be it), and the chain of pools is at most three deep (409 each).
     */
    private PoolMember addPoolMember(String sheetId, String user, Pool pool, Long memberPoolId, BigDecimal amount,
            LocalDate fromDate, LocalDate toDate) {
        Pool child = pools.findById(memberPoolId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
        if (members.existsByMemberPoolId(child.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the pool is already a member of a pool");
        }
        Map<Long, Long> parentOf = new HashMap<>();
        Map<Long, List<Long>> childrenOf = new HashMap<>();
        for (PoolMember m : members.findBySheetIdOrderByIdAsc(sheetId)) {
            if (m.getMemberPoolId() != null) {
                parentOf.put(m.getMemberPoolId(), m.getPoolId());
                childrenOf.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(m.getMemberPoolId());
            }
        }
        // the pool joined, and those above it: none may be the pool joining
        int above = 0;
        for (Long at = pool.getId(); at != null; at = parentOf.get(at)) {
            if (at.equals(child.getId()) || above > parentOf.size()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool cannot contain itself");
            }
            above++;
        }
        if (above + height(child.getId(), childrenOf, 0) > MAX_DEPTH) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a chain of pools is at most three deep");
        }
        PoolMember added;
        try {
            PoolMember m = PoolMember.ofPool(sheetId, pool.getId(), child.getId(), amount);
            m.setDates(fromDate, toDate);
            added = members.saveAndFlush(m);
        } catch (DataIntegrityViolationException raced) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the pool is already a member of a pool");
        }
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " pool=" + pool.getName()
                + " name=" + child.getName() + " share=" + amount.toPlainString() + dated(fromDate, toDate));
        return added;
    }

    /** The levels of pools from this one down (itself alone: 1). */
    private static int height(Long id, Map<Long, List<Long>> childrenOf, int guard) {
        if (guard > MAX_DEPTH) {
            return guard;
        }
        int deepest = 0;
        for (Long c : childrenOf.getOrDefault(id, List.of())) {
            deepest = Math.max(deepest, height(c, childrenOf, guard + 1));
        }
        return 1 + deepest;
    }

    /** The audit's date fields: from=<date> and to=<date>, each only when given. */
    private static String dated(LocalDate from, LocalDate to) {
        return (from == null ? "" : " from=" + from) + (to == null ? "" : " to=" + to);
    }

    /** A date (yyyy-mm-dd), or null when blank; anything else is refused (400). */
    private static LocalDate parseDate(String date) {
        String text = date == null ? "" : date.strip();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date: " + text);
        }
    }

    /** A share: digits with at most two decimals, more than 0.00 and at most 100.00 (else 400). */
    private static BigDecimal parseShare(String share) {
        String text = share == null ? "" : share.strip();
        if (!SHARE.matcher(text).matches()) {
            throw badShare();
        }
        BigDecimal amount = new BigDecimal(text).setScale(2);
        if (amount.signum() <= 0 || amount.compareTo(HUNDRED) > 0) {
            throw badShare();
        }
        return amount;
    }

    private static ResponseStatusException badShare() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "a share has at most two decimals, more than 0.00 and at most 100.00");
    }

    private static ResponseStatusException alreadyIn() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "the person is already in the pool");
    }
}
