package org.isoron.uhabits.core.models

enum class NumericalHabitType(val value: Int) {
    AT_LEAST(0), AT_MOST(1),

    /** Done when the value lies between a lower and an upper bound, both inclusive (see #224). */
    BETWEEN(2);

    /**
     * Whether [value] meets the target. [lower] is the target of the one-sided types and the lower
     * bound of [BETWEEN]; [upper] is only used by [BETWEEN].
     */
    fun isMet(value: Double, lower: Double, upper: Double): Boolean = when (this) {
        AT_LEAST -> value >= lower
        AT_MOST -> value <= lower
        BETWEEN -> value >= lower && value <= upper
    }

    companion object {
        fun fromInt(value: Int): NumericalHabitType {
            return when (value) {
                AT_LEAST.value -> AT_LEAST
                AT_MOST.value -> AT_MOST
                BETWEEN.value -> BETWEEN
                else -> throw IllegalStateException()
            }
        }
    }
}
