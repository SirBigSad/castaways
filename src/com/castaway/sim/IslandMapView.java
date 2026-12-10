package com.castaway.sim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.castaway.sim.engine.BeyondIsland;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Types;

import java.util.ArrayList;
import java.util.List;

/**
 * Small island map (mockup): dark-teal sea, one dark-green island blob,
 * and a small unlabelled coloured dot for each DISCOVERED place.
 * Undiscovered places are not drawn at all. Tapping a dot opens that
 * place's page.
 *
 * <p>v1.8.11 Codex redesign (doc 5.1, 4.3, 4.5):
 * <ul>
 *   <li>Explored fog: a semi-transparent ink veil covers the whole map,
 *       with clear pools cut around each discovered place and the camp
 *       (BEACH), so explored areas read as lit and unexplored areas as
 *       fogged. Place dots and survivor dots are drawn AFTER the fog, so
 *       the fog can never hide a discovered place dot or its label.
 *   <li>Survivor status dots: one small dot per living person who is
 *       actually on the island, at their current place's map position,
 *       coloured by the doc 4.2 status — worst of (health, water, food),
 *       critical below {@code STATUS_CRITICAL_AT}, watch below
 *       {@code STATUS_WATCH_AT}, else good. Deceased, departed and
 *       missing-at-sea people get no dot. A survivor dot is smaller than
 *       a place dot and carries a thin ink ring, so the two never read
 *       as the same thing; a critical dot gets a thicker ring as the
 *       non-colour second cue (doc 3.9).
 *   <li>Cluster pins at 50+ scale (doc 4.5): when the island holds 50 or
 *       more living people on it and 2+ share one place, that place shows
 *       a single cluster pin — a status-coloured dot (worst status inside)
 *       with a count badge — instead of overlapping dots. Below 50
 *       survivors the behaviour is unchanged (one dot per person).
 *   <li>Survivor dots sit on a ring around their place marker (golden
 *       angle steps, so they never stack exactly); the cluster pin sits
 *       to the right of its marker, clear of the place dot.
 * </ul>
 *
 * <p>Drawn in a fixed virtual space (360 x 230) and scaled to the view.
 *
 * <p>Host wiring (the coordinator wires these in CodexIsland — this file
 * only defines the listeners, it never touches the host):
 * <ul>
 *   <li>{@link #setSurvivors(List, Sim)} — pass
 *       {@code sim.alivePeople()} and the {@code Sim}; the view filters
 *       out the deceased, the departed and the missing-at-sea itself.
 *   <li>{@link #setOnSurvivorSelected(OnSurvivorSelected)} — tap a
 *       survivor dot: {@code nav.go(CodexNav.PAGE_PERSON, personId)}.
 *   <li>{@link #setOnPlaceRosterSelected(OnPlaceRosterSelected)} — tap a
 *       cluster pin: open the Survivors roster filtered to that place.
 *       No place-filtered roster navigation exists yet (CodexRoster only
 *       filters by status), so the host must add it or open the roster
 *       unfiltered; the listener delivers the place either way.
 * </ul>
 */
public class IslandMapView extends View {
    public interface OnPlaceSelected { void onPlace(Types.Place place); }

    /** Tap a survivor dot: open that survivor's entry page. */
    public interface OnSurvivorSelected { void onSurvivor(int personId); }

    /** Tap a cluster pin: open the Survivors roster filtered to that place. */
    public interface OnPlaceRosterSelected { void onPlaceRoster(Types.Place place); }

    private static final float VW = 360f;
    private static final float VH = 230f;

