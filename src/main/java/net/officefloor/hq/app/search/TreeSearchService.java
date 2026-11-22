package net.officefloor.hq.app.search;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.officefloor.hq.app.due.DueService;
import net.officefloor.hq.app.person.Person;
import net.officefloor.hq.app.person.PersonService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tree search: every person (retired included) on the sheet and on every other sheet of its tree
 * (its ancestors, its descendants and theirs) whose name or an alias contains the text, case
 * ignored; the sheet's people first in list order, then the other sheets' by sheet id, each
 * sheet's in its list order. Each with their due-total as their sheet shows it (null: n/a).
 */
@Service
public class TreeSearchService {

    public record Found(String sheet, String name, BigDecimal dueTotal) {
    }

    private final PersonService people;
    private final DueService dues;

    public TreeSearchService(PersonService people, DueService dues) {
        this.people = people;
        this.dues = dues;
    }

    @Transactional(readOnly = true)
    public List<Found> search(String sheet, String text) {
        String needle = text.strip().toLowerCase(Locale.ROOT);
        List<String> order = new ArrayList<>();
        order.add(sheet);
        order.addAll(people.tree(sheet).stream().sorted().toList());
        List<Found> found = new ArrayList<>();
        for (String s : order) {
            List<Person> list = people.list(s);
            Map<Long, List<String>> aliases = people.aliases(s);
            Map<Long, BigDecimal> due = null;
            for (Person p : list) {
                if (!matches(p.getName(), needle)
                        && aliases.getOrDefault(p.getId(), List.of()).stream().noneMatch(a -> matches(a, needle))) {
                    continue;
                }
                if (due == null) {
                    due = dues.dues(s).people();
                }
                found.add(new Found(s, p.getName(), due.get(p.getId())));
            }
        }
        return found;
    }

    private static boolean matches(String name, String needle) {
        return name.toLowerCase(Locale.ROOT).contains(needle);
    }
}
