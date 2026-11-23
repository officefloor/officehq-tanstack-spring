package net.officefloor.hq.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import net.officefloor.hq.app.role.Delegations;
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

    /** Lines that only report figures: never marked as made for a steward. */
    private static final Set<String> FIGURES_ONLY = Set.of("ROLLUP", "TOTALS", "ALERT");

    private final Path file;
    private final Delegations delegations;

    public Audit(@Value("${app.audit.file:.run/audit.log}") String path, Delegations delegations) {
        this.file = Path.of(path);
        this.delegations = delegations;
    }

    /**
     * The record as written: a change made by a user acting as a steward by delegation (on the
     * sheet's today, when the change is made) ends with {@code for=<the steward who delegated>};
     * lines that only report figures do not. The record's form is "EVENT sheet=<id> by=<user> ...".
     */
    private String onBehalf(String entry) {
        String[] parts = entry.split(" ");
        if (parts.length < 3 || FIGURES_ONLY.contains(parts[0]) || !parts[1].startsWith("sheet=")
                || !parts[2].startsWith("by=")) {
            return entry;
        }
        return delegations.actingFor(parts[1].substring(6), parts[2].substring(3))
                .map(steward -> entry + " for=" + steward).orElse(entry);
    }

    /** Append one audit record. Tests assert the exact line(s) in the file. */
    public void record(String entry) {
        write(onBehalf(entry));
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

    /**
     * Append one audit record once the current transaction commits, so a change that is refused or
     * rolled back (by any rule, now or later) writes no record. Outside a transaction it is written
     * at once.
     */
    public void recordOnCommit(String recorded) {
        recordOnCommit(recorded, "");
    }

    /**
     * As {@link #recordOnCommit(String)}, but {@code tail} (free text, such as a comment) is appended
     * after the record's other fields, including any {@code for=}, so it always ends the line.
     */
    public void recordOnCommit(String recorded, String tail) {
        String entry = onBehalf(recorded) + tail;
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

    /** Remove the audit file. */
    public synchronized void clear() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
