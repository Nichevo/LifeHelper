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
            for (link in item.lenses) {
                if (link.dim !in Lenses.byId) problems += "${item.id}: unknown lens spectrum ${link.dim}"
                link.values.keys.filter { it !in item.choices }.forEach { problems += "${item.id}: lens value for unknown choice \"$it\"" }
                val scaled = item.format == Format.SPECTRUM || item.format == Format.GRID
                if (!scaled && link.values.isEmpty()) problems += "${item.id}: lens link ${link.dim} needs values for its choices"
                if (link.axis !in setOf("x", "y")) problems += "${item.id}: lens axis must be x or y"
            }
            if (item.axis != null && !((item.format == Format.SPECTRUM || item.format == Format.THIS_OR_THAT) && item.choices.size == 2)) {
                problems += "${item.id}: a scene with an axis needs two choices, as a spectrum or this-or-that"
            }
            if (item.setting != null && item.axis == null) problems += "${item.id}: a setting only means something with an axis"
            if (item.type == ItemType.PROMPT && item.choices.isEmpty()) {
                problems += "${item.id}: prompt needs tap choices for low-word days"
            }
        }
        return problems
    }
}
