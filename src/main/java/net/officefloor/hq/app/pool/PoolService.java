package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The pools on each sheet and their members. */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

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

    @Transactional(readOnly = true)
    public List<Pool> list(String sheetId) {
        return pools.findBySheetIdOrderByNameAsc(sheetId);
    }

    @Transactional(readOnly = true)
    public List<PoolMember> members(List<Pool> of) {
        if (of.isEmpty()) {
            return List.of();
        }
        return members.findByPoolIdInOrderByIdAsc(of.stream().map(Pool::getId).toList());
    }

    /** Add a pool under its (trimmed) name. A blank name, or one already used on the sheet, is
     *  refused. Audited as POOL_ADDED. */
    @Transactional
    public Pool add(String sheetId, String user, String name) {
        sheets.lock(sheetId, user);
        String key = name == null ? "" : name.trim();
        if (key.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A pool needs a name");
        }
        if (pools.existsBySheetIdAndName(sheetId, key)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A pool of that name already exists");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, key));
        audit.recordOnCommit("POOL_ADDED sheet=" + sheetId + " by=" + user + " name=" + key);
        return saved;
    }

    /** Add a person to a pool with a share percent: more than 0.00 and at most 100.00, with up to
     *  two decimals. A person already in the pool is refused. Audited as POOL_MEMBER_ADDED. */
    @Transactional
    public PoolMember addMember(String sheetId, String user, String poolName, long personId, BigDecimal share) {
        sheets.lock(sheetId, user);
        Pool pool = pools.findBySheetIdAndName(sheetId, poolName == null ? "" : poolName.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such pool"));
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such person"));
        if (share == null || share.stripTrailingZeros().scale() > 2 || share.signum() <= 0
                || share.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A share is more than 0.00 and at most 100.00, with up to two decimals");
        }
        if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the pool");
        }
        BigDecimal pct = share.setScale(2, RoundingMode.UNNECESSARY);
        PoolMember saved = members.saveAndFlush(new PoolMember(pool.getId(), person.getId(), pct));
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " pool=" + pool.getName()
                + " name=" + person.getName() + " share=" + pct.toPlainString());
        return saved;
    }
}
