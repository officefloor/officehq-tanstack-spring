package net.officefloor.hq.app.pools;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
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
 * A pool's total counts a retired member's share (retirement date set, whatever the date) as 0.00;
 * it is balanced when the total is exactly 100.00.
 * <p>
 * Each member of a balanced pool has a cut of the sheet's pot: the pot times their share divided by
 * 100, rounded half to even to two decimals (a retired member's 0.00). The remainder, the pot less
 * the cuts added up, goes to the member (not retired) with the largest share, the earliest added on
 * a tie, so the cuts total exactly the pot. An unbalanced pool, or no pot, has no cuts.
 */
@Service
public class PoolService {

    private static final Pattern SHARE = Pattern.compile("\\d{1,3}(\\.\\d{1,2})?");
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
    public List<PoolView> views(String sheetId) {
        Map<Long, Person> byId = people.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = members.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.groupingBy(PoolMember::getPoolId));
        BigDecimal pot = sheets.load(sheetId).getPot();
        List<PoolView> out = new ArrayList<>();
        for (Pool pool : pools.findBySheetIdOrderByIdAsc(sheetId)) {
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            List<PoolMember> shown = new ArrayList<>();
            List<Person> persons = new ArrayList<>();
            for (PoolMember m : byPool.getOrDefault(pool.getId(), List.of())) {
                Person person = byId.get(m.getPersonId());
                if (person == null) {
                    continue;
                }
                shown.add(m);
                persons.add(person);
                if (!person.isRetired()) {
                    total = total.add(m.getShare());
                }
            }
            boolean balanced = total.compareTo(HUNDRED) == 0;
            List<BigDecimal> cuts = balanced && pot != null ? cuts(pot, shown, persons) : null;
            List<PoolView.Member> list = new ArrayList<>();
            for (int i = 0; i < shown.size(); i++) {
                Person person = persons.get(i);
                list.add(new PoolView.Member(person.getId(), person.getName(),
                        shown.get(i).getShare().setScale(2).toPlainString(), person.isRetired(),
                        cuts == null ? null : cuts.get(i).toPlainString()));
            }
            out.add(new PoolView(pool.getId(), pool.getName(), list, total.setScale(2).toPlainString(), balanced));
        }
        return out;
    }

    /**
     * The cuts of a balanced pool's members (in the order given, the order added): the pot times the
     * share over 100, half to even to two decimals (0.00 when retired); the remainder goes to the
     * member not retired with the largest share, the earliest on a tie.
     */
    private static List<BigDecimal> cuts(BigDecimal pot, List<PoolMember> shown, List<Person> persons) {
        List<BigDecimal> cuts = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        int largest = -1;
        for (int i = 0; i < shown.size(); i++) {
            BigDecimal share = shown.get(i).getShare();
            BigDecimal cut = BigDecimal.ZERO.setScale(2);
            if (!persons.get(i).isRetired()) {
                cut = pot.multiply(share).divide(HUNDRED, 2, RoundingMode.HALF_EVEN);
                if (largest < 0 || share.compareTo(shown.get(largest).getShare()) > 0) {
                    largest = i;
                }
            }
            cuts.add(cut);
            sum = sum.add(cut);
        }
        if (largest >= 0) {
            cuts.set(largest, cuts.get(largest).add(pot.subtract(sum)));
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
    public PoolMember addMember(String sheetId, String user, Long poolId, Long personId, String share) {
        BigDecimal amount = parseShare(share);
        sheets.lock(sheetId);
        Pool pool = pools.findById(poolId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
        if (personId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose a person");
        }
        Person person = people.findByIdAndSheetId(personId, sheetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (members.existsByPoolIdAndPersonId(pool.getId(), person.getId())) {
            throw alreadyIn();
        }
        PoolMember added;
        try {
            added = members.saveAndFlush(new PoolMember(sheetId, pool.getId(), person.getId(), amount));
        } catch (DataIntegrityViolationException raced) {
            throw alreadyIn();
        }
        audit.recordOnCommit("POOL_MEMBER_ADDED sheet=" + sheetId + " by=" + user + " pool=" + pool.getName()
                + " name=" + person.getName() + " share=" + amount.toPlainString());
        return added;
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
