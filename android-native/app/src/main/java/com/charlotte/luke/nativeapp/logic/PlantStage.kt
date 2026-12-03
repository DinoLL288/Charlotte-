package com.charlotte.luke.nativeapp.logic

// Plant stages from the website: totalWaters -> (emoji, label).
// Mirrors the stage list in assets/js/plant.js.
data class PlantStage(val emoji: String, val label: String)

fun plantStage(totalWaters: Int): PlantStage = when {
    totalWaters >= 25 -> PlantStage("🌻", "Tall and sunny")
    totalWaters >= 15 -> PlantStage("🌸", "In full bloom")
    totalWaters >= 10 -> PlantStage("🌷", "First buds")
    totalWaters >= 6 -> PlantStage("🪴", "Growing strong")
    totalWaters >= 3 -> PlantStage("🌿", "Little leaves")
    totalWaters >= 1 -> PlantStage("🌱", "First sprout")
    else -> PlantStage("🌱", "A tiny seed")
}

/** Waters still needed to reach the next stage, or null at the top. */
fun watersToNextStage(totalWaters: Int): Int? {
    val next = listOf(1, 3, 6, 10, 15, 25).firstOrNull { it > totalWaters } ?: return null
    return next - totalWaters
}
