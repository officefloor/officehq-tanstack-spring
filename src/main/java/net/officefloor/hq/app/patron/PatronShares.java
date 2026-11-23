package net.officefloor.hq.app.patron;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Each patron's share of a person's 100.00: split equally among the person's patrons in the order
 * they were named, each share rounded half to even to two decimals, with the remainder (100.00 minus
 * the shares added up) given to the first-named patron.
 */
public final class PatronShares {

    public static final BigDecimal WHOLE = new BigDecimal("100.00");

    private PatronShares() {
    }

    /** The share of every given link, by link id. */
    public static Map<Long, BigDecimal> of(List<Patron> links) {
        Map<Long, List<Patron>> byPerson = new LinkedHashMap<>();
        for (Patron link : links) {
            byPerson.computeIfAbsent(link.getPersonId(), k -> new ArrayList<>()).add(link);
        }
        Map<Long, BigDecimal> shares = new HashMap<>();
        for (List<Patron> named : byPerson.values()) {
            named.sort(Comparator.comparing(Patron::getId));
            BigDecimal each = WHOLE.divide(BigDecimal.valueOf(named.size()), 2, RoundingMode.HALF_EVEN);
            BigDecimal remainder = WHOLE.subtract(each.multiply(BigDecimal.valueOf(named.size())));
            for (int i = 0; i < named.size(); i++) {
                shares.put(named.get(i).getId(), i == 0 ? each.add(remainder) : each);
            }
        }
        return shares;
    }
}
