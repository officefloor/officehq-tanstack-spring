package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The sheet's duplicate claims: for each person, date and amount with two or more claims (VOID and
 * DELETED claims left out), one line {@code <name> <date> <amount> x<count>}; people in list order,
 * then by date, then by amount. It writes nothing.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
public class DuplicateClaimsController {

    private record Key(LocalDate date, BigDecimal amount) {}

    private static final Comparator<Key> KEY_ORDER =
            Comparator.comparing(Key::date).thenComparing(Key::amount);

    private final PersonRepository people;
    private final ClaimRepository claims;

    public DuplicateClaimsController(PersonRepository people, ClaimRepository claims) {
        this.people = people;
        this.claims = claims;
    }

    @GetMapping("/duplicates")
    @Transactional(readOnly = true)
    public List<String> duplicates(@PathVariable String sheetId) {
        String sheet = sheetId.trim();
        Map<Long, Map<Key, Integer>> counts = new HashMap<>();
        for (Claim c : claims.findBySheetIdOrderByListSeqDescIdDesc(sheet)) {
            if (c.getStatus() == ClaimStatus.VOID || c.getStatus() == ClaimStatus.DELETED) {
                continue;
            }
            Key key = new Key(c.getDate(), c.getAmount().setScale(2, java.math.RoundingMode.HALF_UP));
            counts.computeIfAbsent(c.getPersonId(), p -> new TreeMap<>(KEY_ORDER)).merge(key, 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheet)) {
            Map<Key, Integer> byKey = counts.get(p.getId());
            if (byKey == null) {
                continue;
            }
            byKey.forEach((k, n) -> {
                if (n >= 2) {
                    out.add(p.getName() + " " + k.date() + " " + k.amount().toPlainString() + " x" + n);
                }
            });
        }
        return out;
    }
}
