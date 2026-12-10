package com.castaway.sim.engine;

/** Shared enums for the simulation. */
public final class Types {

    private Types() {}

    /** Skills. Every person starts at ~0 and skills grow only by doing. */
    public enum Skill {
        FISHING, FORAGING, FIRE_MAKING, SHELTER_BUILDING, COOKING, WATER_FINDING,
        TOOL_MAKING, HUNTING, HEALING, PLANT_KNOWLEDGE, SWIMMING, CLIMBING,
        KNOT_TYING, PRESERVING, LEADERSHIP, TEACHING
    }    /** Places on the island. Some are discovered over time. */
    public enum Place {
        BEACH, JUNGLE, STREAM, SPRING, CAVE, HILLTOP, CLIFFS, COVE,
        // v2.0 Phase 1: appended at the end only, never inserted or
        // reordered — old saves index discovered[] by ordinal.
        CRATER, FAR_BEACH, MANGROVE, VALLEY, OLD_SETTLEMENT, FALLS,
        SIGNAL_POINT, DEEP_JUNGLE,
        // v2.0 "a real island": appended at the end only. LAGOON is the
        // reef-sheltered water east of the cove (fishable in any sea);
        // BIRD_ROCKS is the seabird colony on the north shore (eggs in season).
        LAGOON, BIRD_ROCKS,
        // v2.0 "bigger island": appended at the end only. Eight more
        // corners of a ten-kilometre island: bamboo and hardwood to cut,
        // a swamp, an inland lake, a second peak, a reef on the north
        // shore, sea caves under the east cliffs, and an islet off the
        // west coast that can only be reached across calm water.
        BAMBOO_GROVE, IRONWOOD_STAND, SWAMP, LAKE, HIGH_PEAK, NORTH_REEF, SEA_CAVES, ISLET
    }

    /** Tracked island resources (quantities in Island). */
    public enum Resource {
        FRESH_WATER, FISH, FRUIT, FIREWOOD, STONE, CLAY, HERBS, FIBRE, SHELLFISH
    }

    /** Wildlife populations. */
    public enum Wildlife {
        BIRDS, CRABS, FISH, PIGS, SNAKES, INSECTS,
        // v2.0 Phase 2a: appended at the end only, never inserted or
        // reordered — ordinals are persisted in structure[] and saves.
        // REEF_FISH (Far Beach), MUDFISH + MANGROVE_CRAB (Mangrove),
        // FRUIT_BAT (Deep Jungle).
        REEF_FISH, MUDFISH, MANGROVE_CRAB, FRUIT_BAT
    }

    /** Health conditions. Each has realistic progression, treatment (or lack
     *  of it) and consequences. Severity is 0..100. */
    public enum ConditionType {
        CUT, BRUISE, SPRAIN, FRACTURE, BURN, SUNBURN, BLISTER, INFECTION, FEVER,
        FOOD_POISONING, DEHYDRATION, STARVATION, HYPOTHERMIA, HEATSTROKE, BITE,
        TOOTHACHE, ILLNESS, EXHAUSTION, NICOTINE_WITHDRAWAL, ASTHMA_ATTACK,
        ALLERGIC_REACTION, DIABETIC_CRISIS, CHILDBIRTH, GRIEF, WITHDRAWAL,
        // v1.6 slowsick: appended at the end only, never inserted or reordered.
        SCURVY, PARASITES, SALT_DEFICIENCY, GOITRE, RED_TIDE_POISONING,
        // v1.8.12 W3 (research R6): appended at the end only — confusion
        // from a severe systemic infection (see Agent.progressConditions).
        DELIRIUM
    }

