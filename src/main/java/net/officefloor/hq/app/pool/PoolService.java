package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.access.ViewerGuard;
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

    /** A member as listed: the person, their share, and whether they are retired (so count 0.00). */
    public record Member(Long personId, String name, BigDecimal share, boolean retired) {
    }

    /** A pool as listed: its members in the order they joined, the total of their counted shares,
     *  and whether that total is exactly 100.00. */
    public record Listed(String name, List<Member> members, BigDecimal totalShare, boolean balanced) {
    }

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ViewerGuard viewers;
    private final Audit audit;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
            SheetService sheets, ViewerGuard viewers, Audit audit) {
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.viewers = viewers;
        this.audit = audit;
    }

    /** The sheet's pools in the order they were added, each with its members, total share and balance.
     *  A retired member (any retirement date set) counts 0.00 toward the total. */
    @Transactional(readOnly = true)
    public List<Listed> list(String sheetId) {
        sheets.today(sheetId); // refuses a sheet never loaded
        Map<Long, Person> byId = people.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId));
        List<Listed> out = new ArrayList<>();
        for (Pool pool : pools.findBySheetIdOrderByIdAsc(sheetId)) {
            List<Member> listed = new ArrayList<>();
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            for (PoolMember m : byPool.getOrDefault(pool.getId(), List.of())) {
                Person person = byId.get(m.getPersonId());
                if (person == null) {
                    continue;
                }
                listed.add(new Member(person.getId(), person.getName(), m.getShare(), person.isRetired()));
                if (!person.isRetired()) {
                    total = total.add(m.getShare());
                }
            }
            out.add(new Listed(pool.getName(), listed, total, total.compareTo(HUNDRED) == 0));
        }
        return out;
    }

    /** Add a pool (its name trimmed); a blank name or one the sheet already has is refused. */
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
        Pool pool;
        try {
            pool = pools.saveAndFlush(new Pool(sheetId, n));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidPoolException(n + " is already a pool");
        }
        audit.change("POOL_ADDED", sheetId, user, "name=" + n);
        return pool;
    }

    /** Add a person to a pool with a share percent (more than 0.00, at most 100.00, up to two
     *  decimals); a person already in the pool is refused. */
    @Transactional
    public PoolMember addMember(String sheetId, String user, String poolName, Long personId, String share) {
        viewers.requireEditor(sheetId, user);
        sheets.today(sheetId);
        String n = poolName == null ? "" : poolName.trim();
        Pool pool = pools.findBySheetIdAndName(sheetId, n).orElseThrow(() -> new PoolNotFoundException(n));
        if (personId == null) {
            throw new InvalidPoolException("A member needs a person");
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new PersonNotFoundException(sheetId, personId));
        if (share == null || !SHARE.matcher(share).matches()) {
            throw new InvalidPoolException("Not a share percent with up to two decimals: " + share);
        }
        BigDecimal s = new BigDecimal(share.trim()).setScale(2);
        if (s.signum() <= 0 || s.compareTo(HUNDRED) > 0) {
            throw new InvalidPoolException("A share must be more than 0.00 and at most 100.00: " + s);
        }
        if (members.existsByPoolIdAndPersonId(pool.getId(), personId)) {
            throw new InvalidPoolException(person.getName() + " is already in " + n);
        }
        PoolMember member;
        try {
            member = members.saveAndFlush(new PoolMember(sheetId, pool.getId(), personId, s));
        } catch (DataIntegrityViolationException raced) {
            throw new InvalidPoolException(person.getName() + " is already in " + n);
        }
        audit.change("POOL_MEMBER_ADDED", sheetId, user,
                "pool=" + n, "name=" + person.getName(), "share=" + s.toPlainString());
        return member;
    }
}
