package com.castaway.sim.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * v2.0 "their own person" (Pedro, 2026-12-11).
 *
 * Measured before this: every founder had a full character sheet, but in a
 * colony's first year only 18-38% of what a founder thought was theirs
 * alone, and by year seventeen 4-20% -- Frank and Maya thought the same
 * sentences. Island-born children had identical blank sheets, 0-5% of
 * their own thoughts, and a two-year-old dreamt of waking "in my own bed"
 * in a world she had never seen.
 *
 * This file is where a person's own voice lives:
 * <ul>
 *   <li>each founder's own thoughts, by subject, written from their sheet;</li>
 *   <li>island-born people as their own kind of person, at each age --
 *       the island is the only world, and the old one is other people's
 *       stories;</li>
 *   <li>a real sheet for every newcomer and every child, built from where
 *       they came from and who raised them;</li>
 *   <li>a turn of phrase for each founder when they speak.</li>
 * </ul>
 * No state of its own. Sheets are saved with the person (Personality);
 * what was said recently is remembered through Phrasing.
 */
final class Self {
    private Self() {}

    // Subjects a thought can be about.
    static final int WORK = 0, FOOD = 1, PEOPLE = 2, QUIET = 3, HOPE = 4, LOW = 5, NATURE = 6, NONE = -1;

    static int subjectOf(String trigger) {
        if (trigger == null) return NONE;
        switch (trigger) {
            case "work": return WORK;
            case "hunger": case "food": case "supplies": return FOOD;
            case "companion": case "lonely": return PEOPLE;
            case "homesickness": case "reflection": case "fear": return QUIET;
            case "hope": case "success": return HOPE;
            case "doubt": case "despair": return LOW;
            case "place": case "weather": case "cold": return NATURE;
            default: return NONE;
        }
    }

