package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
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

    /** A member as listed: the person, their share, whether it counts (not retired), and their cut
     *  of the sheet's pot (null: none, the pool is unbalanced or there is no pot). */
    public record MemberLine(PoolMember member, Person person, BigDecimal cut) {
        MemberLine(PoolMember member, Person person) { this(member, person, null); }

        /** A retired member's share counts as 0.00 toward the pool's total. */
        public BigDecimal counted() {
            return person.isRetired() ? BigDecimal.ZERO.setScale(2) : member.getShare();
        }
    }

    /** A pool with its members (in the order added) and the total of their counted shares. */
    public record PoolLine(Pool pool, List<MemberLine> members, BigDecimal total) {
        public boolean balanced() { return total.compareTo(HUNDRED) == 0; }
    }

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final Audit audit;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
                       SheetService sheets, Audit audit) {
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.audit = audit;
    }

    @Transactional
    public List<PoolLine> list(String sheetId, String user) {
        BigDecimal pot = sheets.load(sheetId, user).getPot();
        Map<Long, Person> byId = people.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId));
        List<PoolLine> out = new ArrayList<>();
        for (Pool p : pools.findBySheetIdOrderByIdAsc(sheetId)) {
            List<MemberLine> lines = byPool.getOrDefault(p.getId(), List.of()).stream()
                    .filter(m -> byId.containsKey(m.getPersonId()))
                    .map(m -> new MemberLine(m, byId.get(m.getPersonId())))
                    .toList();
            BigDecimal total = lines.stream().map(MemberLine::counted)
                    .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
            PoolLine line = new PoolLine(p, lines, total);
            out.add(pot != null && line.balanced() ? new PoolLine(p, cut(lines, pot), total) : line);
        }
        return out;
    }

    /** The members with their cuts of the pot: the pot times their counted share divided by 100,
     *  rounded half to even to two decimals (a retired member cuts 0.00); the remainder, the pot less
     *  the cuts added up, goes to the member with the largest counted share (the earliest added on a
     *  tie), so the cuts total exactly the pot. */
    private static List<MemberLine> cut(List<MemberLine> lines, BigDecimal pot) {
        List<BigDecimal> cuts = new ArrayList<>();
        int largest = -1;
        for (int i = 0; i < lines.size(); i++) {
            BigDecimal share = lines.get(i).counted();
            cuts.add(pot.multiply(share).divide(HUNDRED, 2, RoundingMode.HALF_EVEN));
            if (largest < 0 || share.compareTo(lines.get(largest).counted()) > 0) {
                largest = i;
            }
        }
        if (largest >= 0) {
            BigDecimal sum = cuts.stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
            cuts.set(largest, cuts.get(largest).add(pot.subtract(sum)).setScale(2));
        }
        List<MemberLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            out.add(new MemberLine(lines.get(i).member(), lines.get(i).person(), cuts.get(i)));
        }
        return out;
    }

    /** Adds a pool (name trimmed); refused (400) when blank and (409) when the name is taken. */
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
        Pool saved;
        try {
            saved = pools.saveAndFlush(new Pool(sheetId, n));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "pool added meanwhile; try again");
        }
        audit.recordChange("POOL_ADDED sheet=" + sheetId + " by=" + user + " name=" + saved.getName());
        return saved;
    }

    /** Adds a person to a pool with a share (two decimals, more than 0.00, at most 100.00); refused
     *  (400) for a bad share and (409) when the person is already in the pool. */
    @Transactional
    public PoolMember addMember(String sheetId, String user, long poolId, long personId, String share) {
        String s = share == null ? "" : share.trim();
        if (!SHARE.matcher(s).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share has at most two decimals");
        }
        BigDecimal value = new BigDecimal(s).setScale(2, RoundingMode.UNNECESSARY);
        if (value.signum() <= 0 || value.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share is more than 0.00 and at most 100.00");
        }
        sheets.lock(sheetId, user);
        Pool pool = pools.findById(poolId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (members.existsByPoolIdAndPersonId(poolId, personId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "that person is already in the pool");
        }
        PoolMember saved;
        try {
            saved = members.saveAndFlush(new PoolMember(sheetId, poolId, personId, value));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "member added meanwhile; try again");
        }
        audit.recordChange("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " pool=" + pool.getName()
                + " name=" + person.getName() + " share=" + saved.getShare().toPlainString());
        return saved;
    }
}
