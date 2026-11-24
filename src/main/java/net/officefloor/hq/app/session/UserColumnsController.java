package net.officefloor.hq.app.session;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The people-list columns the signed-in user has switched off on their screen, saved per user (not
 * per sheet). Every column is shown unless switched off. Only changes what the screen shows; not
 * audited.
 */
@RestController
@Validated
@RequestMapping("/api/session/columns")
public class UserColumnsController {

    /** The columns a user may switch off. */
    public static final String COLUMNS =
            "claimed|due-total|statement-count|stated-total|statement-date|overdue-count|overdue-total"
                    + "|patrons|backing|hold|retired|terms|contact|aliases|excess";

    public record ColumnsView(List<String> hidden) {}

    public record ColumnRequest(@NotNull Boolean shown) {}

    private final UserHiddenColumnRepository repository;

    public UserColumnsController(UserHiddenColumnRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ColumnsView get(@RequestHeader("X-User") @NotBlank @Size(max = 100) String user) {
        return view(user.trim());
    }

    @PutMapping("/{column}")
    @Transactional
    public ColumnsView set(
            @RequestHeader("X-User") @NotBlank @Size(max = 100) String user,
            @PathVariable @Pattern(regexp = COLUMNS) String column,
            @RequestBody @Valid ColumnRequest body) {
        String name = user.trim();
        UserHiddenColumn.Key key = new UserHiddenColumn.Key(name, column);
        if (body.shown()) {
            repository.deleteById(key);
        } else if (!repository.existsById(key)) {
            repository.save(new UserHiddenColumn(key));
        }
        return view(name);
    }

    private ColumnsView view(String user) {
        return new ColumnsView(repository.findByIdUserOrderByIdColumn(user).stream()
                .map(UserHiddenColumn::getColumn)
                .toList());
    }
}
