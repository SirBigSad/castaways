package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import android.util.LruCache;

import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Json;
import com.castaway.sim.engine.Types;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The picture library: bundled WebP illustrations plus (from v1.3) pictures
 * downloaded into the app's internal files dir.
 *
 * <p>Sources, merged by (category + subject):
 * <ul>
 *   <li>Bundled: assets {@code pictures/manifest.json} + {@code pictures/&lt;file&gt;}
 *       — manifest {@code file} values are RELATIVE to the manifest's own
 *       directory, so the asset path is {@code "pictures/" + file}.</li>
 *   <li>Downloaded (v1.3 populates this; absent in v1.2): the internal files
 *       dir {@code pictures/} ({@code context.getFilesDir()/pictures/}) with
 *       its own {@code manifest.json} + image files, resolved the same way
 *       (relative to that folder). Downloaded entries OVERRIDE bundled ones
 *       with the same (category + subject); downloaded-only entries are added.</li>
 * </ul>
 *
 * <p>Every public lookup returns {@code null} on any failure — missing file,
 * corrupt image, bad manifest — and NEVER throws, so the UI can always fall
 * back (AvatarView circle, or no image). Bitmaps are decoded sampled down so
 * no bitmap exceeds ~1024px on its longest side, and held in an LRU cache
 * capped at ~8 MB.
 *
 * <p>Save format is untouched: this class reads only assets / the files dir
 * and never touches the sim save.
 */
public final class PictureBook {

    private static final String TAG = "PictureBook";

    /** Bundled manifest inside assets. */
    private static final String BUNDLED_MANIFEST_ASSET = "pictures/manifest.json";
    /** Asset path prefix: manifest `file` values are relative to the manifest. */
    private static final String BUNDLED_PREFIX = "pictures/";
    /** Downloaded overlay folder inside the internal files dir. */
    private static final String OVERLAY_DIR_NAME = "pictures";
    private static final String OVERLAY_MANIFEST_NAME = "manifest.json";

    /** No decoded bitmap exceeds this on its longest side. */
    private static final int MAX_SIDE_PX = 1024;
    /** LRU cache budget in KiB. */
    private static final int CACHE_KIB = 8 * 1024;

    /** Manifest subjects for the event illustrations (used by eventSubject). */
    public static final String SUBJECT_BIRTH = "Birth";
    public static final String SUBJECT_MEMORIAL = "Death / memorial";
    public static final String SUBJECT_DISCOVERY = "Discovery of a place";
    public static final String SUBJECT_FACTION_FORMING = "Faction forming";
    public static final String SUBJECT_STORM = "Storm";
    public static final String SUBJECT_FIRST_FIRE = "First fire";
    public static final String SUBJECT_INJURY = "Injury";
    public static final String SUBJECT_ARGUMENT = "Argument / fight";
    public static final String SUBJECT_FIRST_CATCH = "First big catch";
    /** v1.6.2 uniqueness/picture-match: a catch of fish that is NOT one
     *  big fish (several fish, or one ordinary fish). No bundled picture
     *  exists yet — the v1.3 request mechanism asks for one
     *  ({@link PictureRequests}) — and until it lands, no image is shown
     *  rather than the wrong one. */
    public static final String SUBJECT_CATCH = "Catch of fish";
    public static final String SUBJECT_NIGHT_FEAR = "Night fear";

    private static volatile PictureBook sInstance;

    /** One manifest row. */
    private static final class Entry {
        final String category;   // "portrait" | "place" | "thing" | "event"
        final String subject;    // e.g. "Frank Delgado", "Beach", "Fire pit"
        final String file;       // relative to its manifest's directory
        final boolean bundled;   // true: assets, false: downloaded files dir
        Entry(String category, String subject, String file, boolean bundled) {
            this.category = category;
            this.subject = subject;
            this.file = file;
            this.bundled = bundled;
        }
    }

