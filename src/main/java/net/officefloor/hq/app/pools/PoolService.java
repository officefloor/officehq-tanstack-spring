package net.officefloor.hq.app.pools;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.crews.Crew;
import net.officefloor.hq.app.crews.CrewMember;
import net.officefloor.hq.app.crews.CrewMemberRepository;
import net.officefloor.hq.app.crews.CrewRepository;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.settings.Setting;
import net.officefloor.hq.app.settings.SettingService;
import java.math.RoundingMode;
import java.util.Optional;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's pools and their members. A pool's total share counts each member's share (a retired member's — one
 * with a retirement date set, whatever the date — included as given); the pool is balanced when the total is
 * exactly 100.00. A member may be another pool (counted like a person who is not retired); a pool is in at most one
 * pool, never contains itself, and a chain of pools is at most three deep. Each member of a balanced pool cuts the
 * pool's pot by share (see {@link #cuts}): a pool in no pool has the sheet's pot, a pool in another has its cut there.
 * An unbalanced pool, or one with no pot, shows no cut. A person with a hold in force on the sheet's today gets no cut
 * (0.00), their share spread over the members with a cut; the pool's total share and balance are unchanged by it.
 * A retired member is likewise left out of the cuts (0.00), their share spread over the members with a cut; a pool
 * whose every member in force is retired shows no cuts.
 * A membership may carry a from-date and a to-date; a member whose dates do not include the sheet's today is left out
 * entirely: not in the total share, not in the balance, and no cut (shown as none).
 * A crew is also a pool: listed after the pools, under its name, with its lead and then its members (those on the
 * sheet) at equal shares — 100.00 split evenly to the hundredth, the remainder on the lead — and it takes the sheet's
 * pot like any pool in no pool. A pool cannot be added with a crew's name (nor a crew with a pool's name).
 */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    /** A member: a person (personId, name), or a pool (pool: its name, also in name; personId null). Its cut of its
     *  pool's pot (null: none — the pool is unbalanced or has no pot). */
    public record MemberView(Long personId, String pool, String name, String share, boolean retired, String cut,
                             String from, String to, List<PeriodCut> history) {
        public MemberView(Long personId, String pool, String name, String share, boolean retired, String cut,
                          String from, String to) {
            this(personId, pool, name, share, retired, cut, from, to, List.of());
        }

        /** The member's key within its pool: the person's id, or pool-&lt;name&gt; for a pool. */
        public String key() { return pool != null ? "pool-" + pool : String.valueOf(personId); }

        public MemberView withHistory(List<PeriodCut> cuts) {
            return new MemberView(personId, pool, name, share, retired, cut, from, to, List.copyOf(cuts));
        }
    }

    /** A member's cut as it stood at the end of a period (null: none then). */
    public record PeriodCut(String period, String cut) {}

    /** A pool; {@code crew}: it is a crew's pool (its members are the crew's, at equal shares; its id is the crew's
     *  id, negated, so it never clashes with a pool's). */
    public record PoolView(long id, String name, List<MemberView> members, String totalShare, boolean balanced,
                           boolean crew) {}

    /** The deepest a chain of pools may be: a pool, a pool in it, and a pool in that. */
    private static final int MAX_DEPTH = 3;

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final SettingService settings;
    private final CrewRepository crews;
    private final CrewMemberRepository crewMembers;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
                       SheetService sheets, ApplicationEventPublisher events, SettingService settings,
                       CrewRepository crews, CrewMemberRepository crewMembers) {
        this.crews = crews;
        this.crewMembers = crewMembers;
        this.settings = settings;
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.events = events;
    }

    /** A pool's members as listed (those whose person or pool is on the sheet), with what each counts as. */
    private record Listed(PoolMember member, Person person, Pool pool, boolean held, boolean inForce) {
        boolean retired() { return person != null && person.getRetiredFrom() != null; }
        /** Whether the member's share counts toward the pool's total: in force on the sheet's today (retired or not). */
        boolean counts() { return inForce; }
        /** Whether the member takes a cut: counted, and (a person) not retired, with no hold in force on the sheet's
         *  today. */
        boolean cuts() { return counts() && !retired() && !held; }
    }

    /** Each person's cut total, by person id: their cuts across every pool (and crew) they are a member of, added up;
     *  a pool that shows no cut for them adds nothing. A person with no cut is not in the map. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> cutTotals(String sheetId) {
        Map<Long, BigDecimal> out = new HashMap<>();
        for (PoolView pool : list(sheetId)) {
            for (MemberView m : pool.members()) {
                if (m.pool() == null && m.personId() != null && m.cut() != null) {
                    out.merge(m.personId(), new BigDecimal(m.cut()), BigDecimal::add);
                }
            }
        }
        return out;
    }

    /** The sheet's pools, in the order they were added, each with its members in the order they were added. A pool
     *  in no pool has the sheet's pot; a pool in another has its cut there as its pot. */
    @Transactional(readOnly = true)
    public List<PoolView> list(String sheetId) {
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheetId);
        List<Crew> crewList = crews.findBySheetIdOrderByIdAsc(sheetId);
        if (all.isEmpty() && crewList.isEmpty()) return List.of();
        Map<Long, Person> byId = people.findBySheetIdOrderByPositionAscIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, Pool> poolById = all.stream().collect(Collectors.toMap(Pool::getId, Function.identity()));
        Map<Long, List<Listed>> byPool = new LinkedHashMap<>();
        LocalDate today = sheets.today(sheetId);
        for (PoolMember m : members.findByPoolIdInOrderByIdAsc(poolById.keySet())) {
            Person person = m.getPersonId() == null ? null : byId.get(m.getPersonId());
            Pool sub = m.getMemberPoolId() == null ? null : poolById.get(m.getMemberPoolId());
            if (person == null && sub == null) continue;
            byPool.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(new Listed(m, person, sub,
                    person != null && person.heldOn(today), m.inForceOn(today)));
        }
        Optional<BigDecimal> pot = settings.value(sheetId, Setting.POT).filter(v -> !v.isBlank()).map(BigDecimal::new);
        // pools from the top down: each pool's members' cuts, and so each sub-pool's pot
        Map<Long, Optional<BigDecimal>> pots = new HashMap<>();
        Map<Long, List<BigDecimal>> cutsByPool = new HashMap<>();
        Map<Long, BigDecimal> totals = new HashMap<>();
        Deque<Pool> todo = new ArrayDeque<>();
        Set<Long> inAPool = new HashSet<>();
        byPool.values().forEach(l -> l.stream().filter(x -> x.pool() != null).forEach(x -> inAPool.add(x.pool().getId())));
        for (Pool p : all) {
            if (!inAPool.contains(p.getId())) {
                pots.put(p.getId(), pot);
                todo.add(p);
            }
        }
        while (!todo.isEmpty()) {
            Pool p = todo.poll();
            List<Listed> listed = byPool.getOrDefault(p.getId(), List.of());
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            for (Listed x : listed) if (x.counts()) total = total.add(x.member().getShare());
            totals.put(p.getId(), total);
            Optional<BigDecimal> mine = pots.getOrDefault(p.getId(), Optional.empty());
            List<BigDecimal> cuts = total.compareTo(HUNDRED) == 0 && mine.isPresent() ? cuts(mine.get(), listed) : null;
            if (cuts != null) cutsByPool.put(p.getId(), cuts);
            for (int i = 0; i < listed.size(); i++) {
                Pool sub = listed.get(i).pool();
                if (sub == null || pots.containsKey(sub.getId())) continue;
                pots.put(sub.getId(), cuts == null || cuts.get(i) == null ? Optional.empty() : Optional.of(cuts.get(i)));
                todo.add(sub);
            }
        }
        List<PoolView> out = new ArrayList<>();
        for (Pool p : all) {
            List<Listed> listed = byPool.getOrDefault(p.getId(), List.of());
            BigDecimal total = totals.computeIfAbsent(p.getId(), k -> {
                BigDecimal t = BigDecimal.ZERO.setScale(2);
                for (Listed x : listed) if (x.counts()) t = t.add(x.member().getShare());
                return t;
            });
            List<BigDecimal> cuts = cutsByPool.get(p.getId());
            List<MemberView> views = new ArrayList<>();
            for (int i = 0; i < listed.size(); i++) {
                Listed x = listed.get(i);
                String share = x.member().getShare().setScale(2).toPlainString();
                String cut = cuts == null || cuts.get(i) == null ? null : cuts.get(i).toPlainString();
                String from = x.member().getFromDate() == null ? null : x.member().getFromDate().toString();
                String to = x.member().getToDate() == null ? null : x.member().getToDate().toString();
                views.add(x.person() != null
                        ? new MemberView(x.person().getId(), null, x.person().getName(), share, x.retired(), cut, from, to)
                        : new MemberView(null, x.pool().getName(), x.pool().getName(), share, false, cut, from, to));
            }
            out.add(new PoolView(p.getId(), p.getName(), views, total.toPlainString(), total.compareTo(HUNDRED) == 0,
                    false));
        }
        out.addAll(crewPools(sheetId, crewList, byId, today, pot));
        return out;
    }

    /** Each crew as a pool in no pool: its lead and members (those on the sheet) at equal shares, the remainder on
     *  the lead (the first listed when the lead has left the sheet), cutting the sheet's pot. */
    private List<PoolView> crewPools(String sheetId, List<Crew> crewList, Map<Long, Person> byId, LocalDate today,
                                     Optional<BigDecimal> pot) {
        if (crewList.isEmpty()) return List.of();
        Map<Long, List<CrewMember>> byCrew = crewMembers.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(CrewMember::getCrewId));
        List<PoolView> out = new ArrayList<>();
        for (Crew c : crewList) {
            List<Person> in = new ArrayList<>();
            Person lead = byId.get(c.getLeadId());
            if (lead != null) in.add(lead);
            for (CrewMember m : byCrew.getOrDefault(c.getId(), List.of())) {
                Person p = byId.get(m.getPersonId());
                if (p != null && !p.getId().equals(c.getLeadId()) && !in.contains(p)) in.add(p);
            }
            List<Listed> listed = new ArrayList<>();
            if (!in.isEmpty()) {
                long each = 10000L / in.size();
                long rest = 10000L - each * in.size();
                for (int i = 0; i < in.size(); i++) {
                    BigDecimal share = BigDecimal.valueOf(i == 0 ? each + rest : each, 2);
                    Person p = in.get(i);
                    PoolMember m = new PoolMember(sheetId, null, p.getId(), share);
                    listed.add(new Listed(m, p, null, p.heldOn(today), true));
                }
            }
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            for (Listed x : listed) total = total.add(x.member().getShare());
            boolean balanced = total.compareTo(HUNDRED) == 0;
            List<BigDecimal> cuts = balanced && pot.isPresent() ? cuts(pot.get(), listed) : null;
            List<MemberView> views = new ArrayList<>();
            for (int i = 0; i < listed.size(); i++) {
                Listed x = listed.get(i);
                String cut = cuts == null || cuts.get(i) == null ? null : cuts.get(i).toPlainString();
                views.add(new MemberView(x.person().getId(), null, x.person().getName(),
                        x.member().getShare().toPlainString(), x.retired(), cut, null, null));
            }
            out.add(new PoolView(-c.getId(), c.getName(), views, total.toPlainString(), balanced, true));
        }
        return out;
    }

    /** Each member's cut of the pot, in the order given (the order added): the pot times their share divided by the
     *  shares of the members with a cut added up, rounded half to even to two decimals (a retired member's, or a
     *  person's with a hold in force on the sheet's today: 0.00); the remainder — the pot less the cuts added up —
     *  goes to the member with the smallest non-zero cut, the latest added on a tie (when no member's cut is
     *  non-zero, to the last added member with a cut), so the cuts total the pot
     *  (when no member has a cut, each is 0.00). A member not in force on the sheet's today has none (null); when
     *  every member in force is retired, none has a cut (null). */
    private static List<BigDecimal> cuts(BigDecimal pot, List<Listed> listed) {
        List<BigDecimal> cuts = new ArrayList<>();
        if (listed.stream().filter(Listed::inForce).allMatch(Listed::retired)) {
            for (int i = 0; i < listed.size(); i++) cuts.add(null);
            return cuts;
        }
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        BigDecimal shares = BigDecimal.ZERO;
        for (Listed x : listed) if (x.cuts()) shares = shares.add(x.member().getShare());
        int smallest = -1, last = -1;
        for (int i = 0; i < listed.size(); i++) {
            if (!listed.get(i).inForce()) {
                cuts.add(null);
                continue;
            }
            BigDecimal cut = BigDecimal.ZERO.setScale(2);
            if (listed.get(i).cuts()) {
                BigDecimal share = listed.get(i).member().getShare();
                cut = pot.multiply(share).divide(shares, 2, RoundingMode.HALF_EVEN);
                last = i;
                if (cut.signum() > 0 && (smallest < 0 || cut.compareTo(cuts.get(smallest)) <= 0)) smallest = i;
            }
            cuts.add(cut);
            sum = sum.add(cut);
        }
        int to = smallest >= 0 ? smallest : last;
        if (to >= 0) cuts.set(to, cuts.get(to).add(pot.setScale(2).subtract(sum)));
        return cuts;
    }

    /** Add a pool (name trimmed); refused (400, nothing written) when blank, (409) when the sheet already has it. */
    @Transactional
    public Pool add(String sheetId, String user, String name) {
        String text = name == null ? "" : name.trim();
        if (text.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a pool's name cannot be blank");
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        if (pools.existsBySheetIdAndName(sheetId, text) || crews.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet already has a pool by that name");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, text));
        events.publishEvent(PoolChanged.added(user, saved));
        return saved;
    }

    /** Add a person on the sheet to a pool with a share (more than 0.00, at most 100.00); refused (400/404/409,
     *  nothing written) when the share is out of range, the pool or person is not on the sheet, or the person is
     *  already in the pool; with optional from- and to-dates (refused, 400/422, when not a date or the to-date is
     *  before the from-date). */
    @Transactional
    public void addMember(String sheetId, String user, String poolName, long personId, BigDecimal share,
                          String from, String to) {
        if (share.signum() <= 0 || share.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share is more than 0.00 and at most 100.00");
        }
        LocalDate start = date(from), end = date(to);
        checkDates(start, end);
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Pool pool = pools.findBySheetIdAndName(sheetId, poolName)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
        Person person = people.findById(personId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (members.existsByPoolIdAndPersonId(pool.getId(), personId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person is already in the pool");
        }
        members.saveAndFlush(new PoolMember(sheetId, pool.getId(), personId, share).during(start, end));
        events.publishEvent(PoolChanged.memberAdded(user, pool, person.getName(), share, start, end));
    }

    /** Add another pool on the sheet to a pool with a share (more than 0.00, at most 100.00); refused (400/404/409,
     *  nothing written) when the share is out of range, either pool is not on the sheet, the member is the pool
     *  itself or contains it through any chain, the member is already in a pool, or the chain of pools would be more
     *  than three deep. */
    @Transactional
    public void addPoolMember(String sheetId, String user, String poolName, String memberName, BigDecimal share,
                              String from, String to) {
        if (share.signum() <= 0 || share.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share is more than 0.00 and at most 100.00");
        }
        LocalDate start = date(from), end = date(to);
        checkDates(start, end);
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Pool pool = pools.findBySheetIdAndName(sheetId, poolName)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
        Pool sub = pools.findBySheetIdAndName(sheetId, memberName == null ? "" : memberName.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such member pool"));
        if (members.findByMemberPoolId(sub.getId()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the pool is already a member of a pool");
        }
        // the pool and the pools above it: the member must not be one of them, and the chain must stay three deep
        int depth = 0;
        for (Long at = pool.getId(); at != null; depth++) {
            if (at.equals(sub.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "a pool cannot contain itself");
            }
            if (depth > MAX_DEPTH) break;
            at = members.findByMemberPoolId(at).map(PoolMember::getPoolId).orElse(null);
        }
        if (depth + height(sub.getId(), 0) > MAX_DEPTH) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a chain of pools is at most three deep");
        }
        members.saveAndFlush(PoolMember.ofPool(sheetId, pool.getId(), sub.getId(), share).during(start, end));
        events.publishEvent(PoolChanged.memberAdded(user, pool, sub.getName(), share, start, end));
    }

    /** A membership date as given (blank: none); refused (400) when it is not a date. */
    private static LocalDate date(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not a date");
        }
    }

    /** Refused (422) when both dates are given and the to-date is before the from-date. */
    private static void checkDates(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "to-date before from-date");
        }
    }

    /** How many pools deep the chain from this pool down is (1: it has no pool as a member). */
    private int height(Long poolId, int guard) {
        if (guard > MAX_DEPTH) return guard;
        int below = 0;
        for (PoolMember m : members.findByPoolIdInOrderByIdAsc(List.of(poolId))) {
            if (m.getMemberPoolId() != null) below = Math.max(below, height(m.getMemberPoolId(), guard + 1));
        }
        return 1 + below;
    }
}
