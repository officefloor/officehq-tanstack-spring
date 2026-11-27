package net.officefloor.hq.app.pool;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import net.officefloor.hq.app.AuditEvent;
import net.officefloor.hq.app.crew.Crew;
import net.officefloor.hq.app.crew.CrewRepository;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.Sheet;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final PoolRepository pools;
    private final CrewRepository crews;
    private final PersonRepository people;
    private final SheetService sheets;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final net.officefloor.hq.app.rollup.RollupService rollup;

    public PoolService(PoolRepository pools, CrewRepository crews, PersonRepository people, SheetService sheets,
            EntityManager entityManager, ApplicationEventPublisher events,
            net.officefloor.hq.app.rollup.RollupService rollup) {
        this.rollup = rollup;
        this.pools = pools;
        this.crews = crews;
        this.people = people;
        this.sheets = sheets;
        this.entityManager = entityManager;
        this.events = events;
    }

    /**
     * The sheet's pools, by name, each with its members (and each member pool's members); every crew is among
     * them as a pool of its own name (see {@link #crewPool}).
     */
    @Transactional(readOnly = true)
    public List<Pool> list(String sheetId) {
        sheets.get(sheetId);
        List<Pool> all = new java.util.ArrayList<>(pools.findBySheetIdOrderByNameAsc(sheetId));
        all.forEach(p -> p.getMembers().size());
        crews.findBySheetIdOrderByNameAsc(sheetId).forEach(c -> all.add(crewPool(c)));
        all.sort(java.util.Comparator.comparing(Pool::getName));
        return all;
    }

    /** How many members a crew's pool may have before member ids of two crews' pools could meet. */
    private static final long CREW_MEMBER_SPAN = 1L << 20;

    /**
     * A crew as a pool (never stored): its name, the lead then the members in the order they were added, at
     * equal shares of 100.00 split as patrons' shares are (each the even split rounded down to the hundredth,
     * the remainder on the lead, or on the first member when the crew has no lead). Its id and its members' ids are negative, so they never meet a stored one's.
     */
    static Pool crewPool(Crew crew) {
        Pool pool = Pool.ofCrew(-crew.getId(), crew.getSheetId(), crew.getName());
        List<Person> persons = new java.util.ArrayList<>();
        if (crew.getLead() != null) {
            persons.add(crew.getLead());
        }
        crew.getMembers().forEach(m -> persons.add(m.getPerson()));
        long count = persons.size();
        if (count == 0) {
            return pool;
        }
        long each = 10000 / count;
        long base = -crew.getId() * CREW_MEMBER_SPAN;
        for (int i = 0; i < persons.size(); i++) {
            long hundredths = i == 0 ? 10000 - each * (count - 1) : each;
            pool.getMembers().add(PoolMember.ofCrew(base - i, pool, persons.get(i),
                    BigDecimal.valueOf(hundredths, 2)));
        }
        return pool;
    }

    /** The sheet's today: a person with a hold covering it gets no cut. */
    @Transactional(readOnly = true)
    public java.time.LocalDate today(String sheetId) {
        return sheets.get(sheetId).getToday();
    }

    /** One member's cut as it stands now: its pool, the member (a person's id or a pool's name), the cut or null. */
    public record MemberCut(long poolId, Long personId, String memberPool, BigDecimal cut) {
    }

    /**
     * Every member of every pool of the sheet (crews' pools too) with its cut as it stands now: the sheet's pot
     * and holds on the sheet's today, as the pools panel shows it. Runs in the caller's transaction.
     */
    @Transactional(readOnly = true)
    public List<MemberCut> currentCuts(String sheetId) {
        List<Pool> all = list(sheetId);
        Sheet sheet = sheets.get(sheetId);
        Map<Long, BigDecimal> cuts = allCuts(all, sheet.getPot(), sheet.getToday());
        List<MemberCut> out = new java.util.ArrayList<>();
        for (Pool p : all) {
            for (PoolMember m : p.getMembers()) {
                out.add(new MemberCut(p.getId(), m.getPerson() == null ? null : m.getPerson().getId(),
                        m.getMemberPool() == null ? null : m.getMemberPool().getName(), cuts.get(m.getId())));
            }
        }
        return out;
    }

    /** The sheet's pot (two decimals), or null when it has none. */
    @Transactional(readOnly = true)
    public BigDecimal pot(String sheetId) {
        return sheets.get(sheetId).getPot();
    }

    /** Add a pool (its name trimmed); a blank name, or one the sheet already has for a pool or a crew, is refused. */
    @Transactional
    public Pool add(String sheetId, String name, String user) {
        String text = name == null ? "" : name.strip();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A pool needs a name");
        }
        // Lock the sheet so the same name added twice at once cannot both pass the check.
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        if (pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The sheet already has a pool by that name");
        }
        if (crews.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The sheet already has a crew by that name");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, text));
        events.publishEvent(new AuditEvent("POOL_ADDED", sheetId, user.strip(), "name=" + text));
        return saved;
    }

    /** The deepest a chain of pools may be: a pool, a pool in it, and a pool in that. */
    static final int MAX_DEPTH = 3;

    /**
     * Add a member to a pool with a share percent: more than 0.00 and at most 100.00, with at most two
     * decimals. The member is a person of the sheet (personId) or another pool of the sheet (memberPool, by
     * name), exactly one of them. A person already in the pool is refused; so is a pool that is the pool
     * itself, already a member of a pool, would contain the pool through a chain, or would make a chain of
     * pools more than three deep. The cuts move, and with them (the cap covering a person's cut total) any
     * due-total held to the cap: followed by the rollup lines of the figures it moved.
     */
    @Transactional
    public Pool addMember(String sheetId, String poolName, Long personId, String memberPool, BigDecimal share,
            java.time.LocalDate from, java.time.LocalDate to, String user) {
        return rollup.tracking(sheetId, user,
                () -> addMemberUntracked(sheetId, poolName, personId, memberPool, share, from, to, user));
    }

    private Pool addMemberUntracked(String sheetId, String poolName, Long personId, String memberPool, BigDecimal share,
            java.time.LocalDate from, java.time.LocalDate to, String user) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A to-date is not before the from-date");
        }
        if (share.scale() > 2 || share.signum() <= 0 || share.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A share is more than 0.00 and at most 100.00, with at most two decimals");
        }
        String memberPoolName = memberPool == null ? null : memberPool.strip();
        if ((personId == null) == (memberPoolName == null || memberPoolName.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A member is a person or a pool");
        }
        Sheet sheet = sheets.get(sheetId);
        entityManager.lock(sheet, LockModeType.PESSIMISTIC_WRITE);
        Pool pool = pools.findBySheetIdAndName(sheetId, poolName == null ? "" : poolName.strip())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool"));
        BigDecimal scaled = share.setScale(2);
        String name;
        if (personId != null) {
            Person person = people.findByIdAndSheetId(personId, sheetId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
            if (pool.getMembers().stream().anyMatch(m -> m.getPerson() != null
                    && m.getPerson().getId().equals(person.getId()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the pool");
            }
            pool.getMembers().add(new PoolMember(pool, person, scaled).during(from, to));
            name = person.getName();
        } else {
            Pool member = pools.findBySheetIdAndName(sheetId, memberPoolName)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool"));
            checkNesting(pools.findBySheetIdOrderByNameAsc(sheetId), pool, member);
            pool.getMembers().add(new PoolMember(pool, member, scaled).during(from, to));
            name = member.getName();
        }
        Pool saved = pools.saveAndFlush(pool);
        List<String> fields = new java.util.ArrayList<>(
                List.of("pool=" + pool.getName(), "name=" + name, "share=" + scaled.toPlainString()));
        if (from != null) {
            fields.add("from=" + from);
        }
        if (to != null) {
            fields.add("to=" + to);
        }
        events.publishEvent(new AuditEvent("POOL_MEMBER_ADDED", sheetId, user.strip(), fields.toArray(String[]::new)));
        return saved;
    }

    /** Refuse putting {@code member} into {@code pool} when that breaks the rules for pools within pools. */
    private static void checkNesting(List<Pool> all, Pool pool, Pool member) {
        if (member.getId().equals(pool.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool cannot be a member of itself");
        }
        Map<Long, Pool> parents = parents(all);
        if (parents.containsKey(member.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That pool is already a member of a pool");
        }
        int depth = 0; // pools in the chain from the top down to the pool, the pool included
        for (Pool p = pool; p != null; p = parents.get(p.getId())) {
            if (p.getId().equals(member.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool cannot contain itself");
            }
            depth++;
            if (depth > MAX_DEPTH) {
                break;
            }
        }
        if (depth + height(member, 0) > MAX_DEPTH) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A chain of pools is at most three deep");
        }
    }

    /** How many pools deep the chain from this pool down goes, the pool included (bounded against loops). */
    private static int height(Pool pool, int guard) {
        if (guard > MAX_DEPTH + 1) {
            return guard;
        }
        int below = 0;
        for (PoolMember m : pool.getMembers()) {
            if (m.getMemberPool() != null) {
                below = Math.max(below, height(m.getMemberPool(), guard + 1));
            }
        }
        return 1 + below;
    }

    /** Each pool that is a member of another, by its id: the pool it is a member of. */
    private static Map<Long, Pool> parents(List<Pool> all) {
        Map<Long, Pool> out = new HashMap<>();
        for (Pool p : all) {
            for (PoolMember m : p.getMembers()) {
                if (m.getMemberPool() != null) {
                    out.put(m.getMemberPool().getId(), p);
                }
            }
        }
        return out;
    }

    /**
     * Every member's cut, by member id, across the sheet's pools: a pool that is a member of none shares out
     * the sheet's pot; a pool that is a member of another shares out its cut there as its pot (none when the
     * pool above gives no cuts). A person with a hold covering the sheet's today gets no cut.
     */
    public static Map<Long, BigDecimal> allCuts(List<Pool> all, BigDecimal sheetPot, java.time.LocalDate today) {
        Map<Long, Pool> parents = parents(all);
        Map<Long, BigDecimal> out = new HashMap<>();
        for (Pool p : all) {
            if (!parents.containsKey(p.getId())) {
                shareOut(p, sheetPot, today, out, 0);
            }
        }
        return out;
    }

    private static void shareOut(Pool pool, BigDecimal pot, java.time.LocalDate today, Map<Long, BigDecimal> out,
            int depth) {
        Map<Long, BigDecimal> cuts = cuts(pool, pot, today);
        out.putAll(cuts);
        if (depth >= MAX_DEPTH) {
            return;
        }
        for (PoolMember m : pool.getMembers()) {
            if (m.getMemberPool() != null) {
                shareOut(m.getMemberPool(), cuts.get(m.getId()), today, out, depth + 1);
            }
        }
    }

    /**
     * The shares counted toward the pool's total on {@code today}, a retired member's as given; a member whose
     * dates do not include today is left out.
     */
    public static BigDecimal totalShare(Pool pool, java.time.LocalDate today) {
        return pool.getMembers().stream().filter(m -> m.activeOn(today)).map(PoolMember::getCountedShare)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
    }

    /**
     * Each member's cut of the pot, by member id; empty when the pool is not balanced or there is no pot.
     * A member with a cut is one with a counted share who is neither retired nor a person with a hold covering
     * {@code today}; every other member's cut is 0.00, so a retired or held member's share is spread over the
     * others in proportion to their shares. A pool whose every active member is retired shows no cuts. A cut is the pot times the member's
     * counted share over the counted shares of the members with a cut added up, rounded half to even to two
     * decimals; the remainder (the pot less the cuts added up) goes to the member with the smallest non-zero
     * cut, the latest added on a tie (a member whose cut rounds to 0.00 gets none); when no cut is non-zero it
     * goes to the last-added member with a cut, so the cuts total exactly the pot. With no member left with
     * a cut, every cut is 0.00. A member whose dates do not include {@code today} is left out: no cut at all.
     */
    public static Map<Long, BigDecimal> cuts(Pool pool, BigDecimal pot, java.time.LocalDate today) {
        Map<Long, BigDecimal> out = new HashMap<>();
        if (pot == null || !balanced(pool, today)) {
            return out;
        }
        if (pool.getMembers().stream().filter(m -> m.activeOn(today)).allMatch(PoolMember::isRetired)) {
            return out; // every member retired: no cuts
        }
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        BigDecimal base = BigDecimal.ZERO;
        for (PoolMember m : pool.getMembers()) {
            if (hasCut(m, today)) {
                base = base.add(m.getCountedShare());
            }
        }
        BigDecimal total = zero;
        PoolMember smallest = null;
        PoolMember last = null;
        for (PoolMember m : pool.getMembers()) {
            if (!m.activeOn(today)) {
                continue; // left out entirely: no cut
            }
            if (!hasCut(m, today)) {
                out.put(m.getId(), zero);
                continue;
            }
            BigDecimal cut = pot.multiply(m.getCountedShare()).divide(base, 2, RoundingMode.HALF_EVEN);
            out.put(m.getId(), cut);
            total = total.add(cut);
            last = m;
            if (cut.signum() != 0 && (smallest == null || cut.compareTo(out.get(smallest.getId())) <= 0)) {
                smallest = m;
            }
        }
        PoolMember taker = smallest != null ? smallest : last;
        if (taker != null) {
            out.put(taker.getId(), out.get(taker.getId()).add(pot.setScale(2).subtract(total)));
        }
        return out;
    }

    /** Whether the member gets a cut: a counted share, not retired, and not a person with a hold covering today. */
    private static boolean hasCut(PoolMember m, java.time.LocalDate today) {
        if (!m.activeOn(today) || m.isRetired() || m.getCountedShare().signum() <= 0) {
            return false;
        }
        return m.getPerson() == null || !m.getPerson().heldOn(today);
    }

    /** Whether the counted shares of the members active on {@code today} total exactly 100.00. */
    public static boolean balanced(Pool pool, java.time.LocalDate today) {
        return totalShare(pool, today).compareTo(HUNDRED) == 0;
    }
}
