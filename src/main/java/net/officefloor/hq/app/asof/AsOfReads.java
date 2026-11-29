package net.officefloor.hq.app.asof;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import net.officefloor.hq.app.rates.RateChain;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A read made by a screen set to an as-of date is answered from the sheet as it stood then. The whole request runs in
 * one transaction in which {@link SheetHistory#show} has put the sheet as it stood then in place of its live rows; every
 * controller and service reads it as it would read the live sheet, and the transaction is then rolled back, so nothing
 * is kept, nothing is audited and no other user sees it (they read the committed rows).
 */
@Component
public class AsOfReads extends OncePerRequestFilter {

    private final SheetHistory history;
    private final TransactionTemplate transactions;
    /** One as-of read of a sheet at a time: each one swaps the same live rows. */
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    private final RateChain rates;

    public AsOfReads(SheetHistory history, PlatformTransactionManager transactionManager, RateChain rates) {
        this.rates = rates;
        this.history = history;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equals(request.getMethod()) || AsOf.of(request).isEmpty() || !AsOf.sheetPath(request).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<LocalDate> asOf = AsOf.of(request);
        Matcher m = AsOf.sheetPath(request);
        if (asOf.isEmpty() || !m.matches()) {
            chain.doFilter(request, response);
            return;
        }
        String sheetId = m.group(1);
        // the sheet and the ancestors whose rates it falls back on are each shown as they stood then; their locks are
        // taken in one order, so two as-of reads never wait on each other in a circle
        // (as of a date on or after the sheet's own today, the sheet is as it is now: its ancestors are left as they are
        // now too, whatever their own today)
        // (an ancestor with no history of its own that already existed when the sheet's record for then was taken is
        // left as it is now: see SheetHistory#keptAsNow)
        List<String> shown = history.isPast(sheetId, asOf.get())
                ? rates.chain(sheetId).stream()
                        .filter(id -> id.equals(sheetId) || !history.keptAsNow(id, sheetId, asOf.get())).toList()
                : List.of(sheetId);
        List<ReentrantLock> held = new ArrayList<>();
        for (String id : new TreeSet<>(shown)) held.add(locks.computeIfAbsent(id, k -> new ReentrantLock()));
        held.forEach(ReentrantLock::lock);
        try {
            transactions.executeWithoutResult(status -> {
                status.setRollbackOnly();
                for (String id : shown) history.show(id, asOf.get());
                try {
                    chain.doFilter(request, response);
                } catch (IOException | ServletException e) {
                    throw new Failed(e);
                }
            });
        } catch (Failed f) {
            if (f.getCause() instanceof IOException io) throw io;
            throw (ServletException) f.getCause();
        } finally {
            for (int i = held.size() - 1; i >= 0; i--) held.get(i).unlock();
        }
    }

    /** Run {@code work} holding the sheet's as-of lock: no other read showing the sheet as of a date swaps its rows
     *  meanwhile (the lock is re-entrant, so this may be called from inside such a read). */
    public <T> T holding(String sheetId, java.util.function.Supplier<T> work) {
        ReentrantLock lock = locks.computeIfAbsent(sheetId, k -> new ReentrantLock());
        lock.lock();
        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    private static final class Failed extends RuntimeException {
        Failed(Exception cause) {
            super(cause);
        }
    }
}
