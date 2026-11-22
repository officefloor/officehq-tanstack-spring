package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sheets/{sheet}/pools")
@Validated
public class PoolController {

    /** Who adds the pool, and its name. */
    public record PoolRequest(@NotBlank @Size(max = 100) String user, @Size(max = 100) String name) {
    }

    /**
     * Who adds the member, the person or the member pool's name, the share percent, and the optional
     * from-date and to-date of the membership.
     */
    public record PoolMemberRequest(@NotBlank @Size(max = 100) String user, Long personId,
            @Size(max = 100) String memberPool, @Size(max = 20) String share, LocalDate from, LocalDate to) {
    }

    private final PoolService service;
    private final net.officefloor.hq.app.rollup.RollupService rollup;

    public PoolController(PoolService service, net.officefloor.hq.app.rollup.RollupService rollup) {
        this.service = service;
        this.rollup = rollup;
    }

    /** The sheet's pools with their members, total share and whether balanced. */
    @GetMapping
    public List<PoolService.PoolView> list(@PathVariable @NotBlank @Size(max = 100) String sheet) {
        return service.list(sheet);
    }

    /** Adds a pool; the pools as they now stand are returned. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<PoolService.PoolView> add(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @RequestBody @Valid PoolRequest request) {
        rollup.change(sheet, request.user(), () -> {
            service.add(sheet, request.user(), request.name());
            return null;
        });
        return service.list(sheet);
    }

    /** Adds a member to a pool; the pools as they now stand are returned. */
    @PostMapping("/{pool}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public List<PoolService.PoolView> addMember(@PathVariable @NotBlank @Size(max = 100) String sheet,
            @PathVariable @NotBlank @Size(max = 100) String pool, @RequestBody @Valid PoolMemberRequest request) {
        rollup.change(sheet, request.user(), () -> {
            service.addMember(sheet, request.user(), pool, request.personId(), request.memberPool(),
                    request.share(), request.from(), request.to());
            return null;
        });
        return service.list(sheet);
    }
}
