package net.officefloor.hq.app.dups;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.officefloor.hq.app.claim.Claim;
import net.officefloor.hq.app.claim.ClaimService;
import net.officefloor.hq.app.claim.ClaimStatus;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's duplicate claims: for each person, date and amount with two or more claims (VOID and
 * DELETED claims left out), the count; people in list order, then by date, then by amount.
 */
@Service
public class DuplicateService {

    public record Duplicate(String name, LocalDate date, BigDecimal amount, int count) {
    }

    private record Key(LocalDate date, BigDecimal amount) {
    }

    private static final Comparator<Key> KEY_ORDER =
            Comparator.comparing(Key::date).thenComparing(Key::amount);

    private final PersonService people;
    private final ClaimService claims;

    public DuplicateService(PersonService people, ClaimService claims) {
        this.people = people;
        this.claims = claims;
    }

    @Transactional(readOnly = true)
    public List<Duplicate> duplicates(String sheet) {
        Map<Long, List<Claim>> byPerson = claims.list(sheet).stream()
                .filter(c -> c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED)
                .collect(Collectors.groupingBy(Claim::getPersonId));
        List<Duplicate> out = new ArrayList<>();
        for (Person p : people.list(sheet)) {
            Map<Key, Integer> counts = new TreeMap<>(KEY_ORDER);
            for (Claim c : byPerson.getOrDefault(p.getId(), List.of())) {
                counts.merge(new Key(c.getDate(), c.getAmount().setScale(2)), 1, Integer::sum);
            }
            counts.forEach((k, n) -> {
                if (n >= 2) {
                    out.add(new Duplicate(p.getName(), k.date(), k.amount(), n));
                }
            });
        }
        return out;
    }
}