    /**
     * Founders' own thoughts: [founder id][subject][lines]. A line starting
     * "~" belongs to the first three years (the old life is still close);
     * "+" only comes after them.
     */
    private static final String[][][] FOUNDER = {
        { // 0 Frank Delgado: retired accountant, counts things, family, afraid of being a burden
            {"Forty-one trips to the woodpile this week, between all of us. I counted. I carried six.",
             "I can't carry what the young ones carry. So I do the things that take patience, and I do them properly.",
             "Thirty years of other people's books, and this is the first work I can see at the end of the day.",
             "My knees said no an hour ago. I heard them out and kept going a little longer.",
             "A job done slowly is still done. I tell myself that on the stairs I no longer have."},
            {"I have the stores in my head to the last meal. Nobody asked me to keep them. Somebody has to.",
             "I split my share in my mind before I eat it: this much now, this much for whoever looks worst tonight.",
             "My wife made rice with pigeon peas on Sundays. I can account for every grain of it and still not taste it.",
             "Without the pills I watch what I eat like a ledger. Fruit in, strength out. It has to balance.",
             "Hunger is only arithmetic. So many mouths, so many meals. It is the answer I do not like."},
            {"I keep an account of kindnesses. Not to collect on. So I never forget who I owe.",
             "They slow down for me on the path and pretend they were tired. I let them pretend.",
             "I look at the young ones and see my own at that age, and I have to look somewhere else for a minute.",
             "Somebody should be the one who remembers birthdays here. I have appointed myself.",
             "I would sooner go hungry than be the reason someone else had to."},
            {"~My grandchildren are a year older than the picture I carry of them. I keep adjusting it.",
             "I worked through every school play my children were in. I have had a long time here to audit that.",
             "What frightens me is the day I cost more than I give. I check the balance most nights.",
             "+I have stopped converting the days into what the date would be at home. The island's count is the one I live by.",
             "I count the waves when I can't sleep. I have never once reached the end of them."},
            {"We are still in credit. More days behind us than anyone would have bet on.",
             "I was useful today. At my age and on these knees, that is a good day's entry.",
             "If I see my family again I will tell them all of it, in order, with the numbers.",
             "Somebody laughed at one of my jokes today. I am keeping that one on the books."},
            {"I ran the numbers again. I should stop running the numbers.",
             "An old man with bad knees and no medicine. I know what line I would put myself on.",
             "I used to tell clients that things rarely look as bad in the morning. I am my own client now.",
             "If it comes to it, they should not wait for me. I have said so. I meant it."},
            {"Seven days of rain this month. I keep the tally on a post. It makes the rain feel answerable.",
             "The tide keeps better books than I ever did. Never a minute out.",
             "From here I can count nine kinds of green. I never looked properly at a tree before in my life.",
             "The stars are the one column I cannot add up. I have made my peace with that."},
        },
        { // 1 Maya Thompson: 19, fast-food worker, hums, afraid of the dark and of being found out
            {"I used to run a fryer and a register at the same time at midnight. I can learn to do this.",
             "Nobody's told me I'm doing it wrong today. I'm calling that doing it right.",
             "My hands used to smell like fry oil. Now it's smoke and fish. Honestly not sure which was worse.",
             "I hummed the whole way through that job. Didn't even notice till somebody joined in.",
             "~Eight hours on my feet for minimum wage, and I thought that was hard."},
            {"~I'd do terrible things for a large fries. Terrible things. Extra salt.",
             "I never learned to cook one real meal back there. Out here I've learned on a fire with a stick.",
             "I served like four hundred burgers a shift and never once thought about where food comes from.",
             "I eat slow now. Nobody eats slow where I'm from.",
             "+I can't remember what ketchup tastes like. I can remember that I liked it."},
            {"Everyone here is older than me and they all think they're hiding how scared they are.",
             "I keep waiting for someone to notice I'm making it up as I go. Maybe they all are too.",
             "It's easier at night when someone else is still awake. I don't say that out loud.",
             "They treat me like the kid. Fine. The kid carried more than half of them today.",
             "I used to have like three hundred people in my phone. Now I have these ones, and I actually know them."},
            {"~I checked my phone again. It's been dead since the first week. My thumb just does it.",
             "The dark here isn't like dark at home. There's no edge to it. I stay where the fire is.",
             "~There's a song I only know half the words to and I can't look up the rest. It's driving me insane.",
             "I thought I'd have figured out who I was by now. Guess I'm doing it here instead.",
             "+I was nineteen when we came ashore. I grew up on this beach as much as any of the kids did."},
            {"I did that. Me. Nobody helped. I'm going to be smug about it all day.",
             "If we get out of here I'm never complaining about a double shift again. Okay, maybe once.",
             "I got through the night without waking anybody up. Small win. Still a win.",
             "Somebody asked me how to do something today. Me. Like I'm the one who knows."},
            {"I can't do this. I've been faking that I can and I'm running out of fake.",
             "I want my mom. I'm allowed to think that. I'm not saying it.",
             "Everyone back there has probably stopped looking. I would've, by now.",
             "I hummed to make it feel less quiet. It just made it quiet with humming in it."},
            {"The rain here is louder than the highway by my old apartment. I didn't think anything was.",
             "There's a bird that does the same four notes every morning. I've got a harmony for it now.",
             "The stars are stupid bright. I get why people used to make up stories about them.",
             "I used to think outside was what you walked through to get to the car."},
        },
        { // 2 Hannah Brooks: teacher, organises, caretaker, faith
            {"I sorted the tools by size before I'd even thought about it. Twenty-six children did that to me.",
             "Give me a mess and a morning. I don't need thanks. I need people to put things back.",
             "I broke the job into steps the way I'd break down long division. It works on adults too.",
             "Nobody's hands are idle if you hand them something. First thing I ever learned in a classroom.",
             "I caught myself about to say 'eyes on me' to a grown man holding an axe."},
            {"I watch who hasn't eaten the way I used to watch who had no lunch. You learn to see it.",
             "Fair shares first, then the hungry ones, then me. That order doesn't change.",
             "I used to keep crackers in my desk for the kids who came in without breakfast. Same job. Bigger desk.",
             "I can stretch a meal the way I used to stretch a budget for glue sticks.",
             "It's the little ones' portions I count twice."},
            {"I can tell who's about to cry before they know it themselves. It's a teacher thing.",
             "Everybody here needs something different, and nobody's going to raise a hand and ask.",
             "I've been looking after people all day. Somebody asked if I was all right and I didn't know what to say.",
             "The quiet ones worry me most. They always did.",
             "I never said goodbye to my class properly. I do it right now, every time. I say the words."},
            {"~My class has a different teacher now. I hope she knows about Dylan and the loud noises.",
             "I talk to God more here. Mostly lists. He's patient about the lists.",
             "What frightens me is something going wrong out here that a hospital could have fixed in an hour.",
             "+The children here have never seen a classroom. I draw letters in wet sand and it's the best school I ever taught in.",
             "I'd like to teach again someday. Maybe I never stopped."},
            {"Everyone fed, everyone accounted for, and the fire's lit. That's a gold star day.",
             "Somebody learned something from me today. It still feels like the best thing a person can do.",
             "Thank you for today. That's the whole prayer. It was enough.",
             "We're getting better at this. I'd put it on the board if I had a board."},
            {"I've got nothing left to hand out tonight, and somebody's still going to need something.",
             "I keep it together for everyone else, and then there's nobody to keep it together for me.",
             "I prayed and it was quiet. It's been quiet before. I'll try again tomorrow.",
             "I'm so tired of being the calm one."},
            {"I'd have brought the whole class out to see that sky. Clipboards and everything.",
             "Rain on the roof used to mean indoor recess. Now it means the water's coming in.",
             "I name the birds for nobody. Old habit. Somebody ought to be learning them.",
             "Whoever made this place didn't make it gentle. But they did make it beautiful."},
        },
        { // 3 Kevin Osei: rideshare driver, asthma, plans routes, family, wants to keep things moving
            {"I worked out the quickest way to the stream and back with a full load. Shaved off maybe ten minutes.",
             "Six years driving strangers around at 2 a.m. I can do one more hour of this.",
             "I never built or fixed anything in my life. I just got people from A to B. So I'm learning B.",
             "Keep it moving. If I stop, I start listening to my own chest.",
             "It's all pickups and drop-offs, really. Wood here, water there. I know this job."},
            {"I ate most of my meals behind the wheel out of a bag. I taste everything here.",
             "My mum's jollof would end every argument on this island in about a minute.",
             "I plan my meals like fuel stops. How far will this get me, where's the next one.",
             "I'd give up my share before I let a kid watch me eat. That's not noble, it's just how I was raised.",
             "~Somewhere there's a fridge with my name on leftovers in it. Don't think about the fridge."},
            {"Five stars for whoever kept the fire going. I rate everybody in my head. I can't stop.",
             "You learn a lot about people from the back seat. Out here they can't get out at the corner.",
             "I talk too much when it goes quiet. I know I do. Somebody has to fill it.",
             "I'd take any one of them to the airport for free. That's as high as my praise goes.",
             "They rely on me to keep things going. I hope nobody notices how short of breath I am when I do."},
            {"~The inhaler rattles less every week. I've stopped shaking it to check.",
             "I know every back street in my city by heart and it's no use to anyone alive.",
             "What scares me is my chest closing up with nothing left to open it. I breathe slow and don't think about it.",
             "+I've got the whole island mapped in my head now, every path. It took the place of the city.",
             "My family thinks I'm gone. I'm still coming home. Long way round, that's all."},
            {"Good run today. No stalls, no wrong turns.",
             "I breathed easy all day. Didn't notice till the evening. That's the best kind of day.",
             "We're getting somewhere. I don't know where. But we're moving, and moving I understand.",
             "If I get home I'm never taking the motorway for granted again."},
            {"No route out. I've been over it and over it. There's no road I haven't tried in my head.",
             "My chest is tight, and I can't tell if it's the asthma or the rest of it.",
             "I'm just idling now. Engine on, going nowhere.",
             "I always told nervous passengers we'd get there. I was only ever guessing."},
            {"The air after rain is the only time my chest opens all the way. I stand in it like an idiot.",
             "No streetlights. Took me weeks to stop looking for the orange glow.",
             "Wind's changed. I notice it the way I used to notice traffic.",
             "The smoke's bad for me and the fire's good for everyone. So I sit upwind."},
        },
        { // 4 Rosa Jimenez: hairdresser, mother of two back home, smoker, braids grass
            {"Twenty years on my feet behind a chair. This is just a bigger, dirtier salon.",
             "My hands always need something to do. Scissors, a braid, a fish. They're not picky.",
             "I can tell how somebody's doing from how they hold their shoulders. You stand behind people long enough.",
             "I braided the cord without looking. The fingers remember everything.",
             "I'd kill to be sweeping up hair right now. Imagine. Missing that."},
            {"I fed two kids on a hairdresser's tips. Don't tell me about making it stretch.",
             "~I'd trade my dinner for a cigarette and then hate myself, and then do it again.",
             "My daughter only ate the crusts and my son wouldn't touch them. I'd cut every sandwich twice for the rest of my life.",
             "You eat standing up for twenty years, you learn to be fast. I'm learning slow.",
             "It needs salt, it needs lime, it needs my kitchen. I ate it anyway."},
            {"People tell their hairdresser everything. Seems that still works with no chair and no mirror.",
             "Half of them need a haircut and the other half need a mother. I can do both.",
             "I say what I think. Somebody here has to, or we'll all be polite until we starve.",
             "I see the young ones and do the sums. Mine would be about that tall now.",
             "Honey, I've heard worse than anything they've got to tell me. I just listen and keep my hands busy."},
            {"~My hand went to my pocket for the pack again. Months, and it still goes.",
             "I can't remember if I said 'love you' or 'be good' when I dropped them off. I've gone over it a thousand times.",
             "What scares me is my two growing up into people I wouldn't know in the street.",
             "+I quit smoking the hard way, on an island with no shop. I'd like someone to know that I quit.",
             "I braid grass when I think about them. There's a lot of braided grass on this beach."},
            {"I'm going to hold my kids again. I've decided. That's just how it's going to go.",
             "Good day. Nobody cried, nobody bled, and my hands stayed busy.",
             "I got through today without wanting one. Well. Without wanting one much.",
             "Somebody let me fix their hair. First time I've felt like myself in weeks."},
            {"They're growing up without me, right now, this minute.",
             "I'd give this whole island for ten minutes and one cigarette on my back step.",
             "I'm tired of being the strong one with the loud mouth. It's a lot of work, that mouth.",
             "What kind of mother gets on a boat."},
            {"The wind out here would ruin any blow-dry in four seconds. I've given up on mine.",
             "Salt and sun do to hair what I used to charge good money to fix.",
             "The evening light is the colour I could never quite mix for anybody.",
             "Rain coming. My knees and my hair both know it before the sky does."},
        },
        { // 5 Daniel Park: junior software developer, afraid of looking stupid, wants a system
            {"It's just a system. Inputs, outputs, failure modes. I only wish it had better error messages.",
             "Third attempt. Changed one variable. That's how you find a bug, and it's how you tie a knot.",
             "I talked myself through it out loud again. People looked. It works, so I'm not stopping.",
             "I've never been camping. Not once. Everything here I'm doing for the first time with people watching.",
             "If I could just get a clean test of this without everyone seeing it fail first."},
            {"We don't have a food problem, we have a storage problem. Nobody wants to hear that when they're hungry.",
             "I lived on noodles and delivery for four years. My body has no idea what's happening to it.",
             "I logged what we ate this week in my head. The trend line isn't great.",
             "~I'd give a lot for a cold energy drink and a desk to drink it at.",
             "Somebody should work out the fair split properly. I did. I'm not sure anyone wants the maths."},
            {"I never know what to say, so I say something technical, and then it's worse.",
             "They're all better at this than me, and they're being nice about it. That's almost harder.",
             "I'd rather fail alone and show them the version that works.",
             "Someone explained it to me without making me feel stupid. I'll remember who.",
             "People aren't a system. I keep trying to read them like one and getting it wrong."},
            {"~I used to be good at something. I keep having to remind myself I was actually good at it.",
             "What gets me is the look people give when you fumble something a child could do.",
             "I take the island apart in my head at night. Water, fuel, food, shelter. Looking for the piece we've missed.",
             "+I haven't seen a screen in years. I dream in my own handwriting now.",
             "I wish I'd gone outside before I had to live there."},
            {"It worked. First time. I'm not telling anyone how surprised I am.",
             "I built that. With my hands. It holds. I've shipped worse.",
             "Today I was the one who knew how. Write that down somewhere.",
             "Every problem here has a solution. Some of them I just haven't found the docs for."},
            {"I'm the one who'd get cut from this team. I know it. I've seen the numbers.",
             "Nothing I know matters here. All of it lived in a machine I'll never see again.",
             "I've tried everything I can think of. I've run out of things to think of.",
             "Everyone saw that. Everyone."},
            {"The tide's on a schedule. Finally, something on this island with documentation.",
             "I've been timing the rain. There's a pattern. There's always a pattern.",
             "No light pollution at all. I counted stars until the numbers stopped meaning anything.",
             "The jungle's the least user-friendly place I've ever been."},
        },
        { // 6 Grace Whitfield: retired librarian, glasses, plants, careful speech
            {"There is a right place for everything, and I intend to find it before I am done here.",
             "I set the tools down in a straight line. Forty years of shelving does not leave the hands.",
             "I do not have the strength for the heavy work. I do have the patience for the exact work, and it matters as much.",
             "A thing worth doing is worth doing in order. I have said it so often I ought to be tired of it.",
             "I named each plant as I passed it. Out loud, I am afraid. One must practise or lose it."},
            {"I have read a great deal about famine. It is quite different to hold one's own portion and count it.",
             "I know which of these plants will feed us and which will not. It is the most useful thing I have ever catalogued.",
             "I eat what I am given and I am grateful. I do, privately, miss toast.",
             "~I should like a pot of proper tea more than I should like to be rescued. Nearly.",
             "Books said hunger sharpens the mind. It does not. It narrows it."},
            {"I spent forty years telling people to be quiet. I find I rather like hearing them now.",
             "They come to me to ask what a plant is. It is the nearest I have come to the reference desk in years.",
             "I am the eldest but one, and I notice the young ones watching to see how it is done. One tries to do it well.",
             "I do not say a great deal. I notice a great deal. It evens out.",
             "People are much like books. The quiet ones on the bottom shelf are often the best."},
            {"I check for my glasses forty times a day. Without them this whole island is a green smear.",
             "I always meant to travel. I do see the irony.",
             "What I fear is forgetting. A librarian with nothing written down has only her memory, and mine is sixty years old.",
             "+I have begun telling the children everything I know. They are the only shelves I have left.",
             "~There is a book on my bedside table at home with the marker at page two hundred and twelve."},
            {"I was asked a question today and I knew the answer. That has not lost its pleasure.",
             "A quiet corner and a book, someday. I can wait. I am good at waiting.",
             "We have not lost anything we cannot relearn. I find that a great comfort.",
             "I identified it correctly. Small, and edible. I admit I was pleased with myself all afternoon."},
            {"I cannot find the word I want. That frightens me more than the sea does.",
             "Everything I know came from a shelf, and there are no shelves here.",
             "I am too old to be much use and too stubborn to stop trying. It is an awkward place to stand.",
             "If I lose these glasses I lose the plants, and then what am I for?"},
            {"That is a fig of some kind, and that is not, whatever it looks like. I should want a second opinion.",
             "The rain here falls like the rain in novels. I had always thought they exaggerated.",
             "One could write a perfectly good field guide to this beach. I am composing it in my head.",
             "The night sky is the only library left open. I read it most evenings."},
        },
        { // 7 Tyler Nguyen: barista, college dropout, restless, paces
            {"If I'm moving, I'm fine. It's the standing still that gets me.",
             "I used to pull three hundred shots before noon. I can haul wood.",
             "Give me the job that's far away. I'll take the walk.",
             "Finished. What's next. There's always a next, and thank God for that.",
             "I dropped out because I couldn't sit still for it. Nobody's asking me to sit still here."},
            {"~What I'd do for a real coffee. Not even a good one. Gas station coffee.",
             "I made fancy drinks for people who never looked up from their phones. Out here everybody looks at the food.",
             "I eat walking. Always have. Somebody told me to sit down for once and it felt weird.",
             "I'd take the long way round to the far trees just for something different to chew on.",
             "+I don't even dream about coffee anymore. That's how you know it's been a while."},
            {"I knew a couple hundred regulars by their order. Here I know them by how they walk.",
             "Everyone's got a place they sit. I don't. I kind of orbit.",
             "I can't do the long heavy talks. I'll carry your stuff for you, though. That's how I say it.",
             "I get on with pretty much everyone for about an hour at a time.",
             "People think I don't take it seriously. I take it seriously. I just can't do it sitting down."},
            {"Same beach, same faces, same trees. Some days it's the sameness that scares me, more than dying here.",
             "I walked out of college and told everyone I had a plan. I didn't have a plan.",
             "I paced the whole tide line again. I know how many steps it is. Don't ask.",
             "+I quit everything I ever started. Then I got stuck somewhere you can't quit.",
             "There's a whole other side of this island. I think about it a lot. Maybe too much."},
            {"Went somewhere new today. Any day I can say that is a good one.",
             "I stuck with something all the way to the end. I'm as surprised as anyone.",
             "Feet are tired, head's quiet. That's my whole recipe.",
             "If we get off this rock I'm going to keep going and never stop anywhere longer than a week."},
            {"There's nowhere to go. That's the whole thing. There's nowhere to go.",
             "I've walked every inch of this beach and it keeps being this beach.",
             "I can feel myself getting mean when I'm stuck. I go for a walk so nobody has to see it.",
             "My foot won't stop tapping. I'm not even waiting for anything."},
            {"Weather's turning. Good. Something different.",
             "I like the wind. At least something around here is going somewhere.",
             "There's a path up there I haven't tried. It's been bugging me all day.",
             "Rain means sitting under a roof with everybody. I'd honestly rather get wet."},
        },
        { // 8 Marcus Webb: warehouse worker, quick temper, wants respect not fear, quiet
            {"Heavy end's mine. Always has been.",
             "Twelve years of pallets. This is lighter and it matters more.",
             "I cracked my knuckles and picked it up. That's all there is to it.",
             "Nobody else should have to lift that. So I did.",
             "Work I understand. You pick it up, you put it down, and it stays done."},
            {"I get mean when I'm hungry. I know it now. So I keep my mouth shut till I've eaten.",
             "Big man, big share. I see them thinking it. I take the same as everyone.",
             "Said things over an empty plate once that I can't take back. I eat quiet now.",
             "I used to eat lunch on a forklift in nine minutes. Still eat like the buzzer's about to go.",
             "Somebody smaller needs it more. I can run on less than I look like."},
            {"They step back a little when I'm angry. I hate that they do. I hate that they're right to.",
             "I don't say much. I show up, and I'd like that to count.",
             "I went quiet instead. Counted it out. It passed.",
             "I want them to ask me for help because I'm good at it. Not because they're scared to ask twice.",
             "Somebody thanked me straight to my face today. Didn't know what to do with my hands."},
            {"I think about the things I said. Not the shouting. The quiet ones I meant.",
             "What scares me is my own hands, on a bad day.",
             "My old man had the same temper. I swore I wouldn't. I've spent my life keeping that swear.",
             "+Years here and I haven't put a hand on anyone in anger. I'm keeping count.",
             "Nobody back there is waiting up for me. Makes it simpler. Doesn't make it better."},
            {"Got through the whole day level. Good.",
             "Somebody trusted me with something that breaks. I didn't break it.",
             "I carried it so they didn't have to. That's enough for me.",
             "They looked glad to see me coming. Not careful. Glad."},
            {"Felt it coming up today. Walked off. That was close.",
             "I'm the strong one right up until I'm the problem.",
             "They'd be easier without me. Wouldn't have to watch what they say.",
             "I'm tired of holding it down. It's heavier than anything I've ever lifted."},
            {"Storm's coming. Good. It can be angry so I don't have to.",
             "I like the cliffs. It's quiet up there, and there's nobody for me to be careful around.",
             "Cold doesn't bother me. Never did. Warehouse had no heating.",
             "Sea's rough today. I know how it feels."},
        },
        { // 9 Sophie Laurent: wedding photographer, shellfish allergy, frames scenes, notices details
            {"I framed it with my hands before I started. Composition first, even for a woodpile.",
             "I spent ten years making other people's best day look effortless. I can make a shelter look intentional.",
             "The light was good, so I worked facing it. Old habit. It does help.",
             "I notice what's crooked. It's a curse on an island where everything is.",
             "It's detail work, and I'm good at detail work. Nobody hired me for my upper body strength."},
            {"I check everything twice for shell. Once is carelessness, and out here it could kill me.",
             "Everyone else can eat from the shallows. I watch them do it like it's a magic trick.",
             "I've photographed four hundred wedding cakes and eaten maybe six slices.",
             "I ate it slowly and waited. Lips, throat, hands. Nothing. All right.",
             "Half this island's food is off the menu for me. So I learned the other half better than anyone."},
            {"I've watched a lot of couples from behind a lens. You can tell who'll last. It's how they stand when nobody's posing them.",
             "I see who's looking at who. I don't say anything. I just see it.",
             "People forget I'm there. It's a professional skill. It's less fun when it isn't a job.",
             "Everybody here has a tell. I've got the whole camp catalogued.",
             "I'm better at watching people than talking to them. The camera used to be my excuse."},
            {"~There's a hard drive at home with three weddings I never delivered. Those people think I vanished with their photos.",
             "I never printed my own favourites. Not one. They're all just files, somewhere, in the dark.",
             "What frightens me is the day I stop noticing. Then I'm just someone who's allergic to the beach.",
             "+I can't photograph any of this, so I learned to actually look at it. I'm not sure I ever did before.",
             "I take the picture in my head and try to keep it. Some of them are fading."},
            {"That was the shot. Nobody will ever see it, and it was perfect.",
             "I'd like to take one more wedding photo. Somebody here will get married. I'll use my hands.",
             "Good light, everyone alive, nothing with a shell in it. A good day.",
             "I noticed something everybody else walked past, and it mattered. That's the whole job."},
            {"One wrong bite and that's it. It's a stupid way to go, and I think about it at every meal.",
             "I used to make people look happy for a living. I can't find the angle today.",
             "None of this is being recorded. We could all vanish and there wouldn't be one picture.",
             "My eyes are tired. That scares me more than the hunger does."},
            {"Golden hour here lasts about eleven minutes and I haven't missed one yet.",
             "The colour of that water doesn't exist in print. I've tried to match it. It doesn't.",
             "Storm light. Flat, green, strange. I'd have killed for this at a reception.",
             "Everything's wet and everything's beautiful, and I've got nothing to shoot it with."},
        },
    };

