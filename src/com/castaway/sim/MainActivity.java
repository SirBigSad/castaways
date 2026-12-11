package com.castaway.sim;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;


import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;








import android.util.Log;

import android.view.MotionEvent;
import android.view.View;

import android.view.inputmethod.InputMethodManager;


import android.util.TypedValue;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;



import com.castaway.sim.engine.Ecology;













import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Faction;

import com.castaway.sim.engine.FoodItem;





import com.castaway.sim.engine.Island;











import com.castaway.sim.engine.Person;


import com.castaway.sim.engine.Play;

import com.castaway.sim.engine.Sim;


import com.castaway.sim.engine.Structure;


import com.castaway.sim.engine.Tool;

import com.castaway.sim.engine.Types;


import java.util.ArrayList;




import java.util.HashSet;
import java.util.List;
import java.util.Locale;

import java.util.Set;

/**
 * Castaway wiki UI — a living wiki over the island simulation.
 *
 * <p>Single Activity, manual page stack, framework Views only. Every person,
 * place, faction, tool and food store is a page; every name is a quick link.
 * The visible page re-renders every 10 seconds and on resume so the wiki
 * rewrites itself as the sim ticks.
 *
 * <p>All reads of the world happen under {@link SimStore#LOCK}. Rendering is
 * kept short (view building only, no I/O) so the service tick is never
 * blocked for long. Catch-up ({@link SimStore#advanceToNow()}) runs on a
 * background thread on open and on resume, before rendering.
 */
public class MainActivity extends Activity {
    private static final String TAG = "MainActivity";
    private static final long REFRESH_MS = 10_000;
    /** True while a live clock step is running off the UI thread. */
    private volatile boolean steppingClock;
    /** True while the app is on screen (no news alerts then). */
    static volatile boolean inFront;
    private static final int NOTIF_REQUEST = 1001;
    private static final int DRIVE_FOLDER_REQUEST = 1002;

    // ------------------------------------------------------------------ pages

    private static final int HOME = 0, PERSON = 1, PLACE = 2, FACTION = 3,
            TOOL = 4, FOOD = 5, CAMP = 6, LOG = 7, ESCAPE = 8, KNOWLEDGE = 9,
            PAST = 10, BEYOND = 11, WORKS = 12, PLAY = 13, MIND = 14, SKY = 15, ARRIVALS = 16, ECOLOGY = 17,
            CIVILIZATION = 18, SACRED = 19, NEW_PEOPLE = 20, WAR_SHADOW = 21,
            SEA_SKY = 22, INVISIBLE = 23, ARCHIVE = 24, WORLD_MOVING_ON = 25,
            FOOD_PRESERVING = 26, FIRE_KEEPING = 27,
            // v1.9.1 longevity: 26-27 are L1/L2 (foodfire worker); 28-29 are L3/L4.
            TREATMENT = 28, PAIRS = 29;

