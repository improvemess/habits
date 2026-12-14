package org.isoron.uhabits.core.models

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate

/** How a category (or one of its habits) fared on one day (see #199). */
enum class CategoryDay {
    /** Everything that was due is done. */
    DONE,

    /** Something that was due is not done. */
    MISSED,

    /** Nothing was due: the day neither counts nor breaks a streak. */
    NEUTRAL
}

/** The derived state of a category: [history] newest first (today first) and its [streak] in days. */
data class CategoryProgressResult(val history: List<CategoryDay>, val streak: Int) {
    /** The state of today. */
    val today: CategoryDay
        get() = history.firstOrNull() ?: CategoryDay.NEUTRAL
}

/**
 * Check mark, history and streak of a category (see #199). Nothing is stored and nobody can set it:
 * a day of a category is derived from the days of its habits, which are judged by the same rule as
 * on the habit card.
 *
 * - A category is [CategoryDay.DONE] if all of its habits that are due are done, [CategoryDay.MISSED]
 *   if one of them is not, and [CategoryDay.NEUTRAL] if none is due.
 * - A habit is not due (neutral) on a skipped day (pause, rest day, weekday not rated by the plan,
 *   skipped by hand), when its frequency or goal does not ask for it, on days a cheat day bridged,
 *   before it was created, and always if it has no target. Archived habits do not take part.
 * - The streak counts the done days up to today. Neutral days do not break it. Today does not break
 *   it either as long as it is open.
 */
object CategoryProgress {
    /** The streak looks back at most this many days; it is long enough for every practical streak. */
    const val MAX_LOOKBACK_DAYS = 1826

    /**
     * How [habit] fared on each of the last [minDays] days, or on all days since it began (at most
     * [MAX_LOOKBACK_DAYS]), whichever is longer. Newest first, today first.
     */
    fun habitDays(
        habit: Habit,
        today: LocalDate,
        cheatDayHistory: CheatDayHistory,
        firstWeekday: DayOfWeek,
        minDays: Int
    ): List<CategoryDay> {
        if (habit.isArchived || !habit.hasTarget) return List(minDays) { CategoryDay.NEUTRAL }
        val start = CheatDayEvaluator.streakStartOf(habit, today)
        val sinceStart = if (start == null) 0 else start.daysUntil(today) + 1
        val length = maxOf(minDays, minOf(sinceStart, MAX_LOOKBACK_DAYS))
        val bridged = if (habit.isNegative || !habit.hasStreak) {
            emptyList()
        } else {
            CheatDayEvaluator.forHabit(habit, cheatDayHistory, today, firstWeekday).bridged
        }
        val entries = habit.computedEntries.getByInterval(today.minus(length - 1), today)
        return entries.map { dayOf(habit, it, bridged) }
    }

    /** How [habit] fared on the day of [entry]. */
    internal fun dayOf(habit: Habit, entry: Entry, bridged: List<BridgedUnit>): CategoryDay = when {
        habit.isUnknownAllowedOn(entry.date) -> CategoryDay.NEUTRAL
        entry.value == Entry.SKIP -> CategoryDay.NEUTRAL
        // The goal of the week or month is already met, so this day is not asked for
        entry.value == Entry.UNKNOWN && entry.completed -> CategoryDay.NEUTRAL
        // Not expected because of the frequency, and not done by hand
        entry.value == Entry.YES_AUTO && !habit.isNumerical -> CategoryDay.NEUTRAL
        entry.completed -> CategoryDay.DONE
        !habit.isNegative && bridged.any { entry.date in it } -> CategoryDay.NEUTRAL
        else -> CategoryDay.MISSED
    }

    /**
     * Combines the days of the habits of one category ([perHabit], each newest first, as returned by
     * [habitDays]). [days] is the length of the returned history. Habits whose list is shorter
     * were not there before, which makes those days neutral for them.
     */
    fun combine(perHabit: List<List<CategoryDay>>, days: Int): CategoryProgressResult {
        val length = maxOf(days, perHabit.maxOfOrNull { it.size } ?: 0)
        val combined = ArrayList<CategoryDay>(length)
        for (i in 0 until length) {
            var done = false
            var missed = false
            for (habit in perHabit) {
                when (habit.getOrNull(i)) {
                    CategoryDay.DONE -> done = true
                    CategoryDay.MISSED -> missed = true
                    else -> {}
                }
            }
            combined.add(
                when {
                    missed -> CategoryDay.MISSED
                    done -> CategoryDay.DONE
                    else -> CategoryDay.NEUTRAL
                }
            )
        }
        var streak = 0
        for ((i, day) in combined.withIndex()) {
            when (day) {
                CategoryDay.DONE -> streak++
                CategoryDay.NEUTRAL -> {}
                // Today is still open
                CategoryDay.MISSED -> if (i != 0) break
            }
        }
        return CategoryProgressResult(combined.take(days), streak)
    }

    /**
     * The score of a category: the mean of today's scores of its [habits] that take part, that is, that
     * are not archived and have a target. 0 if none does.
     */
    fun score(habits: List<Habit>, today: LocalDate): Double {
        val scores = habits.filter { !it.isArchived && it.hasTarget }.map { it.scores[today].value }
        return if (scores.isEmpty()) 0.0 else scores.average()
    }
}
