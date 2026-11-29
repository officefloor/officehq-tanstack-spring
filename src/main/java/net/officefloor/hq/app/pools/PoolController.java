package net.officefloor.hq.app.pools;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import net.officefloor.hq.app.session.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The sheet's pools: added from the screen by name, and members added to each from its row. */
@RestController
@RequestMapping("/api/sheets/{sheet}/pools")
public class PoolController {

    public record PoolForm(@Size(max = 200) String name) {}

    /** A member to add: a person by id, or (memberPool) another pool by name — exactly one of the two — with optional
     *  from- and to-dates (blank: unbounded on that side). */
    public record MemberForm(@NotNull @Size(max = 200) String pool, Long personId, @Size(max = 200) String memberPool,
                             @NotNull @Pattern(regexp = "\\s*\\d{1,3}(\\.\\d{1,2})?\\s*") String share,
                             @Size(max = 20) String from, @Size(max = 20) String to) {
        BigDecimal shareValue() { return new BigDecimal(share.trim()).setScale(2, RoundingMode.UNNECESSARY); }
    }

    private static final String ID = "[A-Za-z0-9._-]{1,200}";

    private final PoolService service;
    private final CutHistory history;

    public PoolController(PoolService service, CutHistory history) {
        this.service = service;
        this.history = history;
    }

    @GetMapping
    public List<PoolService.PoolView> list(@PathVariable @Pattern(regexp = ID) String sheet, HttpSession session) {
        CurrentUser.require(session);
        return history.list(sheet);
    }

    @PostMapping
    public List<PoolService.PoolView> add(@PathVariable @Pattern(regexp = ID) String sheet,
                                          @Valid @RequestBody PoolForm body, HttpSession session) {
        service.add(sheet, CurrentUser.require(session), body.name());
        return history.list(sheet);
    }

    @PostMapping("/members")
    public List<PoolService.PoolView> addMember(@PathVariable @Pattern(regexp = ID) String sheet,
                                                @Valid @RequestBody MemberForm body, HttpSession session) {
        String user = CurrentUser.require(session);
        if ((body.personId() == null) == (body.memberPool() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choose a person or a pool");
        }
        if (body.personId() != null) service.addMember(sheet, user, body.pool(), body.personId(), body.shareValue(),
                body.from(), body.to());
        else service.addPoolMember(sheet, user, body.pool(), body.memberPool(), body.shareValue(),
                body.from(), body.to());
        return history.list(sheet);
    }

    /** An add that raced another to the same pool or member: refused, nothing written. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Void> refused(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
