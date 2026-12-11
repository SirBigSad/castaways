package com.castaway.sim;

import android.content.Context;
import android.widget.LinearLayout;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Generic entity page support + the tier-3 "All data" safety net
 * (CODEX-DESIGN.md 8.5, 9.1). "All data" lists EVERY field the
 * simulation has for an entity, raw, in a mono data table — so a value
 * that existed anywhere in the old UI is guaranteed to appear even
 * before it gets a nicer home. Public fields alone are not enough:
 * the Log page's All data was empty because EventLog keeps its data
 * in private fields, so declared fields are reflected too (with
 * setAccessible). Read-only reflection: no RNG consumed, no sim state
 * mutated. One varargs entry point so every screen renderer calls the
 * same signature.
 */
public final class CodexEntity {
    private static final int MAX_ROWS = 300;
    private static final int MAX_VALUE_CHARS = 48;
    private static final int MAX_LIST_PREVIEW = 3;

    private CodexEntity() {}

    /**
     * Appends an "All data" section to {@code content}: a section header
     * plus a mono two-column data table (field, value) for every public
     * instance field of each target, one level deep. Null targets are
     * skipped. Safe to call with any engine object.
     */
    /** True only while one of the raw "everything recorded" pages is being drawn. */
    public static boolean showRaw = false;

    public static void allData(CodexNav nav, LinearLayout content,
            String title, Object... targets) {
        // v2.0: the field-by-field dump belongs on the "in detail" pages, not at the foot of every page.
        if (!showRaw) return;
        Context ctx = nav.context();
        List<List<String>> rows = new ArrayList<>();
        for (Object target : targets) {
            if (target == null) continue;
            rows.addAll(fieldsOf(target, simpleName(target)));
        }
        if (rows.isEmpty()) return;
        Collections.sort(rows, new Comparator<List<String>>() {
            @Override public int compare(List<String> a, List<String> b) {
                return a.get(0).compareTo(b.get(0));
            }
        });
        if (rows.size() > MAX_ROWS) {
            rows = new ArrayList<>(rows.subList(0, MAX_ROWS));
            List<String> more = new ArrayList<>();
            more.add("…");
            more.add("truncated at " + MAX_ROWS + " rows");
            rows.add(more);
        }
        content.addView(CodexWidgets.sectionHeader(ctx, title));
        content.addView(CodexWidgets.dataTable(ctx,
                Arrays.asList("Field", "Value"), rows));
    }

    /** Public for the Inspector: raw field rows for one object, no header. */
    public static List<List<String>> fieldsOf(Object target, String prefix) {
        List<List<String>> rows = new ArrayList<>();
        IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        collect(target, prefix, 0, seen, rows);
        return rows;
    }

    private static void collect(Object target, String prefix, int depth,
            IdentityHashMap<Object, Boolean> seen, List<List<String>> rows) {
        if (target == null || rows.size() >= MAX_ROWS) return;
        if (seen.containsKey(target)) {
            addRow(rows, prefix, "(already shown above)");
            return;
        }
        seen.put(target, Boolean.TRUE);
        // Public fields (incl. inherited) PLUS declared fields (incl.
        // private): the safety net must show what the sim actually holds,
        // not just what it exposes. Merged by name; statics and synthetics
        // are skipped below.
        Field[] fields;
        try {
            java.util.LinkedHashMap<String, Field> byName =
                    new java.util.LinkedHashMap<>();
            for (Field f : target.getClass().getFields()) {
                byName.put(f.getName(), f);
            }
            for (Field f : target.getClass().getDeclaredFields()) {
                byName.put(f.getName(), f);
            }
            fields = byName.values().toArray(new Field[0]);
        } catch (Exception e) {
            addRow(rows, prefix, "<?>");
            return;
        }
        Arrays.sort(fields, new Comparator<Field>() {
            @Override public int compare(Field a, Field b) {
                return a.getName().compareTo(b.getName());
            }
        });
        for (Field f : fields) {
            if (rows.size() >= MAX_ROWS) return;
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())
                    || f.isSynthetic()) continue;
            String path = prefix + "." + f.getName();
            Object value;
            try {
                try { f.setAccessible(true); } catch (Exception ignored) { /* public: no-op */ }
                value = f.get(target);
            } catch (Exception e) {
                addRow(rows, path, "<?>");
                continue;
            }
            if (value == null) {
                addRow(rows, path, "—");
            } else if (value instanceof Number || value instanceof Boolean
                    || value instanceof String || value instanceof Enum) {
                addRow(rows, path, formatScalar(value));
            } else if (value instanceof List) {
                List<?> list = (List<?>) value;
                addRow(rows, path, "List (" + list.size() + ")"
                        + preview(list));
            } else if (value instanceof Map) {
                addRow(rows, path, "Map (" + ((Map<?, ?>) value).size() + ")");
            } else if (value.getClass().isArray()) {
                addRow(rows, path, "Array ("
                        + java.lang.reflect.Array.getLength(value) + ")");
            } else if (depth == 0 && isEngineValue(value)) {
                collect(value, path, 1, seen, rows);
            } else {
                addRow(rows, path, truncate(String.valueOf(value)));
            }
        }
    }

    /** Recurse one level into engine value objects only — never into
     *  framework, RNG internals beyond their public fields, or the
     *  whole Sim graph (that would explode the row count). */
    private static boolean isEngineValue(Object value) {
        String name = value.getClass().getName();
        return name.startsWith("com.castaway.sim.engine.");
    }

    private static String preview(List<?> list) {
        if (list.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(" — ");
        int n = Math.min(list.size(), MAX_LIST_PREVIEW);
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(", ");
            sb.append(truncate(String.valueOf(list.get(i))));
        }
        if (list.size() > n) sb.append(", …");
        return sb.toString();
    }

    private static String formatScalar(Object value) {
        if (value instanceof Double || value instanceof Float) {
            double d = ((Number) value).doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e9) {
                return String.valueOf((long) d);
            }
            return String.format(java.util.Locale.US, "%.2f", d);
        }
        return truncate(String.valueOf(value));
    }

    private static String truncate(String s) {
        if (s == null) return "—";
        if (s.length() > MAX_VALUE_CHARS) {
            return s.substring(0, MAX_VALUE_CHARS - 1) + "…";
        }
        return s;
    }

    private static void addRow(List<List<String>> rows, String field, String value) {
        List<String> row = new ArrayList<>();
        row.add(field);
        row.add(value);
        rows.add(row);
    }

    private static String simpleName(Object target) {
        String name = target.getClass().getSimpleName();
        return name.isEmpty() ? "value" : name;
    }
}
