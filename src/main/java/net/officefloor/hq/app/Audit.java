package net.officefloor.hq.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Set;
import net.officefloor.hq.app.access.Delegation;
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

    /** The lines that only report figures: they never carry for=. */
    private static final Set<String> FIGURES_ONLY = Set.of("ROLLUP", "TOTALS", "ALERT");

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
     * Append one audit record once the current transaction commits, so a change that is refused or
     * rolled back writes nothing. Outside a transaction the record is written at once.
     */
    public void recordOnCommit(String change) {
        String entry = change + actingFor(change);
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
     * The " for=<delegator>" a change line ends with when the user making it (by=) acts under a
     * delegation of the steward role in force on the sheet's today; "" otherwise, and always for a
     * line that only reports figures. The line is "EVENT sheet=<id> by=<user> ...".
     */
    private String actingFor(String entry) {
        int space = entry.indexOf(' ');
        if (space < 0 || FIGURES_ONLY.contains(entry.substring(0, space))) {
            return "";
        }
        String sheetTag = " sheet=";
        String byTag = " by=";
        if (!entry.startsWith(sheetTag, space)) {
            return "";
        }
        int by = entry.indexOf(byTag, space + sheetTag.length());
        if (by < 0) {
            return "";
        }
        String sheet = entry.substring(space + sheetTag.length(), by);
        String rest = entry.substring(by + byTag.length());
        int end = rest.indexOf(' ');
        String user = end < 0 ? rest : rest.substring(0, end);
        return delegations.inForce(sheet, user).map(Delegation::getDelegator).map(d -> " for=" + d).orElse("");
    }

    /** Every line the audit file holds now, in file order (empty when there is no file yet). */
    public synchronized List<String> lines() {
        try {
            if (!Files.exists(file)) {
                return List.of();
            }
            return Files.readAllLines(file, StandardCharsets.UTF_8);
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
