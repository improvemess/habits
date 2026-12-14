package org.isoron.uhabits.core.models

/**
 * A category that habits can be filed under. A habit may belong to several categories (see #196).
 *
 * Instances are shared between the habits and the [CategoryList] that owns them, so renaming a
 * category is visible on every habit at once. Two categories are equal when they have the same id;
 * categories that were not stored yet (null id) are only equal to themselves.
 */
class Category(
    var id: Long? = null,
    var name: String,
    var position: Int = 0,
    var collapsed: Boolean = false,
    /** What the header shows: the streak (default), the score ring or nothing (see #414). [StreakDisplay.DEFAULT] counts as the streak. */
    var streakDisplay: StreakDisplay = StreakDisplay.STREAK
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Category) return false
        val id = this.id ?: return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "Category(id=$id, name=$name)"
}
