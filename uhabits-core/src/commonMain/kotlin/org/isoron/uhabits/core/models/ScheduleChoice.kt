package org.isoron.uhabits.core.models

/** The ways a schedule can be chosen in the editor (see #171). Which of them a habit offers: [ScheduleOptions]. */
enum class ScheduleOption {
    /** Every day. */
    DAILY,

    /** On [ScheduleChoice.count] days per period; a yes/no or time-of-day habit, or days of abstaining. */
    DAYS_PER_PERIOD,

    /** A measurable habit whose values are summed per period and compared with one target. */
    SUM_PER_PERIOD,

    /** A measurable habit whose daily target is reached on [ScheduleChoice.count] days per period. */
    TARGET_DAYS_PER_PERIOD,

    /** Once every n days, weeks or months, optionally counted from the last completion. */
    EVERY_INTERVAL,

    /** On fixed weekdays; measurable and time-of-day habits may then have a weekly plan. */
    WEEKDAYS,

    /** A measurable habit that only records values and has no target. */
    RECORD_ONLY
}

/** The options a habit of a kind offers. Combinations that make no sense are not in the list. */
object ScheduleOptions {
    /**
     * The options for a habit of [type] that is built, or quit if [quit]:
     * - yes/no: every day, days per period, every n units and weekdays (build only; a habit to quit is always daily);
     * - measurable: sum per period, target days per period, weekdays (for a habit to quit only as a weekly plan), every n units and just record (build only);
     * - time of day (build only): every day, days per period, weekdays.
     *
     * A habit to quit has no interval, because "no entry" means "done" for it, and no record-only mode.
     * A time of day has no sum and no interval, because a time is judged per day and never summed.
     */
    fun allowed(type: HabitType, quit: Boolean): List<ScheduleOption> = when (type) {
        HabitType.YES_NO -> if (quit) {
            listOf(ScheduleOption.DAILY)
        } else {
            listOf(
                ScheduleOption.DAILY,
                ScheduleOption.DAYS_PER_PERIOD,
                ScheduleOption.EVERY_INTERVAL,
                ScheduleOption.WEEKDAYS
            )
        }
        HabitType.NUMERICAL -> buildList {
            add(ScheduleOption.SUM_PER_PERIOD)
            add(ScheduleOption.TARGET_DAYS_PER_PERIOD)
            if (!quit) add(ScheduleOption.EVERY_INTERVAL)
            add(ScheduleOption.WEEKDAYS)
            if (!quit) add(ScheduleOption.RECORD_ONLY)
        }
        HabitType.TIME_OF_DAY -> listOf(ScheduleOption.DAILY, ScheduleOption.DAYS_PER_PERIOD, ScheduleOption.WEEKDAYS)
    }

    /** The choice a new habit of this kind starts with. */
    fun default(type: HabitType, quit: Boolean): ScheduleChoice = when (allowed(type, quit).first()) {
        ScheduleOption.SUM_PER_PERIOD -> ScheduleChoice(ScheduleOption.SUM_PER_PERIOD)
        else -> ScheduleChoice(ScheduleOption.DAILY)
    }

    /** Whether the weekdays can be selected; a habit to quit has no fixed weekdays, only a weekly plan. */
    fun supportsWeekdaySelection(quit: Boolean): Boolean = !quit

    /** Whether the weekdays of a habit of [type] may have a different target each (a weekly plan, see #157). */
    fun supportsWeeklyPlan(type: HabitType): Boolean = type != HabitType.YES_NO
}

/** The stored fields a schedule is made of, see [ScheduleChoice.toFields]. */
data class ScheduleFields(
    val frequency: Frequency,
    val calendarPeriod: Boolean,
    val countDays: Boolean,
    val intervalMode: IntervalMode,
    /** Bit mask of the fixed weekdays (see [DueDays]), 0 if none. */
    val fixedWeekdays: Int,
    val recordOnly: Boolean
)

/**
 * What the user picks in the frequency sheet, independent of how it is stored (see #171). It is
 * turned into the stored fields with [toFields] and read back from a habit with [of], so every
 * choice survives a round trip through the stored form.
 *
 * [count] is the number of days for the "days per period" options, [periodCount] the number of
 * [unit]s of the period (2 for "2 weeks") or the interval (3 for "every 3 days"). Values that make
 * no sense are corrected by [toFields]: at least one, fewer days than the period has, no calendar
 * mode for days.
 */
