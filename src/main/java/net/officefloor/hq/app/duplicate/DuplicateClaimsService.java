package net.officefloor.hq.app.duplicate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimRepository;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's duplicate claims: for each person, date and amount with two or more claims (VOID and
 * DELETED claims left out), one line {@code <name> <date> <amount> x<count>}, people in list order,
 * then by date, then by amount. It only reads; it records nothing.
 */
@Service
public class DuplicateClaimsService {

    private record Key(LocalDate date, BigDecimal amount) implements Comparable<Key> {
        @Override
        public int compareTo(Key o) {
            int c = date.compareTo(o.date);
            return c != 0 ? c : amount.compareTo(o.amount);
        }
    }

    private final PersonService people;
    private final ClaimRepository claims;

    public DuplicateClaimsService(PersonService people, ClaimRepository claims) {
        this.people = people;
        this.claims = claims;
    }

    @Transactional(readOnly = true)
    public List<String> list(String sheetId) {
        List<Person> persons = people.list(sheetId);
        Map<Long, Map<Key, Integer>> counts = new java.util.HashMap<>();
        for (Claim c : claims.findBySheetIdOrderByListedDescIdDesc(sheetId)) {
            if (c.getStatus() == ClaimStatus.VOID || c.getStatus() == ClaimStatus.DELETED) continue;
            if (c.getAmount() == null || c.getDate() == null) continue;
            Key key = new Key(c.getDate(), c.getAmount().setScale(2, RoundingMode.HALF_UP));
            counts.computeIfAbsent(c.getPersonId(), k -> new TreeMap<>()).merge(key, 1, Integer::sum);
        }
        List<String> lines = new ArrayList<>();
        for (Person p : persons) {
            Map<Key, Integer> byKey = counts.get(p.getId());
            if (byKey == null) continue;
            byKey.forEach((k, n) -> {
                if (n >= 2) lines.add(p.getName() + " " + k.date() + " " + k.amount().toPlainString() + " x" + n);
            });
        }
        return lines;
    }
}
