package com.castaway.sim.engine;

/**
 * v2.0 readability (Pedro, 2026-12-10: "I need to be able to catch up
 * quickly"). At ten island days per real day the log filled with the
 * same chores told again and again: thirty "the stream is running low"
 * in a month, a hundred lines about washing, eighty saying a private
 * food store is still full. A chore is worth a line now and then, not
 * every time. This names each routine topic and how long it stays
 * unsaid once told -- for one person, or for the whole camp.
 *
 * Nothing here changes what people DO; only how often the log repeats
 * it. Uses the same last-said table as the ambient filter, so no new
 * saved state and no random draws.
 */
final class LogQuiet {
    private LogQuiet() {}

    private static final int DAY = Sim.DAY_MINUTES;

    /** {topic, perPerson (1/0), quiet minutes, then one or more phrases that mark the topic}. */
    private static final Object[][] TOPICS = {
        {"stream-low", 0, 6 * DAY, "stream is running low"},
        {"parched", 0, DAY, "wakes up parched"},
        {"ate-own", 0, DAY, "ate from what "},
        {"store", 0, 4 * DAY, "own store", "stash", "little store", "reserve", "set aside", "private store",
                "tucked food away", "tucked a meal", "hid a meal", "saved a meal", "wrapped a meal"},
        {"sat-with", 0, DAY / 6, "seemed a little steadier after"},
        {"sat-with-pair", 1, 2 * DAY, "seemed a little steadier after"},
        {"last-thing-said", 0, 20 * DAY, "the last thing I said to"},
        {"shelter-try", 0, DAY / 8, "not standing right", "walls still lean", "it is not right yet", "will not stand straight",
                "keeps fighting back"},
        {"salt", 0, 2 * DAY, "seawater", "salt tray", "salt hollow"},
        {"sos-recut", 0, 4 * DAY, "re-cut the SOS", "the SOS in the sand.", "spelled SOS in the sand"},
        {"prayer", 0, DAY / 8, " prayed ", "said a prayer", "said a quiet prayer", "whispered a prayer"},
        {"storm-wait", 0, DAY / 6, "shelters from the storm", "gets under cover", "waits it out under shelter", "ducks under cover",
                "huddles under cover", "waits out the storm", "stays by the fire while the storm", "under the shelter, listening to the rain"},
        {"wash-camp", 0, DAY, "scrubbed", "bathed", "washed in", "a long wash", "wash in the"},
        {"wash", 1, 6 * DAY, "scrubbed", "bathed", "washed in", "a long wash", "wash in the"},
        {"wood-none", 0, 2 * DAY, "went for firewood and found almost nothing"},
        {"dry-none", 0, 2 * DAY, "to dry", "at the rack", "to the drying rack"},
        {"dry-some", 0, 3 * DAY, "on the drying rack"},
        {"boil", 0, DAY, "water boiling", "boiled a pot of water", "boiled water"},
        {"cook", 0, DAY / 2, "cooked the catch", "put fish on the fire", "grilled fish", "cooked fish"},
        {"low-tide", 0, 4 * DAY, "Low tide", "The tide is out"},
        {"watch", 0, 5 * DAY, "took the night watch", "is on night watch", "watches. The fire is kept"},
        {"bites", 1, 12 * DAY, "bites", "bitten all over", "swatting at insects"},
        {"off-food", 0, DAY, "stores that tasted off"},
        {"turning", 0, 2 * DAY, "is starting to turn"},
        {"signal-wood", 0, 2 * DAY, "wood on the signal fire"},
        {"quiet-day", 0, 3 * DAY, "A quiet day."},
        {"tool-worn", 0, 6 * DAY, "frayed", "falling apart", "seen better days", "in bad shape"},
        {"tool-mend", 0, 2 * DAY, "It will hold", "working again"},
        {"lend", 0, 3 * DAY, " back to ", "lent the ", "paid back the meal"},
        {"tree-line", 1, 20 * DAY, "stood at the tree line"},
        {"slept-out", 1, 3 * DAY, "rather than walk back in the dark"},
        {"together-trip", 0, 2 * DAY, "together rather than go alone"},
        {"plant", 1, 10 * DAY, "planted a "},
        {"haul", 1, DAY, " of fruit.", " worth.", " fish.", " reef fish", "shellfish in the shallows"},
    };


    /** True when this line is a routine chore told recently enough to skip. Marks it told otherwise. */
    static boolean skip(Sim sim, long minute, int personId, String text) {
        if (text == null) return false;
        for (Object[] t : TOPICS) {
            boolean hit = false;
            for (int i = 3; i < t.length && !hit; i++) hit = text.contains((String) t[i]);
            if (!hit) continue;
            String key = "routine " + t[0] + ((Integer) t[1] == 1 ? " " + personId : "");
            if (Phrasing.usedWithin(sim, key, (Integer) t[2])) return true;
            Phrasing.markUsed(sim, minute, key);
            return false;
        }
        return false;
    }
}
