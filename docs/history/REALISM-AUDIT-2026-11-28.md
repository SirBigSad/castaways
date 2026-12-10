# Realism audit — Castaway v1.8.11 scoping (read-only)

Audited Nov 28, 2026 ~2:53 PM. Engine read only — no edits, no builds, no probes.
Pedro's direction (Nov 28 ~2:49 PM): *"We really need to work on making the ai a lot smarter in the sense of feeling more real."*
What's already good, for calibration: the Memory system is genuinely rich (episodic memories with vividness, retelling, gratitude/resentment driving `helpScore`); the per-person dream `homePool` is characterful (Rosa's kids, Maya's phone, Frank's crossword); `pickTopic` does read mutual affinity; founders have distinct habits; the survival-instincts gate exists. v1.8.11 should build on those, not rebuild them. The gaps below are where the sim contradicts itself or forgets what just happened.

## Ranked gaps (most fake first)

### 1. A broken shin changes nothing about what the person does tomorrow
**Where:** `Agent.decide()` (`sim/src/com/castaway/sim/engine/Agent.java:612–1070`); `Pain.java:28,71`; `Pain.level()` fracture weight.
**Quote:** `decide()` has no FRACTURE/SPRAIN gate anywhere — a grep for `hasCondition` in `Agent.java` shows gates only for FEVER, ASTHMA_ATTACK, EXHAUSTION, WITHDRAWAL. A fracture's pain is `severity × 0.9` = 31–41 for a fresh break, against `REST_THRESHOLD = 70`. The only consequences are −0.05 success chance and a 0.86 work-speed factor.
**Fix:** a leg-injury mobility gate — HUNT/EXPLORE/CLIMB/COLLECT_WATER barred (or heavily slowed, with a visible limp line) while a leg FRACTURE/SPRAIN is active; fracture pain counts more toward rest.
**How fake:** the single fakest thing in the sim. Maya breaks her shin at 11:25 and can be out hunting in the jungle the next morning, at nearly full speed. This is beyond v1.8.10 (which fixes the entry *text*); this is behaviour.

### 2. Injuries are never remembered — by the victim or anyone
**Where:** `InjuryEvents.java` (whole file); `Mind.java:122` (`rememberEvent`), `:210` (`recallAbout`), `:237` (`maybeResurface`).
**Quote:** zero `rememberEvent` calls exist in `InjuryEvents.java`, `Pain.java`, or `PartHealing.java` (grep: no matches). The memory system is fed by kindness, betrayal, death, marriage, theft — never by "I broke my shin", "Frank carried me back", "Sophie used her only EpiPen".
**Fix:** record every injury as a SURVIVAL/FEAR memory with the helper named; same for the helper ("I carried Maya back").
**How fake:** the sim has a memory that resurfaces ~once a day and drives gratitude — and the worst day of Maya's life never enters it. She will never once think about her own broken leg.

### 3. The inner voice never thinks about being hurt, sick, or helped
**Where:** `Thoughts.java` candidate triggers (~lines 270–380).
**Quote:** the trigger list is fear, doubt, attraction, resentment, hope, homesickness, hunger, thirst, despair, answer, grief, pregnancy, supplies, cold, lonely, success, reflection, work, place, companion, weather, dialogue, moment, food. No HEALTH / injury / pain / helped trigger exists, and `Thoughts.java` contains zero calls to `recallAbout` / `mostVividMemory`. Thoughts *do* read recent log entries (death 24h, fire/discovery/dialogue/moment/food 6h) — but HEALTH entries are never read.
**Fix:** a health trigger reading live conditions + the most vivid injury memory ("My shin still throbs when I put weight on it"; "Frank didn't have to carry me, and I keep thinking about that").
**How fake:** a person with a broken shin, a fever, or a burn thinks exactly the same thoughts as a healthy person. The inner voice is blind to the body.

### 4. "They had to be helped back to camp" — the helper doesn't exist
**Where:** `InjuryEvents.maybeFall()` (`InjuryEvents.java:52–69`).
**Quote:** `"Maya fell and broke their shin. They had to be helped back to camp."` — all three variants are one line; no helper is selected, no one is named, no COMFORT/TEND_WOUND activity is started for anyone, no memory is formed on either side. (Contrast `maybeDrowning`, which at least counts nearby people.) The sentence asserts help that no simulated person performed.
**Fix:** pick a real nearby person, name them, have them actually do the carrying (activity + memory both sides). *Overlap with v1.8.10:* it fixes the entry text; the "helper must be a real person doing a real thing" is the part beyond it.
**How fake:** a reader who checks the log sees a ghost carried Maya. Nobody did it, nobody remembers it, nobody's day changed.