    // ---- island-born -----------------------------------------------------

    /** {elder} = the oldest founder alive, {friend} = the nearest in age. A leading "M" or "D" needs that parent alive. */
    private static final String[] TODDLER = {
        "Warm sand. Warm.", "The fire is too bright. I look anyway.", "Up. I want up.", "The big water is loud.",
        "Crab! Crab crab crab.", "Not sleepy. Not.", "More fruit.", "Where did the bird go?", "My stick. Mine.",
        "MMum's hair smells like smoke.", "Wet feet. Again again.", "Everybody is tall.",
    };
    private static final String[] CHILD = {
        "I can count all the way to the big rock and back.",
        "{elder} says the sky used to have machines in it. I looked for a long time. Just birds.",
        "I found a shell with a hole in it. It is the best thing anyone has ever found.",
        "The crabs are faster than me. For now.",
        "When I am big I will carry the water all in one go.",
        "I asked what a car is again. It still doesn't make sense.",
        "MMum said don't go past the stream. I only went a little bit past.",
        "The fire has a face if you look at it long enough.",
        "I know which tree has the sweet ones. I'm not telling.",
        "The grown-ups stop talking when I come close. I hear more than they think.",
        "I'm not scared of the dark. I just like the fire better.",
        "{friend} says there's a monster in the cave. I say there isn't. I'm not going to check.",
        "Rain makes the whole island smell like the inside of a leaf.",
        "I helped today. Really helped. Nobody had to pretend.",
        "The grown-ups call somewhere else home. This is home. They say it funny.",
        "I drew the whole camp in the sand and then the sea ate it.",
        "DDad can lift me with one arm. I checked again today.",
        "I'm going to find a place nobody has ever seen and name it after me.",
        "The stars are the same ones every night. I checked.",
        "Everybody was sad today and nobody told me why.",
        "{elder} knows a story about a house with a hundred rooms on top of each other. I don't think that's allowed.",
        "I beat {friend} to the water. Nobody saw. It still counts.",
    };
    private static final String[] KID = {
        "They talk about back home like it's a place you could walk to. I was born on this beach. I'm already there.",
        "I can gut a fish faster than {elder} now. I didn't say so.",
        "{elder} says there were buildings taller than the hill. I believe about half of it.",
        "I know every path on this side of the island. The other side is waiting for me.",
        "The old ones miss things I've never seen. It must be heavy, missing that much.",
        "I tried to imagine a street. I got as far as a long beach with no sea.",
        "Nobody taught me the tide. I just know it, the way I know my own name.",
        "When they tell the story of the boat they all remember it differently.",
        "I want to go further than anyone has gone. Then I want to come back and tell it.",
        "The grown-ups look at the sea like it owes them something. It's just the sea.",
        "I'm good at the things that matter here. I don't know what I'd be good at over there.",
        "I learned the plants by watching. Nobody had to sit me down.",
        "Some days there are too many people watching what I do. An island is small.",
        "If a ship came, would I have to go? Nobody ever asks me that.",
        "{friend} and I have a place nobody knows about. It's staying that way.",
        "I asked what money was for. The answer took an hour and I still don't see it.",
        "I can tell who's coming by the sound of their feet on the sand.",
        "I know all the names on the rise, even the ones from before I was born.",
        "MMum gets a look when she talks about the old place. I've stopped asking so I don't have to see it.",
        "They say there are more people in the world than fish in the lagoon. I think someone counted wrong.",
    };
    private static final String[] YOUTH = {
        "They call it being stranded. I just call it living here.",
        "I've never worn shoes. I've never needed to.",
        "The old ones are afraid of the island. I think the island raised me.",
        "If a ship came tomorrow they would run to it. I'd stand here trying to decide.",
        "I know there's a world out there. I just can't make myself want it the way they do.",
        "Everyone here has known me since I was born. There's nowhere to be someone new.",
        "I can do everything they can do now, and I'm faster. Nobody's said it out loud.",
        "I'd like to see snow once. Just to know if they're making it up.",
        "There are only so many people to fall in love with here. I've counted.",
        "When the old ones are gone, this place is ours. I think about that more than I should.",
        "{elder} described a city to me again. It sounded loud and lonely.",
        "I want something that's mine and not handed down. A place, a tool, a name for something.",
        "They taught me letters in wet sand. There's nothing here to read but each other.",
        "I don't know what I'd miss if I left. Everything, I think. That's the problem.",
        "The sea has taken people I knew. I still swim in it. What else is there?",
        "Some nights I walk to the far end of the beach just to be where nobody is.",
        "The old ones argue about what day it is over there. Over here it's today.",
        "I've heard every one of their stories twice. I want one of my own.",
    };
    private static final String[] GROWN = {
        "I was born here and I'll likely die here, and most days that sits fine with me.",
        "The founders called this a camp. To me it has always been a village.",
        "I've buried people who remembered another world. A bit of it goes with each of them.",
        "My hands knew this work before I had words for it.",
        "The children ask me about the old world now. I tell them what I was told, and that I can't swear to any of it.",
        "I stopped looking at the horizon for ships long ago. I look at it for weather.",
        "Everything I own I made, or someone who loved me made.",
        "I know this island the way the old ones knew their streets.",
        "Sometimes I say one of their words out loud, telephone or Thursday, just to feel how strange it is in my mouth.",
        "They spent their lives waiting to be found. I never felt lost.",
        "There's a tree I climbed as a child that my own could climb now. That's all the history I need.",
        "The old ones grieved for a place. I only ever grieve for people.",
        "I've never seen a stranger's face that didn't come out of the sea.",
        "If I have a country, it's about a day's walk from end to end.",
    };

    /**
     * Temperament: [trait][0 = high, 1 = low][lines]. Traits in the order open, organised, outgoing,
     * agreeable, anxious. Written so that anyone could think them, on the island or off it. A person
     * only gets the lines for traits where they are well off the middle, so two children with
     * different natures share few of them.
     */
    private static final String[][][] TEMPER = {
        {{"I want to know what's past the next headland more than I want to be safe.",
          "I tried it a different way just to see what would happen.",
          "There's always another way to do a thing. I can't stop looking for it.",
          "I ask why until people get tired of me.",
          "I'd trade a full belly for something I haven't seen before."},
         {"The old way works. I don't see why everyone wants to fiddle with it.",
          "Same path, same hour, same job. That's how a day should go.",
          "I don't like surprises. This place has enough of them.",
          "If it was good enough yesterday, it'll do today.",
          "Somebody always wants to try something new. I'll be over here doing what works."}},
        {{"I can't rest with a job half done. It sits on my chest.",
          "I checked the knots twice. Then once more, because of who I am.",
          "Things have a place. I put them back even when they aren't mine.",
          "I'd rather do it slow and once than fast and twice.",
          "I notice what's been left undone. I wish I didn't."},
         {"It'll hold. Probably. I'll look at it tomorrow.",
          "I started three things today and finished one. That's about usual for me.",
          "I meant to. I really did mean to.",
          "Somebody will tidy that up. It tends to be somebody else.",
          "Plans are fine. I'd rather see what the day wants."}},
        {{"I'd rather be in the middle of the noise than wondering what I'm missing.",
          "I talked to everyone today. Twice. It still wasn't enough.",
          "Quiet makes me itch. I go and find whoever's awake.",
          "I think out loud, and I need someone there to hear it.",
          "A job goes faster with somebody to talk at."},
         {"I like them all better after an hour on my own.",
          "I said maybe ten words today, and that felt like plenty.",
          "I take the job that's furthest from everyone. It isn't unfriendliness. It's just air.",
          "I listen more than I speak. People forget I'm there and say true things.",
          "Too many voices by the fire tonight. I sat at the edge, where it's dark."}},
        {{"I gave in again. It was easier than watching them be unhappy.",
          "I can't eat while someone's going without. It sticks in my throat.",
          "I'd rather lose the argument and keep the friend.",
          "Somebody has to make the peace. It's usually me.",
          "I say yes too fast. I know I do."},
         {"I said what everyone was thinking. Somebody had to.",
          "I don't need to be liked. I need to be right about the water.",
          "Fair's fair. I count the shares, and I say so when they're wrong.",
          "If I think it's a bad idea, they'll hear about it.",
          "I won't smile and nod at something stupid."}},
        {{"I went through everything that could go wrong tomorrow. It's a long list.",
          "My stomach knew something was off before my head did.",
          "I can't stop checking the sky.",
          "Everyone says it'll be fine. They said that last time too.",
          "I lie awake and listen for whatever's coming."},
         {"It'll sort itself out. It generally does.",
          "I slept fine. I always sleep fine. It drives the others mad.",
          "Worrying never caught a fish.",
          "Storm came, storm went. We're still here.",
          "I don't see the use in being afraid before the thing's even happened."}},
    };
    /** The same, for a small child. */
    private static final String[][][] TEMPER_CHILD = {
        {{"What's inside it? I have to know what's inside it.", "I went the way I'm not supposed to. It was better."},
         {"I want the same story again. The same one.", "I don't like the new place. I like my place."}},
        {{"I put my shells in a line, biggest to smallest. Nobody touch them.", "I finished all of it before I played."},
         {"I forgot. I always forget that one.", "I'll do it after. After this. After the next thing."}},
        {{"I want everybody to watch me do it.", "I talked the whole way there and the whole way back."},
         {"I like it under the canoe where nobody looks.", "I don't want to say hello. I'll wave."}},
        {{"I gave {friend} the bigger half.", "I don't like it when anybody shouts, even far away."},
         {"It's mine. I had it first.", "I said no. I'm allowed to say no."}},
        {{"What was that noise? Somebody tell me what that noise was.", "I don't want the fire to go small."},
         {"I fell off the rock. It was fine. I'm going again.", "The storm's loud. I like it."}},
    };