    private final Context appContext;
    private final File overlayDir;
    private final Object loadLock = new Object();
    /** Merged manifest, keyed by normalized "category|subject". Null until loaded. */
    private Map<String, Entry> manifest;
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(CACHE_KIB) {
        @Override protected int sizeOf(String key, Bitmap value) {
            try {
                return Math.max(1, value.getByteCount() / 1024);
            } catch (Exception e) {
                return 1;
            }
        }
    };

    private PictureBook(Context ctx) {
        this.appContext = ctx.getApplicationContext();
        this.overlayDir = new File(appContext.getFilesDir(), OVERLAY_DIR_NAME);
    }

    /** Singleton for the application; safe to call from any thread. */
    public static PictureBook get(Context ctx) {
        PictureBook inst = sInstance;
        if (inst == null) {
            synchronized (PictureBook.class) {
                inst = sInstance;
                if (inst == null) {
                    inst = new PictureBook(ctx);
                    sInstance = inst;
                }
            }
        }
        return inst;
    }

    /**
     * Forget the merged manifest and the bitmap cache. The next lookup
     * re-reads both manifests from disk. v1.3 calls this after a download
     * lands so new pictures appear without restarting the app.
     */
    public void reload() {
        synchronized (loadLock) {
            manifest = null;
        }
        cache.evictAll();
    }

    // ---------------------------------------------------------------- lookups

    /** Bust portrait for a person, by full name ("Frank Delgado"). Null when unknown. */
    public Bitmap portraitFor(String fullName) {
        if (fullName == null) return null;
        return imageFor("portrait", fullName.trim());
    }

    /** Landscape for a place. The island hero is {@link Types.Place#HILLTOP}. */
    public Bitmap placeImage(Types.Place place) {
        if (place == null) return null;
        return imageFor("place", placeDisplayName(place));
    }

    /**
     * Picture of a tool or structure, by display name ("Fire pit", "Shelter",
     * "Fishing spear", "Trap / snare", "Water collector", "Stone tool",
     * "Woven basket", "Drying rack"). Names that have no picture in the
     * library (fishing line, rope, club, digging stick, torch) return null —
     * no image is better than a wrong image.
     */
    public Bitmap thingImage(String toolOrStructureName) {
        if (toolOrStructureName == null) return null;
        String name = normalize(toolOrStructureName);
        if (name.isEmpty()) return null;
        // 1. Exact subject match.
        Bitmap b = imageFor("thing", toolOrStructureName.trim());
        if (b != null) return b;
        // 2. Known display-name aliases (the engine's display names do not
        //    always contain the manifest subject verbatim: "Sharp stone" is
        //    the library's "Stone tool", "Wooden spear" is its "Fishing spear").
        String aliasSubject = THING_ALIASES.get(name);
        if (aliasSubject != null) {
            b = imageFor("thing", aliasSubject);
            if (b != null) return b;
        }
        // 3. Generic contains-match, either direction, for future subjects
        //    (bundled or downloaded) whose names differ only in wording.
        String subject = findThingSubjectContaining(name);
        if (subject != null) return imageFor("thing", subject);
        return null;
    }

    /** The matching event illustration for a log entry, or null when the entry has none. */
    public Bitmap eventImage(EventLog.Entry entry) {
        String subject = eventSubject(entry);
        if (subject == null) return null;
        Bitmap b = imageFor("event", subject);
        if (b != null) return b;
        // Craft/skill entries name a tool or structure, which lives in the
        // "thing" category, not "event" — eventSubject returns the thing
        // subject for those, so look there before giving up.
        return imageFor("thing", subject);
    }

    /** The island hero for the front page: the Hilltop view (jungle, beach, sea). */
    public Bitmap islandImage() {
        return placeImage(Types.Place.HILLTOP);
    }

    /**
     * True when the merged manifest has an entry for (category, subject) —
     * a manifest lookup only, no bitmap is decoded. v1.3 uses this so the
     * Drive sync can check what is missing without paying for decodes.
     */
    public boolean hasImage(String category, String subject) {
        String key = manifestKey(category, subject);
        if (key == null) return false;
        return manifestEntry(key) != null;
    }

