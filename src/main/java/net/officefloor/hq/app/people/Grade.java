package net.officefloor.hq.app.people;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** A person's grade: a code of one to three capital letters. Every sheet has the standard grades A, B and C; a sheet
 *  may add more of its own. One instance per code, so grades compare with {@code ==} as well as {@code equals}. */
public final class Grade implements Comparable<Grade> {

    /** What a grade's code is: one to three capital letters. */
    public static final String CODE = "[A-Z]{1,3}";

    private static final Map<String, Grade> ALL = new ConcurrentHashMap<>();

    public static final Grade A = valueOf("A");
    public static final Grade B = valueOf("B");
    public static final Grade C = valueOf("C");

    private static final List<Grade> STANDARD = List.of(A, B, C);

    private final String code;

    private Grade(String code) {
        this.code = code;
    }

    /** The grade with this code; refused (IllegalArgumentException) when it is not one to three capital letters. */
    @JsonCreator
    public static Grade valueOf(String code) {
        if (code == null || !code.matches(CODE)) {
            throw new IllegalArgumentException("a grade is one to three capital letters: " + code);
        }
        return ALL.computeIfAbsent(code, Grade::new);
    }

    /** The standard grades every sheet has: A, B and C. */
    public static List<Grade> values() {
        return STANDARD;
    }

    /** Whether this is one of the standard grades every sheet has. */
    public boolean isStandard() {
        return STANDARD.contains(this);
    }

    @JsonValue
    public String name() {
        return code;
    }

    @Override
    public int compareTo(Grade o) {
        return code.compareTo(o.code);
    }

    @Override
    public String toString() {
        return code;
    }
}
