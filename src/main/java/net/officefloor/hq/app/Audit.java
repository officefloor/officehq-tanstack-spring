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
    private static final java.util.Set<String> REPORTS = java.util.Set.of("ROLLUP", "TOTALS", "ALERT");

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

    /**
     * The audit lines of a sheet exactly as the file holds them, newest first. With a name, only
     * the lines about that person: those carrying {@code name=<the name>} or {@code person=<the name>},
     * compared as names are compared (case and surrounding spaces ignored). Blank name: every line.
     */
    public synchronized java.util.List<String> linesFor(String sheetId, String name) {
        if (!Files.exists(file)) {
            return java.util.List.of();
        }
        java.util.List<String> all;
        try {
            all = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String sheetField = "sheet=" + sheetId;
        String wanted = name == null ? "" : name.strip().toLowerCase(java.util.Locale.ROOT);
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            String line = all.get(i);
            String[] fields = line.split(" ");
            if (!java.util.Arrays.asList(fields).contains(sheetField)) {
                continue;
            }
            if (!wanted.isEmpty() && !namesPerson(fields, wanted)) {
                continue;
            }
            out.add(line);
        }
        return out;
    }

    /**
     * The audit lines of a sheet about one claim, exactly as the file holds them, newest first. With
     * a number: the lines carrying {@code number=<the number>}. Without: the lines carrying no number
     * that name the person ({@code person=}, compared as names are), {@code amount=} and
     * {@code date=} together.
     */
    public synchronized java.util.List<String> linesForClaim(String sheetId, String number, String person,
            String amount, String date) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String wanted = person == null ? "" : person.strip().toLowerCase(java.util.Locale.ROOT);
        for (String line : linesFor(sheetId, "")) {
            String[] fields = line.split(" ");
            java.util.List<String> list = java.util.Arrays.asList(fields);
            if (number != null && !number.isBlank()) {
                if (list.contains("number=" + number)) {
                    out.add(line);
                }
            } else if (field(fields, "number=") == null && list.contains("amount=" + amount)
                    && list.contains("date=" + date) && namesPersonField(fields, wanted)) {
                out.add(line);
            }
        }
        return out;
    }

    /** Whether a record carries {@code person=} with the given (normalised) name. */
    private static boolean namesPersonField(String[] fields, String wanted) {
        for (int i = 1; i < fields.length; i++) {
            if (!fields[i].startsWith("person=")) {
                continue;
            }
            StringBuilder value = new StringBuilder(fields[i].substring("person=".length()));
            for (int j = i + 1; j < fields.length && !fields[j].contains("="); j++) {
                value.append(' ').append(fields[j]);
            }
            if (value.toString().strip().toLowerCase(java.util.Locale.ROOT).equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The lines about a person on the sheet they were transferred from, exactly as the file holds
     * them, newest first: that sheet's lines naming them, up to and including the line recording
     * their transfer to {@code toSheetId} (lines on that sheet after it are about someone else).
     */
    public synchronized java.util.List<String> linesBeforeTransfer(String fromSheetId, String toSheetId, String name) {
        String wanted = name == null ? "" : name.strip().toLowerCase(java.util.Locale.ROOT);
        if (wanted.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<String> lines = linesFor(fromSheetId, name);
        String event = "PERSON_TRANSFERRED";
        String to = "to=" + toSheetId;
        for (int i = 0; i < lines.size(); i++) {
            String[] fields = lines.get(i).split(" ");
            if (fields[0].equals(event) && java.util.Arrays.asList(fields).contains(to)) {
                return lines.subList(i, lines.size());
            }
        }
        return lines;
    }

    /** Whether a record carries {@code name=} or {@code person=} with the given (normalised) name.
     *  A name may hold spaces: its value runs until the next {@code key=} field. */
    private static boolean namesPerson(String[] fields, String wanted) {
        for (int i = 1; i < fields.length; i++) {
            String prefix = fields[i].startsWith("name=") ? "name=" : fields[i].startsWith("person=") ? "person=" : null;
            if (prefix == null) {
                continue;
            }
            StringBuilder value = new StringBuilder(fields[i].substring(prefix.length()));
            for (int j = i + 1; j < fields.length && !fields[j].contains("="); j++) {
                value.append(' ').append(fields[j]);
            }
            if (value.toString().strip().toLowerCase(java.util.Locale.ROOT).equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The sheet's activity: for every user and every event in the sheet's audit lines, one line
     * {@code <user> <EVENT> <count>}, sorted by user then event. A line naming no user is not counted.
     */
    public synchronized java.util.List<String> activityFor(String sheetId) {
        java.util.TreeMap<String, java.util.TreeMap<String, Integer>> counts = new java.util.TreeMap<>();
        for (String line : linesFor(sheetId, "")) {
            String[] fields = line.split(" ");
            String by = field(fields, "by=");
            if (fields.length == 0 || fields[0].isEmpty() || by == null || by.isEmpty()) {
                continue;
            }
            counts.computeIfAbsent(by, u -> new java.util.TreeMap<>()).merge(fields[0], 1, Integer::sum);
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        counts.forEach((user, events) -> events.forEach((event, n) -> out.add(user + " " + event + " " + n)));
        return out;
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
