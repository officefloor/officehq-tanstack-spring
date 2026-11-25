package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import net.officefloor.hq.app.role.RoleService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's pools: list them, add one, and add a member to one. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/pools")
public class PoolController {

    public record PoolForm(@NotBlank @Size(max = 100) String name, @NotBlank @Size(max = 100) String user) {}

    /**
     * A member as its pool's row submits it: a person, or another pool by name, and a share, two
     * decimals, above 0.00 and at most 100.00, and optionally the membership's from- and to-dates.
     */
    public record MemberForm(Long personId, @Size(max = 100) String poolName,
                             @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("100.00")
                             @Digits(integer = 3, fraction = 2) BigDecimal share,
                             LocalDate from, LocalDate to,
                             @NotBlank @Size(max = 100) String user) {}

    /** A member as shown, a person or (with {@code poolName}) a pool; {@code cut} is their cut of the pot (null: none). */
    public record MemberView(Long personId, String poolName, String name, String share, boolean retired, String cut,
                             LocalDate from, LocalDate to, boolean inForce) {}

    /** A pool as shown; {@code crew}: a crew's pool, whose members are the crew's. */
    public record PoolView(Long id, String name, List<MemberView> members, String totalShare, boolean balanced,
                           boolean crew) {
        static PoolView of(PoolService.PoolLine p) {
            return new PoolView(p.id(), p.name(),
                    p.members().stream().map(m -> new MemberView(m.personId(),
                            m.poolId() == null ? null : m.name(), m.name(),
                            m.share().toPlainString(), m.retired(),
                            m.cut() == null ? null : m.cut().toPlainString(),
                            m.from(), m.to(), m.inForce())).toList(),
                    p.total().toPlainString(), p.balanced(), p.crew());
        }
    }

    private final PoolService service;
    private final RoleService roles;

    public PoolController(PoolService service, RoleService roles) {
        this.service = service;
        this.roles = roles;
    }

    @GetMapping
    public List<PoolView> list(@PathVariable String sheetId) {
        return service.list(sheetId).stream().map(PoolView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PoolView add(@PathVariable String sheetId, @Valid @RequestBody PoolForm form) {
        roles.requireEditor(sheetId, form.user());
        return PoolView.of(service.add(sheetId, form.user(), form.name()));
    }

    @PostMapping("/{pool}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public PoolView addMember(@PathVariable String sheetId, @PathVariable String pool, @Valid @RequestBody MemberForm form) {
        roles.requireEditor(sheetId, form.user());
        boolean isPool = form.poolName() != null && !form.poolName().isBlank();
        if (isPool == (form.personId() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a person or a pool");
        }
        return PoolView.of(isPool
                ? service.addPoolMember(sheetId, form.user(), pool, form.poolName(), form.share(), form.from(), form.to())
                : service.addMember(sheetId, form.user(), pool, form.personId(), form.share(), form.from(), form.to()));
    }

    /** The same pool or member added twice at once by two users: the second is refused like any repeat. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public void alreadyAdded() {}
}
