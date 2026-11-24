package net.officefloor.hq.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.officefloor.hq.app.role.Delegations;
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

    /** Lines that only report figures a change moved: they never name a delegating steward. */
    private static final java.util.Set<String> REPORTS = java.util.Set.of("ROLLUP", "TOTALS", "ALERT", "SNAPSHOT");

    private final Path file;
    private final ObjectProvider<Delegations> delegations;

    public Audit(@Value("${app.audit.file:.run/audit.log}") String path, ObjectProvider<Delegations> delegations) {
        this.file = Path.of(path);
        this.delegations = delegations;
    }

    /** The record with {@code for=<steward>} appended when it is a change (not a report of figures)
     *  made by a user acting as a steward through a delegation in force on the sheet's today. */
    private String withDelegator(String entry) {
        String[] fields = entry.split(" ");
        if (fields.length == 0 || REPORTS.contains(fields[0])) {
            return entry;
        }
        String sheet = field(fields, "sheet=");
        String by = field(fields, "by=");
        Delegations d = delegations.getIfAvailable();
        if (sheet == null || by == null || d == null) {
            return entry;
        }
        return d.delegatorOf(sheet, by).map(steward -> entry + " for=" + steward).orElse(entry);
    }

    private static String field(String[] fields, String prefix) {
        for (int i = 1; i < fields.length; i++) {
            if (fields[i].startsWith(prefix)) {
                return fields[i].substring(prefix.length());
            }
        }
        return null;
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
     * Append one audit record for a change, once the change is committed. Inside a transaction the
     * record is written only after a successful commit, so a change that is refused or rolled back
     * (by any rule, including one checked at commit) writes nothing. Outside a transaction it is
     * written at once.
     */
    public void recordChange(String change) {
        String entry = withDelegator(change);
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

    /** Remove the audit file. */
    public synchronized void clear() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
