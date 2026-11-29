package net.officefloor.hq.app.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import net.officefloor.hq.app.asof.AsOfReads;
import net.officefloor.hq.app.asof.SheetHistory;
import net.officefloor.hq.app.people.PersonRepository;
import net.officefloor.hq.app.rates.RateChain;
import net.officefloor.hq.app.sheet.SheetService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * A claim's due as it stood at the end of a day on or before the sheet's today, worked out as the as-of view works it
 * out ({@link AsOfReads}): in a transaction that is rolled back, the sheet (and the ancestors whose rates it falls back
 * on) is put as it stood then, with that date as its today, and the claim's figure is read from it.
 */
@Component
public class SettleAsOf {

    /** The figure the claim stood at then (null: n/a). */
    public record Figure(BigDecimal due) {}

    private final SheetHistory history;
    private final AsOfReads reads;
    private final RateChain rates;
    private final SheetService sheets;
    private final ClaimRepository claims;
    private final PersonRepository people;
    private final ClaimFigures figures;
    private final TransactionTemplate transactions;

    public SettleAsOf(SheetHistory history, AsOfReads reads, RateChain rates, SheetService sheets,
                      ClaimRepository claims, PersonRepository people, ClaimFigures figures,
                      PlatformTransactionManager transactionManager) {
        this.history = history;
        this.reads = reads;
        this.rates = rates;
        this.sheets = sheets;
        this.claims = claims;
        this.people = people;
        this.figures = figures;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** The claim's due at the end of {@code on}. Refused (409, nothing written) when {@code on} is after the sheet's
     *  today, or the claim was not on the sheet then. */
    public Figure dueAt(String sheetId, long claimId, LocalDate on) {
        if (on.isAfter(sheets.today(sheetId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a claim cannot be settled as of a date after today");
        }
        List<String> shown = history.isPast(sheetId, on)
                ? rates.chain(sheetId).stream()
                        .filter(id -> id.equals(sheetId) || !history.keptAsNow(id, sheetId, on)).toList()
                : List.of(sheetId);
        List<String> ordered = new ArrayList<>(new TreeSet<>(shown));
        Optional<Figure> figure = holding(ordered, 0, () -> transactions.execute(status -> {
            status.setRollbackOnly();
            for (String id : shown) history.show(id, on);
            return claims.findByIdAndSheetId(claimId, sheetId)
                    .flatMap(c -> people.findByIdAndSheetId(c.getPersonId(), sheetId)
                            .map(p -> new Figure(figures.figureOf(sheetId, p, c))));
        }));
        return figure.orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "the claim was not on the sheet on " + on));
    }

    /** Run {@code work} holding the as-of locks of {@code ids} from {@code i} on, taken in order. */
    private <T> T holding(List<String> ids, int i, java.util.function.Supplier<T> work) {
        if (i == ids.size()) return work.get();
        return reads.holding(ids.get(i), () -> holding(ids, i + 1, work));
    }
}
