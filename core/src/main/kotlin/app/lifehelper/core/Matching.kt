package app.lifehelper.core

import kotlin.random.Random

/** What the matcher knows about the person right now. */
data class MatchContext(
    val focusThemes: Set<String> = emptySet(),
    val recentThemes: Set<String> = emptySet(),
    val landedApproaches: Set<String> = emptySet(),
    val notForMeApproaches: Set<String> = emptySet(),
    /** Item id to the day it was last shown. */
    val lastShownDay: Map<String, Long> = emptyMap(),
    val today: Long,
    val stress: Int? = null,
    val personRole: PersonRole? = null,
    /** Deepest prompt level open per track. Empty means no limit. */
    val maxDepth: Map<Track, Int> = emptyMap(),
    /** Local hour, 0 to 23, so prompts fit the time of day. Null shows prompts for any time. */
    val hour: Int? = null,
    /** Themes that fit what the profile says about the person, each with the reason to show. */
    val profileThemes: Map<String, String> = emptyMap(),
    /** What yesterday looked like, each with the reason to show. Prompts made for a shape are only asked then. */
    val dayShapes: Map<DayShape, String> = emptyMap(),
)

data class Scored(val item: LibraryItem, val score: Double, val reasons: List<String>)

/**
 * Plain, explainable prompt ranking. No AI: every point comes with a reason
 * that the app can show as "why this one".
 */
class Matcher(private val random: Random = Random.Default) {

    fun rank(items: List<LibraryItem>, ctx: MatchContext): List<Scored> {
        val open = items.filter {
            it.type == ItemType.PROMPT && it.depth <= (ctx.maxDepth[it.track] ?: Int.MAX_VALUE) && (it.afterDay == null || it.afterDay in ctx.dayShapes)
        }
        val hour = ctx.hour
        val fitting = if (hour == null) open else open.filter { it.time.fits(hour) }.ifEmpty { open }
        return fitting.map { score(it, ctx) }.sortedByDescending { it.score }
    }

    fun pick(items: List<LibraryItem>, ctx: MatchContext): Scored? = rank(items, ctx).firstOrNull()

    fun score(item: LibraryItem, ctx: MatchContext): Scored {
        var score = 0.0
        val reasons = mutableListOf<String>()

        if (item.themes.any { it in ctx.focusThemes }) {
            score += FOCUS
            reasons += "fits a focus area"
        }
        val recent = item.themes.filter { it in ctx.recentThemes }
        if (recent.isNotEmpty()) {
            score += RECENT
            reasons += "you've written about ${recent.first()} lately"
        }
        val fromProfile = item.themes.firstNotNullOfOrNull { ctx.profileThemes[it] }
        if (fromProfile != null) {
            score += PROFILE
            reasons += fromProfile
        }
        if (item.approach in ctx.landedApproaches) {
            score += LANDED
            reasons += "this approach tends to land for you"
        }
        if (item.approach in ctx.notForMeApproaches) {
            score -= LANDED
        }
        val last = ctx.lastShownDay[item.id]
        if (last == null || ctx.today - last >= FRESH_DAYS) {
            score += FRESH
        } else {
            score -= STALE_PENALTY
        }
        if ((ctx.stress ?: 0) > 3 && item.track == Track.STRESS) {
            score += STRESS_BOOST
            reasons += "your stress is high today"
        }
        val shape = item.afterDay?.let { ctx.dayShapes[it] }
        if (shape != null) {
            score += DAY_SHAPE
            reasons += shape
        }
        if (ctx.personRole != null && ctx.personRole in item.people) {
            score += PERSON
            reasons += "it's about who is on your mind"
        }
        score += random.nextDouble() * JITTER
        return Scored(item, score, reasons)
    }

    companion object {
        const val FOCUS = 3.0
        const val RECENT = 2.0
        const val LANDED = 2.0
        const val FRESH = 1.0
        const val STALE_PENALTY = 5.0
        const val STRESS_BOOST = 2.0
        const val PERSON = 1.0
        const val PROFILE = 1.5
        /** Enough to lead the day after, unless it was asked lately or a focus area weighs more. */
        const val DAY_SHAPE = 4.0
        const val JITTER = 0.5
        const val FRESH_DAYS = 21L
    }
}
