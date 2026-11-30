package net.officefloor.hq.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.Delegations;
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

    /** The lines that only report figures (or notify) after a change: never marked for=. */
    private static final Set<String> REPORTS = Set.of("ROLLUP", "TOTALS", "ALERT", "NOTIFY");

    private final Path file;
    private final Delegations delegations;

    public Audit(@Value("${app.audit.file:.run/audit.log}") String path, Delegations delegations) {
        this.file = Path.of(path);
        this.delegations = delegations;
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
     * Record a sheet change: the event, then sheet=&lt;id&gt; and by=&lt;user&gt;, then the fields (each
     * already "key=value"), separated by single spaces. Within a transaction the line is written only
     * once it commits, so a change that is refused or rolled back writes nothing. A change made by a
     * user acting as a steward by delegation (the sheet's today in its range) ends with
     * for=&lt;the steward who delegated&gt;; a line that only reports figures does not.
     */
    public void change(String event, String sheetId, String user, String... fields) {
        StringBuilder line = new StringBuilder(event)
                .append(" sheet=").append(sheetId)
                .append(" by=").append(user.trim());
        for (String field : fields) {
            line.append(' ').append(field);
        }
        if (!REPORTS.contains(event)) {
            String steward = delegations.actingFor(sheetId, user);
            if (steward != null) {
                line.append(" for=").append(steward);
            }
        }
        String entry = line.toString();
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

    /**
     * The records of one sheet exactly as the file holds them, in the order they were written: the
     * lines whose sheet=&lt;id&gt; field is this sheet's. Empty when the file does not exist yet.
     */
    public synchronized List<String> linesOf(String sheetId) {
        if (!Files.exists(file)) {
            return List.of();
        }
        String field = "sheet=" + sheetId;
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<String> mine = new ArrayList<>();
        for (String line : lines) {
            String[] parts = line.split(" ", 3);
            if (parts.length >= 2 && parts[1].equals(field)) {
                mine.add(line);
            }
        }
        return mine;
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