    /** What a person is doing. Most activities take many ticks; the agent
     *  resolves the outcome when the timer runs out. */
    public enum Activity {
        IDLE, REST, SLEEP, EAT, DRINK, FORAGE, FISH, COLLECT_WATER, COLLECT_FIREWOOD,
        MAKE_FIRE, TEND_FIRE, BUILD_SHELTER, COOK, EXPLORE, HUNT, GATHER_HERBS,
        MAKE_TOOL, MAINTAIN, SOCIALIZE, COMFORT, ARGUE, SWIM, CLIMB, CARE_FOR_BABY,
        GIVE_BIRTH, WITHDRAWN, TEACH, LEAD,
        // v1.5 H22: rig a rain collector. v1.5 H5: dig a latrine pit.
        BUILD_COLLECTOR, DIG_LATRINE,
        // v1.5 H7/H11: tend a wound (clean, bandage, splint) and treat a
        // tooth (chew a healing leaf, or pull a dead tooth).
        TEND_WOUND, TREAT_TOOTH,
        // v1.5 H4: weave a garment from fibre.
        MAKE_CLOTHES,
        // v1.5 I11: dry food on a rack (and salt it, when there is salt).
        DRY_FOOD,
        // v1.5 I11: fill a salt tray with seawater for the sun to evaporate.
        MAKE_SALT,
        // v1.5 M3: plant a tree from a fruit seed.
        PLANT_TREE,
        // v1.6 escape: build the raft, watch the horizon, tend the
        // signal fire, keep the SOS letters cut in the sand.
        BUILD_RAFT, WATCH_SEA, TEND_SIGNAL_FIRE, MAKE_SOS,
        // v2.0 Phase 2a: tend the Valley farm plots. Appended at the
        // end only — Person persists activity by name.
        TEND_FARM
    }

    /**
     * v1.8.2 survival instincts (Pedro): the activities a person drops
     * the moment a vital need goes critical (thirst or hunger below 25)
     * — play, craft, socialising, building for the future, and the
     * given-up state itself. Everything NOT listed here meets a need
     * or protects life (drink, eat, forage, fish, collect water, make
     * or tend the fire, build shelter, cook, hunt, gather herbs, tend
     * a wound or tooth, care for a baby, give birth, sleep, rest) and
     * is never interrupted. Used by Agent's per-minute survival
     * interrupt; SLEEP is essential on purpose — a sleeper is woken by
     * the morning, not by thirst, and one night cannot kill.
     */
    public static boolean isNonEssential(Activity a) {
        switch (a) {
            case SOCIALIZE: case ARGUE: case COMFORT: case TEACH: case LEAD:
            case EXPLORE: case CLIMB: case SWIM:
            case MAKE_TOOL: case MAKE_CLOTHES: case MAKE_SALT: case DRY_FOOD:
            case PLANT_TREE: case BUILD_RAFT: case WATCH_SEA:
            case TEND_SIGNAL_FIRE: case MAKE_SOS: case TEND_FARM:
            case BUILD_COLLECTOR: case DIG_LATRINE: case MAINTAIN:
            case WITHDRAWN:
                return true;
            default:
                return false;
        }
    }

    /** Realistic causes of death only. No resurrection. */
    public enum DeathCause {
        DEHYDRATION, STARVATION, INFECTION, INJURY, ILLNESS, EXPOSURE,
        DROWNING, CHILDBIRTH, GIVING_UP, DIABETIC_CRISIS, ASTHMA, ALLERGIC_REACTION,
        OLD_AGE // v1.5 H1: dying peacefully in their sleep, of old age
    }

    /** Kinds of food in the camp stores. */
    public enum FoodKind {
        FRUIT, FISH_RAW, FISH_COOKED, SHELLFISH, CRAB, MEAT, HERBS, SALVAGE_FOOD, SALVAGE_WATER
    }

    /** Structure types the castaways can build. */
    public enum StructureType {
        SHELTER, FIRE_PIT, WATER_COLLECTOR, TRAP, DRYING_RACK, LEAN_TO,
        // v1.6 escape: the raft, waiting on the beach.
        RAFT,
        // v1.7: appended at the end only, never inserted or reordered.
        SHRINE, KILN, CANOE
    }

    /** Tool types. */
    public enum ToolType {
        SHARP_STONE, WOODEN_SPEAR, FISHING_LINE, BASKET, ROPE, CLUB, DIGGING_STICK, TORCH
    }
}