data class ScheduleChoice(
    val option: ScheduleOption,
    val count: Int = 1,
    val periodCount: Int = 1,
    val unit: PeriodUnit = PeriodUnit.DAY,
    val calendar: Boolean = false,
    /** Interval option: count from the last completion instead of in a fixed rhythm. */
    val fromLast: Boolean = false,
    /** Weekdays option: bit mask of the weekdays, see [DueDays]. */
    val weekdays: Int = 0,
    /** For [ScheduleOption.WEEKDAYS]: the weekdays carry a weekly plan, not fixed weekdays. */
    val plan: Boolean = false
) {
    private val periods: Int get() = periodCount.coerceAtLeast(1)

    /** Length of the period in days, in the way a [Frequency] stores it. */
    private val denominator: Int get() = periods * unit.days

    /** Whether the choice has a period at all (more than one day); one day is "every day". */
    val hasPeriod: Boolean get() = denominator > 1

    /** Whether a rolling or calendar mode is offered: not for days, and not for fixed weekdays or intervals. */
    val hasCalendarChoice: Boolean
        get() = unit != PeriodUnit.DAY && option in setOf(
            ScheduleOption.DAYS_PER_PERIOD,
            ScheduleOption.SUM_PER_PERIOD,
            ScheduleOption.TARGET_DAYS_PER_PERIOD
        )

    /** Whether the choice may be offered to a habit of this kind, see [ScheduleOptions.allowed]. */
    fun isAllowedFor(type: HabitType, quit: Boolean): Boolean = option in ScheduleOptions.allowed(type, quit)

    /** The stored form of this choice. */
    fun toFields(): ScheduleFields {
        val daily = ScheduleFields(Frequency.DAILY, false, false, IntervalMode.NONE, 0, false)
        return when (option) {
            ScheduleOption.DAILY -> daily
            ScheduleOption.RECORD_ONLY -> daily.copy(recordOnly = true)
            ScheduleOption.WEEKDAYS -> if (weekdays == 0 || plan) daily else daily.copy(fixedWeekdays = weekdays)
            ScheduleOption.EVERY_INTERVAL ->
                if (!hasPeriod) {
                    daily
                } else {
                    daily.copy(
                        frequency = Frequency(1, denominator, unit),
                        intervalMode = if (fromLast) IntervalMode.FROM_LAST else IntervalMode.FIXED
                    )
                }
            ScheduleOption.SUM_PER_PERIOD ->
                daily.copy(frequency = Frequency(1, denominator, unit), calendarPeriod = calendar && hasCalendarChoice)
            ScheduleOption.DAYS_PER_PERIOD, ScheduleOption.TARGET_DAYS_PER_PERIOD -> {
                if (!hasPeriod) {
                    daily
                } else {
                    // At least one day, and fewer than the period has: all of them is "every day"
                    val days = count.coerceIn(1, denominator - 1)
                    daily.copy(
                        frequency = Frequency(days, denominator, unit),
                        calendarPeriod = calendar && hasCalendarChoice,
                        countDays = option == ScheduleOption.TARGET_DAYS_PER_PERIOD
                    )
                }
            }
        }
    }

    companion object {
        /** The choice that [habit] stands for. */
        fun of(habit: Habit): ScheduleChoice {
            // A weekly plan is the weekdays option, without fixed weekdays
            if (habit.weeklyPlan.current != null && habit.dueDays.current == null && !habit.isRecordOnly) {
                return ScheduleChoice(ScheduleOption.WEEKDAYS, plan = true)
            }
            return of(ScheduleDescription.of(habit), habit.dueDays.current ?: 0)
        }

        /** The choice that [description] stands for; [weekdays] is the weekday mask, needed for fixed weekdays. */
        fun of(description: ScheduleDescription, weekdays: Int = 0): ScheduleChoice = when (description.kind) {
            ScheduleKind.DAILY -> ScheduleChoice(ScheduleOption.DAILY)
            ScheduleKind.RECORD_ONLY -> ScheduleChoice(ScheduleOption.RECORD_ONLY)
            ScheduleKind.WEEKDAYS -> ScheduleChoice(ScheduleOption.WEEKDAYS, weekdays = weekdays)
            ScheduleKind.EVERY_INTERVAL -> ScheduleChoice(
                ScheduleOption.EVERY_INTERVAL,
                periodCount = description.periodCount,
                unit = description.unit,
                fromLast = description.fromLast
            )
            ScheduleKind.SUM_PER_PERIOD -> ScheduleChoice(
                ScheduleOption.SUM_PER_PERIOD,
                periodCount = description.periodCount,
                unit = description.unit,
                calendar = description.calendar
            )
            ScheduleKind.DAYS_PER_PERIOD -> ScheduleChoice(
                ScheduleOption.DAYS_PER_PERIOD,
                count = description.count,
                periodCount = description.periodCount,
                unit = description.unit,
                calendar = description.calendar
            )
            ScheduleKind.TARGET_DAYS_PER_PERIOD -> ScheduleChoice(
                ScheduleOption.TARGET_DAYS_PER_PERIOD,
                count = description.count,
                periodCount = description.periodCount,
                unit = description.unit,
                calendar = description.calendar
            )
        }
    }
}
