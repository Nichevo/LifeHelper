package app.lifehelper.core

import kotlinx.serialization.json.Json

/** Loads and checks the JSON prompt library. */
object Library {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): List<LibraryItem> = json.decodeFromString(text)

    /** Returns a list of problems; empty means the library is valid. */
    fun validate(items: List<LibraryItem>): List<String> {
        val problems = mutableListOf<String>()
        val ids = items.groupBy { it.id }
        ids.filter { it.value.size > 1 }.keys.forEach { problems += "duplicate id: $it" }
        val practiceIds = items.filter { it.type == ItemType.PRACTICE }.map { it.id }.toSet()
        for (item in items) {
            if (item.id.isBlank()) problems += "blank id"
            if (item.text.isBlank()) problems += "${item.id}: blank text"
            if (item.approach.isBlank()) problems += "${item.id}: blank approach"
            if (item.depth !in 1..3) problems += "${item.id}: depth must be 1 to 3"
            if (item.practice != null && item.practice !in practiceIds) {
                problems += "${item.id}: links to unknown practice ${item.practice}"
            }
            if (item.type == ItemType.QUICK_QUESTION && item.area == null) {
                problems += "${item.id}: quick question needs an area"
            }
            if (item.format == Format.SPECTRUM && item.choices.size != 2) {
                problems += "${item.id}: a spectrum needs exactly two poles"
            }
            if (item.format == Format.GRID && item.choices.size != 4) {
                problems += "${item.id}: a grid needs four labels (left, right, bottom, top)"
            }
            if (item.type == ItemType.PROMPT && item.choices.isEmpty()) {
                problems += "${item.id}: prompt needs tap choices for low-word days"
            }
        }
        return problems
    }
}
