package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sheet's duplicate claims: for each person, date and amount with two or more claims (VOID and
 * DELETED claims left out), one line "<name> <date> <amount> x<count>", people in list order, then by
 * date, then by amount.
 */
@Service
public class DuplicateClaimService {

    private record Key(LocalDate date, BigDecimal amount) {
    }

    private static final Comparator<Key> ORDER = Comparator.comparing(Key::date).thenComparing(Key::amount);

    private final ClaimRepository claims;
    private final PersonRepository people;

    public DuplicateClaimService(ClaimRepository claims, PersonRepository people) {
        this.claims = claims;
        this.people = people;
    }

    @Transactional(readOnly = true)
    public List<String> lines(String sheetId) {
        Map<Long, Map<Key, Long>> byPerson = claims.findBySheetIdOrderByIdDesc(sheetId).stream()
                .filter(c -> c.getStatus() != ClaimStatus.VOID && c.getStatus() != ClaimStatus.DELETED)
                .collect(Collectors.groupingBy(Claim::getPersonId, Collectors.groupingBy(
                        c -> new Key(c.getDate(), c.getAmount().setScale(2, RoundingMode.HALF_UP)),
                        () -> new TreeMap<>(ORDER), Collectors.counting())));
        List<String> out = new ArrayList<>();
        for (Person p : people.findBySheetIdOrderByPositionAscIdAsc(sheetId)) {
            Map<Key, Long> counts = byPerson.getOrDefault(p.getId(), Map.of());
            counts.forEach((k, n) -> {
                if (n >= 2) {
                    out.add(p.getName() + " " + k.date() + " " + k.amount().toPlainString() + " x" + n);
                }
            });
        }
        return out;
    }
}
