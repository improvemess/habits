package org.isoron.uhabits.core.models

/**
 * The built-in "Other" category that holds the habits without a category (see #411, #547). It is not
 * a [Category] (it has no id and cannot be deleted), but its name and its place among the real
 * categories can be changed like theirs.
 */
data class OtherCategory(
    /** The name chosen by the user; empty for the default name, which the UI looks up in the app language. */
    var name: String = "",
    /** The number of real categories (in their order) that come before it. */
    var position: Int = 0
)