### 5. No intentions, no unfinished business, no tomorrow
**Where:** `Agent.decide()` productive pick (`Agent.java:835–1070`); `Planning.java` (whole file).
**Quote:** every decision is a fresh weighted lottery — `FORAGE/FISH 45, MAKE_FIRE 25, COLLECT_FIREWOOD 20, COLLECT_WATER 15…` — re-rolled each time, with only concurrency discounts. `Planning.java` is meal-stashing + forage urgency only; its own doc says "Real humans plan", then plans nothing but food.
**Fix:** a per-person standing intent ("finish the raft", "rest the leg", "get the collector up before the rain") that persists across decisions until done or abandoned *with a reason*, plus a "tomorrow" line in thoughts.
**How fake:** people feel like slot machines, not people. A person can start the raft, drop it for foraging, start the SOS, drop it — nothing is ever *theirs* to finish, and nobody ever says what they'll do tomorrow.

### 6. "Right now" doubles the name on the home screen
**Where:** `src/com/castaway/sim/CodexIsland.java:617–626`.
**Quote:** `card.addView(... logLine(ctx, "Now", p.fullName() + " " + sentence, ...))` where `sentence` already starts with the first name — so the home page reads *"Frank Delgado Frank is fetching water, humming while he works, just started"*. (The person page, `CodexSurvivor.java:832`, uses the bare sentence and is fine.)
**Fix:** strip the leading first name when the full name is prepended, or drop the prefix. Render bug, not AI — but it's the first thing Pedro sees every time he opens the app.
**How fake:** the app looks like it doesn't know its own people. Small, constantly visible.
**Status:** already folded into v1.8.9.

### 7. Manners and moments don't know what the person is doing or where they are
**Where:** `Aliveness.mannerPool()` default branch (`Aliveness.java:593–612`); `Aliveness.pickMoment()` (`Aliveness.java:1529+`).
**Quote:** ~20 activities (COLLECT_WATER, FISH, FORAGE, HUNT, COOK, BUILD_SHELTER…) share one 12-string pool: `"working steadily", "humming while " + subj + " works", "pausing to wipe " + poss + " brow"…`. And `pickMoment` has **no activity or place gate at all** (only an age gate + habits): `"pokes the fire with a stick, watching the sparks rise"` can fire while the person is swimming; `"stands at the water's edge"` while hunting deep in the jungle; `"kicks a pebble along the sand"` while in the jungle; `"sits down mid-task, just to listen to the waves"` while doing anything.
**Fix:** per-activity manner pools (water: hauling, splashing; hunt: moving quiet) and a place/activity gate on moments (fire moments only at camp, water moments only at water).
**How fake:** this is the "humming vs hammering" family. The text is "humming" (`Aliveness.java:594`) and there is NO "hammering" anywhere in the sim — Pedro misread it — but the misread is diagnostic: a generic work word stapled onto a specific job invites exactly that misreading. A manner that named the job ("humming while he hauls the gourds") couldn't be misread.

### 8. Dialogue lines name people who aren't there — or are dead
**Where:** `Aliveness.java:1124, 1125, 1463, 1469, 1470` (question pairs + scripted banks).
**Quote:** `"Is there any fruit left?" / "A little. Save some for Hannah — she needs it most."` and `"Fish, and whatever Grace said was safe to add."` and `"Try the knot Daniel showed you."` Any pair can speak them — including Hannah herself, and after Hannah/Grace/Daniel dies. The joke *"You always win. The knees, remember?"* is Frank's knees, speakable by anyone to anyone.
**Fix:** gate name-bearing lines on the named person being alive and not the speaker; or parameterize the name.
**How fake:** a dead woman gets quoted as the camp's food authority. The line is frozen; the world moved on.

### 9. Dialogue never talks about a third person
**Where:** `Aliveness.pickTopic()` (~`Aliveness.java:1215+`).
**Quote:** topics are work / food / home / island / joke / kid / warm / terse / comfort. `pickTopic` reads mutual affinity between the two speakers only. There is no gossip, no relaying news, no "did you hear what happened to Maya".
**Fix:** a "people" topic fed by recent log events involving a third person, gated on affinity.
**How fake:** two people who lived through a death, a birth, and a broken shin together only ever talk about the fire, the food, and home in general. Conversations feel like strangers doing small talk forever.

### 10. "Their" for a named woman — log lines never get pronouns fixed
**Where:** `Maturity.var()` (`Maturity.java:96` — picks a variant, no pronoun pass); `Phrasing.fixPronouns` applied only at `Aliveness.java:615` (`activityWhy`).
**Quote:** `"Maya fell and broke their shin. They had to be helped back to camp."` ships verbatim, and so does every other log line with a bare "they" for a named person.
**Fix:** run `fixPronouns` on every log line at write time (or inside `Maturity.var`) with the line's subject. *Overlap with v1.8.10:* it rewrites the injury lines; the systemic pass over all log lines is beyond it.
**How fake:** the sim knows Maya is "she" everywhere else and then calls her "they" in the one line about her worst day.

