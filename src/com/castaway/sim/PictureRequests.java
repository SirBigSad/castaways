package com.castaway.sim;

import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Island;
import com.castaway.sim.engine.Json;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Types;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Picture requests (v1.3 — Muse link).
 *
 * <p>Pure Java: no Android calls, so this whole class is unit-testable on the
 * JVM. It answers one question — which pictures does the sim need that the
 * picture library does not have yet? — and it reads/writes the request file
 * the parent-side checker codes against:
 *
 * <pre>
 * {"version": 1, "requests": [{"id": "portrait-wren-brooks", "category": "portrait",
 *   "subject": "Wren Brooks", "description": "Bust portrait of Wren Brooks, ...",
 *   "requested_at": "2026-11-27T15:30:00Z", "status": "pending",
 *   "fulfilled_file": "", "fulfilled_at": ""}]}
 * </pre>
 *
 * <p>Rules (locked, shared verbatim with the parent-side checker):
 * <ul>
 *   <li>id is a stable slug from category+subject (lowercase, spaces to
 *       hyphens, only [a-z0-9-]).</li>
 *   <li>Dedup on category+subject — never a second request while one is
 *       pending or fulfilled.</li>
 *   <li>category is portrait|place|thing|event; subject is the exact
 *       PictureBook subject (person full name / place display name / thing
 *       subject / event subject).</li>
 *   <li>status is pending|fulfilled; fulfilled_file is the FILENAME of the
 *       delivered picture in the same Drive folder
 *       ({@code castaway-pic-<id>.webp}), never a Drive file ID — SAF
 *       cannot see Drive IDs.</li>
 * </ul>
 *
 * <p>What counts as "missing":
 * <ul>
 *   <li>Portrait for any person in {@link Sim#people} with no portrait
 *       (in practice: babies born on the island).</li>
 *   <li>Place for any discovered place with no place picture.</li>
 *   <li>Thing when a CRAFT/SKILL/SHELTER log entry names a tool or
 *       structure with no picture — only kinds the sim actually logs
 *       (never a blanket request for every rope or club that merely
 *       exists as a type).</li>
 *   <li>Event when a log entry maps to an event subject
 *       ({@link PictureBook#eventSubject}) with no picture.</li>
 * </ul>
 *
 * <p>Picture availability is injected through {@link Pictures} so this class
 * never touches Android: on the phone the adapter delegates to
 * {@link PictureBook}, in tests it is a stub.
 */
public final class PictureRequests {

    private PictureRequests() {}

    // ------------------------------------------------------------ file schema

    /** Current request-file version. */
    public static final int VERSION = 1;
    /** Name of the request file in the Drive folder. */
    public static final String REQUEST_FILE_NAME = "castaway-picture-requests.json";
    /** Delivered pictures are named {@code castaway-pic-<id>.webp}. */
    public static final String PICTURE_FILE_PREFIX = "castaway-pic-";
    public static final String PICTURE_FILE_SUFFIX = ".webp";

    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_FULFILLED = "fulfilled";

    /** Picture availability. Implemented by the phone adapter (PictureBook)
     *  and by stubs in tests. */
    public interface Pictures {
        boolean hasPortrait(String fullName);
        boolean hasPlace(Types.Place place);
        /** True when {@code PictureBook.thingImage(subject)} finds a picture. */
        boolean hasThing(String subject);
        /** True when an event subject has a picture (event or thing category). */
        boolean hasEventPicture(String subject);
        /** The event subject for a log entry, or null (PictureBook.eventSubject). */
        String eventSubject(EventLog.Entry entry);
    }

    /** One request entry. Field order in {@link #toMap()} matches the schema. */
    public static final class Request {
        public final String id;
        public final String category;
        public final String subject;
        public final String description;
        public final String requestedAt;
        public String status;
        public String fulfilledFile;
        public String fulfilledAt;

        public Request(String id, String category, String subject, String description,
                       String requestedAt, String status, String fulfilledFile, String fulfilledAt) {
            this.id = id == null ? "" : id;
            this.category = category == null ? "" : category;
            this.subject = subject == null ? "" : subject;
            this.description = description == null ? "" : description;
            this.requestedAt = requestedAt == null ? "" : requestedAt;
            this.status = status == null ? STATUS_PENDING : status;
            this.fulfilledFile = fulfilledFile == null ? "" : fulfilledFile;
            this.fulfilledAt = fulfilledAt == null ? "" : fulfilledAt;
        }

        /** Schema-ordered map, so the written JSON reads exactly like the spec. */
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("category", category);
            m.put("subject", subject);
            m.put("description", description);
            m.put("requested_at", requestedAt);
            m.put("status", status);
            m.put("fulfilled_file", fulfilledFile);
            m.put("fulfilled_at", fulfilledAt);
            return m;
        }

        public static Request fromMap(Map<String, Object> m) {
            if (m == null) return null;
            return new Request(
                    Json.str(m, "id", ""),
                    Json.str(m, "category", ""),
                    Json.str(m, "subject", ""),
                    Json.str(m, "description", ""),
                    Json.str(m, "requested_at", ""),
                    Json.str(m, "status", STATUS_PENDING),
                    Json.str(m, "fulfilled_file", ""),
                    Json.str(m, "fulfilled_at", ""));
        }
    }

    // ------------------------------------------------------------ id + time

    /**
     * Stable slug from category+subject: lowercase, runs of non [a-z0-9]
     * become one hyphen, leading/trailing hyphens stripped. E.g.
     * ("portrait", "Wren Brooks") -> "portrait-wren-brooks".
     */
    public static String slug(String category, String subject) {
        String raw = ((category == null ? "" : category.trim()) + "-"
                + (subject == null ? "" : subject.trim())).toLowerCase(Locale.US);
        StringBuilder sb = new StringBuilder(raw.length());
        boolean lastWasHyphen = true; // suppress a leading hyphen
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
                lastWasHyphen = false;
            } else if (!lastWasHyphen) {
                sb.append('-');
                lastWasHyphen = true;
            }
        }
        // Strip a trailing hyphen.
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == '-') sb.setLength(len - 1);
        return sb.toString();
    }

    /** Dedup key: category+subject, normalized. */
    public static String dedupKey(String category, String subject) {
        return norm(category) + "|" + norm(subject);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.US);
    }

    /** Delivered filename for a request id. */
    public static String fulfilledFileName(String id) {
        return PICTURE_FILE_PREFIX + id + PICTURE_FILE_SUFFIX;
    }

    /** The request id embedded in a delivered filename, or null. */
    public static String idFromFileName(String fileName) {
        if (fileName == null) return null;
        if (!fileName.startsWith(PICTURE_FILE_PREFIX)
                || !fileName.endsWith(PICTURE_FILE_SUFFIX)) return null;
        String id = fileName.substring(PICTURE_FILE_PREFIX.length(),
                fileName.length() - PICTURE_FILE_SUFFIX.length());
        return id.isEmpty() ? null : id;
    }

    private static final DateTimeFormatter ISO_UTC =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);

    /** Epoch millis -> ISO-8601 UTC ("2026-11-27T15:30:00Z"). */
    public static String formatUtc(long epochMs) {
        return ISO_UTC.format(Instant.ofEpochMilli(epochMs));
    }

    // ------------------------------------------------------------ JSON I/O

    /** Parse a request file's text. Tolerant: null / empty / malformed JSON
     *  or a wrong shape yields an empty list, never an exception. */
    public static List<Request> parseRequests(String jsonText) {
        List<Request> out = new ArrayList<>();
        if (jsonText == null || jsonText.trim().isEmpty()) return out;
        try {
            Map<String, Object> root = Json.parseObject(jsonText);
            for (Object o : Json.list(root, "requests")) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked")
                Request r = Request.fromMap((Map<String, Object>) o);
                if (r != null && !r.id.isEmpty() && !r.category.isEmpty()
                        && !r.subject.isEmpty()) {
                    out.add(r);
                }
            }
        } catch (Exception ignored) {
            // A corrupt request file is read as "no requests" — the sync
            // rewrites it from the merged list rather than crashing.
            return new ArrayList<>();
        }
        return out;
    }

    /** Serialize a request list as the request file. */
    public static String toRequestJson(List<Request> requests) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", VERSION);
        List<Object> list = new ArrayList<>();
        if (requests != null) {
            for (Request r : requests) list.add(r.toMap());
        }
        root.put("requests", list);
        return Json.stringify(root);
    }

    /**
     * Merge fresh requests into the existing list. Existing entries are kept
     * verbatim — a request the parent marked fulfilled is never clobbered —
     * and a fresh request whose (category, subject) already exists in any
     * status is dropped. Returns the merged list (existing order first).
     */
    public static List<Request> merge(List<Request> existing, List<Request> fresh) {
        List<Request> out = new ArrayList<>();
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        if (existing != null) {
            for (Request r : existing) {
                if (r == null) continue;
                out.add(r);
                seen.add(dedupKey(r.category, r.subject));
            }
        }
        if (fresh != null) {
            for (Request r : fresh) {
                if (r == null) continue;
                if (seen.add(dedupKey(r.category, r.subject))) out.add(r);
            }
        }
        return out;
    }

    // ------------------------------------------------------------ missing scan

    /**
     * The pictures the sim needs that the library does not have yet.
     * Never throws and never returns null; a null sim/pictures yields an
     * empty list. Callers dedup the result against the stored request file
     * with {@link #merge(List, List)}.
     */
    public static List<Request> computeMissing(Sim sim, Pictures pics, long nowEpochMs) {
        List<Request> out = new ArrayList<>();
        if (sim == null || pics == null) return out;
        String now = formatUtc(nowEpochMs);
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        try {
            // Portraits: anyone without one (in practice, island-born babies).
            for (Person p : sim.people) {
                if (p == null) continue;
                String name = p.fullName();
                if (name == null || name.trim().isEmpty()) continue;
                boolean has;
                try { has = pics.hasPortrait(name); } catch (Exception e) { has = true; }
                if (has) continue;
                add(out, seen, "portrait", name, portraitDescription(p), now);
            }
            // Places: discovered but unpictured.
            Island isl = sim.island;
            if (isl != null) {
                for (Types.Place place : Types.Place.values()) {
                    if (!isl.isDiscovered(place)) continue;
                    boolean has;
                    try { has = pics.hasPlace(place); } catch (Exception e) { has = true; }
                    if (has) continue;
                    String subject = placeDisplayName(place);
                    add(out, seen, "place", subject, placeDescription(place, subject), now);
                }
            }
            // Things + events, from the log.
            if (sim.log != null) {
                for (EventLog.Entry e : new java.util.ArrayList<>(sim.log.entries())) {
                    if (e == null || e.category == null) continue;
                    // Thing: a CRAFT/SKILL/SHELTER entry naming a tool or
                    // structure with no picture. Only kinds the sim actually
                    // logs — never a blanket request for every unpictured type.
                    if (EventLog.CRAFT.equals(e.category) || EventLog.SKILL.equals(e.category)
                            || EventLog.SHELTER.equals(e.category)) {
                        String thing = thingNamedIn(e.text);
                        if (thing != null) {
                            boolean has;
                            try { has = pics.hasThing(thing); } catch (Exception ex) { has = true; }
                            if (!has) {
                                add(out, seen, "thing", thing, thingDescription(thing), now);
                            }
                        }
                    }
                    // Event: a mapped event subject with no picture. The
                    // mapping can also return a thing subject for craft
                    // entries — those are handled by the thing branch above.
                    String subject = null;
                    try { subject = pics.eventSubject(e); } catch (Exception ignored) { /* none */ }
                    if (subject != null && isEventSubject(subject)) {
                        boolean has;
                        try { has = pics.hasEventPicture(subject); } catch (Exception ex) { has = true; }
                        if (!has) {
                            add(out, seen, "event", subject, eventDescription(subject), now);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Missing-picture detection must never take the app down; a
            // partial list is still useful, an empty list is harmless.
        }
        return out;
    }

    private static void add(List<Request> out, java.util.Set<String> seen,
                            String category, String subject, String description, String now) {
        if (subject == null || subject.trim().isEmpty()) return;
        if (!seen.add(dedupKey(category, subject))) return;
        out.add(new Request(slug(category, subject), category, subject,
                description, now, STATUS_PENDING, "", ""));
    }

    // ------------------------------------------------------------ descriptions

    /** Portrait prompt in the library style; babies get the newborn wording. */
    static String portraitDescription(Person p) {
        String name = p.fullName();
        String bg = backgroundColor(name);
        if (p.ageYears <= 0) {
            return "Bust portrait of " + name + ", a newborn baby "
                    + (p.female ? "girl" : "boy")
                    + " on the island, wrapped in a woven cloth, on a solid soft "
                    + bg + " background. Flat-vector illustration, warm muted palette, "
                    + "soft shapes, no text.";
        }
        String back = (p.background == null || p.background.isEmpty())
                ? "a castaway on a tropical island" : p.background;
        return "Bust portrait of " + name + ", " + p.ageYears + ", " + back
                + ", on a solid soft " + bg + " background. Flat-vector illustration, "
                + "warm muted palette, soft shapes, no text.";
    }

    /** Deterministic background colour per name, so re-requests are stable. */
    private static String backgroundColor(String name) {
        String[] colors = {
            "yellow", "sage green", "dusty blue", "dusty rose", "teal",
            "lavender grey", "olive green", "soft coral", "mustard yellow", "terracotta"
        };
        int h = name == null ? 0 : Math.abs(name.hashCode());
        return colors[h % colors.length];
    }

    /**
     * Place display name. Mirrors {@code PictureBook} place naming (COVE is
     * "Hidden cove", not "Cove") — kept here so this class stays free of
     * Android references.
     */
    public static String placeDisplayName(Types.Place place) {
        switch (place) {
            case BEACH: return "Beach";
            case JUNGLE: return "Jungle";
            case STREAM: return "Stream";
            case SPRING: return "Spring";
            case CAVE: return "Cave";
            case HILLTOP: return "Hilltop";
            case CLIFFS: return "Cliffs";
            case COVE: return "Hidden cove";
            case CRATER: return "Crater";
            case FAR_BEACH: return "Far beach";
            case MANGROVE: return "Mangrove";
            case VALLEY: return "Valley";
            case OLD_SETTLEMENT: return "Old settlement";
            case FALLS: return "Falls";
            case SIGNAL_POINT: return "Signal point";
            case DEEP_JUNGLE: return "Deep jungle";
            default: return "";
        }
    }

    private static String placeDescription(Types.Place place, String subject) {
        String scene;
        switch (place) {
            case BEACH: scene = "a long curve of sand, the sea, and salvage washing in"; break;
            case JUNGLE: scene = "dense green forest with fruit trees and fibre plants"; break;
            case STREAM: scene = "fresh water running down from the hills between rocks"; break;
            case SPRING: scene = "a clear pool where water bubbles up out of the rock"; break;
            case CAVE: scene = "a dry hollow in the rock, shelter from storms"; break;
            case HILLTOP: scene = "high ground looking over the whole island and the sea"; break;
            case CLIFFS: scene = "steep rock with nesting seabirds above the sea"; break;
            case COVE: scene = "a sheltered bite out of the coast with calm water"; break;
            case CRATER: scene = "a crater of black obsidian rock, the volcano's heart"; break;
            case FAR_BEACH: scene = "a second beach on the far side of the island, turtle nesting ground"; break;
            case MANGROVE: scene = "a brackish lagoon of reeds and still water"; break;
            case VALLEY: scene = "inland terraced slopes, green and open"; break;
            case OLD_SETTLEMENT: scene = "a ruined village of fallen walls and old hearths"; break;
            case FALLS: scene = "a waterfall and the upper stream above it"; break;
            case SIGNAL_POINT: scene = "a far headland above the sea, a place to watch for ships"; break;
            case DEEP_JUNGLE: scene = "the forest's heart, dense green trees and deep shade"; break;
            default: scene = "a place on a tropical island"; break;
        }
        return "Flat-vector landscape illustration of the " + subject + " on a tropical island — "
                + scene + ". Warm muted palette, soft shapes, no text.";
    }

    /**
     * The tool/structure display name named in a log line, if any. Candidates
     * are every ToolType + StructureType display name ("made a sharp stone",
     * "finished a lean-to", "finished a proper shelter"); longest first so
     * "Wooden spear" wins over any shorter overlap. Token-normalized so
     * "lean-to" matches "Lean to".
     */
    static String thingNamedIn(String text) {
        if (text == null || text.isEmpty()) return null;
        String padded = " " + text.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ")
                .replaceAll("  +", " ") + " ";
        String best = null;
        for (String candidate : THING_DISPLAY_NAMES) {
            String key = " " + candidate.toLowerCase(Locale.US) + " ";
            if (padded.contains(key)) {
                if (best == null || candidate.length() > best.length()) best = candidate;
            }
        }
        return best;
    }

    /** Every tool + structure display name, longest first. */
    private static final List<String> THING_DISPLAY_NAMES = new ArrayList<>();
    static {
        for (Types.ToolType t : Types.ToolType.values()) {
            THING_DISPLAY_NAMES.add(pretty(t.name()));
        }
        for (Types.StructureType t : Types.StructureType.values()) {
            THING_DISPLAY_NAMES.add(pretty(t.name()));
        }
        THING_DISPLAY_NAMES.sort(new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) {
                return Integer.compare(b.length(), a.length());
            }
        });
    }

    /** "FIRE_MAKING" -> "Fire making" (same rule as WikiUi.pretty). */
    private static String pretty(String enumName) {
        if (enumName == null) return "";
        String s = enumName.toLowerCase(Locale.US).replace('_', ' ');
        if (s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String thingDescription(String subject) {
        String what = thingBlurb(subject);
        return "Flat-vector illustration of " + what
                + ", made by hand on a tropical island, on a plain warm background. "
                + "Flat-vector illustration, warm muted palette, soft shapes, no text.";
    }

    private static String thingBlurb(String subject) {
        String lower = norm(subject);
        if (lower.equals("rope")) return "a coil of twisted fibre rope";
        if (lower.equals("club")) return "a sturdy wooden club";
        if (lower.equals("fishing line")) return "a length of fishing line with a hook";
        if (lower.equals("digging stick")) return "a sharpened wooden digging stick";
        if (lower.equals("torch")) return "a burning wooden torch";
        if (lower.equals("basket")) return "a woven basket";
        if (lower.equals("sharp stone")) return "a sharp-edged stone tool";
        if (lower.equals("wooden spear")) return "a wooden fishing spear";
        if (lower.equals("fire pit")) return "a stone-ringed fire pit with a small fire";
        if (lower.equals("shelter")) return "a small hand-built shelter of wood and leaves";
        if (lower.equals("lean to")) return "a rough lean-to shelter of wood and leaves";
        if (lower.equals("water collector")) return "a water collector catching rain";
        if (lower.equals("trap")) return "a snare trap of sticks and fibre cord";
        if (lower.equals("drying rack")) return "a wooden drying rack with fish drying on it";
        return "a " + lower;
    }

    /** True when the subject is one of the library's event illustrations
     *  (as opposed to a thing subject, which eventSubject also returns for
     *  craft entries). Mirrors PictureBook.SUBJECT_* — those are compile-time
     *  constants, so referencing them here costs no runtime dependency. */
    static boolean isEventSubject(String subject) {
        return PictureBook.SUBJECT_BIRTH.equals(subject)
                || PictureBook.SUBJECT_MEMORIAL.equals(subject)
                || PictureBook.SUBJECT_DISCOVERY.equals(subject)
                || PictureBook.SUBJECT_FACTION_FORMING.equals(subject)
                || PictureBook.SUBJECT_STORM.equals(subject)
                || PictureBook.SUBJECT_FIRST_FIRE.equals(subject)
                || PictureBook.SUBJECT_INJURY.equals(subject)
                || PictureBook.SUBJECT_ARGUMENT.equals(subject)
                || PictureBook.SUBJECT_FIRST_CATCH.equals(subject)
                || PictureBook.SUBJECT_CATCH.equals(subject)
                || PictureBook.SUBJECT_NIGHT_FEAR.equals(subject);
    }

    private static String eventDescription(String subject) {
        String scene;
        if (PictureBook.SUBJECT_BIRTH.equals(subject)) {
            scene = "a newborn baby being held gently on a tropical island beach at dawn";
        } else if (PictureBook.SUBJECT_MEMORIAL.equals(subject)) {
            scene = "a small cairn of stones on a beach at dusk, quiet and still";
        } else if (PictureBook.SUBJECT_DISCOVERY.equals(subject)) {
            scene = "castaways stepping into a newly found place on a tropical island";
        } else if (PictureBook.SUBJECT_FACTION_FORMING.equals(subject)) {
            scene = "a small group of castaways sitting in a circle by a fire, talking";
        } else if (PictureBook.SUBJECT_STORM.equals(subject)) {
            scene = "a tropical storm over the island, dark clouds, bending palms, rain";
        } else if (PictureBook.SUBJECT_FIRST_FIRE.equals(subject)) {
            scene = "castaways gathered around their first small fire at night";
        } else if (PictureBook.SUBJECT_INJURY.equals(subject)) {
            scene = "a castaway with a bandaged arm being helped by another";
        } else if (PictureBook.SUBJECT_ARGUMENT.equals(subject)) {
            scene = "two castaways arguing on a beach, others looking away";
        } else if (PictureBook.SUBJECT_FIRST_CATCH.equals(subject)) {
            scene = "a castaway holding up a large fish, smiling, by the shore";
        } else if (PictureBook.SUBJECT_CATCH.equals(subject)) {
            scene = "a castaway on a beach holding up the fish they just caught, smiling, with the sea behind them";
        } else if (PictureBook.SUBJECT_NIGHT_FEAR.equals(subject)) {
            scene = "a castaway awake and afraid in the dark by a dying fire";
        } else {
            scene = "life on a tropical island";
        }
        return "Flat-vector illustration of " + scene
                + ". Warm muted palette, soft shapes, no text.";
    }
}
