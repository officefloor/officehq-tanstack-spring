package net.officefloor.hq.app.pool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.officefloor.hq.app.Audit;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import net.officefloor.hq.app.sheet.SheetRepository;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * A sheet's pools and their members. A pool's total share counts each member's share, a retired
 * member's (one with a retirement date set, whatever the date) as 0.00; it is balanced when the total
 * is exactly 100.00. With a pot set on the sheet, each member of a balanced pool shows a cut: the pot
 * times their share divided by 100, rounded half to even to two decimals (a retired member's 0.00);
 * what is left over (the pot less the cuts added up) goes to the member with the largest share, the
 * earliest added on a tie, so the cuts total exactly the pot. An unbalanced pool, or no pot, has no cuts.
 */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    private static final Pattern SHARE = Pattern.compile("\\d{1,3}(\\.\\d{1,2})?");

    /** A member as the screen shows it; cut is two decimals, null when the pool has none. */
    public record MemberSummary(long personId, String name, String share, boolean retired, String cut) {
        MemberSummary withCut(String c) {
            return new MemberSummary(personId, name, share, retired, c);
        }
    }

    /** A pool with its members, total share and whether it is balanced. */
    public record PoolSummary(long id, String name, List<MemberSummary> members, String totalShare,
            boolean balanced) {
    }

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final SheetRepository sheetRows;
    private final Audit audit;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
            SheetService sheets, SheetRepository sheetRows, Audit audit) {
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.sheetRows = sheetRows;
        this.audit = audit;
    }

    /** The sheet's pools, in the order they were added, each with its members in the order added. */
    @Transactional
    public List<PoolSummary> list(String sheetId, String user) {
        BigDecimal pot = sheets.load(sheetId, user).getPot();
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheetId);
        Map<Long, Person> byId = people.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<MemberSummary>> byPool = new LinkedHashMap<>();
        for (Pool p : all) {
            byPool.put(p.getId(), new ArrayList<>());
        }
        if (!all.isEmpty()) {
            for (PoolMember m : members.findByPoolIdInOrderByIdAsc(byPool.keySet())) {
                Person person = byId.get(m.getPersonId());
                if (person == null) {
                    continue;
                }
                byPool.get(m.getPoolId()).add(new MemberSummary(person.getId(), person.getName(),
                        m.getShare().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), person.isRetired(), null));
            }
        }
        return all.stream().map(p -> summarise(p, byPool.get(p.getId()), pot)).toList();
    }

    private static PoolSummary summarise(Pool pool, List<MemberSummary> list, BigDecimal pot) {
        BigDecimal total = list.stream().filter(m -> !m.retired()).map(m -> new BigDecimal(m.share()))
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
        boolean balanced = total.compareTo(HUNDRED) == 0;
        List<MemberSummary> members = balanced && pot != null ? withCuts(list, pot) : list;
        return new PoolSummary(pool.getId(), pool.getName(), members, total.toPlainString(), balanced);
    }

    /** The members (in the order added) each with their cut of the pot; the cuts total exactly the pot. */
    private static List<MemberSummary> withCuts(List<MemberSummary> list, BigDecimal pot) {
        BigDecimal[] cuts = new BigDecimal[list.size()];
        BigDecimal sum = BigDecimal.ZERO;
        int largest = -1;
        for (int i = 0; i < list.size(); i++) {
            MemberSummary m = list.get(i);
            BigDecimal share = new BigDecimal(m.share());
            cuts[i] = m.retired() ? BigDecimal.ZERO.setScale(2)
                    : pot.multiply(share).divide(HUNDRED).setScale(2, RoundingMode.HALF_EVEN);
            sum = sum.add(cuts[i]);
            // the largest share among the members cutting, the earliest added on a tie
            if (!m.retired() && (largest < 0 || share.compareTo(new BigDecimal(list.get(largest).share())) > 0)) {
                largest = i;
            }
        }
        if (largest >= 0) {
            cuts[largest] = cuts[largest].add(pot.subtract(sum));
        }
        List<MemberSummary> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            out.add(list.get(i).withCut(cuts[i].setScale(2, RoundingMode.UNNECESSARY).toPlainString()));
        }
        return out;
    }

    /** Add a pool (name trimmed); refused (422) when blank or too long, (409) when the name is taken. */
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
    public void addMember(String sheetId, String user, long poolId, long personId, String share) {
        BigDecimal value = parseShare(share);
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
            members.saveAndFlush(new PoolMember(sheetId, pool.getId(), person.getId(), value));
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person is already in the pool.");
        }
        audit.change("POOL_MEMBER_ADDED", sheetId, user, "pool=" + pool.getName(), "name=" + person.getName(),
                "share=" + value.toPlainString());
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
