/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.sharing

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.EmojiVerification
import org.isoron.uhabits.core.sharing.SasEmoji
import org.isoron.uhabits.sharing.ui.FriendsUi

/**
 * The seven emojis of the check with their translated names, four and three to
 * a row. Screen readers announce position and name; the glyph is hidden.
 * Null if [indices] are no emojis.
 */
fun sasEmojiGrid(ui: FriendsUi, indices: List<Int>): View? {
    val emojis = EmojiVerification.emojis(indices) ?: return null
    val column = ui.column()
    column.setPadding(ui.dp(8), ui.dp(16), ui.dp(8), ui.dp(16))
    for (row in emojis.chunked(PER_ROW).withIndex()) {
        val line = LinearLayout(ui.context)
        line.gravity = Gravity.CENTER_HORIZONTAL
        row.value.forEachIndexed { i, emoji -> line.addView(cell(ui, row.index * PER_ROW + i, emoji)) }
        column.addView(line)
    }
    return column
}

private fun cell(ui: FriendsUi, position: Int, emoji: SasEmoji): View {
    val name = ui.context.getString(sasEmojiName(emoji.id))
    val glyph = ui.text(emoji.emoji, 40f, center = true)
    val label = ui.text(name, 12f, R.attr.editorMuted, center = true)
    val cell = ui.column(glyph, label)
    cell.gravity = Gravity.CENTER_HORIZONTAL
    // Four cells to a row: the second row of three stays centred with the same width.
    cell.layoutParams = LinearLayout.LayoutParams(ui.dp(CELL), WRAP_CONTENT).apply { setMargins(0, ui.dp(4), 0, ui.dp(4)) }
    for (child in listOf(glyph, label)) child.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    cell.contentDescription = ui.context.getString(R.string.friends_emoji_position, position + 1, name)
    cell.isFocusable = true
    return cell
}

/** The translated name of the emoji [id]; listed one by one so that shrinking keeps them. */
private fun sasEmojiName(id: String): Int = NAMES.getValue(id)

private const val PER_ROW = 4
private const val CELL = 76

private val NAMES: Map<String, Int> = mapOf(
    "dog" to R.string.sas_emoji_dog,
    "cat" to R.string.sas_emoji_cat,
    "lion" to R.string.sas_emoji_lion,
    "horse" to R.string.sas_emoji_horse,
    "unicorn" to R.string.sas_emoji_unicorn,
    "pig" to R.string.sas_emoji_pig,
    "elephant" to R.string.sas_emoji_elephant,
    "rabbit" to R.string.sas_emoji_rabbit,
    "panda" to R.string.sas_emoji_panda,
    "rooster" to R.string.sas_emoji_rooster,
    "penguin" to R.string.sas_emoji_penguin,
    "turtle" to R.string.sas_emoji_turtle,
    "fish" to R.string.sas_emoji_fish,
    "octopus" to R.string.sas_emoji_octopus,
    "butterfly" to R.string.sas_emoji_butterfly,
    "flower" to R.string.sas_emoji_flower,
    "tree" to R.string.sas_emoji_tree,
    "cactus" to R.string.sas_emoji_cactus,
    "mushroom" to R.string.sas_emoji_mushroom,
    "globe" to R.string.sas_emoji_globe,
    "moon" to R.string.sas_emoji_moon,
    "cloud" to R.string.sas_emoji_cloud,
    "fire" to R.string.sas_emoji_fire,
    "banana" to R.string.sas_emoji_banana,
    "apple" to R.string.sas_emoji_apple,
    "strawberry" to R.string.sas_emoji_strawberry,
    "corn" to R.string.sas_emoji_corn,
    "pizza" to R.string.sas_emoji_pizza,
    "cake" to R.string.sas_emoji_cake,
    "heart" to R.string.sas_emoji_heart,
    "smiley" to R.string.sas_emoji_smiley,
    "robot" to R.string.sas_emoji_robot,
    "hat" to R.string.sas_emoji_hat,
    "glasses" to R.string.sas_emoji_glasses,
    "spanner" to R.string.sas_emoji_spanner,
    "santa" to R.string.sas_emoji_santa,
    "thumbs_up" to R.string.sas_emoji_thumbs_up,
    "umbrella" to R.string.sas_emoji_umbrella,
    "hourglass" to R.string.sas_emoji_hourglass,
    "clock" to R.string.sas_emoji_clock,
    "gift" to R.string.sas_emoji_gift,
    "light_bulb" to R.string.sas_emoji_light_bulb,
    "book" to R.string.sas_emoji_book,
    "pencil" to R.string.sas_emoji_pencil,
    "paperclip" to R.string.sas_emoji_paperclip,
    "scissors" to R.string.sas_emoji_scissors,
    "lock" to R.string.sas_emoji_lock,
    "key" to R.string.sas_emoji_key,
    "hammer" to R.string.sas_emoji_hammer,
    "telephone" to R.string.sas_emoji_telephone,
    "flag" to R.string.sas_emoji_flag,
    "train" to R.string.sas_emoji_train,
    "bicycle" to R.string.sas_emoji_bicycle,
    "aeroplane" to R.string.sas_emoji_aeroplane,
    "rocket" to R.string.sas_emoji_rocket,
    "trophy" to R.string.sas_emoji_trophy,
    "ball" to R.string.sas_emoji_ball,
    "guitar" to R.string.sas_emoji_guitar,
    "trumpet" to R.string.sas_emoji_trumpet,
    "bell" to R.string.sas_emoji_bell,
    "anchor" to R.string.sas_emoji_anchor,
    "headphones" to R.string.sas_emoji_headphones,
    "folder" to R.string.sas_emoji_folder,
    "pin" to R.string.sas_emoji_pin
)
