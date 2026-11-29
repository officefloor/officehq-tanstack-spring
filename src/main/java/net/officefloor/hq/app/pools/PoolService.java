package net.officefloor.hq.app.pools;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.officefloor.hq.app.people.Person;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.settings.Setting;
import net.officefloor.hq.app.settings.SettingService;
import java.math.RoundingMode;
import java.util.Optional;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sheet's pools and their members. A pool's total share counts each member's share, except a retired member's
 * (one with a retirement date set, whatever the date), which counts as 0.00; the pool is balanced when the total is
 * exactly 100.00. Each member of a balanced pool cuts the sheet's pot by share (see {@link #cuts}); an unbalanced
 * pool, or a sheet with no pot, shows no cut.
 */
@Service
public class PoolService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    /** A member's cut of the pot (null: none — the pool is unbalanced or the sheet has no pot). */
    public record MemberView(long personId, String name, String share, boolean retired, String cut) {}

    public record PoolView(long id, String name, List<MemberView> members, String totalShare, boolean balanced) {}

    private final PoolRepository pools;
    private final PoolMemberRepository members;
    private final PersonRepository people;
    private final SheetService sheets;
    private final ApplicationEventPublisher events;
    private final SettingService settings;

    public PoolService(PoolRepository pools, PoolMemberRepository members, PersonRepository people,
                       SheetService sheets, ApplicationEventPublisher events, SettingService settings) {
        this.settings = settings;
        this.pools = pools;
        this.members = members;
        this.people = people;
        this.sheets = sheets;
        this.events = events;
    }

    /** The sheet's pools, in the order they were added, each with its members in the order they were added. */
    @Transactional(readOnly = true)
    public List<PoolView> list(String sheetId) {
        List<Pool> all = pools.findBySheetIdOrderByIdAsc(sheetId);
        if (all.isEmpty()) return List.of();
        Map<Long, Person> byId = people.findBySheetIdOrderByIdAsc(sheetId).stream()
                .collect(Collectors.toMap(Person::getId, Function.identity()));
        Map<Long, List<PoolMember>> byPool = new LinkedHashMap<>();
        for (PoolMember m : members.findByPoolIdInOrderByIdAsc(all.stream().map(Pool::getId).toList())) {
            byPool.computeIfAbsent(m.getPoolId(), k -> new ArrayList<>()).add(m);
        }
        Optional<BigDecimal> pot = settings.value(sheetId, Setting.POT).filter(v -> !v.isBlank()).map(BigDecimal::new);
        List<PoolView> out = new ArrayList<>();
        for (Pool p : all) {
            BigDecimal total = BigDecimal.ZERO.setScale(2);
            List<PoolMember> listed = new ArrayList<>();
            List<Person> persons = new ArrayList<>();
            for (PoolMember m : byPool.getOrDefault(p.getId(), List.of())) {
                Person person = byId.get(m.getPersonId());
                if (person == null) continue;
                listed.add(m);
                persons.add(person);
                if (person.getRetiredFrom() == null) total = total.add(m.getShare());
            }
            boolean balanced = total.compareTo(HUNDRED) == 0;
            List<BigDecimal> cuts = balanced && pot.isPresent() ? cuts(pot.get(), listed, persons) : null;
            List<MemberView> views = new ArrayList<>();
            for (int i = 0; i < listed.size(); i++) {
                Person person = persons.get(i);
                views.add(new MemberView(person.getId(), person.getName(), listed.get(i).getShare().setScale(2).toPlainString(),
                        person.getRetiredFrom() != null, cuts == null ? null : cuts.get(i).toPlainString()));
            }
            out.add(new PoolView(p.getId(), p.getName(), views, total.toPlainString(), balanced));
        }
        return out;
    }

    /** Each member's cut of the pot, in the order given (the order added): the pot times their share divided by 100,
     *  rounded half to even to two decimals (a retired member's: 0.00); the remainder — the pot less the cuts added
     *  up — goes to the member with the largest share, the earliest added on a tie, so the cuts total the pot. */
    private static List<BigDecimal> cuts(BigDecimal pot, List<PoolMember> listed, List<Person> persons) {
        List<BigDecimal> cuts = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO.setScale(2);
        int largest = -1;
        for (int i = 0; i < listed.size(); i++) {
            BigDecimal cut = BigDecimal.ZERO.setScale(2);
            if (persons.get(i).getRetiredFrom() == null) {
                BigDecimal share = listed.get(i).getShare();
                cut = pot.multiply(share).divide(HUNDRED, 2, RoundingMode.HALF_EVEN);
                if (largest < 0 || share.compareTo(listed.get(largest).getShare()) > 0) largest = i;
            }
            cuts.add(cut);
            sum = sum.add(cut);
        }
        if (largest >= 0) cuts.set(largest, cuts.get(largest).add(pot.setScale(2).subtract(sum)));
        return cuts;
    }

    /** Add a pool (name trimmed); refused (400, nothing written) when blank, (409) when the sheet already has it. */
    @Transactional
    public Pool add(String sheetId, String user, String name) {
        String text = name == null ? "" : name.trim();
        if (text.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a pool's name cannot be blank");
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        if (pools.existsBySheetIdAndName(sheetId, text)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the sheet already has a pool by that name");
        }
        Pool saved = pools.saveAndFlush(new Pool(sheetId, text));
        events.publishEvent(PoolChanged.added(user, saved));
        return saved;
    }

    /** Add a person on the sheet to a pool with a share (more than 0.00, at most 100.00); refused (400/404/409,
     *  nothing written) when the share is out of range, the pool or person is not on the sheet, or the person is
     *  already in the pool. */
    @Transactional
    public void addMember(String sheetId, String user, String poolName, long personId, BigDecimal share) {
        if (share.signum() <= 0 || share.compareTo(HUNDRED) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a share is more than 0.00 and at most 100.00");
        }
        sheets.load(sheetId, user);
        sheets.lock(sheetId);
        Pool pool = pools.findBySheetIdAndName(sheetId, poolName)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such pool"));
        Person person = people.findById(personId).filter(p -> p.getSheetId().equals(sheetId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such person"));
        if (members.existsByPoolIdAndPersonId(pool.getId(), personId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the person is already in the pool");
        }
        members.saveAndFlush(new PoolMember(pool.getId(), personId, share));
        events.publishEvent(PoolChanged.memberAdded(user, pool, person.getName(), share));
    }
}