### 11. Dialogue changes nothing between people
**Where:** `Dialogue.java:15–16`; `Aliveness.java:21–22`.
**Quote:** *"A dialogue is display-only: it applies NO stat, will, affinity or trust effects — it must be impossible for it to change survival balance."* Two people can have a warm exchange every day for a month and their affinity never moves; a terse exchange with someone they resent changes nothing. The relationship machinery (gratitude, helpScore) moves affinity from real events — but the most frequent social contact is explicitly disconnected from it.
**Fix:** let dialogue nudge affinity a little (±0.5) by topic warmth, or let a "warm" exchange occasionally plant a small kindness memory.
**How fake:** the talk is decoration. People are friendly on the surface and strangers underneath, forever.

### 12. Everyone's inner voice sounds the same
**Where:** `Thoughts.java` template pools; `Personality.java:108–132` (founder habits).
**Quote:** habits exist and are distinct — Frank *"counts things when he is nervous"*, *"keeps a mental ledger of who owes what"*; Maya *"hums when she is nervous"*, *"checks her dead phone without thinking"*; Hannah *"talks to her belly"* — but they surface only in small moments (`pickMoment`, 35% chance) and never in thoughts or dialogue. Thought templates are shared pools keyed to state categories; personality enters only as numeric weights on trigger selection.
**Fix:** let habits/values leak into thought lines ("Frank counts the firewood again — 41 logs, same as yesterday") and dialogue openers.
**How fake:** put two people in the same state and you can't tell whose head you're in. The sim wrote the personalities, then forgot to use them where the reader listens hardest.

### 13. Dreams never dream about what actually happened to them
**Where:** `Dream.generate()` (`Dream.java:104–197`).
**Quote:** triggers are death-in-24h, pregnancy/baby, homesickness > 70, will < 35, fire+hope+fed, else the generic island/boat pool. A broken shin, a betrayal, a near-drowning, a rescue — none of it reaches the night. (The per-person `homePool` is genuinely good; the gap is that dreams ignore personal history except death.)
**Fix:** read the most vivid recent SURVIVAL/FEAR memory into a nightmare/good-dream variant.
**How fake:** Maya breaks her shin and dreams about a boat. The night is supposed to be where the day gets processed, and it processes nothing.

### 14. Needs are cliff-edges, not feelings
**Where:** `Agent.tickPerson()` survival interrupt (`Agent.java:62`); `Agent.decide()` thirst chain (`:672–680`).
**Quote:** the interrupt cuts a non-essential activity only when thirst/hunger < 25. At 26, a person happily keeps crafting while thirst decays 0.10/min through a 240-minute hunt. Nothing in manner, thought, or completion lines shows a need *building* — it flips from fine to desperate with no in-between.
**Fix:** graded urgency — as a vital need falls, manner/thought/completion lines start showing it ("Frank's tongue sticks to his teeth, but he keeps hauling"), and the interrupt threshold scales a little with personality.
**How fake:** mild, but it's the "dumb" version of survival: a person who can't tell they're getting thirsty until they're dying of it.

### 15. The "While you were away" summary reads like a ledger, not a story
**Where:** `Sim.summarizeSince()` (`Sim.java:1943–1968`).
**Quote:** `"While you were away (day N): 10 of 10 alive. 47 new log entries. The fire is lit."` — counts first, then surfaced entries. A return after a day should lead with what happened: "While you were away, Maya broke her shin and Frank carried her back; the fire went out in the night."
**Fix:** lead with the 2–3 most important events as sentences, then the counts.
**How fake:** lowest-ranked — it does surface important entries — but the first thing a returning player reads is bookkeeping, and first impressions are the whole product here.

## Overlap with v1.8.10 (descriptive events, queued next)
- **Covered there:** gap 4's entry text (cause/helper/activity/aftermath in the injury line) and gap 10's injury-line pronouns.
- **Beyond it:** gap 1 (injury behaviour — the leg must change what she *does*), gap 2 (injury memories), gap 3 (health thoughts), gap 4's behavioural half (a real person must do the carrying), gap 10's systemic pronoun pass over all log lines, and the picture-attachment check from Pedro's screenshot (beach care picture under the 12:38 cooking-fire thought, not the 11:25 injury entry).

## Top 3 recommendations for v1.8.11
1. **Make injuries live in the body AND the mind** — mobility gate for leg injuries (gap 1) + injury memories for victim and helper (gap 2) + a health/injury thought trigger (gap 3) + the systemic pronoun pass (gap 10). This is the single biggest "feels real" win and directly answers both of Pedro's examples today: the shin entry, and moving on too quickly from it.
2. **Give people intentions** — a per-person standing intent that persists across decisions until done or abandoned with a reason (gap 5), so the same person stops switching jobs like a slot machine and can say what they'll do tomorrow.
3. **Make the social layer real** — dialogue that nudges affinity and sometimes talks about a third person or a recent event (gaps 9, 11), with manner/moment pools gated on activity and place so nothing ever reads wrong against the job again (gap 7).
