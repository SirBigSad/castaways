package com.castaway.sim;

import android.app.AlertDialog;
import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.castaway.sim.engine.Civilization;
import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;
import com.castaway.sim.engine.Types;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Peek preview sheet (v1.8.11, chunk K): a long-press preview of a
 * person — name, health key number, status word, the survivor
 * entry's summary fragments, up to 4 chips (role + top traits), and
 * an "Open" button that navigates to the full page. Tap navigation
 * is untouched: the peek only fires from a long-press on a person
 * link ({@code MainActivity.personLink}).
 *
 * <p>Read-only: no sim state is mutated, no RNG is consumed. The
 * status word, summary fragments, derived role and trait list are
 * the survivor entry's own rules, replicated here because the
 * originals are private to {@code CodexSurvivor} — health % ·
 * activity word · place · derived role, joined with " · "; the role
 * is the camp's named specialist title else the top skill through
 * {@code Civilization.titleFor}; traits are the boolean flags on
 * Person plus the first three Personality habits. All colours,
 * spacing and fonts come from {@link CodexTheme}.
 */
public final class CodexPeek {

    private CodexPeek() {}

    /** Maximum chips on the peek sheet: role first, then traits. */
    private static final int MAX_CHIPS = 4;

    /** Show the peek sheet for {@code p}. */
    public static void show(final CodexNav nav, final Sim sim, final Person p) {
        final Context ctx = nav.context();
        final LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        int padding = CodexTheme.dp(ctx, CodexTheme.SCREEN_PADDING);
        container.setPadding(padding, padding, padding, padding);

        TextView name = new TextView(ctx);
        name.setText(p.fullName());
        CodexTheme.setFace(name, CodexTheme.title(ctx));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_TITLE);
        name.setTextColor(CodexTheme.TEXT_PRIMARY);
        container.addView(name);

