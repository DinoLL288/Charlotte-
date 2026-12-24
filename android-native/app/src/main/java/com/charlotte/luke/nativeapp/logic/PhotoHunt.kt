package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.HuntMission

// Photo hunt — port of the pure helpers in assets/js/photo-hunt.js.
// 12 missions; tap one when the photo is taken. Only the person who
// ticked a mission can untick it — a mission the other person ticked
// shows disabled. All 12 done shows a finished banner.

/** The 12 missions are fixed in the endpoint's MISSION_LIST. */
const val HUNT_MISSION_COUNT = 12

// Can this person untick this mission? Only the person who ticked
// it can.
fun huntCanUntick(mission: HuntMission?, user: String): Boolean {
    if (mission == null || mission.doneBy.isBlank()) return false
    return mission.doneBy == user
}

// How many of the 12 missions are done.
fun huntCountDone(missions: List<HuntMission>?): Int {
    if (missions == null) return 0
    return missions.count { it.doneBy.isNotBlank() }
}

// True once every mission is done.
fun huntAllDone(missions: List<HuntMission>?): Boolean {
    if (missions.isNullOrEmpty()) return false
    return missions.all { it.doneBy.isNotBlank() }
}

// "Done by Luke · 22 Dec" for a finished mission.
fun huntDoneLabel(mission: HuntMission): String {
    val by = if (mission.doneBy.isBlank()) "?" else mission.doneBy
    val whenText = formatDayMonth(mission.doneAt)
    return if (whenText.isBlank()) "Done by $by" else "Done by $by · $whenText"
}
