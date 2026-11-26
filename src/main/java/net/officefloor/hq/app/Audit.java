package net.officefloor.hq.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.officefloor.hq.app.asof.AsOfContext;
import net.officefloor.hq.app.role.RoleService;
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

    /** Lines that only report figures: they never carry who a delegated steward acts for. */
    private static final Set<String> FIGURES_ONLY = Set.of("ROLLUP", "TOTALS", "ALERT");

    private static final Pattern HEAD = Pattern.compile("^(\\S+) sheet=(\\S+) by=(\\S+)");

    private final Path file;
    private final ObjectProvider<RoleService> roles;

    public Audit(@Value("${app.audit.file:.run/audit.log}") String path, ObjectProvider<RoleService> roles) {
        this.file = Path.of(path);
        this.roles = roles;
    }

    /**
     * The line, ending with {@code for=<steward>} when its user acts today as a steward by a
     * delegation (lines that only report figures excepted).
     */
    private String withDelegator(String entry) {
        Matcher m = HEAD.matcher(entry);
        if (!m.find() || FIGURES_ONLY.contains(m.group(1))) {
            return entry;
        }
        RoleService service = roles.getIfAvailable();
        String delegator = service == null ? null : service.delegatorOf(m.group(2), m.group(3));
        return delegator == null ? entry : entry + " for=" + delegator;
    }

    /** Append one audit record. Tests assert the exact line(s) in the file. */
    public synchronized void record(String entry) {
        if (AsOfContext.active()) {
            return;
        }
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
    public void recordOnCommit(String line) {
        if (AsOfContext.active()) {
            return;   // reading the sheet as of a date changes nothing, the audit file included
        }
        String entry = withDelegator(line);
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

    /** A {@code name=} or {@code person=} field; its value runs to the next field or the line's end. */
    private static final Pattern PERSON_FIELD =
            Pattern.compile(" (?:name|person)=(.*?)(?= [A-Za-z][\\w-]*=|$)");

    /**
     * The sheet's lines exactly as the file holds them, newest first. With a non-blank person name,
     * only the lines carrying {@code name=} or {@code person=} that name (case and surrounding spaces
     * ignored). Reading writes nothing.
     */
    public synchronized List<String> read(String sheetId, String person) {
        List<String> all;
        try {
            all = Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : List.of();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String wanted = person == null ? "" : person.strip().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String line : all) {
            Matcher head = HEAD.matcher(line);
            if (!head.find() || !head.group(2).equals(sheetId)) {
                continue;
            }
            if (!wanted.isEmpty() && !isAbout(line.substring(head.end()), wanted)) {
                continue;
            }
            out.add(line);
        }
        Collections.reverse(out);
        return out;
    }

    private static boolean isAbout(String fields, String wanted) {
        Matcher m = PERSON_FIELD.matcher(fields);
        while (m.find()) {
            if (m.group(1).strip().toLowerCase(Locale.ROOT).equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    /** One {@code key=value} field; its value runs to the next field or the line's end. */
    private static final Pattern FIELD = Pattern.compile(" ([A-Za-z][\\w-]*)=(.*?)(?= [A-Za-z][\\w-]*=|$)");

    /** The fields after the line's head, each key with its first value. */
    private static java.util.Map<String, String> fields(String rest) {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        Matcher m = FIELD.matcher(rest);
        while (m.find()) {
            out.putIfAbsent(m.group(1), m.group(2).strip());
        }
        return out;
    }

    /**
     * A claim's timeline: the sheet's lines about it exactly as the file holds them, newest first.
     * The lines carrying {@code number=<it>} (with a number), and the lines carrying no number
     * that name its person, amount and date together. Reading writes nothing.
     */
    public synchronized List<String> claimTimeline(String sheetId, String number, String person,
            String amount, String date) {
        List<String> out = new ArrayList<>();
        for (String line : read(sheetId, null)) {
            Matcher head = HEAD.matcher(line);
            if (!head.find()) {
                continue;
            }
            java.util.Map<String, String> f = fields(line.substring(head.end()));
            // A claim takes its number when settled: before then its lines carry none, so those
            // naming its person, amount and date together are about it too.
            boolean about = number != null && !number.isBlank() && number.equals(f.get("number"))
                    || !f.containsKey("number")
                            && person.strip().equals(f.get("person"))
                            && amount.equals(f.get("amount"))
                            && date.equals(f.get("date"));
            if (about) {
                out.add(line);
            }
        }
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