    /**
     * True when {@link #thingImage(String)} would find a picture — the same
     * exact / alias / contains steps, but manifest-only, no decode.
     */
    public boolean hasThingImage(String toolOrStructureName) {
        if (toolOrStructureName == null) return false;
        String name = normalize(toolOrStructureName);
        if (name.isEmpty()) return false;
        if (hasImage("thing", toolOrStructureName.trim())) return true;
        String aliasSubject = THING_ALIASES.get(name);
        if (aliasSubject != null && hasImage("thing", aliasSubject)) return true;
        return findThingSubjectContaining(name) != null;
    }

    /**
     * True when an event subject has a picture, in either the "event" or
     * the "thing" category (craft entries map to thing subjects).
     */
    public boolean hasEventPicture(String subject) {
        if (subject == null) return false;
        return hasImage("event", subject) || hasImage("thing", subject);
    }

    /**
     * General lookup by manifest category + subject. The method the other
     * lookups delegate to; also used directly for fixed headers (memorial,
     * faction) whose subject is known.
     */
    public Bitmap imageFor(String category, String subject) {
        if (category == null || subject == null) return null;
        String key = manifestKey(category, subject);
        if (key == null) return null;
        Bitmap cached = cache.get(key);
        if (cached != null) return cached;
        Entry e = manifestEntry(key);
        if (e == null) return null;
        Bitmap bmp = decodeEntry(e);
        if (bmp != null) cache.put(key, bmp);
        return bmp;
    }

    // ------------------------------------------------------------ event mapping

    /**
     * Which manifest event subject (if any) illustrates a log entry.
     * Pure Java — no Android calls — so it is unit-testable on the JVM.
     * Category-driven with keyword checks on the entry text; when unsure it
     * returns null. No image is better than a wrong image.
     */
    public static String eventSubject(EventLog.Entry e) {
        if (e == null || e.category == null) return null;
        String text = e.text == null ? "" : e.text;
        String lower = text.toLowerCase(Locale.US);
        if (EventLog.BIRTH.equals(e.category)) {
            // A baby that did not survive is a memorial, not a celebration.
            if (lower.contains("did not survive") || lower.contains("stillborn")) {
                return SUBJECT_MEMORIAL;
            }
            return SUBJECT_BIRTH;
        }
        if (EventLog.DEATH.equals(e.category)) return SUBJECT_MEMORIAL;
        if (EventLog.DISCOVERY.equals(e.category)) return SUBJECT_DISCOVERY;
        if (EventLog.FACTION.equals(e.category)) {
            // Forming only: a group falling apart or a member drifting away
            // is not "Faction forming".
            if (lower.contains("fallen apart") || lower.contains("fell apart")
                    || lower.contains("drifted away") || lower.contains("merged")) {
                return null;
            }
            return SUBJECT_FACTION_FORMING;
        }
        if (EventLog.WEATHER.equals(e.category)) {
            if (lower.contains("storm")) return SUBJECT_STORM;
            return null;
        }
        if (EventLog.FIRE.equals(e.category)) {
            // v1.7 fire-picture match (Pedro's screenshot 2709_6_xwke):
            // the "First fire" picture shows a GROUP around the first
            // campfire. Only an entry that says it is the first fire
            // ("got a fire going — the first fire") matches it. A
            // relight ("got a fire going again") is one person alone
            // with a bow drill — there is no picture for that, and no
            // image beats a wrong image.
            if (lower.contains("first fire")) {
                return SUBJECT_FIRST_FIRE;
            }
            return null;
        }
        if (EventLog.HEALTH.equals(e.category)) {
            if (hasAnyToken(lower, INJURY_WORDS)) return SUBJECT_INJURY;
            return null;
        }
        if (EventLog.SOCIAL.equals(e.category)) {
            if (lower.contains("argu") || hasAnyToken(lower, ARGUMENT_WORDS)) {
                return SUBJECT_ARGUMENT;
            }
            return null;
        }
        if (EventLog.FOOD.equals(e.category)) {
            // v1.6.2 picture-match (Pedro's screenshot): the "First big
            // catch" image shows ONE person holding ONE large fish while
            // two companions cheer. "Frank caught 3 fish" showed that
            // image — wrong count, wrong subject. Only a single big fish
            // matches it: a big/large/huge fish, or the named big one off
            // the reef. Any other fish catch maps to "Catch of fish",
            // which has no bundled picture yet — eventImage returns null
            // until the v1.3 request for it is fulfilled, and no image
            // is better than a wrong image. "caught a wild pig" is a
            // catch, but the picture is a fish — it must be a fish catch.
            if (lower.contains("caught") && lower.contains("fish")) {
                if (lower.contains("big fish") || lower.contains("large fish")
                        || lower.contains("huge fish") || lower.contains("the big one")) {
                    return SUBJECT_FIRST_CATCH;
                }
                return SUBJECT_CATCH;
            }
            return null;
        }
        if (EventLog.MIND.equals(e.category)) {
            if (hasAnyToken(lower, NIGHT_FEAR_WORDS)) return SUBJECT_NIGHT_FEAR;
            return null;
        }
        if (EventLog.CRAFT.equals(e.category) || EventLog.SKILL.equals(e.category)) {
            // Only when the entry names a tool/structure we have a picture of.
            return thingSubjectNamedIn(lower);
        }
        if (EventLog.SHELTER.equals(e.category)) {
            // Only a finished shelter gets the picture — a failed attempt
            // ("worked on a shelter, but it is still not standing right")
            // is not the finished hut.
            if (lower.contains("finished")) return thingSubjectNamedIn(lower);
            return null;
        }
        // daily, thought, water, shelter, and anything else: no illustration.
        return null;
    }

