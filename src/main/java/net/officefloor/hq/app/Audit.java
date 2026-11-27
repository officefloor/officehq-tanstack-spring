package net.officefloor.hq.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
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

    /**
     * Who a user acts for on a sheet now: the steward who delegated the steward role to them, while
     * the sheet's today is within the delegation; none otherwise.
     */
    public interface ActingFor {
        String actingFor(String sheetId, String user);
    }

    /** Lines that only report figures: they never carry for=. */
    private static final Set<String> FIGURES_ONLY = Set.of("ROLLUP", "TOTALS", "ALERT");

    private final Path file;
    private final ObjectProvider<ActingFor> actingFor;

    public Audit(@Value("${app.audit.file:.run/audit.log}") String path, ObjectProvider<ActingFor> actingFor) {
        this.file = Path.of(path);
        this.actingFor = actingFor;
    }

    /**
     * Append one audit record. Tests assert the exact line(s) in the file. Inside a transaction the
     * record is written only once it commits, so a refused (rolled back) change writes nothing.
     */
    public void record(String entry) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    write(entry);
                }
            });
        } else {
            write(entry);
        }
    }

    /**
     * Record a change to a sheet: the event, then sheet= and by=, then the fields in order, separated
     * by single spaces. Fields are given as name, value pairs. A change by a user acting under a
     * delegated steward role (other than a line that only reports figures) ends with for=<steward>.
     */
    public void change(String event, String sheetId, String by, Object... fields) {
        StringBuilder line = new StringBuilder(event).append(" sheet=").append(sheetId).append(" by=").append(by);
        for (int i = 0; i + 1 < fields.length; i += 2) {
            line.append(' ').append(fields[i]).append('=').append(fields[i + 1]);
        }
        if (!FIGURES_ONLY.contains(event)) {
            ActingFor acting = actingFor.getIfAvailable();
            String steward = acting == null ? null : acting.actingFor(sheetId, by);
            if (steward != null) {
                line.append(" for=").append(steward);
            }
        }
        record(line.toString());
    }

    private synchronized void write(String entry) {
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

    /** Every line the audit file holds now, in the order written (none: the file is not there yet). */
    public synchronized java.util.List<String> lines() {
        try {
            return Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : java.util.List.of();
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