    /** Marker centers in virtual coordinates. */
    private static final float[][] MARKERS = new float[Types.Place.values().length][];
    static {
        MARKERS[Types.Place.BEACH.ordinal()]  = new float[]{180, 196};
        MARKERS[Types.Place.JUNGLE.ordinal()] = new float[]{118, 118};
        MARKERS[Types.Place.STREAM.ordinal()] = new float[]{214, 128};
        MARKERS[Types.Place.SPRING.ordinal()] = new float[]{262, 66};
        MARKERS[Types.Place.CAVE.ordinal()]   = new float[]{74, 62};
        MARKERS[Types.Place.HILLTOP.ordinal()]= new float[]{180, 44};
        MARKERS[Types.Place.CLIFFS.ordinal()] = new float[]{308, 128};
        MARKERS[Types.Place.COVE.ordinal()]   = new float[]{322, 190};
        // v2.0 Phase 1: eight new places on the island blob. Spacing
        // checked against the existing markers (>= ~20 units apart where
        // possible; closest pair is FALLS/STREAM at 35). SIGNAL_POINT is
        // at (300,90), not the task's (330,60) — (330,60) sits off the
        // blob, and (310,80) sat ~1 unit inside its edge (the dot would
        // straddle the coastline); (300,90) is ~15 units inside, 39 from
        // the nearest marker (CLIFFS). All eight verified inside the blob
        // path by point-in-polygon over the sampled cubic path.
        MARKERS[Types.Place.CRATER.ordinal()]        = new float[]{150, 70};
        MARKERS[Types.Place.FAR_BEACH.ordinal()]     = new float[]{288, 168};
        MARKERS[Types.Place.MANGROVE.ordinal()]      = new float[]{95, 165};
        MARKERS[Types.Place.VALLEY.ordinal()]        = new float[]{225, 95};
        MARKERS[Types.Place.OLD_SETTLEMENT.ordinal()] = new float[]{145, 150};
        MARKERS[Types.Place.FALLS.ordinal()]         = new float[]{250, 105};
        MARKERS[Types.Place.SIGNAL_POINT.ordinal()]  = new float[]{300, 90};
        MARKERS[Types.Place.DEEP_JUNGLE.ordinal()]   = new float[]{155, 110};
    }

    /** The camp sits at the beach (first campfire, canoe, landing site);
     *  BEACH is discovered from the start, so the camp pool is lit. */
    private static final Types.Place CAMP_PLACE = Types.Place.BEACH;

    /** Marker dot colours: the stat tokens, cycled by place, so a dot
     *  never needs a label (mockup). */
    private static final int[] MARKER_COLORS = {
            CodexTheme.STAT_HEALTH, CodexTheme.STAT_WATER,
            CodexTheme.STAT_FOOD, CodexTheme.STAT_ENERGY,
            CodexTheme.STAT_DANGER };

    // Fog: opacity of the ink veil (a plain opacity, not a colour — the
    // colour itself is CodexTheme.BG_PAGE). 170/255 leaves the island
    // readable as a shape while unexplored ground reads as fogged.
    private static final int FOG_ALPHA = 170;
    /** Radius of a lit pool cut in the fog around a discovered place. */
    private static final float FOG_CLEAR_RADIUS = 26f;

    // Survivor dots (virtual units).
    /** Survivor dot radius: smaller than a place dot (5). */
    private static final float SURVIVOR_DOT_RADIUS = 3.5f;
    /** Distance of a survivor dot from its place marker's centre. */
    private static final float SURVIVOR_RING_RADIUS = 12f;
    /** Golden-angle step between dots sharing a place, so they spread
     *  around the ring instead of stacking. Deterministic, no RNG. */
    private static final float SURVIVOR_RING_STEP_DEGREES = 137.5f;
    /** Cluster pin radius (bigger than a survivor dot, smaller than a
     *  place dot + ring). */
    private static final float CLUSTER_PIN_RADIUS = 9f;
    /** Cluster pin offset from its place marker (to the right, clear of
     *  the place dot: pin edge lands 1 unit past the dot's edge). */
    private static final float CLUSTER_DX = 15f;

    // Tap hit radii (virtual units). Place radius is unchanged (22).
    private static final float HIT_SURVIVOR = 14f;
    private static final float HIT_CLUSTER = 16f;

    /** Doc 4.5: clusters only at 50+ survivors; below that, one dot
     *  per person even when several share a place. */
    private static final int CLUSTER_MIN_TOTAL = 50;