    /** Injury words (health entries). Token-matched so "cut" never fires inside another word. */
    private static final String[] INJURY_WORDS = {
        "cut", "wound", "hurt", "injured", "broke", "broken",
        "sprain", "burn", "bite", "bitten", "fracture"
    };
    /** Argument/fight words (social entries). "argu" is matched separately as a substring. */
    private static final String[] ARGUMENT_WORDS = {
        "fight", "fighting", "shout", "shove", "swung", "clash"
    };
    /** Night/fear/alone words (mind entries). */
    private static final String[] NIGHT_FEAR_WORDS = {
        "night", "fear", "afraid", "alone", "lonely", "scared", "dark", "darkness", "frightened"
    };

    /** True when any word appears as a whole token in the lower-cased text. */
    private static boolean hasAnyToken(String lower, String[] words) {
        String padded = " " + lower.replaceAll("[^a-z0-9]+", " ") + " ";
        // Collapse the double spaces the replacement leaves behind.
        padded = padded.replaceAll("  +", " ");
        for (String w : words) {
            if (padded.contains(" " + w + " ")) return true;
        }
        return false;
    }

    /**
     * The manifest "thing" subject named in lower-cased text, if any —
     * checking both the subjects themselves and the display-name aliases
     * ("made a wooden spear" names the library's "Fishing spear").
     * Token-boundary matched, so "spear" never fires inside "desperate".
     */
    private static String thingSubjectNamedIn(String lower) {
        if (lower == null || lower.isEmpty()) return null;
        String padded = " " + lower.replaceAll("[^a-z0-9]+", " ").replaceAll("  +", " ") + " ";
        for (Map.Entry<String, String> a : THING_ALIASES.entrySet()) {
            String key = " " + a.getKey().replaceAll("[^a-z0-9]+", " ").trim() + " ";
            if (padded.contains(key)) return a.getValue();
        }
        for (String subject : THING_SUBJECTS) {
            String key = " " + subject.toLowerCase(Locale.US)
                    .replaceAll("[^a-z0-9]+", " ").trim() + " ";
            if (padded.contains(key)) return subject;
        }
        return null;
    }