        int health = (int) p.body.overallHealth();
        TextView healthLabel = new TextView(ctx);
        healthLabel.setText("HEALTH");
        CodexTheme.setFace(healthLabel, CodexTheme.label(ctx));
        healthLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_LABEL);
        healthLabel.setTextColor(CodexTheme.TEXT_MUTED);
        healthLabel.setLetterSpacing(CodexTheme.LETTER_SPACING_LABEL);
        LinearLayout.LayoutParams labelParams = matchWrap();
        labelParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_12);
        healthLabel.setLayoutParams(labelParams);
        container.addView(healthLabel);

        int color = health < CodexTheme.DANGER_THRESHOLD
                ? CodexTheme.STAT_DANGER : CodexTheme.statColorFor("health");
        container.addView(CodexWidgets.keyNumber(ctx, health + "%", color));

        TextView status = new TextView(ctx);
        status.setText(activityWord(p));
        CodexTheme.setFace(status, CodexTheme.body(ctx));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, CodexTheme.TEXT_BODY);
        status.setTextColor(CodexTheme.TEXT_SECONDARY);
        LinearLayout.LayoutParams statusParams = matchWrap();
        statusParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
        status.setLayoutParams(statusParams);
        container.addView(status);

        container.addView(CodexWidgets.summaryLine(ctx, summaryText(sim, p)));

        List<String> chips = peekChips(sim, p);
        if (!chips.isEmpty()) {
            LinearLayout chipRow = new LinearLayout(ctx);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            for (String chip : chips) {
                TextView chipView = CodexWidgets.chip(ctx, chip);
                LinearLayout.LayoutParams chipParams =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT);
                chipParams.rightMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
                chipView.setLayoutParams(chipParams);
                chipRow.addView(chipView);
            }
            HorizontalScrollView chipScroll = new HorizontalScrollView(ctx);
            LinearLayout.LayoutParams scrollParams = matchWrap();
            scrollParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_8);
            chipScroll.setLayoutParams(scrollParams);
            chipScroll.addView(chipRow);
            container.addView(chipScroll);
        }

        final AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setView(container)
                .setCancelable(true)
                .create();
        TextView open = CodexWidgets.primaryButton(ctx, "Open",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        nav.go(CodexNav.PAGE_PERSON, p.id);
                    }
                });
        LinearLayout.LayoutParams openParams = matchWrap();
        openParams.topMargin = CodexTheme.dp(ctx, CodexTheme.SPACE_16);
        open.setLayoutParams(openParams);
        container.addView(open);

        dialog.show();
    }

    /** Role chip first, then traits, capped at {@link #MAX_CHIPS}. */
    private static List<String> peekChips(Sim sim, Person p) {
        List<String> out = new ArrayList<>();
        String role = roleFor(sim, p);
        if (role != null && !role.isEmpty()) {
            out.add(role);
        }
        for (String trait : traitList(p)) {
            if (out.size() >= MAX_CHIPS) break;
            if (!out.contains(trait)) {
                out.add(trait);
            }
        }
        return out;
    }

    /**
     * The activity word for the status line: the same word the roster
     * shows for this person (CodexRoster.statusOf / CodexSurvivor
     * .activityWord, replicated — both are private): Injured below
     * 50% health or with any body condition, Exploring, Resting,
     * else Working; Departed / Deceased for the dead and departed.
     */
    private static String activityWord(Person p) {
        if (p.departed) return "Departed";
        if (!p.alive) return "Deceased";
        if ((int) Math.round(p.body.overallHealth()) < CodexTheme.VITALS_MAX / 2
                || !p.body.conditions.isEmpty()) return "Injured";
        if (p.activity == Types.Activity.EXPLORE) return "Exploring";
        if (p.activity == Types.Activity.REST || p.activity == Types.Activity.SLEEP
                || p.activity == Types.Activity.WITHDRAWN
                || p.activity == Types.Activity.IDLE) return "Resting";
        return "Working";
    }

    /**
     * Summary-line text (doc 4.3): DATA FRAGMENTS ONLY, never a
     * sentence — health % · activity word · place · derived role,
     * joined with " · ". A missing fragment (no role for a baby) is
     * omitted, not faked.
     */
    private static String summaryText(Sim sim, Person p) {
        StringBuilder sb = new StringBuilder();
        sb.append((int) p.body.overallHealth()).append("%");
        String activity = activityWord(p);
        if (activity != null && !activity.isEmpty()) sb.append(" · ").append(activity);
        String place = WikiUi.pretty(p.location.name());
        if (place != null && !place.isEmpty()) sb.append(" · ").append(place);
        String role = roleFor(sim, p);
        if (role != null && !role.isEmpty()) sb.append(" · ").append(role);
        return sb.toString();
    }

    /**
     * Role (doc 5.3). No engine role field exists, so the role is
     * DERIVED, never stored: the camp's named specialist title when
     * Civilization has named one (sim.civilization.specialists),
     * else the person's highest skill through
     * Civilization.titleFor. No skill above 0 (a baby) -> no role.
     */
    private static String roleFor(Sim sim, Person p) {
        String named = sim.civilization.specialists.get(p.id);
        if (named != null && !named.isEmpty()) return displayRole(named);
        Types.Skill best = null;
        double bestValue = 0;
        for (Types.Skill s : Types.Skill.values()) {
            double v = p.skill(s);
            if (v > bestValue) {
                bestValue = v;
                best = s;
            }
        }
        if (best == null) return null;
        return displayRole(Civilization.titleFor(best));
    }

    /** "the fisher" -> "Fisher"; "the fire-keeper" -> "Fire-keeper". */
    private static String displayRole(String title) {
        String t = title == null ? "" : title.trim();
        if (t.toLowerCase(Locale.ROOT).startsWith("the ")) t = t.substring(4);
        if (t.isEmpty()) return t;
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /**
     * Traits (doc 5.3). The engine has no trait list: the real
     * traits are the boolean flags on Person (diabetic, asthmatic,
     * smoker, shellfish allergy, bad knees, needs glasses, quick
     * temper, pregnant) plus the first three Personality habits.
     */
    private static List<String> traitList(Person p) {
        List<String> traits = new ArrayList<>();
        if (p.diabetic) traits.add("Type 2 diabetes");
        if (p.asthmatic) traits.add("Asthma");
        if (p.smoker) traits.add("Smoker");
        if (p.shellfishAllergy) traits.add("Shellfish allergy");
        if (p.badKnees) traits.add("Bad knees");
        if (p.needsGlasses) traits.add("Needs glasses");
        if (p.quickTemper) traits.add("Quick temper");
        if (p.pregnant && p.alive) traits.add("Pregnant");
        if (p.mind.personality != null) {
            for (int i = 0; i < Math.min(3, p.mind.personality.habits.size()); i++) {
                traits.add(p.mind.personality.habits.get(i));
            }
        }
        return traits;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }
}