    private static final class Page {
        final int kind;
        final int id;          // person id / faction id / tool index
        /** Where this page was scrolled to when the user left it. */
        int savedScroll;
        final Types.Place place;
        Page(int kind) { this(kind, -1, null); }
        Page(int kind, int id) { this(kind, id, null); }
        Page(int kind, Types.Place place) { this(kind, -1, place); }
        private Page(int kind, int id, Types.Place place) {
            this.kind = kind; this.id = id; this.place = place;
        }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Page)) return false;
            Page p = (Page) o;
            return kind == p.kind && id == p.id && place == p.place;
        }
    }

    private static final class SearchHit {
        final String label, sub;
        /** Key number for the Codex search row (doc 5.6), may be null. */
        final String keyNumber;
        final Page page;
        SearchHit(String label, String sub, Page page, String keyNumber) {
            this.label = label; this.sub = sub; this.page = page; this.keyNumber = keyNumber;
        }
    }


    // ------------------------------------------------------------------ state

    private final List<Page> stack = new ArrayList<>();
    /** Codex navigation contract (v1.8.6): the renderers talk to the
     *  activity only through this; built in onCreate before buildRoot. */
    private CodexNav codexNav;
    /** Bottom tab bar (rebuilt per render for the active highlight). */
    private LinearLayout tabBar;
    /** World callbacks for the Codex tab's World section (v1.8.9 —
     *  the old dock overflow's home) — built in buildRoot. */
    private CodexWorld.WorldControls worldControls;
    private LinearLayout content;
    private ScrollView mainScroll;
    /** Pinned "Day N" bar above the ScrollView (v1.8.11, Log page only):
     *  built once in buildRoot, outside {@code content}, so the 10 s
     *  re-render never rebuilds it; hidden on every other page. */
    private TextView stickyDayBar;
                private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean ready;
    private boolean paused;
    /** "While you were away" text captured once per launch (null on first run). */
    private String awaySummary;
    /** Drive picture-link state, cached (see refreshDriveLinkState). Read by
     *  renderCurrent / CodexIsland; refreshed outside SimStore.LOCK because
     *  the permission check is a Binder call, which must never run under
     *  the sim lock. */
    private boolean driveLinked;
    private boolean driveLinkLost;
    private String driveLinkError;
    private long driveLinkStateMs;
    /** Detail panel under the body diagram on person pages (rebuilt on tap). */
        
    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            if (!paused && ready && !steppingClock) {
                // v2.0: while the app is open the island moves with every
                // refresh (about a minute and a half of island time each),
                // instead of jumping ten minutes when the service ticks.
                steppingClock = true;
                new Thread(new Runnable() {
                    @Override public void run() {
                        try { SimStore.advanceToNow(); }
                        catch (Exception e) { Log.e(TAG, "live step failed", e); }
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                steppingClock = false;
                                // Never re-render under the user's fingers while they
                                // search: it would rebuild the input and drop the keyboard.
                                if (!paused && ready && !isSearchTabTop()) renderCurrent();
                            }
                        });
                    }
                }, "castaway-live-step").start();
            }
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    /** True when the top page is the Search tab. */
    private boolean isSearchTabTop() {
        return !stack.isEmpty()
                && stack.get(stack.size() - 1).kind == CodexNav.PAGE_SEARCH;
    }

    // -------------------------------------------------------------- lifecycle

    /**
     * Text size (v1.8.11): applies the Settings text-size pref
     * ({@link CodexPrefs#getTextScale}, Small 0.9 / Default 1.0 /
     * Large 1.15) as the base context's fontScale, so it scales ALL
     * sp text app-wide, existing screens included. Runs before
     * onCreate, so the activity is created with the scale already in
     * place; no configChanges entry is needed (fontScale is not one
     * of the handled changes, and the pref only changes while the
     * Settings sheet is open — a fresh activity creation, i.e. the
     * next launch, picks the new value up; the Settings pick itself
     * does not recreate the activity, so it must not dismiss the
     * sheet mid-pick).
     */
    @Override
    protected void attachBaseContext(Context newBase) {
        // Always applied, Default included: the pref's 1.0 is an
        // explicit scale, not "follow the system font size", so a
        // phone-wide large-text setting must not leak through when
        // the user picked Default here.
        Configuration config = new Configuration(
                newBase.getResources().getConfiguration());
        config.fontScale = CodexPrefs.getTextScale(newBase);
        super.attachBaseContext(newBase.createConfigurationContext(config));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Safety net: CastawayApp already inits SimStore, but a test harness
        // or a process that skipped the Application class must not crash us.
        SimStore.init(this);
        startSimService();

        codexNav = buildCodexNav();
        setContentView(buildRoot());
        showLoading();

        // Catch-up on a background thread (a long absence can take seconds),
        // then capture the away-summary and render. advanceToNow() runs BEFORE
        // rendering so the summary reflects caught-up state.
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    SimStore.advanceToNow();
                    SimStore.save();
                } catch (Exception e) {
                    Log.e(TAG, "catch-up failed", e);
                }
                // Warm the picture library off the UI thread so the first
                // render never pays for manifest I/O or the hero decode.
                // Never throws; a missing library just means no pictures.
                try { PictureBook.get(MainActivity.this).islandImage(); }
                catch (Exception ignored) { /* pictures are optional */ }
                runOnUiThread(new Runnable() {
                    @Override public void run() { onWorldReady(); }
                });
            }
        }).start();

        maybeRequestNotificationPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        inFront = true;
        handler.postDelayed(refreshRunnable, REFRESH_MS);
        // v2.0: away for half an hour or more (five island hours)? Offer a catch-up.
        try {
            long left = SimStore.lastViewedMs();
            if (ready && left > 0 && Screens.catchUpFromMs == 0
                    && System.currentTimeMillis() - left >= 30 * 60_000L) {
                Screens.catchUpFromMs = left;
            }
        } catch (Exception ignored) { }
        if (ready) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        SimStore.advanceToNow();
                        SimStore.save();
                    } catch (Exception e) {
                        Log.e(TAG, "resume catch-up failed", e);
                    }
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (!isSearchTabTop()) renderCurrent();
                        }
                    });
                }
            }).start();
            maybeSyncPictures();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
        inFront = false;
        handler.removeCallbacks(refreshRunnable);
        // v2.0: remember when the user left, so the next visit can say
        // what happened since -- but only after a visit long enough to
        // have read the last catch-up.
        // An unread catch-up keeps its starting point until "Got it".
        if (ready && Screens.catchUpFromMs == 0) {
            try { SimStore.markViewed(); } catch (Exception ignored) { }
        }
    }

    @Override
    public void onBackPressed() {
        if (isSearchTabTop() && !CodexSearch.query().isEmpty()) {
            CodexSearch.setQuery("");
            renderCurrent();
            return;
        }
        if (stack.size() > 1) {
            stack.remove(stack.size() - 1);
            pendingScroll = stack.get(stack.size() - 1).savedScroll;
            renderCurrent();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------- chrome / UI

    private LinearLayout rootLayout;
    /** v1.6.2: the hamburger in the top bar (opens the Pages menu). */
        private View buildRoot() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Ui.BG);

        // v1.6: window insets (Pedro, first real-device feedback) — on
        // Android 15 (targetSdk 35) edge-to-edge is enforced, so the
        // window draws under the status bar and the top bar was clipped
        // by it. The Codex content keeps a base top padding plus the
        // status-bar inset; the tab bar keeps its base bottom padding
        // plus the navigation-bar inset, so neither sits under a system
        // bar. Framework-only, no AndroidX: API 30+ reads the insets,
        // older APIs use the (deprecated but working) system-window
        // insets. If insets never arrive the base padding stands.
        final int contentPadH = CodexTheme.dp(this, CodexTheme.SPACE_16);
        final int contentPadTop = CodexTheme.dp(this, CodexTheme.SPACE_4);
        final int contentPadBottom = CodexTheme.dp(this, CodexTheme.SPACE_24);
        rootLayout.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View v,
                    android.view.WindowInsets insets) {
                int statusTop;
                int navBottom;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    statusTop = insets.getInsets(
                            android.view.WindowInsets.Type.statusBars()).top;
                    navBottom = insets.getInsets(
                            android.view.WindowInsets.Type.navigationBars()).bottom;
                } else {
                    statusTop = insets.getSystemWindowInsetTop();
                    navBottom = insets.getSystemWindowInsetBottom();
                }
                insetTop = statusTop;
                insetBottom = navBottom;
                if (content != null && !stack.isEmpty()) {
                    applyContentPadding(stack.get(stack.size() - 1).kind);
                }
                if (tabBar != null) tabBar.setPadding(0, 0, 0, navBottom);
                return insets;
            }
        });

        // Pinned "Day N" bar (v1.8.11, Log page only): a label, not a
        // sentence. Lives in the root layout above the ScrollView, so
        // the 10 s content rebuild never touches it; hidden unless the
        // Log page is on top and the user has scrolled past a day
        // header (see updateStickyDayHeader).
        stickyDayBar = new TextView(this);
        stickyDayBar.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
        CodexTheme.setFace(stickyDayBar, CodexTheme.label(this));
        stickyDayBar.setTextColor(CodexTheme.TEXT_MUTED);
        stickyDayBar.setLetterSpacing(CodexTheme.LETTER_SPACING_LABEL);
        stickyDayBar.setBackgroundColor(CodexTheme.BG_SURFACE);
        stickyDayBar.setPadding(CodexTheme.dp(this, CodexTheme.SCREEN_PADDING),
                CodexTheme.dp(this, CodexTheme.SPACE_8),
                CodexTheme.dp(this, CodexTheme.SCREEN_PADDING),
                CodexTheme.dp(this, CodexTheme.SPACE_8));
        stickyDayBar.setVisibility(View.GONE);
        rootLayout.addView(stickyDayBar);

        // Main content.
        mainScroll = new ScrollView(this);
        mainScroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(contentPadH, contentPadTop, contentPadH, contentPadBottom);
        mainScroll.addView(content);
        mainScroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override public void onScrollChange(View v, int scrollX, int scrollY,
                    int oldScrollX, int oldScrollY) {
                updateStickyDayHeader();
            }
        });
        // Swipe between survivors at the ScrollView level (v1.8.11):
        // a horizontal fling (|dx| > 120dp, |dy| < 60dp) on a person
        // page moves to the previous/next person in sim.people order,
        // clamped at the ends (no wrap). Returns false throughout, so
        // vertical scrolling is unaffected; the listener only sees
        // gestures that reach the ScrollView itself (a swipe starting
        // on a tappable link is delivered to that link instead), so
        // chunk F's content-level listener stays as the fallback.
        mainScroll.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getX();
                        downY = e.getY();
                        return false;
                    case MotionEvent.ACTION_UP: {
                        float dx = e.getX() - downX;
                        float dy = e.getY() - downY;
                        if (Math.abs(dy) > CodexTheme.dp(MainActivity.this, 60)
                                || Math.abs(dx) <= CodexTheme.dp(MainActivity.this, 120)) {
                            return false;
                        }
                        swipeToSibling(dx < 0 ? 1 : -1);
                        return false;
                    }
                    default:
                        return false;
                }
            }
        });
        rootLayout.addView(mainScroll);

        // World controls (v1.8.9): the old dock overflow's actions
        // (seed, reset, save, load) now live in the Codex tab's World
        // section (CodexWorld) — the Control dock itself is gone at
        // Pedro's request ("We can get rid of the time change bar"),
        // and the sim runs in real time, always, so there are no
        // speed callbacks at all anymore.
        worldControls = new CodexWorld.WorldControls() {
            @Override public String seedText() {
                return String.valueOf(SimStore.seed());
            }

            @Override public void saveNow() { SimStore.save(); }

            @Override public boolean reloadWorld() {
                boolean ok = SimStore.reload();
                if (ok) renderCurrent();
                return ok;
            }

            @Override public void resetWorld() {
                SimStore.resetWorld();
                awaySummary = null; // fresh world: welcome card instead
                codexNav.showToast("New world started.");
                navigateHome();
                // navigateHome returns to the top without re-rendering
                // when already home; a reset must still redraw the
                // fresh world, so render explicitly.
                renderCurrent();
            }

            @Override public void resetWorldWithSeed(long seed) {
                SimStore.resetWorld(seed);
                awaySummary = null; // fresh world: welcome card instead
                codexNav.showToast("New world started.");
                navigateHome();
                renderCurrent();
            }
        };

        // Bottom tab bar (v1.8.6): Island, Survivors, Log, Codex, Search.
        // Rebuilt per render for the active highlight (see rebuildTabBar).
        rebuildTabBar(CodexNav.PAGE_HOME);
        return rootLayout;
    }

    /** Rebuilds the bottom tab bar with the given tab active. Entity pages
     *  (person, place, ...) match no tab and all five render inactive
     *  (CodexChrome.buildTabBar contract). */
    private void rebuildTabBar(int activeTab) {
        if (rootLayout == null) return;
        if (tabBar != null) rootLayout.removeView(tabBar);
        int active = activeTab == HOME ? 0 : activeTab == CodexNav.PAGE_ROSTER ? 1
                : activeTab == CodexNav.PAGE_ISLAND ? 2 : activeTab == LOG ? 3 : -1;
        tabBar = Ui.tabBar(this, active, new Ui.TabGo() {
            @Override public void go(int index) {
                if (index == 0) { navigateHome(); return; }
                // A tab starts a fresh trail from Today, so Back leads home.
                Page target = new Page(index == 1 ? CodexNav.PAGE_ROSTER
                        : index == 2 ? CodexNav.PAGE_ISLAND : LOG, 0);
                if (!stack.isEmpty() && stack.get(stack.size() - 1).equals(target)) {
                    if (mainScroll != null) mainScroll.scrollTo(0, 0);
                    return;
                }
                hideKeyboard();
                CodexSearch.setQuery("");
                stack.clear();
                stack.add(new Page(HOME));
                stack.add(target);
                pendingScroll = 0;
                renderCurrent();
            }
        });
        tabBar.setPadding(0, 0, 0, insetBottom);
        rootLayout.addView(tabBar);
    }

    /** System-bar insets, kept so each render can re-apply them. */
    private int insetTop, insetBottom;

    /** v2.0 screens run edge to edge and set their own margins; the
     *  older deep-data pages keep the side padding they were built for.
     *  A person's page lets the portrait run up under the status bar. */
    private void applyContentPadding(int kind) {
        if (content == null) return;
        boolean fresh = kind == HOME || kind == PERSON || kind == LOG || kind == PLACE
                || kind == CodexNav.PAGE_PERSON_DATA || kind == CodexNav.PAGE_CODEX || kind == CodexNav.PAGE_SEARCH
                || kind == CodexNav.PAGE_ROSTER || kind == CodexNav.PAGE_ISLAND;
        int side = fresh ? 0 : CodexTheme.dp(this, CodexTheme.SPACE_16);
        int top = insetTop + (kind == PERSON || kind == PLACE ? 0 : CodexTheme.dp(this, CodexTheme.SPACE_4));
        content.setPadding(side, top, side, CodexTheme.dp(this, fresh ? 0 : CodexTheme.SPACE_24));
    }

    private void startSimService() {
        Intent service = new Intent(this, SimService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(service);
        } else {
            startService(service);
        }
    }

    private void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences prefs = getSharedPreferences("castaway-ui", MODE_PRIVATE);
        if (prefs.getBoolean("notif_asked", false)) return;
        prefs.edit().putBoolean("notif_asked", true).apply();
        new AlertDialog.Builder(this)
                .setTitle("Keep the island running")
                .setMessage("Castaway keeps the simulation going while the app is closed, "
                        + "using a quiet notification. Allow notifications so the island can "
                        + "keep ticking — the app works either way.")
                .setPositiveButton("Allow", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        requestPermissions(
                                new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIF_REQUEST);
                    }
                })
                .setNegativeButton("Not now", null)
                .show();
    }

    // ------------------------------------------------------- Drive picture link (v1.3)

    /** Refresh the cached Drive-link state (Binder call — never under the
     *  sim lock). At most once a minute unless forced. */
    private void refreshDriveLinkState(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - driveLinkStateMs < 60_000) return;
        driveLinkStateMs = now;
        try {
            driveLinked = DriveLink.isLinked(this);
            driveLinkLost = driveLinked && DriveLink.isPermissionLost(this);
            driveLinkError = DriveLink.linkError(this);
        } catch (Exception e) {
            Log.w(TAG, "drive link state check failed", e);
        }
    }

    /** Sync pictures if one is due (linked, permission held, last success
     *  over an hour ago). Background thread; never the UI thread. */
    private void maybeSyncPictures() {
        if (!ready) return;
        boolean due;
        try {
            due = DriveLink.shouldSync(this);
        } catch (Exception e) {
            Log.w(TAG, "picture sync check failed", e);
            return;
        }
        if (!due) return;
        syncPicturesNow();
    }

    /** Run one Drive picture sync on a background thread, then re-render
     *  when it changed anything (new pictures, new requests, or a problem
     *  the home card should show). Safe to call from a tap. */
    private void syncPicturesNow() {
        new Thread(new Runnable() {
            @Override public void run() {
                DriveLink.SyncResult result;
                try {
                    result = DriveLink.sync(MainActivity.this, SimStore.sim());
                } catch (Exception e) {
                    Log.w(TAG, "picture sync failed", e);
                    return;
                }
                if (result == null) return;
                final boolean changed = result.picturesDownloaded > 0
                        || result.requestsAdded > 0 || result.requestsFulfilled > 0
                        || result.error != null || result.linkLost;
                if (!changed) return;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        refreshDriveLinkState(true);
                        renderCurrent();
                    }
                });
            }
        }).start();
    }

    /** Open the SAF folder picker for the "Castaway Builds" Drive folder. */
    private void openDriveFolderPicker() {
        try {
            startActivityForResult(DriveLink.createFolderPickerIntent(), DRIVE_FOLDER_REQUEST);
        } catch (ActivityNotFoundException e) {
            // No app on the phone can pick a folder (or Drive refuses the
            // pick): say so plainly in the app and keep working as v1.2.
            DriveLink.recordPickerRefused(this);
            refreshDriveLinkState(true);
            renderCurrent();
        } catch (Exception e) {
            Log.w(TAG, "drive folder picker failed", e);
            DriveLink.recordPickerRefused(this);
            refreshDriveLinkState(true);
            renderCurrent();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != DRIVE_FOLDER_REQUEST) return;
        if (resultCode != RESULT_OK || data == null) return; // user backed out: stay unlinked
        final Intent picked = data;
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                try {
                    ok = DriveLink.onFolderPicked(MainActivity.this, picked);
                } catch (Exception e) {
                    Log.w(TAG, "folder pick failed", e);
                }
                if (ok) {
                    try {
                        DriveLink.sync(MainActivity.this, SimStore.sim());
                    } catch (Exception e) {
                        Log.w(TAG, "post-link picture sync failed", e);
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        refreshDriveLinkState(true);
                        renderCurrent();
                    }
                });
            }
        }).start();
    }
    private void showLoading() {
        content.removeAllViews();
        TextView tv = WikiUi.title(this, "Castaway");
        content.addView(tv);
        content.addView(WikiUi.body(this, "The island keeps going — catching up on lost time…"));
    }

    private void onWorldReady() {
        Sim loadedSim = null;
        try {
            synchronized (SimStore.LOCK) {
                Sim sim = SimStore.sim();
                loadedSim = sim;
                long lastViewed = SimStore.lastViewedMs();
                if (lastViewed > 0) {
                    if (System.currentTimeMillis() - lastViewed >= 30 * 60_000L) Screens.catchUpFromMs = lastViewed;
                    List<EventLog.Entry> since = SimStore.eventsSince(lastViewed);
                    awaySummary = buildAwaySummary(sim, since, lastViewed);
                } else {
                    awaySummary = null; // first run: welcome card instead
                }
            }
            if (Screens.catchUpFromMs == 0) SimStore.markViewed();
        } catch (Exception e) {
            Log.e(TAG, "failed to load world", e);
            content.removeAllViews();
            content.addView(WikiUi.title(this, "Castaway"));
            content.addView(WikiUi.body(this,
                    "The island could not be loaded. Close the app and try again. (" + e + ")"));
            return;
        }
        ready = true;
        stack.clear();
        stack.add(new Page(HOME));
        renderCurrent();
        // First-run intro (v1.8.11): once, after the world is ready on
        // launch, when the intro has not been seen. CodexIntro sets
        // the flag on Done/Skip; Settings "Show me around again"
        // clears it, so the tour replays on the next launch.
        if (!CodexPrefs.isIntroSeen(this)) {
            try {
                CodexIntro.show(codexNav, loadedSim);
            } catch (Exception e) {
                Log.e(TAG, "intro failed", e);
            }
        }
        maybeSyncPictures();
    }

    /** "While you were away" summary from the entries since the last look.
     *  v1.5 E4: the per-category surfacing lives in the engine
     *  ({@code Sim.summarizeEntries}) so the app and the engine tell the
     *  same story — health, food, water, social, thoughts, dreams, hard
     *  choices, skills, craft and mind, not just deaths and births — plus
     *  the archived months when the user was away long enough to reach
     *  the archive. */
    private String buildAwaySummary(Sim sim, List<EventLog.Entry> since, long lastViewedMs) {
        StringBuilder sb = new StringBuilder();
        sb.append("Last looked: ").append(WikiUi.fmtDateTime(lastViewedMs)).append("\n\n");
        sb.append(since.size()).append(" new log entries since then. ");
        sb.append(sim.aliveCount()).append(" of ").append(sim.people.size()).append(" alive. ");
        sb.append(sim.island.fireLit ? "The fire is lit." : "No fire right now.");
        long sinceMinute = Math.max(0, sim.elapsedMinutes
                - Math.max(0, System.currentTimeMillis() - lastViewedMs) / sim.wallMsPerMinute()) + 1;
        String archived = sim.archivedSummarySince(sinceMinute);
        if (!archived.isEmpty()) sb.append("\n").append(archived);
        String body = sim.summarizeEntries(since);
        if (!body.isEmpty()) sb.append("\n").append(body);
        if (since.isEmpty() && archived.isEmpty()) {
            sb.append("\nNothing happened while you were away.");
        }
        return sb.toString();
    }

    // -------------------------------------------------------------- navigation

    private void navigate(Page page) {
        hideKeyboard();
        // A navigation INTO the Search tab carries its query with it
        // (category chips via nav.searchFor set it first); every other
        // navigation leaves Search and clears it.
        if (page.kind != CodexNav.PAGE_SEARCH) {
            CodexSearch.setQuery("");
        }
        if (!stack.isEmpty() && stack.get(stack.size() - 1).equals(page)) {
            // Re-tapping the ACTIVE tab returns to the top instead of
            // re-rendering in place (which preserves scrollY).
            // A re-tap of an entity page still re-renders as before.
            if (isTabPage(page.kind) && mainScroll != null) {
                mainScroll.scrollTo(0, 0);
                return;
            }
            renderCurrent();
            return;
        }
        if (!stack.isEmpty() && mainScroll != null) {
            stack.get(stack.size() - 1).savedScroll = mainScroll.getScrollY();
        }
        stack.add(page);
        pendingScroll = 0;
        renderCurrent();
    }

    /** Scroll position the next render should land on (-1 = stay put).
     *  A new page opens at the top; Back returns to where you were. */
    private int pendingScroll = -1;

    /** The five bottom-tab pages (doc 4). New pages (Replay, Stats,
     *  Compare, Relationships, Gallery, Plants, Animals, Weather)
     *  match no tab, so they are never tab pages. */
    private static boolean isTabPage(int kind) {
        return kind == HOME || kind == CodexNav.PAGE_ROSTER || kind == LOG
                || kind == CodexNav.PAGE_ISLAND;
    }

    private void navigateHome() {
        hideKeyboard();
        CodexSearch.setQuery("");
        // Re-tapping Island while already home returns to the top.
        if (stack.size() == 1 && !stack.isEmpty()
                && stack.get(0).kind == HOME && mainScroll != null) {
            mainScroll.scrollTo(0, 0);
            return;
        }
        stack.clear();
        stack.add(new Page(HOME));
        pendingScroll = 0;
        renderCurrent();
    }

    private void hideKeyboard() {
        View v = getCurrentFocus();
        if (v != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
            v.clearFocus();
        }
    }

    /** Re-render the top page of the stack, preserving scroll position.
     *  v1.8.6: dispatches to the Codex renderers; the tab bar is rebuilt
     *  with the top page's tab active (entity pages match no tab). */
    /** Pages still drawn by the older page code (everything not rebuilt as a new screen). */
    private static boolean isOldPage(int kind) {
        return kind != HOME && kind != PERSON && kind != PLACE && kind != LOG
                && kind != CodexNav.PAGE_ISLAND && kind != CodexNav.PAGE_PERSON_DATA
                && kind != CodexNav.PAGE_ROSTER && kind != CodexNav.PAGE_CODEX && kind != CodexNav.PAGE_SEARCH;
    }

    private void renderCurrent() {
        if (stack.isEmpty() || !ready) return;
        refreshDriveLinkState(false);
        final int scrollY = pendingScroll >= 0 ? pendingScroll : mainScroll.getScrollY();
        pendingScroll = -1;
        Page page = stack.get(stack.size() - 1);
        final long renderStart = android.os.SystemClock.uptimeMillis();
        content.removeAllViews();
        applyContentPadding(page.kind);
        CodexEntity.showRaw = page.kind == CodexNav.PAGE_PERSON_RAW || page.kind == CodexNav.PAGE_PLACE_RAW
                || page.kind == CodexNav.PAGE_FULL_LOG || page.kind == CodexNav.PAGE_CODEX_OLD;
        try {
            synchronized (SimStore.LOCK) {
                Sim sim = SimStore.sim();
                switch (page.kind) {
                    case HOME: Screens.today(codexNav, sim, content, awaySummary); break;
                    case PERSON: Screens.person(codexNav, sim, content, page.id); break;
                    case CodexNav.PAGE_ISLAND: Screens.island(codexNav, sim, content); break;
                    case CodexNav.PAGE_PERSON_DATA: Screens.personData(codexNav, sim, content, page.id); break;
                    case CodexNav.PAGE_PERSON_RAW: CodexSurvivor.render(codexNav, sim, content, page.id); break;
                    case CodexNav.PAGE_FULL_LOG: CodexLog.render(codexNav, sim, content); break;
                    case PLACE: Screens.place(codexNav, sim, content, page.place); break;
                    case CodexNav.PAGE_PLACE_RAW:
                        CodexPagesA.renderPlace(codexNav, sim, content,
                                Types.Place.values()[Math.max(0, Math.min(Types.Place.values().length - 1, page.id))]);
                        break;
                    case FACTION: CodexPagesA.renderFaction(codexNav, sim, content, page.id); break;
                    case TOOL: CodexPagesA.renderTool(codexNav, sim, content, page.id); break;
                    case FOOD: CodexPagesA.renderFood(codexNav, sim, content); break;
                    case CAMP: CodexPagesA.renderCamp(codexNav, sim, content); break;
                    case LOG: Screens.history(codexNav, sim, content, page.id); break;
                    case ESCAPE: CodexPagesB.renderEscape(codexNav, sim, content); break;
                    case KNOWLEDGE: CodexPagesB.renderKnowledge(codexNav, sim, content); break;
                    case PAST: CodexPagesB.renderIslandPast(codexNav, sim, content); break;
                    case BEYOND: CodexPagesB.renderBeyond(codexNav, sim, content); break;
                    case WORKS: CodexPagesB.renderGreatWorks(codexNav, sim, content); break;
                    case PLAY: CodexPagesB.renderPlay(codexNav, sim, content); break;
                    case MIND: CodexPagesB.renderMindDepths(codexNav, sim, content); break;
                    case SKY: CodexPagesB.renderSkyTime(codexNav, sim, content); break;
                    case ARRIVALS: CodexPagesB.renderArrivals(codexNav, sim, content); break;
                    case ECOLOGY: CodexPagesB.renderEcology(codexNav, sim, content); break;
                    case CIVILIZATION: CodexPagesB.renderCivilization(codexNav, sim, content); break;
                    case SACRED: CodexPagesB.renderSacredObjects(codexNav, sim, content); break;
                    case NEW_PEOPLE: CodexPagesB.renderNewPeople(codexNav, sim, content); break;
                    case WAR_SHADOW: CodexPagesB.renderWarShadow(codexNav, sim, content); break;
                    case SEA_SKY: CodexPagesB.renderSeaSky(codexNav, sim, content); break;
                    case INVISIBLE: CodexPagesB.renderInvisibleWorld(codexNav, sim, content); break;
                    case ARCHIVE: CodexPagesB.renderArchive(codexNav, sim, content); break;
                    case WORLD_MOVING_ON: CodexPagesB.renderWorldMovingOn(codexNav, sim, content); break;
                    case FOOD_PRESERVING: CodexPagesB.renderFoodPreserving(codexNav, sim, content); break;
                    case FIRE_KEEPING: CodexPagesB.renderFireKeeping(codexNav, sim, content); break;
                    case TREATMENT: CodexPagesB.renderTreatment(codexNav, sim, content); break;
                    case PAIRS: CodexPagesB.renderPairFormation(codexNav, sim, content); break;
                    case CodexNav.PAGE_ROSTER: Screens.people(codexNav, sim, content); break;
                    case CodexNav.PAGE_CODEX: Extras.more(codexNav, sim, content, worldControls); break;
                    case CodexNav.PAGE_CODEX_OLD: CodexCodex.render(codexNav, sim, content, worldControls); break;
                    case CodexNav.PAGE_SEARCH: Extras.search(codexNav, sim, content); break;
                    // v1.8.11: new pages match no tab, so the tab bar
                    // renders all five tabs inactive for them, exactly
                    // as for entity pages. Page id: Replay = 0-based
                    // day (clamped inside the renderer); Compare = the
                    // preselected person id; Relationships = the centre
                    // person id (0 = whole web); the rest ignore it.
                    case CodexNav.PAGE_REPLAY: CodexReplay.render(codexNav, sim, content, page.id); break;
                    case CodexNav.PAGE_STATS: CodexStats.render(codexNav, sim, content); break;
                    case CodexNav.PAGE_COMPARE: CodexCompare.render(codexNav, sim, content, page.id); break;
                    case CodexNav.PAGE_RELATIONSHIPS: CodexRelationships.render(codexNav, sim, content, page.id); break;
                    case CodexNav.PAGE_GALLERY: CodexGallery.render(codexNav, sim, content); break;
                    case CodexNav.PAGE_PLANTS: CodexCodex.renderPlants(codexNav, sim, content); break;
                    case CodexNav.PAGE_ANIMALS: CodexCodex.renderAnimals(codexNav, sim, content); break;
                    case CodexNav.PAGE_WEATHER: CodexCodex.renderWeather(codexNav, sim, content); break;
                    default: Screens.today(codexNav, sim, content, awaySummary); break;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "render failed", e);
            TextView err = new TextView(this);
            err.setText("This page could not be drawn. (" + e + ")");
            CodexTheme.setFace(err, CodexTheme.body(this));
            err.setTextColor(CodexTheme.TEXT_PRIMARY);
            content.addView(err);
        }
        // v2.0: the older reference pages get the same round back button as the new screens.
        if (isOldPage(page.kind) && stack.size() > 1) {
            android.widget.LinearLayout bar = Ui.row(this);
            bar.addView(Ui.iconButton(this, '<', Ui.CARD, new View.OnClickListener() {
                @Override public void onClick(View v) { onBackPressed(); }
            }), Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
            android.widget.LinearLayout.LayoutParams bp = Ui.fill();
            bp.bottomMargin = Ui.dp(this, 12);
            content.addView(bar, 0, bp);
        }
        long renderMs = android.os.SystemClock.uptimeMillis() - renderStart;
        if (renderMs > 150) Log.i(TAG, "slow render: page " + page.kind + " took " + renderMs + " ms");
        rebuildTabBar(page.kind == PERSON || page.kind == CodexNav.PAGE_PERSON_DATA ? CodexNav.PAGE_ROSTER
                : page.kind == PLACE ? CodexNav.PAGE_ISLAND : page.kind);
        mainScroll.post(new Runnable() {
            @Override public void run() {
                mainScroll.scrollTo(0, scrollY);
                updateStickyDayHeader();
            }
        });
    }

    // ------------------------------------------------------- Codex navigation
    // v1.8.6: the renderers talk to the activity only through this contract.
    // Every method wraps an existing behaviour — nothing new is invented:
    // links navigate the same page stack, notes/watches use the same
    // "castaway-ui" prefs, pictures come from the same PictureBook, search
    // wraps the same collectSearchHits. The sim is never written here.
    private CodexNav buildCodexNav() {
        return new CodexNav() {
            @Override public Context context() { return MainActivity.this; }

            @Override public void goHome() { navigateHome(); }

            @Override public void go(int kind, int id) { navigate(new Page(kind, id)); }

            @Override public void goPlace(Types.Place place) { navigate(new Page(PLACE, place)); }

            @Override public void goBack() { onBackPressed(); }

            @Override public View personLink(Person p) { return MainActivity.this.personLink(p); }

            @Override public View placeLink(Types.Place place) {
                return MainActivity.this.placeLink(place);
            }

            @Override public View factionLink(Faction f) { return MainActivity.this.factionLink(f); }

            @Override public View link(String text, View.OnClickListener onClick) {
                return WikiUi.link(MainActivity.this, text, onClick);
            }

            @Override public boolean isWatched(String key) {
                return MainActivity.this.isWatched(key);
            }

            @Override public void setWatched(String key, boolean watched) {
                MainActivity.this.setWatched(key, watched);
            }

            @Override public void openNoteEditor(String key, String title) {
                MainActivity.this.openNoteEditor(key, title);
            }

            @Override public void showToast(String text) {
                Toast.makeText(MainActivity.this, text, Toast.LENGTH_SHORT).show();
            }

            @Override public void showAbout() { showAboutDialog(); }

            @Override public void linkDriveFolder() { openDriveFolderPicker(); }

            @Override public void syncPicturesNow() { MainActivity.this.syncPicturesNow(); }

            @Override public void refresh() { renderCurrent(); }

            @Override public void scrollToSectionExact(String title) {
                MainActivity.this.scrollToSectionExact(title);
            }

            @Override public Bitmap portraitFor(String fullName) {
                try { return PictureBook.get(MainActivity.this).portraitFor(fullName); }
                catch (Exception ignored) { return null; }
            }

            @Override public Bitmap placeImage(Types.Place place) {
                try { return PictureBook.get(MainActivity.this).placeImage(place); }
                catch (Exception ignored) { return null; }
            }

            @Override public Bitmap thingImage(String name) {
                try { return PictureBook.get(MainActivity.this).thingImage(name); }
                catch (Exception ignored) { return null; }
            }

            @Override public Bitmap eventImage(EventLog.Entry entry) {
                try { return PictureBook.get(MainActivity.this).eventImage(entry); }
                catch (Exception ignored) { return null; }
            }

            @Override public Bitmap islandImage() {
                try { return PictureBook.get(MainActivity.this).islandImage(); }
                catch (Exception ignored) { return null; }
            }

            @Override public List<CodexSearchHit> search(String query) {
                String q = query == null ? "" : query.trim().toLowerCase(java.util.Locale.US);
                List<CodexSearchHit> out = new ArrayList<>();
                if (q.isEmpty()) return out;
                try {
                    synchronized (SimStore.LOCK) {
                        Sim sim = SimStore.sim();
                        List<SearchHit> hits = new ArrayList<>();
                        collectSearchHits(sim, q, hits);
                        for (SearchHit h : hits) {
                            String group;
                            switch (h.page.kind) {
                                case PERSON: group = "Survivors"; break;
                                case PLACE: group = "Places"; break;
                                case FACTION: group = "Factions"; break;
                                case TOOL: group = "Items"; break;
                                case FOOD: group = "Items"; break;
                                case CAMP: group = "Places"; break;
                                default: group = "Events"; break;
                            }
                            out.add(new CodexSearchHit(h.label, h.sub, h.keyNumber,
                                    group, h.page.kind, h.page.id, h.page.place));
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "codex search failed", e);
                }
                return out;
            }

            @Override public void searchFor(String term) {
                CodexSearch.setQuery(term);
                navigate(new Page(CodexNav.PAGE_SEARCH));
            }

            @Override public String readNote(String key) {
                return uiPrefs().getString("note:" + key, "");
            }

            @Override public String driveLinkStatus() {
                refreshDriveLinkState(false);
                if (!driveLinked) {
                    return driveLinkError != null ? driveLinkError : "Not linked";
                }
                if (driveLinkLost) {
                    return "Link lost — re-link the folder";
                }
                if (driveLinkError != null) {
                    return driveLinkError;
                }
                long lastSync = 0;
                try { lastSync = DriveLink.lastSyncMs(MainActivity.this); }
                catch (Exception ignored) { /* line only */ }
                return "Linked"
                        + (lastSync > 0 ? " · last sync " + WikiUi.fmtDateTime(lastSync)
                                : " · not synced yet");
            }
        };
    }

    /** Search across survivors, places, factions, tools, foods, camp and
     *  the group pages; appends hits (de-duplicated, capped at 25) to
     *  {@code hits}. The Codex Search tab wraps this via
     *  {@link #buildCodexNav}. */
    private void collectSearchHits(Sim sim, String q, List<SearchHit> hits) {
        for (Person p : sim.people) {
            String name = p.fullName().toLowerCase(java.util.Locale.US);
            if (name.contains(q) || p.background.toLowerCase(java.util.Locale.US).contains(q)) {
                hits.add(new SearchHit(p.fullName(),
                        (p.alive ? "Alive" : "Died day " + (p.deathMinute / Sim.DAY_MINUTES + 1))
                                + " · " + p.background, new Page(PERSON, p.id),
                        (int) p.body.overallHealth() + "%"));
            }
        }
        for (Types.Place place : Types.Place.values()) {
            if (!sim.island.isDiscovered(place)) continue;
            if (WikiUi.pretty(place.name()).toLowerCase(java.util.Locale.US).contains(q)) {
                hits.add(new SearchHit(WikiUi.pretty(place.name()), "Place on the island",
                        new Page(PLACE, place), null));
            }
        }
        for (Faction f : sim.factions) {
            if (!f.active) continue;
            if (f.name.toLowerCase(java.util.Locale.US).contains(q)) {
                hits.add(new SearchHit(f.name, "Faction · " + f.memberIds.size() + " members",
                        new Page(FACTION, f.id), String.valueOf(f.memberIds.size())));
            }
        }
        for (int i = 0; i < sim.island.tools.size(); i++) {
            Tool t = sim.island.tools.get(i);
            String name = WikiUi.pretty(t.type.name());
            if (name.toLowerCase(java.util.Locale.US).contains(q)
                    || (t.description != null
                        && t.description.toLowerCase(java.util.Locale.US).contains(q))) {
                hits.add(new SearchHit(name, "Tool · condition " + (int) t.condition + "%",
                        new Page(TOOL, i), (int) t.condition + "%"));
            }
        }
        for (FoodItem f : sim.island.foodStores) {
            String name = WikiUi.pretty(f.kind.name());
            if (name.toLowerCase(java.util.Locale.US).contains(q)) {
                hits.add(new SearchHit(name + " (food store)", (int) f.meals + " meals in store",
                        new Page(FOOD), String.valueOf((int) f.meals)));
            }
        }
        for (Structure s : sim.island.structures) {
            String name = WikiUi.pretty(s.type.name());
            if (name.toLowerCase(java.util.Locale.US).contains(q)) {
                hits.add(new SearchHit(name, "Structure at " + WikiUi.pretty(s.place.name()),
                        new Page(CAMP), (int) s.condition + "%"));
            }
        }
        // v1.6: the escape and knowledge pages.
        if ("raft".contains(q) || "escape".contains(q) || "signal".contains(q)
                || "sos".contains(q) || "ship".contains(q) || "leaving".contains(q)) {
            hits.add(new SearchHit("Leaving the island",
                    "The raft, the signal fire, the SOS — and those who sailed away",
                    new Page(ESCAPE), null));
        }
        if ("know".contains(q) || "craft".contains(q) || "book".contains(q)
                || "lost".contains(q)) {
            hits.add(new SearchHit("What they know",
                    "Crafts, knowers, books — and what has been lost", new Page(KNOWLEDGE), null));
        }
        // v1.7: the island's past page — ruins, old bones, the castaway
        // before, and the wreck's story.
        if ("ruin".contains(q) || "past".contains(q) || "wreck".contains(q)
                || "bone".contains(q) || "carving".contains(q) || "marisol".contains(q)
                || "elias".contains(q)) {
            hits.add(new SearchHit("The island's past",
                    "Old ruins, carvings and bones — and the wreck's story", new Page(PAST), null));
        }
        // v1.7: the world beyond one island — the far island, canoes,
        // and strangers from across the water. Gated off until G7 ships.
        if (Sim.V17_G7_BEYOND_ISLAND && ("far island".contains(q) || "canoe".contains(q) || "beyond".contains(q)
                || "horizon".contains(q) || "stranger".contains(q))) {
            hits.add(new SearchHit("The far island",
                    "Another island on the horizon — canoes, trips, and strangers from across the water",
                    new Page(BEYOND), null));
        }
        // v1.8: great works — the wall, the temple, the chronicle, and the
        // time capsules. Gated off until G7 ships.
        if (Sim.V18_G7_GREAT_WORKS && ("great work".contains(q) || "chronicle".contains(q)
                || "stone wall".contains(q) || "temple".contains(q) || "capsule".contains(q)
                || "grove".contains(q) || "terrace".contains(q))) {
            hits.add(new SearchHit("Great works",
                    "The wall, the temple, the chronicle — and the things no one person finishes",
                    new Page(WORKS), null));
        }
        // v1.8: play — invented games, contests, pranks, shell gambling,
        // and the quiet moments. Gated off until G6 ships.
        if (Sim.V18_G6_PLAY && ("play".contains(q) || "game".contains(q) || "contest".contains(q)
                || "prank".contains(q) || "gamble".contains(q) || "race".contains(q)
                || "wrestl".contains(q) || "shell toss".contains(q))) {
            hits.add(new SearchHit("Play",
                    "The games they invent, the contests, the pranks, and the quiet moments",
                    new Page(PLAY), null));
        }
        // v1.8: mind's depths — what the island does to a person's mind,
        // and what they make of it. Gated off until G5 ships.
        if (Sim.V18_G5_MIND_DEPTHS && ("mind".contains(q) || "trauma".contains(q)
                || "depress".contains(q) || "panic".contains(q) || "fear".contains(q)
                || "philosoph".contains(q) || "debate".contains(q) || "schism".contains(q)
                || "healing".contains(q) || "voices".contains(q) || "bipolar".contains(q))) {
            hits.add(new SearchHit("Mind's depths",
                    "What the island does to a person's mind, and what they make of it",
                    new Page(MIND), null));
        }
        // v1.8.4: sky and deep time — eclipses, comets, solstices, the
        // sea's slow rise, and steering by the stars. Gated off until G2 ships.
        if (Sim.V18_G2_SKY_TIME && ("sky".contains(q) || "eclipse".contains(q)
                || "comet".contains(q) || "meteor".contains(q) || "solstice".contains(q)
                || "navigator".contains(q) || "stars".contains(q) || "volcano".contains(q)
                || "sea level".contains(q) || "epoch".contains(q))) {
            hits.add(new SearchHit("Sky and deep time",
                    "Eclipses, comets, solstices, the sea's slow rise — and learning to steer by the stars",
                    new Page(SKY), null));
        }
        // v1.8.5: other people arriving — survivors, traders, researchers,
        // a missionary, quarantine, and the rescue ship. Gated off until G3 ships.
        if (Sim.V18_G3_ARRIVALS && ("arrival".contains(q) || "newcomer".contains(q)
                || "shipwreck".contains(q) || "rescue".contains(q) || "quarantine".contains(q)
                || "missionary".contains(q) || "fishing boat".contains(q) || "navy".contains(q)
                || "research vessel".contains(q) || "stranger".contains(q))) {
            hits.add(new SearchHit("Other people arriving",
                    "Shipwreck survivors, fishing boats, a research vessel, a missionary — and the ship that can take them home",
                    new Page(ARRIVALS), null));
        }
        // v1.8.8: civilization — written laws, shell money, market
        // day, the school, the common store, feasts, standing, and
        // treaties. Gated off until G1 ships.
        if (Sim.V18_G1_CIVILIZATION && ("civilization".contains(q) || "law".contains(q)
                || "shell".contains(q) || "market".contains(q) || "tribute".contains(q)
                || "treaty".contains(q) || "festival".contains(q) || "feast".contains(q)
                || "school".contains(q) || "specialist".contains(q) || "standing".contains(q)
                || "resentment".contains(q) || "council".contains(q))) {
            hits.add(new SearchHit("Civilization",
                    "Written laws, shell money, market day, the school, the common store — and treaties",
                    new Page(CIVILIZATION), null));
        }
        // v1.9.0: sacred objects — found and made relics, their keepers,
        // custody disputes, and inheritance. Gated off until G1 ships.
        if (Sim.V19_G1_SACRED && ("sacred".contains(q) || "relic".contains(q)
                || "keeper".contains(q) || "compass".contains(q) || "carving".contains(q)
                || "heirloom".contains(q) || "custody".contains(q) || "inherit".contains(q)
                || "shoe".contains(q) || "black stone".contains(q) || "rusted key".contains(q)
                || "woven cord".contains(q))) {
            hits.add(new SearchHit("Sacred objects",
                    "Things the camp keeps as sacred — found, made, fought over, and passed on",
                    new Page(SACRED), null));
        }
        // v1.9.0: the new people — the last founder, the founders gone,
        // the colony's own name, island-born coming of age. Gated off until G2 ships.
        if (Sim.V19_G2_NEW_PEOPLE && ("new people".contains(q) || "founder".contains(q)
                || "island-born".contains(q) || "island born".contains(q)
                || "coming of age".contains(q) || "ancestor".contains(q)
                || "colony name".contains(q))) {
            hits.add(new SearchHit("The new people",
                    "The last founder, the founders gone, the colony's own name — and the island-born coming of age",
                    new Page(NEW_PEOPLE), null));
        }
        // v1.9.0: war and civilization's shadow — disputes, trials
        // under the laws, tribute resented, and raiders from the sea.
        // Gated off until G3 ships.
        if (Sim.V19_G3_WAR_SHADOW && ("war".contains(q) || "dispute".contains(q)
                || "quarrel".contains(q) || "raid".contains(q) || "raider".contains(q)
                || "feud".contains(q) || "shadow".contains(q) || "inequality".contains(q))) {
            hits.add(new SearchHit("War and the shadow",
                    "Quarrels that go to trial, tribute resented, and raiders from the sea",
                    new Page(WAR_SHADOW), null));
        }
        // v1.9.0: the deep sea and the sky — whale spouts, deep wrecks
        // and the dives into them, strange catches, aurorae, strange
        // stars, and eclipses written down. Gated off until G4 ships.
        if (Sim.V19_G4_SEA_SKY && ("sea".contains(q) || "deep".contains(q)
                || "whale".contains(q) || "wreck".contains(q) || "dive".contains(q)
                || "relic".contains(q) || "strange catch".contains(q)
                || "aurora".contains(q) || "strange star".contains(q)
                || "eclipse".contains(q) || "chronicle".contains(q))) {
            hits.add(new SearchHit("The deep sea and the sky",
                    "Whale spouts, deep wrecks and the dives into them, strange catches — and eclipses written down",
                    new Page(SEA_SKY), null));
        }
        // v1.9.0: the invisible world — disease vectors, spirits, the
        // unseen; tainted water, theories tested, things learned.
        // Gated off until G5 ships.
        if (Sim.V19_G5_INVISIBLE && ("invisible".contains(q) || "vector".contains(q)
                || "spirit".contains(q) || "tainted".contains(q) || "theory".contains(q)
                || "theories".contains(q) || "microbe".contains(q) || "germ".contains(q)
                || "fever".contains(q) || "flies".contains(q) || "unseen".contains(q)
                || "boil".contains(q) || "wash".contains(q) || "hands".contains(q))) {
            hits.add(new SearchHit("The invisible world",
                    "Disease vectors, spirits, tainted water — what they cannot see, and what they learn about it",
                    new Page(INVISIBLE), null));
        }
        // v1.9.0: the archive — the law tablets, the chronicle, the
        // maps, copies, copyists, burning, and what is lost. Gated off
        // until G6 ships.
        if (Sim.V19_G6_ARCHIVE && ("archive".contains(q) || "record".contains(q)
                || "chronicle".contains(q) || "tablet".contains(q) || "scribe".contains(q)
                || "copy".contains(q) || "copies".contains(q) || "burn".contains(q)
                || "lost record".contains(q) || "forgotten".contains(q))) {
            hits.add(new SearchHit("The archive",
                    "The law tablets, the chronicle, the maps — kept as physical copies, and what is lost when they burn",
                    new Page(ARCHIVE), null));
        }
        // v1.9.0: the world moving on — mainland news (hearsay), passing
        // ships that never stop, and the island itself aging. Gated off until G7 ships.
        if (Sim.V19_G7_WORLD_ON && ("world moving on".contains(q) || "mainland".contains(q)
                || "news".contains(q) || "rumour".contains(q) || "rumor".contains(q)
                || "passing ship".contains(q) || "hearsay".contains(q) || "shore".contains(q)
                || "erosion".contains(q) || "cliff fall".contains(q))) {
            hits.add(new SearchHit("The world moving on",
                    "Mainland news heard as hearsay, ships that pass without stopping, and the island aging",
                    new Page(WORLD_MOVING_ON), null));
        // v1.9.1 L1/L2: food preserving and fire keeping. Gated off until L1/L2 ship.
        if (Sim.VLONG_L1_PRESERVE && ("food preserving".contains(q) || "preserving".contains(q)
                || "smoked".contains(q) || "cache".contains(q) || "drying".contains(q))) {
            hits.add(new SearchHit("Food preserving",
                    "Smoking, caching, and the stores that last through lean seasons",
                    new Page(FOOD_PRESERVING), null));
        }
        if (Sim.VLONG_L2_FIREKEEP && ("fire keeping".contains(q) || "embers".contains(q)
                || "keeper".contains(q) || "banked".contains(q) || "relight".contains(q))) {
            hits.add(new SearchHit("Fire keeping",
                    "Banked embers, the fire keeper, and starting over when the fire is lost",
                    new Page(FIRE_KEEPING), null));
        }
        // v1.9.1 longevity L3: treatment — care for the sick and
        // injured, the healing lore, and who carries it. Gated off until L3 ships.
        if (Sim.VLONG_L3_TREATMENT && ("treatment".contains(q) || "heal".contains(q)
                || "healer".contains(q) || "fever".contains(q) || "poultice".contains(q)
                || "wound".contains(q) || "sick".contains(q) || "lore".contains(q)
                || "birth attendant".contains(q) || "midwife".contains(q))) {
            hits.add(new SearchHit("Treatment",
                    "Care for the sick and injured — the healing lore, who carries it, and what happens when they die",
                    new Page(TREATMENT), null));
        }
        // v1.9.1 longevity L4: pair formation — households, pairing off,
        // and the children born into them. Gated off until L4 ships.
        if (Sim.VLONG_L4_PAIRS && ("household".contains(q) || "pair".contains(q)
                || "partner".contains(q) || "couple".contains(q) || "married".contains(q)
                || "wedding".contains(q) || "second generation".contains(q)
                || "courtship".contains(q))) {
            hits.add(new SearchHit("Households",
                    "Adults pairing off into lasting households — and the children born into them",
                    new Page(PAIRS), null));
        }
        }
        // v1.8.6: ecology as a web — rats, invasives, predators, reef
        // bleaching, turtles, guano, whales, the wreck becoming a reef,
        // and the forest growing back. Gated off until G4 ships.
        if (Sim.V18_G4_ECOLOGY && ("ecolog".contains(q) || "rat".contains(q)
                || "invasive".contains(q) || "predator".contains(q) || "reef".contains(q)
                || "bleach".contains(q) || "turtle".contains(q) || "whale".contains(q)
                || "guano".contains(q) || "seabird".contains(q) || "sapling".contains(q)
                || "food web".contains(q) || "shark".contains(q) || "wild dog".contains(q))) {
            hits.add(new SearchHit("Ecology as a web",
                    "Rats in the stores, reef bleaching, turtles, a beached whale — the island as one food web",
                    new Page(ECOLOGY), null));
        }
        // De-duplicate (food kinds appear once per stored item) and cap.
        List<SearchHit> unique = new ArrayList<>();
        for (SearchHit h : hits) {
            boolean seen = false;
            for (SearchHit u : unique) {
                if (u.label.equals(h.label) && u.page.kind == h.page.kind && u.page.id == h.page.id) {
                    seen = true; break;
                }
            }
            if (!seen) unique.add(h);
            if (unique.size() >= 25) break;
        }
        hits.clear();
        hits.addAll(unique);
    }

    // ------------------------------------------------------------ link helpers

    private TextView personLink(final Person p) {
        TextView link = WikiUi.link(this, p.fullName(), new View.OnClickListener() {
            @Override public void onClick(View v) { navigate(new Page(PERSON, p.id)); }
        });
        // Long-press peeks (v1.8.11): a preview sheet with the key
        // number, status, summary and chips, plus Open. Tap still
        // navigates directly; the long-press consumes the gesture so
        // the tap does not also fire. The person is re-read under the
        // sim lock at press time, never cached from render time.
        link.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                synchronized (SimStore.LOCK) {
                    Sim sim = SimStore.sim();
                    Person fresh = sim == null ? null : sim.getPerson(p.id);
                    if (fresh != null) {
                        CodexPeek.show(codexNav, sim, fresh);
                    }
                }
                return true;
            }
        });
        return link;
    }

    private TextView placeLink(final Types.Place place) {
        return WikiUi.link(this, WikiUi.pretty(place.name()), new View.OnClickListener() {
            @Override public void onClick(View v) { navigate(new Page(PLACE, place)); }
        });
    }

    private TextView factionLink(final Faction f) {
        return WikiUi.link(this, f.name, new View.OnClickListener() {
            @Override public void onClick(View v) { navigate(new Page(FACTION, f.id)); }
        });
    }

    private SharedPreferences uiPrefs() {
        return getSharedPreferences("castaway-ui", HOME);
    }

    private boolean isWatched(String key) {
        return uiPrefs().getBoolean("watch:" + key, false);
    }

    private void setWatched(String key, boolean watched) {
        SharedPreferences prefs = uiPrefs();
        Set<String> keys = new HashSet<>(
                prefs.getStringSet("watched_keys", new HashSet<String>()));
        if (watched) keys.add(key); else keys.remove(key);
        prefs.edit().putBoolean("watch:" + key, watched)
                .putStringSet("watched_keys", keys).apply();
    }
    private void openNoteEditor(String key, String title) {
        EditText input = new EditText(this);
        input.setText(uiPrefs().getString("note:" + key, ""));
        new AlertDialog.Builder(this)
                .setTitle("Note on " + title)
                .setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        uiPrefs().edit()
                                .putString("note:" + key, input.getText().toString().trim())
                                .apply();
                        renderCurrent();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Scroll the page to the section with this exact title. Posted, so a
     *  just-rendered page has laid out before the scroll runs (which also
     *  puts it after renderCurrent's scroll-restore post). */
    private void scrollToSectionExact(String title) {
        scrollToSection(title, false);
    }
    private void scrollToSection(final String target, final boolean prefix) {
        if (content == null || mainScroll == null) return;
        mainScroll.post(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < content.getChildCount(); i++) {
                    View child = content.getChildAt(i);
                    // Bare header TextView (v1.8.11): survivor-entry
                    // sections are a bare sectionHeader TextView plus
                    // a sibling card — "Infobox", "Right now",
                    // "Vitals", "Relationships", "Their log",
                    // "All data", "Final readings", "Remembered by".
                    if (child instanceof TextView) {
                        if (sectionMatches(((TextView) child).getText().toString(),
                                target, prefix)) {
                            mainScroll.scrollTo(0, child.getTop());
                            return;
                        }
                        continue;
                    }
                    if (!(child instanceof LinearLayout)) continue;
                    LinearLayout g = (LinearLayout) child;
                    // The old 2-child match, unchanged: a group whose
                    // first child is a TextView with the title.
                    if (g.getChildCount() == 2
                            && g.getChildAt(0) instanceof TextView
                            && sectionMatches(
                                    ((TextView) g.getChildAt(0)).getText().toString(),
                                    target, prefix)) {
                        mainScroll.scrollTo(0, child.getTop());
                        return;
                    }
                    // Header inside a card (v1.8.11): the Infobox
                    // label sits at index 0 inside its card, so scan
                    // the group's direct TextView children too.
                    for (int j = 0; j < g.getChildCount(); j++) {
                        View inner = g.getChildAt(j);
                        if (inner instanceof TextView
                                && sectionMatches(
                                        ((TextView) inner).getText().toString(),
                                        target, prefix)) {
                            mainScroll.scrollTo(0, child.getTop() + inner.getTop());
                            return;
                        }
                    }
                }
            }
        });
    }

    /**
     * Section-title match. Case-insensitive because
     * {@link CodexWidgets#sectionHeader} uppercases every label it
     * renders ("INFOBOX", "WHO'S ALIVE — 5 OF 10"), so a
     * case-sensitive exact match can never land on a real header —
     * including the pre-existing "Who's alive" call, whose header
     * also carries a " — N of M" count suffix (matched as a prefix
     * before the " — "). In prefix mode any leading match counts.
     */
    private static boolean sectionMatches(String text, String target, boolean prefix) {
        if (text == null || target == null) return false;
        String t = text.trim();
        String g = target.trim();
        if (prefix) {
            return t.equalsIgnoreCase(g)
                    || t.toUpperCase(Locale.US).startsWith(g.toUpperCase(Locale.US));
        }
        return t.equalsIgnoreCase(g)
                || t.toUpperCase(Locale.US)
                        .startsWith(g.toUpperCase(Locale.US) + " \u2014 ");
    }

    /** Next / previous person in sim.people order for the ScrollView
     *  swipe (v1.8.11); clamps at the ends (no wrap). The target id
     *  is resolved under the sim lock, then navigated to outside it.
     *  No-op unless the top page is a person page. */
    private void swipeToSibling(int delta) {
        if (stack.isEmpty() || stack.get(stack.size() - 1).kind != PERSON) return;
        final int currentId = stack.get(stack.size() - 1).id;
        int targetId = -1;
        synchronized (SimStore.LOCK) {
            Sim sim = SimStore.sim();
            if (sim == null) return;
            int index = -1;
            for (int i = 0; i < sim.people.size(); i++) {
                if (sim.people.get(i).id == currentId) {
                    index = i;
                    break;
                }
            }
            if (index < 0) return;
            int target = index + delta;
            if (target < 0 || target >= sim.people.size()) return;
            targetId = sim.people.get(target).id;
        }
        if (targetId >= 0) {
            navigate(new Page(PERSON, targetId));
        }
    }

    /**
     * Sticky day header (v1.8.11): on the Log page, pins "Day N" for
     * the last day-header child whose top is above the scroll
     * position; hidden at the top of the page (no header passed yet)
     * and on every other page. Called on scroll and after each
     * re-render's scroll restore — the bar itself lives outside
     * {@code content}, so rebuilds never detach it.
     */
    private void updateStickyDayHeader() {
        if (stickyDayBar == null || mainScroll == null || content == null) return;
        if (stack.isEmpty() || stack.get(stack.size() - 1).kind != CodexNav.PAGE_FULL_LOG) {
            stickyDayBar.setVisibility(View.GONE);
            return;
        }
        int scrollY = mainScroll.getScrollY();
        String day = null;
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (!(child instanceof TextView)) continue;
            String d = dayHeaderNumber(((TextView) child).getText().toString());
            if (d == null) continue;
            if (child.getTop() <= scrollY) {
                day = d;
            } else {
                break;
            }
        }
        if (day == null) {
            stickyDayBar.setVisibility(View.GONE);
            return;
        }
        stickyDayBar.setText("Day " + day);
        stickyDayBar.setVisibility(View.VISIBLE);
    }

    /** The day number of a "Day N" section header ("DAY 5" — the
     *  header is uppercased by sectionHeader), or null. */
    private static String dayHeaderNumber(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.length() <= 4 || !t.substring(0, 4).equalsIgnoreCase("DAY ")) {
            return null;
        }
        String rest = t.substring(4).trim();
        if (rest.isEmpty()) return null;
        for (int i = 0; i < rest.length(); i++) {
            if (!Character.isDigit(rest.charAt(i))) return null;
        }
        return rest;
    }
    private void showAboutDialog() {
        // Verbatim the intro's About text (CodexIntro.ABOUT_TEXT):
        // the "— the island never pauses." insertion is removed so
        // the About dialog and intro screen 1 match word for word.
        new AlertDialog.Builder(this)
                .setTitle("About Castaway")
                .setMessage("Castaway is a living wiki over a real-time island simulation. "
                        + "Time passes on the island as it does for you, even while the app "
                        + "is closed. You can speed it up under More. "
                        + "Tap any name to open that page.")
                .setPositiveButton("OK", null)
                .show();
    }
}