    /** Manifest "thing" subjects (kept in sync with the library manifest). */
    private static final String[] THING_SUBJECTS = {
        "Fire pit", "Shelter", "Fishing spear", "Trap / snare",
        "Water collector", "Stone tool", "Woven basket", "Drying rack"
    };

    /**
     * Engine display name (normalized) -> manifest subject. Covers the names
     * whose wording differs from the subject, plus the subjects themselves so
     * thingSubjectNamedIn() only needs this one table.
     */
    private static final Map<String, String> THING_ALIASES = new HashMap<>();
    static {
        THING_ALIASES.put("fire pit", "Fire pit");
        THING_ALIASES.put("shelter", "Shelter");
        THING_ALIASES.put("lean to", "Shelter");
        THING_ALIASES.put("lean-to", "Shelter");
        THING_ALIASES.put("fishing spear", "Fishing spear");
        THING_ALIASES.put("wooden spear", "Fishing spear");
        THING_ALIASES.put("spear", "Fishing spear");
        THING_ALIASES.put("trap", "Trap / snare");
        THING_ALIASES.put("trap / snare", "Trap / snare");
        THING_ALIASES.put("snare", "Trap / snare");
        THING_ALIASES.put("water collector", "Water collector");
        THING_ALIASES.put("stone tool", "Stone tool");
        THING_ALIASES.put("sharp stone", "Stone tool");
        THING_ALIASES.put("woven basket", "Woven basket");
        THING_ALIASES.put("basket", "Woven basket");
        THING_ALIASES.put("drying rack", "Drying rack");
    }

    // ------------------------------------------------------------- manifest I/O

    private Entry manifestEntry(String key) {
        ensureLoaded();
        synchronized (loadLock) {
            if (manifest == null) return null;
            return manifest.get(key);
        }
    }

    /** Subjects of all "thing" entries in the merged manifest (for contains-match). */
    private String findThingSubjectContaining(String normalizedName) {
        ensureLoaded();
        synchronized (loadLock) {
            if (manifest == null) return null;
            for (Entry e : manifest.values()) {
                if (!"thing".equals(e.category)) continue;
                String subj = normalize(e.subject);
                if (subj.isEmpty()) continue;
                if (subj.contains(normalizedName) || normalizedName.contains(subj)) {
                    return e.subject;
                }
            }
        }
        return null;
    }

    /** Load + merge both manifests once (bundled first, downloaded overrides). */
    private void ensureLoaded() {
        synchronized (loadLock) {
            if (manifest != null) return;
            Map<String, Entry> merged = new HashMap<>();
            loadManifestInto(merged, readBundledManifestText(), true);
            loadManifestInto(merged, readOverlayManifestText(), false);
            manifest = merged;
        }
    }

