package net.officefloor.hq.app.person;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Pattern;

/**
 * A person's grade: a code of one to three capital letters. Every sheet has the built-in grades
 * A, B and C; a sheet may add more (see the grade package). A grade is interned, so two grades of
 * the same code are the same object and may be compared with {@code ==}.
 */
public final class Grade implements Comparable<Grade> {

    private static final Pattern CODE = Pattern.compile("[A-Z]{1,3}");
    private static final ConcurrentMap<String, Grade> ALL = new ConcurrentHashMap<>();

    public static final Grade A = valueOf("A");
    public static final Grade B = valueOf("B");
    public static final Grade C = valueOf("C");

    private static final List<Grade> BUILT_IN = List.of(A, B, C);

    private final String code;

    private Grade(String code) {
        this.code = code;
    }

    /** Whether the text is a well-formed grade code. */
    public static boolean isCode(String code) {
        return code != null && CODE.matcher(code).matches();
    }

    /** The grade of a code; a code that is not one to three capital letters is refused. */
    @JsonCreator
    public static Grade valueOf(String code) {
        if (!isCode(code)) {
            throw new IllegalArgumentException("Not a grade: " + code);
        }
        return ALL.computeIfAbsent(code, Grade::new);
    }

    /** The grades every sheet has, in order. */
    public static List<Grade> builtIn() {
        return BUILT_IN;
    }

    @JsonValue
    public String name() {
        return code;
    }

    @Override
    public String toString() {
        return code;
    }

    @Override
    public int compareTo(Grade o) {
        int byLength = Integer.compare(code.length(), o.code.length());
        return byLength != 0 ? byLength : code.compareTo(o.code);
    }
}
