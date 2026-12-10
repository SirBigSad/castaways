package com.castaway.sim.engine;

/**
 * Tool wear and repair — v1.5 H18.
 *
 * <p>{@link Tool#condition} existed since v1.0 but nothing ever decreased
 * it: tools were immortal. Now tools wear with use (see the
 * {@code wearTool} call sites in {@link Agent}), degrade below usability
 * (condition &le; 10 — {@link Sim#hasTool} already treats those as
 * unusable), and get repaired by the MAINTAIN activity, which used to
 * repair structures only.
 *
 * <p>Wear never destroys a tool outright: it bottoms out at condition 5,
 * a broken tool that can be repaired back into service. Threshold
 * crossings are logged once each, in plain language.
 */
public final class ToolWear {

    private ToolWear() {}

    /** Condition at or below which a tool is broken and unusable. */
    public static final double BROKEN_AT = 10;
    /** Wear never takes a tool below this — a broken tool is repairable. */
    public static final double WEAR_FLOOR = 5;
    /** Condition restored by one MAINTAIN repair. */
    public static final double REPAIR_AMOUNT = 15;

    /** First usable tool of the type, or the first broken one if no usable
     *  one exists, or null when the camp has none at all. */
    public static Tool findTool(Sim sim, Types.ToolType type) {
        Tool broken = null;
        for (Tool t : sim.island.tools) {
            if (t.type != type) continue;
            if (t.condition > BROKEN_AT) return t;
            if (broken == null) broken = t;
        }
        return broken;
    }

    /** Wear the camp's tool of the given type by {@code amount}. No-ops
     *  when the camp has no such tool. Logs when the tool crosses the
     *  worn / bad-shape / broken thresholds. */
    public static void wearTool(Sim sim, Person user, Types.ToolType type, double amount) {
        Tool t = findTool(sim, type);
        if (t == null) return;
        double prev = t.condition;
        // v2.0 bigger island: hafts and shafts cut from the ironwood stand
        // outlast the soft jungle wood by a long way.
        if (sim.island.isDiscovered(Types.Place.IRONWOOD_STAND)) amount *= 0.6;
        t.condition = Body.clamp(t.condition - amount, WEAR_FLOOR, 100);
        String name = type.name().toLowerCase().replace('_', ' ');
        if (prev >= 50 && t.condition < 50) {
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, user.id, Phrasing.pickLog(sim,
                    "The " + name + " " + user.firstName + " uses is wearing out.",
                    "The " + name + " " + user.firstName + " uses is getting thin and tired.",
                    "The " + name + " is wearing down in " + user.firstName + "'s hands."));
        } else if (prev >= 25 && t.condition < 25) {
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, user.id, Phrasing.pickLog(sim,
                    "The " + name + " is in bad shape — frayed and blunt, barely holding together.",
                    "The " + name + " is falling apart — frayed, blunt, barely holding together.",
                    "The " + name + " has seen better days. It is frayed and blunt and barely holding together."));
        } else if (prev > BROKEN_AT && t.condition <= BROKEN_AT) {
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, user.id, Phrasing.pickLog(sim,
                    "The " + name + " broke. It is useless now until someone repairs it.",
                    "The " + name + " finally gave out. It is useless until someone repairs it.",
                    "The " + name + " snapped. It is useless now until someone repairs it.",
                    "The " + name + " broke in " + user.firstName + "'s hands. It is useless until someone repairs it."));
        }
    }

    /** The most worn tool in camp (lowest condition), or null. */
    public static Tool worstTool(Sim sim) {
        Tool worst = null;
        for (Tool t : sim.island.tools) {
            if (worst == null || t.condition < worst.condition) worst = t;
        }
        return worst;
    }

    /** True when any camp tool is broken (condition &le; 10) and needs a
     *  MAINTAIN pass. Without this the repair activity is unreachable
     *  until a structure wears down, and broken tools just pile up. */
    public static boolean hasBrokenTool(Sim sim) {
        for (Tool t : sim.island.tools) {
            if (t.condition <= BROKEN_AT) return true;
        }
        return false;
    }

    /** Repair the camp's most worn tool by {@link #REPAIR_AMOUNT}.
     *  Called from the MAINTAIN activity resolution alongside the
     *  structure repairs. Practises tool-making a little. Logs when a
     *  broken tool comes back into service. */
    public static void repairWorstTool(Sim sim, Person p) {
        Tool t = worstTool(sim);
        if (t == null) return;
        double prev = t.condition;
        t.condition = Body.clamp(t.condition + REPAIR_AMOUNT, 0, 100);
        p.practice(Types.Skill.TOOL_MAKING, 0.15, sim.elapsedMinutes);
        if (prev <= BROKEN_AT && t.condition > BROKEN_AT) {
            String name = t.type.name().toLowerCase().replace('_', ' ');
            sim.log(sim.elapsedMinutes, EventLog.CRAFT, p.id, Phrasing.pickLog(sim,
                    p.firstName + " patched up the " + name + ". It will hold — for now.",
                    p.firstName + " mended the " + name + ". It will hold — for now.",
                    p.firstName + " got the " + name + " working again. It will hold — for now.",
                    p.firstName + " fixed the " + name + " as best " + Phrasing.subj(p) + " could. It will hold — for now."));
        }
    }

    /** Plain-language summary of the camp's tools for the camp page. */
    public static String describeTools(Sim sim) {
        if (sim.island.tools.isEmpty()) return "no tools yet";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sim.island.tools.size(); i++) {
            Tool t = sim.island.tools.get(i);
            if (i > 0) sb.append(i == sim.island.tools.size() - 1 ? " and " : ", ");
            sb.append(t.type.name().toLowerCase().replace('_', ' '));
            if (t.condition <= BROKEN_AT) sb.append(" (broken)");
            else if (t.condition < 50) sb.append(" (worn)");
        }
        return sb.toString();
    }
}
