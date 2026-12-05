package net.officefloor.hq.app.pool;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The pools on a sheet and their members. The signed-in name travels in the X-User header. */
@RestController
@RequestMapping("/api/sheets/{sheetId}/pools")
@Validated
public class PoolController {

    /** A pool as the form submits it (trimmed by the server). */
    public record PoolRequest(@NotBlank @Size(max = 1000) String name) {
    }

    /** A member as the pool's row submits it: the person, or the pool (exactly one), and its share percent. */
    public record MemberRequest(Long personId, Long poolId, @NotBlank @Size(max = 50) String share,
            @Size(max = 20) String from, @Size(max = 20) String to) {
    }

    private final PoolService service;
    private final PoolHistoryService withHistory;

    public PoolController(PoolService service, PoolHistoryService withHistory) {
        this.service = service;
        this.withHistory = withHistory;
    }

    @GetMapping
    public List<PoolService.PoolSummary> list(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user) {
        return withHistory.list(sheetId, userOf(user));
    }

    /** A pool as the screen gets it back once added. */
    public record PoolView(long id, String name) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PoolView add(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid PoolRequest request) {
        Pool saved = service.add(sheetId, userOf(user), request.name());
        return new PoolView(saved.getId(), saved.getName());
    }

    @PostMapping("/{poolId}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @PathVariable long poolId,
            @RequestHeader(name = "X-User", defaultValue = "") String user,
            @RequestBody @Valid MemberRequest request) {
        if ((request.personId() == null) == (request.poolId() == null)) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "A member is a person or a pool.");
        }
        if (request.poolId() != null) {
            service.addPoolMember(sheetId, userOf(user), poolId, request.poolId(), request.share(),
                    request.from(), request.to());
        } else {
            service.addMember(sheetId, userOf(user), poolId, request.personId(), request.share(),
                    request.from(), request.to());
        }
    }

    private static String userOf(String user) {
        return user.isBlank() ? "?" : user.trim();
    }
}
