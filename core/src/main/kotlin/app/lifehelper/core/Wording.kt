package app.lifehelper.core

/** Small helpers for putting saved answers and labels into sentences. */
object Wording {
    /**
     * An answer as it reads in the middle of a sentence. Only its first letter changes, so
     * "I", names and short forms such as "TV" keep their capitals.
     */
    fun midSentence(text: String): String {
        val first = text.takeWhile { it.isLetter() }
        val keep = first == "I" || (first.length > 1 && first[1].isUpperCase())
        return if (keep) text else text.replaceFirstChar { it.lowercase() }
    }

    /** "a", "a and b", or "a, b and c". */
    fun join(items: List<String>): String =
        if (items.size < 2) items.joinToString("") else items.dropLast(1).joinToString(", ") + " and " + items.last()
}
