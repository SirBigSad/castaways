package com.castaway.sim;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;

import com.castaway.sim.engine.EventLog;
import com.castaway.sim.engine.Faction;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Types;

import java.util.List;

/**
 * Navigation + app-action contract for the Castaway Codex screen renderers
 * (v1.8.6). The renderers live in their own files (CodexIsland,
 * CodexSurvivor, CodexLog, CodexRoster, CodexCodex, CodexSearch,
 * CodexWorld, CodexInspector, CodexEntity) and talk to the activity only
 * through this interface, so they compile and can be tested without the
 * activity. MainActivity implements it.
 *
 * Page kinds reuse MainActivity's numbers (0-29) so the existing stack
 * keeps working; ROSTER/CODEX/SEARCH are the three new tab pages.
 * Sim engine untouched: renderers read Sim state, never mutate it.
 */
public interface CodexNav {
    int PAGE_HOME = 0, PAGE_PERSON = 1, PAGE_PLACE = 2, PAGE_FACTION = 3,
            PAGE_TOOL = 4, PAGE_FOOD = 5, PAGE_CAMP = 6, PAGE_LOG = 7,
            PAGE_ESCAPE = 8, PAGE_KNOWLEDGE = 9, PAGE_PAST = 10,
            PAGE_BEYOND = 11, PAGE_WORKS = 12, PAGE_PLAY = 13,
            PAGE_MIND = 14, PAGE_SKY = 15, PAGE_ARRIVALS = 16,
            PAGE_ECOLOGY = 17, PAGE_CIVILIZATION = 18,
            PAGE_SACRED = 19, PAGE_NEW_PEOPLE = 20, PAGE_WAR_SHADOW = 21,
            PAGE_SEA_SKY = 22, PAGE_INVISIBLE = 23, PAGE_ARCHIVE = 24,
            PAGE_WORLD_MOVING_ON = 25,
            PAGE_FOOD_PRESERVING = 26, PAGE_FIRE_KEEPING = 27,
            // v1.9.1 longevity: 26-27 are L1/L2 (food preserving, fire
            // keeping — the foodfire worker's pages); 28-29 are L3/L4.
            PAGE_TREATMENT = 28, PAGE_PAIRS = 29,
            PAGE_ROSTER = 100, PAGE_CODEX = 101, PAGE_SEARCH = 102,
            PAGE_REPLAY = 103, PAGE_STATS = 104, PAGE_COMPARE = 105,
            PAGE_RELATIONSHIPS = 106, PAGE_GALLERY = 107,
            PAGE_PLANTS = 108, PAGE_ANIMALS = 109, PAGE_WEATHER = 110,
            // v2.0: the new Island tab, and the old deep-data pages kept
            // behind "All data" / "the full written log".
            PAGE_ISLAND = 111, PAGE_PERSON_DATA = 112, PAGE_FULL_LOG = 113,
            PAGE_PERSON_RAW = 114, PAGE_PLACE_RAW = 115, PAGE_CODEX_OLD = 116;

    /** One search result row for the Search tab (doc 5.6). */
    final class CodexSearchHit {
        public final String label;
        public final String sub;
        /** Key number shown on the right of the row (doc 5.6), may be null. */
        public final String keyNumber;
        /** Group heading: "Survivors", "Factions", "Items", "Places", "Events". */
        public final String group;
        public final int kind;
        public final int id;
        public final Types.Place place;

        public CodexSearchHit(String label, String sub, String keyNumber,
                String group, int kind, int id, Types.Place place) {
            this.label = label;
            this.sub = sub;
            this.keyNumber = keyNumber;
            this.group = group;
            this.kind = kind;
            this.id = id;
            this.place = place;
        }
    }

    Context context();

    void goHome();
    void go(int kind, int id);
    void goPlace(Types.Place place);
    void goBack();

    /** Tappable link views to an entity page (names stay links everywhere). */
    View personLink(Person p);
    View placeLink(Types.Place place);
    View factionLink(Faction f);
    View link(String text, View.OnClickListener onClick);

    /** Watch (follow) state — the old "Watched pages" / Watch tab. */
    boolean isWatched(String key);
    void setWatched(String key, boolean watched);

    /** Note editor — the old Talk/Edit tab action. */
    void openNoteEditor(String key, String title);

    void showToast(String text);
    void showAbout();
    void linkDriveFolder();
    void syncPicturesNow();
    void refresh();
    void scrollToSectionExact(String title);

    /** Picture library lookups (PictureBook). Null when no picture. */
    Bitmap portraitFor(String fullName);
    Bitmap placeImage(Types.Place place);
    Bitmap thingImage(String name);
    Bitmap eventImage(EventLog.Entry entry);
    Bitmap islandImage();

    /** Global search over the live sim (doc 5.6), grouped by type. */
    List<CodexSearchHit> search(String query);

    /** Opens the Search tab with {@code term} as the query (category chips). */
    void searchFor(String term);

    /** The saved player note for {@code key} ("home", "person:3", ...), or "" if none. */
    String readNote(String key);

    /** One-line picture-link status ("Linked ... last sync ..." / "Not linked" / error). */
    String driveLinkStatus();
}