    /** Parse one manifest's JSON text into the merged map (later wins on key clash). */
    private void loadManifestInto(Map<String, Entry> merged, String jsonText, boolean bundled) {
        if (jsonText == null || jsonText.isEmpty()) return;
        try {
            Map<String, Object> root = Json.parseObject(jsonText);
            List<Object> images = Json.list(root, "images");
            for (Object o : images) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) o;
                String category = Json.str(m, "category", "").trim();
                String subject = Json.str(m, "subject", "").trim();
                String file = Json.str(m, "file", "").trim();
                if (category.isEmpty() || subject.isEmpty() || file.isEmpty()) continue;
                if (!isSafeRelativePath(file)) continue;
                String key = manifestKey(category, subject);
                if (key == null) continue;
                merged.put(key, new Entry(category, subject, file, bundled));
            }
        } catch (Exception e) {
            // A bad manifest must never take the UI down; that source is skipped.
            Log.w(TAG, "ignoring unreadable " + (bundled ? "bundled" : "downloaded")
                    + " picture manifest", e);
        }
    }

    /** Reject absolute paths and ".." escapes (a downloaded manifest is untrusted input). */
    private static boolean isSafeRelativePath(String file) {
        if (file.startsWith("/") || file.startsWith("\\")) return false;
        String[] parts = file.split("[/\\\\]");
        for (String p : parts) {
            if ("..".equals(p)) return false;
        }
        return true;
    }

    private String readBundledManifestText() {
        InputStream in = null;
        try {
            in = appContext.getAssets().open(BUNDLED_MANIFEST_ASSET);
            return readAll(in);
        } catch (Exception e) {
            Log.w(TAG, "bundled picture manifest missing", e);
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private String readOverlayManifestText() {
        File f = new File(overlayDir, OVERLAY_MANIFEST_NAME);
        if (!f.isFile()) return null;
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            return readAll(in);
        } catch (Exception e) {
            Log.w(TAG, "downloaded picture manifest unreadable", e);
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        byte[] buf = new byte[8192];
        StringBuilder sb = new StringBuilder();
        int n;
        while ((n = in.read(buf)) != -1) {
            sb.append(new String(buf, 0, n, "UTF-8"));
        }
        return sb.toString();
    }

    private static void closeQuietly(InputStream in) {
        if (in == null) return;
        try { in.close(); } catch (IOException ignored) { /* best effort */ }
    }

    // ---------------------------------------------------------------- decoding

    /** Decode one manifest entry, sampled so the longest side is <= MAX_SIDE_PX. Null on failure. */
    private Bitmap decodeEntry(Entry e) {
        try {
            if (e.bundled) return decodeAsset(BUNDLED_PREFIX + e.file);
            return decodeFile(new File(overlayDir, e.file));
        } catch (Exception ex) {
            Log.w(TAG, "could not decode picture " + e.file, ex);
            return null;
        }
    }

    private Bitmap decodeAsset(String assetPath) {
        InputStream in = null;
        try {
            // Pass 1: bounds only.
            in = appContext.getAssets().open(assetPath);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, bounds);
            closeQuietly(in);
            in = null;
            int sample = sampleSize(bounds.outWidth, bounds.outHeight);
            if (sample <= 0) return null;
            // Pass 2: real decode.
            in = appContext.getAssets().open(assetPath);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (Exception e) {
            Log.w(TAG, "could not decode asset picture " + assetPath, e);
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private Bitmap decodeFile(File f) {
        try {
            if (!f.isFile()) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            int sample = sampleSize(bounds.outWidth, bounds.outHeight);
            if (sample <= 0) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Exception e) {
            Log.w(TAG, "could not decode downloaded picture " + f, e);
            return null;
        }
    }

    /** Power-of-two sample size so the longest side lands at or under MAX_SIDE_PX. */
    private static int sampleSize(int width, int height) {
        int longest = Math.max(width, height);
        if (longest <= 0) return -1;
        int sample = 1;
        while (longest / sample > MAX_SIDE_PX) sample *= 2;
        return sample;
    }

    // ------------------------------------------------------------------ helpers

    /** Manifest display name for a place (note: COVE is "Hidden cove", not "Cove"). */
    private static String placeDisplayName(Types.Place place) {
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
            case LAGOON: return "Lagoon";
            case BIRD_ROCKS: return "Bird rocks";
            case BAMBOO_GROVE: return "Bamboo grove";
            case IRONWOOD_STAND: return "Ironwood stand";
            case SWAMP: return "Swamp";
            case LAKE: return "Lake";
            case HIGH_PEAK: return "High peak";
            case NORTH_REEF: return "North reef";
            case SEA_CAVES: return "Sea caves";
            case ISLET: return "Islet";
            default: return "";
        }
    }

    private static String manifestKey(String category, String subject) {
        String c = normalize(category);
        String s = normalize(subject);
        if (c.isEmpty() || s.isEmpty()) return null;
        return c + "|" + s;
    }

    private static String normalize(String s) {
        if (s == null) return "";
        return s.trim().toLowerCase(Locale.US);
    }
}