    /** The temperament lines that belong to this person: only traits where they are well off the middle. */
    private static String[] temper(Person p, boolean child) {
        Mind m = p.mind;
        double[] t = {m.openness, m.conscientiousness, m.extraversion, m.agreeableness, m.neuroticism};
        String[][][] bank = child ? TEMPER_CHILD : TEMPER;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < t.length; i++) {
            if (t[i] >= 60) for (String l : bank[i][0]) out.add(l);
            else if (t[i] <= 40) for (String l : bank[i][1]) out.add(l);
        }
        return out.toArray(new String[0]);
    }

    /** What a very small child is taken up with. Each one has two of these and not the others. */
    private static final String[][] OBSESSION = {
        {"Crab! Crab crab crab.", "The crab went in the hole. I am waiting.", "I have a crab. It has me too."},
        {"The fire is too bright. I look anyway.", "Fire. Hot. Not touch. I know.", "The fire makes everybody orange."},
        {"My stick. Mine.", "This stick is the best stick.", "I hit the sand with my stick. The sand lost."},
        {"Pig! Big pig.", "The pig said something. I said it back.", "I want to ride the pig. Nobody lets me."},
        {"Shell. Another shell. Another.", "I put the shell in my mouth. Not food.", "This one is mine. That one is mine too."},
        {"Wet feet. Again again.", "The big water is loud.", "The water runs away and comes back. Every time."},
        {"Where did the bird go?", "Bird! Up there. Gone.", "I flapped. Didn't work."},
        {"Warm sand. Warm.", "I made a hole. A big hole.", "Sand in my hair. Don't care."},
        {"Up. I want up.", "I climbed it. Nobody saw. Doing it again.", "Higher. Higher than that."},
        {"More fruit.", "Sticky hands. Good.", "That's mine. I was eating that."},
        {"Everybody is tall.", "Whose legs are these? Not the right legs.", "I know all the faces. All of them."},
        {"Not sleepy. Not.", "The stars are holes. I can see through.", "Dark now. Where's the fire?"},
    };

    /** Things only someone who had lived in the old world could think. */
    private static final Pattern OLD_WORLD = Pattern.compile(
            "back home|from home|since home|way home|led home|far from home|home now|go home|get home|going home|my own bed"
            + "|the boat|the wreck|wrecked|my phone|\\bcity\\b|\\bcities\\b|office|restaurant|coffee|cigarette|television|\\bcar\\b"
            + "|supermarket|my old life|old life|rescue|before the island|before we came|when we landed|since we landed"
            + "|my job|at work\\b|my apartment|my house|my kitchen|used to (drive|work|live|have a)|my desk|the highway|streetlight"
            + "|real table|real plates|closest thing to normal|in weeks\\b|stuck on this island|stranded",
            Pattern.CASE_INSENSITIVE);

    static boolean islandBorn(Person p) { return p.motherId >= 0; }

    /** A generic line that an island-born person could not think. */
    static boolean oldWorld(String text) { return text != null && OLD_WORLD.matcher(text).find(); }

    // ---- things that are one person's and nobody else's ---------------------

    private static final String[] TREASURE = {"a blue shell", "a gull's skull", "a smooth black stone", "a knot of red cord",
        "a turtle scute", "a green glass float", "a shark's tooth", "a piece of the wreck with letters on it",
        "a feather longer than my arm", "a crab claw the size of my hand", "a root shaped like a person", "a white stone with a hole through it"};
    private static final String[] KEEPSAKE = {"a brass button from a coat I lost", "a ship's spoon", "half a letter the sea didn't finish",
        "a key to a door on the other side of the world", "a child's shoe that isn't mine", "a knife with someone else's initials on it",
        "a coin nobody here can spend", "a strip of sailcloth", "a ring I don't wear", "a compass with no glass",
        "a tin whistle that still plays", "a photograph the salt has nearly taken"};
    private static final String[] FAVFOOD = {"coconut straight from the shell", "crab roasted in the coals", "the first mangoes of the season",
        "breadfruit, burnt at the edges", "eggs from the rocks", "smoked fish, the dry kind", "the small sweet bananas", "limpets off the reef"};
    private static final String[] CREATURE = {"The pigs", "The gulls", "The turtles", "The hermit crabs", "The bats at the cave",
        "The little reef fish", "The lizards on the warm rocks", "The frigate birds"};

    /** Small private things. Each island-born person has their own handful of these and no others. */
    private static final String[] QUIRK = {
        "I can hold my breath while I count to forty. Nobody believes it until they watch.",
        "I can whistle through a blade of grass loud enough to turn heads on the far side of camp.",
        "I've never once been stung by the red ants. I know where they are.",
        "I can find north with my eyes shut. I don't know how.",
        "I can climb the leaning palm all the way to the top. Only me.",
        "I can tell which coconuts have milk just by knocking.",
        "I can skip a stone seven times. Eight once, but nobody saw.",
        "I know where the octopus lives. I visit. I don't tell the fishers.",
        "I hate the feel of wet rope. I'll do any other job.",
        "I don't eat the grey fish. I don't care how hungry I am.",
        "I hate hauling water more than anything on this island.",
        "Smoke follows me round the fire. Always me.",
        "I can't stand the sound of someone cracking crab.",
        "I don't like being the last one awake.",
        "I touch the big rock every time I pass it. If I forget, I go back.",
        "I say goodnight to the sea. Quietly. It's not for anyone else.",
        "I count my steps to the stream. It's always a different number and that bothers me.",
        "I sleep with my feet pointing at the water.",
        "I leave the first fruit I find for the birds.",
        "I always walk the left side of the path.",
        "I wonder what the fish think the sky is.",
        "I wonder if the moon is a place.",
        "I want to know where the tide goes when it leaves.",
        "I think the island is slowly turning. Nobody else feels it.",
        "I wonder who had this beach before us.",
        "I'm going to build a raft that's only for going round the island, not away from it.",
        "I'm going to keep bees. I know where they live.",
        "One day I'll have the biggest garden terrace on the hill.",
        "I'm going to carve every person's face on one post.",
        "I'm going to make a drum. I've asked for the next pig skin.",
        "I'm going to learn every knot there is and then invent one.",
        "I laugh at the wrong moments. I can't help it.",
        "I cry when I'm angry, which makes me angrier.",
        "I go quiet when I'm happy. People think something's wrong.",
        "I can't keep a secret past sundown.",
        "I never forget who was kind to me. Or who wasn't.",
        "I hum when I'm lying. Nobody's worked it out yet.",
        "I name the storms. The big one last season was mine to name.",
        "I've got a scar on my knee from the reef and I'm proud of it.",
        "I talk to the fire when it's my turn to mind it.",
        "I like the rain on my face better than a roof.",
        "I eat the fish eyes. Somebody has to, and I like them.",
        "I know a bird call that makes the gulls come. I only use it when I'm alone.",
        "I won't step on a crab. I'll walk all the way round.",
        "I've buried something under the third palm. I'll dig it up when I'm old.",
        "I draw the same shape in the sand every morning. I don't know what it is yet.",
        "I'm faster in the water than on the land.",
        "I keep track of which stars come back. Somebody should.",
        "I can tell rain is coming by the smell, a good while before the clouds show.",
        "I can catch a lizard with one hand. I always let it go.",
        "I can walk the whole reef edge at low tide without looking down.",
        "I can get a fire going from one coal when everyone else has given up on it.",
        "I can throw a stone and hit the driftwood log from the shelter. Most days.",
        "I can stay under long enough to touch the bottom of the lagoon and bring up sand to prove it.",
        "I can weave a basket that doesn't leak sand. It took me a whole season to learn.",
        "I can tell everyone's footprints apart. I know who went where this morning.",
        "I hate the green coconuts. Everyone says I'll grow into them. I won't.",
        "I can't bear sand in my sleeping place. I sweep it out every night.",
        "I don't like the cave. I go in when I'm asked and I come out fast.",
        "I won't eat anything that's still looking at me.",
        "I hate the midday sun worse than the rain. I'm a morning person and an evening person.",
        "I don't like it when the fire is moved. It belongs where it is.",
        "I turn my sleeping mat round when the moon is full. It just feels right.",
        "I put a stone on the pile by the stream every time I fetch water. It's taller than my knee now.",
        "I rinse my hands in the sea before I eat, even when they're clean.",
        "I always take the same seat at the fire. People have stopped sitting in it.",
        "I tap the shelter post twice when I come home.",
        "I save the best bite for last. Always have.",
        "I wonder if the birds have names for us.",
        "I wonder what's under the island. It has to be standing on something.",
        "I wonder whether the rain here is the same rain as everywhere else.",
        "I think the oldest palm remembers things. I'd like to know what.",
        "I wonder how far down the lagoon goes in the dark part.",
        "I wonder if anyone will tell stories about us.",
        "I'm going to plant a tree for every person here and see whose grows tallest.",
        "I'm going to walk the whole way round the island without stopping to sleep.",
        "One day I'll make a net so wide it takes four people to carry.",
        "I'm going to find where the stream starts. The very first drop of it.",
        "I'm going to make a flute out of bamboo that plays more than three notes.",
        "I'm going to build my own shelter with a door that shuts. Nobody here has a door.",
        "I get the giggles when things are serious. The more serious, the worse.",
        "I sulk. I know I do. I come round by suppertime.",
        "I say sorry first, even when it wasn't me. I'd rather that than the quiet.",
        "I can't lose at anything without wanting to go again straight away.",
        "I remember every promise anyone's made me. Every one.",
        "I talk to myself when I work. I've been told it's a whole conversation.",
        "I'm always the first one up. I like having the beach before anyone's used it.",
        "I'm always the last to the fire. I like to see everyone already there.",
        "I've got a tooth that sits crooked and I can whistle through the gap.",
        "I've got one ear that sticks out. I can wiggle it. The other one, no.",
        "I burn in the sun faster than anyone. I know every bit of shade on this island.",
        "I sneeze when I look at the sun. Every time. People have tested it.",
        "I sing to the garden when nobody's by. It grows the same, but I like it.",
        "I know which rock the big eel lives under. I bring it scraps.",
        "I can make the sound of every bird on the island. The gull is my best.",
        "I collect the smooth green sea glass. I've got eleven pieces. I want twelve.",
    };
    /** What a child of five to thirteen is mad about this year and next. Each has two of these. */
    private static final String[][] CRAZE = {
        {"I'm making a fishing spear. It's my fourth. The first three taught me things.",
         "I nearly got a fish today. Nearly counts when you're learning.",
         "I practise on a floating leaf. I hit it more than I miss now.",
         "When I spear my first proper fish I'm going to carry it right through the middle of camp."},
        {"The tide pools are a whole island each. I have a favourite and I check on it.",
         "There's an anemone in my pool that knows my finger.",
         "I found a starfish with six arms. I counted three times.",
         "I could look at one pool until the tide comes back for it. I have."},
        {"I'm building a den in the trees. It has a roof now. Mostly.",
         "My den has a rule: you have to ask before you come in.",
         "I need more vines for the den. Everything needs more vines.",
         "It rained and my den stayed dry in one corner. That's the corner I'm proud of."},
        {"I know all the pigs apart. I've given them names nobody else uses.",
         "The spotted piglet came nearly to my hand today.",
         "I follow the pig trails to see where they go. They go everywhere.",
         "I don't like it on the days we hunt them. I go somewhere else."},
        {"There isn't a tree by camp I haven't been up.",
         "I went one branch higher today. You can see the reef break from there.",
         "My hands are all scratches from climbing. They're good scratches.",
         "From the top of the tall palm the camp looks like something I could pick up."},
        {"I can dive down and sit on the bottom and watch the fish go over.",
         "I swam out to the dark blue line today and back. I didn't tell anyone.",
         "Under the water is the only place on the island that's quiet.",
         "I'm teaching myself to swim with my eyes open. It stings less each time."},
        {"I know the names of eleven stars, and I've made up names for the rest.",
         "There's a red star that moves. I've been keeping watch on it.",
         "I lie on the warm rock at night and try to see how far up it goes.",
         "I drew the sky in the sand so I'd know if anything changed."},
        {"I ask for the old stories every night. I know when they leave bits out.",
         "I've started telling the stories to the little ones. I add better endings.",
         "I'm making up a story of my own. It has a turtle in it and nobody dies.",
         "I remember every story I've ever been told. I keep them in order."},
        {"I have a row in the garden that's mine. I water it before I eat.",
         "Something came up in my row today. I don't know what it is yet. It's mine anyway.",
         "I talk to my plants. They're doing better than the row next to them.",
         "I check under every leaf for grubs. I'm very fair. I move them, I don't squash them."},
        {"They let me mind the fire now. I haven't let it go out once.",
         "I know which wood burns slow and which one spits. I sort the pile.",
         "I can bank the fire so there's a coal in the morning. I was shown once.",
         "I like being the one who feeds the fire. Everybody looks at what you did."},
        {"I'm carving a fish out of driftwood. It looks like a fish from one side.",
         "I cut my thumb carving. I'm not telling anyone or they'll take the blade back.",
         "I carved my mark into the shelter post, low down where nobody looks.",
         "I'm going to carve one thing for every person here. I've done two."},
        {"I'm the fastest on the beach for my size. I'd like that to be known.",
         "I race the waves up the sand. They win about half.",
         "I ran to the point and back before the shadows moved a hand.",
         "I'm going to be faster than all the grown-ups by next dry season."},
        {"I can do six bird calls now. The birds only fall for two of them.",
         "I found a nest and I go and look every day. I don't touch.",
         "I know which bird wakes first. I've beaten it up twice.",
         "A gull took fish out of my hand today. Right out of it."},
        {"I'm allowed to paddle the canoe inside the reef. Inside the reef only.",
         "I'm learning to keep the canoe straight. It wants to go left.",
         "I sat in the canoe on the sand and went all sorts of places.",
         "One day I'll take the canoe all the way round and wave at the camp from the other side."},
        {"I can tie five knots. One of them I made up, and it holds.",
         "I set a snare today. I caught a stick. The stick was moving, in fairness.",
         "I'm plaiting a rope as long as the beach. I'm about three steps in.",
         "I undo knots other people can't. They bring them to me now."},
        {"I draw in the wet sand every morning before the tide takes it.",
         "I drew everyone in camp in a row. I made myself the tallest.",
         "I found red clay and now I can draw on rocks. Rocks keep it.",
         "I'm drawing a map of everywhere I've been. It's getting bigger than the beach."},
    };
    private static final String[] HIDE = {"in a split in the big rock", "under the roots of the leaning palm",
        "in a coconut shell buried behind the shelter", "up in the fork of a tree only I can climb",
        "wrapped in a leaf under my sleeping mat", "in a hole above the tide line", "under the flat stone by the stream"};
    private static final String[] FOOD_TAIL = {"I've thought about it properly.", "Nobody is to argue with me on this.",
        "I'd swap two of anything else for it.", "I can smell it from the far end of the beach.", "I'd eat it for every meal and not get bored."};
    private static final String[] CREATURE_TAIL = {" know me. I'm sure of it.", " watch me back when I watch them.",
        " let me get closer than anyone else.", " were here first. I try to remember that.",
        " are the best thing on this island. Nobody can tell me otherwise."};
    /** The same, for someone who arrived. */
    private static final String[] NEWCOMER_QUIRK = {
        "I still wake at the hour the watch used to change.",
        "I can't sit with my back to the water.",
        "I keep my knife on the wrong hip. Nobody here does it that way.",
        "I say thank you too often. They've started to tease me for it.",
        "I count the faces at the fire every night until I get the same number twice.",
        "I eat fast, like someone might take it. It's an old habit and not theirs to fix.",
        "I learned all their names the first day. I wonder how long it took them to learn mine.",
        "I don't tell the story of how I got here any more. I've told it enough.",
        "I do the jobs nobody wants. It's the quickest way to belong.",
        "I've caught myself saying 'we'. I don't know when that started.",
        "There's a song from where I come from that I sing under my breath when I work.",
        "I keep my own count of the days, separate from theirs. They don't match.",
        "I flinch when someone shouts my name. I'm working on it.",
        "I mend things that aren't mine. I can't leave a frayed rope alone.",
        "I never take the last of anything.",
        "I sit a little apart at meals. Less than I used to.",
        "I watch how they do a thing three times before I try it.",
        "I laugh a beat late at their jokes. I'm still learning what's funny here.",
        "I've a scar I tell three different stories about.",
        "I can't sleep through heavy rain. It sounds like a hull.",
        "I taught one of the children a game from where I'm from, and now the whole camp plays it wrong.",
        "I walk the shore at first light. I don't know what I'm looking for any more.",
        "I've kept one thing back about myself. Everyone should have one.",
        "I talk in my sleep, they tell me. Nobody will say what about.",
    };

    private static void quirks(Person p, String[] bank, int count, List<String> out) {
        // A block of the bank by id, spread through it, so people born near each other share none.
        int stride = bank.length % 5 == 0 ? 7 : 5;
        for (int i = 0; i < count; i++) {
            String q = bank[Math.floorMod((p.id * count + i) * stride, bank.length)];
            if (!out.contains(q)) out.add(q);
        }
    }

    private static String placeWords(Types.Place pl) {
        return "the " + pl.name().toLowerCase(java.util.Locale.US).replace('_', ' ');
    }

    /** Lines built from what is this person's alone: their place, their keepsake, their people. */
    private static String[] mine(Sim sim, Person p) {
        Types.Place[] all = Types.Place.values();
        Types.Place fav = null;
        int start = (int) (h(p, 40) * all.length);
        for (int i = 0; i < all.length && fav == null; i++) {
            Types.Place c = all[(start + i) % all.length];
            if (c != Types.Place.BEACH && sim.island.isDiscovered(c)) fav = c;
        }
        Person closest = null;
        for (Person q : sim.people) {
            if (q.id == p.id || !q.alive || q.departed || q.ageYears < 3) continue;
            if (closest == null || p.affinityTo(q.id) > p.affinityTo(closest.id)) closest = q;
        }
        if (closest != null && p.affinityTo(closest.id) < 15 && p.ageYears >= 4) closest = null;
        Personality sh = p.mind.personality;
        List<String> out = new ArrayList<>();
        String food = one(p, 41, FAVFOOD), creature = one(p, 42, CREATURE);
        if (islandBorn(p)) {
            if (p.ageYears < 4) {
                // A toddler: the two things they cannot leave alone, and the person they follow about.
                // by birth order, so children who are small at the same time are taken with different things
                int a1 = Math.floorMod(p.id, OBSESSION.length);
                int a2 = (a1 + 5) % OBSESSION.length;
                for (String l : OBSESSION[a1]) out.add(l);
                for (String l : OBSESSION[a2]) out.add(l);
                if (closest != null) {
                    out.add(closest.firstName + ". Where " + closest.firstName + "?");
                    out.add("I follow " + closest.firstName + ". " + closest.firstName + " is slow enough.");
                }
                return out.toArray(new String[0]);
            }
            quirks(p, QUIRK, 6, out);
            String treasure = TREASURE[Math.floorMod(p.id, TREASURE.length)];
            food = FAVFOOD[Math.floorMod(p.id * 3, FAVFOOD.length)];
            creature = CREATURE[Math.floorMod(p.id * 5 + 2, CREATURE.length)];
            if (p.ageYears < 14) {
                // What they are mad about at this age: two things, by birth order.
                int c1 = Math.floorMod(p.id * 3, CRAZE.length), c2 = (c1 + 7) % CRAZE.length;
                for (String l : CRAZE[c1]) out.add(l);
                for (String l : CRAZE[c2]) out.add(l);
            }
            Person mum = sim.getPerson(p.motherId), dad = p.fatherId >= 0 ? sim.getPerson(p.fatherId) : null;
            if (fav != null) {
                out.add(cap(placeWords(fav)) + ": that's my place. Other people go there. It's still mine.");
                out.add("I went up to " + placeWords(fav) + " again today. I go when I need to think.");
            }
            out.add("I keep " + treasure + " " + HIDE[Math.floorMod(p.id, HIDE.length)] + ". Nobody will find it.");
            out.add("If I could eat one thing for ever it would be " + food + ". " + FOOD_TAIL[Math.floorMod(p.id, FOOD_TAIL.length)]);
            out.add(creature + CREATURE_TAIL[Math.floorMod(p.id, CREATURE_TAIL.length)]);
            if (closest != null) {
                out.add(closest.firstName + " is the one I'd tell first. About anything.");
                out.add("I showed " + closest.firstName + " " + treasure + ". Nobody else has seen it.");
            }
            if (mum != null) {
                out.add(mum.alive && !mum.departed
                        ? mum.firstName + " tells the story of the day I was born differently every time."
                        : "People say I have " + mum.firstName + "'s way of looking at things. I never know what to do with that.");
            }
            if (dad != null && dad.alive && !dad.departed) {
                out.add(dad.firstName + " showed me how once. I've done it my own way since.");
            }
            if (p.ageYears >= 9) {
                if (!sh.desires.isEmpty()) out.add("What I want, and I haven't told anyone, is " + sh.desires.get(0) + ".");
                if (!sh.fears.isEmpty()) out.add("The thing that scares me is " + sh.fears.get(0) + ". I don't let it show.");
                if (sh.fears.size() > 1) out.add("I don't like " + sh.fears.get(1) + ". Never have.");
            }
        } else {
            quirks(p, NEWCOMER_QUIRK, 6, out);
            String keep = one(p, 44, KEEPSAKE);
            out.add("I still have " + keep + ". It's the only thing I own that wasn't made on this island.");
            out.add("Sometimes I take out " + keep + " and look at it. Then I put it away again.");
            out.add("I've started to like " + food + ". That's how I know I've been here a while.");
            if (fav != null) out.add("I go up to " + placeWords(fav) + " when the camp feels like theirs and not mine.");
            if (closest != null) {
                out.add(closest.firstName + " was the first one here to treat me like I'd always been here.");
                out.add("If it weren't for " + closest.firstName + " I'd still be sleeping at the edge of the camp.");
            }
        }
        return out.toArray(new String[0]);
    }

    private static String cap(String t) { return Character.toUpperCase(t.charAt(0)) + t.substring(1); }

    // ---- the choke point for thoughts -----------------------------------

    /**
     * Called with the line the shared pools picked. Returns the line this
     * person actually thinks: often one of their own, sometimes the shared
     * one, and for the island-born never one from a world they have not seen.
     * Null means "no thought this time".
     */
    static String thought(Sim sim, Person p, String trigger, String generic) {
        ensureSheet(sim, p);
        if (islandBorn(p)) {
            boolean must = oldWorld(generic) || p.ageYears < 4;
            if (must || sim.thoughtRng.chance(0.75)) {
                // Half from their own nature, half from being a child of this place at this age.
                String own = null;
                double r = sim.thoughtRng.nextDouble();
                if (r < (p.ageYears < 14 ? 0.65 : 0.5) || p.ageYears < 4) own = fresh(sim, p, mine(sim, p), p.ageYears < 4 ? 12 : 25);
                if (own == null && r < 0.85 && p.ageYears >= 4) own = fresh(sim, p, temper(p, p.ageYears < 9), 30);
                if (own == null) own = fresh(sim, p, islandPool(p), 40);
                if (own != null) own = fill(sim, p, own);
                if (own != null) return own;
                return must ? null : generic;
            }
            return generic;
        }
        int subject = subjectOf(trigger);
        if (subject == NONE) return generic;
        if (p.id >= 0 && p.id < FOUNDER.length && p.cameMinute == 0) {
            if (!sim.thoughtRng.chance(0.6)) return generic;
            String own = fresh(sim, p, eligible(sim, FOUNDER[p.id][subject]), 50);
            return own != null ? own : generic;
        }
        // Newcomers: from their sheet, and from their nature.
        if ((subject == QUIET || subject == LOW || subject == HOPE) && sim.thoughtRng.chance(0.45)) {
            String own = fresh(sim, p, sheetLines(p, subject), 60);
            if (own != null) return own;
        }
        if (sim.thoughtRng.chance(0.5)) {
            String own = fresh(sim, p, mine(sim, p), 30);
            if (own != null) return own;
        }
        if (sim.thoughtRng.chance(0.25)) {
            String own = fresh(sim, p, temper(p, false), 40);
            if (own != null) return own;
        }
        return generic;
    }

    private static String[] eligible(Sim sim, String[] lines) {
        boolean early = sim.elapsedMinutes < 3L * 365 * Sim.DAY_MINUTES;
        List<String> out = new ArrayList<>();
        for (String l : lines) {
            if (l.startsWith("~")) { if (early) out.add(l.substring(1)); }
            else if (l.startsWith("+")) { if (!early) out.add(l.substring(1)); }
            else out.add(l);
        }
        return out.toArray(new String[0]);
    }

    /** One line this person has not thought within the given days; null when they all have been. */
    private static String fresh(Sim sim, Person p, String[] lines, int days) {
        if (lines == null || lines.length == 0) return null;
        int start = sim.thoughtRng.nextInt(lines.length);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[(start + i) % lines.length];
            String key = "own " + p.id + " " + l;
            if (Phrasing.usedWithin(sim, key, (long) days * Sim.DAY_MINUTES)) continue;
            Phrasing.markUsed(sim, key);
            return l;
        }
        return null;
    }

    private static String[] islandPool(Person p) {
        String[] pool = p.ageYears < 4 ? TODDLER : p.ageYears < 9 ? CHILD : p.ageYears < 14 ? KID
                : p.ageYears < 20 ? YOUTH : GROWN;
        return pool;
    }

    private static String fill(Sim sim, Person p, String line) {
        if (line.startsWith("M") && line.length() > 1 && Character.isUpperCase(line.charAt(1))) {
            Person m = sim.getPerson(p.motherId);
            if (m == null || !m.alive || m.departed) return null;
            line = line.substring(1);
        } else if (line.startsWith("D") && line.length() > 1 && Character.isUpperCase(line.charAt(1))) {
            Person f = p.fatherId >= 0 ? sim.getPerson(p.fatherId) : null;
            if (f == null || !f.alive || f.departed) return null;
            line = line.substring(1);
        }
        if (line.contains("{elder}")) {
            Person elder = null;
            for (Person q : sim.people) {
                if (!q.alive || q.departed || islandBorn(q) || q.id == p.id) continue;
                if (elder == null || q.ageYears > elder.ageYears) elder = q;
            }
            if (elder == null) return null;
            line = line.replace("{elder}", elder.firstName);
        }
        if (line.contains("{friend}")) {
            Person friend = null;
            for (Person q : sim.people) {
                if (!q.alive || q.departed || q.id == p.id || q.ageYears < 3) continue;
                if (Math.abs(q.ageYears - p.ageYears) > 4) continue;
                if (friend == null || Math.abs(q.ageYears - p.ageYears) < Math.abs(friend.ageYears - p.ageYears)) friend = q;
            }
            if (friend == null) return null;
            line = line.replace("{friend}", friend.firstName);
        }
        return line;
    }

    // ---- sheets for everyone who was not written by hand ------------------

    private static double h(Person p, int salt) {
        long x = p.id * 0x9E3779B97F4A7C15L + salt * 0xC2B2AE3D27D4EB4FL + (p.firstName == null ? 0 : p.firstName.hashCode());
        x ^= (x >>> 31); x *= 0xBF58476D1CE4E5B9L; x ^= (x >>> 29);
        return ((x >>> 11) & 0xFFFFFFFFL) / (double) 0x100000000L;
    }

    private static String one(Person p, int salt, String... options) {
        return options[(int) (h(p, salt) * options.length) % options.length];
    }

    /**
     * Gives a real sheet to anyone still carrying the blank one: newcomers
     * (from where they came from) and the island-born (from their parents,
     * once they are old enough to have a self). Runs once per person.
     */
    static void ensureSheet(Sim sim, Person p) {
        Personality s = p.mind.personality;
        if (s == null || !s.fears.isEmpty() || !s.habits.isEmpty() || !s.desires.isEmpty()) return;
        if (p.id < FOUNDER.length && p.cameMinute == 0 && !islandBorn(p)) return; // founders are written by hand
        if (islandBorn(p)) {
            Person m = sim.getPerson(p.motherId), f = p.fatherId >= 0 ? sim.getPerson(p.fatherId) : null;
            // A child born before v2.0 was given 50 on every trait. Give them a nature now, from their parents.
            Mind me = p.mind;
            if (me.openness == 50 && me.conscientiousness == 50 && me.extraversion == 50
                    && me.agreeableness == 50 && me.neuroticism == 50) {
                Mind a0 = m != null ? m.mind : me, b0 = f != null ? f.mind : a0;
                me.openness = mixWide(p, 31, a0.openness, b0.openness);
                me.conscientiousness = mixWide(p, 32, a0.conscientiousness, b0.conscientiousness);
                me.extraversion = mixWide(p, 33, a0.extraversion, b0.extraversion);
                me.agreeableness = mixWide(p, 34, a0.agreeableness, b0.agreeableness);
                me.neuroticism = mixWide(p, 35, a0.neuroticism, b0.neuroticism);
            }
            if (p.ageYears < 4) return;
            Personality a = m != null ? m.mind.personality : null, b = f != null ? f.mind.personality : a;
            if (a == null) a = new Personality();
            if (b == null) b = a;
            s.family = mix(p, 1, a.family, b.family) + 8;      // everyone they know is family
            s.faith = mix(p, 2, a.faith, b.faith);
            s.loyalty = mix(p, 3, a.loyalty, b.loyalty) + 5;
            s.ambition = mix(p, 4, a.ambition, b.ambition);
            s.freedom = mix(p, 5, a.freedom, b.freedom);
            s.kindness = mix(p, 6, a.kindness, b.kindness);
            s.humor = mix(p, 7, a.humor, b.humor);
            s.withdrawal = mix(p, 8, a.withdrawal, b.withdrawal);
            s.anger = mix(p, 9, a.anger, b.anger);
            s.caretaking = mix(p, 10, a.caretaking, b.caretaking);
            s.prayer = mix(p, 11, a.prayer, b.prayer);
            s.denial = mix(p, 12, a.denial, b.denial) - 10;    // nothing to deny: this is the world
            s.attachment = h(p, 13) < 0.6 ? a.attachment : b.attachment;
            s.fears.add(one(p, 20, "the sea taking someone else", "a ship coming and everyone leaving",
                    "the fire going out for good", "being the last one left here", "the fever that came before coming back",
                    "the old ones dying before they have told it all"));
            s.fears.add(one(p, 21, "deep water", "the cave after dark", "a season with no fruit", "storms from the north",
                    "being sent away from the camp", "the day the grown-ups stop knowing what to do"));
            s.desires.add(one(p, 22, "to see the far side of the island alone", "to be the best fisher the camp has had",
                    "to build something that outlasts the founders", "to find a place nobody has named",
                    "to be listened to like one of the old ones", "to know if the stories about the other world are true"));
            s.desires.add(one(p, 23, "a hut nobody else sleeps in", "to make the old ones laugh", "to never be hungry in the lean season",
                    "to swim past the reef and back", "a child one day", "to keep everyone here"));
            s.habits.add(one(p, 24, "reads the weather off the horizon without thinking", "walks the tide line every morning",
                    "collects one shell a day and keeps none", "climbs things to think", "talks to the pigs",
                    "draws in the sand while listening", "counts the canoes of driftwood after a storm"));
            s.habits.add(one(p, 25, "goes barefoot over rock the founders pick their way across", "whistles the birds' calls back at them",
                    "sleeps outside the shelter when it is dry", "eats standing up, watching the sea", "names every crab and tree",
                    "asks the old ones the same question to see if the answer changes"));
            return;
        }
        // A newcomer: values by hash, the rest by where they came from.
        String bg = p.background == null ? "" : p.background.toLowerCase(java.util.Locale.US);
        s.family = 35 + h(p, 1) * 50; s.faith = 25 + h(p, 2) * 55; s.loyalty = 35 + h(p, 3) * 50;
        s.ambition = 30 + h(p, 4) * 50; s.freedom = 35 + h(p, 5) * 50; s.kindness = 35 + h(p, 6) * 50;
        s.humor = 15 + h(p, 7) * 60; s.withdrawal = 15 + h(p, 8) * 55; s.anger = 10 + h(p, 9) * 45;
        s.caretaking = 20 + h(p, 10) * 60; s.prayer = 10 + h(p, 11) * 60; s.denial = 15 + h(p, 12) * 50;
        s.attachment = one(p, 13, "secure", "secure", "anxious", "avoidant", "fearful");
        if (bg.contains("far island")) {
            s.fears.add(one(p, 20, "being sent back across the water", "these people turning on a stranger",
                    "the same sickness that emptied the other island", "never being more than the one who came by boat"));
            s.desires.add(one(p, 22, "to be counted as one of the camp", "to bring the others across one day",
                    "to stop being asked about the other island", "to earn a place by the fire that nobody questions"));
            s.regrets.add(one(p, 26, "the people left behind on the far island", "not leaving sooner, while there were more of them",
                    "taking the boat without saying where", "what had to be done over there to stay alive"));
            s.habits.add(one(p, 24, "watches the western horizon at dusk", "keeps the boat's rope coiled and ready",
                    "does things the way the other island did them, then stops", "sleeps nearest the water"));
            s.faith += 5;
        } else if (bg.contains("missionar")) {
            s.faith = 85 + h(p, 2) * 12; s.prayer = 75 + h(p, 11) * 20; s.kindness += 10;
            s.fears.add(one(p, 20, "that the faith was carried all this way for nothing", "doubt, more than death",
                    "being no practical use to anyone", "pride dressed up as service"));
            s.desires.add(one(p, 22, "to be of real use before being heard", "to bury the dead here properly",
                    "one honest conversation about God with someone who disagrees", "to deserve the welcome"));
            s.regrets.add(one(p, 26, "the mission left unfinished", "the certainty of earlier years", "a family set aside for the work"));
            s.habits.add(one(p, 24, "prays before starting any job", "hums hymns over the work", "blesses the food under the breath",
                    "keeps the Sabbath by the island's count"));
        } else if (bg.contains("fisher")) {
            s.fears.add(one(p, 20, "the family thinking the sea won", "a slow death on land after a life on water",
                    "the boat's owner counting the loss", "forgetting the feel of a deck"));
            s.desires.add(one(p, 22, "a proper boat under the feet again", "to show these people how nets are really made",
                    "to get word home, any word", "fish enough that nobody here goes short"));
            s.regrets.add(one(p, 26, "going out in that weather", "the crew that did not make the shore", "a quarrel left standing at home"));
            s.habits.add(one(p, 24, "reads the sea before speaking in the morning", "mends anything made of cord",
                    "spits to leeward for luck", "sleeps in short watches"));
        } else if (bg.contains("research")) {
            s.fears.add(one(p, 20, "the data lost with the ship", "being the expert who is wrong", "an infection no field kit can treat",
                    "that nobody at the institute raised the alarm"));
            s.desires.add(one(p, 22, "to record this island properly", "to be believed about what is here",
                    "one working instrument", "to finish the survey, whatever else happens"));
            s.regrets.add(one(p, 26, "the notebooks that went down", "volunteering for the trip", "not learning to do anything with the hands"));
            s.habits.add(one(p, 24, "measures things by hand-spans and remembers the numbers", "takes notes in charcoal on bark",
                    "names species under the breath", "tests the water before anyone drinks"));
        } else {
            s.fears.add(one(p, 20, "the sea, now", "these people deciding there is one mouth too many", "the others from the ship, and how they died",
                    "being rescued and having nothing to go back to", "sleep, and what comes with it"));
            s.desires.add(one(p, 22, "to stop being the newcomer", "to pay back the meal that was shared on the first night",
                    "to find anyone else who made it ashore", "a roof, and to be left to mend under it", "to be good at one thing here"));
            s.regrets.add(one(p, 26, "letting go of someone in the water", "boarding that ship at all", "a letter never sent",
                    "the last words said at home", "surviving, when better people did not"));
            s.habits.add(one(p, 24, "counts heads at every meal", "keeps something salvaged from the ship close at hand",
                    "walks the shore after storms, looking", "wakes before dawn and lies still", "stands with the back to the sea"));
        }
    }

    private static double mixWide(Person p, int salt, double a, double b) {
        double v = Mind.clamp((a + b) / 2 + (h(p, salt) - 0.5) * 36);
        return v == 50 ? 51 : v;
    }

    private static double mix(Person p, int salt, double a, double b) {
        return Mind.clamp((a + b) / 2 + (h(p, salt) - 0.5) * 30);
    }

    /** Sheet lines in the first person, for people whose sheets were generated without pronouns. */
    private static String[] sheetLines(Person p, int subject) {
        Personality s = p.mind.personality;
        List<String> out = new ArrayList<>();
        if (subject == QUIET) {
            for (String f : s.fears) {
                out.add("What frightens me is " + f + ". I don't say it out loud.");
                out.add("I keep coming back to it: " + f + ".");
            }
            for (String r : s.regrets) {
                out.add("I go over it at night: " + r + ".");
                out.add("Nobody here knows about " + r + ". I'd like to keep it that way.");
            }
        } else if (subject == LOW) {
            for (String f : s.fears) out.add("Days like this it is all I can think of: " + f + ".");
            for (String r : s.regrets) out.add("Maybe this is what I get for " + r + ".");
        } else if (subject == HOPE) {
            for (String d : s.desires) {
                out.add("What I want is simple enough: " + d + ".");
                out.add("Today it felt possible: " + d + ".");
            }
        }
        return out.toArray(new String[0]);
    }

    // ---- what they would rather be doing -------------------------------------

    private static double fav(Types.Activity a, double m, Types.Activity... which) {
        for (Types.Activity w : which) if (w == a) return m;
        return 1.0;
    }

    /**
     * How much this person leans toward a job, as a multiplier on its weight.
     * Measured before: every founder spent their days within about 14% of the
     * camp's average on every job; Grace the plant-woman gathered herbs no more
     * than Marcus did. Each founder now has the work they are drawn to and the
     * work they leave to others, taken from their sheet; everyone else gets
     * theirs from their nature and from a calling of their own.
     */
    static double calling(Person p, Types.Activity a) {
        if (a == null || p == null) return 1.0;
        double f = 1.0;
        final Types.Activity FORAGE = Types.Activity.FORAGE, FISH = Types.Activity.FISH, HUNT = Types.Activity.HUNT,
                EXPLORE = Types.Activity.EXPLORE, WOOD = Types.Activity.COLLECT_FIREWOOD, WATER = Types.Activity.COLLECT_WATER,
                HERBS = Types.Activity.GATHER_HERBS, TOOL = Types.Activity.MAKE_TOOL, SHELTER = Types.Activity.BUILD_SHELTER,
                COOK = Types.Activity.COOK, FIRE = Types.Activity.TEND_FIRE, TALK = Types.Activity.SOCIALIZE,
                TEACH = Types.Activity.TEACH, COMFORT = Types.Activity.COMFORT, CLOTHES = Types.Activity.MAKE_CLOTHES,
                DRY = Types.Activity.DRY_FOOD, SALT = Types.Activity.MAKE_SALT, MEND = Types.Activity.MAINTAIN,
                WOUND = Types.Activity.TEND_WOUND, BABY = Types.Activity.CARE_FOR_BABY, RAIN = Types.Activity.BUILD_COLLECTOR,
                LATRINE = Types.Activity.DIG_LATRINE, FARM = Types.Activity.TEND_FARM, PLANT = Types.Activity.PLANT_TREE,
                SWIM = Types.Activity.SWIM, CLIMB = Types.Activity.CLIMB, LEAD = Types.Activity.LEAD;
        if (p.id >= 0 && p.id < FOUNDER.length && p.cameMinute == 0 && !islandBorn(p)) {
            switch (p.id) {
                case 0: // Frank: patient, exact work near camp; his knees keep him off the long walks
                    f *= fav(a, 1.7, DRY, SALT, MEND) * fav(a, 1.4, TEACH, COOK, TOOL) * fav(a, 0.5, EXPLORE, HUNT, CLIMB, SWIM); break;
                case 1: // Maya: stays near the fire, learning to cook
                    f *= fav(a, 1.7, COOK, FIRE) * fav(a, 1.3, FORAGE, TALK) * fav(a, 0.7, HUNT, LATRINE); break;
                case 2: // Hannah: teaches, tends, puts things in order
                    f *= fav(a, 1.8, TEACH, WOUND, BABY) * fav(a, 1.4, COMFORT, MEND, FARM) * fav(a, 0.7, HUNT, EXPLORE); break;
                case 3: // Kevin: keeps things moving; smoke is bad for his chest
                    f *= fav(a, 1.7, WATER, WOOD) * fav(a, 1.3, LEAD, FISH) * fav(a, 0.5, FIRE, Types.Activity.MAKE_FIRE); break;
                case 4: // Rosa: busy hands, other people's troubles
                    f *= fav(a, 1.9, CLOTHES, COMFORT) * fav(a, 1.4, COOK, WOUND, BABY) * fav(a, 0.7, EXPLORE, CLIMB); break;
                case 5: // Daniel: builds things that work
                    f *= fav(a, 1.9, TOOL, RAIN) * fav(a, 1.5, SHELTER, MEND) * fav(a, 0.6, HUNT, COMFORT); break;
                case 6: // Grace: the plants
                    f *= fav(a, 2.0, HERBS) * fav(a, 1.5, TEACH, FARM, PLANT) * fav(a, 0.4, HUNT, CLIMB, SWIM); break;
                case 7: // Tyler: anything far away
                    f *= fav(a, 2.0, EXPLORE) * fav(a, 1.4, HUNT, SWIM, CLIMB) * fav(a, 0.6, FIRE, DRY, SALT, CLOTHES); break;
                case 8: // Marcus: the heavy end
                    f *= fav(a, 1.8, WOOD, SHELTER, LATRINE) * fav(a, 1.4, HUNT, WATER) * fav(a, 0.6, TALK, TEACH, CLOTHES); break;
                case 9: // Sophie: detail, and what others walk past; nothing with a shell in it
                    f *= fav(a, 1.6, EXPLORE, HERBS) * fav(a, 1.4, CLOTHES, FORAGE, MEND) * fav(a, 0.6, FISH, HUNT); break;
                default: break;
            }
        } else {
            // Everyone else: two things they are drawn to and one they leave to others, their own.
            Types.Activity[] jobs = {FORAGE, FISH, HUNT, EXPLORE, WOOD, WATER, HERBS, TOOL, SHELTER, COOK, FIRE, CLOTHES, DRY, FARM, MEND, TEACH};
            Types.Activity like1 = jobs[(int) (h(p, 70) * jobs.length) % jobs.length];
            Types.Activity like2 = jobs[(int) (h(p, 71) * jobs.length) % jobs.length];
            Types.Activity leave = jobs[(int) (h(p, 72) * jobs.length) % jobs.length];
            if (a == like1) f *= 1.8;
            else if (a == like2) f *= 1.5;
            else if (a == leave && leave != FORAGE && leave != FISH) f *= 0.6;
        }
        // Nature, for everyone, on top of the small levers the scorer already has.
        Mind m = p.mind;
        double e = (m.extraversion - 50) / 50, o = (m.openness - 50) / 50, n = (m.neuroticism - 50) / 50,
                ag = (m.agreeableness - 50) / 50, c = (m.conscientiousness - 50) / 50;
        if (a == TALK || a == TEACH || a == LEAD) f *= 1 + 0.35 * e;
        if (a == EXPLORE) f *= 1 + 0.4 * o - 0.25 * n;
        if (a == HUNT || a == SWIM || a == CLIMB) f *= 1 - 0.3 * n;
        if (a == COMFORT || a == WOUND || a == BABY) f *= 1 + 0.35 * ag;
        if (a == MEND || a == DRY || a == SALT || a == LATRINE || a == WATER || a == WOOD) f *= 1 + 0.2 * c;
        return Math.max(0.35, Math.min(2.4, f));
    }

    // ---- speech ------------------------------------------------------------

    /** How each founder tends to start a sentence: {joined with a comma...}, {standing alone...}. */
    private static final String[][][] OPENER = {
        {{"If you ask me, ", "By my reckoning, ", "Mark my words, "}, {"Well now. ", "Hm. ", "Let me see. "}},          // Frank
        {{"Okay, so ", "Honestly, ", "Wait, "}, {"Honestly? ", "Okay. ", "Ugh. "}},                                      // Maya
        {{"Listen, ", "All right, ", "Now, "}, {"All right. ", "Okay, everybody. ", "Right. "}},                         // Hannah
        {{"Look, ", "Trust me, ", "Thing is, "}, {"Real talk. ", "Okay, okay. ", "Listen. "}},                           // Kevin
        {{"Honey, ", "I'm telling you, ", "Sweetheart, "}, {"I'll tell you what. ", "Ay. ", "Please. "}},                // Rosa
        {{"Right, so ", "Technically, ", "In theory, "}, {"Okay. ", "So. ", "Hang on. "}},                               // Daniel
        {{"As it happens, ", "I should say ", "If I may, "}, {"Well. ", "Indeed. ", "Goodness. "}},                      // Grace
        {{"I mean, ", "Like, ", "No, seriously, "}, {"Dude. ", "Whatever. ", "Okay, cool. "}},                           // Tyler
        {{}, {"Right. ", "Fine. ", "Yeah. "}},                                                                           // Marcus: few words
        {{"You know, ", "Funny thing, ", "See, "}, {"Oh. ", "Look. ", "Huh. "}},                                         // Sophie
    };
    /** Island-born and newcomers each have three of each of these, their own. */
    private static final String[] ISLAND_COMMA = {"By the tide, ", "True as rain, ", "Hear me, ", "Here, ", "I say ",
        "Swear on the reef, ", "Plain as sand, ", "So, ", "Mind you, ", "Tide's truth, ", "Straight as a spear, ",
        "Listen now, ", "On my name, ", "Sure as tide, ", "Truly, ", "Look, "};
    private static final String[] ISLAND_STOP = {"Ha. ", "So. ", "Tch. ", "Look here. ", "Well. ", "Hoy. ", "Well then. ",
        "Sea's truth. ", "Ah. ", "Now. ", "Right so. ", "Mm. ", "Hey now. ", "There. ", "Listen. ", "Oh, well. "};
    private static final String[] COMER_COMMA = {"Well, ", "Now, ", "See, ", "Truth is, ", "Tell you this, ",
        "Where I'm from, we'd say ", "Mind, ", "Forgive me, ", "By your leave, ", "Honestly, ", "I'll say this, ",
        "Look, ", "As I see it, ", "You'll forgive me, ", "Plainly, ", "Friend, "};
    private static final String[] COMER_STOP = {"Mm. ", "Ah. ", "So. ", "Aye. ", "Hm. ", "Just so. ", "As you say. ",
        "Well. ", "Right. ", "Now then. ", "Oh. ", "Indeed. ", "There it is. ", "Fair enough. ", "Hah. ", "Listen. "};
    /** The words they reach for: {plain, one of these}. Each person has three of the groups, one choice in each. */
    private static final String[][] ISLAND_WORDS = {
        {"very", "ever so", "mighty", "right"},
        {"I think", "I'd say", "I'd guess", "I reckon"},
        {"a lot of", "a shoal of", "a heap of", "no end of"},
        {"Yes.", "Aye.", "Yes, so.", "That's so."},
        {"Thank you", "My thanks", "Many thanks", "Thanks kindly"},
        {"children", "small ones", "little ones", "young ones"},
        {"quickly", "gull-quick", "sharp", "quick as a crab"},
        {"Maybe", "Could be", "Might be", "May be"},
        {"beautiful", "lovely", "fine", "grand"},
    };
    private static final String[][] COMER_WORDS = {
        {"very", "mighty", "awfully", "terribly"},
        {"I think", "I believe", "I fancy", "I'd wager"},
        {"a lot of", "plenty of", "a deal of", "a fair few"},
        {"Yes.", "Aye.", "Just so.", "That's right."},
        {"Thank you", "I'm obliged", "Bless you", "My thanks"},
        {"children", "young ones", "little ones", "youngsters"},
        {"quickly", "smartly", "at once", "double quick"},
        {"Maybe", "Perhaps", "It may be", "Could be"},
    };
    /** How they sometimes finish a plain statement. One each. */
    private static final String[] ISLAND_TAIL = {", true enough.", ", and that's so.", ", I'll say that much.",
        ", sure as tide.", ", no lie.", ", plain as sand.", ", mark it.", ", and there it is."};
    private static final String[] COMER_TAIL = {", I'd say.", ", to my mind.", ", if you ask me.", ", for what it's worth.",
        ", or so I've found.", ", as I see it.", ", if I'm any judge.", ", by my lights."};

    private static String[] three(Person p, String[] bank) {
        String[] out = new String[3];
        for (int k = 0; k < 3; k++) out[k] = bank[Math.floorMod((p.id * 3 + k) * 5, bank.length)];
        return out;
    }

    private static String ownWords(Person p, String[][] bank, String text) {
        for (int k = 0; k < 3; k++) {
            String[] g = bank[Math.floorMod(p.id + k * 3, bank.length)];
            String theirs = g[1 + Math.floorMod(p.id * 7 + k, g.length - 1)];
            text = swapWord(text, g[0], theirs);
            if (Character.isUpperCase(g[0].charAt(0)) && !g[0].endsWith(".") && !g[0].startsWith("I ")) {
                // "Maybe we..." is covered above; "maybe" in the middle of a line, here.
                text = swapWord(text, g[0].toLowerCase(java.util.Locale.US), theirs.toLowerCase(java.util.Locale.US));
            }
        }
        return text;
    }

    /** Words each founder reaches for: {plain, theirs}. Whole words only. */
    private static final String[][][] WORDS = {
        {{"a lot of", "a good many"}, {"a few", "three or four"}, {"Thanks", "Much obliged"}},                 // Frank
        {{"very", "so"}, {"I think", "I feel like"}, {"Yes.", "Yeah, totally."}},                             // Maya
        {{"everyone", "everybody"}, {"children", "little ones"}, {"Good.", "Good. Well done."}},               // Hannah
        {{"I think", "I reckon"}, {"quickly", "quick"}, {"Yes.", "Yeah, yeah."}},                             // Kevin
        {{"very", "real"}, {"everyone", "everybody"}, {"I think", "I'm telling you"}},                         // Rosa
        {{"I think", "my guess is"}, {"probably", "most likely"}, {"the problem", "the issue"}},               // Daniel
        {{"a lot", "a great deal"}, {"I think", "I rather think"}, {"very", "quite"}, {"kids", "children"}},   // Grace
        {{"very", "super"}, {"I think", "I guess"}, {"Yes.", "Yeah, sure."}},                                  // Tyler
        {{"Thank you", "Thanks"}, {"Yes.", "Yeah."}, {"I suppose", "Guess"}},                                  // Marcus
        {{"I think", "I'd say"}, {"beautiful", "gorgeous"}, {"Yes.", "Oh, yes."}},                             // Sophie
    };

    private static final java.util.Set<String> SAFE_LOWER = new java.util.HashSet<>(java.util.Arrays.asList(
            "The", "That", "This", "It", "We", "You", "There", "Not", "No", "Then", "Good", "Another", "One",
            "Somebody", "Someone", "Nobody", "Everyone", "They", "He", "She", "If", "When", "Maybe", "Still",
            "Nothing", "Something", "My", "Your", "Our", "Give", "Take", "Let's", "It's", "That's", "There's",
            "We're", "You're", "They're", "Don't", "Can't", "Won't"));

    private static String swapWord(String text, String plain, String theirs) {
        StringBuilder sb = new StringBuilder();
        int from = 0;
        while (true) {
            int i = text.indexOf(plain, from);
            if (i < 0) break;
            int end = i + plain.length();
            boolean left = i == 0 || !Character.isLetter(text.charAt(i - 1));
            boolean right = end >= text.length() || !Character.isLetter(text.charAt(end))
                    || !Character.isLetter(plain.charAt(plain.length() - 1));
            // "I think the fire is low" changes; a trailing ", I think." is left as it is.
            if (plain.startsWith("I ") && (end >= text.length() || text.charAt(end) != ' ')) right = false;
            // "the children's", "the very first": not theirs to change.
            if (end < text.length() && (text.charAt(end) == '\'' || text.charAt(end) == '\u2019')) right = false;
            if (plain.equals("very") && i >= 4) {
                String before = text.substring(Math.max(0, i - 6), i).toLowerCase(java.util.Locale.US);
                if (before.endsWith("the ") || before.endsWith("this ") || before.endsWith("that ") || before.endsWith(" a ")) right = false;
            }
            sb.append(text, from, i);
            if (left && right) {
                boolean sentenceStart = i == 0 || (i >= 2 && text.charAt(i - 1) == ' ' && ".!?".indexOf(text.charAt(i - 2)) >= 0);
                sb.append(sentenceStart ? Character.toUpperCase(theirs.charAt(0)) + theirs.substring(1) : theirs);
            } else {
                sb.append(plain);
            }
            from = end;
        }
        sb.append(text.substring(from));
        return sb.toString();
    }

    /**
     * A spoken line the way this person would say it: their own words for
     * things, and on about one line in four their own way of starting. Decided
     * from the line itself, so the same line is always said the same way and
     * nothing random is drawn.
     */
    static String speak(Person speaker, String line) {
        String out = Voice.say(speaker, line);
        if (speaker == null || out == null || out.length() < 12) return out;
        boolean founder = speaker.id >= 0 && speaker.id < OPENER.length && speaker.cameMinute == 0 && !islandBorn(speaker);
        if (founder) {
            for (String[] w : WORDS[speaker.id]) out = swapWord(out, w[0], w[1]);
            // Marcus does not announce that he is thinking.
            if (speaker.id == 8 && out.startsWith("I think ") && out.length() > 10) {
                out = Character.toUpperCase(out.charAt(8)) + out.substring(9);
            }
        } else if (islandBorn(speaker)) {
            out = out.replace("back home", "in the old world").replace("Back home", "In the old world");
            if (speaker.ageYears >= 6) out = ownWords(speaker, ISLAND_WORDS, out);
        } else {
            out = ownWords(speaker, COMER_WORDS, out);
        }
        if (speaker.ageYears < 6) return out;
        int hash = (out.hashCode() ^ (speaker.id * 7919)) & 0x7fffffff;
        if (!founder && hash % 9 == 3 && out.endsWith(".") && !out.endsWith("..") && out.length() >= 24 && out.length() <= 80
                && out.indexOf('?') < 0 && out.indexOf('!') < 0 && out.indexOf(". ") < 0 && out.indexOf('"') < 0) {
            // A plain single statement, finished their way.
            int sp0 = out.indexOf(' ');
            if (sp0 > 0 && SAFE_LOWER.contains(out.substring(0, sp0))) {
                String[] tails = islandBorn(speaker) ? ISLAND_TAIL : COMER_TAIL;
                return out.substring(0, out.length() - 1) + tails[Math.floorMod(speaker.id * 3 + 1, tails.length)];
            }
        }
        if (hash % 4 != 0) return out;
        if (out.endsWith("?") && out.length() < 30) return out; // short questions stay short
        String[] commas, stops;
        if (founder) { commas = OPENER[speaker.id][0]; stops = OPENER[speaker.id][1]; }
        else if (islandBorn(speaker)) {
            commas = three(speaker, ISLAND_COMMA); stops = three(speaker, ISLAND_STOP);
        } else {
            commas = three(speaker, COMER_COMMA); stops = three(speaker, COMER_STOP);
        }
        int pick = hash / 8;
        int sp = out.indexOf(' ');
        String first = sp > 0 ? out.substring(0, sp) : out;
        if (commas.length > 0 && SAFE_LOWER.contains(first) && (hash / 4) % 2 == 0) {
            return commas[pick % commas.length] + Character.toLowerCase(out.charAt(0)) + out.substring(1);
        }
        return stops[pick % stops.length] + out;
    }
}
