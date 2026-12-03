package net.officefloor.hq.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.access.AccessService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Audit sink: appends one record per line to a KNOWN FILE (app.audit.file, default .run/audit.log)
 * so tests can assert side-effects by reading that file — the second test-assertion channel
 * alongside the UI. The file path + one-record-per-line format is a stable contract, like
 * data-testid: features may be rewritten as long as they keep emitting the agreed records.
 *
 * Inject this bean into any feature that must record an audit entry. Each write flushes (append +
 * SYNC) so a test reads the record immediately.
 */
@Service
public class Audit {

    /** The lines that only report figures: they never carry for=&lt;steward&gt;. A SNAPSHOT, written
     *  on the day being left as the user changes the sheet's today, does carry it. */
    private static final Set<String> REPORTS = Set.of("ROLLUP", "TOTALS", "ALERT");
    private static final Pattern SHEET_BY = Pattern.compile(" sheet=(\\S+) by=(\\S+)");

    private final Path file;
    private final ObjectProvider<AccessService> access;

    public Audit(@Value("${app.audit.file:.run/audit.log}") String path, ObjectProvider<AccessService> access) {
        this.file = Path.of(path);
        this.access = access;
    }

    /**
     * The entry as it is to be written: a change made by a user acting as a steward through a
     * delegation (the sheet's today inside its range) ends with for=&lt;the steward who delegated&gt;,
     * unless it is a line that only reports figures.
     */
    private String withDelegator(String entry) {
        int space = entry.indexOf(' ');
        if (space < 0 || REPORTS.contains(entry.substring(0, space))) {
            return entry;
        }
        Matcher m = SHEET_BY.matcher(entry);
        if (!m.find()) {
            return entry;
        }
        String delegator = access.getObject().delegatorOf(m.group(1), m.group(2));
        return delegator == null ? entry : entry + " for=" + delegator;
    }

    /** Append one audit record. Tests assert the exact line(s) in the file. */
    public synchronized void record(String entry) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(file, entry + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.SYNC);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Append one audit record once the current transaction commits, so a change that is refused or
     * rolled back (by any rule, at any point) writes nothing. Outside a transaction it is written now.
     */
    public void recordOnCommit(String raw) {
        String entry = withDelegator(raw);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    record(entry);
                }
            });
        } else {
            record(entry);
        }
    }

    /** Every line the file holds now, in the order written; none before the first record. */
    public synchronized List<String> lines() {
        try {
            return Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : List.of();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Remove the audit file. */
    public synchronized void clear() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
