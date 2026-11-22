package net.officefloor.hq.app.columns;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which columns of the people list each user's screen shows, per sheet: every column unless the
 * user switched some off. Only what the screen shows changes; no figure does, and no audit line is
 * written.
 */
@Service
public class UserColumnsService {

    /** The people-list columns a user can switch off. */
    public static final Set<String> COLUMNS = Set.of("claimed", "due-total", "statement-count", "stated-total",
            "statement-date", "overdue-count", "overdue-total", "patrons", "backing", "hold", "retired", "terms",
            "contact", "aliases", "excess");

    private final UserColumnsRepository repository;

    public UserColumnsService(UserColumnsRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<String> hidden(String sheet, String user) {
        return repository.findById(new UserColumns.Key(sheet.strip(), user.strip()))
                .map(c -> split(c.getHidden()))
                .orElse(List.of());
    }

    @Transactional
    public List<String> save(String sheet, String user, List<String> hidden) {
        List<String> kept = hidden.stream().map(String::strip).filter(COLUMNS::contains).distinct().sorted().toList();
        String joined = String.join(",", kept);
        UserColumns.Key key = new UserColumns.Key(sheet.strip(), user.strip());
        UserColumns row = repository.findById(key)
                .orElseGet(() -> new UserColumns(sheet.strip(), user.strip(), joined));
        row.setHidden(joined);
        repository.saveAndFlush(row);
        return kept;
    }

    private static List<String> split(String hidden) {
        return hidden.isBlank() ? List.of() : Arrays.stream(hidden.split(",")).toList();
    }
}
