package net.officefloor.hq.app.audit;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.officefloor.hq.app.Audit;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The audit viewer: a sheet's audit lines read back from the audit file (not a second record),
 * newest first, optionally only those about one person.
 */
@RestController
@RequestMapping("/api/sheets/{sheetId}")
@Validated
public class AuditViewController {

    private final Audit audit;

    public AuditViewController(Audit audit) {
        this.audit = audit;
    }

    /**
     * The sheet's audit lines, newest first. With a name, only the lines carrying name=&lt;name&gt; or
     * person=&lt;name&gt;, compared as names are (case and surrounding spaces ignored).
     */
    @GetMapping("/audit")
    public List<String> lines(
            @PathVariable @NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9._-]+") String sheetId,
            @RequestParam(name = "name", defaultValue = "") String name) {
        String wanted = name.trim().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String line : audit.linesOf(sheetId)) {
            if (wanted.isEmpty() || isAbout(line, wanted)) {
                out.add(line);
            }
        }
        Collections.reverse(out);
        return out;
    }

    /** Whether a name= or person= field of the line holds the name. A field's value runs on over
     *  following words that are not fields themselves (key=value), so a name with spaces matches. */
    private static boolean isAbout(String line, String wanted) {
        String[] words = line.split(" ");
        for (int i = 2; i < words.length; i++) {
            String w = words[i];
            String value;
            if (w.startsWith("name=")) {
                value = w.substring(5);
            } else if (w.startsWith("person=")) {
                value = w.substring(7);
            } else {
                continue;
            }
            if (value.trim().toLowerCase(Locale.ROOT).equals(wanted)) {
                return true;
            }
            StringBuilder longer = new StringBuilder(value);
            for (int j = i + 1; j < words.length && !words[j].contains("="); j++) {
                longer.append(' ').append(words[j]);
                if (longer.toString().trim().toLowerCase(Locale.ROOT).equals(wanted)) {
                    return true;
                }
            }
        }
        return false;
    }
}
