package net.officefloor.hq.app.session;

import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which people-list columns each user's screen shows, saved per user (not per sheet). Display only: no audit record. */
@Service
public class UserColumnsService {

    /** The columns a user can switch off. */
    public static final Set<String> COLUMNS = Set.of("claimed", "due-total", "excess", "statement-count", "stated-total",
            "statement-date", "overdue-count", "overdue-total", "patrons", "backing", "hold", "retired", "terms",
            "contact", "aliases");

    private final UserHiddenColumnRepository repository;

    public UserColumnsService(UserHiddenColumnRepository repository) {
        this.repository = repository;
    }

    /** The columns the user has switched off; none unless they chose some. */
    @Transactional(readOnly = true)
    public List<String> hidden(String user) {
        if (user == null) return List.of();
        return repository.findByUserOrderByColumn(user).stream().map(UserHiddenColumn::getColumn).toList();
    }

    /** Switch one column on or off for the user. */
    @Transactional
    public void set(String user, String column, boolean shown) {
        UserHiddenColumn.Key key = new UserHiddenColumn.Key(user, column);
        if (shown) {
            repository.deleteById(key);
        } else if (!repository.existsById(key)) {
            repository.save(new UserHiddenColumn(user, column));
        }
    }
}
