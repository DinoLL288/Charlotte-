package com.charlotte.luke.nativeapp.data

import kotlinx.serialization.Serializable

// Shared whiteboard (whiteboard.html + assets/js/whiteboard.js +
// functions/api/whiteboard.js). Strokes live in Cloudflare D1, one row
// for the whole board. Points are normalised 0–1 so the same drawing
// renders the same on any screen size; size is a fraction of the
// board width. Clients poll GET every 2 seconds (the site's POLL_MS).
// POST actions: add (stroke), undo (own last stroke), clear (both).

@Serializable
data class WhiteboardStroke(
    val id: String = "",
    val author: String = "",
    val color: String = "#143f5f",
    val size: Double = 0.009,
    val eraser: Boolean = false,
    val points: List<List<Double>> = emptyList(),
    val createdAt: String = "",
)

@Serializable
data class WhiteboardResponse(
    val strokes: List<WhiteboardStroke> = emptyList(),
    val clearedAt: String? = null,
    val clearedBy: String = "",
    val sha: String? = null,
    val version: Int? = null,
    val error: String? = null,
)
