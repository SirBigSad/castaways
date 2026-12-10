package com.castaway.sim;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import com.castaway.sim.engine.Json;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The v1.3 Muse link — Drive bridge over the Storage Access Framework.
 *
 * <p>Transport decision (locked): SAF, NOT Google Sign-In / Drive REST.
 * The app is zero-dependency; bundling the Google Sign-In + Drive client
 * libraries by hand (no Gradle) would mean megabytes of jars, a Play
 * Services dependency and an untested auth flow, and a minimal REST client
 * would still need a Google Cloud OAuth client ID and a broad Drive scope.
 * SAF needs none of that: one folder pick
 * ({@link Intent#ACTION_OPEN_DOCUMENT_TREE} on the "Castaway Builds"
 * folder), a persisted URI permission, then read/write through the Drive
 * DocumentsProvider. No client ID, no tokens, no new permissions, no
 * network code in the app, offline-safe.
 *
 * <p>What is stored: exactly one thing — the picked folder's tree URI string
 * in SharedPreferences. No credentials, no tokens, no file IDs (SAF cannot
 * see Drive IDs; the request file refers to delivered pictures by filename).
 *
 * <p>Sync (all on a background thread, never the UI thread, never the
 * foreground service):
 * <ol>
 *   <li>Read {@code castaway-picture-requests.json} from the picked folder
 *       (create it if absent).</li>
 *   <li>Compute the missing pictures
 *       ({@link PictureRequests#computeMissing}) and merge them in —
 *       never clobbering entries the parent marked fulfilled.</li>
 *   <li>Write the merged request file back.</li>
 *   <li>List the folder for {@code castaway-pic-*.webp}; copy new ones into
 *       {@code getFilesDir()/pictures/}, append them to the overlay
 *       {@code manifest.json} (same schema as the bundled manifest), and
 *       call {@link PictureBook#reload()}.</li>
 * </ol>
 *
 * <p>Every SAF/IO call is try/catch + null-safe. Any failure logs, is
 * recorded as a quiet error string for the home-page card, and is otherwise
 * silent — the sim never blocks and never crashes because of pictures.
 * If Drive's provider refuses the tree pick on a device, the user gets a
 * clear in-app message (see {@link #PICKER_REFUSED_MESSAGE}) and the app
 * keeps working exactly as v1.2 (bundled pictures only).
 */
public final class DriveLink {

    private static final String TAG = "DriveLink";

    /** The Drive folder the user picks (created by the v1.0 integration). */
    public static final String DRIVE_FOLDER_ID = "1TlRhdFuNfVX5KxdLRQPjOx8yce43rOy5";

    /** Shown when the folder picker itself cannot be opened or refuses. */
    public static final String PICKER_REFUSED_MESSAGE =
            "The Drive folder picker would not open on this phone — Drive may not "
            + "allow folder access here. Pictures already in the app still work, "
            + "and new ones can be added in a future update. You can try again later.";

    /** How often a sync may run while the app is open (at most once an hour). */
    public static final long SYNC_INTERVAL_MS = 3600_000L;

    private static final String PREFS_NAME = "castaway-drive";
    private static final String KEY_TREE_URI = "tree_uri";
    private static final String KEY_LAST_SYNC_MS = "last_sync_ms";
    private static final String KEY_LAST_ERROR = "last_error";

    private static final String OVERLAY_DIR_NAME = "pictures";
    private static final String OVERLAY_MANIFEST_NAME = "manifest.json";

    /** One sync at a time: a second caller gets a quiet no-op result. */
    private static final AtomicBoolean SYNC_RUNNING = new AtomicBoolean(false);

    private DriveLink() {}

    /** Result of one sync attempt. Never throws; {@link #error} is null on success. */
    public static final class SyncResult {
        /** False when no folder was ever linked. */
        public final boolean linked;
        /** True when a folder was linked but its permission is gone. */
        public final boolean linkLost;
        /** New request entries written to the request file. */
        public final int requestsAdded;
        /** Pending requests whose picture file was found and marked fulfilled. */
        public final int requestsFulfilled;
        /** New picture files copied into the overlay folder. */
        public final int picturesDownloaded;
        /** Human-readable problem, or null when the sync succeeded. */
        public final String error;

        public SyncResult(boolean linked, boolean linkLost, int requestsAdded,
                          int requestsFulfilled, int picturesDownloaded, String error) {
            this.linked = linked;
            this.linkLost = linkLost;
            this.requestsAdded = requestsAdded;
            this.requestsFulfilled = requestsFulfilled;
            this.picturesDownloaded = picturesDownloaded;
            this.error = error;
        }

        public boolean ok() { return error == null; }

        static SyncResult notLinked() {
            return new SyncResult(false, false, 0, 0, 0, null);
        }

        static SyncResult failure(boolean linked, boolean linkLost, String error) {
            return new SyncResult(linked, linkLost, 0, 0, 0, error);
        }
    }

    // ------------------------------------------------------------ link state

    /** The folder-picker intent. Caller catches ActivityNotFoundException. */
    public static Intent createFolderPickerIntent() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        return intent;
    }

    /**
     * Handle the folder-picker result. Persists the permission and stores
     * the tree URI (the ONLY thing stored). Returns false — with the reason
     * recorded for the home-page card — when the pick cannot be kept.
     */
    public static boolean onFolderPicked(Context ctx, Intent data) {
        if (ctx == null || data == null || data.getData() == null) {
            setLastError(ctx, PICKER_REFUSED_MESSAGE);
            return false;
        }
        Uri treeUri = data.getData();
        try {
            int flags = data.getFlags()
                    & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            ctx.getContentResolver().takePersistableUriPermission(treeUri, flags);
            prefs(ctx).edit()
                    .putString(KEY_TREE_URI, treeUri.toString())
                    .remove(KEY_LAST_ERROR)
                    .putLong(KEY_LAST_SYNC_MS, 0L) // fresh link: sync right away
                    .apply();
            Log.i(TAG, "Drive folder linked: " + treeUri);
            return true;
        } catch (Exception e) {
            // SecurityException when the provider refuses a persistable grant
            // (some providers do) — fail gracefully with a clear message.
            Log.w(TAG, "could not keep Drive folder permission", e);
            setLastError(ctx, PICKER_REFUSED_MESSAGE);
            return false;
        }
    }

    /** True when a folder was picked and stored. */
    public static boolean isLinked(Context ctx) {
        return treeUriString(ctx) != null;
    }

    /**
     * True when a folder is stored but the persisted URI permission is gone
     * (user revoked it in Drive / system settings, or the provider dropped
     * it). The stored URI is kept so the UI can offer a re-link.
     */
    public static boolean isPermissionLost(Context ctx) {
        String stored = treeUriString(ctx);
        if (stored == null) return false;
        try {
            Uri uri = Uri.parse(stored);
            for (UriPermission p : ctx.getContentResolver().getPersistedUriPermissions()) {
                if (uri.equals(p.getUri()) && p.isReadPermission() && p.isWritePermission()) {
                    return false;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "persisted-permission check failed", e);
        }
        return true;
    }

    /** The last sync problem for the home-page card, or null. */
    public static String linkError(Context ctx) {
        SharedPreferences p = prefs(ctx);
        return p == null ? null : p.getString(KEY_LAST_ERROR, null);
    }

    /** Record that the folder picker itself refused to open (see
     *  {@link #PICKER_REFUSED_MESSAGE}) so the home-page card can say so. */
    public static void recordPickerRefused(Context ctx) {
        setLastError(ctx, PICKER_REFUSED_MESSAGE);
    }

    /** Forget the link entirely (user action or unrecoverable state). */
    public static void clearLink(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (p == null) return;
        String stored = p.getString(KEY_TREE_URI, null);
        if (stored != null) {
            try {
                ctx.getContentResolver().releasePersistableUriPermission(
                        Uri.parse(stored),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) { /* already gone */ }
        }
        p.edit().remove(KEY_TREE_URI).remove(KEY_LAST_ERROR)
                .putLong(KEY_LAST_SYNC_MS, 0L).apply();
    }

    /** Epoch ms of the last successful sync (0 = never). */
    public static long lastSyncMs(Context ctx) {
        SharedPreferences p = prefs(ctx);
        return p == null ? 0L : p.getLong(KEY_LAST_SYNC_MS, 0L);
    }

    /** True when a sync is due: linked, permission held, and the last
     *  successful sync was over an hour ago (or never). */
    public static boolean shouldSync(Context ctx) {
        if (!isLinked(ctx) || isPermissionLost(ctx)) return false;
        long last = lastSyncMs(ctx);
        return last == 0L || System.currentTimeMillis() - last >= SYNC_INTERVAL_MS;
    }

    private static void setLastError(Context ctx, String error) {
        SharedPreferences p = prefs(ctx);
        if (p != null) p.edit().putString(KEY_LAST_ERROR, error).apply();
    }

    private static void clearLastError(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (p != null) p.edit().remove(KEY_LAST_ERROR).apply();
    }

    private static String treeUriString(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (p == null) return null;
        String s = p.getString(KEY_TREE_URI, null);
        return (s == null || s.isEmpty()) ? null : s;
    }

    private static SharedPreferences prefs(Context ctx) {
        if (ctx == null) return null;
        return ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ sync

    /**
     * One sync pass. Call on a background thread, never the UI thread and
     * never from the foreground service. The sim is read only while holding
     * {@link SimStore#LOCK} (in-memory manifest lookups, no I/O); all SAF
     * and file I/O happens outside the lock. Never throws. A sync already
     * running returns a quiet no-op result.
     */
    public static SyncResult sync(Context ctx, com.castaway.sim.engine.Sim sim) {
        if (!SYNC_RUNNING.compareAndSet(false, true)) {
            return new SyncResult(true, false, 0, 0, 0, null);
        }
        try {
            return syncInternal(ctx, sim);
        } finally {
            SYNC_RUNNING.set(false);
        }
    }

    private static SyncResult syncInternal(Context ctx, com.castaway.sim.engine.Sim sim) {
        if (ctx == null) return SyncResult.failure(false, false, "No context for sync.");
        Context appCtx = ctx.getApplicationContext();
        String stored = treeUriString(appCtx);
        if (stored == null) return SyncResult.notLinked();
        if (isPermissionLost(appCtx)) {
            String msg = "The Drive folder link was lost — the folder permission is gone. "
                    + "Tap to re-link the folder.";
            setLastError(appCtx, msg);
            return SyncResult.failure(true, true, msg);
        }
        Uri treeUri;
        try {
            treeUri = Uri.parse(stored);
        } catch (Exception e) {
            Log.w(TAG, "stored Drive folder URI is invalid", e);
            String msg = "The stored Drive folder link is no longer valid. Tap to re-link it.";
            setLastError(appCtx, msg);
            return SyncResult.failure(true, true, msg);
        }

        try {
            // 1. List the folder (display name -> document id).
            Map<String, String> children = listChildren(appCtx, treeUri);
            if (children == null) {
                String msg = "Drive would not open the linked folder. Check the connection "
                        + "and try again — pictures already in the app still work.";
                setLastError(appCtx, msg);
                return SyncResult.failure(true, false, msg);
            }

            // 2. Read the request file (absent = no requests yet). A file
            //    that exists but cannot be read — or is not request JSON at
            //    all (torn write) — aborts the sync: writing back a merged
            //    list built from "no requests" would clobber the parent's
            //    entries, including fulfilled ones.
            List<PictureRequests.Request> existing = new ArrayList<>();
            String requestDocId = children.get(PictureRequests.REQUEST_FILE_NAME);
            if (requestDocId != null) {
                String text = readDocument(appCtx, treeUri, requestDocId);
                if (text == null
                        || (!text.trim().isEmpty() && !text.contains("\"requests\""))) {
                    String msg = "The picture request file in Drive could not be read. "
                            + "Nothing was changed — try syncing again later.";
                    setLastError(appCtx, msg);
                    return SyncResult.failure(true, false, msg);
                }
                existing = PictureRequests.parseRequests(text);
            }

            // 3. Compute the missing pictures. Warm the manifest first (I/O,
            //    outside the lock), then scan under the lock — the adapter
            //    only does manifest lookups, no decodes, no I/O.
            PictureBook book = PictureBook.get(appCtx);
            try { book.islandImage(); } catch (Exception ignored) { /* pictures optional */ }
            final PictureBook fb = book;
            PictureRequests.Pictures adapter = new PictureRequests.Pictures() {
                @Override public boolean hasPortrait(String fullName) {
                    try { return fb.hasImage("portrait", fullName); }
                    catch (Exception e) { return true; }
                }
                @Override public boolean hasPlace(com.castaway.sim.engine.Types.Place place) {
                    try { return fb.hasImage("place", PictureRequests.placeDisplayName(place)); }
                    catch (Exception e) { return true; }
                }
                @Override public boolean hasThing(String subject) {
                    try { return fb.hasThingImage(subject); }
                    catch (Exception e) { return true; }
                }
                @Override public boolean hasEventPicture(String subject) {
                    try { return fb.hasEventPicture(subject); }
                    catch (Exception e) { return true; }
                }
                @Override public String eventSubject(com.castaway.sim.engine.EventLog.Entry e) {
                    try { return PictureBook.eventSubject(e); }
                    catch (Exception ex) { return null; }
                }
            };
            List<PictureRequests.Request> missing;
            synchronized (SimStore.LOCK) {
                missing = PictureRequests.computeMissing(sim, adapter, System.currentTimeMillis());
            }
            List<PictureRequests.Request> merged =
                    PictureRequests.merge(existing, missing);
            int added = merged.size() - existing.size();

            // 4. A pending request whose picture file is now in the folder
            //    is fulfilled — mark it (same values the parent would write).
            int fulfilled = 0;
            String nowUtc = PictureRequests.formatUtc(System.currentTimeMillis());
            for (PictureRequests.Request r : merged) {
                if (!PictureRequests.STATUS_PENDING.equals(r.status)) continue;
                String fileName = PictureRequests.fulfilledFileName(r.id);
                if (children.containsKey(fileName)) {
                    r.status = PictureRequests.STATUS_FULFILLED;
                    r.fulfilledFile = fileName;
                    r.fulfilledAt = nowUtc;
                    fulfilled++;
                }
            }

            // 5. Write the request file back when anything changed.
            boolean requestsChanged = added > 0 || fulfilled > 0;
            if (requestsChanged) {
                String json = PictureRequests.toRequestJson(merged);
                if (requestDocId != null) {
                    if (!writeDocument(appCtx, treeUri, requestDocId, json)) {
                        String msg = "Could not write the picture request file to Drive.";
                        setLastError(appCtx, msg);
                        return SyncResult.failure(true, false, msg);
                    }
                } else {
                    String newId = createDocument(appCtx, treeUri,
                            "application/json", PictureRequests.REQUEST_FILE_NAME);
                    if (newId == null || !writeDocument(appCtx, treeUri, newId, json)) {
                        String msg = "Could not create the picture request file in Drive.";
                        setLastError(appCtx, msg);
                        return SyncResult.failure(true, false, msg);
                    }
                    children.put(PictureRequests.REQUEST_FILE_NAME, newId);
                }
            }

            // 6. Download new delivered pictures into the overlay folder.
            Map<String, PictureRequests.Request> byId = new HashMap<>();
            for (PictureRequests.Request r : merged) byId.put(r.id, r);
            File overlayDir = new File(appCtx.getFilesDir(), OVERLAY_DIR_NAME);
            if (!overlayDir.isDirectory() && !overlayDir.mkdirs()) {
                Log.w(TAG, "could not create pictures overlay dir");
            }
            List<PictureRequests.Request> downloaded = new ArrayList<>();
            List<String> downloadedFiles = new ArrayList<>();
            for (Map.Entry<String, String> child : children.entrySet()) {
                String fileName = child.getKey();
                String id = PictureRequests.idFromFileName(fileName);
                if (id == null) continue;
                PictureRequests.Request req = byId.get(id);
                if (req == null) continue; // unknown picture: no manifest subject known
                File local = new File(overlayDir, fileName);
                long remoteSize = documentSize(appCtx, treeUri, child.getValue());
                if (local.isFile() && remoteSize >= 0 && local.length() == remoteSize) {
                    continue; // already have this exact file
                }
                if (copyDocumentToFile(appCtx, treeUri, child.getValue(), local)) {
                    downloaded.add(req);
                    downloadedFiles.add(fileName);
                }
            }

            // 7. Append the new pictures to the overlay manifest and reload.
            if (!downloaded.isEmpty()) {
                appendToOverlayManifest(overlayDir, downloaded, downloadedFiles);
                try { book.reload(); } catch (Exception ignored) { /* next lookup reloads */ }
            }

            clearLastError(appCtx);
            prefs(appCtx).edit().putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis()).apply();
            Log.i(TAG, "Drive picture sync: +" + added + " requests, " + fulfilled
                    + " fulfilled, " + downloaded.size() + " pictures");
            return new SyncResult(true, false, added, fulfilled, downloaded.size(), null);
        } catch (Exception e) {
            // Any SAF/IO surprise: log it, record a quiet error, never throw.
            Log.w(TAG, "Drive picture sync failed", e);
            String msg = "Picture sync hit a problem (" + e.getClass().getSimpleName()
                    + "). Pictures already in the app still work.";
            setLastError(appCtx, msg);
            return SyncResult.failure(true, false, msg);
        }
    }

    // ------------------------------------------------------- overlay manifest

    /**
     * Merge downloaded pictures into {@code getFilesDir()/pictures/manifest.json}
     * (same {"images":[{"category","subject","file","depicts"}]} schema as the
     * bundled manifest). Existing overlay entries survive; a downloaded entry
     * with the same (category, subject) replaces the old one. Atomic-ish:
     * write tmp, then rename.
     */
    private static void appendToOverlayManifest(File overlayDir,
                                                List<PictureRequests.Request> requests,
                                                List<String> fileNames) {
        File manifest = new File(overlayDir, OVERLAY_MANIFEST_NAME);
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        if (manifest.isFile()) {
            try {
                String text = readFileUtf8(manifest);
                Map<String, Object> root = Json.parseObject(text);
                for (Object o : Json.list(root, "images")) {
                    if (!(o instanceof Map)) continue;
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) o;
                    String key = PictureRequests.dedupKey(
                            Json.str(m, "category", ""), Json.str(m, "subject", ""));
                    if (!key.equals("|")) byKey.put(key, m);
                }
            } catch (Exception e) {
                Log.w(TAG, "overlay manifest unreadable; rebuilding from downloads", e);
                byKey.clear();
            }
        }
        for (int i = 0; i < requests.size(); i++) {
            PictureRequests.Request r = requests.get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("category", r.category);
            m.put("subject", r.subject);
            m.put("file", fileNames.get(i));
            m.put("depicts", r.description);
            byKey.put(PictureRequests.dedupKey(r.category, r.subject), m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("images", new ArrayList<>(byKey.values()));
        String json = Json.stringify(root);
        File tmp = new File(overlayDir, OVERLAY_MANIFEST_NAME + ".tmp");
        try {
            writeFileUtf8(tmp, json);
            if (!tmp.renameTo(manifest)) {
                // renameTo can fail across filesystems; same dir, so fall back to copy.
                writeFileUtf8(manifest, json);
                tmp.delete();
            }
        } catch (Exception e) {
            Log.w(TAG, "could not write overlay manifest", e);
        }
    }

    // ------------------------------------------------------------- SAF helpers

    /**
     * Children of the tree root: display name -> document id. Null when the
     * folder cannot be listed at all (provider refused, permission gone).
     */
    private static Map<String, String> listChildren(Context ctx, Uri treeUri) {
        ContentResolver resolver = ctx.getContentResolver();
        Uri childrenUri;
        try {
            childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                    treeUri, DocumentsContract.getTreeDocumentId(treeUri));
        } catch (Exception e) {
            Log.w(TAG, "bad tree URI", e);
            return null;
        }
        Map<String, String> out = new HashMap<>();
        Cursor c = null;
        try {
            c = resolver.query(childrenUri,
                    new String[]{
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null);
            if (c == null) return null;
            int idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            if (idCol < 0 || nameCol < 0) return null;
            while (c.moveToNext()) {
                String id = c.getString(idCol);
                String name = c.getString(nameCol);
                if (id != null && name != null) out.put(name, id);
            }
            return out;
        } catch (Exception e) {
            Log.w(TAG, "could not list Drive folder children", e);
            return null;
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { /* best effort */ }
        }
    }

    /** Size of one child document, or -1 when unknown. */
    private static long documentSize(Context ctx, Uri treeUri, String docId) {
        ContentResolver resolver = ctx.getContentResolver();
        Uri docUri;
        try {
            docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
        } catch (Exception e) {
            return -1;
        }
        Cursor c = null;
        try {
            c = resolver.query(docUri,
                    new String[]{DocumentsContract.Document.COLUMN_SIZE},
                    null, null, null);
            if (c != null && c.moveToFirst()) {
                int col = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
                if (col >= 0) return c.getLong(col);
            }
        } catch (Exception ignored) { /* unknown size: copy anyway */ }
        finally {
            if (c != null) try { c.close(); } catch (Exception ignored) { /* best effort */ }
        }
        return -1;
    }

    private static String readDocument(Context ctx, Uri treeUri, String docId) {
        ContentResolver resolver = ctx.getContentResolver();
        InputStream in = null;
        try {
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
            in = resolver.openInputStream(docUri);
            if (in == null) return null;
            return readAllUtf8(in);
        } catch (Exception e) {
            Log.w(TAG, "could not read Drive document " + docId, e);
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { /* best effort */ }
        }
    }

    /** Overwrite a document's contents (truncate). False on any failure. */
    private static boolean writeDocument(Context ctx, Uri treeUri, String docId, String text) {
        ContentResolver resolver = ctx.getContentResolver();
        OutputStream out = null;
        try {
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
            out = resolver.openOutputStream(docUri, "wt");
            if (out == null) return false;
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "could not write Drive document " + docId, e);
            return false;
        } finally {
            if (out != null) try { out.close(); } catch (Exception ignored) { /* best effort */ }
        }
    }

    /** Create a child document under the tree root; returns its document id, or null. */
    private static String createDocument(Context ctx, Uri treeUri, String mimeType, String name) {
        ContentResolver resolver = ctx.getContentResolver();
        try {
            Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri, DocumentsContract.getTreeDocumentId(treeUri));
            Uri created = DocumentsContract.createDocument(resolver, parentUri, mimeType, name);
            if (created == null) return null;
            return DocumentsContract.getDocumentId(created);
        } catch (Exception e) {
            Log.w(TAG, "could not create Drive document " + name, e);
            return null;
        }
    }

    /** Copy one Drive document's bytes into a local file (overwrite). False on failure. */
    private static boolean copyDocumentToFile(Context ctx, Uri treeUri, String docId, File dest) {
        ContentResolver resolver = ctx.getContentResolver();
        InputStream in = null;
        OutputStream out = null;
        try {
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
            in = resolver.openInputStream(docUri);
            if (in == null) return false;
            File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory()) parent.mkdirs();
            out = new FileOutputStream(dest);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            out.flush();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "could not download Drive document " + docId, e);
            return false;
        } finally {
            if (out != null) try { out.close(); } catch (Exception ignored) { /* best effort */ }
            if (in != null) try { in.close(); } catch (Exception ignored) { /* best effort */ }
        }
    }

    // -------------------------------------------------------------- file I/O

    private static String readAllUtf8(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String readFileUtf8(File f) throws java.io.IOException {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            return readAllUtf8(in);
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { /* best effort */ }
        }
    }

    private static void writeFileUtf8(File f, String text) throws java.io.IOException {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(f);
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } finally {
            if (out != null) try { out.close(); } catch (Exception ignored) { /* best effort */ }
        }
    }
}
