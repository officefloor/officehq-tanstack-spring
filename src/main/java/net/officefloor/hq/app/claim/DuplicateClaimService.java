package net.officefloor.hq.app.claim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The duplicate claims of a sheet: for each person, date and amount with two or more claims (VOID
 * and DELETED claims left out), how many there are — people in list order, then by date, then by
 * amount.
 */
@Service
public class DuplicateClaimService {

    /** A duplicate: the person's name, the date, the amount and how many claims share them. */
    public record Duplicate(String name, LocalDate date, BigDecimal amount, int count) {
    }

    private record Key(LocalDate date, BigDecimal amount) {
    }

    private static final Comparator<Key> ORDER =
            Comparator.comparing(Key::date).thenComparing(Key::amount);

    private final ClaimRepository claims;
    private final PersonRepository people;

    public DuplicateClaimService(ClaimRepository claims, PersonRepository people) {
        this.claims = claims;
        this.people = people;
    }

    @Transactional(readOnly = true)
    public List<Duplicate> duplicates(String sheetId) {
        Map<Long, Map<Key, Integer>> counts = new HashMap<>();
        for (Claim claim : claims.findBySheetIdOrderByIdDesc(sheetId)) {
            if (claim.getStatus() == ClaimStatus.VOID || claim.getStatus() == ClaimStatus.DELETED
                    || claim.getAmount() == null || claim.getDate() == null) {
                continue;
            }
            Key key = new Key(claim.getDate(), claim.getAmount().setScale(2, RoundingMode.HALF_UP));
            counts.computeIfAbsent(claim.getPersonId(), p -> new TreeMap<>(ORDER)).merge(key, 1, Integer::sum);
        }
        List<Duplicate> found = new ArrayList<>();
        for (Person person : people.findBySheetIdOrderByListPositionAscIdAsc(sheetId)) {
            Map<Key, Integer> mine = counts.get(person.getId());
            if (mine == null) {
                continue;
            }
            mine.forEach((key, n) -> {
                if (n >= 2) {
                    found.add(new Duplicate(person.getName(), key.date(), key.amount(), n));
                }
            });
        }
        return found;
    }
}
