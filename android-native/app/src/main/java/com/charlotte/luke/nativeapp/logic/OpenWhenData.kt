package com.charlotte.luke.nativeapp.logic

// The eight Open-when letters in Luke's own words, exactly as on the
// website (assets/js/open-when-letters.js OPEN_WHEN_LETTERS, written
// 29 November 2026). Generated from the website source. The live site
// copy comes from GET /api/open-when when it is reachable; this is the
// same fallback the website itself uses.
data class OpenWhenLetter(
    val id: String,
    val emoji: String,
    val title: String,
    val body: List<String>,
    val written: String,
)

val OPEN_WHEN_LETTERS_BUILTIN: List<OpenWhenLetter> = listOf(
    OpenWhenLetter("miss-me", "💌", "Open when you miss me", listOf("I miss youuuu", "I miss talking to you, I miss being around you, I miss having you next to me and just being able to do things with you", "I think the thing I miss most is just having you there, even if we're not doing anything particularly interesting", "and when I see you again I'm giving you the biggest hug ever", "I love youuuuu"), "29 November 2026"),
    OpenWhenLetter("cant-sleep", "🌙", "Open when you can’t sleep", listOf("Charlotteeeee", "go get yourself comfy, get some water if you need it, get your blankets all sorted and just relax for a bit", "you don't need to worry about anything right now, you can just rest", "and if you still can't sleep, just remember that I'm here and I love you", "and when you wake up tomorrow, GOOD MORNINGGGG", "I hope you slept well, I love you"), "29 November 2026"),
    OpenWhenLetter("bad-day", "🌧️", "Open when you’re having a bad day", listOf("heyyyy", "I'm sorry you've had a bad day :(", "firstly, remember that you don't have to deal with everything at once", "take a little break, get comfortable, have something you enjoy and just give yourself some time", "and remember that you've gotten through bad days before, including days that probably felt impossible at the time", "you got through those, and you'll get through this one too", "I'm proud of you, always", "I love you"), "29 November 2026"),
    OpenWhenLetter("need-a-laugh", "😂", "Open when you need a laugh", listOf("CHARLOTTE", "I HAVE A VERY IMPORTANT QUESTION", "if a fish has a birthday, does it get a birthday CAKE or a birthday FISH", "please consider this carefully", "anyway", "I love you and I hope this has successfully wasted at least 4 seconds of your time"), "29 November 2026"),
    OpenWhenLetter("need-courage", "💪", "Open when you need courage", listOf("Charlotteeeee", "I know you can do this", "and I know that sometimes things can seem a lot harder than they actually are, especially when you're worried about how they're going to go", "but think about all the things you've already done that you were nervous about", "think about how much you've improved at maths, how much you've managed to overcome and all the things you've done even when you weren't particularly confident", "you've already proven that being scared of something doesn't mean you can't do it", "I believe in you", "and I'll always be proud of you, regardless of how things turn out", "I love you"), "29 November 2026"),
    OpenWhenLetter("amazing-day", "⭐", "Open when something amazing happened", listOf("CHARLOTTEEEEE", "THAT'S SO GOOD", "I'M SO PROUD OF YOUUUU", "I hope you know how happy it makes me when things go well for you", "I want to hear EVERYTHING", "every little detail, every conversation, every funny thing that happened", "I want the entire story", "you deserve good days, and I hope you have many many more of them", "I love youuuu"), "29 November 2026"),
    OpenWhenLetter("far-apart", "🌏", "Open when we feel far apart", listOf("even if we're not physically together, that doesn't change how much I love you", "I still want to hear about your day, I still want to talk to you, and I still want to know all the little things that happen", "distance doesn't change any of that", "and I can't wait until we can do things together again", "whether that's going somewhere, watching something, being silly, or literally just sitting next to each other doing absolutely nothing", "I love you, and I can't wait to see you again"), "29 November 2026"),
    OpenWhenLetter("special-day", "🎉", "Open when it’s a special day", listOf("HAPPY SPECIAL DAYYYYY", "I hope you know how much you mean to me", "my favourite thing about you is honestly how much you care about the people you love", "you put so much thought into the little things, and you make me feel incredibly loved in ways I don't think you even realise", "I hope this year brings you happiness, confidence, lots of good memories, and plenty of things to be excited about", "I hope you get to achieve the things you want to achieve, and I hope you have so many reasons to be proud of yourself", "you deserve all of it", "I love you so so much Charlotte", "❤️"), "29 November 2026"),
)
