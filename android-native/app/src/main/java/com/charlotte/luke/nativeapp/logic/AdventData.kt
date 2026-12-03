package com.charlotte.luke.nativeapp.logic

// Advent surprises, exactly as on the website (assets/js/advent.js
// SURPRISES + GRID_ORDER). Generated from the website source.
data class AdventSurprise(
    val day: Int,
    val kind: String,
    val tokens: Int = 0,
    val title: String,
    val text: String,
    val link: String = "",
)

val ADVENT_SURPRISES: List<AdventSurprise> = listOf(
    AdventSurprise(1, "tokens", 5, "Day one! 🎄", "The countdown begins — +5 tokens for opening the very first door.", ""),
    AdventSurprise(2, "do", 0, "Song swap 🎵", "Send each other your favourite song today — the one you would play on repeat.", ""),
    AdventSurprise(3, "note", 0, "A little reminder 💛", "Ordinary days feel special when you are spending them with your favourite person.", ""),
    AdventSurprise(4, "game", 0, "Four in a row 🔴", "Play a round of Four in a row together — winner takes the bragging rights.", "four-in-a-row.html"),
    AdventSurprise(5, "tokens", 5, "+5 tokens! 🪙", "Five days in — +5 tokens for your Love store stash.", ""),
    AdventSurprise(6, "do", 0, "Silly selfie 📸", "Take a silly selfie together today. Bonus points for the worst face.", ""),
    AdventSurprise(7, "note", 0, "Cosy thought ☕", "Hot chocolate weather is better when you are sharing it with your favourite person.", ""),
    AdventSurprise(8, "game", 0, "Date spinner 🎡", "Spin the Date spinner and let it pick your next date.", "date-spinner.html"),
    AdventSurprise(9, "do", 0, "Best bit of today 💛", "Tell each other your favourite thing about today.", ""),
    AdventSurprise(10, "tokens", 10, "+10 tokens! 🪙", "Ten days in — +10 tokens. You are doing great at this countdown thing.", ""),
    AdventSurprise(11, "note", 0, "Quiet days 💛", "You do not need a big occasion. A quiet day together is a good day.", ""),
    AdventSurprise(12, "game", 0, "Our Word 🔤", "Play today’s Our Word together and compare your guesses.", "our-word.html"),
    AdventSurprise(13, "do", 0, "Photo of the day 📷", "Pick a photo from today and add it to the gallery, so future-you can find it.", ""),
    AdventSurprise(14, "note", 0, "Collectors 💛", "Some people collect stamps. You two collect little moments — and this site is full of them.", ""),
    AdventSurprise(15, "tokens", 5, "+5 tokens! 🪙", "Halfway through the countdown — +5 tokens, just because.", ""),
    AdventSurprise(16, "game", 0, "Would you rather 🤔", "Answer today’s Would you rather — do you match?", "would-you-rather.html"),
    AdventSurprise(17, "do", 0, "Tiny note ✉️", "Leave each other a tiny note in Notes — just a line or two.", ""),
    AdventSurprise(18, "note", 0, "The best part 🎄", "The best part of December is not the presents. It is who you are counting down with.", ""),
    AdventSurprise(19, "tokens", 5, "+5 tokens! 🪙", "Nearly there now — +5 tokens for the home stretch.", ""),
    AdventSurprise(20, "game", 0, "Bubble Pop 🫧", "Pop some bubbles together and see who gets the high score.", "bubble-pop.html"),
    AdventSurprise(21, "do", 0, "Bucket list 🪣", "Pick one thing from the bucket list to do together over the holidays.", ""),
    AdventSurprise(22, "note", 0, "Three sleeps 🎄", "Three sleeps to go. The countdown is nearly done — but the fun is not.", ""),
    AdventSurprise(23, "game", 0, "Ball course 🎢", "Build a ball course and race some balls down it.", "ball-course.html"),
    AdventSurprise(24, "do", 0, "Next year ✨", "Tell each other one thing you are looking forward to next year.", ""),
    AdventSurprise(25, "tokens", 10, "Merry Christmas! 🎄", "Christmas Day! +10 tokens. Merry Christmas, you two — go enjoy it together.", ""),
)

val ADVENT_GRID_ORDER: List<Int> = listOf(14, 3, 21, 8, 25, 1, 17, 6, 11, 23, 4, 19, 9, 2, 15, 24, 7, 12, 20, 5, 16, 10, 22, 13, 18)
