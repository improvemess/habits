package org.isoron.uhabits.core.models

/** What an entry of the habit is: a yes or no, a number, or a time of day (see #165). */
enum class HabitType(val value: Int) {
    YES_NO(0), NUMERICAL(1), TIME_OF_DAY(2);

    companion object {
        fun fromInt(value: Int): HabitType {
            return when (value) {
                YES_NO.value -> YES_NO
                NUMERICAL.value -> NUMERICAL
                TIME_OF_DAY.value -> TIME_OF_DAY
                else -> throw IllegalStateException()
            }
        }
    }
}