    /** One snapshot row per living person on the island. */
    private static final class Dot {
        final int personId;
        final Types.Place place;
        /** Worst of (health, water, food), 0-100. Colour is resolved at
         *  draw time from the CodexTheme status tokens. */
        final int worst;

        Dot(int personId, Types.Place place, int worst) {
            this.personId = personId;
            this.place = place;
            this.worst = worst;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean[] discovered = new boolean[Types.Place.values().length];
    private final List<Dot> dots = new ArrayList<>();
    private OnPlaceSelected listener;
    private OnSurvivorSelected survivorListener;
    private OnPlaceRosterSelected rosterListener;

    public IslandMapView(Context ctx) { super(ctx); }
    public IslandMapView(Context ctx, AttributeSet attrs) { super(ctx, attrs); }

    /** Snapshot of which places are discovered (call under SimStore.LOCK). */
    public void setDiscovered(boolean[] discovered) {
        if (discovered != null) {
            System.arraycopy(discovered, 0, this.discovered, 0,
                    Math.min(discovered.length, this.discovered.length));
        }
        invalidate();
    }

    /**
     * Snapshot of the living people to draw as status dots (call under
     * SimStore.LOCK, alongside {@link #setDiscovered}). The view filters
     * the list itself: deceased and departed people are never on the
     * island, and — when {@code sim} is supplied — neither are people
     * missing at sea after a lost canoe trip
     * ({@link BeyondIsland#isMissing(Sim, int)}). People at undiscovered
     * places get no dot either (a dot would leak the place through the
     * fog); they are filtered at draw time against the discovered set.
     * Read-only: no sim state is mutated, no RNG is consumed.
     */
    public void setSurvivors(List<Person> people, Sim sim) {
        dots.clear();
        if (people != null) {
            for (Person p : people) {
                if (p == null || !p.alive || p.departed) continue;
                if (sim != null && BeyondIsland.isMissing(sim, p.id)) continue;
                // Status (doc 4.2): worst of health / water / food.
                // Water is body.hydration and food is body.hunger — the
                // same fields the roster's vitals use.
                int worst = (int) Math.min(Math.min(
                        p.body.overallHealth(), p.body.hydration), p.body.hunger);
                dots.add(new Dot(p.id, p.location, worst));
            }
        }
        invalidate();
    }

    /**
     * Snapshot without a Sim: deceased / departed are still filtered,
     * but missing-at-sea people cannot be told apart — prefer
     * {@link #setSurvivors(List, Sim)}.
     */
    public void setSurvivors(List<Person> people) {
        setSurvivors(people, null);
    }

    public void setOnPlaceSelected(OnPlaceSelected listener) { this.listener = listener; }

    public void setOnSurvivorSelected(OnSurvivorSelected listener) {
        this.survivorListener = listener;
    }

    public void setOnPlaceRosterSelected(OnPlaceRosterSelected listener) {
        this.rosterListener = listener;
    }

    /** Doc 4.2 status colour for a worst-vital value. */
    private static int statusColor(int worst) {
        if (worst < CodexTheme.STATUS_CRITICAL_AT) return CodexTheme.STATUS_CRITICAL;
        if (worst < CodexTheme.STATUS_WATCH_AT) return CodexTheme.STATUS_WATCH;
        return CodexTheme.STATUS_GOOD;
    }

    /** Dots at one place, in snapshot order (already filtered to living,
     *  present people by {@link #setSurvivors(List, Sim)}). */
    private List<Dot> dotsAt(Types.Place place) {
        List<Dot> out = new ArrayList<>();
        for (Dot d : dots) {
            if (d.place == place) out.add(d);
        }
        return out;
    }

    /** True when this place draws one cluster pin instead of per-person dots. */
    private boolean clustersAt(Types.Place place) {
        return dots.size() >= CLUSTER_MIN_TOTAL && dotsAt(place).size() >= 2;
    }

    /** Centre of one survivor dot on the ring around its place marker. */
    private static float[] survivorCenter(float[] marker, int index) {
        double angle = Math.toRadians(index * SURVIVOR_RING_STEP_DEGREES);
        return new float[]{
                marker[0] + SURVIVOR_RING_RADIUS * (float) Math.cos(angle),
                marker[1] + SURVIVOR_RING_RADIUS * (float) Math.sin(angle)};
    }

    /** Centre of a cluster pin for a place (right of its marker). */
    private static float[] clusterCenter(float[] marker) {
        return new float[]{marker[0] + CLUSTER_DX, marker[1]};
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth() / VW, getHeight() / VH);
        float ox = (getWidth() - VW * scale) / 2f;
        float oy = (getHeight() - VH * scale) / 2f;
        canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(scale, scale);

        // Sea: dark teal (mockup — CodexTheme.MAP_SEA).
        paint.setColor(CodexTheme.MAP_SEA);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(0, 0, VW, VH, 18, 18, paint);

        // Island: a single dark-green blob (mockup — CodexTheme.MAP_ISLAND).
        paint.setColor(CodexTheme.MAP_ISLAND);
        Path island = new Path();
        island.moveTo(60, 200);
        island.cubicTo(40, 130, 70, 60, 150, 40);
        island.cubicTo(230, 20, 320, 60, 335, 120);
        island.cubicTo(345, 165, 310, 205, 230, 212);
        island.cubicTo(150, 218, 75, 215, 60, 200);
        island.close();
        canvas.drawPath(island, paint);

        // Explored fog (doc 5.1): an ink veil over the whole map with
        // clear pools cut around each discovered place and the camp.
        // saveLayer + CLEAR erases only inside this offscreen layer, so
        // the sea and island underneath survive; the pools are cut BEFORE
        // any dot is drawn, and the dots are drawn after, so the fog can
        // never hide a discovered place dot (or a survivor dot).
        int layer = canvas.saveLayer(null, null);
        paint.setXfermode(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CodexTheme.BG_PAGE);
        paint.setAlpha(FOG_ALPHA);
        canvas.drawRect(0, 0, VW, VH, paint);
        paint.setAlpha(255);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        for (Types.Place p : Types.Place.values()) {
            if (!discovered[p.ordinal()]) continue;
            float[] m = MARKERS[p.ordinal()];
            canvas.drawCircle(m[0], m[1], FOG_CLEAR_RADIUS, paint);
        }
        float[] camp = MARKERS[CAMP_PLACE.ordinal()];
        canvas.drawCircle(camp[0], camp[1], FOG_CLEAR_RADIUS, paint);
        paint.setXfermode(null);
        canvas.restoreToCount(layer);

        // Markers: small unlabelled coloured dots for discovered places
        // only (mockup). Tapping a dot still opens the place (see
        // onTouchEvent — hit radius unchanged).
        for (Types.Place p : Types.Place.values()) {
            if (!discovered[p.ordinal()]) continue;
            float[] m = MARKERS[p.ordinal()];
            paint.setColor(MARKER_COLORS[p.ordinal() % MARKER_COLORS.length]);
            canvas.drawCircle(m[0], m[1], 5, paint);
        }

        // Survivor status dots (doc 4.3): one per living person on the
        // island, at their current place — only where the place is
        // discovered, so no dot leaks an undiscovered place through the
        // fog. Smaller than a place dot, with a thin ink ring; critical
        // dots get a thicker ring as the non-colour second cue (doc 3.9).
        // At 50+ survivors, 2+ people at one place collapse into a single
        // cluster pin (doc 4.5) in the worst status inside, with a count
        // badge (a number, not a sentence).
        for (Types.Place p : Types.Place.values()) {
            if (!discovered[p.ordinal()]) continue;
            float[] m = MARKERS[p.ordinal()];
            List<Dot> here = dotsAt(p);
            if (here.isEmpty()) continue;
            if (clustersAt(p)) {
                int worst = here.get(0).worst;
                for (Dot d : here) worst = Math.min(worst, d.worst);
                float[] c = clusterCenter(m);
                int color = statusColor(worst);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color);
                canvas.drawCircle(c[0], c[1], CLUSTER_PIN_RADIUS, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(CodexTheme.BG_PAGE);
                paint.setStrokeWidth(worst < CodexTheme.STATUS_CRITICAL_AT
                        ? CodexTheme.STROKE_3 : CodexTheme.STROKE_2);
                canvas.drawCircle(c[0], c[1], CLUSTER_PIN_RADIUS, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(CodexTheme.BG_PAGE);
                paint.setTypeface(CodexTheme.data(getContext()));
                paint.setTextSize(CodexTheme.sp(getContext(), CodexTheme.TEXT_DATA));
                paint.setTextAlign(Paint.Align.CENTER);
                Paint.FontMetrics fm = paint.getFontMetrics();
                float baseline = c[1] - (fm.ascent + fm.descent) / 2f;
                canvas.drawText(String.valueOf(here.size()), c[0], baseline, paint);
                continue;
            }
            for (int i = 0; i < here.size(); i++) {
                Dot d = here.get(i);
                float[] c = survivorCenter(m, i);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(statusColor(d.worst));
                canvas.drawCircle(c[0], c[1], SURVIVOR_DOT_RADIUS, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(CodexTheme.BG_PAGE);
                paint.setStrokeWidth(d.worst < CodexTheme.STATUS_CRITICAL_AT
                        ? CodexTheme.STROKE_2 : CodexTheme.STROKE_1);
                canvas.drawCircle(c[0], c[1], SURVIVOR_DOT_RADIUS, paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_UP) return true;
        float scale = Math.min(getWidth() / VW, getHeight() / VH);
        float ox = (getWidth() - VW * scale) / 2f;
        float oy = (getHeight() - VH * scale) / 2f;
        float vx = (event.getX() - ox) / scale;
        float vy = (event.getY() - oy) / scale;

        // Nearest place dot (hit radius unchanged at 22).
        Types.Place bestPlace = null;
        float bestPlaceD = 22f;
        if (listener != null) {
            for (Types.Place p : Types.Place.values()) {
                if (!discovered[p.ordinal()]) continue;
                float[] m = MARKERS[p.ordinal()];
                float d = (float) Math.hypot(vx - m[0], vy - m[1]);
                if (d < bestPlaceD) { bestPlaceD = d; bestPlace = p; }
            }
        }

        // Nearest survivor dot or cluster pin. Survivor dots are offset
        // from their place marker, so a tap on a dot is nearer to the dot
        // than to the place dot — nearest-distance picks the right target.
        Dot bestDot = null;
        Types.Place bestCluster = null;
        float bestPersonD = Float.MAX_VALUE;
        for (Types.Place p : Types.Place.values()) {
            if (!discovered[p.ordinal()]) continue;
            float[] m = MARKERS[p.ordinal()];
            List<Dot> here = dotsAt(p);
            if (here.isEmpty()) continue;
            if (clustersAt(p)) {
                if (rosterListener == null) continue;
                float[] c = clusterCenter(m);
                float d = (float) Math.hypot(vx - c[0], vy - c[1]);
                if (d < HIT_CLUSTER && d < bestPersonD) {
                    bestPersonD = d;
                    bestCluster = p;
                    bestDot = null;
                }
                continue;
            }
            if (survivorListener == null) continue;
            for (int i = 0; i < here.size(); i++) {
                float[] c = survivorCenter(m, i);
                float d = (float) Math.hypot(vx - c[0], vy - c[1]);
                if (d < HIT_SURVIVOR && d < bestPersonD) {
                    bestPersonD = d;
                    bestDot = here.get(i);
                    bestCluster = null;
                }
            }
        }

        // Person targets win ties (a tap exactly on a survivor dot is
        // also inside the place dot's 22-unit radius).
        if (bestDot != null || bestCluster != null) {
            if (bestPersonD <= bestPlaceD) {
                if (bestDot != null) survivorListener.onSurvivor(bestDot.personId);
                else rosterListener.onPlaceRoster(bestCluster);
                return true;
            }
        }
        if (bestPlace != null) listener.onPlace(bestPlace);
        return true;
    }
}
